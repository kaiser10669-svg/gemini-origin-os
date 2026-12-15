package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Direct bridge to Vivo OriginOS native on-device AI services (100% offline / zero VPN, PRO-gated):
 *  1) Opens "Большие модели ИИ-сервисов" (Offline Large AI Models) with a 120s Copilot
 *     interception pause so KaiAssist NEVER kicks the user out of model download/detail screens.
 *  2) Hands off any photo straight to Vivo Gallery's built-in NPU AI Eraser / Editor
 *     (powered locally by Vivo's "Большая модель удаления объектов с изображений" without VPN).
 */
public final class VivoNativeAiHelper {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final long OFFLINE_MODELS_PAUSE_MS = 120_000L;

    private VivoNativeAiHelper() {
    }

    /** Pure-JVM access policy helper: Vivo native AI eraser unban requires KaiAssist PRO. */
    public static boolean isEraserUnbanPermitted(boolean isProActive) {
        return isProActive;
    }

    /**
     * Checks PRO license before exposing Vivo AI Eraser unban flows.
     * If inactive, displays a notice and opens KaiAssist PRO Access dialog (in both Full & Lite).
     */
    private static boolean ensureProAccess(final Context context, final Runnable onUnlocked) {
        if (context == null) return false;
        if (isEraserUnbanPermitted(ProLicenseManager.isProActive(context))) {
            return true;
        }
        L10n.makeToast(
                context,
                "Разбан ИИ-ластика Vivo без VPN доступен в KaiAssist PRO",
                Toast.LENGTH_LONG
        ).show();
        if (context instanceof Activity) {
            final Activity act = (Activity) context;
            if (!act.isFinishing() && !act.isDestroyed()) {
                act.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        ProLicenseDialogs.showProLicenseDialog(act, new Runnable() {
                            @Override
                            public void run() {
                                if (onUnlocked != null && ProLicenseManager.isProActive(act)) {
                                    onUnlocked.run();
                                }
                            }
                        });
                    }
                });
            }
        }
        return false;
    }

    /**
     * Opens Vivo's "Большие модели ИИ-сервисов" / BlueAI screen while pausing KaiAssist's
     * Copilot interception for 2 minutes so every offline model subpage opens cleanly (PRO-gated).
     */
    public static void openVivoOfflineModelsScreen(final Context context) {
        if (context == null) return;
        if (!ensureProAccess(context, new Runnable() {
            @Override
            public void run() {
                openVivoOfflineModelsScreen(context);
            }
        })) {
            return;
        }
        GeminiPowerService.pauseCopilotInterceptTemporarily(OFFLINE_MODELS_PAUSE_MS);

        // 1) Verified OriginOS 7 direct action for "Большие модели ИИ-сервисов" (zero Shizuku/Root required)
        try {
            Intent offlineAi = new Intent("com.vivo.gallery.ACTION_OFFLINE_AI_SERVICE");
            offlineAi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(offlineAi);
            L10n.makeToast(context, "Открыты «Большие модели ИИ-сервисов» (перехват BlueLM на паузе 2 мин)", Toast.LENGTH_LONG).show();
            return;
        } catch (Throwable ignored) {
        }

        final String[][] candidates = new String[][]{
                {"com.vivo.gallery", "com.android.gallery3d.vivo.OfflineAIServiceSettingActivity"},
                {"com.android.settings", "com.android.settings.Settings$JoviSettingsActivity"},
                {"com.vivo.ai.copilot", "com.vivo.ai.copilot.business.settings.activity.LargeModelSettingActivity"},
                {"com.vivo.aiengine", "com.vivo.aiengine.model.LocalModelActivity"},
                {"com.vivo.bluelm", "com.vivo.bluelm.MainActivity"}
        };
        for (String[] pair : candidates) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(pair[0], pair[1]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                L10n.makeToast(context, "Перехват BlueLM на паузе (2 мин) — можно свободно открывать офлайн-модели.", Toast.LENGTH_LONG).show();
                return;
            } catch (Throwable ignored) {
            }
        }

        // Try Shizuku shell lookup for the exact Large Models / BlueAI activity on the current OriginOS build
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            final Context appCtx = context.getApplicationContext();
            EXEC.execute(() -> {
                String cmd = "ACT=$(dumpsys package com.vivo.aiengine com.vivo.ai.copilot com.vivo.bluelm 2>/dev/null"
                        + " | grep -iE 'model|blueai|copilot.*setting' | grep -oE 'com\\.vivo\\.[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+' | head -n 1);"
                        + " if [ -n \"$ACT\" ]; then am start -n \"$ACT\"; else am start -a android.settings.SETTINGS; fi";
                ShizukuHelper.exec(appCtx, cmd);
            });
            L10n.makeToast(context,
                    "Перехват BlueLM на паузе (2 мин). Откройте BlueAI → Большие модели ИИ-сервисов.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        try {
            Intent i = new Intent(Settings.ACTION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            L10n.makeToast(context,
                    "Перехват BlueLM на паузе (2 мин). Откройте: BlueAI → Большие модели ИИ-сервисов.",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Launches Vivo's native Gallery AI Editor / Eraser (NPU, zero VPN once offline model is installed, PRO-gated).
     * If a Bitmap is provided, exports a lossless temp PNG via ScreenshotProvider and sends ACTION_EDIT
     * straight to com.vivo.gallery; otherwise opens Vivo Gallery directly.
     */
    public static void launchVivoNativeEraser(final Context context, final Bitmap photo) {
        if (context == null) return;
        if (!ensureProAccess(context, new Runnable() {
            @Override
            public void run() {
                launchVivoNativeEraser(context, photo);
            }
        })) {
            return;
        }
        GeminiPowerService.pauseCopilotInterceptTemporarily(30_000L);

        if (photo != null && !photo.isRecycled()) {
            try {
                File outFile = ScreenshotProvider.getScreenshotFile(context);
                File parent = outFile.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    photo.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    fos.flush();
                }
                Uri uri = ScreenshotProvider.getScreenshotUri();
                // 1) Explicit OriginOS Gallery Photo Editor (FilterShowActivity -> "ИИ-ретушь" NPU eraser, zero resolver dialog)
                Intent directEdit = new Intent(Intent.ACTION_EDIT);
                directEdit.setComponent(new ComponentName(
                        "com.vivo.gallery", "com.vivo.photoeditormodule.FilterShowActivity"));
                directEdit.setDataAndType(uri, "image/png");
                directEdit.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    context.startActivity(directEdit);
                    L10n.makeToast(context, "Открыто в редакторе Vivo → «ИИ-ретушь». Если ждёт облако — выключите сеть на 5 с, сработает офлайн NPU!", Toast.LENGTH_LONG).show();
                    return;
                } catch (Throwable ignored) {
                }

                Intent edit = new Intent(Intent.ACTION_EDIT);
                edit.setDataAndType(uri, "image/png");
                edit.setPackage("com.vivo.gallery");
                edit.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    context.startActivity(edit);
                    L10n.makeToast(context, "Открыто в редакторе Vivo (ИИ-ластик NPU без VPN)", Toast.LENGTH_SHORT).show();
                    return;
                } catch (Throwable ignored) {
                }

                // Fallback: VIEW in Vivo Gallery (user taps Edit -> AI Erase)
                Intent view = new Intent(Intent.ACTION_VIEW);
                view.setDataAndType(uri, "image/png");
                view.setPackage("com.vivo.gallery");
                view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    context.startActivity(view);
                    L10n.makeToast(context, "Открыто в Галерее Vivo → Редактировать → ИИ-ластик", Toast.LENGTH_LONG).show();
                    return;
                } catch (Throwable ignored) {
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage("com.vivo.gallery");
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(launch);
                L10n.makeToast(context, "Откройте фото → Редактировать → ИИ-ластик (офлайн NPU без VPN)", Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Throwable ignored) {
        }
        L10n.makeToast(context, "Галерея Vivo (com.vivo.gallery) не найдена на этом устройстве", Toast.LENGTH_SHORT).show();
    }
}
