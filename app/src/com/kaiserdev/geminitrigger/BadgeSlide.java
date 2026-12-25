package com.kaiserdev.geminitrigger;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Follow the launcher page or a moving icon. Never read or dispatch touches. */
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
    private AccessibilityNodeInfo icon;
    private final Rect iconHome = new Rect();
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
        if (icon != null) icon.recycle();
        icon = null;
    }

    void bind(AccessibilityNodeInfo page, Rect bounds, AccessibilityNodeInfo app, Rect appBounds, int screenWidth) {
        reset();
        if (page != null) {
            anchor = AccessibilityNodeInfo.obtain(page);
            home.set(bounds);
        }
        if (app != null) {
            icon = AccessibilityNodeInfo.obtain(app);
            iconHome.set(appBounds);
        }
        width = screenWidth;
    }

    boolean start() {
        if ((anchor == null && icon == null) || width <= 0) return false;
        if (running) return true;
        running = true;
        int token = ++generation;
        AccessibilityNodeInfo page = anchor == null ? null : AccessibilityNodeInfo.obtain(anchor);
        AccessibilityNodeInfo app = icon == null ? null : AccessibilityNodeInfo.obtain(icon);
        Rect appStart = new Rect(iconHome);
        Rect initial = new Rect(home);
        int display = width;
        WORKER.execute(() -> track(page, initial, app, appStart, display, token));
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
        private boolean moved;

        Motion(long start) { changedAt = start; }

        float next(int x, long now, int width) {
            long dt = now - changedAt;
            if (x == last) {
                if (dt >= 35L) { velocity = 0f; drawn = x; }
                return drawn;
            }
            moved = true;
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
            // A slow drag may start well after ACTION_OUTSIDE. Once the grid
            // has actually moved, a cancelled swipe can settle like any other.
            return now - changedAt >= (moved ? 80L : 480L)
                    && Math.abs(last - snap * width) <= 4 + Math.abs(snap) * 2;
        }
    }

    static final int UNKNOWN = Integer.MIN_VALUE;

    // A clipped edge is fine. A collapsed icon, recycled row or vertical
    // transform cannot supply a reliable horizontal translation.
    static int iconOffset(int left, int right, int top, int bottom, int baseLeft, int baseRight,
                          int baseTop, int baseBottom, int width) {
        if (right == left || baseRight <= baseLeft || !safeGeometry(top, bottom, baseTop, baseBottom,
                left, right, baseLeft, baseRight, width)) return UNKNOWN;
        return displacement(left, right, baseLeft, baseRight);
    }

    private static int sampleIcon(AccessibilityNodeInfo app, Rect base, Rect out, int w) {
        if (app == null || !app.refresh()) return UNKNOWN;
        app.getBoundsInScreen(out);
        return iconOffset(out.left, out.right, out.top, out.bottom,
                base.left, base.right, base.top, base.bottom, w);
    }

    private void track(AccessibilityNodeInfo page, Rect start, AccessibilityNodeInfo app,
                       Rect appStart, int w, int token) {
        long began = SystemClock.uptimeMillis();
        Rect bounds = new Rect();
        Motion motion = new Motion(began);
        float drawn = 0;
        boolean valid = false;
        boolean pageMoved = false, iconMoved = false;
        try {
            while (token == generation) {
                long sampledAt = SystemClock.uptimeMillis();
                if (sampledAt - began >= 2500L) break;
                int x = UNKNOWN;
                if (page != null && page.refresh()) {
                    page.getBoundsInScreen(bounds);
                    if (!safeGeometry(bounds.top, bounds.bottom, start.top, start.bottom,
                            bounds.left, bounds.right, start.left, start.right, w)) break;
                    x = displacement(bounds.left, bounds.right, start.left, start.right);
                    pageMoved |= x != 0;
                }
                // Some launchers expose a stationary container while translating
                // its children. Stop polling the extra node once the page moves.
                if (!pageMoved && app != null) {
                    int dx = sampleIcon(app, appStart, bounds, w);
                    if (dx != UNKNOWN) {
                        x = dx;
                        iconMoved |= dx != 0;
                    } else if (iconMoved) break; // do not jump back to a frozen container
                }
                if (x == UNKNOWN) break;
                long t = SystemClock.uptimeMillis();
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
                int interval = !pageMoved && !iconMoved && t - began > 120L ? 24 : 10;
                SystemClock.sleep(Math.max(2L, interval - (SystemClock.uptimeMillis() - sampledAt)));
            }
        } catch (RuntimeException detached) {
            // The window can disappear between two samples.
        } finally {
            if (page != null) page.recycle();
            if (app != null) app.recycle();
            boolean settled = valid;
            main.post(() -> {
                if (token != generation) return;
                running = false;
                listener.finished(settled);
            });
        }
    }
}
