package com.kaiserdev.geminitrigger;

import java.util.Locale;

/** Local, one-shot policy for an explicitly chosen Gemini launcher entry. */
final class AppMicPolicy {
    static final String GOOGLE = "com.google.android.googlequicksearchbox";
    static final String BARD = "com.google.android.apps.bard";
    static final long LIMIT_MS = 5000L;
    private String selected;
    private long started;
    private boolean seen;
    private boolean waitingForLaunch;
    private int googleWindow = -1;

    private static String norm(CharSequence label) {
        if (label == null) return "";
        if (label.length() > 200) return "-";
        return label.toString().trim().toLowerCase(Locale.ROOT);
    }

    static boolean eligible(String pkg, String label) {
        if (pkg == null || pkg.isEmpty()) return false;
        String s = norm(label);
        return BARD.equals(pkg) || s.equals("gemini") || s.startsWith("gemini ")
                || s.equals("google gemini") || s.equals("джемини") || s.startsWith("джемини ");
    }

    void begin(String pkg, long now) {
        selected = pkg;
        started = now;
        seen = false;
        waitingForLaunch = false;
        googleWindow = -1;
    }

    boolean pending() { return selected != null; }
    boolean seen() { return seen; }
    void cancel() { selected = null; }
    boolean inTime(long now) {
        return pending() && now >= started && now - started < (waitingForLaunch ? 12_000L : LIMIT_MS);
    }

    // OriginOS can interpose this dialog twice (Gemini launcher, then Google).
    // It is never a click target. Keep a single bounded window to allow a manual answer.
    boolean waitForLiveLaunch(String pkg, long now) {
        if (!BARD.equals(selected) || !"com.vivo.appfilter".equals(pkg) || !inTime(now)) return false;
        waitingForLaunch = true;
        return true;
    }

    boolean target(String pkg) {
        return pending() && (selected.equals(pkg) || (BARD.equals(selected) && GOOGLE.equals(pkg))
                || (GOOGLE.equals(selected) && BARD.equals(pkg)));
    }

    // Some Gemini launcher activities immediately hand over to a Google-owned activity.
    // A generic Google search screen is never enough to confirm the handover.
    void observe(String pkg, CharSequence cls, int id) {
        if (!pending() || pkg == null || pkg.isEmpty()) return;
        if (!target(pkg)) {
            if (seen || waitingForLaunch || permissionWindow(pkg)) cancel();
            return;
        }
        seen = true;
        String name = norm(cls);
        if (name.contains("liveactivity") || name.contains(".live.") || name.contains("permissionactivity")) {
            cancel();
            return;
        }
        if (GOOGLE.equals(pkg)) {
            if (name.contains(".robin") || name.contains(".gemini") || name.contains(".bard")) {
                googleWindow = id;
            } else if (name.endsWith("activity") || googleWindow != id) {
                googleWindow = -1;
            }
        }
    }

    boolean confirmed(String pkg, int id, boolean geminiUi) {
        return target(pkg) && (!GOOGLE.equals(pkg) || geminiUi || (id >= 0 && id == googleWindow));
    }

    static boolean geminiId(String id) {
        return id != null && (id.startsWith(GOOGLE + ":id/assistant_robin_")
                || id.startsWith(GOOGLE + ":id/robin_") || id.startsWith(GOOGLE + ":id/gemini_"));
    }

    static boolean permissionWindow(String pkg) {
        return pkg != null && (pkg.endsWith(".permissioncontroller") || pkg.endsWith(".packageinstaller"));
    }

    static boolean panelLeft(int boundWindow, String foreground, int windowId) {
        return boundWindow >= 0 && (boundWindow != windowId || !GOOGLE.equals(foreground));
    }

    static boolean panelMic(String id, CharSequence label) {
        return ((GOOGLE + ":id/assistant_robin_mic_button").equals(id)
                || (GOOGLE + ":id/assistant_robin_input_mic_button").equals(id)) && mic(id, label);
    }

    static boolean active(String id, CharSequence label) {
        if (id != null && (id.endsWith("_voice_wave_view") || id.endsWith("_stop_listening_button")
                || id.endsWith("_stop_recording_button"))) return true;
        switch (norm(label)) {
            case "слушаю": case "слушаю…": case "остановить запись": case "остановить голосовой ввод":
            case "выключить микрофон": case "отключить микрофон": case "говорите…":
            case "stop listening": case "stop recording": case "mute microphone":
            case "listening": case "listening…": case "turn off microphone": case "停止录音":
                return true;
            default: return false;
        }
    }

    static boolean mic(String id, CharSequence label) {
        String key = norm(id);
        if (key.contains("live") || key.contains("voice_chat") || key.contains("voicechat")
                || key.contains("mute") || key.contains("stop")
                || key.contains("send") || key.contains("cancel") || key.contains("playback")
                || key.contains("permission") || key.contains("voice_search")) return false;
        switch (norm(label)) {
            case "":
                return key.endsWith(":id/assistant_robin_mic_button")
                        || key.endsWith(":id/assistant_robin_input_mic_button")
                        || key.endsWith(":id/assistant_mic_button");
            case "микрофон": case "голосовой ввод": case "начать голосовой ввод":
            case "использовать микрофон": case "открыть микрофон": case "говорить":
            case "нажмите, чтобы говорить": case "говорить с gemini":
            case "mic": case "microphone": case "voice input": case "start voice input":
            case "open microphone": case "open mic": case "use microphone": case "use mic":
            case "tap to speak": case "speak": case "talk to gemini": case "麦克风": case "语音输入":
                return true;
            default: return false;
        }
    }
}
