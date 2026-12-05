package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
    public static final int MIN_HEIGHT_DP = 18;
    public static final int MAX_HEIGHT_DP = 52;

    public interface Listener {
        void onBottomPillLongPress();
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final KeyguardManager keyguardManager;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float dp;
    private final float touchSlopPx;

    private PillTouchView overlayView;
    private WindowManager.LayoutParams layoutParams;
    private boolean attached = false;

    private boolean enabled = false;
    private boolean screenInteractive = true;
    private boolean imeVisible = false;
    private boolean imeAutoHide = true;
    private int holdDelayMs = DEFAULT_HOLD_MS;
    private int widthDp = DEFAULT_WIDTH_DP;
    private int heightDp = DEFAULT_HEIGHT_DP;
    private boolean highlightPreview = false;

    public BottomPillOverlayController(AccessibilityService service, Listener listener) {
        this.service = service;
        this.listener = listener;
        this.windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        this.keyguardManager = (KeyguardManager) service.getSystemService(Context.KEYGUARD_SERVICE);
        this.dp = service.getResources().getDisplayMetrics().density;
        this.touchSlopPx = Math.max(12f * dp, ViewConfiguration.get(service).getScaledTouchSlop() * 1.15f);
    }

    public boolean isAttached() {
        return attached;
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp,
                          boolean highlightPreview, boolean interactive) {
        configure(enabled, holdDelayMs, widthDp, heightDp, highlightPreview, true, interactive);
    }

    public void configure(boolean enabled, int holdDelayMs, int widthDp, int heightDp,
                          boolean highlightPreview, boolean imeAutoHide, boolean interactive) {
        this.enabled = enabled;
        this.holdDelayMs = clamp(holdDelayMs, MIN_HOLD_MS, MAX_HOLD_MS);
        this.widthDp = clamp(widthDp, MIN_WIDTH_DP, MAX_WIDTH_DP);
        this.heightDp = clamp(heightDp, MIN_HEIGHT_DP, MAX_HEIGHT_DP);
        this.highlightPreview = highlightPreview;
        this.imeAutoHide = imeAutoHide;
        this.screenInteractive = interactive;
        syncOverlayState();
    }

    public void setImeVisible(boolean visible) {
        if (this.imeVisible == visible) {
            return;
        }
        this.imeVisible = visible;
        syncOverlayState();
    }

    public void setScreenInteractive(boolean interactive) {
        if (this.screenInteractive == interactive) {
            return;
        }
        this.screenInteractive = interactive;
        syncOverlayState();
    }

    public void destroy() {
        this.enabled = false;
        removeOverlay();
    }

    private void syncOverlayState() {
        boolean hiddenByIme = imeAutoHide && imeVisible;
        if (!enabled || !screenInteractive || hiddenByIme || windowManager == null) {
            removeOverlay();
            return;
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
            overlayView.setHighlightPreview(highlightPreview);

            layoutParams = new WindowManager.LayoutParams(
                    dpInt(widthDp),
                    dpInt(heightDp),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            layoutParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            layoutParams.x = 0;
            layoutParams.y = 0;
            layoutParams.setTitle("GeminiBottomPillCTS");

            windowManager.addView(overlayView, layoutParams);
            attached = true;
        } catch (Throwable ignored) {
            overlayView = null;
            layoutParams = null;
            attached = false;
        }
    }

    private void updateOverlayLayout() {
        if (!attached || overlayView == null || layoutParams == null || windowManager == null) {
            return;
        }
        try {
            overlayView.setHighlightPreview(highlightPreview);
            int w = dpInt(widthDp);
            int h = dpInt(heightDp);
            if (layoutParams.width != w || layoutParams.height != h) {
                layoutParams.width = w;
                layoutParams.height = h;
                windowManager.updateViewLayout(overlayView, layoutParams);
            }
        } catch (Throwable ignored) {
        }
    }

    private void removeOverlay() {
        handler.removeCallbacksAndMessages(null);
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

    private int dpInt(int value) {
        return (int) (value * dp + 0.5f);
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
        private boolean gestureMoved = false;
        private float downRawX = 0f;
        private float downRawY = 0f;
        private long downTimeMs = 0L;

        private final Runnable holdRunnable = new Runnable() {
            @Override
            public void run() {
                if (!touching || gestureMoved || holdTriggered || isKeyguardLocked()) {
                    return;
                }
                holdTriggered = true;
                invalidate();
                if (listener != null) {
                    listener.onBottomPillLongPress();
                }
            }
        };

        PillTouchView(Context context) {
            super(context);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(0x385B95FF);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.5f * dp);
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
            float inset = 1.5f * dp;
            float r = Math.min(h * 0.5f, 14f * dp);
            bounds.set(inset, inset, w - inset, h - inset);
            fillPaint.setColor(holdTriggered ? 0x7A5B95FF : (touching ? 0x5A5B95FF : 0x305B95FF));
            canvas.drawRoundRect(bounds, r, r, fillPaint);
            canvas.drawRoundRect(bounds, r, r, strokePaint);

            // Subtle pill guide bar inside highlight zone
            float barW = Math.min(w * 0.44f, 56f * dp);
            float barH = 2.6f * dp;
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
                    gestureMoved = false;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    downTimeMs = SystemClock.uptimeMillis();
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
                    boolean wasHold = holdTriggered;
                    float upX = event.getRawX();
                    float upY = event.getRawY();
                    long elapsed = SystemClock.uptimeMillis() - downTimeMs;
                    touching = false;
                    holdTriggered = false;
                    gestureMoved = false;
                    if (highlight) {
                        invalidate();
                    }

                    // Preserve fluid Home / Recents upward gestures started inside the pill zone
                    if (!wasHold) {
                        float dyUp = downRawY - upY;
                        float dxAbs = Math.abs(upX - downRawX);
                        if (dyUp > 24f * dp && dyUp > dxAbs * 1.15f) {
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
                    touching = false;
                    holdTriggered = false;
                    gestureMoved = false;
                    if (highlight) {
                        invalidate();
                    }
                    return true;
                }
                default:
                    return false;
            }
        }
    }
}
