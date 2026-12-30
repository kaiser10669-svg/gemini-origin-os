package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.HomeLoopGesture.*;

public final class HomeLoopGestureTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) {
        // Stable insets accepted in 6.11.1 must work even on an offset workspace.
        for (int w : new int[]{720, 1080, 1260, 1440}) {
            for (int side : new int[]{FIRST, LAST}) {
                int dx = side * (w / 45);
                int base = 62;
                int left = base + w / 20 + dx, right = base + w - w / 20 + dx;
                int offset = centerOffset(left, right, 1800, base, w, 2100, true);
                check(offset == dx && Math.abs(offset) > w / 200, "legacy resting offset");
                check(centerOffset(left, right, 1800, base, w, 2100, false) == NO_CENTER, "invisible");
                check(centerOffset(left, right, 900, base, w, 2100, true) == NO_CENTER, "miniature");
                check(centerOffset(left + side * w / 20, right + side * w / 20, 1800,
                        base, w, 2100, true) == NO_CENTER, "off edge");
                StableEdge stable = new StableEdge();
                check(stable.sample(side, dx, w, 0) == MIDDLE, "first wide frame");
                check(stable.sample(side, dx + 6, w, 32) == MIDDLE, "still rebounding");
                check(stable.sample(side, dx, w, 64) == MIDDLE, "new position");
                check(stable.sample(side, dx, w, 96) == side, "steady offset");
                check(stable.sample(-side, -dx, w, 120) == MIDDLE, "other edge resets");
                check(stable.sample(side, 0, w, 150) == side, "exact center fast path");
                for (boolean feed : new boolean[]{true, false}) {
                    EdgeReturn ret = new EdgeReturn();
                    ret.start(side, feed, 450);
                    int r1 = ret.check(20, true, true, stable.sample(side, dx, w, 20));
                    check(r1 > 0, "waiting for steady offset");
                    int r2 = ret.check(52, true, true, stable.sample(side, dx, w, 52));
                    check(r2 == 20, "first steady sample");
                    int r3 = ret.check(72, true, true, stable.sample(side, dx, w, 72));
                    check(r3 == EdgeReturn.READY, "stable return after pull");
                    stable.reset();
                }
            }
        }

        // Fast Landing confirmation (both exact-center fast path and non-exact settle).
        HomeLoopGesture g = new HomeLoopGesture();
        Landing l = new Landing();
        for (int target : new int[]{FIRST, LAST}) {
            l.start(target, 1000);
            check(l.check(-target, true, false, 1016) == 14, "source not destination");
            check(l.check(MIDDLE, true, false, 1030) == 14, "transition");
            check(l.check(target, true, false, 1044) == 14, "confirm twice if off-center");
            check(l.check(target, true, false, 1057) == 1, "briefly visible");
            check(l.check(MIDDLE, true, false, 1058) == 14, "movement resets confirmation");
            check(l.check(target, true, false, 1072) == 14, "new sample");
            check(l.check(target, true, false, 1086) == Landing.CONFIRMED && !l.pending(), "ready");
            check(l.check(target, true, false, 1110) == Landing.CANCELLED, "no double completion");

            // Exact-center fast path confirms in 1 sample once >= 12ms elapsed.
            l.start(target, 1500);
            check(l.check(target, true, true, 1516) == Landing.CONFIRMED && !l.pending(), "exact center fast land");

            l.start(target, 2000);
            check(l.check(target, false, false, 2016) == Landing.CANCELLED && !l.pending(), "grid changed");
            l.start(target, 3000);
            check(l.check(target, true, false, 3551) == Landing.CANCELLED && !l.pending(), "deadline");
            l.start(target, 4000);
            l.reset();
            check(l.check(target, true, false, 4100) == Landing.CANCELLED, "away");
        }

        // Fast scan delays and calibrated pitch.
        check(scanDelay(13, 1260, 15108, 15108) == 25 && scanDelay(13, 1260, 15108, 0) == 25, "quick settle at end");
        check(scanDelay(13, 1260, 15108, 1259) == 90 && scanDelay(13, 1260, 15108, 15198) == 90, "middle scan delay");
        check(expectedLastX(13, 1260, 15108) == 15108, "calibrated 13-page Vivo pitch");
        check(expectedLastX(13, 1260, -1) == 15120, "nominal pitch when uncalibrated");
        check(expectedLastX(13, 1260, 5000) == 15120, "reject implausible calibrated value");

