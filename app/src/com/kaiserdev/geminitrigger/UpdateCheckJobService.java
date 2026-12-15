package com.kaiserdev.geminitrigger;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * Persistent JobScheduler background worker (API 30+) that reliably checks kaistudio.ru
 * for new Gemini by kaiser releases even when the app is closed or swiped from Recents.
 * Properly holds the job lifecycle until the HTTPS request and notification complete.
 */
public class UpdateCheckJobService extends JobService {

    public static final int JOB_ID = 38120;

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (!GeminiPowerService.isMasterEnabled(this)) {
            return false;
        }
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(android.content.Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) {
            // Zero overnight modem/radio wakeups; next unlock or daytime job checks immediately
            return false;
        }
        // Always self-heal zombie AccessibilityService & KeepAliveShield in background
        TriggerActivity.healAccessibilityIfDeadAsync(getApplicationContext(), false);
        KeepAliveShieldService.syncState(getApplicationContext());

        if (!AppUpdateManager.isAutoCheckEnabled(this)
                || !TelemetryHelper.isLegalAccepted(this)) {
            return false;
        }
        AppUpdateManager.checkForUpdates(getApplicationContext(), false, new AppUpdateManager.CheckCallback() {
            @Override
            public void onResult(boolean ok, AppUpdateManager.UpdateInfo info, String errorMessage) {
                try {
                    if (ok && info != null) {
                        if (info.updateAvailable) {
                            UpdateNotificationHelper.showUpdateNotification(getApplicationContext(), info, false);
                        } else {
                            UpdateNotificationHelper.cancelUpdateNotification(getApplicationContext());
                        }
                    }
                } finally {
                    // Never trigger backoff retry storms when offline
                    jobFinished(params, false);
                }
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
