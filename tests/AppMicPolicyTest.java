package com.kaiserdev.geminitrigger;

public class AppMicPolicyTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        String google = AppMicPolicy.GOOGLE, bard = AppMicPolicy.BARD;
        check(AppMicPolicy.eligible(bard, "Localized"), "official package");
        check(AppMicPolicy.eligible("selected.gemini", "Gemini Pro"), "explicit alternate entry");
        check(!AppMicPolicy.eligible(google, "Google"), "not search");
        check(!AppMicPolicy.eligible("any", "Other Gemini"), "other apps");
        check(!AppMicPolicy.eligible("any", null), "missing label");
        String id = google + ":id/assistant_robin_input_mic_button";
        check(AppMicPolicy.mic(id,null) && AppMicPolicy.geminiId(id), "known control");
        check(!AppMicPolicy.mic(null,null), "no evidence");
        check(!AppMicPolicy.panelLeft(-1, "com.launcher", 2), "wait for panel before binding");
        check(!AppMicPolicy.panelLeft(14, google, 14), "same focused floaty under keyboard");
        check(AppMicPolicy.panelLeft(14, google, 15), "changed Google window");
        check(AppMicPolicy.panelLeft(14, "com.launcher", 14), "changed app");
        check(AppMicPolicy.permissionWindow("com.android.packageinstaller"), "system prompt");
        String panel = google + ":id/assistant_robin_mic_button";
        check(AppMicPolicy.panelMic(panel, "Микрофон"), "vivo Floaty mic");
        check(AppMicPolicy.panelMic(id, null), "alternate panel ID");
        check(!AppMicPolicy.panelMic(panel, "Отключить микрофон"), "not a stop action");
        check(!AppMicPolicy.panelMic(google + ":id/assistant_robin_input_voice_chat_button", "Микрофон"), "not Live");
        check(!AppMicPolicy.panelMic(google + ":id/assistant_mic_button", "Микрофон"), "not Google search");
        check(!AppMicPolicy.panelMic("other:id/assistant_robin_mic_button", "Микрофон"), "not another app");
        check(!AppMicPolicy.mic("x:id/send_button","Microphone"), "never send");
        check(!AppMicPolicy.mic("x:id/live_mic_button","Microphone"), "never toggle live");
        for (String label : new String[]{"Микрофон","Открыть микрофон","Голосовой ввод","Microphone",
                "Start voice input","Tap to speak","语音输入"}) check(AppMicPolicy.mic(null,label),label);
        for (String label : new String[]{"Остановить запись","Отмена","Отключить микрофон","Gemini Live",
                "Отправить","Voice search","Mute microphone","Stop listening","Разрешить доступ к микрофону",
                "Microphone settings","Talk Live with Gemini","Listening…"}) {
            check(!AppMicPolicy.mic(id,label),"conflicting label "+label);
        }
        check(AppMicPolicy.active(google+":id/assistant_robin_floaty_single_line_voice_wave_view",null),"wave");
        check(AppMicPolicy.active(null,"Stop recording"),"active");
        AppMicPolicy p = new AppMicPolicy();
        check(!p.pending() && !p.confirmed(bard,0,true), "not armed");
        p.begin(bard,100L);
        check(!p.inTime(99L) && p.inTime(5099L) && !p.inTime(5100L), "time bound");
        p.observe("com.launcher",null,10);
        check(p.pending() && !p.seen(),"before arrival");
        p.observe(bard,null,11);
        check(p.seen() && p.confirmed(bard,11,false),"app window");
        p.observe(google,"com.google.SearchActivity",12);
        check(!p.confirmed(google,12,false),"ordinary search blocked");
        check(p.confirmed(google,12,true),"specific UI marker");
        p.observe(google,"com.google.android.apps.search.assistant.surfaces.robin.RobinActivity",13);
        p.observe(google,null,13);
        check(p.confirmed(google,13,false) && !p.confirmed(google,14,false),"bound to Gemini activity");
        p.observe(google,"com.google.SearchActivity",13);
        check(!p.confirmed(google,13,false),"no stale marker");
        p.observe("com.launcher",null,11);
        check(!p.pending(),"left app");
        p.begin(bard,1000L);
        p.observe("com.google.android.permissioncontroller",null,0);
        check(!p.pending(),"permission dialog");
        p.begin("selected.gemini",1000L);
        check(!p.confirmed("com.browser",1,true) && !p.confirmed(google,1,false),"no generic fallback");
        check(p.confirmed("selected.gemini",1,false),"selected package");
        p.observe("selected.gemini","com.google.GeminiLiveActivity",1);
        check(!p.pending(),"live");
        p.begin(bard,2000L);
        p.cancel();
        check(!p.target(bard) && !p.inTime(2001L),"canceled");
        System.out.println("PASS Gemini input targets, UI states, permission, foreground and time limit");
    }
}
