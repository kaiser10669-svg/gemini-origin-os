package com.kaiserdev.geminitrigger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import java.util.Locale;

/**
 * Foreground Service for resumable offline AI model downloads (Tier 1 Smart Pro 110 MB
 * & Tier 2 Ultra Diffusion 1.23 GB) so OriginOS / ColorOS never kills downloads when the
 * user minimizes the app or turns off the screen.
 */
public class ModelDownloadService extends Service {

    public static final String ACTION_START_SUITE = "com.kaiserdev.geminitrigger.ACTION_DL_SUITE";
    public static final String ACTION_START_ULTRA = "com.kaiserdev.geminitrigger.ACTION_DL_ULTRA";
    public static final String ACTION_PAUSE = "com.kaiserdev.geminitrigger.ACTION_DL_PAUSE";

    private static final String CHANNEL_ID = "kai_ai_model_downloads";
    private static final int NOTIF_PROGRESS_ID = 7401;
    private static final int NOTIF_DONE_ID = 7402;
    private static final int NOTIF_ERROR_ID = 7403;

    private NotificationManager nm;
    private long lastNotifUpdateMs = 0L;
    private String currentTitle = "Загрузка AI-моделей";
    private volatile boolean userPaused = false;

    public static void startSuiteDownload(Context context) {
        startAction(context, ACTION_START_SUITE);
    }

    public static void startUltraDownload(Context context) {
        startAction(context, ACTION_START_ULTRA);
    }

    public static void pauseDownload(Context context) {
        AiModelManager.cancelDownload();
        if (context == null) return;
        try {
            Intent i = new Intent(context.getApplicationContext(), ModelDownloadService.class);
            i.setAction(ACTION_PAUSE);
            context.getApplicationContext().startService(i);
        } catch (Throwable ignored) {
        }
    }

