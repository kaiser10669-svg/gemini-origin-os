package com.kaiserdev.geminitrigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Periodic AlarmManager backup receiver that checks kaistudio.ru for newer OTA builds
 * even if the user has not opened the app or enabled AccessibilityService yet.
 */
public class UpdateAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context != null) {
            UpdateNotificationHelper.checkAndNotifyInBackground(context, false);
        }
    }
}
