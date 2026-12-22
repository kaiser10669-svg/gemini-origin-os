package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Refresh bursts on a fixed deadline. Missing snapshots during a rebind are not empty inboxes. */
public final class KaiNotificationListenerService extends NotificationListenerService {
    private static volatile KaiNotificationListenerService instance;
    private static long lastRebindMs = -1;
    private static final long REBIND_INTERVAL_MS = 30_000L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable syncRunnable = this::syncActiveNow;
    private int snapshotRetries;
    private boolean firstSnapshot;

    public static boolean isConnected() {
        return instance != null;
    }

    static boolean canRequestRebind(boolean enabled, boolean granted, boolean bound, long now, long last) {
        return enabled && granted && !bound && (last < 0 || now - last >= REBIND_INTERVAL_MS);
    }

    public static void requestResync(Context context) {
        KaiNotificationListenerService svc = instance;
        if (svc != null) {
            svc.scheduleSync();
        } else if (context != null && IconBadgeEngine.isEnabled(context)) {
            Context app = context.getApplicationContext();
            new Handler(Looper.getMainLooper()).postDelayed(() -> reconnectIfGranted(app), 900L);
        }
    }

    private static void reconnectIfGranted(Context app) {
        if (instance != null || !BootReceiver.isUserStorageUnlocked(app)) return;
        long now = SystemClock.elapsedRealtime();
        if (!canRequestRebind(IconBadgeEngine.isEnabled(app), IconBadgeEngine.isNotificationListenerGranted(app),
                instance != null, now, lastRebindMs)) return;
        lastRebindMs = now;
        try {
            // Android checks the existing user grant. Never change permission settings here.
            requestRebind(new ComponentName(app, KaiNotificationListenerService.class));
        } catch (RuntimeException ignored) {
            // Retry on a subsequent unlock or visit to the counters screen.
        }
    }

    @Override public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        firstSnapshot = true;
        snapshotRetries = 0;
        mainHandler.removeCallbacks(syncRunnable);
        mainHandler.post(syncRunnable);
    }

    private void disconnected() {
        mainHandler.removeCallbacks(syncRunnable);
        if (instance != this) return;
        instance = null;
        IconBadgeEngine.notifyChanged(this);
        requestResync(this);
    }

    @Override public void onListenerDisconnected() {
        disconnected();
        super.onListenerDisconnected();
    }

    @Override public void onDestroy() {
        disconnected();
        super.onDestroy();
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
        // Progress updates can arrive faster than 120 ms for minutes. Never
        // postpone an already scheduled read because another push came in.
        if (instance != this || mainHandler.hasCallbacks(syncRunnable)) return;
        snapshotRetries = 0;
        mainHandler.postDelayed(syncRunnable, 100L);
    }

    private void syncActiveNow() {
        if (instance != this) return;
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                IconBadgeEngine.syncFromActiveNotifications(this, active, firstSnapshot);
                firstSnapshot = false;
                snapshotRetries = 0;
                return;
            }
        } catch (RuntimeException ignored) {
            // A notification may be temporarily inaccessible during profile unlock.
        }
        if (snapshotRetries < 3) {
            mainHandler.postDelayed(syncRunnable, 250L << snapshotRetries++);
        }
    }
}
