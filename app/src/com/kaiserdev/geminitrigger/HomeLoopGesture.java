package com.kaiserdev.geminitrigger;

/** Pure gesture, edge-tracking, and wrap-slide math for OriginOS infinite desktops. */
final class HomeLoopGesture {
    static final int FIRST = -1, LAST = 1, MIDDLE = 0;
    static final int MAX_PAGES = 30;
    static final int NO_CENTER = Integer.MIN_VALUE;
    static final int INVALID_BOUNDS = Integer.MIN_VALUE;
    private static final long PULL_MS = 1400L;

    private int peak;
    private long started;
    private long lastPeakAt;

    static boolean supported(int count) { return count >= 2 && count <= MAX_PAGES; }

    /**
     * OriginOS page pitch can be 1..2 px less than the workspace width (e.g. 1259 on a 1260px screen).
     * Use the real calibrated resting scrollX on the last page when available and plausible.
     */
    static long expectedLastX(int count, int width, long calibratedLastX) {
        if (!supported(count) || width < 240) return 0L;
        long nominal = (long) (count - 1) * width;
        long minValid = (long) (count - 1) * (width - 4);
        long maxValid = nominal + 4L;
        if (calibratedLastX >= minValid && calibratedLastX <= maxValid) return calibratedLastX;
        return nominal;
    }

    static long outwardOffset(int edge, int count, int width, long calibratedLastX, int x) {
        if (edge == FIRST) return -(long) x;
        if (edge == LAST) return (long) x - expectedLastX(count, width, calibratedLastX);
        return 0L;
    }

    static int armThreshold(int width) {
        return Math.max(28, width / 22);
    }

    static int dropThreshold(int width) {
        return Math.max(14, width / 64);
    }

    /**
     * Allow instant wrap detection on rapid chained swipes (e.g. Page N-1 -> Page N -> wrap)
     * even before the asynchronous Accessibility scan promotes edge from MIDDLE.
     * Uses a stricter threshold when we did not recently observe rest near an edge so
     * normal OverScroller arrival overshoot never false-triggers.
     */
    static int inferEdgeFromOverscroll(int count, int width, long calibratedLastX, int x, boolean recentlyNearEdge) {
        if (!supported(count) || width < 240) return MIDDLE;
        int thr = recentlyNearEdge ? armThreshold(width) : Math.max(48, width / 12);
        long leftOut = -(long) x;
        if (leftOut >= thr && leftOut <= (long) width * 2L) return FIRST;
        long rightOut = (long) x - expectedLastX(count, width, calibratedLastX);
        if (rightOut >= thr && rightOut <= (long) width * 2L) return LAST;
        return MIDDLE;
    }

    static boolean isNearEdgeScroll(int count, int width, long calibratedLastX, int x) {
        if (!supported(count) || width < 240) return false;
        int margin = Math.max(24, width / 24);
        long lastX = expectedLastX(count, width, calibratedLastX);
        return Math.abs((long) x) <= margin || Math.abs(lastX - x) <= margin;
    }

    // 6.11.1 accepted a small offset, e.g. asymmetric insets or rounding on
    // the last desktop. Compare against the actual workspace, not screen zero.
    static int centerOffset(int left, int right, int height, int workspaceLeft,
                            int width, int workspaceHeight, boolean visible) {
        if (!visible || width < 240 || workspaceHeight <= 0 || height <= workspaceHeight / 2
                || right - left <= width * .88f) return NO_CENTER;
        int offset = left + (right - left) / 2 - (workspaceLeft + width / 2);
        return Math.abs((long) offset) <= width / 24 ? offset : NO_CENTER;
    }

    static int pageDeformation(int left, int right, int workspaceLeft, int width, boolean visible) {
        if (!visible || width < 240) return -1;
        int span = right - left;
        int spanLoss = Math.max(0, width - span);
        int centerShift = Math.abs(left + span / 2 - (workspaceLeft + width / 2));
        return Math.max(spanLoss, centerShift);
    }

    static boolean isPageVisiblyDeformed(int left, int right, int workspaceLeft, int width, boolean visible) {
        int deform = pageDeformation(left, right, workspaceLeft, width, visible);
        return deform < 0 || deform > Math.max(8, width / 80);
    }

    /**
     * Triggers as soon as the overscroll spring begins retracting after finger lift,
     * eliminating visible rubber-band bounce-back before the seamless slide starts.
     */
    static boolean isReboundingFromPeak(int peakDeform, int curDeform, int width) {
        if (width < 240 || curDeform < 0) return false;
        int minPeak = Math.max(18, width / 56);
        if (peakDeform < minPeak) return false;
        int restTol = Math.max(10, width / 72);
        if (curDeform <= restTol) return true;
        int drop = peakDeform - curDeform;
        return drop >= Math.max(8, width / 120) && curDeform <= peakDeform * 90 / 100;
    }

