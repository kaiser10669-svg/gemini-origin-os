package com.kaiserdev.geminitrigger;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Track one OriginOS workspace page during a gesture. Never read or dispatch touches. */
final class BadgeSlide {
    interface Listener {
        void position(float x);
        void finished(boolean valid);
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private volatile int generation;
    private boolean running;
    private AccessibilityNodeInfo anchor;
    private final Rect home = new Rect();
    private int width;

    BadgeSlide(Listener listener) {
        this.listener = listener;
    }

    boolean running() { return running; }

    void reset() {
        ++generation;
        running = false;
        if (anchor != null) anchor.recycle();
        anchor = null;
    }

    void bind(AccessibilityNodeInfo page, Rect bounds, int screenWidth) {
        reset();
        if (page == null) return;
        anchor = AccessibilityNodeInfo.obtain(page);
        home.set(bounds);
        width = screenWidth;
    }

    boolean start() {
        if (anchor == null) return false;
        if (running) return true;
        running = true;
        int token = ++generation;
        AccessibilityNodeInfo page = AccessibilityNodeInfo.obtain(anchor);
        Rect initial = new Rect(home);
        int display = width;
        WORKER.execute(() -> track(page, initial, display, token));
        return true;
    }

    // OriginOS clips the leading or trailing edge to the display. The opposite
    // edge keeps moving even while the outgoing page is completely off screen.
    static int displacement(int left, int right, int baseLeft, int baseRight) {
        return left > baseLeft ? left - baseLeft : right - baseRight;
    }

    static boolean safeGeometry(int top, int bottom, int homeTop, int homeBottom,
                                int left, int right, int baseLeft, int baseRight, int width) {
        if (Math.abs(top - homeTop) > 4 || Math.abs(bottom - homeBottom) > 4) return false;
        if (left > 0 && right < width && Math.abs((right - left) - (baseRight - baseLeft)) > 5) return false;
        // The next swipe can begin before the first snap has settled. The original
        // page remains a valid reference even when several screens off display.
        return width > 0 && Math.abs((long) displacement(left, right, baseLeft, baseRight)) <= width * 32L;
    }

    // Launcher updates and samples run on different clocks. Repeated samples
    // must not pull a predicted badge backward between two launcher frames.
    static final class Motion {
        private int last;
        private long changedAt;
        private float velocity;
        private float drawn;

        Motion(long start) { changedAt = start; }

        float next(int x, long now, int width) {
            long dt = now - changedAt;
            if (x == last) {
                if (dt >= 35L) { velocity = 0f; drawn = x; }
                return drawn;
            }
            int dx = x - last;
            changedAt = now;
            last = x;
            float speed = dx / (float) Math.max(12L, dt);
            boolean reversed = velocity * dx < 0f;
            if (dt > 60L || reversed) velocity = 0f;
            velocity = .55f * velocity + .45f * speed;
            float limit = width * .030f;
            float lead = Math.min(limit, Math.abs(velocity) * 13f);
            float projected = x + Math.copySign(lead, dx);
            if (!reversed && dt < 35L) projected = dx > 0 ? Math.max(projected, drawn) : Math.min(projected, drawn);
            if (x == 0 || x * projected < 0f) projected = 0f;
            int snap = Math.round(x / (float) width) * width;
            if (Math.abs(x - snap) <= 3 || (x - snap) * (projected - snap) < 0f) projected = x;
            return drawn = projected;
        }

        boolean settled(long now, int width) {
            int snap = Math.round(last / (float) width);
            return now - changedAt >= (last == 0 ? 190L : 80L)
                    && Math.abs(last - snap * width) <= 4 + Math.abs(snap) * 2;
        }
    }

    private void track(AccessibilityNodeInfo page, Rect start, int w, int token) {
        long began = SystemClock.uptimeMillis();
        Rect bounds = new Rect();
        Motion motion = new Motion(began);
        float drawn = 0;
        boolean valid = false;
        try {
            while (token == generation) {
                long t = SystemClock.uptimeMillis();
                if (t - began >= 2500L || !page.refresh()) break;
                page.getBoundsInScreen(bounds);
                if (!safeGeometry(bounds.top, bounds.bottom, start.top, start.bottom,
                        bounds.left, bounds.right, start.left, start.right, w)) break;
                int x = displacement(bounds.left, bounds.right, start.left, start.right);
                float px = motion.next(x, t, w);
                if (px != drawn) {
                    drawn = px;
                    main.post(() -> {
                        if (token == generation && running) listener.position(px);
                    });
                }
                if (motion.settled(t, w)) {
                    valid = true;
                    break;
                }
                SystemClock.sleep(Math.max(2L, 10L - (SystemClock.uptimeMillis() - t)));
            }
        } catch (RuntimeException detached) {
            // The window can disappear between two samples.
        } finally {
            page.recycle();
            boolean settled = valid;
            main.post(() -> {
                if (token != generation) return;
                running = false;
                listener.finished(settled);
            });
        }
    }
}
