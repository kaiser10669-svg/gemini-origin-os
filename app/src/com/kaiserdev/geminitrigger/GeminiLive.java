package com.kaiserdev.geminitrigger;

import android.content.Context;
import java.util.Locale;

import static com.kaiserdev.geminitrigger.GeminiPowerService.*;

/** Live is opt-in via the selected hold, its in-app launch button or a wake phrase. */
final class GeminiLive {
    static final String PANEL_BUTTON = AppMicPolicy.GOOGLE + ":id/assistant_robin_input_voice_chat_button";
    static final String PANEL_CONTENT = AppMicPolicy.GOOGLE + ":id/assistant_lr_floaty_live_content_wrapper";
    static final String PANEL_CONTROLS = AppMicPolicy.GOOGLE + ":id/assistant_lr_floaty_live_compose_view";
    static final String COMPOSE_CONTROL = ":id/assistant_robin_input_voice_chat_button_compose";
    private GeminiLive() {}

    // In the Compose layout the label and the button role are siblings.
    // Only the verified Live container may supply this otherwise unnamed action.
    static boolean composePair(String pkg, String container, CharSequence label, CharSequence role) {
        return (pkg + COMPOSE_CONTROL).equals(container) && role != null
                && "android.widget.Button".contentEquals(role) && button(pkg, null, label);
    }

    static boolean allowed(String source) {
        return "power_hold".equals(source) || "home_live".equals(source)
                || "custom_wakeword".equals(source) || "hi_jovi_dsp".equals(source);
    }

    static boolean matches(String source, int hold, int wake) {
        if (!allowed(source)) return false;
        return ("power_hold".equals(source) || "home_live".equals(source) ? hold : wakeWordAction(hold, wake))
                == ACTION_GEMINI_LIVE;
    }

    static boolean panelButton(String pkg, String id, CharSequence label) {
        // The large "Share screen in Live" suggestion is a different action.
        return AppMicPolicy.GOOGLE.equals(pkg) && PANEL_BUTTON.equals(id) && button(pkg, id, label);
    }

    static boolean selected(Context c, String source) {
        if (!matches(source, getPrefInt(c, PREF_POWER_HOLD_ACTION, ACTION_GEMINI),
                getPrefInt(c, PREF_WAKE_WORD_ACTION, 0))) return false;
        if ("hi_jovi_dsp".equals(source)) return isPrefEnabled(c, PREF_JOVI_VOICE_INTERCEPT, true);
        if ("custom_wakeword".equals(source)) return !BuildFlavor.IS_LITE && isPrefEnabled(c, PREF_WAKE_WORD_ENABLED, false);
        return true;
    }

    // A description alone is only meaningful in a confirmed Gemini window.
    // An unrelated ID or a conflicting description always vetoes the click.
    static boolean button(String pkg, String id, CharSequence label) {
        if (!GoogleAssistPanel.official(pkg) || (label != null && label.length() > 80)) return false;
        boolean hasId = id != null && !id.isEmpty();
        if (hasId && !(id.equals(pkg + ":id/assistant_robin_input_voice_chat_button")
                || id.equals(pkg + ":id/assistant_robin_input_live_button")
                || id.equals(pkg + ":id/assistant_robin_live_button"))) return false;
        String s = label == null ? "" : label.toString().trim().toLowerCase(Locale.ROOT);
        switch (s) {
            case "": return hasId;
            case "live": case "gemini live": case "open gemini live": case "open live":
            case "talk live with gemini": case "start gemini live": case "go live":
            case "открыть gemini live": case "открыть live": case "запустить gemini live":
            case "начать разговор в gemini live": case "начать разговор в режиме live":
            case "перейти в режим live": case "поговорить с gemini в режиме live":
                return true;
            default: return false;
        }
    }
}
