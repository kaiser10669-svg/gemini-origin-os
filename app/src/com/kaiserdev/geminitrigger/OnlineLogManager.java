package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Privacy-first Online Technical Telemetry & Ring-Buffered Diagnostic Log collector (152-FZ compliant).
 *
 * Strict guarantees:
 * - Only operates over HTTPS network when user explicitly granted opt-in consent
 *   (TelemetryHelper.isLegalAccepted && TelemetryHelper.isTelemetryConsentGranted).
 * - Never collects screen content, notifications, clipboard, voice audio, raw IPs,
 *   passwords, personal files, or arbitrary third-party user app package names.
 * - Captures uncaught crashes exclusively from com.kaiserdev.geminitrigger.* frames.
 */
public final class OnlineLogManager {

    private static final String TAG = "OnlineLogManager";
    public static final String ENDPOINT_URL = "https://kaistudio.ru/api/telemetry-log.php";
    private static final String PREFS_NAME = "kai_online_log_prefs";
    private static final String KEY_EVENTS_JSON = "events_ring_json";
    private static final String KEY_LAST_FLUSH_MS = "last_flush_ts";
    private static final String KEY_CRASH_COUNT = "crash_count";
    private static final String KEY_LAST_CRASH_SUMMARY = "last_crash_summary";
    private static final String KEY_LAST_CRASH_TS = "last_crash_ts";
    private static final String KEY_LAST_CRASH_SYNCED_TS = "last_crash_synced_ts";
    private static final String KEY_LAST_SYNCED_PILL_STATE = "last_synced_pill_state";

    public static final int MAX_EVENTS = 25;
    private static final long NORMAL_FLUSH_INTERVAL_MS = 15L * 60L * 1000L;
    private static final long ERROR_FLUSH_INTERVAL_MS = 60L * 1000L;
    private static final long SVC_RECOVERY_MIN_GAP_MS = 15L * 1000L;
    private static final long CRASH_RETRY_MIN_GAP_MS = 3L * 1000L;
    private static final long FORCE_MIN_GAP_MS = 10L * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 5000;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Object LOCK = new Object();

    private static volatile boolean crashHandlerInstalled = false;
    private static volatile boolean pendingUrgentFlush = false;
    private static volatile String lastDedupeKey = "";
    private static volatile long lastDedupeTsMs = 0L;
    private static volatile String lastRecordedPillState = "";

    private static final Pattern IPV4_PATTERN = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PATH_PATTERN = Pattern.compile("(?:/storage|/sdcard|/data/user|/data/data|/mnt/user)[^\\s,;\"']*");
    private static final Pattern URL_QUERY_PATTERN = Pattern.compile("(https?://[^\\s?]+)\\?[^\\s]+");
    private static final Pattern PKG_PATTERN = Pattern.compile("\\b([a-z][a-z0-9_]*(?:\\.[a-z0-9_]+){2,})\\b");

    private OnlineLogManager() {
    }

