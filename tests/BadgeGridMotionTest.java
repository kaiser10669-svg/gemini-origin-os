package com.kaiserdev.geminitrigger;

public final class BadgeGridMotionTest {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void grid() {
        float dp = 582f / 360;
        BadgeRows rows = new BadgeRows(dp);
        // 4 columns. Same position on another page is not a row reference.
        rows.add(582, 91, 737, 128, 150);
        rows.add(0, 91, 723, 128, 150);
        rows.add(0, 357, 723, 128, 150);
        int y = rows.alignedTop(0, 490, 737, 86, 86, false);
        HomeBadgeOverlayController.BadgeItem badge = HomeBadgeOverlayController.placeBadge(
                490, y, 86, 582, dp, true, new HomeBadgeOverlayController.BadgeSource(1, "app"), 1, 0);
        check(Math.round(badge.cx) == 526 && Math.round(badge.cy) == 742, "folder on the app row");
        check(rows.alignedTop(582, 490, 737, 86, 86, true) == 737, "page isolation");
        check(rows.alignedTop(-582, 490, 737, 86, 86, true) == 722, "standalone compact preview");
        check(rows.alignedTop(-582, 490, 737, 86, 86, false) == 737, "unknown standalone icon");
        check(rows.alignedTop(0, 490, 723, 128, 150, true) == 723, "full cell already aligned");
        check(rows.alignedTop(0, 490, 737, 220, 220, true) == 737, "large folder");
        check(rows.alignedTop(0, 490, 737, 36, 36, true) == 737, "thumbnail");
        check(rows.alignedTop(0, 490, 745, 86, 86, false) == 723, "scaled top padding");
        check(rows.alignedTop(0, 490, 752, 86, 86, false) == 752, "different row");
        check(BadgeRows.folder(null, "com.bbk.launcher2.folder.FolderIcon", "Tools", null), "renamed folder");
        check(BadgeRows.folder(null, null, null, "Папка, 6 значков"), "description");
        check(!BadgeRows.folder(null, null, "FolderSync", null), "name prefix");
        BadgeRows hi = new BadgeRows(3.5f);
        hi.add(1440, 180, 400, 264, 276);
        check(hi.alignedTop(1440, 448, 431, 176, 176, false) == 400, "adjacent high density");
        check(hi.alignedTop(1440, 448, 431, 264, 276, false) == 431, "ambiguous cell");
    }

    private static void motion() {
        for (int sign : new int[]{1, -1}) {
            for (int hz : new int[]{60, 90, 120, 144}) {
                int w = 1440;
                BadgeSlide.Motion m = new BadgeSlide.Motion(0, sign * w);
                check(m.frame(1, w) == sign * w, "chained swipe");
                double dt = 1000d / hz;
                float prev = w;
                for (int i = 1; i <= 36; i++) {
                    double time = i * dt;
                    if (i % 7 != 0) m.observe(sign * (w + i * 6), time + (i % 2 == 0 ? 1.6 : -1.6));
                    float value = sign * m.frame(time, w);
                    check(value >= prev, "monotonic drag");
                    if (i > 8) check(Math.abs(value - (w + i * 6)) < 14, "bounded lead");
                    prev = value;
                }
                check(m.frame(36 * dt + 40, w) == sign * (w + 216), "hold stops prediction");
                m.observe(sign * (w + 180), 36 * dt + 52);
                check(sign * m.frame(36 * dt + 53, w) <= w + 180, "reversal");
                m.observe(sign * w, 36 * dt + 78);
                check(m.frame(36 * dt + 82, w) == sign * w, "cancel to original page");
            }
        }
    }

    private static void release() {
        for (int sign : new int[]{-1, 1}) {
            BadgeSlide.Motion m = new BadgeSlide.Motion(0);
            int i = 0;
            for (int pos : new int[]{120, 132, 140, 132, 122, 114, 106, 99, 92, 85, 79, 73, 67, 61,
                    56, 51, 46, 42, 38, 34, 30, 26, 22, 19, 16, 13, 10, 8, 6, 4, 3, 2, 1, 0}) {
                double time = ++i * 8.33;
                m.observe(pos * sign, time);
                float displayed = sign * m.frame(time + 1, 720);
                if (i > 4) {
                    check(displayed >= 0 && displayed <= pos, "no rebound");
                    check(pos - displayed < 6, "ease out without outrunning the icon");
                }
            }
        }
    }

    public static void main(String[] args) {
        BadgeSlide.Motion held = new BadgeSlide.Motion(0);
        held.observe(0, 360);
        held.observe(0, 410);
        held.observe(-30, 422);
        float first = held.frame(423, 1440);
        check(first < -35 && first > -46, "touch-down delay is not swipe duration");
        check(held.frame(429, 1440) == first, "first repeated reading");
        check(held.frame(479, 1440) == -30, "stationary hold");
        grid();
        motion();
        release();
        System.out.println("OK folder alignment, isolated pages, interrupted drags and reversals");
    }
}
