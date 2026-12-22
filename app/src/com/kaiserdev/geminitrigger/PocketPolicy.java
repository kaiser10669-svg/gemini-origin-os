package com.kaiserdev.geminitrigger;

/** Require a live Vivo carousel for every locked action. Never infer it from old coordinates. */
final class PocketPolicy {
    static boolean mayShow(boolean interactive, boolean unlocked, boolean optedIn, int expanded) {
        return interactive && (unlocked ? expanded != 0 : optedIn && expanded == 1);
    }

    static boolean sameSelection(int slot, String target, String selected) {
        return slot >= 0 && slot < PocketShortcuts.KEYS.length && target != null
                && !target.isEmpty() && target.equals(selected);
    }

    static boolean validUnlock(long age, long limit, boolean enabled, boolean optedIn,
                               boolean interactive, int slot, String target, String selected) {
        return age >= 0 && age < limit && enabled && optedIn && interactive
                && sameSelection(slot, target, selected);
    }
}