    /**
     * Signed outward displacement of an edge page in screen pixels during live finger drag.
     * Positive = dragging outward past the edge (toward the wrapped opposite page).
     * Negative = dragging inward toward an adjacent normal page (must never show wrap overlay).
     * INVALID_BOUNDS = vertical shift, pinch/edit scale, or invisible page.
     */
    static int outwardBoundsDisplacement(int edge, int left, int right, int top, int bottom,
                                         int baseLeft, int baseRight, int baseTop, int baseBottom,
                                         int width, boolean visible) {
        if (!visible || width < 240 || (edge != FIRST && edge != LAST)) return INVALID_BOUNDS;
        if (Math.abs(top - baseTop) > 6 || Math.abs(bottom - baseBottom) > 6) return INVALID_BOUNDS;
        int movedRight = left - baseLeft;
        int movedLeft = baseRight - right;
        if (edge == FIRST) {
            if (movedLeft > 8 && movedLeft > movedRight) return -movedLeft;
            return Math.max(0, movedRight);
        } else {
            if (movedRight > 8 && movedRight > movedLeft) return -movedRight;
            return Math.max(0, movedLeft);
        }
    }

    /**
     * Maps OriginOS damped rubber-band overscroll (~0.48x finger displacement on Vivo)
     * back to natural 1:1 visual page translation for seamless finger-following.
     */
    static float mapOverscrollToVisualPx(int rawOutPx, int width) {
        if (rawOutPx <= 0 || width < 240) return 0f;
        float norm = Math.min(1f, rawOutPx / (width * 0.30f));
        float gain = 2.15f + 0.50f * norm;
        return Math.min(width, rawOutPx * gain);
    }

    static int liveDragCommitThreshold(int width) {
        return Math.max(22, width / 42);
    }

    // Only fall back to the wider region for a stationary edge. Comparing to
    // the first sample prevents a slowly moving page from passing the gate.
    static final class StableEdge {
        private int edge, offset, width;
        private long since;

        void reset() { edge = MIDDLE; }

        int sample(int page, int delta, int w, long now) {
            if (page == MIDDLE || delta == NO_CENTER || w < 240 || Math.abs((long) delta) > w / 24) {
                reset();
                return MIDDLE;
            }
            if (Math.abs(delta) <= Math.max(3, w / 200)) {
                reset();
                return page;
            }
            if (page != edge || w != width || now < since || Math.abs(delta - offset) > Math.max(2, w / 500)) {
                edge = page;
                offset = delta;
                width = w;
                since = now;
            }
            return now - since >= 32L ? page : MIDDLE;
        }
    }

    // Tracks arrival of the real launcher page underneath the smooth wrap transition.
    // Confirms immediately on an exact centered match or after a short settle check.
    static final class Landing {
        static final int CONFIRMED = 0, CANCELLED = -1;
        private int target;
        private long began, seenAt;

        void start(int destination, long now) {
            target = destination;
            began = now;
            seenAt = -1;
        }

        void reset() { target = MIDDLE; }
        boolean pending() { return target != MIDDLE; }
        int target() { return target; }

        int check(int found, boolean sameGrid, long now) {
            return check(found, sameGrid, false, now);
        }

        int check(int found, boolean sameGrid, boolean exactCenter, long now) {
            long elapsed = now - began;
            if (!pending() || !sameGrid || elapsed < 0 || elapsed > 550) {
                reset();
                return CANCELLED;
            }
            if (found != target) {
                seenAt = -1;
                return 14;
            }
            if (exactCenter && elapsed >= 12) {
                reset();
                return CONFIRMED;
            }
            if (seenAt < 0) seenAt = now;
            if (now - seenAt < 14) return (int) (14 - (now - seenAt));
            reset();
            return CONFIRMED;
        }
    }

    static int scanDelay(int pages, int width, int x) {
        return scanDelay(pages, width, -1L, x);
    }

    static int scanDelay(int pages, int width, long calibratedLastX, int x) {
        if (width < 240 || !supported(pages)) return 90;
        long end = expectedLastX(pages, width, calibratedLastX);
        int near = Math.max(24, width / 24);
        return Math.abs((long) x) <= near || Math.abs(end - x) <= pages + near ? 25 : 90;
    }

    // Fast readiness check after dismissing HiBoard or waiting for a transient window return.
    static final class EdgeReturn {
        private int source;
        private boolean fromFeed;
        static final int READY = 0, CANCEL = -1;
        private long deadline, firstSeen = -1;

        void start(int edge, boolean feed, long until) {
            source = edge;
            fromFeed = feed;
            deadline = until;
            firstSeen = -1;
        }

        boolean feed() { return pending() && fromFeed; }
        void reset() { deadline = 0; firstSeen = -1; }
        boolean pending() { return deadline != 0; }

        int check(long now, boolean sameWindow, boolean sameGrid, int page) {
            if (!pending() || now >= deadline || (!sameWindow && !fromFeed) || page == -source || (!sameGrid && !fromFeed)) {
                reset();
                return CANCEL;
            }
            if (!sameGrid || page != source) {
                firstSeen = -1;
                return 24;
            }
            if (firstSeen < 0) firstSeen = now;
            if (now - firstSeen < 20) return (int) (20 - (now - firstSeen));
            reset();
            return READY;
        }
    }

