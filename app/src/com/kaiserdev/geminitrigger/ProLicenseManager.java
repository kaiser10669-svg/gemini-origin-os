package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaDrm;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Cryptographic Support-ID-Bound Pro License Manager (ECDSA P-256 / SHA256withECDSA).
 *
 * Architecture ("Maximum Security + 1-Click Panel Control"):
 * 1. Unified Identity: every user has ONE visible ID ("KAI-XXXX-XXXX", from TelemetryHelper).
 * 2. Dual Cryptographic Lock: server binds Premium access to BOTH X-Gemini-Uid (16-hex)
 *    AND hardware fingerprint (32-hex salted SHA-256 of ANDROID_ID) so an ID cannot be cloned
 *    onto a second smartphone.
 * 3. Instant Enable & Instant Kill-Switch from https://kaistudio.ru/stats:
 *    - POST https://kaistudio.ru/api/pro-sync.php returns an ECDSA P-256 signed 48-hour lease (v2).
 *    - When the developer toggles PRO ON in the panel, the phone unlocks automatically on next sync.
 *    - When the developer toggles PRO OFF in the panel, the server returns a signed revocation (a=0)
 *      and the app immediately clears the local lease.
 *    - Even in permanent Airplane Mode or if the device clock is rolled back, anti-tamper monotonic
 *      clock anchoring expires the 48-hour lease automatically.
 * 4. Optional One-Time Key Activation ("KAI-XXXX-XXXX-XXXX") binds the key to the user's Support ID
 *    and hardware fingerprint inside the same server database so it remains 1-click manageable.
 */
public final class ProLicenseManager {

    public static final String SYNC_URL = "https://kaistudio.ru/api/pro-sync.php";
    public static final String ACTIVATE_URL = SYNC_URL;
    public static final String PURCHASE_URL = "https://kaistudio.ru/pro";

    public static final int FREE_TRIAL_LIMIT = 5;

    private static final String PREFS_NAME = "kaiser_pro_license_v1";
    private static final String KEY_PAYLOAD_B64 = "lic_payload_b64";
    private static final String KEY_SIG_B64 = "lic_sig_b64";
    private static final String KEY_RAW_KEY = "lic_raw_key";
    private static final String KEY_TRIAL_USED = "trial_erases_used";
    private static final String KEY_TRIAL_CHK = "trial_erases_chk";
    private static final String KEY_TOTAL_ERASES = "total_erases_done";

    // Anti-clock-rollback & server sync state
    private static final String KEY_LAST_SYNC_MS = "pro_last_sync_ms";
    private static final String KEY_ANCHOR_SERVER_SEC = "pro_anchor_srv_sec";
    private static final String KEY_ANCHOR_ELAPSED_MS = "pro_anchor_el_ms";
    private static final String KEY_MAX_SEEN_SEC = "pro_max_seen_sec";
    private static final String KEY_CLOCK_CHK = "pro_clock_chk";
    private static final String KEY_REVOKED_AT_SEC = "pro_revoked_at_sec";
    private static final String KEY_LAST_SERVER_MSG = "pro_last_srv_msg";
    private static final String KEY_PRO_USER_OPTED_IN = "pro_sync_opted_in";
    private static final String KEY_PRO_CELEBRATED_V1 = "pro_celebration_shown_v1";

    // ECDSA P-256 (secp256r1) X.509 SPKI public key matching private key stored outside public_html on kaistudio.ru
    private static final String ECDSA_PUB_SPKI_B64 =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAENZsD+yrj/ccgLBAOWtvLXQD6qqUq/7cIfM1S93XUtbWKfo+mq7p5UFD1tKvIvt3onx3Vy9QCQC+xP91XaUnDtQ==";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final UUID WIDEVINE_UUID = new UUID(0xEDEF8BA979D64ACEL, 0xA3C827DCD51D21EDL);
    private static volatile String cachedRawDrmHex;
    private static volatile boolean drmProbed = false;

