package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.net.HttpURLConnection;
import java.util.HashSet;
import java.util.Set;

/** Separate local opt-in. Do not copy this decision in a settings export or infer it from old terms. */
public final class UpdateConsent {
    private static final String FILE = "kai_network_choice";
    private static final String KEY = "updates_news_profiles_v1";
    private static final Set<HttpURLConnection> ACTIVE = new HashSet<>();

    private UpdateConsent() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean allowed(Context context) {
        try {
            return LocalUsagePrefs.isLegalAccepted(context) && prefs(context).getBoolean(KEY, false);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static boolean undecided(Context context) {
        try {
            return LocalUsagePrefs.isLegalAccepted(context) && !prefs(context).contains(KEY);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static boolean permits(Context context, boolean manual) {
        return allowed(context) && (manual || AppUpdateManager.isAutoCheckEnabled(context));
    }

    // Register before the first network I/O. Revoking the choice cancels active transfers.
    public static synchronized boolean begin(Context ctx, HttpURLConnection connection, boolean manual) {
        if (!permits(ctx, manual)) return false;
        ACTIVE.add(connection);
        return true;
    }

    public static synchronized boolean current(HttpURLConnection connection) {
        return ACTIVE.contains(connection);
    }

    public static synchronized void end(HttpURLConnection connection) {
        ACTIVE.remove(connection);
    }

    private static void decide(Context ctx, boolean grant, Runnable onChange) {
        HttpURLConnection[] cancelled = null;
        synchronized (UpdateConsent.class) {
            prefs(ctx).edit().putBoolean(KEY, grant).putLong("choice_time_ms", System.currentTimeMillis()).apply();
            if (!grant && !ACTIVE.isEmpty()) {
                cancelled = ACTIVE.toArray(new HttpURLConnection[0]);
                ACTIVE.clear();
            }
        }
        if (cancelled != null) {
            final HttpURLConnection[] transfers = cancelled;
            new Thread(() -> {
                for (HttpURLConnection conn : transfers) {
                    try { conn.disconnect(); } catch (RuntimeException ignored) {}
                }
            }, "KaiCancelUpdates").start();
        }
        if (grant) UpdateNotificationHelper.schedulePeriodicAlarm(ctx);
        else UpdateNotificationHelper.cancelScheduledChecks(ctx);
        if (onChange != null) onChange.run();
    }

    static void ask(Activity host, Runnable onChange) {
        if (host.isFinishing() || host.isDestroyed() || !LocalUsagePrefs.isLegalAccepted(host)) return;
        final boolean on = allowed(host);
        new UpdateChoiceDialog(host, on).show(() -> decide(host, !on, onChange),
                () -> { if (!on) decide(host, false, onChange); });
    }
}