    static int steps(int edge, int count) {
        if (!supported(count)) return 0;
        return edge == FIRST ? count - 1 : edge == LAST ? 1 - count : 0;
    }

    void reset() { peak = 0; started = 0; lastPeakAt = 0; }

    boolean isArmed(long now) {
        return peak > 0 && now >= started && now - started <= PULL_MS;
    }

    int currentPeak() { return peak; }

    long lastPeakAt() { return lastPeakAt; }

    /** Consume an armed pull when high-frequency bounds tracking sees the page rebound to rest. */
    int consumeArmed(long now) {
        if (!isArmed(now)) {
            reset();
            return 0;
        }
        int p = peak;
        reset();
        return p;
    }

    // During a held pull the launcher scales the page and reports neither edge.
    // Keep the original edge until a rebound, a different grid/page or expiry.
    int holdDelay(int edge, int found, boolean sameGrid, long now) {
        long elapsed = now - started;
        if (peak == 0 || !sameGrid || edge == MIDDLE || found == -edge
                || elapsed < 0 || elapsed > PULL_MS) {
            reset();
            return 0;
        }
        return (int) (PULL_MS - elapsed + 1);
    }

    boolean pull(int edge, int count, int width, int x, long now) {
        return pull(edge, count, width, -1L, x, now);
    }

    /**
     * Detects an intentional outward pull and triggers immediately on the first clear rebound
     * frame (rather than waiting for full spring-back to zero).
     */
    boolean pull(int edge, int count, int width, long calibratedLastX, int x, long now) {
        if (steps(edge, count) == 0 || width < 240) { reset(); return false; }
        long outside = outwardOffset(edge, count, width, calibratedLastX, x);
        if (outside < -width / 12 || outside > (long) width * 2L || now < started) {
            reset();
            return false;
        }
        if (peak > 0 && now - started > PULL_MS) reset();
        int arm = armThreshold(width);
        if (outside >= arm && outside > peak) {
            if (peak == 0) started = now;
            peak = (int) outside;
            lastPeakAt = now;
        }
        if (peak == 0) return false;
        int drop = dropThreshold(width);
        boolean released = (peak - outside) >= drop && (outside <= (long) peak * 4L / 5L || outside <= width / 10);
        if (!released) return false;
        reset();
        return true;
    }

    // HiBoard slides from width to zero. A vertical card scroll or an
    // already open feed must never be treated as a fresh desktop gesture.
    static boolean enteringFeed(int width, int x, int dx, int dy) {
        return width >= 240 && Math.abs((long) dy) < width / 16
                && dx < -width / 24 && x >= -width / 10 && x <= width * 9 / 10
                && (long) x - dx >= width * 3 / 4 && (long) x - dx <= width * 11 / 10;
    }

    static boolean committedFeedSwipe(int width, int x, int dy) {
        return width >= 240 && Math.abs((long) dy) < width / 16
                && x >= -width / 10 && x <= width * 3 / 4;
    }

    /**
     * Computes the vertical workspace slice [top, bottom] for the seamless wrap overlay,
     * leaving the live status bar above and live dock/hotseat below completely untouched.
     */
    static int[] cropVertical(int screenH, int pageTop, int pageBottom, int dockTop, int statusFallback) {
        if (screenH <= 0) return new int[]{0, 0};
        int top = (pageTop > 0 && pageTop < screenH / 3)
                ? pageTop
                : Math.max(0, Math.min(statusFallback, screenH / 8));
        int bottom = (pageBottom > top + screenH / 3 && pageBottom <= screenH) ? pageBottom : screenH;
        if (dockTop > top + screenH / 2 && dockTop < bottom) {
            bottom = dockTop;
        } else if (dockTop <= 0 && bottom >= screenH * 96 / 100) {
            // Fallback guard if launcher exposes full-screen workspace height without a separate hotseat node.
            bottom = Math.min(bottom, screenH * 85 / 100);
        }
        if (bottom <= top + screenH / 4) {
            top = Math.max(0, Math.min(statusFallback, screenH / 8));
            bottom = Math.max(top + 1, screenH * 85 / 100);
        }
        return new int[]{top, bottom};
    }

    /**
     * Computes seamless continuous adjacent page X offsets [fromX, toX] for a wrap transition.
     * - fromEdge == LAST (swiping LEFT -> FIRST): from glides left to -width, to enters from +width to 0.
     * - fromEdge == FIRST (swiping RIGHT -> LAST): from glides right to +width, to enters from -width to 0.
     */
    static float[] slidePositions(int fromEdge, float progress, int width, int initialPullPx) {
        float p = Math.max(0f, Math.min(1f, progress));
        float init = Math.max(0f, Math.min(width * 0.28f, initialPullPx));
        if (fromEdge == LAST) {
            float fromX = -init + (-width + init) * p;
            return new float[]{fromX, fromX + width};
        }
        if (fromEdge == FIRST) {
            float fromX = init + (width - init) * p;
            return new float[]{fromX, fromX - width};
        }
        return new float[]{0f, 0f};
    }
}
