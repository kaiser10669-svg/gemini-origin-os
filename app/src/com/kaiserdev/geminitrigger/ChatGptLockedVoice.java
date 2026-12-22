package com.kaiserdev.geminitrigger;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.voice.VoiceInteractionService;
import android.util.Log;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** A locked conversation has no KaiAssist window, temporary VIS or panel timeout. */
public final class ChatGptLockedVoice {
    private static final String TAG = "ChatGptLockedVoice";
    private static final String COMPONENT_PATTERN = "[a-zA-Z0-9_.$]+/[a-zA-Z0-9_.$]+";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean pending = new AtomicBoolean();
    private static volatile String lastResult = "idle";

    private ChatGptLockedVoice() {}

    static boolean lockedOrScreenOff(Context context) {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        PowerManager power = context.getSystemService(PowerManager.class);
        return (keyguard != null && keyguard.isKeyguardLocked())
                || (power != null && !power.isInteractive());
    }

    static String lastResult() {
        return lastResult;
    }

    private static String normalizeComponent(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int slash = s.indexOf('/');
        if (slash > 0 && slash + 1 < s.length() && s.charAt(slash + 1) == '.') {
            String pkg = s.substring(0, slash);
            return pkg + "/" + pkg + s.substring(slash + 1);
        }
        return s;
    }

    /**
     * Pure-JVM guard: KEYCODE_ASSIST (219) dispatches through AssistUtils, which reads
     * Settings.Secure.assistant before falling back to voice_interaction_service.
     * Only allow keyevent 219 when voice_interaction_service matches ChatGPT AND assistant
     * either also points to ChatGPT or is unset (empty/"null"). Otherwise keyevent 219
     * silently no-ops or invokes Google instead of ChatGPT.
     */
    public static boolean isAssistKeySafeForChatGpt(String vis, String assistant, String expectedComponent) {
        String cleanVis = normalizeComponent(vis);
        String cleanExpected = normalizeComponent(expectedComponent);
        if (cleanVis.isEmpty() || cleanExpected.isEmpty()) return false;
        if (!cleanVis.equals(cleanExpected)
                || !VoiceAssistInvoker.isChatGptVoiceInteractionValue(cleanVis)) {
            return false;
        }
        if (assistant == null) return true;
        String cleanAsst = assistant.trim();
        return cleanAsst.isEmpty() || "null".equals(cleanAsst)
                || VoiceAssistInvoker.isChatGptVoiceInteractionValue(cleanAsst);
    }

    public static String buildAssistKeyShellCommand(String componentFlatName) {
        String clean = normalizeComponent(componentFlatName);
        if (clean.isEmpty() || !clean.matches(COMPONENT_PATTERN)
                || !VoiceAssistInvoker.isChatGptVoiceInteractionValue(clean)) {
            return null;
        }
        String prefix = ChatGptPowerSession.PACKAGE + "/";
        String shortForm = clean.startsWith(prefix + ChatGptPowerSession.PACKAGE + ".")
                ? prefix + clean.substring(prefix.length() + ChatGptPowerSession.PACKAGE.length())
                : clean;
        String matchExpr = shortForm.equals(clean)
                ? ("'" + clean + "'")
                : ("'" + clean + "'|'" + shortForm + "'");
        return "V=$(settings --user current get secure voice_interaction_service); "
                + "A=$(settings --user current get secure assistant); "
                + "case \"$V\" in " + matchExpr + ") "
                + "case \"$A\" in ''|null|" + ChatGptPowerSession.PACKAGE + "/*) input keyevent 219 ;; *) exit 2 ;; esac ;; "
                + "*) exit 3 ;; esac";
    }

    static boolean isChatGptSelectedForAssistKey(Context context) {
        if (context == null) return false;
        try {
            ComponentName target = ChatGptPowerSession.resolveService(context);
            if (target == null) return false;
            ContentResolver cr = context.getContentResolver();
            String vis = Settings.Secure.getString(cr, "voice_interaction_service");
            String asst = Settings.Secure.getString(cr, "assistant");
            return isAssistKeySafeForChatGpt(vis, asst, target.flattenToString());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static void request(Context context) {
        if (!pending.compareAndSet(false, true)) return;
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            try {
                lastResult = launch(app);
                Log.i(TAG, lastResult);
            } catch (RuntimeException e) {
                lastResult = "unavailable";
                Log.w(TAG, "Cannot start locked voice", e);
            } finally {
                pending.set(false);
            }
        });
    }

    private static boolean stillRequested(Context app, ComponentName target) {
        int powerAct = GeminiPowerService.getPrefInt(app, GeminiPowerService.PREF_POWER_HOLD_ACTION,
                GeminiPowerService.ACTION_GEMINI);
        int wakeAct = GeminiPowerService.getPrefInt(app, GeminiPowerService.PREF_WAKE_WORD_ACTION, 0);
        boolean wantsChatGpt = powerAct == GeminiPowerService.ACTION_CHATGPT
                || wakeAct == GeminiPowerService.ACTION_CHATGPT;
        return target != null && GeminiPowerService.isMasterEnabled(app)
                && wantsChatGpt
                && lockedOrScreenOff(app) && VoiceInteractionService.isActiveService(app, target);
    }

    private static String launch(Context app) {
        ComponentName target = ChatGptPowerSession.resolveService(app);
        if (!stillRequested(app, target)) return "inactive";
        String name = target.flattenToString();
        String vis = Settings.Secure.getString(app.getContentResolver(), "voice_interaction_service");
        String asst = Settings.Secure.getString(app.getContentResolver(), "assistant");
        if (ShizukuHelper.hasPermission() && isAssistKeySafeForChatGpt(vis, asst, name)) {
            // Binding Shizuku may take seconds. Check the foreground user's voice service
            // and assistant setting again in the shell immediately before sending key 219.
            String command = buildAssistKeyShellCommand(name);
            if (command == null) return "invalid_component";
            ShizukuHelper.ExecResult result = ShizukuHelper.exec(app, command);
            // A successful key dispatch is not proof of a visible window. Never send a second
            // request just because the display stayed off.
            if (result.isSuccess()) return "assist_key_sent";
            if (!stillRequested(app, target)) return "cancelled";
        }
        return VoiceAssistInvoker.invokeChatGptVoice(app, target, true)
                ? "voice_session_requested" : "voice_session_rejected";
    }
}
