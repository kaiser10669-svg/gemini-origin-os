package com.kaiserdev.geminitrigger;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;

/**
 * High-visibility ("aggressive") OTA Update Notification Engine.
 * - Creates an IMPORTANCE_HIGH heads-up channel with sound + double-pulse vibration + lockscreen badge.
 * - Pins a persistent reminder notification with a 1-tap "Обновить сейчас" action button.
 * - Re-alerts every 2 hours while the installed version remains older than kaistudio.ru's manifest.
 * - Auto-dismisses immediately once the user installs the latest version (or disables auto-check / Master Switch).
 */
public final class UpdateNotificationHelper {

    public static final String CHANNEL_ID = "kai_ota_urgent_v1";
    public static final int NOTIF_ID = 38091;

    private static final String PREFS_NAME = "gemini_update_notif_prefs";
    private static final String KEY_LAST_NOTIF_TS = "last_notif_ts";
    private static final String KEY_LAST_NOTIF_CODE = "last_notif_code";
    private static final String KEY_LAST_POPUP_TS = "last_popup_ts";
    private static final String KEY_LAST_POPUP_CODE = "last_popup_code";

    private static final long RENOTIFY_INTERVAL_MS = 2L * 60L * 60L * 1000L; // Re-alert every 2 hours until updated
    private static final long ALARM_INTERVAL_MS = 3L * 60L * 60L * 1000L;    // Background AlarmManager backup every 3 hours

    private UpdateNotificationHelper() {
    }

    public static boolean hasNotificationPermission(Context context) {
        if (context == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            return context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static void ensureChannel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            if (nm.getNotificationChannel(CHANNEL_ID) != null) {
                return;
            }
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Важные обновления Gemini by kaiser",
                    NotificationManager.IMPORTANCE_HIGH
            );
            ch.setDescription("Срочные уведомления о выходе новых версий с исправлениями для OriginOS и ColorOS");
            ch.enableVibration(true);
            ch.setVibrationPattern(new long[]{0L, 180L, 90L, 220L});
            ch.enableLights(true);
            ch.setLightColor(Color.rgb(243, 212, 142));
            ch.setShowBadge(true);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    public static void cancelUpdateNotification(Context context) {
        if (context == null) {
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIF_ID);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean shouldAutoOpenInAppPopup(Context context, long remoteCode) {
        if (context == null || remoteCode <= 0L) {
            return false;
        }
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long lastCode = sp.getLong(KEY_LAST_POPUP_CODE, 0L);
        long lastTs = sp.getLong(KEY_LAST_POPUP_TS, 0L);
        long now = System.currentTimeMillis();
        return remoteCode > lastCode || (now - lastTs) >= RENOTIFY_INTERVAL_MS;
    }

    public static void markInAppPopupShown(Context context, long remoteCode) {
        if (context == null) {
            return;
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_POPUP_CODE, remoteCode)
                .putLong(KEY_LAST_POPUP_TS, System.currentTimeMillis())
                .apply();
    }

    public static void showUpdateNotification(Context context, AppUpdateManager.UpdateInfo info, boolean forceBuzz) {
        if (context == null) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (info == null || !info.updateAvailable) {
            cancelUpdateNotification(appCtx);
            return;
        }
        if (!AppUpdateManager.isAutoCheckEnabled(appCtx)) {
            return;
        }
        if (!hasNotificationPermission(appCtx)) {
            return;
        }

        final SharedPreferences sp;
        try {
            sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Throwable ignored) {
            return;
        }
        long lastCode = sp.getLong(KEY_LAST_NOTIF_CODE, 0L);
        long lastTs = sp.getLong(KEY_LAST_NOTIF_TS, 0L);
        long now = System.currentTimeMillis();
        boolean isNewerRelease = info.remoteVersionCode > lastCode;
        boolean renotifyDue = (now - lastTs) >= RENOTIFY_INTERVAL_MS;

        if (!forceBuzz && !isNewerRelease && !renotifyDue) {
            return;
        }

        ensureChannel(appCtx);

        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }

            String ver = !TextUtils.isEmpty(info.shortVersion) ? info.shortVersion : info.remoteVersionName;
            String cur = AppUpdateManager.getShortCurrentVersion(appCtx);

            Intent openIntent = new Intent(appCtx, InfoActivity.class);
            openIntent.putExtra(InfoActivity.EXTRA_OPEN_UPDATE_DIALOG, true);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);

            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent contentPi = PendingIntent.getActivity(appCtx, 38101, openIntent, piFlags);

            String title = "⚡ Срочно обновите Gemini by kaiser до v" + ver;
            String shortBody = "Ваша версия v" + cur + " устарела. Нажмите, чтобы скачать и установить v" + ver + " в 1 клик!";
            String fullBody = shortBody;
            if (!TextUtils.isEmpty(info.changelog)) {
                String notes = info.changelog.trim();
                if (notes.length() > 320) {
                    notes = notes.substring(0, 317) + "...";
                }
                fullBody = shortBody + "\n\n" + notes;
            }

            Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? new Notification.Builder(appCtx, CHANNEL_ID)
                    : new Notification.Builder(appCtx);

            b.setSmallIcon(R.drawable.ic_qs_gemini)
                    .setColor(0xFF4C8DFF)
                    .setContentTitle(title)
                    .setContentText(shortBody)
                    .setStyle(new Notification.BigTextStyle().bigText(fullBody).setBigContentTitle(title))
                    .setContentIntent(contentPi)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setOnlyAlertOnce(false)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setPriority(Notification.PRIORITY_MAX)
                    .setWhen(now)
                    .setShowWhen(true)
                    .setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE);

            Notification.Action updateAction = new Notification.Action.Builder(
                    R.drawable.ic_qs_gemini,
                    "Обновить сейчас",
                    contentPi
            ).build();
            b.addAction(updateAction);

            // Cancel first so Android reliably triggers a fresh heads-up popup banner on re-alert
            nm.cancel(NOTIF_ID);
            nm.notify(NOTIF_ID, b.build());

            sp.edit()
                    .putLong(KEY_LAST_NOTIF_CODE, info.remoteVersionCode)
                    .putLong(KEY_LAST_NOTIF_TS, now)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static void checkAndNotifyInBackground(Context context, boolean forceNetwork) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        if (!GeminiPowerService.isMasterEnabled(appCtx) || !AppUpdateManager.isAutoCheckEnabled(appCtx)) {
            return;
        }
        AppUpdateManager.checkForUpdates(appCtx, forceNetwork, new AppUpdateManager.CheckCallback() {
            @Override
            public void onResult(boolean ok, AppUpdateManager.UpdateInfo info, String errorMessage) {
                if (!ok || info == null) {
                    return;
                }
                if (info.updateAvailable) {
                    showUpdateNotification(appCtx, info, false);
                } else {
                    cancelUpdateNotification(appCtx);
                }
            }
        });
    }

    public static void schedulePeriodicAlarm(Context context) {
        if (context == null) {
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            AlarmManager am = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) {
                return;
            }
            Intent intent = new Intent(appCtx, UpdateAlarmReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(appCtx, 38109, intent, flags);
            long firstTrigger = SystemClock.elapsedRealtime() + (30L * 60L * 1000L);
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, firstTrigger, ALARM_INTERVAL_MS, pi);
        } catch (Throwable ignored) {
        }
    }
}
