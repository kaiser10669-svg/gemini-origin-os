package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;

/**
 * Compact invisible touch zone overlaid at the bottom navigation pill via
 * WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY (zero extra overlay
 * permission required while AccessibilityService is active).
 *
 * Strictly tracks asynchronous ViewRootImpl attachment via OnAttachStateChangeListener
 * and ATTACH_GRACE_MS so freshly added windows are never torn down before their first
 * VSync traversal (eliminating duplicate addView cycles and false "detached" states),
 * and never cancels pending post-release triggers during transient context hides.
 */
public final class BottomPillOverlayController {

    public static final int DEFAULT_HOLD_MS = 380;
    public static final int MIN_HOLD_MS = 300;
    public static final int MAX_HOLD_MS = 500;

    public static final int DEFAULT_WIDTH_DP = 124;
    public static final int MIN_WIDTH_DP = 64;
    public static final int MAX_WIDTH_DP = 220;

    public static final int DEFAULT_HEIGHT_DP = 28;
    public static final int MIN_HEIGHT_DP = 14;
    public static final int MAX_HEIGHT_DP = 52;

    public static final int DEFAULT_OFFSET_Y_DP = 0;
    public static final int MIN_OFFSET_Y_DP = 0;
    public static final int MAX_OFFSET_Y_DP = 120;

    public static final int DEFAULT_OFFSET_X_DP = 0;
    public static final int MIN_OFFSET_X_DP = -140;
    public static final int MAX_OFFSET_X_DP = 140;

    /**
     * WindowManager.addView() triggers View.onAttachedToWindow() asynchronously on the
     * next VSync performTraversals() (~8-24 ms). Wait up to 350 ms before treating a
     * freshly requested overlay as detached.
     */
    public static final long ATTACH_GRACE_MS = 350L;
    private static final long ATTACH_VERIFY_DELAY_MS = 400L;

