package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.Window;

/**
 * Global Application entry point ensuring privacy-safe crash capture and L10n are armed from frame 0
 * across all activities, accessibility/foreground services, widgets, and broadcast receivers.
 */
public final class KaiAssistApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        L10n.init(this);
        OnlineLogManager.installCrashHandler(this);
        OnlineLogManager.flushIfUnsentCrashAsync(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private void attachActivity(Activity a) {
                if (!L10n.isEnglish() || a == null) return;
                Window w = a.getWindow();
                if (w != null) {
                    L10n.attach(w.getDecorView());
                }
            }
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