        // EdgeReturn guards (used on HiBoard return).
        EdgeReturn f = new EdgeReturn();
        check(f.check(1, true, true, FIRST) == EdgeReturn.CANCEL, "no feed request");
        f.start(FIRST, true, 750);
        check(f.check(35, true, false, MIDDLE) > 0, "missing workspace");
        check(f.check(180, true, true, MIDDLE) > 0, "first page still arriving");
        check(f.check(210, true, true, FIRST) == 20, "first centered sample");
        check(f.check(220, true, true, FIRST) == 10, "do not accept early focus event");
        check(f.check(225, true, false, FIRST) > 0, "transient grid resize resets sample");
        check(f.check(250, true, true, FIRST) == 20, "original width restored");
        check(f.check(270, true, true, FIRST) == EdgeReturn.READY && !f.pending(), "ready once");
        check(f.check(300, true, true, FIRST) == EdgeReturn.CANCEL, "no replay");
        f.start(FIRST, true, 1200);
        check(f.check(605, true, true, FIRST) > 0 && f.check(625, false, true, FIRST) == EdgeReturn.READY, "feed tolerates refreshed launcher windowId");
        f.start(FIRST, false, 1250);
        check(f.check(635, true, true, FIRST) > 0 && f.check(655, false, true, FIRST) == EdgeReturn.CANCEL, "non-feed different window cancels");
        f.start(FIRST, true, 1300);
        check(f.check(1180, true, true, LAST) == EdgeReturn.CANCEL, "wrong page");
        f.start(FIRST, true, 1500);
        check(f.check(1490, true, true, FIRST) > 0 && f.check(1510, true, true, FIRST) == EdgeReturn.CANCEL, "deadline during settling");
        f.start(FIRST, true, 1750);
        check(f.check(1750, true, false, MIDDLE) == EdgeReturn.CANCEL, "deadline on missing workspace");
        f.start(FIRST, true, 2000);
        f.reset();
        check(!f.pending() && f.check(1840, true, true, FIRST) == EdgeReturn.CANCEL, "away or locked");

        // Hold delay + pull across widths and page counts.
        for (int edge : new int[]{LAST, FIRST}) {
            int base = edge == LAST ? 15108 : 0;
            check(!g.pull(edge, 13, 1260, 15108, base + edge * 350, 1000), "outward drag on vivo");
            check(g.isArmed(1100) && g.currentPeak() == 350, "armed during drag");
            check(g.holdDelay(edge, MIDDLE, true, 1210) == 1191, "preserve clipped page during pause");
            check(g.holdDelay(edge, edge, true, 1340) > 0, "still holding even when centered");
            check(g.pull(edge, 13, 1260, 15108, base + edge * 36, 1550), "release after a pause");
            check(g.holdDelay(edge, edge, true, 1600) == 0, "consume only once");
            for (int cause = 0; cause < 3; ++cause) {
                g.pull(edge, 13, 1260, 15108, base + edge * 350, 3000);
                check(g.holdDelay(edge, cause == 1 ? -edge : MIDDLE, cause != 0, cause == 2 ? 4401 : 3210) == 0, "discard stale hold");
                check(!g.pull(edge, 13, 1260, 15108, base, 4450), "no late wrap");
            }
        }

        for (int n : new int[]{0, 1, 31, 1000000}) {
            check(steps(FIRST, n) == 0 && steps(LAST, n) == 0, "unsupported count");
        }
        for (int w : new int[]{720, 1080, 1260, 1440}) {
            for (int n = 2; n <= MAX_PAGES; n++) {
                check(steps(FIRST, n) == n - 1 && steps(LAST, n) == 1 - n && steps(MIDDLE, n) == 0, "steps");
                int last = (w - 1) * (n - 1);
                for (int edge : new int[]{FIRST, LAST}) {
                    int base = edge == FIRST ? 0 : last;
                    check(!g.pull(edge, n, w, last, base, 10), "rest");
                    check(!g.pull(edge, n, w, last, base + edge * w / 25, 20), "jitter");
                    check(!g.pull(edge, n, w, last, base, 30), "small recoil");
                    check(!g.pull(edge, n, w, last, base + edge * w / 5, 40), "no jump during drag");
                    check(g.pull(edge, n, w, last, base, 160), "rebound");
                    check(!g.pull(edge, n, w, last, base, 200), "no second jump");
                    g.pull(edge, n, w, last, base + edge * w / 7, 400);
                    check(!g.pull(edge, n, w, last, base, 2500), "abandon old pull");
                    g.pull(edge, n, w, last, base + edge * w / 7, 3000);
                    g.reset();
                    check(!g.pull(edge, n, w, last, base, 3100), "away or locked");
                    check(!g.pull(edge, n, w, last, base - edge * w / 2, 3200), "ordinary swipe");
                }
            }
        }

