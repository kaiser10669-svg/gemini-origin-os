package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.BottomPillOverlayController.*;
import static com.kaiserdev.geminitrigger.BottomPillOverlayController.ButtonRelease.*;

public final class BottomPillButtonTest {
    private static int checks;

    private static void expect(ButtonRelease expected, boolean active, boolean moved,
                               boolean consumed, long duration, int threshold, float dx, float dy) {
        ButtonRelease actual = buttonRelease(active, moved, consumed, duration, threshold, dx, dy, 24f);
        checks++;
        if (actual != expected) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        for (int threshold = MIN_HOLD_MS; threshold <= MAX_HOLD_MS; threshold += 10) {
            for (long ms : new long[]{0L, 70L, 180L, threshold - 1L, threshold, threshold + 1L, 1500L}) {
                expect(ms < threshold ? HOME : HOLD, true, false, false, ms, threshold, 2, -3);
                expect(NONE, false, false, false, ms, threshold, 0, 0); // off or cancelled
                expect(NONE, true, true, false, ms, threshold, 0, 0); // left and returned
                expect(NONE, true, false, true, ms, threshold, 0, 0); // already armed or executed
                expect(NONE, true, false, false, ms, threshold, -25, 0); // final sample only
                expect(NONE, true, false, false, ms, threshold, 0, 25);
            }
            expect(NONE, true, false, false, -1, threshold, 0, 0);
        }
        System.out.println("PASS " + checks + " bottom button checks");
    }
}
