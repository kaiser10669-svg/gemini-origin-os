package com.kaiserdev.geminitrigger.drivers;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import com.kaiserdev.geminitrigger.VoiceAssistInvoker;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;

/**
 * Shared allowlist-enforced Settings & Intent helpers for OEM drivers.
 * Guarantees no setting outside EffectiveDriverConfig.ALLOWED_*_KEYS can ever be written.
 */
public final class OemSettingsHelper {

    static final String GSA_VIS =
            "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
    static final String GSA_REC =
            "com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService";

    private OemSettingsHelper() {
    }

    public static void restoreBaseGoogleVis(ContentResolver cr) {
        // Boot, unlock and the periodic OEM reconciliation must respect a selected
        // ChatGPT service. The caller still applies the OEM power button settings.
        if (cr == null || VoiceAssistInvoker.isChatGptVoiceInteractionValue(
                Settings.Secure.getString(cr, "voice_interaction_service"))) return;
        putSecureString(cr, "assistant", GSA_VIS);
        putSecureString(cr, "voice_interaction_service", GSA_VIS);
        putSecureString(cr, "voice_recognition_service", GSA_REC);
        putSecureInt(cr, "assist_structure_enabled", 1);
        putSecureInt(cr, "assist_screenshot_enabled", 1);
    }

    static void putSecureString(ContentResolver cr, String key, String value) {
        if (cr == null || !EffectiveDriverConfig.ALLOWED_SECURE_KEYS.contains(key)) {
            return;
        }
        try {
            String cur = Settings.Secure.getString(cr, key);
            if (!value.equals(cur)) {
                Settings.Secure.putString(cr, key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    static void putSecureInt(ContentResolver cr, String key, int value) {
        if (cr == null || !EffectiveDriverConfig.ALLOWED_SECURE_KEYS.contains(key)) {
            return;
        }
        try {
            int cur = Settings.Secure.getInt(cr, key, Integer.MIN_VALUE);
            if (cur != value) {
                Settings.Secure.putInt(cr, key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    static void putGlobalInt(ContentResolver cr, String key, int value) {
        if (cr == null || !EffectiveDriverConfig.ALLOWED_GLOBAL_KEYS.contains(key)) {
            return;
        }
        try {
            int cur = Settings.Global.getInt(cr, key, Integer.MIN_VALUE);
            if (cur != value) {
                Settings.Global.putInt(cr, key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    static void putSystemInt(ContentResolver cr, String key, int value) {
        if (cr == null || !EffectiveDriverConfig.ALLOWED_SYSTEM_KEYS.contains(key)) {
            return;
        }
        try {
            int cur = Settings.System.getInt(cr, key, Integer.MIN_VALUE);
            if (cur != value) {
                Settings.System.putInt(cr, key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    static boolean tryLaunchComponentChain(Context context, String[][] comps) {
        if (context == null || comps == null) return false;
        for (int i = 0; i < comps.length; i++) {
            try {
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(comps[i][0], comps[i][1]));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    static boolean tryLaunchApp(Context context, String pkg) {
        if (context == null || pkg == null) return false;
        try {
            Intent i = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static boolean tryStartAction(Context context, String action) {
        if (context == null || action == null) return false;
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
