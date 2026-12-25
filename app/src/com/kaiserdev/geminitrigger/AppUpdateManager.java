package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Zero-dependency HTTPS Auto-Update Engine for Gemini by kaiser.
 * Checks static manifest at https://kaistudio.ru/dl/gemini-latest.json,
 * enforces strict domain pinning + SHA-256 digest verification, and hands off
 * the verified APK to KaiAssist's installer via UpdateFileProvider.
 */
public final class AppUpdateManager {

    public static final String MANIFEST_URL = BuildFlavor.IS_LITE
            ? "https://kaistudio.ru/dl/gemini-lite-latest.json"
            : "https://kaistudio.ru/dl/gemini-latest.json";
    private static final String ALLOWED_APK_PREFIX = "https://kaistudio.ru/dl/";
    private static final String PREFS_NAME = "gemini_update_prefs";
    public static final String PREF_AUTO_CHECK = "pref_auto_check_updates";

    private static final String KEY_LAST_CHECK_TS = "last_check_ts";
    private static final String KEY_CACHED_CODE = "cached_ver_code";
    private static final String KEY_CACHED_NAME = "cached_ver_name";
    private static final String KEY_CACHED_SHORT = "cached_short_ver";
    private static final String KEY_CACHED_URL = "cached_apk_url";
    private static final String KEY_CACHED_SIZE = "cached_apk_size";
    private static final String KEY_CACHED_SHA256 = "cached_sha256";
    private static final String KEY_CACHED_DATE = "cached_date";
    private static final String KEY_CACHED_NOTES = "cached_changelog";
    private static final String KEY_SKIPPED_POPUP_CODE = "skipped_popup_ver_code";

    private static final long AUTO_CHECK_INTERVAL_MS = 3L * 60L * 60L * 1000L; // 3 hours for background checks (zero radio churn)
    private static final long UI_CHECK_INTERVAL_MS = 90L * 1000L;         // 90 seconds for interactive UI open/resume
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static class UpdateInfo {
        public long currentVersionCode;
        public String currentVersionName;
        public long remoteVersionCode;
        public String remoteVersionName;
        public String shortVersion;
        public String apkUrl;
        public long apkSizeBytes;
        public String sha256;
        public String releasedAt;
        public String changelog;
        public boolean updateAvailable;
    }

