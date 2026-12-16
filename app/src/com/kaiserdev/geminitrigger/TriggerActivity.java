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
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemSettingsHelper;
import java.io.PrintWriter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TriggerActivity extends Activity {

    private static final ExecutorService SETTINGS_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static volatile long lastA11yRebindMs = 0L;
    private static volatile long lastRoleRestoreMs = 0L;

    private static volatile String lastLaunchState = "not_requested";
    private static volatile boolean lastLaunchLocked = false;
    private boolean launched = false;
    private boolean pausedAfterLaunch = false;
    private long lockscreenSessionStartMs = 0L;
    private final Runnable lockscreenHoldWatcher = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            boolean stillLocked = km != null && km.isKeyguardLocked();
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean screenOn = pm == null || pm.isInteractive();
            long elapsed = android.os.SystemClock.elapsedRealtime() - lockscreenSessionStartMs;
            boolean geminiActive = GeminiPowerService.isGoogleVoiceOrFloatyActiveNow();
            if (!stillLocked || !screenOn || elapsed >= 45_000L || (!geminiActive && elapsed >= 1400L)) {
                finish();
                overridePendingTransition(0, 0);
                return;
            }
            MAIN_HANDLER.postDelayed(this, 450L);
        }
    };

    public static void ensureSystemSettingsIfPermitted(final Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        if (!GeminiPowerService.isMasterEnabled(appCtx)) {
            return;
        }
        SETTINGS_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                applySystemSettingsSync(appCtx);
            }
        });
    }

    /**
     * Self-heals a dead or zombie AccessibilityService (e.g. after ColorOS Athena / Vivo PEM
     * kills the process in sleep while leaving our component listed in Settings.Secure).
     * Safely removes ONLY our entry and re-appends it after 220ms so AccessibilityManagerService
     * immediately rebinds GeminiPowerService without disturbing other accessibility services.
     */
    public static void healAccessibilityIfDeadAsync(final Context context, final boolean force) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        if (!GeminiPowerService.isMasterEnabled(appCtx) || GeminiPowerService.instance != null) {
            return;
        }
        if (appCtx.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (!force && (now - lastA11yRebindMs) < 45_000L) {
            return;
        }
        lastA11yRebindMs = now;
        SETTINGS_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                healAccessibilityIfDeadSync(appCtx);
            }
        });
    }

    private static void healAccessibilityIfDeadSync(Context context) {
        if (GeminiPowerService.instance != null || !GeminiPowerService.isMasterEnabled(context)) {
            return;
        }
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return;
            }
            ContentResolver cr = context.getContentResolver();
            String pkg = context.getPackageName();
            String fullService = pkg + "/com.kaiserdev.geminitrigger.GeminiPowerService";
            String shortService = pkg + "/.GeminiPowerService";
            String raw = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            StringBuilder others = new StringBuilder();
            boolean wasListed = false;
            if (raw != null && !raw.trim().isEmpty() && !"null".equals(raw.trim())) {
                String[] parts = raw.replace("\r", "").replace("\n", "").split(":");
                for (String p : parts) {
                    String s = p != null ? p.trim() : "";
                    if (s.isEmpty() || "null".equals(s)) {
                        continue;
                    }
                    if (s.equals(fullService) || s.equals(shortService)) {
                        wasListed = true;
                        continue;
                    }
                    if (others.length() > 0) {
                        others.append(':');
                    }
                    others.append(s);
                }
            }
            if (wasListed) {
                // Force AccessibilityManagerService delta so zombie binding cleanly restarts
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others.toString());
                try {
                    Thread.sleep(220L);
                } catch (InterruptedException ignored) {
                }
            }
            String restored = others.length() > 0 ? (others.toString() + ":" + fullService) : fullService;
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, restored);
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Temporarily restores neutral stock power-button / wakeup flags when Master Switch is paused,
     * delegated to the active isolated OEM driver without touching foreign ROM keys.
     */
    public static void pauseSystemSettingsIfPermitted(final Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
        SETTINGS_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (appCtx.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        return;
                    }
                    OemDriverRegistry.getActiveDriver(appCtx).pausePowerKeySettings(appCtx);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void applySystemSettingsSync(Context context) {
        try {
            ContentResolver cr = context.getContentResolver();
            boolean canWriteSys = false;
            try {
                canWriteSys = Settings.System.canWrite(context);
            } catch (Throwable ignored) {
            }
            // Isolated per-OEM restoration (Google VIS + allowlisted ROM power-key keys ONLY)
            OemDriverRegistry.getActiveDriver(context).restoreVoiceInteractionAndPowerSettings(context, canWriteSys);
            if (VoiceAssistInvoker.isGoogleVoiceInteractionActive(context)) {
                String prevErr = VoiceAssistInvoker.getLastError();
                if ("vis_not_google".equals(prevErr) || "vis_restore_rejected".equals(prevErr)) {
                    VoiceAssistInvoker.setLastError("ok");
                }
            }

            String myService = "com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService";
            String currentA11y = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (currentA11y != null) {
                currentA11y = currentA11y.replace("\r", "").replace("\n", "").trim();
                if (currentA11y.startsWith("null:")) {
                    currentA11y = currentA11y.substring(5);
                } else if ("null".equals(currentA11y)) {
                    currentA11y = "";
                }
            }
            if (currentA11y == null || currentA11y.isEmpty()) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, myService);
            } else if (!currentA11y.contains(myService) && !currentA11y.contains("com.kaiserdev.geminitrigger/.GeminiPowerService")) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, currentA11y + ":" + myService);
            } else if (GeminiPowerService.instance == null) {
                // Component is listed in Settings.Secure, yet OEM killed our AccessibilityService -> rebind cleanly
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - lastA11yRebindMs >= 45_000L) {
                    lastA11yRebindMs = now;
                    healAccessibilityIfDeadSync(context);
                }
            }
            putSecureIntIfChanged(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (Throwable ignored) {
        }
    }

    private static void putSecureIntIfChanged(ContentResolver cr, String key, int value) {
        try {
            int cur = Settings.Secure.getInt(cr, key, Integer.MIN_VALUE);
            if (cur != value) {
                Settings.Secure.putInt(cr, key, value);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void launchGeminiOverlay(Context context) {
        launchGeminiOverlay(context, VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE, VoiceAssistInvoker.DEFAULT_FLAGS);
    }

    public static void launchGeminiOverlay(Context context, int invocationType, int flags) {
        KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        boolean isLocked = km != null && km.isKeyguardLocked();
        lastLaunchLocked = isLocked;

        // When screen is locked and called from background service, use TriggerActivity to wake & occlude keyguard
        // Prefer active AccessibilityService context for Android 14-17 BAL exemption!
        if (isLocked && !(context instanceof Activity)) {
            GeminiPowerService.performHaptic(context);
            Context launchCtx = (GeminiPowerService.instance != null) ? GeminiPowerService.instance : context;
            try {
                Intent bridge = new Intent(launchCtx, TriggerActivity.class);
                bridge.putExtra("inv_type", invocationType);
                bridge.putExtra("vis_flags", flags);
                bridge.putExtra("already_haptic", true);
                bridge.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                launchCtx.startActivity(bridge);
                lastLaunchState = "bridge_started";
                return;
            } catch (Throwable ignored) {
            }
        }

        // Dispatch VoiceInteraction Binder IPC FIRST before Vibrator IPC for zero-millisecond launch latency!
        launchGeminiIntentOnly(context, isLocked, invocationType, flags);
        GeminiPowerService.notifyGeminiSessionStarted();
        GeminiPowerService.performHaptic(context);
        TelemetryHelper.recordTriggerAsync(context);
    }

    public static void launchGeminiIntentOnly(Context context, boolean isLocked) {
        launchGeminiIntentOnly(context, isLocked, VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE, VoiceAssistInvoker.DEFAULT_FLAGS);
    }

    private static void tryRestoreAssistantRoleViaShizukuAsync(Context context) {
        try {
            if (!ShizukuHelper.hasPermission()) {
                return;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            if (lastRoleRestoreMs != 0L && (now - lastRoleRestoreMs) < 60_000L) {
                return;
            }
            lastRoleRestoreMs = now;
            final Context appCtx = context != null && context.getApplicationContext() != null
                    ? context.getApplicationContext()
                    : context;
            SETTINGS_EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (ChatGptPowerSession.isChatGptService(appCtx)) return;
                        String gsaVis = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
                        ShizukuHelper.exec(appCtx, "cmd role add-role-holder --user 0 android.app.role.ASSISTANT com.google.android.googlequicksearchbox");
                        ShizukuHelper.exec(appCtx, "settings put secure voice_interaction_service " + gsaVis);
                        ShizukuHelper.exec(appCtx, "settings put secure assistant " + gsaVis);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean restoreGoogleAssistantSettingsIfPermitted(Context context) {
        if (context == null) {
            return false;
        }
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            OemSettingsHelper.restoreBaseGoogleVis(context.getContentResolver());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void launchGeminiIntentOnly(final Context context, final boolean isLocked, final int invocationType, final int flags) {
        // 0. Guard against OEM reset of voice_interaction_service back to Jovi/Breeno (prevents infinite loop!)
        boolean googleVisActive = VoiceAssistInvoker.isGoogleVoiceInteractionActive(context);
        if (!googleVisActive && !ChatGptPowerSession.isChatGptService(context)) {
            boolean restored = restoreGoogleAssistantSettingsIfPermitted(context);
            if (restored) {
                googleVisActive = VoiceAssistInvoker.isGoogleVoiceInteractionActive(context);
            }
            if (!googleVisActive) {
                VoiceAssistInvoker.setLastError(restored ? "vis_restore_rejected" : "vis_not_google");
                tryRestoreAssistantRoleViaShizukuAsync(context);
            }
        }
        if (googleVisActive) {
            String prevErr = VoiceAssistInvoker.getLastError();
            if ("vis_not_google".equals(prevErr) || "vis_restore_rejected".equals(prevErr)) {
                VoiceAssistInvoker.setLastError("ok");
            }
        }

        // 1. PRIMARY (Google App 17.80+ / Android 11-17): Native VoiceInteractionManagerService session!
        if (googleVisActive) {
            try {
                if (VoiceAssistInvoker.invokeGeminiOverlay(context, isLocked, invocationType, flags)) {
                    lastLaunchState = "vis_session_started";
                    return;
                }
                // Cold-start retry after OEM sleep/Athena freeze: thaw Google and retry non-blockingly!
                final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
                VoiceAssistInvoker.thawGoogleAssistant(appCtx);
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    lastLaunchState = "vis_retry_scheduled";
                    MAIN_HANDLER.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (VoiceAssistInvoker.invokeGeminiOverlay(appCtx, isLocked, invocationType, flags)) {
                                lastLaunchState = "vis_session_started_retry";
                            } else {
                                launchGeminiFallbacks(appCtx, isLocked);
                            }
                        }
                    }, 95L);
                    return;
                }
                try {
                    Thread.sleep(90L);
                } catch (InterruptedException ignored) {
                }
                if (VoiceAssistInvoker.invokeGeminiOverlay(appCtx, isLocked, invocationType, flags)) {
                    lastLaunchState = "vis_session_started_retry";
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        launchGeminiFallbacks(context, isLocked);
    }

    private static void launchGeminiFallbacks(Context context, boolean isLocked) {
        String visErr = VoiceAssistInvoker.getLastError();
        if (visErr != null && !visErr.isEmpty() && !"ok".equals(visErr) && !"none".equals(visErr)) {
            OnlineLogManager.recordWarn(context, "vis", visErr);
        }

        // 1b. Google Pixel / stock AOSP with WRITE_SECURE_SETTINGS where VIMS rejects 3rd-party showSessionFromSession
        boolean isPixel = "google".equalsIgnoreCase(android.os.Build.BRAND)
                || "google".equalsIgnoreCase(android.os.Build.MANUFACTURER);
        boolean hasWriteSecure = false;
        try {
            hasWriteSecure = context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) {
        }
        if (isPixel && hasWriteSecure && "returned_false".equals(visErr)) {
            try {
                Intent assist = new Intent(Intent.ACTION_ASSIST);
                assist.setPackage("com.google.android.googlequicksearchbox");
                assist.putExtra(Intent.EXTRA_ASSIST_PACKAGE, context.getPackageName());
                Bundle assistCtx = new Bundle();
                assistCtx.putBoolean("secure", isLocked);
                assist.putExtra(Intent.EXTRA_ASSIST_CONTEXT, assistCtx);
                assist.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(assist);
                lastLaunchState = "pixel_assist_intent";
                return;
            } catch (Throwable ignored) {
            }
        }

        // 2. FALLBACK 1: Shizuku KEYCODE_ASSIST (219) if Shizuku permission is granted and Google is active VIS
        try {
            if (ShizukuHelper.hasPermission() && VoiceAssistInvoker.isGoogleVoiceInteractionActive(context)) {
                SETTINGS_EXECUTOR.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (VoiceAssistInvoker.isGoogleVoiceInteractionActive(context)) {
                            ShizukuHelper.exec("input keyevent 219");
                        }
                    }
                });
                lastLaunchState = "shizuku_assist_key";
                return;
            }
        } catch (Throwable ignored) {
        }

        // 3. FALLBACK 2: Direct Google App VOICE_COMMAND / ASSIST (works even when VIS was reset or Google App 17.80+ dropped HandsFreeActivity)
        try {
            Intent voiceCmd = new Intent(Intent.ACTION_VOICE_COMMAND);
            voiceCmd.setPackage("com.google.android.googlequicksearchbox");
            voiceCmd.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(voiceCmd);
            lastLaunchState = "gsa_voice_command";
            return;
        } catch (Throwable ignored) {
        }

        // 4. FALLBACK 3: Legacy HandsFreeActivity (older Google App versions < 17.80)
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

        // 5. FALLBACK 4: Standalone Gemini app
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
            OnlineLogManager.recordError(context, "vis", "all_failed:" + VoiceAssistInvoker.getLastError());
        }
    }

    public static String getLastLaunchState() {
        return lastLaunchState;
    }

    public static void dumpState(PrintWriter writer) {
        writer.println("lastLaunchState=" + lastLaunchState);
        writer.println("lastLaunchLocked=" + lastLaunchLocked);
        writer.println("visLastError=" + VoiceAssistInvoker.getLastError());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        boolean isLocked = km != null && km.isKeyguardLocked();
        Intent in = getIntent();
        final boolean fromVoiceTile = in != null && in.getBooleanExtra("from_voice_tile", false);
        final int invType = in != null
                ? in.getIntExtra("inv_type", VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE)
                : VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE;
        final int flags = in != null
                ? in.getIntExtra("vis_flags", VoiceAssistInvoker.DEFAULT_FLAGS)
                : VoiceAssistInvoker.DEFAULT_FLAGS;

        // FAST PATH (Unlocked): Finish immediately before creating a Surface (prevents 1s AssistStructure transition stall!)
        if (!isLocked) {
            launched = true;
            finish();
            overridePendingTransition(0, 0);
            final Context appCtx = getApplicationContext();
            MAIN_HANDLER.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (fromVoiceTile) {
                        GeminiPowerService.launchVoiceShortcut(appCtx, "tile_voice");
                    } else {
                        launchGeminiOverlay(appCtx, invType, flags);
                    }
                }
            }, 50L);
            return;
        }

        // LOCKED PATH: Wake screen and show over keyguard
        setShowWhenLocked(true);
        setTurnScreenOn(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        MAIN_HANDLER.removeCallbacks(lockscreenHoldWatcher);
        launched = false;
        pausedAfterLaunch = false;
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if (isFinishing()) {
            return;
        }
        if (launched) {
            if (pausedAfterLaunch) {
                MAIN_HANDLER.removeCallbacks(lockscreenHoldWatcher);
                finish();
                overridePendingTransition(0, 0);
            }
            return;
        }
        launched = true;
        pausedAfterLaunch = false;
        lockscreenSessionStartMs = android.os.SystemClock.elapsedRealtime();
        Intent in = getIntent();
        final int invType = in != null
                ? in.getIntExtra("inv_type", VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE)
                : VoiceAssistInvoker.DEFAULT_INVOCATION_TYPE;
        final int flags = in != null
                ? in.getIntExtra("vis_flags", VoiceAssistInvoker.DEFAULT_FLAGS)
                : VoiceAssistInvoker.DEFAULT_FLAGS;

        final boolean alreadyHaptic = in != null && in.getBooleanExtra("already_haptic", false);
        if (!alreadyHaptic) {
            GeminiPowerService.performHaptic(this);
        }
        lastLaunchLocked = true;
        GeminiPowerService.notifyGeminiSessionStarted();
        launchGeminiIntentOnly(this, true, invType, flags);
        long lockscreenFinishMs = OemDriverRegistry.getActiveConfig(this).lockscreenTimeoutMs;
        MAIN_HANDLER.removeCallbacks(lockscreenHoldWatcher);
        MAIN_HANDLER.postDelayed(lockscreenHoldWatcher, Math.max(lockscreenFinishMs, 1400L));
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (launched && !isFinishing()) {
            pausedAfterLaunch = true;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            boolean stillLocked = km != null && km.isKeyguardLocked();
            if (!stillLocked) {
                MAIN_HANDLER.removeCallbacks(lockscreenHoldWatcher);
                finish();
                overridePendingTransition(0, 0);
            }
        }
    }

    @Override
    protected void onDestroy() {
        MAIN_HANDLER.removeCallbacks(lockscreenHoldWatcher);
        super.onDestroy();
    }
}
