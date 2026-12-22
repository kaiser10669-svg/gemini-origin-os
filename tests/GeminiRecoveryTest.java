package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.GeminiRecovery.*;
import static com.kaiserdev.geminitrigger.GeminiPowerService.*;

public final class GeminiRecoveryTest {
    private static int checks;
    private static void check(boolean value, String test) {
        checks++;
        if (!value) throw new AssertionError(test);
    }

    public static void main(String[] args) {
        for (String id : new String[]{"home_voice","hi_jovi_dsp","custom_wakeword","widget","tile_voice","doctor"}) {
            Source s = source(id);
            check(s != null && targetsGemini(s, ACTION_GEMINI, 0), id);
            if (s != Source.TEST) check(!targetsGemini(s, ACTION_CHATGPT, 0), "changed " + id);
        }
        for (String id : new String[]{null, "", "share", "power_wallet", "vtouch", "external"})
            check(source(id) == null, "unrelated request " + id);
        check(targetsGemini(Source.HOLD, ACTION_GEMINI, ACTION_CHATGPT), "hold independent");
        check(!targetsGemini(Source.HOLD, ACTION_GOOGLE_PANEL, 0), "panel unchanged");
        check(!targetsGemini(Source.HOLD, ACTION_GEMINI_MIC, 0), "chat input unchanged");
        check(!targetsGemini(Source.HOLD, ACTION_CHATGPT, 0), "changed hold");
        check(!targetsGemini(Source.WAKE, ACTION_GEMINI, ACTION_CHATGPT), "wake overrides hold");
        check(targetsGemini(Source.WAKE, ACTION_CHATGPT, ACTION_GEMINI), "explicit Gemini wake");
        check(!targetsGemini(Source.WAKE, ACTION_ALICE, 0), "Alice");
        check(!targetsGemini(null, ACTION_GEMINI, 0), "untracked");
        String google = GoogleVoiceSessionHelper.GSA_PKG;
        check(isPanel(google, "com.google.android.apps.search.assistant.surfaces.voice.robin.ui.floaty.activity.FloatyActivity"), "panel");
        check(!isPanel(google, "robin.main.MainActivity"), "ordinary Gemini app");
        check(!isPanel(google, "com.google.android.apps.search.lens.LensientActivity"), "lens");
        check(!isPanel("other", "x.FloatyActivity") && !isPanel(google, null), "foreign");
        check(canRepeat("vis_session_started"), "accepted");
        for (String route : new String[]{null, "vis_session_started_retry", "vis_retry_scheduled",
                "bridge_started", "shizuku_assist_key", "bard_fallback_started", "all_failed"})
            check(!canRepeat(route), "no second retry " + route);
        GeminiRecovery m = new GeminiRecovery();
        check(m.result(0) == Result.NONE, "opt-in starts empty");
        check(!m.complete(false,false,true,1000), "one failed request including retry");
        check(m.result(1000) == Result.MISSED && m.repeated(), "one miss");
        check(m.complete(false,false,true,11000), "07:28:01 and 07:28:11");
        check(m.result(11000) == Result.SUGGEST && !m.complete(false,false,true,14000), "no spam");
        check(!m.complete(true,false,false,35000) && m.result(35000) == Result.PANEL, "07:28:35 panel");
        check(!m.complete(false,false,false,41000), "new streak");
        check(!m.complete(false,true,true,49000) && m.result(49000) == Result.AUDIO_ONLY, "mic alone");
        check(!m.complete(false,false,false,58000), "audio breaks streak");
        check(!m.complete(false,false,false,58000+WINDOW_MS+1), "old incident expired");
        check(m.complete(false,false,true,58000+WINDOW_MS+2), "new pair");
        check(m.result(58000+2*WINDOW_MS+3)==Result.NONE, "warning expires");
        m.complete(false,false,false,500);
        check(!m.complete(false,false,false,100), "clock discontinuity");
        m.clear();
        check(!m.complete(false,false,true,900), "clear history");
        System.out.println("PASS "+checks+" checks, voice routes, panel evidence, cooldown and 07:28 trace");
    }
}
