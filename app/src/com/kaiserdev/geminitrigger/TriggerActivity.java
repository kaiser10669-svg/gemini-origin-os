package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.io.PrintWriter;

public class TriggerActivity extends Activity {

    private static String lastLaunchState = "not_requested";
    private static boolean lastLaunchLocked = false;
    private boolean launched = false;

    public static void ensureSystemSettingsIfPermitted(Context context) {
        try {
            ContentResolver cr = context.getContentResolver();
            String gsaService = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
            String gsaRec = "com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService";
            Settings.Secure.putString(cr, "assistant", gsaService);
            Settings.Secure.putString(cr, "voice_interaction_service", gsaService);
            Settings.Secure.putString(cr, "voice_recognition_service", gsaRec);
            Settings.Secure.putInt(cr, "vivo.assistant.jovi.switch", 1);
            Settings.Secure.putInt(cr, "vivo_jovi_power_wakeup_switch", 1);
            Settings.Secure.putInt(cr, "copilot_voicewakeup_feedback", 0);
            Settings.Global.putInt(cr, "power_button_long_press", 5);
            Settings.Global.putInt(cr, "system_navigation_wake_up_switch", 1);

            try {
                if (Settings.System.canWrite(context)) {
                    Settings.System.putInt(cr, "vivo_jovi_power_wakeup_switch", 1);
                    Settings.System.putInt(cr, "voicewakeup_switch", 1);
                    Settings.System.putInt(cr, "wakeup_enhancement_switch", 1);
                    Settings.System.putInt(cr, "wakeup_enhance_enabled", 1);
                }
            } catch (Throwable ignored) {
            }

            String myService = "com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService";
            String currentA11y = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (currentA11y != null) {
                currentA11y = currentA11y.replace("\r", "").replace("\n", "").trim();
                if (currentA11y.startsWith("null:")) {
                    currentA11y = currentA11y.substring(5);
                } else if (currentA11y.equals("null")) {
                    currentA11y = "";
                }
            }
            if (currentA11y == null || currentA11y.isEmpty()) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, myService);
            } else if (!currentA11y.contains(myService)) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, currentA11y + ":" + myService);
            }
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (Throwable ignored) {
        }
    }

    public static void launchGeminiOverlay(Context context) {
        launchGeminiOverlay(context, VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE, VoiceAssistInvoker.DEFAULT_FLAGS);
    }

    public static void launchGeminiOverlay(Context context, int invocationType, int flags) {
        GeminiPowerService.performHaptic(context);
        KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        boolean isLocked = km != null && km.isKeyguardLocked();
        lastLaunchLocked = isLocked;

        // SPEED OPTIMIZATION: When screen is unlocked, launch directly with 0ms lag!
        // Only if screen is locked AND context is a background Service, use TriggerActivity as translucent bridge
        if (isLocked && !(context instanceof Activity)) {
            try {
                Intent bridge = new Intent(context, TriggerActivity.class);
                bridge.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(bridge);
                lastLaunchState = "bridge_started";
                return;
            } catch (Throwable ignored) {
            }
        }

        // Zero-lag instant launch (settings are already persisted at boot / onServiceConnected)
        GeminiPowerService.notifyGeminiSessionStarted();
        launchGeminiIntentOnly(context, isLocked, invocationType, flags);
    }

    public static void launchGeminiIntentOnly(Context context, boolean isLocked) {
        launchGeminiIntentOnly(context, isLocked, VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE, VoiceAssistInvoker.DEFAULT_FLAGS);
    }

    public static void launchGeminiIntentOnly(Context context, boolean isLocked, int invocationType, int flags) {
        // 1. PRIMARY (Google App 17.80+ / Android 11-17): Native VoiceInteractionManagerService session!
        // Invokes GsaVoiceInteractionService directly as system assistant (FloatyActivity) without THIRD_PARTY block.
        try {
            if (VoiceAssistInvoker.invokeGeminiOverlay(context, isLocked, invocationType, flags)) {
                lastLaunchState = "vis_session_started";
                return;
            }
        } catch (Throwable ignored) {
        }

        // 2. FALLBACK 1: Shizuku KEYCODE_ASSIST (219) if Shizuku permission is granted
        try {
            if (ShizukuHelper.hasPermission()) {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        ShizukuHelper.exec("input keyevent 219");
                    }
                }).start();
                lastLaunchState = "shizuku_assist_key";
                return;
            }
        } catch (Throwable ignored) {
        }

        // 3. FALLBACK 2: Legacy HandsFreeActivity (older Google App versions < 17.80)
        try {
            Intent intent = new Intent("android.speech.action.VOICE_SEARCH_HANDS_FREE");
            intent.setComponent(new ComponentName(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.voicesearch.handsfree.HandsFreeActivity"
            ));
            intent.putExtra("android.speech.extra.SECURE", isLocked);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            context.startActivity(intent);
            lastLaunchState = "hands_free_started";
            return;
        } catch (Throwable ignored) {
        }

        // 4. FALLBACK 3: Standalone Gemini app
        try {
            Intent fallback = new Intent(Intent.ACTION_MAIN);
            fallback.setComponent(new ComponentName(
                    "com.google.android.apps.bard",
                    "com.google.android.apps.bard.shellapp.BardEntryPointActivity"
            ));
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(fallback);
            lastLaunchState = "bard_fallback_started";
        } catch (Throwable ignored) {
            lastLaunchState = "all_failed";
        }
    }

    public static void dumpState(PrintWriter writer) {
        writer.println("lastLaunchState=" + lastLaunchState);
        writer.println("lastLaunchLocked=" + lastLaunchLocked);
        writer.println("visLastError=" + VoiceAssistInvoker.getLastError());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        launched = false;
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if (launched) {
            return;
        }
        launched = true;
        Intent in = getIntent();
        final int invType = in != null ? in.getIntExtra("inv_type", VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE) : VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE;
        final int flags = in != null ? in.getIntExtra("vis_flags", VoiceAssistInvoker.DEFAULT_FLAGS) : VoiceAssistInvoker.DEFAULT_FLAGS;

        // Keep this translucent activity alive while system_server processes showSessionFromSession
        // (finishing synchronously during transition caused OriginOS to drop every other session).
        // It finishes cleanly in onPause() once FloatyActivity takes focus, or after a 500ms safety timeout.
        launchGeminiOverlay(this, invType, flags);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    finish();
                    overridePendingTransition(0, 0);
                }
            }
        }, 500L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (launched && !isFinishing()) {
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