    public static void installCrashHandler(final Context context) {
        if (context == null || crashHandlerInstalled) {
            return;
        }
        synchronized (OnlineLogManager.class) {
            if (crashHandlerInstalled) {
                return;
            }
            final Context appCtx = context.getApplicationContext();
            final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread thread, Throwable throwable) {
                    try {
                        recordCrashSynchronously(appCtx, throwable);
                    } catch (Throwable ignored) {
                    } finally {
                        if (previous != null) {
                            previous.uncaughtException(thread, throwable);
                        }
                    }
                }
            });
            crashHandlerInstalled = true;
        }
    }

    public static void onConsentRevoked(final Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (LOCK) {
                    try {
                        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .edit()
                                .clear()
                                .apply();
                        pendingUrgentFlush = false;
                        lastDedupeKey = "";
                        lastRecordedPillState = "";
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    public static void recordInfo(Context context, String tag, String detail) {
        recordEvent(context, "I", tag, detail, false);
    }

    public static void recordWarn(Context context, String tag, String detail) {
        recordEvent(context, "W", tag, detail, false);
    }

    public static void recordError(Context context, String tag, String detail) {
        recordEvent(context, "E", tag, detail, true);
    }

    private static final long HIDE_FS_FLAP_WINDOW_MS = 12_000L;
    private static final long[] hideFsRecentMs = new long[3];
    private static int hideFsRecentCursor = 0;
    private static int hideFsRecentCount = 0;

    /** Pure-JVM detector: true only when hide_fs enters >= 3 times within 12 seconds (oscillation). */
    public static synchronized boolean recordHideFsAndCheckFlapping(long nowMs) {
        hideFsRecentMs[hideFsRecentCursor] = nowMs;
        hideFsRecentCursor = (hideFsRecentCursor + 1) % hideFsRecentMs.length;
        if (hideFsRecentCount < hideFsRecentMs.length) {
            hideFsRecentCount++;
        }
        if (hideFsRecentCount < hideFsRecentMs.length) {
            return false;
        }
        long oldest = hideFsRecentMs[hideFsRecentCursor];
        return oldest > 0L && (nowMs - oldest) <= HIDE_FS_FLAP_WINDOW_MS;
    }

    public static synchronized void resetHideFsFlapTrackerForTest() {
        hideFsRecentMs[0] = 0L;
        hideFsRecentMs[1] = 0L;
        hideFsRecentMs[2] = 0L;
        hideFsRecentCursor = 0;
        hideFsRecentCount = 0;
    }

    public static void recordPillStateIfChanged(Context context, String stateCode) {
        if (context == null || stateCode == null || stateCode.isEmpty()) {
            return;
        }
        if (stateCode.equals(lastRecordedPillState)) {
            return;
        }
        String prev = lastRecordedPillState;
        lastRecordedPillState = stateCode;
        if (stateCode.startsWith("wm_err:")) {
            recordEvent(context, "E", "pill", stateCode, true);
        } else if ("detached".equals(stateCode)) {
            recordEvent(context, "W", "pill", stateCode, false);
        } else if ("hide_fs".equals(stateCode)) {
            if (recordHideFsAndCheckFlapping(android.os.SystemClock.elapsedRealtime())) {
                recordEvent(context, "W", "pill", "flap_fs", false);
            }
        } else if ("ok".equals(stateCode) && (!prev.isEmpty() && !"ok".equals(prev))) {
            recordEvent(context, "I", "pill", "restored_from:" + prev, false);
        }
    }

    private static void recordEvent(final Context context,
                                    final String level,
                                    final String rawTag,
                                    final String rawDetail,
                                    final boolean urgent) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final String tag = clampToken(rawTag, 16);
        final String lvl = clampToken(level, 2);
        final String detail = sanitizeDetail(rawDetail, 110);
        final long nowMs = System.currentTimeMillis();

        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                if (!isRecordingAllowed(appCtx)) {
                    return;
                }
                String dedupe = lvl + "|" + tag + "|" + detail;
                if (dedupe.equals(lastDedupeKey) && (nowMs - lastDedupeTsMs) < 30000L) {
                    return;
                }
                lastDedupeKey = dedupe;
                lastDedupeTsMs = nowMs;

                appendEventToRing(appCtx, nowMs / 1000L, lvl, tag, detail);
                if (urgent) {
                    pendingUrgentFlush = true;
                    flushIfDueSync(appCtx, false, false);
                }
            }
        });
    }

    public static void flushIfDueAsync(final Context context, final boolean force) {
        flushIfDueAsync(context, force, false);
    }

    public static void flushIfDueAsync(final Context context, final boolean force, final boolean bypassMinGap) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                flushIfDueSync(appCtx, force, bypassMinGap);
            }
        });
    }

    /**
     * Pure static crash formatter: strictly extracts only com.kaiserdev.geminitrigger.* stack frames
     * and scrubs message content of any paths/IPs/emails/user packages.
     */
    public static String formatCrashSummary(Throwable throwable) {
        if (throwable == null) {
            return "UnknownThrowable";
        }
        Throwable root = throwable;
        int depth = 0;
        while (root.getCause() != null && root.getCause() != root && depth < 5) {
            root = root.getCause();
            depth++;
        }
        String cls = root.getClass().getSimpleName();
        String msg = sanitizeDetail(root.getMessage(), 72);
        StringBuilder sb = new StringBuilder();
        sb.append(cls);
        if (!msg.isEmpty()) {
            sb.append(": ").append(msg);
        }
        StackTraceElement[] frames = root.getStackTrace();
        if (frames != null) {
            int added = 0;
            for (StackTraceElement ste : frames) {
                if (ste == null) continue;
                String cn = ste.getClassName();
                if (cn != null && (cn.startsWith("com.kaiserdev.geminitrigger") || cn.startsWith("k."))) {
                    int dot = cn.lastIndexOf('.');
                    String shortCn = cn.startsWith("k.") ? cn : (dot >= 0 ? cn.substring(dot + 1) : cn);
                    sb.append(added == 0 ? " @ " : " <- ")
                            .append(shortCn).append(".").append(ste.getMethodName())
                            .append(":").append(ste.getLineNumber());
                    added++;
                    if (added >= 3) break;
                }
            }
        }
        return clampString(sb.toString(), 220);
    }

    /**
     * Strips PII / non-technical package identifiers / IPs / filesystem paths / emails / URL queries.
     */
    public static String sanitizeDetail(String raw, int maxLen) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = raw.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ').trim();
        s = EMAIL_PATTERN.matcher(s).replaceAll("[email]");
        s = IPV4_PATTERN.matcher(s).replaceAll("[ip]");
        s = PATH_PATTERN.matcher(s).replaceAll("[path]");
        s = URL_QUERY_PATTERN.matcher(s).replaceAll("$1?[query]");
        Matcher m = PKG_PATTERN.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String token = m.group(1);
            String repl = isAllowedTechnicalPackage(token) ? token : "[app]";
            m.appendReplacement(out, Matcher.quoteReplacement(repl));
        }
        m.appendTail(out);
        return clampString(out.toString().replaceAll("\\s{2,}", " ").trim(), maxLen);
    }

    public static boolean isAllowedTechnicalPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return pkg.startsWith("com.kaiserdev.")
                || pkg.equals("com.google.android.googlequicksearchbox")
                || pkg.equals("com.google.android.gms")
                || pkg.equals("com.google.android.apps.bard")
                || pkg.equals("com.android.systemui")
                || pkg.equals("com.android.settings")
                || pkg.startsWith("com.vivo.")
                || pkg.startsWith("com.bbk.")
                || pkg.startsWith("com.iqoo.")
                || pkg.startsWith("com.coloros.")
                || pkg.startsWith("com.oplus.")
                || pkg.startsWith("com.heytap.")
                || pkg.startsWith("com.oppo.")
                || pkg.startsWith("com.miui.")
                || pkg.startsWith("com.xiaomi.")
                || pkg.startsWith("com.samsung.")
                || pkg.startsWith("android.app.")
                || pkg.startsWith("android.view.")
                || pkg.startsWith("android.os.");
    }

    public static String getLastCrashSummaryForReport(Context context) {
        if (context == null) return "none";
        try {
            SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            int cnt = sp.getInt(KEY_CRASH_COUNT, 0);
            String last = sp.getString(KEY_LAST_CRASH_SUMMARY, "");
            if (cnt <= 0 || last.isEmpty()) {
                return "none";
            }
            return "count=" + cnt + " (" + last + ")";
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static boolean isRecordingAllowed(Context appCtx) {
        return TelemetryHelper.isLegalAccepted(appCtx) && TelemetryHelper.isTelemetryConsentGranted(appCtx);
    }

    private static void recordCrashSynchronously(Context appCtx, Throwable throwable) {
        if (appCtx == null || !isRecordingAllowed(appCtx)) {
            return;
        }
        String summary = formatCrashSummary(throwable);
        long nowMs = System.currentTimeMillis();
        synchronized (LOCK) {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            int cnt = sp.getInt(KEY_CRASH_COUNT, 0) + 1;
            JSONArray updated = buildAppendedRing(sp.getString(KEY_EVENTS_JSON, "[]"),
                    nowMs / 1000L, "C", "crash", clampString(summary, 110));
            sp.edit()
                    .putInt(KEY_CRASH_COUNT, cnt)
                    .putString(KEY_LAST_CRASH_SUMMARY, summary)
                    .putLong(KEY_LAST_CRASH_TS, nowMs / 1000L)
                    .putString(KEY_EVENTS_JSON, updated.toString())
                    .commit();
        }
    }

    private static void appendEventToRing(Context appCtx, long tsSec, String lvl, String tag, String detail) {
        synchronized (LOCK) {
            try {
                SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                JSONArray next = buildAppendedRing(sp.getString(KEY_EVENTS_JSON, "[]"), tsSec, lvl, tag, detail);
                sp.edit().putString(KEY_EVENTS_JSON, next.toString()).apply();
            } catch (Throwable ignored) {
            }
        }
    }

    private static JSONArray buildAppendedRing(String rawJson, long tsSec, String lvl, String tag, String detail) {
        JSONArray src;
        try {
            src = new JSONArray(rawJson != null ? rawJson : "[]");
        } catch (Throwable ignored) {
            src = new JSONArray();
        }
        JSONArray out = new JSONArray();
        int keepStart = Math.max(0, src.length() - (MAX_EVENTS - 1));
        for (int i = keepStart; i < src.length(); i++) {
            JSONObject item = src.optJSONObject(i);
            if (item != null) {
                out.put(item);
            }
        }
        try {
            JSONObject ev = new JSONObject();
            ev.put("ts", tsSec);
            ev.put("lvl", lvl);
            ev.put("tag", tag);
            ev.put("msg", detail);
            out.put(ev);
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static void flushIfUnsentCrashAsync(final Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                if (!isRecordingAllowed(appCtx)) {
                    return;
                }
                try {
                    SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    long lastCrashTs = sp.getLong(KEY_LAST_CRASH_TS, 0L);
                    long lastCrashSyncedTs = sp.getLong(KEY_LAST_CRASH_SYNCED_TS, 0L);
                    if (lastCrashTs > 0L && lastCrashTs > lastCrashSyncedTs) {
                        flushIfDueSync(appCtx, false, false);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Pure flush scheduling predicate (unit-testable on JVM):
     * - Persistent unsent crash (lastCrashTs > lastCrashSyncedTs) bypasses 15m cooldown (3s retry floor).
     * - Accessibility transition from svc_off -> live state (e.g. ok) bypasses 15m cooldown (15s floor).
     */
    public static boolean shouldFlushNow(
            long nowMs,
            long lastFlushMs,
            boolean force,
            boolean bypassMinGap,
            boolean pendingUrgent,
            long lastCrashTs,
            long lastCrashSyncedTs,
            String lastSyncedPillState,
            String currentPillState) {
        if (bypassMinGap) {
            return true;
        }
        long elapsed = lastFlushMs > 0L ? (nowMs - lastFlushMs) : Long.MAX_VALUE;
        if (elapsed < 0L) {
            elapsed = Long.MAX_VALUE;
        }
        boolean hasUnsentCrash = lastCrashTs > 0L && lastCrashTs > lastCrashSyncedTs;
        if (hasUnsentCrash) {
            return elapsed >= CRASH_RETRY_MIN_GAP_MS;
        }
        boolean recoveredFromSvcOff = "svc_off".equals(lastSyncedPillState)
                && currentPillState != null
                && !currentPillState.isEmpty()
                && !"svc_off".equals(currentPillState)
                && !"null".equals(currentPillState);
        if (recoveredFromSvcOff) {
            return elapsed >= SVC_RECOVERY_MIN_GAP_MS;
        }
        if (force) {
            return elapsed >= FORCE_MIN_GAP_MS;
        }
        long required = pendingUrgent ? ERROR_FLUSH_INTERVAL_MS : NORMAL_FLUSH_INTERVAL_MS;
        return elapsed >= required;
    }

    private static void flushIfDueSync(Context appCtx, boolean force, boolean bypassMinGap) {
        if (!isRecordingAllowed(appCtx)) {
            return;
        }
        long now = System.currentTimeMillis();
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long lastFlush = sp.getLong(KEY_LAST_FLUSH_MS, 0L);
        long lastCrashTs = sp.getLong(KEY_LAST_CRASH_TS, 0L);
        long lastCrashSyncedTs = sp.getLong(KEY_LAST_CRASH_SYNCED_TS, 0L);
        String lastSyncedPill = sp.getString(KEY_LAST_SYNCED_PILL_STATE, "");
        String curPill = clampString(GeminiPowerService.getBottomPillDiagnosticState(), 48);

        if (!shouldFlushNow(now, lastFlush, force, bypassMinGap, pendingUrgentFlush,
                lastCrashTs, lastCrashSyncedTs, lastSyncedPill, curPill)) {
            return;
        }

        String payloadJson;
        String uid = TelemetryHelper.getOrCreateInstallId(appCtx);
        try {
            payloadJson = buildPayloadJson(appCtx, sp, uid);
        } catch (Throwable t) {
            return;
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(ENDPOINT_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("X-Gemini-Uid", uid);
            TelemetryHelper.applyOtaHeaders(conn, appCtx, "log");

            byte[] bytes = payloadJson.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                SharedPreferences.Editor ed = sp.edit()
                        .putLong(KEY_LAST_FLUSH_MS, now)
                        .putString(KEY_LAST_SYNCED_PILL_STATE, curPill);
                if (lastCrashTs > lastCrashSyncedTs) {
                    ed.putLong(KEY_LAST_CRASH_SYNCED_TS, lastCrashTs);
                }
                ed.apply();
                pendingUrgentFlush = false;
                Log.i(TAG, "Online telemetry log synced HTTP " + code);
            } else {
                Log.i(TAG, "Online telemetry log deferred HTTP " + code);
            }
        } catch (Throwable netErr) {
            // Fail-open quietly without spamming logcat *:E
            Log.i(TAG, "Online telemetry log deferred: " + netErr.getClass().getSimpleName());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String buildPayloadJson(Context ctx, SharedPreferences sp, String uid) throws Exception {
        OemDriverRegistry.ResolutionResult drvRes = OemDriverRegistry.ensureInitialized(ctx);
        EffectiveDriverConfig profCfg = OemDriverRegistry.getActiveConfig(ctx);

        boolean a11yActive = GeminiPowerService.instance != null;
        boolean a11yListed = ShizukuHelper.isAccessibilityServiceListed(ctx);
        boolean writeSecure = ctx.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        boolean writeSettings = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(ctx);
        boolean dozeExempt = RomProfile.isIgnoringBatteryOptimizations(ctx);
        boolean masterOn = GeminiPowerService.isMasterEnabled(ctx);
        boolean keepAliveOn = GeminiPowerService.isKeepAliveShieldEnabled(ctx);
        boolean keepAliveRun = KeepAliveShieldService.isRunning();
        ShizukuHelper.State shz = ShizukuHelper.getState(ctx);

        boolean walletOn = GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_WALLET_CTS, true);
        boolean vtouchOn = GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_VTOUCH_CTS, true);
        boolean backtapOn = GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_BACK_TAP_CTS, false);
        boolean pillOn = GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_BOTTOM_PILL_CTS, false);
        boolean autottsOn = GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_AUTO_TTS, true);
        boolean mictsInst = GeminiPowerService.isMictsInstalled(ctx);

        int proTier = ProLicenseManager.isProActive(ctx) ? 1 : 0;

        JSONObject root = new JSONObject();
        root.put("uid", uid);
        root.put("support_code", TelemetryHelper.getSupportCode(ctx));
        root.put("app_ver", AppUpdateManager.getCurrentVersionName(ctx));
        root.put("ver_code", AppUpdateManager.getCurrentVersionCode(ctx));
        root.put("brand", clampString(Build.BRAND, 32));
        root.put("model", clampString(RomProfile.getAnalyticsDeviceModel(), 64));
        root.put("os_label", clampString(RomProfile.getOsShortLabel(ctx), 48));
        root.put("sdk", Build.VERSION.SDK_INT);
        root.put("os_build", clampString(Build.DISPLAY, 48));

        root.put("driver_id", drvRes.driver.getDriverId());
        root.put("driver_badge", drvRes.driver.getCompactDriverBadge(drvRes.fingerprint));
        root.put("match_reason", drvRes.matchReason);
        root.put("device_region", drvRes.fingerprint.region != null ? drvRes.fingerprint.region : "");
        root.put("profile_ver", profCfg != null ? profCfg.profileVersion : 0);
        root.put("profile_src", profCfg != null ? profCfg.source : "default");
        root.put("gsa_ver", readGsaVersion(ctx));

        root.put("master_on", masterOn ? 1 : 0);
        root.put("a11y_active", a11yActive ? 1 : 0);
        root.put("a11y_listed", a11yListed ? 1 : 0);
        root.put("write_secure", writeSecure ? 1 : 0);
        root.put("write_settings", writeSettings ? 1 : 0);
        root.put("doze_exempt", dozeExempt ? 1 : 0);
        root.put("keep_alive_on", keepAliveOn ? 1 : 0);
        root.put("keep_alive_run", keepAliveRun ? 1 : 0);
        root.put("shizuku", shz != null ? shz.name() : "UNKNOWN");
        root.put("dns_mode", readSafePrivateDnsMode(ctx));

        root.put("wallet_on", walletOn ? 1 : 0);
        root.put("vtouch_on", vtouchOn ? 1 : 0);
        root.put("backtap_on", backtapOn ? 1 : 0);
        root.put("pill_on", pillOn ? 1 : 0);
        root.put("autotts_on", autottsOn ? 1 : 0);
        root.put("micts_inst", mictsInst ? 1 : 0);
        root.put("pro_tier", proTier);

        root.put("pill_state", clampString(GeminiPowerService.getBottomPillDiagnosticState(), 48));
        root.put("pill_meta", clampString(GeminiPowerService.getBottomPillMetaSummary(ctx), 96));
        root.put("cts_status", clampString(GeminiPowerService.getCompactCtsTelemetryCode(), 48));
        root.put("asst_status", clampString(GeminiPowerService.getCompactAssistantTelemetryCode(), 48));
        root.put("mic_status", clampString(GeminiPowerService.getCompactMicTelemetryCode(), 48));
        root.put("vis_err", sanitizeDetail(VoiceAssistInvoker.getLastError(), 64));

        root.put("today_trig", TelemetryHelper.getTodayTriggers(ctx));
        root.put("life_trig", TelemetryHelper.getLifetimeTriggers(ctx));

        synchronized (LOCK) {
            root.put("crash_count", sp.getInt(KEY_CRASH_COUNT, 0));
            root.put("crash_summary", sp.getString(KEY_LAST_CRASH_SUMMARY, ""));
            root.put("crash_ts", sp.getLong(KEY_LAST_CRASH_TS, 0L));
            JSONArray evArr;
            try {
                evArr = new JSONArray(sp.getString(KEY_EVENTS_JSON, "[]"));
            } catch (Throwable ignored) {
                evArr = new JSONArray();
            }
            root.put("events", evArr);
        }
        return root.toString();
    }

    private static String readGsaVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo("com.google.android.googlequicksearchbox", 0);
            if (pi != null && pi.versionName != null) {
                return clampString(pi.versionName, 40);
            }
        } catch (Throwable ignored) {
            return "not_installed";
        }
        return "unknown";
    }

    private static String readSafePrivateDnsMode(Context ctx) {
        try {
            int preset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(ctx);
            if (preset == OriginOsTweaksEngine.DNS_YANDEX) return "yandex";
            if (preset == OriginOsTweaksEngine.DNS_YANDEX_SAFE) return "yandex_safe";
            if (preset == OriginOsTweaksEngine.DNS_OFF) return "off";
            if (preset == OriginOsTweaksEngine.DNS_AUTO) return "auto";
            return "custom";
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static String clampToken(String s, int max) {
        if (s == null) return "";
        String clean = s.replaceAll("[^A-Za-z0-9_.:-]", "");
        return clampString(clean, max);
    }

    private static String clampString(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max);
    }
}
