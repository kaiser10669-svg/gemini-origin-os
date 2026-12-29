package com.kaiserdev.geminitrigger;

/** A page must already be at rest at an end before an outward pull can arm a wrap. */
final class HomeLoopGesture {
    static final int FIRST = -1, LAST = 1, MIDDLE = 0;
    static final int MAX_PAGES = 30;
    private int peak;
    private long started;

    static boolean supported(int count) { return count >= 2 && count <= MAX_PAGES; }

    static final int NO_CENTER = Integer.MIN_VALUE;

    // 6.11.1 accepted a small offset, e.g. asymmetric insets or rounding on
    // the last desktop. Compare against the actual workspace, not screen zero.
    static int centerOffset(int left, int right, int height, int workspaceLeft,
                            int width, int workspaceHeight, boolean visible) {
        if (!visible || width < 240 || workspaceHeight <= 0 || height <= workspaceHeight / 2
                || right - left <= width * .88f) return NO_CENTER;
        int offset = left + (right - left) / 2 - (workspaceLeft + width / 2);
        return Math.abs((long) offset) <= width / 24 ? offset : NO_CENTER;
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
            return now - since >= 40L ? page : MIDDLE;
        }
    }

    // A native command may finish immediately or be animated by the launcher.
    // Confirm arrival twice, and stop waiting even on a broken launcher.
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

        int check(int found, boolean sameGrid, long now) {
            long elapsed = now - began;
            if (!pending() || !sameGrid || elapsed < 0 || elapsed > 850) {
                reset();
                return CANCELLED;
            }
            if (found != target) {
                seenAt = -1;
                return 85;
            }
            if (seenAt < 0) seenAt = now;
            if (now - seenAt < 48) return (int)(48 - (now - seenAt));
            reset();
            return CONFIRMED;
        }
    }

    static int scanDelay(int pages, int width, int x) {
        if (width < 240 || !supported(pages)) return 210;
        long end = (long)width * (pages - 1);
        return Math.abs((long)x) <= width / 48 || Math.abs(end - x) <= pages + width / 48 ? 70 : 210;
    }

    // Overscroll and HiBoard can both leave the source page clipped or moving.
    // Wait for two centered samples of the original edge before issuing a scroll.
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
            if (!pending() || now >= deadline || !sameWindow || page == -source || (!sameGrid && !fromFeed)) {
                reset();
                return CANCEL;
            }
            if (!sameGrid || page != source) {
                firstSeen = -1;
                return 42;
            }
            if (firstSeen < 0) firstSeen = now;
            if (now - firstSeen < 42) return (int)(42 - (now - firstSeen));
            reset();
            return READY;
        }
    }

    static int steps(int edge, int count) {
        if (!supported(count)) return 0;
        return edge == FIRST ? count - 1 : edge == LAST ? 1 - count : 0;
    }

    void reset() { peak = 0; started = 0; }

    private static final long PULL_MS = 1400L;

    // During a held pull the launcher scales the page and reports neither edge.
    // Keep the original edge until a rebound, a different grid/page or expiry.
    // A timer alone must never initiate a transition.
    int holdDelay(int edge, int found, boolean sameGrid, long now) {
        long elapsed = now - started;
        if (peak == 0 || !sameGrid || edge == MIDDLE || found == -edge
                || elapsed < 0 || elapsed > PULL_MS) {
            reset();
            return 0;
        }
        return (int)(PULL_MS - elapsed + 1);
    }

    // OriginOS reports zero maxScrollX. Its page pitch can be one pixel less
    // than the screen width. Ignore small offsets and require a rebound.
    boolean pull(int edge, int count, int width, int x, long now) {
        if (steps(edge, count) == 0 || width < 240) { reset(); return false; }
        long outside = edge == FIRST ? -(long)x : (long)x - (long)(count - 1) * width;
        if (outside < -width / 12 || outside > width / 2 || now < started) {
            reset();
            return false;
        }
        if (peak > 0 && now - started > PULL_MS) reset();
        if (outside >= width / 16 && outside > peak) {
            if (peak == 0) started = now;
            peak = (int)outside;
        }
        if (peak == 0 || peak - outside < width / 32 || outside > width / 12) return false;
        reset();
        return true;
    }

    // HiBoard slides from width to zero. A vertical card scroll or an
    // already open feed must never be treated as a fresh desktop gesture.
    static boolean enteringFeed(int width, int x, int dx, int dy) {
        return width >= 240 && Math.abs((long)dy) < width / 16
                && dx < -width / 24 && x >= -width / 10 && x <= width * 9 / 10
                && (long)x - dx >= width * 3 / 4 && (long)x - dx <= width * 11 / 10;
    }

    static boolean committedFeedSwipe(int width, int x, int dy) {
        return width >= 240 && Math.abs((long)dy) < width / 16
                && x >= -width / 10 && x <= width * 2 / 3;
    }
}