    public interface Listener {
        void onBottomPillTouchDown();
        void onBottomPillHoldArmed();
        void onBottomPillLongPress();
        void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed);
    }

    public interface AttachStateObserver {
        void onOverlayAttachStateChanged(String diagnosticState, boolean unexpectedDetach);
    }

    /** Pure-JVM helper determining whether an async addView() is still inside its attach grace window. */
    public static boolean isWithinAttachGrace(boolean requested, boolean attachConfirmed, long attachRequestMs, long nowMs) {
        if (!requested || attachConfirmed || attachRequestMs <= 0L) {
            return false;
        }
        long elapsed = nowMs - attachRequestMs;
        return elapsed >= 0L && elapsed < ATTACH_GRACE_MS;
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final KeyguardManager keyguardManager;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float touchSlopPx;

    private AttachStateObserver attachStateObserver;
    private PillTouchView overlayView;
    private WindowManager.LayoutParams layoutParams;
    private boolean attached = false;
    private boolean windowAttachConfirmed = false;
    private boolean intentionalRemoveInProgress = false;
    private long lastAttachRequestMs = 0L;
    private int attachCount = 0;
    private int unexpectedDetachCount = 0;
    private String lastAttachError = "";

    private boolean enabled = false;
    private boolean tapHomeEnabled = false;
    private boolean screenInteractive = true;
    private boolean imeVisible = false;
    private boolean imeAutoHide = true;
    private boolean landscapeAutoHide = true;
    private boolean fullscreenAppActive = false;
    private boolean appExcluded = false;
    private boolean temporarilySuppressed = false;
    private int holdDelayMs = DEFAULT_HOLD_MS;
    private int widthDp = DEFAULT_WIDTH_DP;
    private int heightDp = DEFAULT_HEIGHT_DP;
    private int offsetYDp = DEFAULT_OFFSET_Y_DP;
    private int offsetXDp = DEFAULT_OFFSET_X_DP;
    private boolean highlightPreview = false;
    private boolean temporaryPreview = false;
    private long lastHoldTriggerMs = 0L;

    private final Runnable postReleaseTriggerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!enabled || !screenInteractive || isKeyguardLocked()) {
                return;
            }
            lastHoldTriggerMs = SystemClock.uptimeMillis();
            if (listener != null) {
                listener.onBottomPillLongPress();
            }
        }
    };

    private final Runnable clearTempPreviewRunnable = new Runnable() {
        @Override
        public void run() {
            if (temporaryPreview) {
                temporaryPreview = false;
                if (overlayView != null) {
                    overlayView.setHighlightPreview(highlightPreview);
                }
            }
        }
    };

    private final Runnable attachVerifyRunnable = new Runnable() {
        @Override
        public void run() {
            if (!enabled || !screenInteractive || isHiddenByContext()) {
                return;
            }
            if (attached && !isTrulyAttached() && !isAttachPending()) {
                unexpectedDetachCount++;
                notifyAttachObserver(true);
                removeOverlay(true, true);
                attachOverlay();
            }
        }
    };

    private final View.OnAttachStateChangeListener viewAttachListener = new View.OnAttachStateChangeListener() {
        @Override
        public void onViewAttachedToWindow(View v) {
            if (v == overlayView) {
                windowAttachConfirmed = true;
                handler.removeCallbacks(attachVerifyRunnable);
                notifyAttachObserver(false);
            }
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            if (v == overlayView) {
                windowAttachConfirmed = false;
                if (!intentionalRemoveInProgress && attached && enabled && screenInteractive && !isHiddenByContext()) {
                    unexpectedDetachCount++;
                    notifyAttachObserver(true);
                }
            }
        }
    };

    public BottomPillOverlayController(AccessibilityService service, Listener listener) {
        this.service = service;
        this.listener = listener;
        this.windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.keyguardManager = (KeyguardManager) service.getSystemService(Context.KEYGUARD_SERVICE);
        float d = getDensity();
        this.touchSlopPx = Math.max(12f * d, ViewConfiguration.get(service).getScaledTouchSlop() * 1.15f);
    }

    public void setAttachStateObserver(AttachStateObserver observer) {
        this.attachStateObserver = observer;
    }

    public void cancelPendingHoldTrigger() {
        handler.removeCallbacks(postReleaseTriggerRunnable);
        PillTouchView v = overlayView;
        if (v != null) {
            v.cancelPendingTriggerInternal();
        }
    }

    public static int getRecommendedAboveGestureInsetDp(Context context) {
        if (context == null) {
            return 22;
        }
        try {
            float d = context.getResources().getDisplayMetrics().density;
            if (d <= 0f) d = 3f;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    WindowInsets wi = wm.getCurrentWindowMetrics().getWindowInsets();
                    int mand = wi.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures()).bottom;
                    int nav = wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
                    int gest = wi.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()).bottom;
                    int bottom = Math.max(mand, Math.max(nav, gest));
                    if (bottom > 0) {
                        int dpVal = Math.round((bottom / d) + 2f);
                        dpVal = Math.round(dpVal / 2f) * 2;
                        return clamp(dpVal, 16, 44);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 22;
    }

    public boolean isAttached() {
        return attached;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setTapHomeEnabled(boolean enabled) {
        tapHomeEnabled = enabled;
    }

    // A delayed main thread can receive UP before the scheduled hold callback.
    // In that case the event timestamps decide, and the normal hold path still runs once.
    enum ButtonRelease { NONE, HOME, HOLD }

    static ButtonRelease buttonRelease(boolean active, boolean moved, boolean armedOrFired,
                                       long durationMs, int holdMs, float dx, float dy, float slop) {
        if (!active || moved || armedOrFired || durationMs < 0
                || Math.abs(dx) > slop || Math.abs(dy) > slop) return ButtonRelease.NONE;
        return durationMs < holdMs ? ButtonRelease.HOME : ButtonRelease.HOLD;
    }

    public boolean isScreenInteractive() {
        return screenInteractive;
    }

    public boolean isImeVisible() {
        return imeVisible;
    }

    public boolean isImeAutoHide() {
        return imeAutoHide;
    }

    public boolean isLandscapeAutoHide() {
        return landscapeAutoHide;
    }

    public boolean isFullscreenAppActive() {
        return fullscreenAppActive;
    }

    public boolean isAppExcluded() {
        return appExcluded;
    }

    public boolean isTemporarilySuppressed() {
        return temporarilySuppressed;
    }

    public boolean isHighlightPreview() {
        return highlightPreview;
    }

    public boolean isTemporaryPreview() {
        return temporaryPreview;
    }

    public int getAttachCount() {
        return attachCount;
    }

    public int getUnexpectedDetachCount() {
        return unexpectedDetachCount;
    }

    public int getOffsetYDp() {
        return offsetYDp;
    }

    public int getHeightDp() {
        return heightDp;
    }

    public boolean isAttachPending() {
        if (!attached || overlayView == null) {
            return false;
        }
        boolean confirmed = windowAttachConfirmed || overlayView.isAttachedToWindow();
        if (confirmed) {
            windowAttachConfirmed = true;
            return false;
        }
        return isWithinAttachGrace(attached, false, lastAttachRequestMs, SystemClock.elapsedRealtime());
    }

    public boolean isTrulyAttached() {
        if (!attached || overlayView == null) {
            return false;
        }
        if (windowAttachConfirmed || overlayView.isAttachedToWindow()) {
            windowAttachConfirmed = true;
            return true;
        }
        return false;
    }

    /** True if the overlay is attached OR still inside its initial async VSync attach grace window. */
    public boolean isAttachedOrPending() {
        return isTrulyAttached() || isAttachPending();
    }

    public String getLastAttachError() {
        return lastAttachError;
    }

    public String getDiagnosticStateCode() {
        if (!enabled) {
            return "off";
        }
        if (!screenInteractive) {
            return "screen_off";
        }
        if (imeAutoHide && imeVisible) {
            return "hide_ime";
        }
        if (landscapeAutoHide && isLandscapeNow()) {
            return "hide_land";
        }
        if (landscapeAutoHide && fullscreenAppActive) {
            return "hide_fs";
        }
        if (appExcluded) {
            return "hide_excl";
        }
        if (temporarilySuppressed) {
            return "hide_suppr";
        }
        if (isAttachedOrPending()) {
            return "ok";
        }
        if (lastAttachError != null && !lastAttachError.isEmpty()) {
            return "wm_err:" + lastAttachError;
        }
        return "detached";
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp,
                          boolean highlightPreview, boolean interactive) {
        configure(enabled, holdDelayMs, widthDp, heightDp, offsetYDp, offsetXDp, highlightPreview, true, landscapeAutoHide, interactive);
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp,
                          boolean highlightPreview, boolean imeAutoHide, boolean interactive) {
        configure(enabled, holdDelayMs, widthDp, heightDp, offsetYDp, offsetXDp, highlightPreview, imeAutoHide, landscapeAutoHide, interactive);
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp, int offsetYDp,
                          boolean highlightPreview, boolean imeAutoHide, boolean interactive) {
        configure(enabled, holdDelayMs, widthDp, heightDp, offsetYDp, offsetXDp, highlightPreview, imeAutoHide, landscapeAutoHide, interactive);
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp,
                          int offsetYDp, int offsetXDp,
                          boolean highlightPreview, boolean imeAutoHide,
                          boolean landscapeAutoHide, boolean interactive) {
        boolean wasEnabled = this.enabled;
        this.enabled = enabled;
        this.holdDelayMs = clamp(holdDelayMs, MIN_HOLD_MS, MAX_HOLD_MS);
        this.widthDp = clamp(widthDp, MIN_WIDTH_DP, MAX_WIDTH_DP);
        this.heightDp = clamp(heightDp, MIN_HEIGHT_DP, MAX_HEIGHT_DP);
        this.offsetYDp = clamp(offsetYDp, MIN_OFFSET_Y_DP, MAX_OFFSET_Y_DP);
        this.offsetXDp = clamp(offsetXDp, MIN_OFFSET_X_DP, MAX_OFFSET_X_DP);
        if ((this.highlightPreview && !highlightPreview) || !enabled) {
            this.temporaryPreview = false;
            handler.removeCallbacks(clearTempPreviewRunnable);
        }
        this.highlightPreview = highlightPreview;
        this.imeAutoHide = imeAutoHide;
        if (!imeAutoHide) {
            this.imeVisible = false;
        }
        this.landscapeAutoHide = landscapeAutoHide;
        if (!landscapeAutoHide) {
            this.fullscreenAppActive = false;
        }
        this.screenInteractive = interactive;
        if (!enabled || !interactive) {
            handler.removeCallbacks(postReleaseTriggerRunnable);
        }
        if (!interactive) {
            this.imeVisible = false;
            this.fullscreenAppActive = false;
            this.temporarilySuppressed = false;
        }
        if (wasEnabled && !enabled) {
            this.temporaryPreview = false;
        }
        syncOverlayState();
    }

    /**
     * Atomically applies IME, portrait-fullscreen, and optional app-exclusion flags with
     * at most ONE syncOverlayState() pass (never triggering cascading remove/addView cycles).
     */
    public void updateContextFlags(boolean imeVisible, boolean fullscreenAppActive, Boolean appExcludedOrNull) {
        boolean effIme = imeAutoHide && imeVisible;
        boolean effFs = landscapeAutoHide && fullscreenAppActive;
        this.imeVisible = effIme;
        this.fullscreenAppActive = effFs;
        if (appExcludedOrNull != null) {
            this.appExcluded = appExcludedOrNull.booleanValue();
        }
        syncOverlayState();
    }

    public void setFullscreenAppActive(boolean fullscreen) {
        boolean eff = landscapeAutoHide && fullscreen;
        if (this.fullscreenAppActive == eff) {
            return;
        }
        this.fullscreenAppActive = eff;
        syncOverlayState();
    }

    public void setAppExcluded(boolean excluded) {
        if (this.appExcluded == excluded) {
            return;
        }
        this.appExcluded = excluded;
        syncOverlayState();
    }

    public void syncDisplayState() {
        syncOverlayState();
    }

    public boolean isHiddenByContext() {
        boolean hiddenByIme = imeAutoHide && imeVisible;
        boolean hiddenByLandscape = landscapeAutoHide && (isLandscapeNow() || fullscreenAppActive);
        return hiddenByIme || hiddenByLandscape || appExcluded || temporarilySuppressed;
    }

    public void pulseCalibrationPreview(long durationMs) {
        if (!enabled || !screenInteractive || isHiddenByContext()) {
            return;
        }
        temporaryPreview = true;
        handler.removeCallbacks(clearTempPreviewRunnable);
        if (!isAttachedOrPending()) {
            syncOverlayState();
        } else if (overlayView != null) {
            overlayView.setHighlightPreview(true);
        }
        if (durationMs > 0L) {
            handler.postDelayed(clearTempPreviewRunnable, durationMs);
        }
    }

    public void setImeVisible(boolean visible) {
        boolean eff = imeAutoHide && visible;
        if (this.imeVisible == eff) {
            return;
        }
        this.imeVisible = eff;
        syncOverlayState();
    }

    public void setScreenInteractive(boolean interactive) {
        if (!interactive) {
            this.imeVisible = false;
            this.fullscreenAppActive = false;
            this.temporarilySuppressed = false;
            handler.removeCallbacks(postReleaseTriggerRunnable);
        }
        boolean needsAttachHeal = interactive && enabled && !isHiddenByContext() && !isAttachedOrPending();
        if (this.screenInteractive == interactive && !needsAttachHeal) {
            return;
        }
        this.screenInteractive = interactive;
        syncOverlayState();
    }

    public void ensureAttachedIfActive() {
        if (!enabled || !screenInteractive) {
            return;
        }
        syncOverlayState();
    }

    public void setTemporarilySuppressed(boolean suppressed) {
        if (this.temporarilySuppressed == suppressed) {
            return;
        }
        this.temporarilySuppressed = suppressed;
        syncOverlayState();
    }

    public void destroy() {
        this.enabled = false;
        this.temporarilySuppressed = false;
        this.appExcluded = false;
        this.fullscreenAppActive = false;
        this.imeVisible = false;
        this.attachStateObserver = null;
        handler.removeCallbacks(postReleaseTriggerRunnable);
        handler.removeCallbacks(clearTempPreviewRunnable);
        handler.removeCallbacks(attachVerifyRunnable);
        removeOverlay(false, false);
    }

    private void syncOverlayState() {
        boolean hiddenByIme = imeAutoHide && imeVisible;
        boolean hiddenByLandscape = landscapeAutoHide && (isLandscapeNow() || fullscreenAppActive);
        if (!enabled || !screenInteractive || hiddenByIme || hiddenByLandscape || appExcluded || temporarilySuppressed || windowManager == null) {
            boolean preserveRelease = enabled && screenInteractive;
            removeOverlay(preserveRelease, false);
            return;
        }
        // Heal ONLY genuine silent OS WindowManager detach AFTER the async VSync attach grace window
        if (attached && (overlayView == null || (!isTrulyAttached() && !isAttachPending()))) {
            removeOverlay(true, true);
        }
        if (!attached) {
            attachOverlay();
        } else {
            updateOverlayLayout();
        }
    }

    private void attachOverlay() {
        if (attached || windowManager == null) {
            return;
        }
        try {
            PillTouchView view = new PillTouchView(service);
            view.setHighlightPreview(highlightPreview || temporaryPreview);
            view.addOnAttachStateChangeListener(viewAttachListener);

            int w = dpInt(widthDp);
            int h = dpInt(heightDp);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    w,
                    h,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lp.setFitInsetsTypes(0);
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.x = resolveOffsetXPx(w);
            lp.y = resolveOffsetYPx(h);
            lp.setTitle("GeminiBottomPillCTS");

            overlayView = view;
            layoutParams = lp;
            windowAttachConfirmed = false;
            lastAttachRequestMs = SystemClock.elapsedRealtime();

            windowManager.addView(view, lp);
            attached = true;
            attachCount++;
            lastAttachError = "";
            if (view.isAttachedToWindow()) {
                windowAttachConfirmed = true;
            } else {
                handler.removeCallbacks(attachVerifyRunnable);
                handler.postDelayed(attachVerifyRunnable, ATTACH_VERIFY_DELAY_MS);
            }
        } catch (Throwable err) {
            overlayView = null;
            layoutParams = null;
            attached = false;
            windowAttachConfirmed = false;
            lastAttachRequestMs = 0L;
            lastAttachError = err != null ? err.getClass().getSimpleName() : "AddViewError";
            notifyAttachObserver(false);
        }
    }

    private void updateOverlayLayout() {
        if (!attached || overlayView == null || layoutParams == null || windowManager == null) {
            return;
        }
        try {
            overlayView.setHighlightPreview(highlightPreview || temporaryPreview);
            int w = dpInt(widthDp);
            int h = dpInt(heightDp);
            int xOff = resolveOffsetXPx(w);
            int yOff = resolveOffsetYPx(h);
            if (layoutParams.width != w || layoutParams.height != h || layoutParams.x != xOff || layoutParams.y != yOff) {
                layoutParams.width = w;
                layoutParams.height = h;
                layoutParams.x = xOff;
                layoutParams.y = yOff;
                windowManager.updateViewLayout(overlayView, layoutParams);
            }
        } catch (IllegalArgumentException detachedEx) {
            removeOverlay(true, true);
            attachOverlay();
        } catch (Throwable ignored) {
        }
    }

    private void removeOverlay(boolean preservePendingRelease, boolean preserveTempPreview) {
        handler.removeCallbacks(attachVerifyRunnable);
        if (!preservePendingRelease) {
            handler.removeCallbacks(postReleaseTriggerRunnable);
        }
        if (!preserveTempPreview) {
            handler.removeCallbacks(clearTempPreviewRunnable);
            temporaryPreview = false;
        }
        PillTouchView viewToRemove = overlayView;
        boolean wasTouching = false;
        if (viewToRemove != null) {
            wasTouching = viewToRemove.abortActiveTouchOnDetach();
            viewToRemove.removeOnAttachStateChangeListener(viewAttachListener);
        }
        if (attached && viewToRemove != null && windowManager != null) {
            intentionalRemoveInProgress = true;
            try {
                windowManager.removeViewImmediate(viewToRemove);
            } catch (Throwable ignored) {
                try {
                    windowManager.removeView(viewToRemove);
                } catch (Throwable ignored2) {
                }
            } finally {
                intentionalRemoveInProgress = false;
            }
        }
        overlayView = null;
        layoutParams = null;
        attached = false;
        windowAttachConfirmed = false;
        lastAttachRequestMs = 0L;
        if (wasTouching && listener != null) {
            listener.onBottomPillTouchEnd(false, false);
        }
    }

    private void notifyAttachObserver(boolean unexpectedDetach) {
        AttachStateObserver obs = attachStateObserver;
        if (obs != null) {
            obs.onOverlayAttachStateChanged(getDiagnosticStateCode(), unexpectedDetach);
        }
    }

    private boolean isKeyguardLocked() {
        try {
            return keyguardManager != null && keyguardManager.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int resolveOffsetXPx(int currentWidthPx) {
        int rawX = dpInt(clamp(offsetXDp, MIN_OFFSET_X_DP, MAX_OFFSET_X_DP));
        int displayW = getDisplayWidthPx();
        if (displayW > 0) {
            int maxAbsX = Math.max(0, (displayW - currentWidthPx) / 2);
            if (rawX > maxAbsX) rawX = maxAbsX;
            if (rawX < -maxAbsX) rawX = -maxAbsX;
        }
        return rawX;
    }

    public boolean isLandscapeNow() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
                android.graphics.Rect b = windowManager.getCurrentWindowMetrics().getBounds();
                if (b != null && b.width() > 0 && b.height() > 0) {
                    return b.width() > b.height();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            return service.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int getDisplayWidthPx() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
                int w = windowManager.getCurrentWindowMetrics().getBounds().width();
                if (w > 0) {
                    return w;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            return service.getResources().getDisplayMetrics().widthPixels;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private int resolveOffsetYPx(int currentHeightPx) {
        int rawY = dpInt(clamp(offsetYDp, MIN_OFFSET_Y_DP, MAX_OFFSET_Y_DP));
        int displayH = getDisplayHeightPx();
        if (displayH > 0) {
            int maxSafeY = Math.max(0, displayH - currentHeightPx - dpInt(48));
            if (rawY > maxSafeY) {
                rawY = maxSafeY;
            }
        }
        return Math.max(0, rawY);
    }

    private int getBottomGestureZonePx() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
                WindowInsets wi = windowManager.getCurrentWindowMetrics().getWindowInsets();
                int mand = wi.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures()).bottom;
                int nav = wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
                int gest = wi.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()).bottom;
                int bottom = Math.max(mand, Math.max(nav, gest));
                if (bottom > 0) {
                    return bottom + dpInt(4);
                }
            }
        } catch (Throwable ignored) {
        }
        return dpInt(24);
    }

    private boolean isInsideBottomGestureStrip(float rawY) {
        int displayH = getDisplayHeightPx();
        if (displayH <= 0) {
            return offsetYDp < 22;
        }
        return rawY >= (displayH - getBottomGestureZonePx());
    }

    private int getDisplayHeightPx() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
                int h = windowManager.getCurrentWindowMetrics().getBounds().height();
                if (h > 0) {
                    return h;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            return service.getResources().getDisplayMetrics().heightPixels;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private float getDensity() {
        try {
            float d = service.getResources().getDisplayMetrics().density;
            if (d > 0f) {
                return d;
            }
        } catch (Throwable ignored) {
        }
        return 3f;
    }

    private int dpInt(int value) {
        return (int) (value * getDensity() + 0.5f);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private final class PillTouchView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();

        private boolean highlight = false;
        private boolean touching = false;
        private boolean holdTriggered = false;
        private boolean holdArmedForRelease = false;
        private boolean gestureMoved = false;
        private boolean buttonTouch = false;
        private boolean multiTouch = false;
        private float downRawX = 0f;
        private float downRawY = 0f;
        private long downTimeMs = 0L;

        private final Runnable holdFallbackWhilePressedRunnable = new Runnable() {
            @Override
            public void run() {
                if (!touching || !holdArmedForRelease || holdTriggered || isKeyguardLocked()) {
                    return;
                }
                holdArmedForRelease = false;
                holdTriggered = true;
                lastHoldTriggerMs = SystemClock.uptimeMillis();
                invalidate();
                if (listener != null) {
                    listener.onBottomPillLongPress();
                }
            }
        };

        private final Runnable holdRunnable = new Runnable() {
            @Override
            public void run() {
                if (!touching || gestureMoved || holdTriggered || holdArmedForRelease || isKeyguardLocked()) {
                    return;
                }
                if (isInsideBottomGestureStrip(downRawY)) {
                    holdArmedForRelease = true;
                    lastHoldTriggerMs = SystemClock.uptimeMillis();
                    invalidate();
                    if (listener != null) {
                        listener.onBottomPillHoldArmed();
                    }
                    handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                    handler.postDelayed(holdFallbackWhilePressedRunnable, 750L);
                    return;
                }
                holdTriggered = true;
                lastHoldTriggerMs = SystemClock.uptimeMillis();
                invalidate();
                if (listener != null) {
                    listener.onBottomPillLongPress();
                }
            }
        };

        PillTouchView(Context context) {
            super(context);
            float d = getDensity();
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(0x385B95FF);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.5f * d);
            strokePaint.setColor(0xD85B95FF);

            corePaint.setStyle(Paint.Style.FILL);
            corePaint.setColor(0xFF5B95FF);
        }

        void setHighlightPreview(boolean visible) {
            if (this.highlight != visible) {
                this.highlight = visible;
                invalidate();
            }
        }

        boolean abortActiveTouchOnDetach() {
            handler.removeCallbacks(holdRunnable);
            handler.removeCallbacks(holdFallbackWhilePressedRunnable);
            boolean wasTouching = touching;
            touching = false;
            holdTriggered = false;
            holdArmedForRelease = false;
            gestureMoved = false;
            return wasTouching;
        }

        void cancelPendingTriggerInternal() {
            handler.removeCallbacks(holdRunnable);
            handler.removeCallbacks(holdFallbackWhilePressedRunnable);
            handler.removeCallbacks(postReleaseTriggerRunnable);
            holdTriggered = true;
            holdArmedForRelease = false;
            if (highlight) {
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!highlight) {
                return;
            }
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float d = getDensity();
            strokePaint.setStrokeWidth(1.5f * d);
            float inset = 1.5f * d;
            float r = Math.min(h * 0.5f, 14f * d);
            bounds.set(inset, inset, w - inset, h - inset);
            fillPaint.setColor((holdTriggered || holdArmedForRelease) ? 0x7A5B95FF : (touching ? 0x5A5B95FF : 0x305B95FF));
            canvas.drawRoundRect(bounds, r, r, fillPaint);
            canvas.drawRoundRect(bounds, r, r, strokePaint);

            float barW = Math.min(w * 0.44f, 56f * d);
            float barH = 2.6f * d;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            bounds.set(cx - barW * 0.5f, cy - barH * 0.5f, cx + barW * 0.5f, cy + barH * 0.5f);
            canvas.drawRoundRect(bounds, barH, barH, corePaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event == null || isKeyguardLocked()) {
                return false;
            }
            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    touching = true;
                    buttonTouch = tapHomeEnabled;
                    multiTouch = false;
                    holdTriggered = false;
                    holdArmedForRelease = false;
                    gestureMoved = false;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    downTimeMs = SystemClock.uptimeMillis();
                    handler.removeCallbacks(postReleaseTriggerRunnable);
                    handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                    if (listener != null) {
                        listener.onBottomPillTouchDown();
                    }
                    handler.removeCallbacks(holdRunnable);
                    handler.postDelayed(holdRunnable, holdDelayMs);
                    if (highlight) {
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (buttonTouch) {
                        multiTouch = true;
                        gestureMoved = true;
                        holdArmedForRelease = false;
                        handler.removeCallbacks(holdRunnable);
                        handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                        if (highlight) invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (!touching || holdTriggered) {
                        return true;
                    }
                    if (holdArmedForRelease) {
                        float dyUp = downRawY - event.getRawY();
                        if (dyUp > 52f * getDensity()) {
                            holdArmedForRelease = false;
                            gestureMoved = true;
                            handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                            if (highlight) {
                                invalidate();
                            }
                        }
                        return true;
                    }
                    float dx = Math.abs(event.getRawX() - downRawX);
                    float dy = Math.abs(event.getRawY() - downRawY);
                    if (dx > touchSlopPx || dy > touchSlopPx) {
                        gestureMoved = true;
                        handler.removeCallbacks(holdRunnable);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(holdRunnable);
                    handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                    if (!touching) return true;
                    boolean wasHold = holdTriggered;
                    boolean wasArmed = holdArmedForRelease;
                    float upX = event.getRawX();
                    float upY = event.getRawY();
                    long elapsed = SystemClock.uptimeMillis() - downTimeMs;
                    ButtonRelease release = buttonRelease(
                            buttonTouch && tapHomeEnabled && !multiTouch && enabled && screenInteractive
                                    && !isHiddenByContext(),
                            gestureMoved, wasHold || wasArmed,
                            event.getEventTime() - event.getDownTime(), holdDelayMs,
                            upX - downRawX, upY - downRawY, touchSlopPx);
                    wasArmed |= release == ButtonRelease.HOLD;
                    boolean wasSteadyHold = release != ButtonRelease.HOME && !gestureMoved && elapsed >= 180L;
                    touching = false;
                    holdTriggered = false;
                    holdArmedForRelease = false;
                    gestureMoved = false;
                    if (highlight) {
                        invalidate();
                    }
                    if (listener != null) {
                        listener.onBottomPillTouchEnd(wasSteadyHold || wasArmed || wasHold, wasArmed || wasHold);
                    }

                    if (multiTouch) return true;
                    if (release == ButtonRelease.HOME) {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                        return true;
                    }
                    if (wasArmed && !wasHold) {
                        lastHoldTriggerMs = SystemClock.uptimeMillis();
                        handler.removeCallbacks(postReleaseTriggerRunnable);
                        handler.postDelayed(postReleaseTriggerRunnable, 55L);
                        return true;
                    }

                    long sinceHold = SystemClock.uptimeMillis() - lastHoldTriggerMs;
                    if (!wasHold && sinceHold > 1000L) {
                        float d = getDensity();
                        float dyUp = downRawY - upY;
                        float dxAbs = Math.abs(upX - downRawX);
                        if (dyUp > 36f * d && dyUp > dxAbs * 1.35f) {
                            if (elapsed >= 240L) {
                                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
                            } else {
                                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                            }
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    handler.removeCallbacks(holdRunnable);
                    handler.removeCallbacks(holdFallbackWhilePressedRunnable);
                    long cancelElapsed = SystemClock.uptimeMillis() - downTimeMs;
                    boolean cancelHoldAttempt = !gestureMoved && (cancelElapsed >= 180L || holdArmedForRelease || holdTriggered);
                    boolean cancelTriggered = holdArmedForRelease || holdTriggered;
                    touching = false;
                    holdTriggered = false;
                    holdArmedForRelease = false;
                    gestureMoved = false;
                    if (highlight) {
                        invalidate();
                    }
                    if (listener != null) {
                        listener.onBottomPillTouchEnd(cancelHoldAttempt, cancelTriggered);
                    }
                    return true;
                }
                default:
                    return false;
            }
        }
    }
}
