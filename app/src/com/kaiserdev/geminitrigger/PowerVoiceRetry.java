package com.kaiserdev.geminitrigger;

/** A single local retry for a power hold accepted by Android but never shown.
 * Each new request supersedes the last. No preferences, event logging or window contents. */
final class PowerVoiceRetry {
    static final int DELAY_MS = 1150;
    static final int MAX_MS = 1700;
    static final int FLAGS = VoiceAssistInvoker.SHOW_SOURCE_ASSIST_GESTURE;
    private static final String GOOGLE = "com.google.android.googlequicksearchbox";
    private static final String GEMINI = "com.google.android.apps.bard";

    private long ticket;
    private long requestedAt;
    private boolean waiting;
    private boolean locked;
    private int windowId;
    private boolean attempted;
    private int delayMs = DELAY_MS;

    void prepare(long id, long now) {
        cancel();
        ticket = id;
        requestedAt = now;
    }

    boolean begin(long id, long now, boolean onLockScreen) {
        return begin(id, now, onLockScreen, DELAY_MS);
    }

    boolean begin(long id, long now, boolean onLockScreen, int delay) {
        delayMs = delay == 0 ? 0 : AssistantTiming.Field.RETRY.clamp(delay);
        boolean valid = id != 0 && id == ticket && now >= requestedAt && now - requestedAt <= 2500L;
        cancel();
        attempted = false;
        waiting = valid && delayMs > 0;
        locked = onLockScreen;
        windowId = -1;
        return valid;
    }

    int delayMs() { return delayMs; }

    boolean waiting() { return waiting; }
    boolean attempted() { return attempted; }

    void cancel() {
        ticket = 0L;
        waiting = false;
    }

    static boolean googleWindow(String pkg) {
        return GOOGLE.equals(pkg) || GEMINI.equals(pkg);
    }

    static boolean accepted(String route) {
        return "vis_session_started".equals(route) || "vis_session_started_retry".equals(route);
    }

    void observe(String pkg, int id, boolean windowChanged) {
        if (!waiting) return;
        // A brief Google window counts even if the user dismisses it before our timer.
        if (googleWindow(pkg) || (windowChanged && windowId >= 0 && id != windowId)) cancel();
    }

    void rememberWindow(int id) {
        if (id < 0) cancel();
        else windowId = id;
    }

    boolean consume(long age, int currentId, boolean currentlyLocked, boolean eligible,
                    String route, boolean sawWindowOrMic) {
        if (!waiting) return false;
        cancel();
        attempted = eligible && !sawWindowOrMic && accepted(route)
                && age >= delayMs && age <= delayMs + (MAX_MS - DELAY_MS)
                && locked == currentlyLocked && windowId >= 0 && windowId == currentId;
        return attempted;
    }
}