    private static void startAction(Context context, String action) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        Intent i = new Intent(app, ModelDownloadService.class);
        i.setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(i);
            } else {
                app.startService(i);
            }
        } catch (Throwable t) {
            // Fallback directly if FGS start was denied
            if (ACTION_START_ULTRA.equals(action)) {
                AiModelManager.downloadUltraAsync(app, null);
            } else {
                AiModelManager.downloadSuiteAsync(app, null);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_PAUSE.equals(action)) {
            userPaused = true;
            AiModelManager.cancelDownload();
            stopForegroundSafely();
            stopSelf();
            return START_NOT_STICKY;
        }
        userPaused = false;
        if (nm != null) {
            try {
                nm.cancel(NOTIF_ERROR_ID);
            } catch (Throwable ignored) {
            }
        }

        final boolean isUltra = ACTION_START_ULTRA.equals(action);
        currentTitle = isUltra
                ? "AI-Студия · Загрузка Ultra AI (1.23 ГБ)"
                : "AI-Студия · Загрузка AI-пакета Pro";

        Notification initial = buildProgressNotification(
                currentTitle,
                "Подготовка и проверка докачки...",
                0,
                true
        );
        startForegroundTyped(initial);

        AiModelManager.DownloadCallback svcCallback = new AiModelManager.DownloadCallback() {
            @Override
            public void onProgress(long downloadedBytes, long totalBytes, int speedKbSec, String stageText) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastNotifUpdateMs < 450L && downloadedBytes < totalBytes) {
                    return;
                }
                lastNotifUpdateMs = now;
                int permille = totalBytes > 0L
                        ? (int) Math.max(0L, Math.min(1000L, (downloadedBytes * 1000L) / totalBytes))
                        : 0;
                int pct = Math.round(permille / 10f);
                String spd = speedKbSec > 0
                        ? (" · " + (speedKbSec >= 1024
                                ? String.format(Locale.US, "%.1f МБ/с", speedKbSec / 1024.0)
                                : (speedKbSec + " КБ/с")))
                        : "";
                String text = pct + "% (" + AiModelManager.formatSizeMb(downloadedBytes)
                        + " / " + AiModelManager.formatSizeMb(totalBytes) + ")" + spd;
                if (nm != null) {
                    try {
                        nm.notify(NOTIF_PROGRESS_ID, buildProgressNotification(currentTitle, text, permille, false));
                    } catch (Throwable ignored) {
                    }
                }
            }

            @Override
            public void onComplete(boolean ok, String message) {
                stopForegroundSafely();
                if (nm != null) {
                    try {
                        nm.cancel(NOTIF_PROGRESS_ID);
                        if (ok) {
                            nm.cancel(NOTIF_ERROR_ID);
                            nm.notify(NOTIF_DONE_ID, buildDoneNotification(
                                    isUltra ? "Ultra AI готов к работе ✦" : "AI-пакет Pro готов к работе",
                                    message != null ? message : "Все модели проверены (SHA-256 OK)"
                            ));
                        } else if (!userPaused) {
                            String errText = (message != null && !message.trim().isEmpty())
                                    ? message.trim()
                                    : "Обрыв сети или нехватка памяти. Нажмите «Повторить» для докачки.";
                            nm.notify(NOTIF_ERROR_ID, buildErrorNotification(
                                    isUltra,
                                    isUltra ? "Загрузка Ultra AI прервана" : "Загрузка AI-пакета прервана",
                                    errText
                            ));
                        }
                    } catch (Throwable ignored) {
                    }
                }
                stopSelf();
            }
        };

        if (isUltra) {
            AiModelManager.downloadUltraAsync(this, svcCallback);
        } else {
            AiModelManager.downloadSuiteAsync(this, svcCallback);
        }
        return START_NOT_STICKY;
    }

    private void startForegroundTyped(Notification notif) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_PROGRESS_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_PROGRESS_ID, notif);
            }
        } catch (Throwable t) {
            try {
                startForeground(NOTIF_PROGRESS_ID, notif);
            } catch (Throwable ignored) {
            }
        }
    }

    private void stopForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Загрузка офлайн AI-моделей",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("Прогресс фоновой загрузки нейросетей AI-Студии (LaMa / Ultra AI)");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildProgressNotification(String title, String content, int permille, boolean indeterminate) {
        Intent openIntent = new Intent(this, AiEraserActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent openPi = PendingIntent.getActivity(this, 7401, openIntent, piFlags);

        Intent pauseIntent = new Intent(this, ModelDownloadService.class);
        pauseIntent.setAction(ACTION_PAUSE);
        PendingIntent pausePi = PendingIntent.getService(this, 7402, pauseIntent, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr(title))
                .setContentText(L10n.tr(content))
                .setContentIntent(openPi)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(1000, permille, indeterminate)
                .addAction(new Notification.Action.Builder(0, L10n.tr("Пауза"), pausePi).build());
        return b.build();
    }

    private Notification buildDoneNotification(String title, String content) {
        Intent openIntent = new Intent(this, AiEraserActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent openPi = PendingIntent.getActivity(this, 7403, openIntent, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr(title))
                .setContentText(L10n.tr(content))
                .setContentIntent(openPi)
                .setAutoCancel(true);
        return b.build();
    }

    private Notification buildErrorNotification(boolean isUltra, String title, String content) {
        Intent openIntent = new Intent(this, AiEraserActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent openPi = PendingIntent.getActivity(this, 7404, openIntent, piFlags);

        Intent retryIntent = new Intent(this, ModelDownloadService.class);
        retryIntent.setAction(isUltra ? ACTION_START_ULTRA : ACTION_START_SUITE);
        PendingIntent retryPi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? PendingIntent.getForegroundService(this, 7405, retryIntent, piFlags)
                : PendingIntent.getService(this, 7405, retryIntent, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr(title))
                .setContentText(L10n.tr(content))
                .setStyle(new Notification.BigTextStyle().bigText(L10n.tr(content)))
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(0, L10n.tr("Повторить"), retryPi).build());
        return b.build();
    }
}
