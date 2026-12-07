package com.kaiserdev.geminitrigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Periodic AlarmManager backup receiver that checks kaistudio.ru for newer OTA builds
 * even if the user has not opened the app or enabled AccessibilityService yet.
 * Uses goAsync() so Android/OriginOS never freezes the process before HTTPS completes.
 */
public class UpdateAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        if (!GeminiPowerService.isMasterEnabled(appCtx)) {
            return;
        }
        // Always self-heal zombie/killed AccessibilityService & KeepAliveShield on ColorOS/OriginOS wakeup
        TriggerActivity.healAccessibilityIfDeadAsync(appCtx, false);
        KeepAliveShieldService.syncState(appCtx);
        // Re-arm next Doze-resilient alarm immediately so the cycle stays alive
        UpdateNotificationHelper.scheduleNextAlarm(appCtx, 35L * 60L * 1000L);

        if (!AppUpdateManager.isAutoCheckEnabled(appCtx)
                || !TelemetryHelper.isLegalAccepted(appCtx)) {
            return;
        }

        final PendingResult pending = goAsync();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Runnable finishOnce = new Runnable() {
            @Override
            public void run() {
                if (finished.compareAndSet(false, true)) {
                    try {
                        pending.finish();
                    } catch (Throwable ignored) {
                    }
                }
            }
        };

        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(finishOnce, 12000L);

        AppUpdateManager.checkForUpdates(appCtx, false, new AppUpdateManager.CheckCallback() {
            @Override
            public void onResult(boolean ok, AppUpdateManager.UpdateInfo info, String errorMessage) {
                try {
                    if (ok && info != null) {
                        if (info.updateAvailable) {
                            UpdateNotificationHelper.showUpdateNotification(appCtx, info, false);
                        } else {
                            UpdateNotificationHelper.cancelUpdateNotification(appCtx);
                        }
                    }
                } finally {
                    h.removeCallbacks(finishOnce);
                    finishOnce.run();
                }
            }
        });
    }
}
