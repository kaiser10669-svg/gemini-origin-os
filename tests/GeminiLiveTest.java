package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.GeminiPowerService.*;

public final class GeminiLiveTest {
    private static int checks;
    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        final int live = ACTION_GEMINI_LIVE;
        check(live == 19 && "Gemini Live".equals(getTriggerActionLabel(live)), "stable action");
        check(voiceShortcutAction(live) == ACTION_GEMINI, "regular voice shortcuts");
        for (int hold = 0; hold < live; hold++) {
            check(wakeWordAction(hold, 0) == voiceShortcutAction(hold), "old assignment " + hold);
            check(!GeminiLive.matches("power_hold", hold, live), "wake cannot replace hold");
        }
        check(GeminiLive.matches("power_hold", live, ACTION_CHATGPT), "independent hold");
        check(GeminiLive.matches("home_live", live, ACTION_CHATGPT), "selected home button");
        check(!GeminiLive.matches("home_live", ACTION_GEMINI, live), "voice setting cannot redirect home");
        check(PowerUnlockActivity.allowed(live, "home_live"), "explicit Live button");
        for (String source : new String[]{"custom_wakeword", "hi_jovi_dsp"}) {
            check(PowerUnlockActivity.allowed(live, source), "unlock " + source);
            check(GeminiLive.matches(source, live, 0), "inherit hold");
            check(GeminiLive.matches(source, ACTION_GEMINI_MIC, live), "explicit voice");
            for (int wake : new int[]{ACTION_GEMINI, ACTION_CHATGPT, ACTION_ALICE, ACTION_PERPLEXITY}) {
                check(!GeminiLive.matches(source, live, wake), "keep voice override");
                check(wakeWordAction(live, wake) == wake, "independent voice");
            }
        }
        for (String source : new String[]{null, "", "tile_voice", "widget", "home_voice", "power_wallet",
                "power_direct_zero_flash", "doctor", "back_tap", "bottom_pill", "power_hold_extra"}) {
            check(!PowerUnlockActivity.allowed(live, source) && !GeminiLive.matches(source, live, live), "reject " + source);
        }
        check(!GeminiRecovery.targetsGemini(GeminiRecovery.Source.WAKE, live, 0), "no overlay retry");
        check(GeminiRecovery.targetsGemini(GeminiRecovery.Source.WAKE, live, ACTION_GEMINI), "normal Gemini retry");
        String google = AppMicPolicy.GOOGLE, bard = AppMicPolicy.BARD;
        String id = google + ":id/assistant_robin_input_voice_chat_button";
        check(GeminiLive.panelButton(google, id, "Открыть Gemini Live"), "Google floating conversation control");
        check(GeminiLive.panelButton(google, id, "Open Gemini Live"), "English floating conversation");
        check(!GeminiLive.panelButton(google, null, "Gemini Live"), "no text-only overlay control");
        check(!GeminiLive.panelButton(google, google + ":id/assistant_robin_screen_share_live_chip", "Gemini Live"), "no screen sharing");
        check(!GeminiLive.panelButton(google, id, "Поделиться экраном в Live-чате"), "no screen sharing label");
        check(!GeminiLive.panelButton(google, id, "Выйти из режима Live"), "no end action");
        check(!GeminiLive.panelButton(google, id, "Микрофон"), "not dictation");
        check(!GeminiLive.panelButton(bard, id, "Gemini Live"), "only Google owns the floating panel");
        check(!GeminiLive.panelButton(google, GeminiLive.PANEL_CONTROLS, "Live"), "never press live controls");
        String compose = google + GeminiLive.COMPOSE_CONTROL;
        String role = "android.widget.Button";
        check(GeminiLive.composePair(google, compose, "Открыть Gemini Live", role), "vivo Compose button");
        check(!GeminiLive.composePair(google, compose, "Микрофон", role), "no Compose mic");
        check(!GeminiLive.composePair(google, compose, "Завершить Live", role), "no end action");
        check(!GeminiLive.composePair(google, compose, "Live", null), "missing button role");
        check(!GeminiLive.composePair(google, id, "Live", role), "unknown container");
        check(!GeminiLive.composePair(bard, compose, "Live", role), "wrong owner");
        AppMicPolicy policy = new AppMicPolicy();
        policy.begin(bard, 0);
        check(!policy.waitForLiveLaunch("com.android.permissioncontroller", 1), "no Android permission handling");
        check(policy.waitForLiveLaunch("com.vivo.appfilter", 200), "wait for user on OriginOS");
        check(!policy.target("com.vivo.appfilter"), "consent is never a target");
        check(policy.inTime(6000) && !policy.inTime(12000), "fixed launch deadline");
        check(!policy.waitForLiveLaunch("com.vivo.appfilter", 12000), "no rearming");
        policy.observe("com.bbk.launcher2", "Launcher", 15);
        check(!policy.pending(), "leaving launch confirmation cancels Live");
        policy.begin(bard, 15000);
        check(!policy.inTime(20000), "normal request deadline restored");
        check(GeminiLive.button(google, id, null), "known Live control");
        check(!AppMicPolicy.mic(id, "Микрофон"), "mic cannot click voice chat");
        for (String label : new String[]{"Gemini Live", "Открыть Gemini Live", "Talk Live with Gemini", "Open Live"}) {
            check(GeminiLive.button(google, id, label) && GeminiLive.button(bard, null, label), "localized " + label);
            check(!AppMicPolicy.mic(null, label), "Live cannot activate dictation");
        }
        for (String label : new String[]{"Микрофон", "Остановить запись", "Завершить Live", "Live captions",
                "End Live", "Microphone", "Allow", "Send", "Mute microphone", "Resume Gemini Live"}) {
            check(!GeminiLive.button(google, id, label), "conflicting label " + label);
        }
        check(!GeminiLive.button(google, null, null), "blank");
        check(!GeminiLive.button(google, google + ":id/assistant_robin_mic_button", "Gemini Live"), "mic ID");
        check(!GeminiLive.button(google, google + ":id/send_button", "Live"), "send ID");
        check(!GeminiLive.button(bard, id, "Gemini Live"), "different resource owner");
        check(!GeminiLive.button("unrelated", null, "Gemini Live"), "foreign app");
        System.out.println("PASS " + checks + " Gemini Live source, assignment and button checks");
    }
}
