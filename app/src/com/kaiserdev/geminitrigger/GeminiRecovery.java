package com.kaiserdev.geminitrigger;

/** In-memory evidence from explicit Gemini calls. No audio, content or persistent settings. */
final class GeminiRecovery {
    static final long WINDOW_MS = 5 * 60_000L;
    enum Source { HOLD, HOME, WAKE, SHORTCUT, TEST }
    enum Result { NONE, PANEL, AUDIO_ONLY, MISSED, SUGGEST }

    static Source source(String source) {
        if ("home_voice".equals(source)) return Source.HOME;
        if ("widget".equals(source) || "tile_voice".equals(source)) return Source.SHORTCUT;
        if ("custom_wakeword".equals(source) || "hi_jovi_dsp".equals(source)) return Source.WAKE;
        if ("doctor".equals(source)) return Source.TEST;
        return null;
    }

    static boolean targetsGemini(Source source, int hold, int wake) {
        if (source == null) return false;
        if (source == Source.HOLD) return hold == GeminiPowerService.ACTION_GEMINI;
        if (source == Source.TEST) return true;
        if (source == Source.WAKE) return GeminiPowerService.wakeWordAction(hold, wake) == GeminiPowerService.ACTION_GEMINI;
        return GeminiPowerService.voiceShortcutAction(hold) == GeminiPowerService.ACTION_GEMINI;
    }

    static boolean isPanel(String pkg, CharSequence cls) {
        return GoogleVoiceSessionHelper.GSA_PKG.equals(pkg) && cls != null
                && cls.toString().endsWith(".FloatyActivity");
    }

    // A cold-start retry in TriggerActivity has already spent this request's retry.
    static boolean canRepeat(String route) {
        return "vis_session_started".equals(route);
    }

    private Result last = Result.NONE;
    private long firstMiss = -1, lastAt = -1;
    private boolean repeated;

    Result result(long now) {
        if (lastAt >= 0 && (now < lastAt || now - lastAt > WINDOW_MS)) clear();
        return last;
    }

    boolean repeated() { return repeated; }

    void clear() {
        firstMiss = lastAt = -1;
        last = Result.NONE;
        repeated = false;
    }

    // Called once per completed user request. The retry never starts a second session.
    boolean complete(boolean panel, boolean audio, boolean retried, long now) {
        Result before = result(now);
        lastAt = now;
        repeated = retried;
        if (panel || audio) {
            firstMiss = -1;
            last = panel ? Result.PANEL : Result.AUDIO_ONLY;
        } else if (firstMiss < 0 || now - firstMiss > WINDOW_MS || now < firstMiss) {
            firstMiss = now;
            last = Result.MISSED;
        } else {
            last = Result.SUGGEST;
        }
        return last == Result.SUGGEST && before != Result.SUGGEST;
    }
}
