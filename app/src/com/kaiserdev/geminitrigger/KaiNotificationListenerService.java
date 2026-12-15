package com.kaiserdev.geminitrigger;

import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Ultra-lightweight, 100% event-driven NotificationListenerService (0.00% idle battery):
 * receives real-time notification post/remove callbacks from Android system_server and feeds
 * exact unread counts to IconBadgeEngine (debounced 120 ms for rapid multi-message bursts).
 */
public final class KaiNotificationListenerService extends NotificationListenerService {

    private static volatile KaiNotificationListenerService instance;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable syncRunnable = new Runnable() {
        @Override
        public void run() {
            syncActiveNow();
        }
    };

    public static boolean isConnected() {
        return instance != null;
    }

    public static void requestResync() {
        KaiNotificationListenerService svc = instance;
        if (svc != null) {
            svc.scheduleSync();
        }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        scheduleSync();
    }

    @Override
    public void onListenerDisconnected() {
        mainHandler.removeCallbacks(syncRunnable);
        if (instance == this) {
            instance = null;
        }
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        // RuStore updates a single progress notification repeatedly during each
        // download. A progress-only event cannot change a zero unread count.
        if (sbn != null && IconBadgeEngine.isStoreDownload(sbn.getPackageName(),sbn.getNotification())
                && IconBadgeEngine.getLiveCount("ru.vk.store") == 0) return;
        scheduleSync();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        scheduleSync();
    }

    private void scheduleSync() {
        mainHandler.removeCallbacks(syncRunnable);
        mainHandler.postDelayed(syncRunnable, 120L);
    }

    private void syncActiveNow() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            IconBadgeEngine.syncFromActiveNotifications(this, active);
        } catch (Throwable ignored) {
        }
    }
}
