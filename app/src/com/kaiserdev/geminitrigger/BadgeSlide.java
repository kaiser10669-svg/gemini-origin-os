package com.kaiserdev.geminitrigger;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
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

    static int sampleInterval(float hz) {
        if (!(hz > 0) || hz > 240) return 10;
        return Math.max(5, Math.min(10, Math.round(800f / hz)));
    }

    boolean start(float hz, int initialOffset) {
        if ((anchor == null && icon == null) || width <= 0) return false;
        if (running) return true;
        running = true;
        int token = ++generation;
        AccessibilityNodeInfo page = anchor == null ? null : AccessibilityNodeInfo.obtain(anchor);
        AccessibilityNodeInfo app = icon == null ? null : AccessibilityNodeInfo.obtain(icon);
        Rect appStart = new Rect(iconHome);
        Rect initial = new Rect(home);
        int display = width;
        Motion motion = new Motion(System.nanoTime() / 1e6, initialOffset);
        int period = sampleInterval(hz);
        // Only one callback per display frame, regardless of Binder timing.
        // Old callbacks become inert on focus loss or a grid rebind.
        Choreographer clock = Choreographer.getInstance();
        clock.postFrameCallback(new Choreographer.FrameCallback() {
            private float shown = initialOffset;
            @Override public void doFrame(long frameTimeNanos) {
                if (token != generation || !running) return;
                float px = motion.frame(frameTimeNanos / 1e6, display);
                if (px != shown) {
                    shown = px;
                    listener.position(px);
                }
                if (token == generation && running) clock.postFrameCallback(this);
            }
        });
        WORKER.execute(() -> track(page, initial, app, appStart, display, token, motion, period));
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
        private int last, samples;
        private double changedAt, drawnAt, lastRestSample;
        private float velocity, drawn, cadence;
        private boolean moved;

        Motion(double start) { this(start, 0); }

        Motion(double start, int initialOffset) {
            lastRestSample = changedAt = start;
            last = initialOffset;
            drawn = initialOffset;
        }

        // Average distance AND elapsed time, not individual velocities. This
        // avoids a speed spike when two delayed Binder results arrive together.
        private float distance, duration;

        synchronized void observe(int x, double now) {
            if (x == last) {
                if (!moved) lastRestSample = now;
                return;
            }
            float dt = (float) Math.max(1, now - changedAt);
            int dx = x - last;
            if (!moved || velocity * dx < 0f || dt > 42f) {
                samples = 1;
                distance = duration = 0f;
                // Exclude time spent holding a finger still from the first
                // velocity estimate. A large initial offset alone is not a fling.
                float elapsed = !moved ? (float) (now - lastRestSample) : dt;
                velocity = dx / Math.max(10f, elapsed) * .55f;
                cadence = 8f;
            } else {
                samples++;
                float keep = dt < 13f ? .77f : .52f;
                distance = distance * keep + dx;
                duration = duration * keep + dt;
                velocity = distance / Math.max(7f, duration);
                cadence += .25f * (Math.min(24f, dt) - cadence);
            }
            moved = true;
            changedAt = now;
            last = x;
        }

        synchronized float frame(double now, int width) {
            float age = (float) Math.max(0, now - changedAt);
            float step = (float) (now - drawnAt);
            drawnAt = now;
            if (!moved || age >= 34f) return drawn = last;
            int snap = Math.round(last / (float) width) * width;
            if (Math.abs(last - snap) <= 3) return drawn = last;
            // During a launcher snap the velocity is already decaying by the
            // time the next frame is drawn. Taper the lead near the landing
            // page instead of running past the icon and then waiting for it.
            boolean landing = velocity * (snap - last) > 0 && Math.abs(last - snap) < width * .30f;
            float lead = samples == 1 ? 7f : Math.max(1f, 13f - cadence) + Math.min(12f, age);
            if (landing) lead *= .28f;
            // Do not jump a second time on the first repeated sample.
            if (samples <= 2 && cadence > 12f) lead = Math.min(7f, lead);
            float limit = Math.min(width * .036f, Math.abs(velocity) * lead);
            float target = last + Math.copySign(limit, velocity);
            // Integrate in display time; small discrepancies in sample timing
            // should not turn into a short frame followed by a double step.
            if (samples >= 3 && step > 0 && step <= 23 && age <= 20f) {
                float steady = drawn + velocity * step;
                float error = target - steady;
                float tolerance = Math.min(width * .023f, width * .004f + Math.abs(velocity) * 13f);
                if (Math.abs(error) < tolerance) {
                    float gain = landing ? .68f : Math.min(.78f, .15f + .50f * Math.abs(error) / tolerance);
                    target = steady + gain * error;
                }
            }
            if (samples > 1) target = velocity > 0 ? Math.max(target, drawn) : Math.min(target, drawn);
            if ((last - snap) * (target - snap) < 0f) target = snap;
            return drawn = target;
        }

        int position() { return last; }

        boolean settled(double now, int width) {
            int snap = Math.round(last / (float) width);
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
                       Rect appStart, int w, int token, Motion motion, int period) {
        long began = SystemClock.uptimeMillis();
        Rect bounds = new Rect();
        boolean valid = false;
        boolean pageMoved = false, iconMoved = false;
        try {
            while (token == generation) {
                long sampledAt = SystemClock.uptimeMillis();
                if (sampledAt - began >= 2500L) break;
                long queryStart = System.nanoTime();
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
                long end = System.nanoTime();
                // Use the display timebase for sample and frame timestamps.
                motion.observe(x, (end - Math.min(4_000_000L, (end - queryStart) / 2)) / 1e6);
                if (motion.settled(end / 1e6, w)) {
                    valid = true;
                    break;
                }
                // At touch down the display can still report its idle 60 Hz
                // rate. Keep a short burst only until the first few samples.
                int interval = t - began < 110L ? Math.min(period, 5) : period;
                if (!pageMoved && !iconMoved && t - began > 250L) interval = 16;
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
                if (settled) listener.position(motion.position());
                listener.finished(settled);
            });
        }
    }
}
