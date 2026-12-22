package com.kaiserdev.geminitrigger;

public final class PocketPolicyTest {
    private static int count;
    private static void check(boolean ok) {
        count++;
        if (!ok) throw new AssertionError("Pocket case " + count);
    }

    public static void main(String[] args) {
        for (int state : new int[]{-1, 0, 1, 2}) {
            for (boolean opt : new boolean[]{true, false}) {
                check(!PocketPolicy.mayShow(false, true, opt, state));
                check(!PocketPolicy.mayShow(false, false, opt, state));
                check(PocketPolicy.mayShow(true, false, opt, state) == (opt && state == 1));
                check(PocketPolicy.mayShow(true, true, opt, state) == (state != 0));
            }
        }
        for (int slot : new int[]{0, 1, 2}) {
            check(PocketPolicy.validUnlock(14999, 15000, true, true, true, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(-1, 15000, true, true, true, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(15000, 15000, true, true, true, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(42, 15000, true, false, true, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(42, 15000, false, true, true, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(42, 15000, true, true, false, slot, "a", "a"));
            check(!PocketPolicy.validUnlock(42, 15000, true, true, true, slot, "a", "b"));
            check(!PocketPolicy.sameSelection(slot, "", ""));
            check(!PocketPolicy.sameSelection(slot, null, null));
        }
        check(!PocketPolicy.sameSelection(-1, "a", "a"));
        check(!PocketPolicy.sameSelection(3, "a", "a"));
        System.out.println("PASS " + count + " lock screen and card selection checks");
    }
}
