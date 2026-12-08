package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.Executor;

/**
 * Brand-agnostic screenshot-share and external assistant launcher helper used by
 * GeminiPowerService trigger actions.
 */
final class ScreenCaptureShareHelper {

    private static final String GSA_PKG = GoogleVoiceSessionHelper.GSA_PKG;
    private static final String BARD_PKG = "com.google.android.apps.bard";
    private static final String BARD_ENTRY = "com.google.android.apps.bard.shellapp.BardEntryPointActivity";
    private static final String LENS_ENTRY = "com.google.android.apps.search.lens.LensShareEntryPointActivity";

    private ScreenCaptureShareHelper() {
    }

    static void launchExternalAssistantApp(
            final Context context,
            String[] candidatePackages,
            String[] voiceActivities,
            String customVoiceAction,
            final String missingToast
    ) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        PackageManager pm = appCtx.getPackageManager();
        if (pm == null) return;

        if (customVoiceAction != null && !customVoiceAction.isEmpty()) {
            for (String pkg : candidatePackages) {
                try {
                    Intent vi = new Intent(customVoiceAction);
                    vi.setPackage(pkg);
                    vi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    if (vi.resolveActivity(pm) != null) {
                        appCtx.startActivity(vi);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (voiceActivities != null) {
            for (String pkg : candidatePackages) {
                for (String cls : voiceActivities) {
                    try {
                        Intent ai = new Intent();
                        ai.setComponent(new ComponentName(pkg, cls));
                        ai.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        if (ai.resolveActivity(pm) != null) {
                            appCtx.startActivity(ai);
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        for (String pkg : candidatePackages) {
            try {
                Intent assist = new Intent(Intent.ACTION_ASSIST);
                assist.setPackage(pkg);
                assist.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (assist.resolveActivity(pm) != null) {
                    appCtx.startActivity(assist);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        for (String pkg : candidatePackages) {
            try {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    appCtx.startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                android.widget.Toast.makeText(appCtx, missingToast, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    static void dispatchCustomPrompt(Context context, String promptText, boolean directChat) {
        if (context == null) return;
        String clean = promptText != null ? promptText.trim() : "";
        try {
            if (!clean.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Gemini Prompt", clean));
                }
            }
        } catch (Throwable ignored) {
        }
        GeminiPowerService.performHaptic(context);
        if (directChat && !clean.isEmpty()) {
            try {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, clean);
                send.setComponent(new ComponentName(BARD_PKG, BARD_ENTRY));
                send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(send);
                return;
            } catch (Throwable ignored) {
            }
        }
        TriggerActivity.launchGeminiOverlay(context.getApplicationContext());
    }

    static void captureAndDispatch(
            final AccessibilityService svc,
            final Handler handler,
            final Context context,
            final boolean toGeminiChat
    ) {
        if (svc == null) return;
        try {
            Executor mainExec = new Executor() {
                @Override
                public void execute(Runnable command) {
                    handler.post(command);
                }
            };
            svc.takeScreenshot(Display.DEFAULT_DISPLAY, mainExec, new AccessibilityService.TakeScreenshotCallback() {
                @Override
                public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                    Bitmap swBmp = null;
                    try (HardwareBuffer hb = screenshot.getHardwareBuffer()) {
                        ColorSpace cs = screenshot.getColorSpace();
                        Bitmap hwBmp = Bitmap.wrapHardwareBuffer(hb, cs);
                        if (hwBmp != null) {
                            try {
                                swBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false);
                            } finally {
                                hwBmp.recycle();
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    if (swBmp == null) return;
                    try {
                        File outFile = ScreenshotProvider.getScreenshotFile(context);
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            swBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                            fos.flush();
                        } finally {
                            swBmp.recycle();
                        }
                        Uri imageUri = ScreenshotProvider.getScreenshotUri();
                        ComponentName primary = toGeminiChat
                                ? new ComponentName(BARD_PKG, BARD_ENTRY)
                                : new ComponentName(GSA_PKG, LENS_ENTRY);
                        if (tryShareImage(context, imageUri, primary, null)) return;
                        if (tryShareImage(context, imageUri, new ComponentName(GSA_PKG, LENS_ENTRY), null)) return;
                        tryShareImage(context, imageUri, null, GSA_PKG);
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean tryShareImage(Context context, Uri imageUri, ComponentName component, String pkg) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/jpeg");
            intent.putExtra(Intent.EXTRA_STREAM, imageUri);
            intent.setClipData(ClipData.newRawUri("screenshot", imageUri));
            if (component != null) {
                intent.setComponent(component);
            } else if (pkg != null) {
                intent.setPackage(pkg);
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
