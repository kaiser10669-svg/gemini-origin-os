package com.kaiserdev.geminitrigger;

import android.app.Notification;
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
 * - Explicit preferences take precedence over adaptive protection.
 * - Visibility of the required service notification is controlled by the user.
 */
public class KeepAliveShieldService extends Service {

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
            if (!running) startShield(app);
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
            if (app.stopService(new Intent(app, KeepAliveShieldService.class))) running = false;
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            ServiceChannels.ensure(this, ServiceChannels.SHIELD);
        } catch (RuntimeException unavailable) {
            stopSelf();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action) || !GeminiPowerService.isMasterEnabled(this)
                || !GeminiPowerService.isKeepAliveShieldEnabled(this)) {
            running = false;
            stopForegroundSafely();
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if (!running) {
            try {
                Notification n = buildNotification();
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                running = true;
            } catch (RuntimeException unavailable) {
                running = false;
                stopSelfResult(startId);
                return START_NOT_STICKY;
            }
            GeminiPowerService svc = GeminiPowerService.instance;
            if (svc != null) svc.notifyStatusChanged();
        }

        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (GeminiPowerService.isMasterEnabled(this)) {
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopForegroundSafely();
        super.onDestroy();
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

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, InfoActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                this,
                7411,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder b = new Notification.Builder(this, ServiceChannels.SHIELD)
                .setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle(L10n.tr("Защита от выгрузки"))
                .setContentIntent(contentPi)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(ServiceChannels.settingsAction(this, ServiceChannels.SHIELD));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED);
        }
        return b.build();
    }
}
