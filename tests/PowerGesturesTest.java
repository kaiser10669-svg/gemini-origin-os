package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.BackTapSignal.Pulse.*;

public class PowerGesturesTest {
    static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }
    static void idle(BackTapSignal s, int start, int end) {
        for (int i = start; i < end; i += 10) s.sample(i, 0, 0, 0);
    }
    static BackTapSignal pair(int gap) {
        BackTapSignal s = new BackTapSignal();
        check(s.sample(1000, 0, 0, 5) == FIRST, "first");
        idle(s, 1010, 1000 + gap);
        s.sample(1000 + gap, 0, 0, 5);
        return s;
    }
    public static void main(String[] args) {
        for (int gap : new int[]{90, 105, 110, 150, 320, 540, 550, 560, 800}) {
            BackTapSignal s = pair(gap);
            check(!s.confirm(1060 + gap), "early");
            check(s.confirm(1150 + gap) == (gap >= 105 && gap <= 550), "gap " + gap);
            check(!s.confirm(1160 + gap), "duplicate");
        }
        BackTapSignal s = pair(200);
        s.rotation(1240, 4f);
        check(!s.confirm(1380), "turn");
        s = pair(200);
        idle(s, 1210, 1290);
        check(s.sample(1290, 0, 0, 6) == SHAKE && !s.confirm(1350), "shake");
        s = pair(200);
        s.reset();
        check(!s.confirm(1350), "screen off");
        s = pair(200);
        check(!s.confirm(1800), "stale");
        s = new BackTapSignal();
        s.sample(990, 0, 0, 0f);
        s.sample(1000, 0, 0, 2.4f);
        check(s.sample(1010, 0, 0, 4.5f) == FIRST, "two frame rise");
        idle(s, 1020, 1210);
        check(s.sample(1210, 0, 0, 4.5f) == PAIR && s.confirm(1330), "accepted");
        check(s.sample(1350, 0, 0, -6) == NONE, "cooldown");
        s = new BackTapSignal();
        check(s.sample(1000, 11, 0, 5) != FIRST, "sideways");
        s.configure(0);
        check(s.sample(1200, 0, 0, 5) != FIRST, "low");
        s.configure(2);
        check(s.sample(1400, 0, 0, 3) == FIRST, "high");
        check(PowerUnlockActivity.fromPower("power_wallet") && PowerUnlockActivity.fromPower("power_direct_zero_flash")
               && !PowerUnlockActivity.fromPower("power_hold") && !PowerUnlockActivity.fromPower(null), "sources");
        check("Открыть приложение".equals(GeminiPowerService.getTriggerActionLabel(GeminiPowerService.ACTION_OPEN_APP))
                && GeminiPowerService.ACTION_ALICE == 14, "stable ids");
        for (String source : new String[]{null, "hi_jovi_dsp", "custom_wakeword", "power_hold", "back_tap", "tile_voice",
                "power_wallet", "power_direct_zero_flash", "home_voice", "bottom_pill"}) {
            boolean hold = "power_hold".equals(source);
            boolean wake = PowerUnlockActivity.isWakeSource(source);
            boolean twice = PowerUnlockActivity.fromPower(source);
            check(PowerUnlockActivity.allowed(GeminiPowerService.ACTION_CTS,source) == twice, "cts unchanged");
            check(PowerUnlockActivity.allowed(GeminiPowerService.ACTION_OPEN_APP,source) == (hold || wake || twice), "launcher");
            check(PowerUnlockActivity.allowed(GeminiPowerService.ACTION_GOOGLE_VOICE,source) == hold, "direct voice");
            check(PowerUnlockActivity.allowed(GeminiPowerService.ACTION_GEMINI_MIC,source) == hold, "app mic hold only");
            check(PowerUnlockActivity.allowed(GeminiPowerService.ACTION_GOOGLE_PANEL,source) == hold, "panel hold only");
        }
        check(!PowerAppPicker.targetKey(true).equals(PowerAppPicker.targetKey(false)), "separate assignments");
        check(GeminiPowerService.voiceShortcutAction(GeminiPowerService.ACTION_GOOGLE_VOICE)
                == GeminiPowerService.ACTION_GEMINI, "wake word independent");
        check(GeminiPowerService.voiceShortcutAction(GeminiPowerService.ACTION_OPEN_APP)
                == GeminiPowerService.ACTION_GEMINI, "no launcher via voice tile");
        check(GeminiPowerService.voiceShortcutAction(GeminiPowerService.ACTION_GEMINI_MIC)
                == GeminiPowerService.ACTION_GEMINI, "no automatic click via voice shortcut");
        check(GeminiPowerService.ACTION_OPEN_APP == 15 && GeminiPowerService.ACTION_GOOGLE_VOICE == 16
                && "Gemini с микрофоном".equals(GeminiPowerService.getTriggerActionLabel(17)), "upgrade actions");
        check("Gemini · системная панель".equals(GeminiPowerService.getTriggerActionLabel(18))
                && GeminiPowerService.voiceShortcutAction(18) == GeminiPowerService.ACTION_GEMINI, "direct without icon");
        // MUSE / active default VoiceInteractionService checks (v6.12.13)
        check(GeminiPowerService.ACTION_DEFAULT_ASSISTANT == 23
                && "Ассистент системы (MUSE / ИИ)".equals(GeminiPowerService.getTriggerActionLabel(23)), "muse action label");
        check(GeminiPowerService.voiceShortcutAction(GeminiPowerService.ACTION_DEFAULT_ASSISTANT)
                == GeminiPowerService.ACTION_DEFAULT_ASSISTANT, "default assistant follows voice shortcut");
        check(GeminiPowerService.wakeWordAction(GeminiPowerService.ACTION_DEFAULT_ASSISTANT, 0)
                == GeminiPowerService.ACTION_DEFAULT_ASSISTANT, "wake word follows default assistant");
        check(GeminiPowerService.wakeWordAction(GeminiPowerService.ACTION_OPEN_APP, 0)
                == GeminiPowerService.ACTION_OPEN_APP, "wake word follows open app (MUSE)");
        check(PowerUnlockActivity.isHoldOrWakeSource("power_hold")
                && PowerUnlockActivity.isHoldOrWakeSource("hi_jovi_dsp")
                && PowerUnlockActivity.isHoldOrWakeSource("custom_wakeword")
                && !PowerUnlockActivity.isHoldOrWakeSource("power_wallet")
                && !PowerUnlockActivity.isHoldOrWakeSource(null), "hold or wake sources");
        String selfPkg = "com.kaiserdev.geminitrigger";
        check(VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.facebook.aura"), "MUSE allowed");
        check(VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "ai.perplexity.app.android"), "Perplexity allowed");
        check(VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.google.android.googlequicksearchbox"), "Google allowed");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, selfPkg), "self rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.vivo.ai.copilot"), "vivo rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.oplus.speechassist"), "oplus rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.coloros.breeno"), "coloros rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, "com.heytap.speechassist"), "heytap rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, ""), "empty rejected");
        check(!VoiceAssistInvoker.isCustomAssistantPackage(selfPkg, null), "null rejected");
        System.out.println("PASS power sources, actions, MUSE VIS and rear tap traces");
    }
}