    public interface CheckCallback {
        void onResult(boolean ok, UpdateInfo info, String errorMessage);
    }

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String statusText);
        void onComplete(boolean ok, String errorMessage);
    }

    private AppUpdateManager() {
    }

    public static boolean isAutoCheckEnabled(Context context) {
        try {
            return UpdateConsent.allowed(context) && context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(PREF_AUTO_CHECK, true);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void setAutoCheckEnabled(Context context, boolean enabled) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(PREF_AUTO_CHECK, enabled)
                    .apply();
            if (enabled) UpdateNotificationHelper.schedulePeriodicAlarm(context);
            else UpdateNotificationHelper.cancelScheduledChecks(context);
        } catch (Throwable ignored) {
        }
    }

    /** Clears cached OTA check timestamp after APK upgrade so the fresh build syncs immediately. */
    public static void onPackageReplaced(Context context) {
        if (context == null) return;
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_LAST_CHECK_TS, 0L)
                    .putLong(KEY_SKIPPED_POPUP_CODE, 0L)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static void setSkippedVersionCode(Context context, long versionCode) {
        if (context == null) return;
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_SKIPPED_POPUP_CODE, versionCode)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean isVersionSkipped(Context context, long versionCode) {
        if (context == null || versionCode <= 0L) return false;
        try {
            long skipped = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getLong(KEY_SKIPPED_POPUP_CODE, 0L);
            return skipped == versionCode;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isBackgroundCheckDue(Context context) {
        if (!isAutoCheckEnabled(context)) return false;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (!sp.getBoolean(PREF_AUTO_CHECK, true)) {
                return false;
            }
            long lastTs = sp.getLong(KEY_LAST_CHECK_TS, 0L);
            return (System.currentTimeMillis() - lastTs) >= AUTO_CHECK_INTERVAL_MS;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final String UPDATE_USER_AGENT = "GeminiOriginOS-Updater/2.0";

    public static long getCurrentVersionCode(Context context) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return pi.getLongVersionCode();
            }
            return pi.versionCode;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static String getCurrentVersionName(Context context) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "3.6.0";
        } catch (Throwable ignored) {
            return "3.6.0";
        }
    }

    public static String getShortCurrentVersion(Context context) {
        String vn = getCurrentVersionName(context);
        int dash = vn.indexOf('-');
        return dash > 0 ? vn.substring(0, dash) : vn;
    }

    public static UpdateInfo getCachedUpdate(Context context) {
        if (!UpdateConsent.allowed(context)) return null;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long remoteCode = sp.getLong(KEY_CACHED_CODE, 0L);
        String apkUrl = sp.getString(KEY_CACHED_URL, "");
        String sha256 = sp.getString(KEY_CACHED_SHA256, "");
        if (remoteCode <= 0L || TextUtils.isEmpty(apkUrl) || !apkUrl.startsWith(ALLOWED_APK_PREFIX)) {
            return null;
        }
        long currCode = getCurrentVersionCode(context);
        UpdateInfo info = new UpdateInfo();
        info.currentVersionCode = currCode;
        info.currentVersionName = getCurrentVersionName(context);
        info.remoteVersionCode = remoteCode;
        info.remoteVersionName = sp.getString(KEY_CACHED_NAME, "");
        info.shortVersion = sp.getString(KEY_CACHED_SHORT, "");
        info.apkUrl = apkUrl;
        info.apkSizeBytes = sp.getLong(KEY_CACHED_SIZE, 0L);
        info.sha256 = sha256;
        info.releasedAt = sp.getString(KEY_CACHED_DATE, "");
        info.changelog = sp.getString(KEY_CACHED_NOTES, "");
        info.updateAvailable = remoteCode > currCode;
        return info;
    }

    public static void checkForUpdates(final Context context, final boolean forceManual, final CheckCallback callback) {
        checkForUpdates(context, forceManual, forceManual ? "man" : "bg", callback);
    }

    public static void checkForUpdates(final Context context, final boolean forceManual,
                                       final String checkSource, final CheckCallback callback) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!UpdateConsent.permits(appCtx, forceManual)) {
                    postCheck(callback, false, null, null);
                    return;
                }
                SharedPreferences sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                if (!forceManual) {
                    long lastTs = sp.getLong(KEY_LAST_CHECK_TS, 0L);
                    long now = System.currentTimeMillis();
                    long minInterval = "ui".equals(checkSource) ? UI_CHECK_INTERVAL_MS : AUTO_CHECK_INTERVAL_MS;
                    if (now - lastTs < minInterval) {
                        UpdateInfo cached = getCachedUpdate(appCtx);
                        if (cached != null) {
                            if (cached.updateAvailable) {
                                UpdateNotificationHelper.showUpdateNotification(appCtx, cached, false);
                            }
                            postCheck(callback, true, cached, null);
                            return;
                        }
                    }
                }

                HttpURLConnection conn = null;
                try {
                    String cacheBuster = "?t=" + System.currentTimeMillis();
                    URL url = new URL(MANIFEST_URL + cacheBuster);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(10000);
                    conn.setUseCaches(false);
                    conn.setRequestProperty("Cache-Control", "no-cache, no-store");
                    conn.setRequestProperty("Pragma", "no-cache");
                    conn.setRequestProperty("User-Agent", UPDATE_USER_AGENT);

                    if (!UpdateConsent.begin(appCtx, conn, forceManual)) {
                        postCheck(callback, false, null, null);
                        return;
                    }
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        postCheck(callback, false, null, "Ошибка проверки обновлений · HTTP " + code);
                        return;
                    }

                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            sb.append(line);
                        }
                    }

                    JSONObject json = new JSONObject(sb.toString());
                    long remoteCode = json.optLong("versionCode", 0L);
                    String remoteName = json.optString("versionName", "").trim();
                    String shortVer = json.optString("shortVersion", "").trim();
                    if (shortVer.isEmpty() && !remoteName.isEmpty()) {
                        int d = remoteName.indexOf('-');
                        shortVer = d > 0 ? remoteName.substring(0, d) : remoteName;
                    }
                    String apkUrl = json.optString("apkUrl", "").trim();
                    long apkSize = json.optLong("apkSizeBytes", 0L);
                    String sha256 = json.optString("sha256", "").trim().toLowerCase(Locale.US);
                    String releasedAt = json.optString("releasedAt", "").trim();

                    StringBuilder notes = new StringBuilder();
                    JSONArray arr = json.optJSONArray("changelog");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            String item = arr.optString(i, "").trim();
                            if (!item.isEmpty()) {
                                if (notes.length() > 0) notes.append("\n");
                                notes.append("• ").append(item);
                            }
                        }
                    } else {
                        String rawNotes = json.optString("changelog", "").trim();
                        notes.append(rawNotes);
                    }

                    if (remoteCode <= 0L || !apkUrl.startsWith(ALLOWED_APK_PREFIX) || sha256.length() != 64) {
                        postCheck(callback, false, null, "Некорректный формат манифеста обновлений");
                        return;
                    }

                    long currCode = getCurrentVersionCode(appCtx);
                    // A bulletin can change between APK releases. Reuse this response only.
                    if (!UpdateConsent.current(conn)) {
                        postCheck(callback, false, null, null);
                        return;
                    }
                    StudioNews.accept(appCtx, json.optJSONObject("studioNews"));
                    sp.edit()
                            .putLong(KEY_LAST_CHECK_TS, System.currentTimeMillis())
                            .putLong(KEY_CACHED_CODE, remoteCode)
                            .putString(KEY_CACHED_NAME, remoteName)
                            .putString(KEY_CACHED_SHORT, shortVer)
                            .putString(KEY_CACHED_URL, apkUrl)
                            .putLong(KEY_CACHED_SIZE, apkSize)
                            .putString(KEY_CACHED_SHA256, sha256)
                            .putString(KEY_CACHED_DATE, releasedAt)
                            .putString(KEY_CACHED_NOTES, notes.toString())
                            .apply();

                    UpdateInfo info = new UpdateInfo();
                    info.currentVersionCode = currCode;
                    info.currentVersionName = getCurrentVersionName(appCtx);
                    info.remoteVersionCode = remoteCode;
                    info.remoteVersionName = remoteName;
                    info.shortVersion = shortVer;
                    info.apkUrl = apkUrl;
                    info.apkSizeBytes = apkSize;
                    info.sha256 = sha256;
                    info.releasedAt = releasedAt;
                    info.changelog = notes.toString();
                    info.updateAvailable = remoteCode > currCode;

                    if (info.updateAvailable) {
                        UpdateNotificationHelper.showUpdateNotification(appCtx, info, false);
                    } else {
                        UpdateNotificationHelper.cancelUpdateNotification(appCtx);
                    }

                    postCheck(callback, true, info, null);
                } catch (Throwable t) {
                    postCheck(callback, false, null, formatNetworkError(appCtx, t, "Не удалось проверить обновления"));
                } finally {
                    if (conn != null) {
                        UpdateConsent.end(conn);
                        conn.disconnect();
                    }
                }
            }
        });
    }

    public static void downloadAndVerifyApk(final Context context, final UpdateInfo info, final DownloadCallback callback) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!UpdateConsent.allowed(appCtx)) {
                    postDownloadComplete(callback, false, "Сетевые обновления выключены");
                    return;
                }
                if (info == null || TextUtils.isEmpty(info.apkUrl)
                        || !info.apkUrl.startsWith(ALLOWED_APK_PREFIX)
                        || TextUtils.isEmpty(info.sha256) || info.sha256.length() != 64) {
                    postDownloadComplete(callback, false, "Недопустимая ссылка или подпись пакета.");
                    return;
                }

                File finalFile = UpdateFileProvider.getUpdateFile(appCtx);
                File tmpFile = new File(finalFile.getParentFile(), "update.apk.tmp");
                HttpURLConnection conn = null;

                try {
                    if (tmpFile.exists()) {
                        tmpFile.delete();
                    }

                    postDownloadProgress(callback, 0, 0L, info.apkSizeBytes, "Подготовка загрузки…");
                    URL url = new URL(info.apkUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(20000);
                    conn.setUseCaches(false);
                    conn.setRequestProperty("User-Agent", UPDATE_USER_AGENT);

                    if (!UpdateConsent.begin(appCtx, conn, true)) {
                        postDownloadComplete(callback, false, "Сетевые обновления выключены");
                        return;
                    }
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        postDownloadComplete(callback, false, "Не удалось скачать APK (HTTP " + code + ")");
                        return;
                    }

                    long total = conn.getContentLengthLong();
                    if (total <= 0L) {
                        total = info.apkSizeBytes;
                    }

                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    byte[] buf = new byte[16384];
                    long downloaded = 0L;
                    int lastPercent = -1;

                    try (InputStream is = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(tmpFile)) {
                        int read;
                        while ((read = is.read(buf)) != -1) {
                            if (!UpdateConsent.current(conn)) throw new java.io.InterruptedIOException();
                            fos.write(buf, 0, read);
                            sha.update(buf, 0, read);
                            downloaded += read;
                            int pct = (total > 0L) ? (int) Math.min(100L, (downloaded * 100L) / total) : 0;
                            if (pct != lastPercent) {
                                lastPercent = pct;
                                String status = String.format(
                                        Locale.US,
                                        "Загрузка: %d%% (%d / %d КБ)",
                                        pct,
                                        downloaded / 1024L,
                                        Math.max(1L, total / 1024L)
                                );
                                postDownloadProgress(callback, pct, downloaded, total, status);
                            }
                        }
                        fos.flush();
                    }

                    postDownloadProgress(callback, 100, downloaded, total, "Проверка целостности SHA-256...");
                    String actualSha = bytesToHex(sha.digest());
                    if (!info.sha256.equalsIgnoreCase(actualSha)) {
                        tmpFile.delete();
                        postDownloadComplete(callback, false, "Ошибка проверки SHA-256 — файл повреждён или не совпадает.");
                        return;
                    }

                    if (!UpdateConsent.current(conn)) throw new java.io.InterruptedIOException();
                    if (finalFile.exists()) {
                        finalFile.delete();
                    }
                    if (!tmpFile.renameTo(finalFile)) {
                        tmpFile.delete();
                        postDownloadComplete(callback, false, "Не удалось сохранить файл обновления в кэш.");
                        return;
                    }

                    postDownloadComplete(callback, true, null);
                } catch (Throwable t) {
                    if (tmpFile.exists()) {
                        tmpFile.delete();
                    }
                    postDownloadComplete(callback, false, formatNetworkError(appCtx, t, "Ошибка загрузки"));
                } finally {
                    if (conn != null) {
                        UpdateConsent.end(conn);
                        conn.disconnect();
                    }
                }
            }
        });
    }

    /**
     * Produces an actionable Russian network diagnostic message when OTA check/download fails
     * (detects offline state and broken/unresponsive custom Private DNS hostnames like dns.magicdns.ru).
     */
    public static String formatNetworkError(Context context, Throwable t, String prefix) {
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && cm.getActiveNetwork() == null) {
                return "Нет подключения к интернету (проверьте Wi-Fi или мобильную сеть).";
            }
        } catch (Throwable ignored) {
        }
        boolean dnsOrConnectError = (t instanceof java.net.UnknownHostException)
                || (t instanceof java.net.SocketTimeoutException)
                || (t instanceof java.net.ConnectException)
                || (t != null && t.getCause() instanceof java.net.UnknownHostException);
        if (dnsOrConnectError && context != null) {
            try {
                String mode = Settings.Global.getString(context.getContentResolver(), "private_dns_mode");
                String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
                if ("hostname".equalsIgnoreCase(mode) && host != null && !host.trim().isEmpty()) {
                    return prefix + ": не отвечает ваш Частный DNS (" + host.trim()
                            + "). Отключите или смените DNS в разделе «Частный DNS».";
                }
            } catch (Throwable ignored) {
            }
        }
        // A raw connection exception can include a URL, IP address or certificate details.
        if (t instanceof java.net.SocketTimeoutException) return prefix + ". Время ожидания истекло.";
        if (t instanceof javax.net.ssl.SSLException) return prefix + ". Ошибка защищённого соединения.";
        if (dnsOrConnectError) return prefix + ". Проверьте подключение к интернету.";
        return prefix + ". Повторите попытку позже.";
    }

    public static boolean canInstallPackages(Context context) {
        try {
            return context.getPackageManager().canRequestPackageInstalls();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static void openUnknownSourcesSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())));
        } catch (RuntimeException ignored) {
            try { activity.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
            catch (RuntimeException unavailable) { /* OEM does not expose a settings panel. */ }
        }
    }

    public static boolean launchPackageInstaller(Activity activity) {
        if (!UpdateConsent.allowed(activity)) return false;
        File apk = UpdateFileProvider.getUpdateFile(activity);
        if (!apk.exists() || apk.length() <= 0L) {
            return false;
        }
        try {
            Uri uri = UpdateFileProvider.getUpdateUri();
            Intent intent = new Intent(activity, ApkInstallActivity.class);
            intent.setDataAndType(uri, ApkInstallActivity.APK);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static void postCheck(final CheckCallback cb, final boolean ok, final UpdateInfo info, final String err) {
        if (cb == null) return;
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                cb.onResult(ok, info, err);
            }
        });
    }

    private static void postDownloadProgress(final DownloadCallback cb, final int pct, final long dl,
                                             final long total, final String text) {
        if (cb == null) return;
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(pct, dl, total, text);
            }
        });
    }

    private static void postDownloadComplete(final DownloadCallback cb, final boolean ok, final String err) {
        if (cb == null) return;
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(ok, err);
            }
        });
    }
}
