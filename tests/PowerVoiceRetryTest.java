package com.kaiserdev.geminitrigger;

public final class PowerVoiceRetryTest {
    private static final String OK = "vis_session_started";
    private static int assertions;

    private static void check(boolean value, String test) {
        assertions++;
        if (!value) throw new AssertionError(test);
    }

    private static PowerVoiceRetry ready(boolean locked) {
        PowerVoiceRetry r = new PowerVoiceRetry();
        r.prepare(48L, 10L);
        check(r.begin(48L, 160L, locked), "valid power request");
        r.rememberWindow(3);
        return r;
    }

    private static boolean tryOnce(PowerVoiceRetry r, boolean locked) {
        return r.consume(1150L, 3, locked, true, OK, false);
    }

    public static void main(String[] args) {
        check((PowerVoiceRetry.FLAGS & (VoiceAssistInvoker.SHOW_WITH_ASSIST
                | VoiceAssistInvoker.SHOW_WITH_SCREENSHOT)) == 0, "no screen context on retry");
        check(PowerVoiceRetry.FLAGS == VoiceAssistInvoker.SHOW_SOURCE_ASSIST_GESTURE, "gesture only");
        PowerVoiceRetry r = new PowerVoiceRetry();
        check(!r.begin(0L, 1L, false), "tile, voice and non-power invocations");
        r.prepare(8L, 100L);
        check(!r.begin(7L, 120L, true), "no unrelated intent");
        r.prepare(8L, 100L);
        check(!r.begin(8L, 2601L, true), "expired lock bridge");
        r.prepare(8L, 100L);
        r.cancel();
        check(!r.begin(8L, 120L, true), "screen turned off before bridge");
        for (boolean locked : new boolean[]{true, false}) {
            r = ready(locked);
            r.observe("com.vivo.launcher", 3, true);
            r.observe("other.package", 12, false);
            check(tryOnce(r, locked) && r.attempted(), "missing window");
            check(!tryOnce(r, locked) && r.attempted(), "no repeat loop");
            check(ready(locked).consume(1700L, 3, locked, true, "vis_session_started_retry", false), "cold start");
            for (long age : new long[]{0L,1149L,1701L,35000L})
                check(!ready(locked).consume(age, 3, locked, true, OK, false), "outside retry window");
            for (String route : new String[]{null, "vis_retry_scheduled", "bridge_started", "vis_not_google",
                    "shizuku_assist_key", "gsa_voice_command", "bard_fallback_started", "all_failed"})
                check(!ready(locked).consume(1300L, 3, locked, true, route, false), "wrong route " + route);
            for (String pkg : new String[]{"com.google.android.googlequicksearchbox", "com.google.android.apps.bard"}) {
                r = ready(locked);
                r.observe(pkg, 7, true);
                r.observe("com.vivo.launcher", 3, true);
                check(!tryOnce(r, locked), "dismissal");
                r = ready(locked);
                r.observe(pkg, 3, false);
                check(!tryOnce(r, locked), "content event from assistant");
            }
            check(!tryOnce(ready(locked), !locked), "lock state changed");
            check(!ready(locked).consume(1150L, 3, locked, false, OK, false), "feature disabled");
            check(!ready(locked).consume(1150L, 3, locked, true, OK, true), "mic or window active");
            check(!ready(locked).consume(1150L, 6, locked, true, OK, false), "other foreground");
            r = ready(locked);
            r.observe("new.activity", 9, true);
            check(!tryOnce(r, locked), "focus switched away and back");
            r = ready(locked);
            r.rememberWindow(-1);
            check(!tryOnce(r, locked), "unknown window");
            r = ready(locked);
            r.cancel();
            check(!tryOnce(r, locked), "screen off or power menu");
            r = ready(locked);
            r.prepare(49L, 200L);
            check(!tryOnce(r, locked), "new gesture cancels timer");
            check(r.begin(49L, 300L, locked) && !r.attempted(), "new request replaces old");
            check(!tryOnce(r, locked), "no baseline window");
        }
        System.out.println(assertions + " checks passed");
    }
}
