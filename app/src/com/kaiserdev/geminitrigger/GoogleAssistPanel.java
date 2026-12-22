package com.kaiserdev.geminitrigger;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

/** System assistant dispatch, limited to a Google service already selected by the user. */
final class GoogleAssistPanel {
    private GoogleAssistPanel() {}
    private static final String GOOGLE = AppMicPolicy.GOOGLE;
    private static final String BARD = AppMicPolicy.BARD;
    private static final String GOOGLE_COMPONENTS = GOOGLE + "/?*|" + BARD + "/?*";
    static final int ROLE_CHANGED = 43;
    static final int CANCELLED = 44;
    static final int UNAVAILABLE = 45;
    static final int UNCERTAIN = 46;
    static final long LAUNCH_LIMIT_MS = 2300L;

    // Fixed command. Check both settings again under the Android user receiving the key.
    // No application name or other user data is interpolated into the command.
    static final String ASSIST_KEY =
            "V=$(settings --user current get secure voice_interaction_service) || exit 43; "
            + "A=$(settings --user current get secure assistant) || exit 43; "
            + "case \"$V\" in " + GOOGLE_COMPONENTS + ") "
            + "case \"$A\" in ''|null|" + GOOGLE_COMPONENTS + ") input keyevent 219 ;; "
            + "*) exit 43 ;; esac ;; *) exit 43 ;; esac";

    static boolean official(String pkg) { return GOOGLE.equals(pkg) || BARD.equals(pkg); }

    private static boolean googleComponent(String name) {
        if (name == null) return false;
        int split = name.indexOf('/');
        return split > 0 && split < name.length() - 1 && official(name.substring(0, split));
    }

    static boolean selected(String service, String assistant) {
        return googleComponent(service) && VoiceAssistInvoker.isGoogleVoiceInteractionValue(service, null)
                && (assistant == null || assistant.isEmpty() || "null".equals(assistant) || googleComponent(assistant));
    }

    static boolean selected(Context c) {
        try {
            ContentResolver cr = c.getContentResolver();
            return selected(Settings.Secure.getString(cr, "voice_interaction_service"),
                    Settings.Secure.getString(cr, "assistant"));
        } catch (RuntimeException denied) { return false; }
    }

    static boolean fresh(long request, long current, long elapsed) {
        return request != 0L && request == current && elapsed >= 0L && elapsed < LAUNCH_LIMIT_MS;
    }
}
