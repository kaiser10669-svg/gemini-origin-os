package com.kaiserdev.geminitrigger;

import android.app.Application;

/**
 * Global Application entry point ensuring privacy-safe crash capture is armed from frame 0
 * across all activities, accessibility/foreground services, widgets, and broadcast receivers.
 */
public final class KaiAssistApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        OnlineLogManager.installCrashHandler(this);
        OnlineLogManager.flushIfUnsentCrashAsync(this);
    }
}
