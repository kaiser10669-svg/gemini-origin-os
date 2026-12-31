package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.ContentProviderClient;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.service.voice.VoiceInteractionService;
import android.util.Log;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class VoiceAssistInvoker {

    private static final String TAG = "VoiceAssistInvoker";
    private static final String GSA_PUBLIC_AUTHORITY = "com.google.android.googlequicksearchbox.GsaPublicContentProvider";
    private static final String GSA_THAW_URI_STR =
            "content://com.google.android.googlequicksearchbox.GsaPublicContentProvider/publicvalue/lens_oem_availability";
    private static volatile Uri cachedThawUri;

    // AOSP VoiceInteractionSession SHOW_* flags
    public static final int SHOW_WITH_ASSIST = 1;
    public static final int SHOW_WITH_SCREENSHOT = 2;
    public static final int SHOW_SOURCE_ASSIST_GESTURE = 4;
    public static final int SHOW_SOURCE_APPLICATION = 8;
    public static final int SHOW_SOURCE_ACTIVITY = 16;
    public static final int SHOW_SOURCE_PUSH_TO_TALK = 32;

    // AOSP Assistant invocation types
    public static final int INVOCATION_TYPE_GESTURE = 1;
    public static final int INVOCATION_TYPE_HOME_BUTTON_LONG_PRESS = 5;
    public static final int INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS = 6;
    static final int INVOCATION_TYPE_ASSIST_BUTTON = 7;

    // Default: Power button long press with assist + screenshot + gesture source
    public static final int DEFAULT_INVOCATION_TYPE = INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS;
    public static final int DEFAULT_FLAGS = SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT | SHOW_SOURCE_ASSIST_GESTURE;

    private static volatile boolean exemptionsApplied = false;
    private static volatile String lastError = "none";

    // Cached binder & reflection handles for sub-millisecond invocation
    private static volatile IBinder cachedBinder;
    private static volatile Object cachedIvims;
    private static volatile Class<?> cachedIvimsClass;
    private static volatile Method cachedGetService;
    private static volatile Method cachedAsInterface;
    private static volatile int cachedArgCount = 0; // 4 for API 34+, 3 for older

    public static String getLastError() {
        return lastError;
    }

    public static void setLastError(String err) {
        lastError = (err != null && !err.isEmpty()) ? err : "none";
    }

    /**
     * Checks whether Android's active VoiceInteractionService actually points to Google App or Gemini.
     * Calling showSessionFromSession() when OriginOS/ColorOS has reset voice_interaction_service
     * back to Jovi/Breeno would re-launch the Chinese assistant in a loop instead of Gemini!
     */
    static boolean googleServiceSelected(Context context) {
        try {
            String component = android.provider.Settings.Secure.getString(
                    context.getContentResolver(), "voice_interaction_service");
            return canTemporarilyReplaceGoogleService(component);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static boolean isGoogleVoiceInteractionActive(Context context) {
        if (context == null) {
            return true;
        }
        try {
            ContentResolver cr = context.getContentResolver();
            String vis = android.provider.Settings.Secure.getString(cr, "voice_interaction_service");
            String asst = android.provider.Settings.Secure.getString(cr, "assistant");
            return isGoogleVoiceInteractionValue(vis, asst);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Pure-JVM helper evaluating whether configured VIS/assistant values can actually back
     * IVoiceInteractionManagerService.showSessionFromSession().
     * Note: standalone com.google.android.apps.bard does NOT export a VoiceInteractionService on
     * Android 14-17; empty vis + assistant=bard must return false so TriggerActivity restores GSA VIS.
     */
    public static boolean isGoogleVoiceInteractionValue(String vis, String assistant) {
        if (vis != null && !vis.trim().isEmpty()) {
            if (vis.contains("com.google.android.googlequicksearchbox")) {
                return true;
            }
            // Future-proof: accept Bard ONLY if explicitly registered as a VoiceInteractionService
            return vis.contains("com.google.android.apps.bard") && vis.contains("VoiceInteraction");
        }
        return assistant != null && assistant.contains("com.google.android.googlequicksearchbox");
    }

    /** Only borrow a configured Google service. An assistant activity alone cannot be restored as a VIS. */
    public static boolean canTemporarilyReplaceGoogleService(String service) {
        return service != null && (service.startsWith("com.google.android.googlequicksearchbox/")
                || service.startsWith("com.google.android.apps.bard/"))
                && isGoogleVoiceInteractionValue(service, null);
    }

    public static boolean isChatGptVoiceInteractionValue(String service) {
        String prefix = ChatGptPowerSession.PACKAGE + "/";
        return service != null && service.startsWith(prefix) && service.length() > prefix.length();
    }

    public static void warmUp() {
        ensureExemptions();
        try {
            resolveService();
        } catch (Throwable ignored) {
        }
    }

    private static void ensureExemptions() {
        if (!exemptionsApplied && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("L");
                exemptionsApplied = true;
            } catch (Throwable t) {
                Log.w(TAG, "addHiddenApiExemptions failed", t);
            }
        }
    }

    private static synchronized Object resolveService() throws Exception {
        IBinder b = cachedBinder;
        Object svc = cachedIvims;
        if (b != null && svc != null && b.isBinderAlive()) {
            return svc;
        }
        if (cachedGetService == null) {
            Class<?> smClass = Class.forName("android.os.ServiceManager");
            cachedGetService = smClass.getMethod("getService", String.class);
        }
        IBinder binder = (IBinder) cachedGetService.invoke(null, "voiceinteraction");
        if (binder == null) {
            cachedBinder = null;
            cachedIvims = null;
            return null;
        }
        if (cachedAsInterface == null) {
            Class<?> stubClass = Class.forName("com.android.internal.app.IVoiceInteractionManagerService$Stub");
            cachedAsInterface = stubClass.getMethod("asInterface", IBinder.class);
        }
        if (cachedIvimsClass == null) {
            cachedIvimsClass = Class.forName("com.android.internal.app.IVoiceInteractionManagerService");
        }
        Object ivims = cachedAsInterface.invoke(null, binder);
        if (ivims != null) {
            cachedBinder = binder;
            cachedIvims = ivims;
        }
        return ivims;
    }

    private static final AtomicBoolean warming = new AtomicBoolean();
    private static final Executor voiceWarmup = Executors.newSingleThreadExecutor(
            r -> new Thread(r, "KaiAssist-VoiceWarmup"));

    // The provider may be starting after an OEM cleanup. Never queue a backlog
    // of probes or delay the user-facing request waiting for its response.
    static void warmForVoice(Context context) {
        if (context == null) return;
        if (Looper.myLooper() != Looper.getMainLooper() || !KaiGuard.observing()) {
            thawGoogleAssistant(context);
            return;
        }
        if (!warming.compareAndSet(false, true)) return;
        try {
            Context app = context.getApplicationContext();
            voiceWarmup.execute(() -> {
                try { thawGoogleAssistant(app); }
                finally { warming.set(false); }
            });
        } catch (RuntimeException unavailable) {
            warming.set(false);
        }
    }

    public static void thawGoogleAssistant(Context context) {
        if (context == null) {
            return;
        }
        ContentProviderClient client = null;
        try {
            ContentResolver cr = context.getContentResolver();
            if (cr == null) {
                return;
            }
            client = cr.acquireUnstableContentProviderClient(GSA_PUBLIC_AUTHORITY);
            if (client != null) {
                try {
                    Uri thawUri = cachedThawUri;
                    if (thawUri == null) {
                        thawUri = Uri.parse(GSA_THAW_URI_STR);
                        cachedThawUri = thawUri;
                    }
                    client.getType(thawUri);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (client != null) {
                try {
                    client.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public static boolean invokeGeminiOverlay(Context context, boolean isLocked) {
        return invokeGeminiOverlay(context, isLocked, DEFAULT_INVOCATION_TYPE, DEFAULT_FLAGS);
    }

    public static boolean invokeGeminiOverlay(Context context, boolean isLocked, int invocationType, int flags) {
        // A delayed Google retry must never pass screen context to ChatGPT.
        if (ChatGptPowerSession.isChatGptService(context)) return false;
        warmForVoice(context);
        Bundle args = new Bundle();
        args.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
        if (invocationType > 0) {
            args.putInt("invocation_type", invocationType);
        }
        if (isLocked) {
            args.putInt("invocation_phone_state", 4);
        }
        return callShowSessionFromSession(args, flags);
    }

    static boolean invokeChatGptVoice(Context context, ComponentName target, boolean locked) {
        try {
            if (target == null || !ChatGptPowerSession.PACKAGE.equals(target.getPackageName())
                    || !VoiceInteractionService.isActiveService(context, target)) return false;
            Bundle args = new Bundle();
            args.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
            args.putInt("invocation_type", locked ? INVOCATION_TYPE_ASSIST_BUTTON
                    : INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS);
            if (locked) args.putInt("invocation_phone_state", 4);
            // A voice-only invocation must not request the screen or the view hierarchy.
            return callShowSessionFromSession(args, SHOW_SOURCE_ASSIST_GESTURE);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /**
     * Pure-JVM check whether a VoiceInteractionService package is a user-chosen assistant
     * (e.g. MUSE com.facebook.aura, ChatGPT, Perplexity, DeepSeek, Doubao, Alice, Google)
     * rather than KaiAssist itself or an OEM stock Chinese assistant (Vivo Jovi / OPPO Breeno).
     */
    public static boolean isCustomAssistantPackage(String selfPkg, String pkg) {
        if (pkg == null) return false;
        String p = pkg.trim();
        if (p.isEmpty()) return false;
        if (selfPkg != null && !selfPkg.isEmpty() && p.equals(selfPkg)) return false;
        return !p.startsWith("com.vivo.")
                && !p.startsWith("com.oplus.")
                && !p.startsWith("com.coloros.")
                && !p.startsWith("com.heytap.");
    }

    private static ComponentName resolveActiveCustomAssistant(Context context) {
        if (context == null) return null;
        try {
            String vis = android.provider.Settings.Secure.getString(
                    context.getContentResolver(), "voice_interaction_service");
            if (vis == null || vis.trim().isEmpty()) return null;
            ComponentName active = ComponentName.unflattenFromString(vis.trim());
            if (active == null) return null;
            if (!isCustomAssistantPackage(context.getPackageName(), active.getPackageName())) {
                return null;
            }
            return VoiceInteractionService.isActiveService(context, active) ? active : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static boolean hasActiveCustomAssistant(Context context) {
        return resolveActiveCustomAssistant(context) != null;
    }

    static boolean isActiveCustomAssistantPackage(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        ComponentName active = resolveActiveCustomAssistant(context);
        return active != null && packageName.equals(active.getPackageName());
    }

    static String getActiveCustomAssistantPackage(Context context) {
        ComponentName active = resolveActiveCustomAssistant(context);
        return active != null ? active.getPackageName() : null;
    }

    /**
     * Invokes Android's active default VoiceInteractionService overlay (e.g. MUSE com.facebook.aura,
     * Perplexity, DeepSeek, ChatGPT, Alice, or Google), including from the lock screen.
     * Adapted from community MUSE integration (xylbea/reroute).
     */
    static boolean invokeActiveDefaultAssistantVoice(Context context, boolean locked) {
        try {
            ComponentName target = resolveActiveCustomAssistant(context);
            if (target == null) return false;
            String pkg = target.getPackageName();
            boolean isGoogle = "com.google.android.googlequicksearchbox".equals(pkg)
                    || "com.google.android.apps.bard".equals(pkg);
            if (isGoogle) {
                warmForVoice(context);
            }
            Bundle args = new Bundle();
            args.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
            args.putInt("invocation_type", locked ? INVOCATION_TYPE_ASSIST_BUTTON
                    : INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS);
            if (locked) args.putInt("invocation_phone_state", 4);
            int primaryFlags = isGoogle
                    ? (SHOW_WITH_ASSIST | SHOW_SOURCE_ASSIST_GESTURE)
                    : SHOW_SOURCE_ASSIST_GESTURE;
            int fallbackFlags = isGoogle
                    ? DEFAULT_FLAGS
                    : (SHOW_WITH_ASSIST | SHOW_SOURCE_ASSIST_GESTURE);
            if (callShowSessionFromSession(args, primaryFlags)) {
                return true;
            }
            if (lastError != null && lastError.startsWith("SecurityException")) {
                return false;
            }
            return callShowSessionFromSession(args, fallbackFlags);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static boolean invokeCircleToSearch(Context context) {
        return invokeCircleToSearch(context, false);
    }

    public static boolean invokeCircleToSearch(Context context, boolean alternateFlags) {
        if (ChatGptPowerSession.isChatGptService(context)) return false;
        thawGoogleAssistant(context);
        Bundle args = new Bundle();
        args.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
        args.putInt("omni.entry_point", 1);
        args.putBoolean("micts_trigger", true);
        int flags = alternateFlags
                ? (SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT)
                : (SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT | SHOW_SOURCE_ASSIST_GESTURE);
        return callShowSessionFromSession(args, flags);
    }

    private static boolean callShowSessionFromSession(Bundle args, int flags) {
        ensureExemptions();
        try {
            Object ivims = resolveService();
            if (ivims == null || cachedIvimsClass == null) {
                lastError = "voiceinteraction_service_unavailable";
                Log.e(TAG, lastError);
                return false;
            }

            Object result;
            int mode = cachedArgCount;
            if (mode == 4 || (mode == 0 && Build.VERSION.SDK_INT >= 34)) {
                try {
                    result = HiddenApiBypass.invoke(
                            cachedIvimsClass,
                            ivims,
                            "showSessionFromSession",
                            null,
                            args,
                            flags,
                            "hyperOS_home"
                    );
                    cachedArgCount = 4;
                } catch (SecurityException secTag) {
                    // Strict Android 15/16 ROMs can reject foreign attributionTag -> retry cleanly with null tag
                    result = HiddenApiBypass.invoke(
                            cachedIvimsClass,
                            ivims,
                            "showSessionFromSession",
                            null,
                            args,
                            flags,
                            (String) null
                    );
                    cachedArgCount = 4;
                } catch (NoSuchMethodException fallback3) {
                    result = HiddenApiBypass.invoke(
                            cachedIvimsClass,
                            ivims,
                            "showSessionFromSession",
                            null,
                            args,
                            flags
                    );
                    cachedArgCount = 3;
                }
            } else {
                result = HiddenApiBypass.invoke(
                        cachedIvimsClass,
                        ivims,
                        "showSessionFromSession",
                        null,
                        args,
                        flags
                );
                cachedArgCount = 3;
            }

            boolean ok = Boolean.TRUE.equals(result);
            lastError = ok ? "ok" : ("returned_" + result);
            Log.i(TAG, "showSessionFromSession(flags=" + flags + ") -> " + result);
            return ok;
        } catch (Throwable t) {
            cachedBinder = null;
            cachedIvims = null;
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.e(TAG, "showSessionFromSession failed", t);
            return false;
        }
    }
}
