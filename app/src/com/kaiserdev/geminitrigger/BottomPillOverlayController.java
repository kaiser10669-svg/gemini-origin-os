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
 * Strictly reacts to steady long-press (configurable 300-500 ms) to launch
 * Circle to Search, while transparently passing through normal Home / Recents
 * upward swipes via AccessibilityService global actions so system navigation
 * remains fluid on OriginOS and other Chinese ROMs.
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

    public interface Listener {
        void onBottomPillTouchDown();
        void onBottomPillHoldArmed();
        void onBottomPillLongPress();
        void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed);
    }

    public void cancelPendingHoldTrigger() {
        PillTouchView v = overlayView;
        if (v != null) {
            v.cancelPendingTriggerInternal();
        }
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final KeyguardManager keyguardManager;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float touchSlopPx;

    private PillTouchView overlayView;
    private WindowManager.LayoutParams layoutParams;
    private boolean attached = false;
    private String lastAttachError = "";

    private boolean enabled = false;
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

    public BottomPillOverlayController(AccessibilityService service, Listener listener) {
        this.service = service;
        this.listener = listener;
        this.windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.keyguardManager = (KeyguardManager) service.getSystemService(Context.KEYGUARD_SERVICE);
        float d = getDensity();
        this.touchSlopPx = Math.max(12f * d, ViewConfiguration.get(service).getScaledTouchSlop() * 1.15f);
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

    public boolean isScreenInteractive() {
        return screenInteractive;
    }

    public boolean isTrulyAttached() {
        return attached && overlayView != null && overlayView.isAttachedToWindow();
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
        if (isTrulyAttached()) {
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
        this.enabled = enabled;
        this.holdDelayMs = clamp(holdDelayMs, MIN_HOLD_MS, MAX_HOLD_MS);
        this.widthDp = clamp(widthDp, MIN_WIDTH_DP, MAX_WIDTH_DP);
        this.heightDp = clamp(heightDp, MIN_HEIGHT_DP, MAX_HEIGHT_DP);
        this.offsetYDp = clamp(offsetYDp, MIN_OFFSET_Y_DP, MAX_OFFSET_Y_DP);
        this.offsetXDp = clamp(offsetXDp, MIN_OFFSET_X_DP, MAX_OFFSET_X_DP);
        if (this.highlightPreview && !highlightPreview) {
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
        if (!interactive) {
            this.imeVisible = false;
            this.fullscreenAppActive = false;
            this.temporarilySuppressed = false;
        }
        syncOverlayState();
    }

    public void setFullscreenAppActive(boolean fullscreen) {
        if (this.fullscreenAppActive == fullscreen) {
            return;
        }
        this.fullscreenAppActive = fullscreen;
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
        if (!enabled || !screenInteractive || temporarilySuppressed || appExcluded) {
            return;
        }
        temporaryPreview = true;
        handler.removeCallbacks(clearTempPreviewRunnable);
        if (!isTrulyAttached()) {
            syncOverlayState();
        } else if (overlayView != null) {
            overlayView.setHighlightPreview(true);
        }
        if (durationMs > 0L) {
            handler.postDelayed(clearTempPreviewRunnable, durationMs);
        }
    }

    public void setImeVisible(boolean visible) {
        if (this.imeVisible == visible) {
            return;
        }
        this.imeVisible = visible;
        syncOverlayState();
    }

    public void setScreenInteractive(boolean interactive) {
        if (!interactive) {
            this.imeVisible = false;
            this.fullscreenAppActive = false;
            this.temporarilySuppressed = false;
        }
        boolean needsAttachHeal = interactive && enabled && !isHiddenByContext() && !isTrulyAttached();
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
        removeOverlay();
    }

    private void syncOverlayState() {
        boolean hiddenByIme = imeAutoHide && imeVisible;
        boolean hiddenByLandscape = landscapeAutoHide && (isLandscapeNow() || fullscreenAppActive);
        if (!enabled || !screenInteractive || hiddenByIme || hiddenByLandscape || appExcluded || temporarilySuppressed || windowManager == null) {
            removeOverlay();
            return;
        }
        // Heal silent OS WindowManager detach (e.g. after screen lock, display change, or ROM cleanup)
        if (attached && (overlayView == null || !overlayView.isAttachedToWindow())) {
            removeOverlay();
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
            overlayView = new PillTouchView(service);
            overlayView.setHighlightPreview(highlightPreview || temporaryPreview);

            int w = dpInt(widthDp);
            int h = dpInt(heightDp);
            layoutParams = new WindowManager.LayoutParams(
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
                layoutParams.setFitInsetsTypes(0);
                layoutParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            }
            layoutParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            layoutParams.x = resolveOffsetXPx(w);
            layoutParams.y = resolveOffsetYPx(h);
            layoutParams.setTitle("GeminiBottomPillCTS");

            windowManager.addView(overlayView, layoutParams);
            attached = true;
            lastAttachError = "";
        } catch (Throwable err) {
            overlayView = null;
            layoutParams = null;
            attached = false;
            lastAttachError = err != null ? err.getClass().getSimpleName() : "AddViewError";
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
            removeOverlay();
            attachOverlay();
        } catch (Throwable ignored) {
        }
    }

    private void removeOverlay() {
        handler.removeCallbacksAndMessages(null);
        temporaryPreview = false;
        if (attached && overlayView != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(overlayView);
            } catch (Throwable ignored) {
                try {
                    windowManager.removeView(overlayView);
                } catch (Throwable ignored2) {
                }
            }
        }
        overlayView = null;
        layoutParams = null;
        attached = false;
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

    private boolean isLandscapeNow() {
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
        private float downRawX = 0f;
        private float downRawY = 0f;
        private long downTimeMs = 0L;
        private long lastHoldTriggerMs = 0L;

        private final Runnable postReleaseTriggerRunnable = new Runnable() {
            @Override
            public void run() {
                if (isKeyguardLocked()) {
                    return;
                }
                lastHoldTriggerMs = SystemClock.uptimeMillis();
                if (listener != null) {
                    listener.onBottomPillLongPress();
                }
            }
        };

        private final Runnable holdFallbackWhilePressedRunnable = new Runnable() {
            @Override
            public void run() {
                if (!touching || !holdArmedForRelease || holdTriggered || isKeyguardLocked()) {
                    return;
                }
                // User kept finger pressed >750ms past haptic arm without lifting: launch directly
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
                // If touch is inside the bottom system gesture strip (e.g. 0..20dp on OriginOS),
                // QuickStep holds Launcher in startExistingRecents until ACTION_UP (~7ms cancel).
                // Arming with a crisp haptic tick and firing 55ms after ACTION_UP guarantees
                // QuickStep cleanly restores the app BEFORE CTS opens -> ZERO Home screen flash!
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

            // Subtle pill guide bar inside highlight zone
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
                case MotionEvent.ACTION_MOVE: {
                    if (!touching || holdTriggered) {
                        return true;
                    }
                    if (holdArmedForRelease) {
                        // Tolerate natural thumb lift wobble; only cancel if user purposefully swipes way up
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
                    boolean wasHold = holdTriggered;
                    boolean wasArmed = holdArmedForRelease;
                    float upX = event.getRawX();
                    float upY = event.getRawY();
                    long elapsed = SystemClock.uptimeMillis() - downTimeMs;
                    boolean wasSteadyHold = !gestureMoved && elapsed >= 180L;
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

                    if (wasArmed && !wasHold) {
                        // Wait 55ms for QuickStep's ~7ms finishTransition(toHome=false) to completely
                        // clear Launcher from the task stack before launching Circle to Search!
                        lastHoldTriggerMs = SystemClock.uptimeMillis();
                        handler.removeCallbacks(postReleaseTriggerRunnable);
                        handler.postDelayed(postReleaseTriggerRunnable, 55L);
                        return true;
                    }

                    // Preserve fluid Home / Recents upward gestures started inside the pill zone,
                    // but NEVER fire Home right after a CTS hold release!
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
