package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Local terms and on-device usage counts. No network access. */
public final class LocalUsagePrefs {

    public static final int LEGAL_TERMS_VERSION = 2;
    public static final String TERMS_URL = "https://kaistudio.ru/legal/gemini/terms";
    public static final String PRIVACY_URL = "https://kaistudio.ru/legal/gemini/privacy";

    private static final String PREFS_NAME = "gemini_update_prefs";
    private static final String KEY_INSTALL_ID = "anon_install_id";
    private static final String KEY_USAGE_TOTAL = "usage_triggers_total";
    private static final String KEY_USAGE_TODAY = "usage_triggers_today";
    private static final String KEY_USAGE_DAY = "usage_triggers_day";
    private static final String KEY_USAGE_LAST_TS = "usage_last_trigger_ts";
    private static final String KEY_LEGAL_ACCEPTED_VER = "legal_terms_accepted_ver";
    private static final String KEY_LEGAL_ACCEPTED_TS = "legal_terms_accepted_ts";
    private static final String KEY_TELEMETRY_CONSENT = "telemetry_consent_granted";
    private static final String KEY_TELEMETRY_CONSENT_VER = "telemetry_consent_ver";
    private static final String KEY_TELEMETRY_CONSENT_TS = "telemetry_consent_ts";

    private static final long TRIGGER_DEDUP_MS = 900L;
    private static final AtomicLong LAST_TRIGGER_ELAPSED = new AtomicLong(0L);
    private static final ExecutorService STATS_EXEC = Executors.newSingleThreadExecutor();

    private LocalUsagePrefs() {
    }

    public static boolean isLegalAccepted(Context context) {
        if (context == null) return false;
        try {
            return context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(KEY_LEGAL_ACCEPTED_VER, 0) >= LEGAL_TERMS_VERSION;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void markLegalAccepted(Context context) {
        if (context == null) return;
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_LEGAL_ACCEPTED_VER, LEGAL_TERMS_VERSION)
                    .putLong(KEY_LEGAL_ACCEPTED_TS, System.currentTimeMillis() / 1000L)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    // Called after the first unlock. Work off the UI thread, including preference file deletion.
    static void retireLegacyData(Context context) {
        final Context app = context.getApplicationContext();
        STATS_EXEC.execute(() -> {
            try {
                // Only the retired keyboard's private appearance settings and cropped background.
                // The original gallery photo and other Studio settings are separate.
                app.deleteSharedPreferences("kai_keyboard");
                app.deleteFile("kai_kbd_bg.jpg");
            } catch (RuntimeException ignored) {
                // Retry on the next unlocked start.
            }
            try {
                SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                if (sp.contains(KEY_INSTALL_ID) || sp.contains(KEY_TELEMETRY_CONSENT)
                        || sp.contains(KEY_TELEMETRY_CONSENT_VER) || sp.contains(KEY_TELEMETRY_CONSENT_TS)
                        || sp.contains("pro_sync_opted_in")) {
                    sp.edit().remove(KEY_INSTALL_ID).remove(KEY_TELEMETRY_CONSENT)
                            .remove(KEY_TELEMETRY_CONSENT_VER).remove(KEY_TELEMETRY_CONSENT_TS)
                            .remove("pro_sync_opted_in").apply();
                }
                SharedPreferences license = app.getSharedPreferences("kaiser_pro_license_v1", Context.MODE_PRIVATE);
                if (!license.getAll().isEmpty()) license.edit().clear().apply();
                // Only the retired network queue, including cached crash details.
                SharedPreferences obsolete = app.getSharedPreferences("kai_online_log_prefs", Context.MODE_PRIVATE);
                if (!obsolete.getAll().isEmpty()) obsolete.edit().clear().apply();
            } catch (RuntimeException ignored) {
                // Storage may become unavailable. Retry at the next unlocked start.
            }
        });
    }

    /**
     * Records a real user invocation asynchronously off the hot path with 900ms dedup.
     */
    public static void recordTriggerAsync(Context context) {
        if (BuildFlavor.IS_LITE) return;
        if (context == null) {
            return;
        }
        long nowEl = SystemClock.elapsedRealtime();
        long prev = LAST_TRIGGER_ELAPSED.get();
        if (prev != 0L && (nowEl - prev) < TRIGGER_DEDUP_MS) {
            return;
        }
        if (!LAST_TRIGGER_ELAPSED.compareAndSet(prev, nowEl)) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final long nowSec = System.currentTimeMillis() / 1000L;
        STATS_EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    String today = formatMskDay(nowSec * 1000L);
                    String savedDay = sp.getString(KEY_USAGE_DAY, "");
                    long total = sp.getLong(KEY_USAGE_TOTAL, 0L) + 1L;
                    int todayCnt = today.equals(savedDay) ? (sp.getInt(KEY_USAGE_TODAY, 0) + 1) : 1;
                    sp.edit()
                            .putLong(KEY_USAGE_TOTAL, total)
                            .putString(KEY_USAGE_DAY, today)
                            .putInt(KEY_USAGE_TODAY, todayCnt)
                            .putLong(KEY_USAGE_LAST_TS, nowSec)
                            .apply();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static long getLifetimeTriggers(Context context) {
        if (context == null) return 0L;
        try {
            return context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getLong(KEY_USAGE_TOTAL, 0L);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static int getTodayTriggers(Context context) {
        if (context == null) return 0;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String today = formatMskDay(System.currentTimeMillis());
            if (!today.equals(sp.getString(KEY_USAGE_DAY, ""))) {
                return 0;
            }
            return sp.getInt(KEY_USAGE_TODAY, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static String formatMskDay(long epochMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("GMT+03:00"));
        return sdf.format(new Date(epochMs));
    }
}