    public static final class LicenseStatus {
        public boolean isPro;
        public String keyDisplay;
        public String tier; // "pro", "vip", "trial", "expired"
        public long expiresAtSec; // 0 = lifetime
        public long leaseExpiresAtSec; // short-lived 48h lease expiry
        public boolean needsOnlineRenew;
        public String lastServerMessage;
        public int trialUsed;
        public int trialRemaining;
        public int totalErases;
        public String deviceId;
        public String supportCode;
    }

    public interface ActivateCallback {
        void onResult(boolean ok, String message, LicenseStatus status);
    }

    private ProLicenseManager() {
    }

    /**
     * Returns an anonymized 32-char hex hardware fingerprint (128-bit salted SHA-256 of ANDROID_ID).
     * Kept stable for backward compatibility with existing v5.x Pro grants & local lease checks.
     */
    public static String getDeviceFingerprint(Context context) {
        String aid = "";
        try {
            aid = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) {
        }
        if (aid == null || aid.trim().isEmpty()) {
            aid = android.os.Build.BOARD + ":" + android.os.Build.MODEL + ":" + android.os.Build.FINGERPRINT;
        }
        String hash = sha256Hex(aid.trim() + "|kaiser_pro_studio_v1");
        return hash.length() >= 32 ? hash.substring(0, 32) : hash;
    }

