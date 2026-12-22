package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local-only crash summary for the manual support report. No uploads, events or retries. */
public final class LocalCrashLog {
    private static final String PREFS_NAME = "kai_local_crash_v1";
    private static final String KEY_CRASH_COUNT = "crash_count";
    private static final String KEY_LAST_CRASH_SUMMARY = "last_crash_summary";
    private static volatile boolean crashHandlerInstalled;

    private static final Pattern IPV4_PATTERN = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PATH_PATTERN = Pattern.compile("(?:/storage|/sdcard|/data/user|/data/data|/mnt/user)[^\\s,;\"']*");
    private static final Pattern URL_QUERY_PATTERN = Pattern.compile("(https?://[^\\s?]+)\\?[^\\s]+");
    private static final Pattern PKG_PATTERN = Pattern.compile("\\b([a-z][a-z0-9_]*(?:\\.[a-z0-9_]+){2,})\\b");

    private LocalCrashLog() {
    }

    public static void installCrashHandler(final Context context) {
        if (context == null || crashHandlerInstalled) {
            return;
        }
        synchronized (LocalCrashLog.class) {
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
        // Exception messages can contain arbitrary user content. Keep class and app frames only.
        StringBuilder sb = new StringBuilder(cls);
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

    private static void recordCrashSynchronously(Context app, Throwable error) {
        if (!LocalUsagePrefs.isLegalAccepted(app)) return;
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit().putInt(KEY_CRASH_COUNT, sp.getInt(KEY_CRASH_COUNT, 0) + 1)
                .putString(KEY_LAST_CRASH_SUMMARY, formatCrashSummary(error)).commit();
    }

    private static String clampString(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max);
    }
}
