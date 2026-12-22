package com.kaiserdev.geminitrigger;

public final class GoogleAssistPanelTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        String g = AppMicPolicy.GOOGLE + "/com.google.android.voiceinteraction.GsaVoiceInteractionService";
        String bard = AppMicPolicy.BARD + "/.VoiceInteractionService";
        check(GoogleAssistPanel.selected(g, g), "Google");
        check(GoogleAssistPanel.selected(g, ""), "empty assistant, Google VIS");
        check(GoogleAssistPanel.selected(g, null), "missing assistant, Google VIS");
        check(GoogleAssistPanel.selected(g, bard), "Google assistant activity");
        check(GoogleAssistPanel.selected(bard, g), "Gemini VIS");
        for (String bad : new String[]{ "com.vivo.assistant/.Jovi", "com.openai.chatgpt/.Assistant",
                AppMicPolicy.GOOGLE + ".other/.Fake", "prefix" + g, AppMicPolicy.GOOGLE + "/" }) {
            check(!GoogleAssistPanel.selected(g,bad),"foreign assistant "+bad);
            check(!GoogleAssistPanel.selected(bad,g),"foreign VIS "+bad);
        }
        check(!GoogleAssistPanel.selected(null,g) && !GoogleAssistPanel.selected("",g), "no voice service");
        check(!GoogleAssistPanel.selected(AppMicPolicy.BARD + "/.BardEntryPointActivity",g), "app is not VIS");
        check(GoogleAssistPanel.official(AppMicPolicy.BARD) && GoogleAssistPanel.official(AppMicPolicy.GOOGLE)
                && !GoogleAssistPanel.official("com.rx.geminipro") && !GoogleAssistPanel.official(null), "chooser routing");
        check(GoogleAssistPanel.fresh(1,1,1) && !GoogleAssistPanel.fresh(1,2,1)
                && !GoogleAssistPanel.fresh(1,1,GoogleAssistPanel.LAUNCH_LIMIT_MS)
                && !GoogleAssistPanel.fresh(0,0,1) && !GoogleAssistPanel.fresh(1,1,-1), "one gesture, no stale dispatch");
        String command = GoogleAssistPanel.ASSIST_KEY;
        check(command.contains("settings --user current get secure assistant") && command.contains("get secure voice_interaction_service")
                && command.contains("input keyevent 219") && command.indexOf("keyevent")==command.lastIndexOf("keyevent")
                && !command.contains(" put ") && !command.contains("am start"), "fixed dispatch, no assignment");
        System.out.println("PASS assistant selection, role conflict, command and cancellation");
    }
}