        // NEW: Early rebound triggers immediately on finger release (does not wait for outside <= w/12).
        check(!g.pull(LAST, 13, 1260, 15108, 15364, 1000), "vivo drag peak +256");
        check(g.pull(LAST, 13, 1260, 15108, 15308, 1030), "early rebound triggers immediately at +200");
        check(!g.pull(LAST, 13, 1260, 15108, 15108, 1150), "no duplicate trigger at rest");

        // NEW: Gentle quick flick (~5% of width) registers cleanly with calibrated lastRestX.
        check(!g.pull(LAST, 13, 1260, 15108, 15172, 2000), "gentle flick peak +64");
        check(g.pull(LAST, 13, 1260, 15108, 15135, 2050), "gentle flick rebound triggers");

        // NEW: Strong confident swipe (> width/2) is NOT discarded.
        check(!g.pull(LAST, 4, 1260, 3780, 4520, 3000), "strong swipe +740");
        check(g.pull(LAST, 4, 1260, 3780, 4340, 3040), "strong swipe rebound triggers");

        // NEW: Coalesced-event rescue via consumeArmed.
        check(!g.pull(FIRST, 4, 1260, 3780, -180, 4000), "arm first edge");
        check(g.isArmed(4120) && g.consumeArmed(4120) == 180, "consumeArmed rescues coalesced release");
        check(!g.isArmed(4130) && g.consumeArmed(4130) == 0, "consumeArmed only once");

        // NEW: Chained-swipe edge inference without false positives on arrival overshoot.
        check(inferEdgeFromOverscroll(4, 1260, 3780, -35, false) == MIDDLE, "ignore passive arrival overshoot");
        check(inferEdgeFromOverscroll(4, 1260, 3780, 3815, false) == MIDDLE, "ignore passive right overshoot");
        check(inferEdgeFromOverscroll(4, 1260, 3780, -130, false) == FIRST, "strong overscroll from middle infers FIRST");
        check(inferEdgeFromOverscroll(4, 1260, 3780, 3910, false) == LAST, "strong overscroll from middle infers LAST");
        check(inferEdgeFromOverscroll(4, 1260, 3780, -65, true) == FIRST, "recently near edge infers FIRST quickly");
        check(inferEdgeFromOverscroll(4, 1260, 3780, 3845, true) == LAST, "recently near edge infers LAST quickly");

        // NEW: Page deformation & early-rebound detection used by ReboundWatch.
        check(!isPageVisiblyDeformed(0, 1260, 0, 1260, true), "page at rest");
        check(isPageVisiblyDeformed(0, 1180, 0, 1260, true), "page compressed during pull");
        check(isPageVisiblyDeformed(-45, 1215, 0, 1260, true), "page shifted during pull");
        check(pageDeformation(0, 1100, 0, 1260, true) == 160, "span loss measured");
        check(!isReboundingFromPeak(160, 155, 1260), "tiny jitter while holding does not trigger");
        check(isReboundingFromPeak(160, 120, 1260), "early rebound triggers at 25% drop");
        check(isReboundingFromPeak(80, 4, 1260), "return to rest triggers");

