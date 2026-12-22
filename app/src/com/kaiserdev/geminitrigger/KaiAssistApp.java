package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;

/**
 * The accessibility service can start the process before the user's first unlock.
 * Keep preferences and logs in credential-encrypted storage until it is available.
 */
public final class KaiAssistApp extends Application {
    private boolean initialized;
    private BroadcastReceiver unlockReceiver;

    // Called on the main thread. The user can unlock during receiver registration.
    private void initializeWhenUnlocked() {
        if (initialized || !BootReceiver.isUserStorageUnlocked(this)) return;
        if (unlockReceiver != null) {
            unregisterReceiver(unlockReceiver);
            unlockReceiver = null;
        }
        L10n.init(this);
        KaiGuard.resume(this);
        LocalCrashLog.installCrashHandler(this);
        LocalUsagePrefs.retireOnlineDiagnostics(this);
        initialized = true;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (!BootReceiver.isUserStorageUnlocked(this)) {
            unlockReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    initializeWhenUnlocked();
                }
            };
            IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(unlockReceiver, filter);
            }
        }
        initializeWhenUnlocked();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private void attachActivity(Activity a) {
                if (!L10n.isEnglish() || a == null) return;
                Window w = a.getWindow();
                if (w != null) {
                    L10n.attach(w.getDecorView());
                }
            }
            @Override public void onActivityPreCreated(Activity a, Bundle b) { initializeWhenUnlocked(); }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) { attachActivity(a); }
            @Override public void onActivityResumed(Activity a) { attachActivity(a); }
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle out) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
