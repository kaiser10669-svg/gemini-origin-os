package com.kaiserdev.geminitrigger.drivers.profile;

import com.kaiserdev.geminitrigger.UpdateConsent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.kaiserdev.geminitrigger.BootReceiver;
import com.kaiserdev.geminitrigger.drivers.DeviceFingerprint;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cloud OEM Profiles loader with ETag conditional GET (304 Not Modified),
 * atomic cache persistence (tmp -> parse & validate -> renameTo), 100% offline bundled fallback,
 * and live Hot-Reload directly into OemDriverRegistry / GeminiPowerService without service restart.
 */
public final class RemoteProfileManager {

    private static final String TAG = "RemoteProfileManager";
    public static final String PROFILE_URL = "https://kaiassist.212-22-82-94.sslip.io/dl/oem-profiles-v1.json";
    public static final String FALLBACK_PROFILE_URL =
            "https://raw.githubusercontent.com/kaiser10669-svg/gemini-origin-os/main/server_kaistudio/dl/oem-profiles-v1.json";
    public static final String BUNDLED_ASSET_NAME = "oem_profiles_v1.json";

    private static final String PREFS_NAME = "kai_oem_profile_prefs";
    private static final String KEY_ETAG = "profile_etag";
    private static final String KEY_LAST_SYNC_TS = "profile_last_sync_ts";
    private static final String KEY_LAST_FAIL_TS = "profile_last_fail_ts";
    private static final String KEY_FAIL_STREAK = "profile_fail_streak";
    private static final String CACHE_FILE_NAME = "oem_profiles_v1.cache.json";
    private static final String CACHE_TMP_NAME = "oem_profiles_v1.cache.tmp";

    private static final long SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 hours
    private static final int CONNECT_TIMEOUT_MS = 6500;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final int MAX_PROFILE_BYTES = 256 * 1024; // 256 KB safety cap

    /**
     * Pure-JVM exponential backoff after transient offline / timeout errors so background
     * profile checks never hammer mobile networks every 10 minutes or flood the event ring:
     * streak 1 -> 15 min, streak 2 -> 45 min, streak 3 -> 2 hours, streak 4+ -> 6 hours.
     */
    public static long computeFailureBackoffMs(int failStreak) {
        if (failStreak <= 0) return 0L;
        if (failStreak == 1) return 15L * 60L * 1000L;
        if (failStreak == 2) return 45L * 60L * 1000L;
        if (failStreak == 3) return 2L * 60L * 60L * 1000L;
        return SYNC_INTERVAL_MS;
    }

    /**
     * Pure-JVM sync gate: manual UI checks ALWAYS bypass both the 6-hour interval and
     * transient failure backoff so the user can force an immediate network refresh.
     */
    public static boolean shouldSkipSync(boolean forceManual, long nowMs, long lastSyncMs, long lastFailMs, int failStreak) {
        if (forceManual) {
            return false;
        }
        if (lastSyncMs > 0L && (nowMs - lastSyncMs) < SYNC_INTERVAL_MS) {
            return true;
        }
        long backoffMs = computeFailureBackoffMs(failStreak);
        return failStreak > 0 && lastFailMs > 0L && (nowMs - lastFailMs) < backoffMs;
    }

    /**
     * Pure-JVM precedence check: prefer validated cloud cache only if its profileVersion is
     * >= the APK's bundled asset version (prevents stale v1.0 cache from shadowing bundled v1.1 after APK upgrade).
     */
    public static boolean shouldPreferCachedOverBundled(String cachedVersion, String bundledVersion) {
        if (cachedVersion == null || cachedVersion.trim().isEmpty()) {
            return false;
        }
        if (bundledVersion == null || bundledVersion.trim().isEmpty()) {
            return true;
        }
        return ProfileMerger.compareVersionStrings(cachedVersion, bundledVersion) >= 0;
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile Handler mainHandler;

    private static Handler getMainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        return h;
    }

    public interface SyncCallback {
        void onComplete(boolean updated, EffectiveDriverConfig activeConfig, String statusNote);
    }

    private RemoteProfileManager() {
    }