    /**
     * Reads the hardware-backed Widevine TEE unique device ID (survives full uninstall/reinstall
     * and app data clears without any permissions, unlike ANDROID_ID on Android 8-17).
     */
    private static String getRawWidevineIdHex() {
        if (drmProbed) {
            return cachedRawDrmHex != null ? cachedRawDrmHex : "";
        }
        // Never block the UI main thread on Widevine TEE HAL cold boot (can stall seconds after reboot/force-stop).
        if (Looper.myLooper() == Looper.getMainLooper()) {
            EXECUTOR.execute(ProLicenseManager::getRawWidevineIdHex);
            return cachedRawDrmHex != null ? cachedRawDrmHex : "";
        }
        MediaDrm drm = null;
        try {
            drm = new MediaDrm(WIDEVINE_UUID);
            byte[] idBytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID);
            if (idBytes != null && idBytes.length >= 8) {
                StringBuilder sb = new StringBuilder(idBytes.length * 2);
                for (byte b : idBytes) {
                    sb.append(String.format(Locale.US, "%02x", b & 0xff));
                }
                cachedRawDrmHex = sb.toString();
            } else {
                cachedRawDrmHex = "";
            }
        } catch (Throwable ignored) {
            cachedRawDrmHex = "";
        } finally {
            drmProbed = true;
            if (drm != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        drm.close();
                    } else {
                        drm.release();
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return cachedRawDrmHex != null ? cachedRawDrmHex : "";
    }

    /**
     * Returns an anonymized 32-char hex reinstall-proof hardware fingerprint derived from
     * Widevine TEE (salted SHA-256). Empty string if Widevine DRM is unavailable on the device.
     */
    public static String getHardwareDrmFingerprint(Context context) {
        String raw = getRawWidevineIdHex();
        if (raw.isEmpty()) {
            return "";
        }
        String hash = sha256Hex(raw + "|kaiser_pro_drm_v2");
        return hash.length() >= 32 ? hash.substring(0, 32) : hash;
    }

    /**
     * Derives a deterministic 16-char lowercase hex install ID from Widevine TEE so that
     * brand-new and reinstalled apps keep the exact same Support ID ("KAI-XXXX-XXXX")
     * across uninstall/reinstall cycles. Returns empty string if Widevine is unavailable.
     */
    public static String getDeterministicInstallIdFromDrm(Context context) {
        String raw = getRawWidevineIdHex();
        if (raw.isEmpty()) {
            return "";
        }
        String hash = sha256Hex(raw + "|kaiser_install_id_v2");
        return hash.length() >= 16 ? hash.substring(0, 16) : "";
    }

    /**
     * Unified human-readable ID ("KAI-XXXX-XXXX") shared across Support, 4PDA reports,
     * Analytics panel, and 1-click Premium access management.
     */
    public static String getSupportCode(Context context) {
        return TelemetryHelper.getSupportCode(context);
    }

    /**
     * Returns the unified Support ID ("KAI-XXXX-XXXX") for display & copy everywhere in UI.
     */
    public static String getShortDeviceCode(Context context) {
        return getSupportCode(context);
    }

    private static String getLegacyShortHwCode(Context context) {
        String fp = getDeviceFingerprint(context).toUpperCase(Locale.US);
        if (fp.length() < 12) {
            return fp;
        }
        return fp.substring(0, 4) + "-" + fp.substring(4, 8) + "-" + fp.substring(8, 12);
    }

    public static LicenseStatus getStatus(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        LicenseStatus st = new LicenseStatus();
        st.deviceId = getDeviceFingerprint(app);
        st.supportCode = getSupportCode(app);
        st.trialUsed = readTrialUsed(app, sp);
        st.trialRemaining = Math.max(0, FREE_TRIAL_LIMIT - st.trialUsed);
        st.totalErases = Math.max(0, sp.getInt(KEY_TOTAL_ERASES, 0));
        st.lastServerMessage = sp.getString(KEY_LAST_SERVER_MSG, "");

        String payloadB64 = sp.getString(KEY_PAYLOAD_B64, "");
        String sigB64 = sp.getString(KEY_SIG_B64, "");
        if (!payloadB64.isEmpty() && !sigB64.isEmpty()) {
            VerifiedPayload vp = verifyTokenLocally(app, sp, payloadB64, sigB64);
            if (vp != null && vp.valid && vp.active) {
                st.isPro = true;
                st.tier = vp.tier;
                st.keyDisplay = maskKey(vp.key);
                st.expiresAtSec = vp.expiresAtSec;
                st.leaseExpiresAtSec = vp.leaseExpiresAtSec;
                st.needsOnlineRenew = false;
                return st;
            }
            if (vp != null && vp.leaseExpiredOnly) {
                st.needsOnlineRenew = true;
                st.expiresAtSec = vp.expiresAtSec;
                st.leaseExpiresAtSec = vp.leaseExpiresAtSec;
            }
        }
        st.isPro = false;
        st.tier = st.trialRemaining > 0 ? "trial" : "expired";
        st.keyDisplay = "";
        st.expiresAtSec = 0L;
        return st;
    }

    public static boolean isProActive(Context context) {
        return getStatus(context).isPro;
    }

    public static boolean canRunAiEraser(Context context) {
        LicenseStatus st = getStatus(context);
        return st.isPro || st.trialRemaining > 0;
    }

    /**
     * Records a completed erasure (decrements free trial only if not Pro).
     */
    public static void recordCompletedErase(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int total = Math.max(0, sp.getInt(KEY_TOTAL_ERASES, 0)) + 1;
        SharedPreferences.Editor ed = sp.edit().putInt(KEY_TOTAL_ERASES, total);
        if (!isProActive(app)) {
            int used = Math.min(FREE_TRIAL_LIMIT, readTrialUsed(app, sp) + 1);
            ed.putInt(KEY_TRIAL_USED, used);
            ed.putString(KEY_TRIAL_CHK, trialChecksum(app, used));
        }
        ed.apply();
    }

    public static String getStoredRawKey(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return sp.getString(KEY_RAW_KEY, "");
    }

    public static void deactivateLocal(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit()
                .remove(KEY_PAYLOAD_B64)
                .remove(KEY_SIG_B64)
                .remove(KEY_RAW_KEY)
                .putBoolean(KEY_PRO_CELEBRATED_V1, false)
                .apply();
    }

    public static boolean shouldShowProCelebration(Context context) {
        if (context == null) return false;
        Context app = context.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return !sp.getBoolean(KEY_PRO_CELEBRATED_V1, false) && isProActive(app);
    }

    public static void markProCelebrationShown(Context context) {
        if (context == null) return;
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_PRO_CELEBRATED_V1, true)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    public static void markUserOptedInForProSync(Context context) {
        if (context == null) return;
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_PRO_USER_OPTED_IN, true)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 152-FZ / 156-FZ compliance gate: background sync (sending Support ID + SHA-256 of ANDROID_ID)
     * runs ONLY after User Agreement acceptance AND either explicit user Pro opt-in / active license
     * (Art. 6(1)(5) 152-FZ contract performance) or separate telemetry consent.
     */
    public static boolean shouldAllowAutoSync(Context context) {
        if (context == null || !TelemetryHelper.isLegalAccepted(context)) {
            return false;
        }
        try {
            Context app = context.getApplicationContext();
            SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean hasStoredLic = !sp.getString(KEY_PAYLOAD_B64, "").isEmpty()
                    || !sp.getString(KEY_RAW_KEY, "").isEmpty();
            boolean optedIn = sp.getBoolean(KEY_PRO_USER_OPTED_IN, false);
            return hasStoredLic || optedIn || TelemetryHelper.isTelemetryConsentGranted(app);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Immediately syncs this device's Support ID + hardware fingerprint with https://kaistudio.ru/api/pro-sync.php.
     * Unlocks PRO if enabled in the panel, or immediately revokes PRO if disabled in the panel.
     */
    public static void syncWithServerAsync(final Context context, final ActivateCallback cb) {
        final Context app = context.getApplicationContext();
        markUserOptedInForProSync(app);
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                SyncResult r = performServerSyncBlocking(app, "");
                postResult(cb, r.proActive, r.message, getStatus(app));
            }
        });
    }

