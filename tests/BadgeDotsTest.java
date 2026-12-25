package com.kaiserdev.geminitrigger;

import java.util.HashMap;
import java.util.Map;

public final class BadgeDotsTest {
    private static void expect(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }

    private static void checkShade(int icon, int expected) {
        int got = BadgeDotPalette.fromPixels(new int[]{0, 0x22ff2200, 0xffffffff, 0xff000000, icon});
        for (int shift = 0; shift < 24; shift += 8)
            expect(Math.abs(((got>>shift)&255)-((expected>>shift)&255)) <= 9, Integer.toHexString(got));
    }

    public static void main(String[] args) {
        checkShade(0xff229ed9, 0xff9ad0f4);
        checkShade(0xffffdd00, 0xffffef86);
        checkShade(0xff009644, 0xff93cfad);
        checkShade(0xffff2900, 0xffffaa84);
        checkShade(0xff0055ff, 0xff8dadf3);
        checkShade(0xff303030, BadgeDotPalette.NEUTRAL);
        expect(BadgeDotPalette.fromPixels(new int[0]) == BadgeDotPalette.NEUTRAL, "no icon");
        expect(BadgeDotPalette.fromPixels(new int[]{0x00ff1133,0xffeeeeee}) == BadgeDotPalette.NEUTRAL, "alpha");
        expect(BadgeDotPalette.fromPixels(new int[]{0xff2233ff,0xff8126fd}) == 0xffb997f4,"blue-violet");
        expect(BadgeDotPalette.fromPixels(new int[]{0xffff0004,0xffff0400}) == 0xffff9691,"hue wrap");
        Map<String,HomeBadgeOverlayController.BadgeSource> labels = new HashMap<>();
        HomeBadgeOverlayController.BadgeSource app = new HomeBadgeOverlayController.BadgeSource(10, "example");
        HomeBadgeOverlayController.BadgeSource clone = new HomeBadgeOverlayController.BadgeSource(2, "example");
        HomeBadgeOverlayController.putSource(labels, "example", app);
        HomeBadgeOverlayController.putSource(labels, "example", new HomeBadgeOverlayController.BadgeSource(3, "different"));
        HomeBadgeOverlayController.putSource(labels, "@clone:example", clone);
        expect(HomeBadgeOverlayController.matchLabel("Example", labels, false) == app, "main identity");
        expect(HomeBadgeOverlayController.matchLabel("Example (клон)", labels, true) == clone, "clone identity");
        HomeBadgeOverlayController.BadgeItem a = HomeBadgeOverlayController.placeBadge(272, 289, 96, 442, 1.36f, true, app, 1, 0);
        HomeBadgeOverlayController.BadgeItem b = HomeBadgeOverlayController.placeBadge(272, 289, 96, 442, 1.36f, true, clone, 1, 442);
        expect(Math.round(a.cx)==302 && Math.round(a.cy)==305 && Math.round(a.dotRadius * 2)==19, "reference geometry");
        expect(a.dotOnly && a.text.isEmpty() && a.dotPackage.equals(b.dotPackage), "dots stay attached");
        expect(Math.abs(b.cx - a.cx - 442f)<.01f && b.cy==a.cy, "adjacent page");
        HomeBadgeOverlayController.BadgeItem n = HomeBadgeOverlayController.placeBadge(272, 289, 96, 442, 1.36f, true, app, 0, 0);
        expect(!n.dotOnly && "10".equals(n.text) && n.dotPackage==null, "numbers unchanged");
        HomeBadgeOverlayController.BadgeItem red = HomeBadgeOverlayController.placeBadge(272, 289, 96, 442, 1.36f, true, 3, 1);
        expect(red.dotOnly && red.dotPackage==null, "red option");
        System.out.println("OK icon dots, reference colors and geometry, pages, clones, legacy styles");
    }
}
