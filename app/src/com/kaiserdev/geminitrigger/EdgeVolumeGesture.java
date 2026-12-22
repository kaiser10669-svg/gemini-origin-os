package com.kaiserdev.geminitrigger;

/** One gesture per touch sequence. Distances are in display pixels. */
final class EdgeVolumeGesture {
    // 0..3 are the stored pre-6.11.3 modes. Keep these values stable.
    static final int BOTH = 0, DOWN = 1, TAP = 2, HOLD = 3, UP = 4;
    static final int HOLD_MS = 380;
    private final float slop, threshold;
    private float startX, startY;
    private long started;
    private int enabled, direction, result;
    private boolean tracking, stationary;

    EdgeVolumeGesture(float slop, float density) {
        this.slop = slop;
        threshold = Math.max(2 * slop, 32 * density);
    }

    static int legacyMask(int mode) {
        return mode >= DOWN && mode <= HOLD ? 1 << mode : (1 << TAP) | (1 << DOWN);
    }

    void begin(int mask, float x, float y, long time) {
        enabled = mask;
        result = direction = 0;
        startX = x;
        startY = y;
        started = time;
        tracking = stationary = true;
    }

    boolean sample(float x, float y, long time, boolean up) {
        if (!tracking) return false;
        float dx = Math.abs(x - startX), dy = y - startY;
        if (dx * dx + dy * dy > slop * slop) stationary = false;
        float distance = Math.abs(dy);
        int vertical = dy > 0 ? DOWN : UP;
        if (distance > slop && direction == 0) direction = vertical;
        if ((direction != 0 && distance > slop && direction != vertical)
                || (dx > slop && dx >= distance) || time < started) {
            cancel();
            return false;
        }
        if (distance >= threshold && distance >= 1.5f * dx && active(vertical)) result = vertical;
        else if (up && held(time)) result = HOLD;
        else if (up && stationary && active(TAP) && time - started < 500) result = TAP;
        if (up || result != 0) cancel();
        return result != 0;
    }

    int result() { return result; }
    private boolean active(int kind) { return (enabled & (1 << kind)) != 0; }

    private boolean held(long time) {
        return tracking && active(HOLD) && stationary && time - started >= HOLD_MS;
    }

    boolean onTimeout(long time) {
        if (!held(time)) return false;
        result = HOLD;
        cancel();
        return true;
    }

    void cancel() { tracking = false; }

    static int top(int screenHeight, int handleHeight, int percent) {
        int center = Math.round(screenHeight * (Math.max(15, Math.min(85, percent)) / 100f));
        return Math.max(0, Math.min(screenHeight - handleHeight, center - handleHeight / 2));
    }
}
