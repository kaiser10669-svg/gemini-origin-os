package com.kaiserdev.geminitrigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null) {
            return;
        }
        String action = intent != null ? intent.getAction() : null;
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            UpdateNotificationHelper.cancelUpdateNotification(context);
        }
        TriggerActivity.ensureSystemSettingsIfPermitted(context);
        MasterToggleTileService.requestSync(context);
        DnsToggleTileService.requestSync(context);
        UpdateNotificationHelper.schedulePeriodicAlarm(context);
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            UpdateNotificationHelper.checkAndNotifyInBackground(context, false);
        }
    }
}
