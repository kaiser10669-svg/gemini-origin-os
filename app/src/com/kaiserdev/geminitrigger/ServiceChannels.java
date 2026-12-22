package com.kaiserdev.geminitrigger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Separate Android controls for foreground services. Never change the OTA channel. */
final class ServiceChannels {
    static final String SHIELD = "kai_keepalive_shield_v1";
    static final String VOICE = "kaiassist_wakeword_v1";

    private ServiceChannels() {}

    static void ensure(Context c, String id) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(id) != null) return;
        String title = VOICE.equals(id) ? "Голосовой запуск" : "Щит от сна (фоновая защита)";
        NotificationChannel channel = new NotificationChannel(id, L10n.tr(title),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(L10n.tr("Отключите этот канал, чтобы убрать карточку из шторки. Уведомления об обновлениях останутся."));
        channel.setShowBadge(false);
        channel.enableVibration(false);
        channel.enableLights(false);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        nm.createNotificationChannel(channel);
    }

    private static Intent settings(Context c, String id) {
        return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static void open(Context c, String id) {
        try {
            ensure(c, id);
            c.startActivity(settings(c, id));
        } catch (RuntimeException unavailable) {
            try {
                c.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) {
                L10n.makeToast(c, "Откройте настройки уведомлений KaiAssist", android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    static Notification.Action settingsAction(Context c, String id) {
        PendingIntent pi = PendingIntent.getActivity(c, VOICE.equals(id) ? 7783 : 7412,
                settings(c, id), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String label = VOICE.equals(id) ? "Скрыть «Голосовой запуск» ↗" : "Скрыть «Щит от сна» ↗";
        return new Notification.Action.Builder(0, L10n.tr(label), pi).build();
    }
}