        // NEW: Signed outward live-drag displacement & 1:1 visual un-rubberband mapping.
        check(outwardBoundsDisplacement(LAST, 0, 1240, 0, 3168, 0, 1440, 0, 3168, 1440, true) == 200, "LAST outward drag LEFT");
        check(outwardBoundsDisplacement(LAST, 200, 1440, 0, 3168, 0, 1440, 0, 3168, 1440, true) == -200, "LAST inward drag RIGHT rejected");
        check(outwardBoundsDisplacement(FIRST, 200, 1440, 0, 3168, 0, 1440, 0, 3168, 1440, true) == 200, "FIRST outward drag RIGHT");
        check(outwardBoundsDisplacement(FIRST, 0, 1240, 0, 3168, 0, 1440, 0, 3168, 1440, true) == -200, "FIRST inward drag LEFT rejected");
        check(outwardBoundsDisplacement(LAST, 0, 1240, 40, 3100, 0, 1440, 0, 3168, 1440, true) == INVALID_BOUNDS, "vertical pinch/edit rejected");
        check(mapOverscrollToVisualPx(0, 1440) == 0f, "zero overscroll -> zero visual");
        float mapped = mapOverscrollToVisualPx(250, 1440);
        check(mapped > 580f && mapped < 750f, "snappy 1:1 visual mapping for finger drag");
        check(mapOverscrollToVisualPx(900, 1440) == 1440f, "visual mapping clamps to screen width");
        check(liveDragCommitThreshold(1440) == 34 && liveDragCommitThreshold(1080) == 25, "snappy live drag commit threshold");

        // Real Vivo trace still passes cleanly.
        check(!g.pull(LAST, 13, 1260, 15108, 15245, 5000), "vivo starts");
        check(!g.pull(LAST, 13, 1260, 15108, 15364, 5100), "vivo drag");
        check(g.pull(LAST, 13, 1260, 15108, 15155, 5320), "vivo release");
        check(!g.pull(LAST, 13, 1260, 15108, 15108, 5540), "vivo settled");

        // HiBoard feed entry & commit checks.
        check(enteringFeed(1260, 701, -559, -1), "vivo feed opens");
        check(!committedFeedSwipe(1260, 1036, 0), "short cancelled swipe");
        check(!committedFeedSwipe(1260, 200, 600), "vertical motion in cards");
        check(committedFeedSwipe(1260, 701, 0), "deliberate pull");
        check(committedFeedSwipe(1260, -24, -1), "fast rebound");
        check(!enteringFeed(1260, 0, -1, -1), "idle feed");
        check(!enteringFeed(1260, 701, -559, 580), "card scroll");
        check(!enteringFeed(1260, 50, -60, 0), "motion in open feed");
        check(!enteringFeed(1260, 1072, 188, 0), "closing feed");

        // NEW: Visual transition vertical crop (excludes status bar & live dock).
        int[] crop1 = cropVertical(2800, 110, 2320, 2340, 100);
        check(crop1[0] == 110 && crop1[1] == 2320, "exact workspace page bounds above dock");
        int[] crop2 = cropVertical(2800, 0, 2800, 2350, 105);
        check(crop2[0] == 105 && crop2[1] == 2350, "dock node clamps full-screen workspace");
        int[] crop3 = cropVertical(2800, 0, 2800, 0, 105);
        check(crop3[0] == 105 && crop3[1] == 2380, "safe 85% dock fallback when hotseat hidden");

        // NEW: seamless continuous dual-page slide positions.
        for (int from : new int[]{LAST, FIRST}) {
            float[] start = slidePositions(from, 0f, 1260, 120);
            float[] mid = slidePositions(from, 0.5f, 1260, 120);
            float[] end = slidePositions(from, 1f, 1260, 120);
            if (from == LAST) {
                check(Math.abs(start[0] - (-120f)) < 0.01f && Math.abs(start[1] - 1140f) < 0.01f, "LAST->FIRST start");
                check(Math.abs(mid[1] - mid[0] - 1260f) < 0.01f, "LAST->FIRST contiguous mid");
                check(Math.abs(end[0] - (-1260f)) < 0.01f && Math.abs(end[1]) < 0.01f, "LAST->FIRST end");
            } else {
                check(Math.abs(start[0] - 120f) < 0.01f && Math.abs(start[1] - (-1140f)) < 0.01f, "FIRST->LAST start");
                check(Math.abs(mid[0] - mid[1] - 1260f) < 0.01f, "FIRST->LAST contiguous mid");
                check(Math.abs(end[0] - 1260f) < 0.01f && Math.abs(end[1]) < 0.01f, "FIRST->LAST end");
            }
        }

        System.out.println("PASS " + checks + " launcher loop checks");
    }
}
