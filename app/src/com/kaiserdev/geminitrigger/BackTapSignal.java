package com.kaiserdev.geminitrigger;

/** Time-based signal checks shared by linear acceleration and the raw sensor fallback. */
final class BackTapSignal {
    enum Pulse { NONE, WEAK, ROTATION, FIRST, PAIR, SHAKE }
    static final long CONFIRM_MS = 105L;
    private static final long MIN_GAP_MS = 105L, MAX_GAP_MS = 550L;
    private static final long COOLDOWN_MS = 1200L;
    private float minAccel, minJerk, maxRotation;
    private long first, second, lastSample, previousSample, rotatingUntil, cooldownUntil;
    private float prevZ, olderZ, ambient;
    float strength;

    BackTapSignal() { configure(1); }

    void configure(int level) {
        minAccel = level == 0 ? 6.2f : level == 2 ? 2.7f : 4.1f;
        minJerk = level == 0 ? 4.6f : level == 2 ? 2.0f : 3.1f;
        maxRotation = level == 0 ? 2.0f : level == 2 ? 3.6f : 2.8f;
    }

    void reset() {
        first = second = lastSample = previousSample = rotatingUntil = 0;
        prevZ = olderZ = ambient = strength = 0f;
    }

    void rotation(long ms, float speed) {
        if (speed > maxRotation) {
            rotatingUntil = ms + 190L;
            first = second = 0L;
        }
    }

    Pulse sample(long ms, float x, float y, float z) {
        if (ms <= lastSample) return Pulse.NONE;
        if (ms - lastSample > 100L) {
            prevZ = olderZ = ambient = 0f;
            if (lastSample != 0L) first = second = 0L;
        }
        // A short impulse can span two 10 ms readings. Compare with the pre-impact value too.
        float jerk = Math.abs(z - prevZ);
        if (ms - previousSample <= 30L) jerk = Math.max(jerk, Math.abs(z - olderZ));
        olderZ = prevZ;
        prevZ = z;
        previousSample = lastSample;
        lastSample = ms;
        float az = Math.abs(z);
        float floor = Math.max(minAccel, ambient * 2.5f);
        ambient += 0.045f * (Math.min(az, minAccel * 1.25f) - ambient);
        if (ms < cooldownUntil) return Pulse.NONE;
        float side = (float) Math.hypot(x, y);
        strength = Math.min(1.6f, az / floor);
        if (az < floor || jerk < minJerk || az < side * 0.80f) {
            return az >= minAccel * 0.45f && jerk >= minJerk * 0.5f && az >= side * 0.7f
                    ? Pulse.WEAK : Pulse.NONE;
        }
        if (ms < rotatingUntil) return Pulse.ROTATION;
        if (second != 0L) {
            if (ms - second < 75L) return Pulse.NONE; // impact ringing
            first = second = 0L;
            return Pulse.SHAKE;
        }
        if (first == 0L || ms - first > MAX_GAP_MS) {
            first = ms;
            return Pulse.FIRST;
        }
        if (ms - first < MIN_GAP_MS) return Pulse.NONE;
        second = ms;
        return Pulse.PAIR;
    }

    boolean confirm(long now) {
        if (second == 0L || now - second < CONFIRM_MS) return false;
        long age = now - second;
        first = second = 0L;
        if (age > 450L || now < rotatingUntil) return false;
        cooldownUntil = now + COOLDOWN_MS;
        return true;
    }
}