    /**
     * Passive background sync respecting a cooldown (e.g. 60-120s on Activity resume).
     * Never blocks UI; invokes callback on main thread only if sync actually ran.
     */
    public static void syncIfDueAsync(final Context context, final long minIntervalMs, final ActivateCallback cb) {
        final Context app = context.getApplicationContext();
        if (!shouldAllowAutoSync(app)) {
            return;
        }
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long lastMs = sp.getLong(KEY_LAST_SYNC_MS, 0L);
        long nowMs = System.currentTimeMillis();
        if (lastMs > 0L && nowMs >= lastMs && (nowMs - lastMs) < minIntervalMs) {
            return;
        }
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                SyncResult r = performServerSyncBlocking(app, "");
                if (cb != null) {
                    postResult(cb, r.proActive, r.message, getStatus(app));
                }
            }
        });
    }

    /**
     * Blocking helper for background workers (e.g. periodic OTA check every 25-30 minutes).
     */
    public static void syncIfDueBlocking(Context context, long minIntervalMs) {
        if (context == null) return;
        try {
            Context app = context.getApplicationContext();
            if (!shouldAllowAutoSync(app)) {
                return;
            }
            SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            long lastMs = sp.getLong(KEY_LAST_SYNC_MS, 0L);
            long nowMs = System.currentTimeMillis();
            if (lastMs > 0L && nowMs >= lastMs && (nowMs - lastMs) < minIntervalMs) {
                return;
            }
            performServerSyncBlocking(app, "");
        } catch (Throwable ignored) {
        }
    }

    /**
     * Activates Premium via:
     * - Empty input -> direct Support-ID sync against kaistudio.ru/api/pro-sync.php
     * - Online key ("KAI-XXXX-XXXX-XXXX") -> binds key to Support ID + hardware via pro-sync.php
     * - Signed offline token ("KPRO1.<payload>.<sig>") -> local ECDSA verify (strictly device-bound,
     *   respecting any newer server revocation).
     */
    public static void activateAsync(final Context context, final String rawInput, final ActivateCallback cb) {
        final Context app = context.getApplicationContext();
        final String trimmed = rawInput != null ? rawInput.trim() : "";
        if (trimmed.isEmpty()) {
            syncWithServerAsync(app, cb);
            return;
        }

        // Flow A: Legacy device-bound offline ECDSA token ("KPRO1.<payload_b64url>.<sig_b64url>")
        if (trimmed.startsWith("KPRO1.")) {
            String[] parts = trimmed.split("\\.");
            if (parts.length != 3) {
                postResult(cb, false, "Неверный формат офлайн-ключа KPRO1", getStatus(app));
                return;
            }
            SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            VerifiedPayload vp = verifyTokenLocally(app, sp, parts[1], parts[2]);
            if (vp == null || !vp.valid || !vp.active) {
                String reason = (vp != null && vp.error != null) ? vp.error : "Недействительная цифровая подпись ключа";
                postResult(cb, false, reason, getStatus(app));
                return;
            }
            saveVerifiedLicense(app, parts[1], parts[2], vp.key);
            postResult(cb, true, "Pro-лицензия активирована", getStatus(app));
            return;
        }

        // Flow B: Online key bound to Support ID + hardware via pro-sync.php
        final String normalizedKey = trimmed.toUpperCase(Locale.US).replaceAll("\\s+", "");
        if (normalizedKey.length() < 8 || normalizedKey.length() > 64) {
            postResult(cb, false, "Неверный формат ключа (ожидается KAI-XXXX-XXXX-XXXX)", getStatus(app));
            return;
        }

        markUserOptedInForProSync(app);
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                SyncResult r = performServerSyncBlocking(app, normalizedKey);
                postResult(cb, r.proActive, r.message, getStatus(app));
            }
        });
    }

    private static final class SyncResult {
        boolean networkOk;
        boolean proActive;
        String message;
    }

    private static SyncResult performServerSyncBlocking(Context app, String optionalKey) {
        SyncResult out = new SyncResult();
        HttpURLConnection conn = null;
        try {
            String uid = TelemetryHelper.getOrCreateInstallId(app);
            String hwFp = getDeviceFingerprint(app);
            String drmFp = getHardwareDrmFingerprint(app);
            if (uid.isEmpty()) {
                out.message = "Не удалось получить ID установки";
                return out;
            }

            URL url = new URL(SYNC_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(9000);
            conn.setReadTimeout(11000);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("User-Agent", "KaiAssist-ProSync/2.1 (" + getAppVersionName(app) + ")");
            conn.setRequestProperty("X-Gemini-Uid", uid);
            conn.setRequestProperty("X-Gemini-Support", getSupportCode(app));

            JSONObject body = new JSONObject();
            body.put("uid", uid);
            body.put("support_code", getSupportCode(app));
            body.put("hw_fp", hwFp);
            if (!drmFp.isEmpty()) {
                body.put("drm_fp", drmFp);
            }
            body.put("model", RomProfile.getAnalyticsDeviceModel());
            body.put("app_ver", AppUpdateManager.getShortCurrentVersion(app));
            if (optionalKey != null && !optionalKey.isEmpty()) {
                body.put("key", optionalKey);
            }

            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String respStr = readStream(is);
            if (respStr == null || respStr.trim().isEmpty()) {
                out.message = "Сервер kaistudio.ru вернул пустой ответ (HTTP " + code + ")";
                return out;
            }

            JSONObject json = new JSONObject(respStr);
            out.networkOk = true;
            String msg = json.optString("message", "");
            String payloadB64 = json.optString("payload", "");
            String sigB64 = json.optString("sig", "");

            SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            sp.edit().putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis()).apply();

            // Verify cryptographically signed server decision (both grant a=1 AND revocation a=0!)
            if (!payloadB64.isEmpty() && !sigB64.isEmpty()) {
                VerifiedPayload vp = verifyTokenLocally(app, sp, payloadB64, sigB64);
                if (vp == null || !vp.signatureOk) {
                    out.message = (vp != null && vp.error != null) ? vp.error : "Ошибка проверки подписи сервера";
                    return out;
                }
                if (vp.issuedAtSec > 0L) {
                    updateClockAnchor(app, sp, vp.issuedAtSec);
                }
                if (vp.valid && vp.active) {
                    saveVerifiedLicense(app, payloadB64, sigB64, !optionalKey.isEmpty() ? optionalKey : vp.key);
                    sp.edit()
                            .putLong(KEY_REVOKED_AT_SEC, 0L)
                            .putString(KEY_LAST_SERVER_MSG, msg)
                            .apply();
                    out.proActive = true;
                    out.message = !msg.isEmpty() ? msg : ("Premium активен для " + getSupportCode(app));
                    return out;
                } else {
                    // Authoritative signed revocation / inactive / hw_mismatch -> immediately clear cached Pro!
                    deactivateLocal(app);
                    sp.edit()
                            .putLong(KEY_REVOKED_AT_SEC, vp.issuedAtSec > 0L ? vp.issuedAtSec : (System.currentTimeMillis() / 1000L))
                            .putString(KEY_LAST_SERVER_MSG, msg)
                            .apply();
                    out.proActive = false;
                    out.message = !msg.isEmpty() ? msg : (vp.error != null ? vp.error : "Premium-доступ отключён для этого ID");
                    return out;
                }
            }

            // Unsigned error response (e.g. 404 wrong key or 429 rate limit): keep existing lease untouched
            out.proActive = false;
            out.message = !msg.isEmpty() ? msg : ("Ответ сервера (HTTP " + code + ")");
            return out;
        } catch (Throwable t) {
            String err = t.getMessage();
            if (err == null || err.trim().isEmpty()) {
                err = t.getClass().getSimpleName();
            }
            out.message = "Нет связи с сервером kaistudio.ru: " + err;
            return out;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void saveVerifiedLicense(Context app, String payloadB64, String sigB64, String rawKey) {
        SharedPreferences sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit()
                .putString(KEY_PAYLOAD_B64, payloadB64)
                .putString(KEY_SIG_B64, sigB64)
                .putString(KEY_RAW_KEY, rawKey != null ? rawKey : "")
                .apply();
    }

    private static void updateClockAnchor(Context app, SharedPreferences sp, long serverSec) {
        long nowWall = System.currentTimeMillis() / 1000L;
        long prevMax = sp.getLong(KEY_MAX_SEEN_SEC, 0L);
        long maxSeen = Math.max(prevMax, Math.max(serverSec, nowWall));
        long elapsedMs = SystemClock.elapsedRealtime();
        String chk = clockChecksum(app, serverSec, elapsedMs, maxSeen);
        sp.edit()
                .putLong(KEY_ANCHOR_SERVER_SEC, serverSec)
                .putLong(KEY_ANCHOR_ELAPSED_MS, elapsedMs)
                .putLong(KEY_MAX_SEEN_SEC, maxSeen)
                .putString(KEY_CLOCK_CHK, chk)
                .apply();
    }

    private static long computeEffectiveNowSec(Context app, SharedPreferences sp) {
        long wallSec = System.currentTimeMillis() / 1000L;
        long anchorSrv = sp.getLong(KEY_ANCHOR_SERVER_SEC, 0L);
        long anchorEl = sp.getLong(KEY_ANCHOR_ELAPSED_MS, 0L);
        long maxSeen = sp.getLong(KEY_MAX_SEEN_SEC, 0L);
        String savedChk = sp.getString(KEY_CLOCK_CHK, "");

        if (anchorSrv <= 0L && maxSeen <= 0L) {
            return wallSec;
        }
        String expected = clockChecksum(app, anchorSrv, anchorEl, maxSeen);
        if (!expected.equals(savedChk)) {
            // Clock state was tampered -> force lease expiration until next online verify
            return Long.MAX_VALUE / 2L;
        }
        long elapsedNow = SystemClock.elapsedRealtime();
        long monoEst = (anchorSrv > 0L && elapsedNow >= anchorEl)
                ? (anchorSrv + (elapsedNow - anchorEl) / 1000L)
                : anchorSrv;
        long eff = Math.max(wallSec, Math.max(maxSeen, monoEst));
        if (eff > maxSeen) {
            String newChk = clockChecksum(app, anchorSrv, anchorEl, eff);
            sp.edit().putLong(KEY_MAX_SEEN_SEC, eff).putString(KEY_CLOCK_CHK, newChk).apply();
        }
        return eff;
    }

    private static String clockChecksum(Context app, long anchorSrv, long anchorEl, long maxSeen) {
        String uid = TelemetryHelper.getOrCreateInstallId(app);
        return sha256Hex(getDeviceFingerprint(app) + "|" + uid + "|clk|" + anchorSrv + "|" + anchorEl + "|" + maxSeen)
                .substring(0, 16);
    }

    private static final class VerifiedPayload {
        boolean signatureOk;
        boolean valid;
        boolean active;
        boolean leaseExpiredOnly;
        String error;
        String key;
        String tier;
        long expiresAtSec;
        long leaseExpiresAtSec;
        long issuedAtSec;
    }

    private static VerifiedPayload verifyTokenLocally(Context app, SharedPreferences sp, String payloadB64, String sigB64) {
        VerifiedPayload res = new VerifiedPayload();
        try {
            byte[] payloadBytes = decodeBase64Flexible(payloadB64);
            byte[] sigBytes = decodeBase64Flexible(sigB64);
            if (payloadBytes == null || sigBytes == null || payloadBytes.length < 4 || sigBytes.length < 16) {
                res.error = "Повреждённый формат лицензии";
                return res;
            }

            byte[] pubBytes = Base64.decode(ECDSA_PUB_SPKI_B64, Base64.DEFAULT);
            PublicKey pubKey = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(pubBytes));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(pubKey);
            verifier.update(payloadBytes);
            if (!verifier.verify(sigBytes)) {
                res.error = "Недействительная подпись ключа";
                return res;
            }
            res.signatureOk = true;

            JSONObject obj = new JSONObject(new String(payloadBytes, StandardCharsets.UTF_8));
            int ver = obj.optInt("v", 1);
            res.issuedAtSec = obj.optLong("i", 0L);

            String localHw = getDeviceFingerprint(app);
            String localUid = TelemetryHelper.getOrCreateInstallId(app);

            if (ver >= 2) {
                // v2: Strict Support ID (uid) + Hardware FP (d) + Short-lived ECDSA lease (le)
                String boundUid = obj.optString("u", "");
                String boundHw = obj.optString("d", "");
                if (!localUid.equalsIgnoreCase(boundUid) || !localHw.equalsIgnoreCase(boundHw)) {
                    res.error = "Лицензия привязана к другому устройству или ID";
                    return res;
                }

                int activeFlag = obj.optInt("a", 0);
                if (activeFlag != 1) {
                    res.active = false;
                    res.valid = true;
                    res.error = "Premium-доступ отключён в панели разработчика";
                    return res;
                }

                long proExp = obj.optLong("pe", 0L);
                long leaseExp = obj.optLong("le", 0L);
                long effNow = computeEffectiveNowSec(app, sp);
                // Allow server-fresh response right before clock anchor is updated if effNow is within sane bounds
                if (res.issuedAtSec > 0L && effNow == Long.MAX_VALUE / 2L) {
                    res.leaseExpiredOnly = true;
                    res.error = "Требуется повторная проверка доступа в сети";
                    return res;
                }
                if (proExp > 0L && effNow > proExp) {
                    res.error = "Срок действия Premium истёк";
                    return res;
                }
                if (leaseExp <= 0L || effNow > leaseExp) {
                    res.leaseExpiredOnly = true;
                    res.expiresAtSec = proExp;
                    res.leaseExpiresAtSec = leaseExp;
                    res.error = "Истёк офлайн-запас лицензии (48 ч). Подключите интернет и нажмите «Проверить доступ».";
                    return res;
                }

                res.valid = true;
                res.active = true;
                res.key = obj.optString("k", "ID:" + getSupportCode(app));
                res.tier = obj.optString("t", "pro");
                res.expiresAtSec = proExp;
                res.leaseExpiresAtSec = leaseExp;
                return res;
            }

            // Legacy v1 offline token (strictly hardware-bound, NO wildcard "ANY", respects server revocation)
            String boundDevice = obj.optString("d", "");
            String localLegacyShort = getLegacyShortHwCode(app);
            boolean deviceOk = !boundDevice.isEmpty()
                    && (localHw.equalsIgnoreCase(boundDevice) || localLegacyShort.equalsIgnoreCase(boundDevice));
            if (!deviceOk) {
                res.error = "Ключ выдан для другого устройства";
                return res;
            }

            long revokedAt = sp.getLong(KEY_REVOKED_AT_SEC, 0L);
            if (revokedAt > 0L && res.issuedAtSec <= revokedAt) {
                res.error = "Доступ отозван администратором";
                return res;
            }

            long exp = obj.optLong("e", 0L);
            long effNow = computeEffectiveNowSec(app, sp);
            if (exp > 0L && effNow > exp) {
                res.error = "Срок действия ключа истёк";
                return res;
            }

            res.valid = true;
            res.active = true;
            res.key = obj.optString("k", "PRO");
            res.tier = obj.optString("t", "pro");
            res.expiresAtSec = exp;
            return res;
        } catch (Throwable t) {
            res.error = "Ошибка проверки лицензии";
            return res;
        }
    }

    private static int readTrialUsed(Context app, SharedPreferences sp) {
        int raw = sp.getInt(KEY_TRIAL_USED, 0);
        if (raw <= 0) {
            return 0;
        }
        String chk = sp.getString(KEY_TRIAL_CHK, "");
        if (!trialChecksum(app, raw).equals(chk)) {
            return FREE_TRIAL_LIMIT;
        }
        return Math.min(FREE_TRIAL_LIMIT, raw);
    }

    private static String trialChecksum(Context app, int count) {
        return sha256Hex(getDeviceFingerprint(app) + "|trial|" + count).substring(0, 16);
    }

    private static byte[] decodeBase64Flexible(String input) {
        if (input == null) {
            return null;
        }
        String s = input.trim().replace('-', '+').replace('_', '/');
        int mod = s.length() % 4;
        if (mod == 2) {
            s += "==";
        } else if (mod == 3) {
            s += "=";
        } else if (mod == 1) {
            return null;
        }
        return Base64.decode(s, Base64.DEFAULT);
    }

    private static String maskKey(String key) {
        if (key == null || key.isEmpty()) {
            return "PRO";
        }
        if (key.startsWith("ID:")) {
            return key.substring(3);
        }
        if (key.length() <= 8) {
            return key;
        }
        return key.substring(0, 4) + "••••" + key.substring(key.length() - 4);
    }

    private static String getAppVersionName(Context app) {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
            return "5.4.2";
        }
    }

    private static String readStream(InputStream is) {
        if (is == null) {
            return "";
        }
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            br.close();
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String sha256Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "00000000000000000000000000000000";
        }
    }

    private static void postResult(final ActivateCallback cb, final boolean ok, final String msg, final LicenseStatus st) {
        if (cb == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onResult(ok, msg, st);
            }
        });
    }
}
