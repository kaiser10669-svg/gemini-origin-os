package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Method;
import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class VoiceAssistInvoker {

    private static final String TAG = "VoiceAssistInvoker";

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

    // Default: Power button long press with assist + screenshot + gesture source
    public static final int DEFAULT_INVOCATION_TYPE = INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS;
    public static final int DEFAULT_FLAGS = SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT | SHOW_SOURCE_ASSIST_GESTURE;

    private static volatile boolean exemptionsApplied = false;
    private static volatile String lastError = "none";

    public static String getLastError() {
        return lastError;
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

    public static boolean invokeGeminiOverlay(Context context, boolean isLocked) {
        return invokeGeminiOverlay(context, isLocked, DEFAULT_INVOCATION_TYPE, DEFAULT_FLAGS);
    }

    public static boolean invokeGeminiOverlay(Context context, boolean isLocked, int invocationType, int flags) {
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

    public static boolean invokeCircleToSearch(Context context) {
        Bundle args = new Bundle();
        args.putLong("invocation_time_ms", SystemClock.elapsedRealtime());
        args.putInt("omni.entry_point", 1);
        args.putBoolean("micts_trigger", true);
        return callShowSessionFromSession(args, SHOW_WITH_ASSIST | SHOW_WITH_SCREENSHOT | SHOW_SOURCE_ASSIST_GESTURE);
    }

    private static boolean callShowSessionFromSession(Bundle args, int flags) {
        ensureExemptions();
        try {
            Class<?> smClass = Class.forName("android.os.ServiceManager");
            Method getService = smClass.getMethod("getService", String.class);
            IBinder binder = (IBinder) getService.invoke(null, "voiceinteraction");
            if (binder == null) {
                lastError = "voiceinteraction_binder_null";
                Log.e(TAG, lastError);
                return false;
            }

            Class<?> stubClass = Class.forName("com.android.internal.app.IVoiceInteractionManagerService$Stub");
            Method asInterface = stubClass.getMethod("asInterface", IBinder.class);
            Object ivims = asInterface.invoke(null, binder);
            if (ivims == null) {
                lastError = "ivims_null";
                Log.e(TAG, lastError);
                return false;
            }

            Class<?> ivimsClass = Class.forName("com.android.internal.app.IVoiceInteractionManagerService");
            Object result;
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    result = HiddenApiBypass.invoke(
                            ivimsClass,
                            ivims,
                            "showSessionFromSession",
                            null,
                            args,
                            flags,
                            "hyperOS_home"
                    );
                } catch (NoSuchMethodException fallback3) {
                    result = HiddenApiBypass.invoke(
                            ivimsClass,
                            ivims,
                            "showSessionFromSession",
                            null,
                            args,
                            flags
                    );
                }
            } else {
                result = HiddenApiBypass.invoke(
                        ivimsClass,
                        ivims,
                        "showSessionFromSession",
                        null,
                        args,
                        flags
                );
            }

            boolean ok = Boolean.TRUE.equals(result);
            lastError = ok ? "ok" : ("returned_" + result);
            Log.i(TAG, "showSessionFromSession(flags=" + flags + ") -> " + result);
            return ok;
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.e(TAG, "showSessionFromSession failed", t);
            return false;
        }
    }
}
