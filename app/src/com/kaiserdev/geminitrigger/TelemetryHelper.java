package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import java.net.HttpURLConnection;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Technical analytics, universal Support ID (KAI-XXXX-XXXX), bug-fix diagnostics,
 * and legal terms acceptance state for Gemini by kaiser.
 */
public final class TelemetryHelper {

    public static final int LEGAL_TERMS_VERSION = 1;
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

    private static final long TRIGGER_DEDUP_MS = 900L;
    private static final AtomicLong LAST_TRIGGER_ELAPSED = new AtomicLong(0L);
    private static final ExecutorService STATS_EXEC = Executors.newSingleThreadExecutor();
    private static volatile String cachedInstallId;

    private TelemetryHelper() {
    }

    /** Eagerly guarantees every user (legacy upgrades and fresh installs) receives a Support ID. */
    public static void ensureInitialized(Context context) {
        if (context == null) return;
        getOrCreateInstallId(context);
    }

    /** Returns or generates a persistent 16-char lowercase hex install ID. */
    public static String getOrCreateInstallId(Context context) {
        String existing = cachedInstallId;
        if (isValidHexId(existing)) {
            return existing;
        }
        if (context == null) {
            return "";
        }
        try {
            Context appCtx = context.getApplicationContext();
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String saved = sp.getString(KEY_INSTALL_ID, "");
            if (isValidHexId(saved)) {
                cachedInstallId = saved;
                return saved;
            }
            byte[] bytes = new byte[8];
            new SecureRandom().nextBytes(bytes);
            StringBuilder sb = new StringBuilder(16);
            for (byte b : bytes) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            String generated = sb.toString();
            sp.edit().putString(KEY_INSTALL_ID, generated).apply();
            cachedInstallId = generated;
            return generated;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Returns the human-readable Support ID ("KAI-XXXX-XXXX") matching kaistudio.ru/stats 1-to-1. */
    public static String getSupportCode(Context context) {
        String uid = getOrCreateInstallId(context);
        if (uid.length() < 8) {
            return "KAI-0000-0000";
        }
        String upper = uid.substring(0, 8).toUpperCase(Locale.US);
        return "KAI-" + upper.substring(0, 4) + "-" + upper.substring(4, 8);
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

    private static boolean isValidHexId(String id) {
        if (id == null || id.length() != 16) {
            return false;
        }
        for (int i = 0; i < 16; i++) {
            char c = id.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!ok) return false;
        }
        return true;
    }

    public static void recordTriggerAsync(Context context) {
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

    public static void applyOtaHeaders(HttpURLConnection conn, Context context, String source) {
        if (conn == null || context == null) {
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            String shortVer = RomProfile.sanitizeAscii(AppUpdateManager.getShortCurrentVersion(appCtx));
            long verCode = AppUpdateManager.getCurrentVersionCode(appCtx);
            String romTag = RomProfile.getAnalyticsRomTag(appCtx);
            String androidRel = RomProfile.sanitizeAscii(Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "");

            conn.setRequestProperty(
                    "User-Agent",
                    "GeminiOriginOS-Updater/2.0 (" + shortVer + "; " + romTag + "; Android " + androidRel + ")"
            );

            String uid = getOrCreateInstallId(appCtx);
            if (!uid.isEmpty()) {
                conn.setRequestProperty("X-Gemini-Uid", uid);
                conn.setRequestProperty("X-Gemini-Support", getSupportCode(appCtx));
            }
            conn.setRequestProperty("X-Gemini-Ver", shortVer + "/" + verCode);

            String model = RomProfile.getAnalyticsDeviceModel();
            if (!model.isEmpty()) {
                conn.setRequestProperty("X-Gemini-Model", model);
            }

            String osDisplay = RomProfile.sanitizeAscii(RomProfile.getOsDisplayVersion(appCtx));
            if (osDisplay.length() > 48) {
                osDisplay = osDisplay.substring(0, 48).trim();
            }
            conn.setRequestProperty(
                    "X-Gemini-Os",
                    romTag + "|" + osDisplay + "|" + androidRel + "|" + Build.VERSION.SDK_INT
            );

            String socRaw = (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null && !Build.SOC_MODEL.isEmpty())
                    ? Build.SOC_MODEL
                    : Build.HARDWARE;
            String soc = RomProfile.sanitizeAscii(socRaw);
            if (soc.length() > 32) {
                soc = soc.substring(0, 32).trim();
            }
            if (!soc.isEmpty()) {
                conn.setRequestProperty("X-Gemini-Soc", soc);
            }

            conn.setRequestProperty("X-Gemini-State", buildCompactState(appCtx, source));

            String diag = buildCompactDiagnostics(appCtx);
            if (!diag.isEmpty()) {
                conn.setRequestProperty("X-Gemini-Diag", diag);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String buildCompactDiagnostics(Context appCtx) {
        try {
            String visState = RomProfile.sanitizeAscii(TriggerActivity.getLastLaunchState());
            if (visState.length() > 28) visState = visState.substring(0, 28);
            String visErr = RomProfile.sanitizeAscii(VoiceAssistInvoker.getLastError());
            if (visErr.length() > 36) visErr = visErr.substring(0, 36);
            int a11yListed = ShizukuHelper.isAccessibilityServiceListed(appCtx) ? 1 : 0;
            int notifOk = UpdateNotificationHelper.hasNotificationPermission(appCtx) ? 1 : 0;
            int legalOk = isLegalAccepted(appCtx) ? 1 : 0;
            String out = "vis=" + (visState.isEmpty() ? "idle" : visState)
                    + ";err=" + (visErr.isEmpty() ? "none" : visErr)
                    + ";list=" + a11yListed
                    + ";ntf=" + notifOk
                    + ";tos=" + legalOk;
            return out.length() > 150 ? out.substring(0, 150) : out;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String buildCompactState(Context appCtx, String source) {
        int a11y = GeminiPowerService.instance != null ? 1 : 0;
        int master = GeminiPowerService.isMasterEnabled(appCtx) ? 1 : 0;
        int shizuku = (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) ? 1 : 0;
        int writeSecure = 0;
        try {
            writeSecure = appCtx.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED ? 1 : 0;
        } catch (Throwable ignored) {
        }

        int readiness = -1;
        try {
            readiness = OriginOsTweaksEngine.evaluateReadiness(appCtx).scorePercent;
        } catch (Throwable ignored) {
        }

        String dnsTag = "auto";
        try {
            int preset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(appCtx);
            if (preset == OriginOsTweaksEngine.DNS_MAGICDNS) dnsTag = "magic";
            else if (preset == OriginOsTweaksEngine.DNS_ADGUARD) dnsTag = "adguard";
            else if (preset == OriginOsTweaksEngine.DNS_COMSS) dnsTag = "comss";
            else if (preset == OriginOsTweaksEngine.DNS_CLOUDFLARE) dnsTag = "cf";
            else if (preset == OriginOsTweaksEngine.DNS_CUSTOM) dnsTag = "custom";
        } catch (Throwable ignored) {
        }

        StringBuilder feats = new StringBuilder();
        try {
            if (GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_WALLET_CTS, true)) appendCsv(feats, "pw");
            if (GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_VTOUCH_CTS, true)) appendCsv(feats, "vt");
            if (GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_BACK_TAP_CTS, false)) appendCsv(feats, "bt");
            if (GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_BOTTOM_PILL_CTS, false)) appendCsv(feats, "bp");
            if (GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_AUTO_TTS, true)) appendCsv(feats, "tts");
        } catch (Throwable ignored) {
        }

        long totalUses = 0L;
        int todayUses = 0;
        long lastUseHrs = -1L;
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            totalUses = sp.getLong(KEY_USAGE_TOTAL, 0L);
            String today = formatMskDay(System.currentTimeMillis());
            if (today.equals(sp.getString(KEY_USAGE_DAY, ""))) {
                todayUses = sp.getInt(KEY_USAGE_TODAY, 0);
            }
            long lastTs = sp.getLong(KEY_USAGE_LAST_TS, 0L);
            if (lastTs > 0L) {
                long diffSec = Math.max(0L, (System.currentTimeMillis() / 1000L) - lastTs);
                lastUseHrs = diffSec / 3600L;
            }
        } catch (Throwable ignored) {
        }

        long ageDays = -1L;
        try {
            PackageInfo pi = appCtx.getPackageManager().getPackageInfo(appCtx.getPackageName(), 0);
            if (pi != null && pi.firstInstallTime > 0L) {
                long diffMs = Math.max(0L, System.currentTimeMillis() - pi.firstInstallTime);
                ageDays = diffMs / 86400000L;
            }
        } catch (Throwable ignored) {
        }

        String srcClean = "bg";
        if ("ui".equals(source) || "man".equals(source) || "dl".equals(source)) {
            srcClean = source;
        }

        return "a=" + a11y
                + ";m=" + master
                + ";s=" + shizuku
                + ";w=" + writeSecure
                + ";r=" + readiness
                + ";dns=" + dnsTag
                + ";f=" + feats.toString()
                + ";u=" + totalUses
                + ";ut=" + todayUses
                + ";lu=" + lastUseHrs
                + ";age=" + ageDays
                + ";src=" + srcClean;
    }

    private static void appendCsv(StringBuilder sb, String item) {
        if (sb.length() > 0) sb.append(',');
        sb.append(item);
    }

    private static String formatMskDay(long epochMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("GMT+03:00"));
        return sdf.format(new Date(epochMs));
    }
}
