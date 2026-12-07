package com.kaiserdev.geminitrigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.UserManager;

public class BootReceiver extends BroadcastReceiver {

    private static boolean isUserStorageUnlocked(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return true;
        }
        try {
            UserManager um = (UserManager) context.getSystemService(Context.USER_SERVICE);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null) {
            return;
        }
        // On directBootAware LOCKED_BOOT_COMPLETED, credential-encrypted SharedPreferences
        // are unavailable until the user enters PIN/biometrics (ACTION_USER_PRESENT / BOOT_COMPLETED).
        if (!isUserStorageUnlocked(context)) {
            return;
        }
        try {
            TelemetryHelper.ensureInitialized(context);
            String action = intent != null ? intent.getAction() : null;
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
                UpdateNotificationHelper.cancelUpdateNotification(context);
                AppUpdateManager.onPackageReplaced(context);
            }
            TriggerActivity.ensureSystemSettingsIfPermitted(context);
            TriggerActivity.healAccessibilityIfDeadAsync(context, false);
            KeepAliveShieldService.syncState(context);
            MasterToggleTileService.requestSync(context);
            DnsToggleTileService.requestSync(context);
            CaffeineTileService.requestSync(context);
            UpdateNotificationHelper.schedulePeriodicAlarm(context);
            UpdateNotificationHelper.checkAndNotifyInBackground(context, false);
            KaiAssistWidgetProvider.requestUpdate(context);
        } catch (Throwable ignored) {
        }
    }
}