    public static File getCacheFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), CACHE_FILE_NAME);
    }

    /**
     * Loads the best currently available valid profile synchronously (offline-first):
     * 1) Validated cloud cache file if present
     * 2) Bundled app/assets/oem_profiles_v1.json
     * 3) Driver built-in Java defaults
     */
    public static EffectiveDriverConfig loadBestLocalConfig(
            Context context,
            OemInterceptionDriver driver,
            DeviceFingerprint fp
    ) {
        if (context == null || driver == null) {
            return EffectiveDriverConfig.fromDefaultsOnly(
                    driver != null ? driver.getDriverId() : "generic",
                    driver != null ? driver.getDefaultProfileSection() : null
            );
        }
        Context appCtx = context.getApplicationContext();

        // 1. Parse validated cloud cache if present
        EffectiveDriverConfig cachedCfg = null;
        File cache = BootReceiver.isUserStorageUnlocked(appCtx) ? getCacheFile(appCtx) : null;
        if (cache != null && cache.exists() && cache.length() > 0L && cache.length() <= MAX_PROFILE_BYTES) {
            String cachedJson = readFileUtf8(cache);
            if (cachedJson != null) {
                try {
                    ProfileMerger.parseAndValidateRoot(cachedJson);
                    cachedCfg = ProfileMerger.merge(
                            cachedJson, "cloud", driver.getDriverId(),
                            driver.getDefaultProfileSection(), fp
                    );
                } catch (Throwable corrupt) {
                    try {
                        cache.delete();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        // 2. Parse bundled asset inside APK and compare profileVersion so APK upgrades never regress to stale cache
        EffectiveDriverConfig bundledCfg = null;
        String bundled = readBundledAssetUtf8(appCtx);
        if (bundled != null) {
            try {
                ProfileMerger.parseAndValidateRoot(bundled);
                bundledCfg = ProfileMerger.merge(
                        bundled, "bundled", driver.getDriverId(),
                        driver.getDefaultProfileSection(), fp
                );
            } catch (Throwable ignored) {
            }
        }

        if (cachedCfg != null && (bundledCfg == null
                || shouldPreferCachedOverBundled(cachedCfg.profileVersion, bundledCfg.profileVersion))) {
            return cachedCfg;
        }
        if (bundledCfg != null) {
            return bundledCfg;
        }

        // 3. Final hardcoded driver defaults
        return EffectiveDriverConfig.fromDefaultsOnly(driver.getDriverId(), driver.getDefaultProfileSection());
    }

    /**
     * Offloads cold-start PackageManager probe, disk cache / bundled asset read, and org.json
     * parsing completely off the Main Thread (zero UI jank on cold start!).
     */
    public static void hydrateLocalConfigAsync(final Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    DeviceFingerprint fullFp = DeviceFingerprint.fromAndroidFull(appCtx);
                    OemDriverRegistry.ResolutionResult res = OemDriverRegistry.resolve(fullFp);
                    EffectiveDriverConfig cfg = loadBestLocalConfig(appCtx, res.driver, fullFp);
                    OemDriverRegistry.applyInitialHydratedState(res, cfg);
                    Log.i(TAG, "Hydrated local OEM profile off-main: v" + cfg.profileVersion
                            + " (" + cfg.source + "), driver=" + cfg.driverId
                            + ", micWait=" + cfg.micWaitMs + "ms, overrides=" + cfg.formatOverridesSummary());
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Hot-reloads immediately from local cache (or bundled fallback) into OemDriverRegistry.
     * Useful after test cache replacement or external sync without restarting AccessibilityService.
     */
    public static EffectiveDriverConfig hotReloadFromStorage(Context context) {
        if (context == null) return null;
        Context appCtx = context.getApplicationContext();
        OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(appCtx);
        EffectiveDriverConfig cfg = loadBestLocalConfig(appCtx, res.driver, res.fingerprint);
        OemDriverRegistry.applyProfileConfig(cfg);
        Log.i(TAG, "Hot-reloaded OEM profile: v" + cfg.profileVersion
                + " (" + cfg.source + "), driver=" + cfg.driverId
                + ", micWait=" + cfg.micWaitMs + "ms, settle=" + cfg.assistantSettleMs
                + "ms, overrides=" + cfg.formatOverridesSummary());
        return cfg;
    }

    /**
     * Atomically writes & validates a raw JSON string into the local cache and hot-reloads it.
     * Returns true iff JSON passed schema & syntax validation.
     */
    public static boolean installAndHotReloadJson(Context context, String rawJson) {
        if (context == null || rawJson == null || rawJson.length() > MAX_PROFILE_BYTES) {
            return false;
        }
        try {
            ProfileMerger.parseAndValidateRoot(rawJson);
        } catch (Throwable invalid) {
            return false;
        }
        Context appCtx = context.getApplicationContext();
        if (!writeAtomicCache(appCtx, rawJson)) {
            return false;
        }
        hotReloadFromStorage(appCtx);
        return true;
    }

    /** Clears cloud cache + ETag and immediately hot-reloads bundled APK defaults (sync). */
    public static EffectiveDriverConfig resetToBundledDefaults(Context context) {
        if (context == null) return null;
        Context appCtx = context.getApplicationContext();
        try {
            File cache = getCacheFile(appCtx);
            if (cache.exists()) cache.delete();
            File tmp = new File(appCtx.getFilesDir(), CACHE_TMP_NAME);
            if (tmp.exists()) tmp.delete();
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_ETAG)
                    .putLong(KEY_LAST_SYNC_TS, 0L)
                    .putLong(KEY_LAST_FAIL_TS, 0L)
                    .putInt(KEY_FAIL_STREAK, 0)
                    .apply();
        } catch (Throwable ignored) {
        }
        return hotReloadFromStorage(appCtx);
    }

    /** Background-safe UI entry point for Reset Cache (zero Main Thread disk/JSON I/O). */
    public static void resetToBundledDefaultsAsync(final Context context, final SyncCallback callback) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                EffectiveDriverConfig reset = resetToBundledDefaults(appCtx);
                postCallback(callback, true, reset,
                        "Сброшено к эталону v" + (reset != null ? reset.profileVersion : "1.0"));
            }
        });
    }

    /**
     * Checks kaistudio.ru/dl/oem-profiles-v1.json in background at most once per 6 hours
     * (unless forceManual == true). Completely silent on 404 / offline / timeout (0 errors in logcat).
     */
    public static void syncIfDueAsync(final Context context, final boolean forceManual, final SyncCallback callback) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        if (!UpdateConsent.permits(appCtx, forceManual)) {
            postCallback(callback, false, null, "Сетевые обновления выключены");
            return;
        }
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                // The accessibility service may connect before the first unlock after a reboot.
                // ACTION_USER_UNLOCKED retries this without consuming the sync interval.
                SharedPreferences sp;
                try {
                    if (!BootReceiver.isUserStorageUnlocked(appCtx)) {
                        postCallback(callback, false, null, "Проверка после разблокировки");
                        return;
                    }
                    sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                } catch (IllegalStateException unavailable) {
                    postCallback(callback, false, null, "Проверка после разблокировки");
                    return;
                }
                long now = System.currentTimeMillis();
                long lastSync = sp.getLong(KEY_LAST_SYNC_TS, 0L);
                int failStreak = sp.getInt(KEY_FAIL_STREAK, 0);
                long lastFail = sp.getLong(KEY_LAST_FAIL_TS, 0L);
                if (shouldSkipSync(forceManual, now, lastSync, lastFail, failStreak)) {
                    String note = (lastSync > 0L && (now - lastSync) < SYNC_INTERVAL_MS)
                            ? "Кэш актуален"
                            : "Офлайн-пауза · локальный профиль";
                    postCallback(callback, false, OemDriverRegistry.getActiveConfig(appCtx), note);
                    return;
                }

                String[] endpoints = new String[]{ PROFILE_URL, FALLBACK_PROFILE_URL };
                int lastHttpCode = 0;
                for (int idx = 0; idx < endpoints.length; idx++) {
                    if (!UpdateConsent.permits(appCtx, forceManual)) {
                        postCallback(callback, false, null, "Сетевые обновления выключены");
                        return;
                    }
                    HttpURLConnection conn = null;
                    try {
                        URL url = new URL(endpoints[idx]);
                        conn = (HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                        conn.setReadTimeout(READ_TIMEOUT_MS);
                        conn.setUseCaches(false);
                        conn.setRequestProperty("Accept", "application/json");
                        // The platform default can include model and build information.
                        conn.setRequestProperty("User-Agent", "KaiAssist-Profiles/1");
                        String etag = sp.getString(KEY_ETAG, "");
                        if (idx == 0 && !etag.isEmpty() && getCacheFile(appCtx).exists()) {
                            conn.setRequestProperty("If-None-Match", etag);
                        }

                        if (!UpdateConsent.begin(appCtx, conn, forceManual)) {
                            postCallback(callback, false, null, "Сетевые обновления выключены");
                            return;
                        }
                        int code = conn.getResponseCode();
                        if (idx == 0 && code == HttpURLConnection.HTTP_NOT_MODIFIED && !etag.isEmpty()
                                && getCacheFile(appCtx).isFile()) {
                            markSyncSuccessful(sp, now, etag);
                            Log.i(TAG, "HTTP 304 Not Modified (ETag=" + etag + ") — cache untouched");
                            postCallback(callback, false, OemDriverRegistry.getActiveConfig(appCtx), "Профиль актуален (304)");
                            return;
                        }
                        if (code != HttpURLConnection.HTTP_OK) {
                            lastHttpCode = code;
                            Log.i(TAG, "HTTP " + code + " from endpoint #" + idx);
                            continue;
                        }

                        String body = readStreamLimitedUtf8(conn.getInputStream(), MAX_PROFILE_BYTES);
                        if (body == null) continue;

                        if (!UpdateConsent.current(conn)) {
                            postCallback(callback, false, null, "Сетевые обновления выключены");
                            return;
                        }
                        // Strict validation BEFORE touching cache
                        ProfileMerger.parseAndValidateRoot(body);

                        if (!writeAtomicCache(appCtx, body)) {
                            markSyncFailed(sp, now, failStreak);
                            postCallback(callback, false, OemDriverRegistry.getActiveConfig(appCtx), "Ошибка записи кэша");
                            return;
                        }

                        String newEtag = idx == 0 ? conn.getHeaderField("ETag") : "";
                        EffectiveDriverConfig hot = hotReloadFromStorage(appCtx);
                        markSyncSuccessful(sp, now, newEtag);
                        Log.i(TAG, "HTTP 200 OK via endpoint #" + idx + " -> hot-reloaded v" + hot.profileVersion);
                        postCallback(callback, true, hot, "Профиль обновлён до v" + hot.profileVersion);
                        return;
                    } catch (Throwable silentOffline) {
                        lastHttpCode = 0;
                    } finally {
                        if (conn != null) {
                            try {
                                UpdateConsent.end(conn);
                                conn.disconnect();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
                markSyncFailed(sp, now, failStreak);
                String failNote = lastHttpCode > 0
                        ? ("Локальный эталон (HTTP " + lastHttpCode + ")")
                        : "Офлайн · локальный профиль";
                postCallback(callback, false, OemDriverRegistry.getActiveConfig(appCtx), failNote);
            }
        });
    }

    private static void markSyncSuccessful(SharedPreferences sp, long now, String etag) {
        sp.edit().putLong(KEY_LAST_SYNC_TS, now)
                .remove(KEY_LAST_FAIL_TS).remove(KEY_FAIL_STREAK)
                .putString(KEY_ETAG, etag == null ? "" : etag.trim()).apply();
    }

    private static void markSyncFailed(SharedPreferences sp, long now, int streak) {
        sp.edit().putLong(KEY_LAST_FAIL_TS, now)
                .putInt(KEY_FAIL_STREAK, Math.min(10, streak + 1)).apply();
    }

    private static boolean writeAtomicCache(Context appCtx, String content) {
        File dir = appCtx.getFilesDir();
        File tmp = new File(dir, CACHE_TMP_NAME);
        File target = new File(dir, CACHE_FILE_NAME);
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmp, false);
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
            fos.close();
            fos = null;
            // Same-directory rename keeps the previous profile intact on any write failure.
            Files.move(tmp.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Throwable ignored) {
            try {
                if (tmp.exists()) tmp.delete();
            } catch (Throwable ignored2) {
            }
            return false;
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String readBundledAssetUtf8(Context appCtx) {
        InputStream is = null;
        try {
            is = appCtx.getAssets().open(BUNDLED_ASSET_NAME);
            return readStreamLimitedUtf8(is, MAX_PROFILE_BYTES);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String readFileUtf8(File f) {
        InputStream is = null;
        try {
            is = new FileInputStream(f);
            return readStreamLimitedUtf8(is, MAX_PROFILE_BYTES);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String readStreamLimitedUtf8(InputStream is, int maxBytes) throws Exception {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        char[] buf = new char[4096];
        int total = 0;
        int n;
        while ((n = r.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                return null;
            }
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    private static void postCallback(final SyncCallback cb, final boolean updated,
                                     final EffectiveDriverConfig cfg, final String note) {
        if (cb == null) return;
        getMainHandler().post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(updated, cfg, note);
            }
        });
    }
}
