package com.kaiserdev.geminitrigger;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

/** Optional narrow handle hosted by the existing gesture service. */
final class EdgeVolumeOverlay {
    static final String ENABLED = "pref_edge_volume_enabled";
    static final String LEFT = "pref_edge_volume_left";
    static final String MODE = "pref_edge_volume_mode";
    static final String HIDDEN = "pref_edge_handle_hidden";
    static final String CENTER = "pref_edge_volume_center";
    static final String LENGTH = "pref_edge_volume_length";
    static final int DEFAULT_CENTER = 52, DEFAULT_LENGTH = 104;

    private final GeminiPowerService service;
    private final WindowManager wm;
    private int fired, lastGesture;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean paused, sensitive, closed;
    private Handle handle;
    private WindowManager.LayoutParams layout;

    EdgeVolumeOverlay(GeminiPowerService service) {
        this.service = service;
        wm = service.getSystemService(WindowManager.class);
    }

    String status() {
        return (handle == null ? "away" : "active hidden=" + handle.hidden + " mask=" + handle.mask
                + " left=" + handle.left + " top=" + layout.y + " height=" + layout.height)
                + " fired=" + fired + " last=" + lastGesture;
    }

    private boolean allowed() {
        return !closed && !sensitive && !paused && wm != null && service.isMasterEnabled()
                && !service.isForegroundAppBlacklisted()
                && service.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE
                && service.isScreenInteractiveNow() && !service.isKeyguardLockedNow();
    }

    void onWindow(String pkg) {
        if (closed || pkg.isEmpty()) return;
        boolean block = "com.android.packageinstaller".equals(pkg) || "com.google.android.packageinstaller".equals(pkg)
                || "com.vivo.packageinstaller".equals(pkg) || "com.android.permissioncontroller".equals(pkg)
                || "com.google.android.permissioncontroller".equals(pkg);
        boolean changed = block != sensitive;
        sensitive = block;
        if (changed || "com.android.systemui".equals(pkg) || (handle == null && !paused && !block)) sync();
    }

    void sync() {
        if (!allowed()) { detach(); return; }
        float dp = service.getResources().getDisplayMetrics().density;
        int height = Math.round(dp * Math.max(56, Math.min(168,
                GeminiPowerService.getPrefInt(service, LENGTH, DEFAULT_LENGTH))));
        int position = GeminiPowerService.getPrefInt(service, CENTER, DEFAULT_CENTER);
        int mask = EdgeActions.mask(service);
        if (mask == 0) { detach(); return; }
        boolean hidden = GeminiPowerService.isPrefEnabled(service, HIDDEN, false);
        boolean left = GeminiPowerService.isPrefEnabled(service, LEFT, false);
        try {
            int screenHeight = wm.getCurrentWindowMetrics().getBounds().height();
            height = Math.min(height, screenHeight / 3);
            int top = EdgeVolumeGesture.top(screenHeight, height, position);
            int width = Math.round(16 * dp);
            if (handle != null && (handle.dp != dp || handle.left != left || handle.mask != mask
                    || handle.hidden != hidden)) detach();
            if (handle == null) {
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                p.gravity = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
                p.y = top;
                p.setFitInsetsTypes(0);
                p.setTitle("KaiAssistEdgeVolume");
                // Leave horizontal edge navigation to Android. Do not request gesture exclusion.
                handle = new Handle(dp, left, mask, hidden);
                layout = p;
                wm.addView(handle, p);
            } else if (layout.y != top || layout.height != height || layout.width != width) {
                handle.stop();
                layout.y = top;
                layout.height = height;
                layout.width = width;
                wm.updateViewLayout(handle, layout);
            }
        } catch (RuntimeException unavailable) {
            detach();
        }
    }

    private void fire(Handle source, int kind) {
        if (kind == 0 || handle != source || !allowed() || !PowerUnlockActivity.ready(service)) return;
        int action = EdgeActions.action(service, kind);
        if (action == EdgeActions.OFF) return;
        fired++;
        lastGesture = kind;
        boolean volume = GeminiPowerService.isVolumeAction(action);
        // Keep the handle out of the system slider and screen captures.
        if (volume || action == GeminiPowerService.ACTION_SCREENSHOT
                || action == GeminiPowerService.ACTION_CTS || action == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                || action == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN) {
            paused = true;
            source.setVisibility(View.INVISIBLE);
            main.post(this::detach);
            main.postDelayed(() -> {
                paused = false;
                sync();
            }, volume ? 2800 : 850);
        }
        EdgeActions.run(service, kind, action);
    }

    private void detach() {
        if (handle == null) return;
        Handle old = handle;
        handle = null;
        layout = null;
        old.stop();
        try { wm.removeViewImmediate(old); } catch (RuntimeException ignored) {}
    }

    void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        detach();
    }

    private final class Handle extends View {
        final EdgeVolumeGesture gesture;
        final float dp;
        final boolean left;
        final int mask;
        final boolean hidden;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable hold;

        Handle(float dp, boolean left, int mask, boolean hidden) {
            super(service);
            this.dp = dp;
            this.left = left;
            this.mask = mask;
            this.hidden = hidden;
            gesture = new EdgeVolumeGesture(ViewConfiguration.get(service).getScaledTouchSlop(), dp);
            hold = () -> { if (gesture.onTimeout(SystemClock.uptimeMillis())) trigger(); };
            setContentDescription(L10n.tr("Боковая кнопка"));
            setClickable((mask & (1 << EdgeVolumeGesture.TAP)) != 0);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (hidden) return;
            float cx = left ? 4 * dp : getWidth() - 4 * dp;
            paint.setColor(0x72091628);
            canvas.drawRoundRect(cx - 2.5f * dp, 0, cx + 2.5f * dp, getHeight(), 3 * dp, 3 * dp, paint);
            paint.setColor(isPressed() ? 0xFF80DEFF : 0xC4CCE4FA);
            canvas.drawRoundRect(cx - 1.65f * dp, dp, cx + 1.65f * dp, getHeight() - dp, 2 * dp, 2 * dp, paint);
        }

        void stop() {
            gesture.cancel();
            main.removeCallbacks(hold);
            setPressed(false);
            invalidate();
        }

        private void trigger() {
            int kind = gesture.result();
            stop();
            fire(this, kind);
        }

        @Override public boolean performClick() {
            if (!isClickable()) return false;
            super.performClick();
            stop();
            fire(this, EdgeVolumeGesture.TAP);
            return true;
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1) {
                stop();
                return true;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                stop();
                if (!allowed()) return false;
                setPressed(true);
                gesture.begin(mask, event.getRawX(), event.getRawY(), event.getEventTime());
                if ((mask & (1 << EdgeVolumeGesture.HOLD)) != 0)
                    main.postAtTime(hold, event.getEventTime() + EdgeVolumeGesture.HOLD_MS);
            } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
                boolean up = action == MotionEvent.ACTION_UP;
                if (gesture.sample(event.getRawX(), event.getRawY(), event.getEventTime(), up)) trigger();
                else if (up) stop();
            }
            return true;
        }
    }
}
