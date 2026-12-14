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

/**
 * Lightweight silent Foreground Shield that protects KaiAssist from aggressive OEM
 * background killers (ColorOS Athena / DeepThinker and Vivo OriginOS PEM) when the
 * screen sleeps or the app is swiped from Recents.
 *
 * - Enabled by default on ColorOS (OPPO / OnePlus / Realme), optional toggle on OriginOS.
 * - Uses IMPORTANCE_MIN (silent, no sound/vibration/badge/heads-up; users may even hide
 *   the channel in Android notification settings without losing foreground process priority).
 * - Immediately stops itself when Master Switch is paused or the toggle is turned off.
 */
public class KeepAliveShieldService extends Service {

    private static final String CHANNEL_ID = "kai_keepalive_shield_v1";
    private static final int NOTIF_ID = 7410;
    private static final String ACTION_STOP = "com.kaiserdev.geminitrigger.ACTION_SHIELD_STOP";

    private static volatile boolean running = false;

    public static boolean isRunning() {
        return running;
    }

    public static void syncState(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        boolean shouldRun = GeminiPowerService.isMasterEnabled(app)
                && GeminiPowerService.isKeepAliveShieldEnabled(app);
        if (shouldRun) {
            startShield(app);
        } else {
            stopShield(app);
        }
    }

    public static void startShield(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent i = new Intent(app, KeepAliveShieldService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(i);
            } else {
                app.startService(i);
            }
        } catch (Throwable ignored) {
            // Android 12+ background FGS restriction if app isn't exempt yet: fail silently
        }
    }

    public static void stopShield(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        try {
            app.stopService(new Intent(app, KeepAliveShieldService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)
                || !GeminiPowerService.isMasterEnabled(this)
                || !GeminiPowerService.isKeepAliveShieldEnabled(this)) {
            // Always satisfy startForeground contract before stopping to prevent Android 12+ FGS crash
            startForegroundTyped(buildNotification());
            running = false;
            stopForegroundSafely();
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notif = buildNotification();
        startForegroundTyped(notif);
        running = true;

        // If OEM killed AccessibilityService while leaving it listed, heal immediately
        if (GeminiPowerService.instance == null) {
            TriggerActivity.healAccessibilityIfDeadAsync(this, false);
        }
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (GeminiPowerService.isMasterEnabled(this)) {
            if (GeminiPowerService.instance == null) {
                TriggerActivity.healAccessibilityIfDeadAsync(this, false);
            }
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopForegroundSafely();
        super.onDestroy();
    }

    private void startForegroundTyped(Notification notif) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (Throwable t) {
            try {
                startForeground(NOTIF_ID, notif);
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) {
                return;
            }
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Щит от сна (фоновая защита)",
                    NotificationManager.IMPORTANCE_MIN
            );
            ch.setDescription("Удерживает KaiAssist от выгрузки системой ColorOS / OriginOS. Канал можно скрыть в настройках — защита сохранится.");
            ch.setShowBadge(false);
            ch.enableLights(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            ch.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, InfoActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this,
                7411,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String osLabel = RomProfile.getOsShortLabel(this);
        boolean a11yAlive = GeminiPowerService.instance != null;
        String text = a11yAlive
                ? ("Защита от выгрузки " + osLabel + " активна")
                : ("Восстановление службы " + osLabel + "...");

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr("KaiAssist активен"))
                .setContentText(L10n.tr(text))
                .setContentIntent(contentPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED);
        }
        return b.build();
    }
}
