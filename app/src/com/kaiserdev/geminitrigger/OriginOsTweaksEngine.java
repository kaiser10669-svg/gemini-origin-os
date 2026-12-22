package com.kaiserdev.geminitrigger;

import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.widget.Toast;
import com.kaiserdev.geminitrigger.drivers.BatteryAntiSleepSpec;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OriginOS Pro Lab Engine for Chinese Vivo / iQOO smartphones (no Root required):
 *  1) Push & Doze Booster (Vivo PEM sleep bypass via Shizuku)
 *  2) Private DNS (System Auto / Off / Yandex DNS DoT / User-defined Custom DoT)
 *  3) Animation Scale (0.5x / 0.75x / 1.0x), 120Hz Priority, DPI Scaler, Screen Timeout & Stay Awake
 *  4) Live Battery Wattmeter, Thermals, Cycle Count, RAM/Storage & OriginOS Build Inspector
 *  5) Hidden Vivo / Android Engineering Menus (4G/5G RadioInfo, CIT EngineerMode, Background Power)
 *  6) Network & DNS Latency Radar (TCP 443 RTT probes)
 *  7) Deep Cache Trim (pm trim-caches) & ART DexOpt Turbo (bg-dexopt-job)
 *  8) X-Axis Haptics Studio, Clipboard Wipe, Camera2 Torch, Ringer Toggle & Instant Camera
 */
public final class OriginOsTweaksEngine {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // Private DNS Presets (RF-compliant neutral system presets + user-defined DoT)
    public static final int DNS_AUTO = 0;
    public static final int DNS_OFF = 1;
    public static final int DNS_YANDEX = 2;
    public static final int DNS_YANDEX_SAFE = 3;
    public static final int DNS_CUSTOM = 4;

    public static final String HOST_YANDEX = "common.dot.dns.yandex.net";
    public static final String HOST_YANDEX_SAFE = "safe.dot.dns.yandex.net";
    public static final String HOST_YANDEX_FAMILY = "family.dot.dns.yandex.net";

    // Hidden Menu IDs
    public static final int MENU_RADIO_5G = 0;
    public static final int MENU_VIVO_ENGINEER = 1;
    public static final int MENU_VIVO_BG_POWER = 2;
    public static final int MENU_DEV_OPTIONS = 3;
    public static final int MENU_DEFAULT_APPS = 4;
    public static final int MENU_MOBILE_NETWORK_3G_4G = 5;

    // Optimization Modes
    public static final int OPT_TRIM_CACHE = 0;
    public static final int OPT_DEXOPT = 1;
    public static final int OPT_RESTART_GOOGLE_CTS = 2;

    // Caffeine & Smart DNS Prefs
    private static final String PREF_CAFFEINE_SAVED_TIMEOUT = "pref_caffeine_saved_timeout_ms";
    private static final String PREF_CAFFEINE_ACTIVE = "pref_caffeine_active";
    private static final String PREF_LAST_DNS_PRESET = "pref_last_non_auto_dns_preset";
    private static final String PREF_LAST_DNS_HOST = "pref_last_non_auto_dns_host";
    public static final int CAFFEINE_TIMEOUT_MS = 30 * 60 * 1000; // 30 minutes

    // Haptics Studio Patterns
    public static final int HAPTIC_TICK = 0;
    public static final int HAPTIC_CLICK = 1;
    public static final int HAPTIC_HEAVY = 2;
    public static final int HAPTIC_DOUBLE = 3;
    public static final int HAPTIC_SHUTTER = 4;
    public static final int HAPTIC_HEARTBEAT = 5;

    // Curated priority apps commonly delayed by Vivo OriginOS PEM background killer
    private static final LinkedHashMap<String, String> PUSH_CANDIDATES = new LinkedHashMap<String, String>();
    static {
        PUSH_CANDIDATES.put("org.telegram.messenger", "Telegram");
        PUSH_CANDIDATES.put("org.telegram.messenger.web", "Telegram Direct");
        PUSH_CANDIDATES.put("org.thunderdog.challegram", "Telegram X");
        PUSH_CANDIDATES.put("tw.nekomimi.nekogram", "Nekogram");
        PUSH_CANDIDATES.put("com.whatsapp", "WhatsApp");
        PUSH_CANDIDATES.put("com.whatsapp.w4b", "WhatsApp Business");
        PUSH_CANDIDATES.put("com.viber.voip", "Viber");
        PUSH_CANDIDATES.put("com.vkontakte.android", "VK");
        PUSH_CANDIDATES.put("com.vk.im", "VK Мессенджер");
        PUSH_CANDIDATES.put("com.discord", "Discord");
        PUSH_CANDIDATES.put("com.google.android.gm", "Gmail");
        PUSH_CANDIDATES.put("ru.mail.mailapp", "Почта Mail");
        PUSH_CANDIDATES.put("ru.yandex.mail", "Яндекс Почта");
        PUSH_CANDIDATES.put("ru.sberbankmobile", "СберБанк");
        PUSH_CANDIDATES.put("com.idamob.tinkoff.android", "Т-Банк");
        PUSH_CANDIDATES.put("ru.alfabank.mobile.android", "Альфа-Банк");
        PUSH_CANDIDATES.put("ru.vtb24.mobilebanking.android", "ВТБ Онлайн");
        PUSH_CANDIDATES.put("ru.ozon.app.android", "Ozon");
        PUSH_CANDIDATES.put("com.wildberries.ru", "Wildberries");
        PUSH_CANDIDATES.put("com.google.android.googlequicksearchbox", "Google");
        PUSH_CANDIDATES.put("com.google.android.apps.bard", "Google Gemini");
        PUSH_CANDIDATES.put("com.kaiserdev.geminitrigger", "KaiAssist");
    }

    public static final class InstalledPushApp {
        public final String packageName;
        public final String label;

        public InstalledPushApp(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    public static final class HardwareSnapshot {
        public int batteryLevel;
        public float batteryTempC;
        public int batteryVoltageMv;
        public float batteryCurrentMa;
        public float batteryPowerW;
        public boolean charging;
        public String pluggedLabel;
        public String healthLabel;
        public int cycleCount;
        public int chargeCounterMah;
        public float ramFreeGb;
        public float ramTotalGb;
        public float storageFreeGb;
        public float storageTotalGb;
        public int refreshRateHz;
        public int densityDpi;
        public int smallestWidthDp;
        public String deviceModel;
        public String osDisplayId;
        public String socName;
    }

    public static final class PingNodeResult {
        public final String label;
        public final String host;
        public final long rttMs;    // TCP 443 RTT (-1 if unreachable)
        public final long dotRttMs; // TCP 853 (Android Private DNS DoT) RTT (-1 if blocked/unreachable)
        public final boolean hasDotCheck;

        public PingNodeResult(String label, String host, long rttMs) {
            this(label, host, rttMs, -1L, false);
        }

        public PingNodeResult(String label, String host, long rttMs, long dotRttMs, boolean hasDotCheck) {
            this.label = label;
            this.host = host;
            this.rttMs = rttMs;
            this.dotRttMs = dotRttMs;
            this.hasDotCheck = hasDotCheck;
        }
    }

    public interface PushBoostCallback {
        void onProgress(String msg);
        void onComplete(boolean ok, int boostedCount, String summary);
    }

    public interface OpCallback {
        void onProgress(String msg);
        void onComplete(boolean ok, String summary);
    }

    public interface PingCallback {
        void onResult(List<PingNodeResult> results, String activeDnsLabel);
    }

    private static volatile boolean torchActive = false;
    private static volatile int cachedPushAppsCount = -1;

    public interface IntCallback {
        void onResult(int value);
    }

    private OriginOsTweaksEngine() {
    }

    // ==================== 1. PUSH & DOZE BOOSTER ====================

    /** Returns cached push-app count immediately (or -1) and refreshes off Main Thread. */
    public static int getCachedPushAppsCountAsync(final Context context, final IntCallback cb) {
        if (cachedPushAppsCount >= 0) {
            return cachedPushAppsCount;
        }
        if (context != null) {
            final Context appCtx = context.getApplicationContext();
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    final int count = scanInstalledPushApps(appCtx).size();
                    cachedPushAppsCount = count;
                    if (cb != null) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                cb.onResult(count);
                            }
                        });
                    }
                }
            });
        }
        return -1;
    }

    public static List<InstalledPushApp> scanInstalledPushApps(Context context) {
        List<InstalledPushApp> list = new ArrayList<InstalledPushApp>();
        PackageManager pm = context.getPackageManager();
        for (Map.Entry<String, String> entry : PUSH_CANDIDATES.entrySet()) {
            String pkg = entry.getKey();
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if (ai != null && ai.enabled) {
                    list.add(new InstalledPushApp(pkg, entry.getValue()));
                }
            } catch (Throwable ignored) {
            }
        }
        cachedPushAppsCount = list.size();
        return list;
    }

    public static void boostPushNotifications(final List<InstalledPushApp> apps, final PushBoostCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postPushComplete(cb, false, 0, "Для снятия ограничений фона (PEM / Athena) нужен активный Shizuku.");
                    return;
                }
                if (apps == null || apps.isEmpty()) {
                    postPushComplete(cb, false, 0, "Не выбрано ни одного приложения.");
                    return;
                }
                int okCount = 0;
                for (int i = 0; i < apps.size(); i++) {
                    InstalledPushApp app = apps.get(i);
                    postPushProgress(cb, "Оптимизация пушей (" + (i + 1) + "/" + apps.size() + "): " + app.label);
                    String p = app.packageName;
                    ShizukuHelper.ExecResult r1 = ShizukuHelper.exec(
                            "dumpsys deviceidle whitelist +" + p
                                    + " ; cmd appops set " + p + " RUN_IN_BACKGROUND allow"
                                    + " ; cmd appops set " + p + " RUN_ANY_IN_BACKGROUND allow"
                                    + " ; cmd appops set " + p + " START_FOREGROUND allow"
                                    + " ; cmd appops set " + p + " WAKE_LOCK allow"
                                    + " ; cmd appops set " + p + " AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore"
                                    + " ; cmd app_hibernation set-state " + p + " false"
                                    + " ; am set-standby-bucket " + p + " active"
                    );
                    if (r1.exitCode == 0 || r1.stdout != null) {
                        okCount++;
                    }
                }
                postPushComplete(cb, true, okCount,
                        "Уведомления ускорены для " + okCount + " приложений (Doze + Background + Active Bucket).");
            }
        });
    }

    private static void postPushProgress(final PushBoostCallback cb, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static void postPushComplete(final PushBoostCallback cb, final boolean ok, final int count, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(ok, count, msg);
            }
        });
    }

    // ==================== 2. SYSTEM PRIVATE DNS (DoT) ====================

    public static int getCurrentPrivateDnsPreset(Context context) {
        try {
            String mode = Settings.Global.getString(context.getContentResolver(), "private_dns_mode");
            String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
            if ("off".equals(mode)) {
                return DNS_OFF;
            }
            if ("hostname".equals(mode) && host != null) {
                String h = host.trim().toLowerCase(Locale.US);
                if (HOST_YANDEX_SAFE.equals(h)) return DNS_YANDEX_SAFE;
                if (HOST_YANDEX.equals(h)) return DNS_YANDEX;
                if (!h.isEmpty()) return DNS_CUSTOM;
            }
        } catch (Throwable ignored) {
        }
        return DNS_AUTO;
    }

    public static String getCustomPrivateDnsHost(Context context) {
        try {
            String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
            return host != null ? host.trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String getPrivateDnsLabelForPreset(int preset) {
        if (preset == DNS_OFF) return "Выкл";
        if (preset == DNS_YANDEX) return "Яндекс DNS";
        if (preset == DNS_YANDEX_SAFE) return "Яндекс Безопасный";
        if (preset == DNS_CUSTOM) return "Свой DoT";
        return "Авто";
    }

    public static String getCurrentPrivateDnsLabel(Context context) {
        int p = getCurrentPrivateDnsPreset(context);
        if (p != DNS_AUTO && p != DNS_CUSTOM) return getPrivateDnsLabelForPreset(p);
        try {
            String mode = Settings.Global.getString(context.getContentResolver(), "private_dns_mode");
            String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
            if ("hostname".equals(mode) && host != null && !host.trim().isEmpty()) {
                return host.trim();
            }
        } catch (Throwable ignored) {
        }
        return "Авто";
    }

    public static boolean applyCustomPrivateDns(Context context, String rawHost) {
        if (rawHost == null) return false;
        String clean = rawHost.trim()
                .replace("https://", "")
                .replace("http://", "")
                .replaceAll("/.*$", "")
                .replaceAll("\\s+", "");
        if (clean.isEmpty() || !clean.contains(".") || clean.length() > 120) {
            return false;
        }
        return writePrivateDnsSettings(context, "hostname", clean);
    }

    public static boolean applyPrivateDnsPreset(Context context, int preset) {
        final String mode;
        final String host;
        if (preset == DNS_OFF) {
            mode = "off";
            host = null;
        } else if (preset == DNS_YANDEX) {
            mode = "hostname";
            host = HOST_YANDEX;
        } else if (preset == DNS_YANDEX_SAFE) {
            mode = "hostname";
            host = HOST_YANDEX_SAFE;
        } else {
            mode = "opportunistic";
            host = null;
        }
        return writePrivateDnsSettings(context, mode, host);
    }

    private static boolean writePrivateDnsSettings(final Context context, final String mode, final String host) {
        if ("hostname".equals(mode) && host != null && !host.trim().isEmpty()) {
            try {
                int p = DNS_CUSTOM;
                String h = host.trim().toLowerCase(Locale.US);
                if (HOST_YANDEX_SAFE.equals(h)) p = DNS_YANDEX_SAFE;
                else if (HOST_YANDEX.equals(h)) p = DNS_YANDEX;
                GeminiPowerService.getPrefs(context).edit()
                        .putInt(PREF_LAST_DNS_PRESET, p)
                        .putString(PREF_LAST_DNS_HOST, host.trim())
                        .apply();
            } catch (Throwable ignored) {
            }
        }
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                if (host != null) {
                    Settings.Global.putString(context.getContentResolver(), "private_dns_specifier", host);
                }
                Settings.Global.putString(context.getContentResolver(), "private_dns_mode", mode);
                DnsToggleTileService.requestSync(context);
                return true;
            }
        } catch (Throwable ignored) {
        }

        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    if (host != null) {
                        String safeHost = host.replace("'", "").replace(";", "").replace("&", "");
                        ShizukuHelper.exec("settings put global private_dns_specifier '" + safeHost
                                + "' && settings put global private_dns_mode hostname");
                    } else {
                        String safeMode = "off".equals(mode) ? "off" : "opportunistic";
                        ShizukuHelper.exec("settings put global private_dns_mode " + safeMode);
                    }
                    DnsToggleTileService.requestSync(context);
                }
            });
            return true;
        }
        return false;
    }

    /** Toggles Private DNS between Auto and the user's last active DoT server (defaults to Yandex DNS). */
    public static int toggleSmartPrivateDns(Context context) {
        int cur = getCurrentPrivateDnsPreset(context);
        if (cur != DNS_AUTO && cur != DNS_OFF) {
            if (applyPrivateDnsPreset(context, DNS_AUTO)) {
                return DNS_AUTO;
            }
            return -1;
        }
        int savedPreset = DNS_YANDEX;
        String savedHost = "";
        try {
            savedPreset = GeminiPowerService.getPrefs(context).getInt(PREF_LAST_DNS_PRESET, DNS_YANDEX);
            savedHost = GeminiPowerService.getPrefs(context).getString(PREF_LAST_DNS_HOST, "");
        } catch (Throwable ignored) {
        }
        if (savedHost != null && !savedHost.trim().isEmpty()) {
            String h = savedHost.trim().toLowerCase(Locale.US);
            if (HOST_YANDEX_SAFE.equals(h)) {
                return applyPrivateDnsPreset(context, DNS_YANDEX_SAFE) ? DNS_YANDEX_SAFE : -1;
            }
            if (HOST_YANDEX.equals(h)) {
                return applyPrivateDnsPreset(context, DNS_YANDEX) ? DNS_YANDEX : -1;
            }
            return applyCustomPrivateDns(context, savedHost) ? DNS_CUSTOM : -1;
        }
        if (savedPreset != DNS_YANDEX && savedPreset != DNS_YANDEX_SAFE) {
            savedPreset = DNS_YANDEX;
        }
        return applyPrivateDnsPreset(context, savedPreset) ? savedPreset : -1;
    }

    public static boolean isCaffeineActive(Context context) {
        try {
            boolean flag = GeminiPowerService.getPrefs(context).getBoolean(PREF_CAFFEINE_ACTIVE, false);
            int curTimeout = getScreenTimeoutMs(context);
            if (flag && curTimeout >= CAFFEINE_TIMEOUT_MS - 1000) {
                return true;
            }
            if (flag && curTimeout < CAFFEINE_TIMEOUT_MS - 1000) {
                GeminiPowerService.getPrefs(context).edit().putBoolean(PREF_CAFFEINE_ACTIVE, false).apply();
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Toggles 30-minute Caffeine screen timeout and cleanly restores the user's original timeout. */
    public static boolean toggleCaffeineMode(Context context) {
        boolean active = isCaffeineActive(context);
        if (!active) {
            int prev = getScreenTimeoutMs(context);
            if (prev < 15000 || prev >= CAFFEINE_TIMEOUT_MS) {
                prev = 60000;
            }
            if (!setScreenTimeoutMs(context, CAFFEINE_TIMEOUT_MS)) {
                return false;
            }
            try {
                GeminiPowerService.getPrefs(context).edit()
                        .putInt(PREF_CAFFEINE_SAVED_TIMEOUT, prev)
                        .putBoolean(PREF_CAFFEINE_ACTIVE, true)
                        .apply();
            } catch (Throwable ignored) {
            }
            CaffeineTileService.requestSync(context);
            return true;
        } else {
            int restore = 60000;
            try {
                restore = GeminiPowerService.getPrefs(context).getInt(PREF_CAFFEINE_SAVED_TIMEOUT, 60000);
            } catch (Throwable ignored) {
            }
            if (restore < 15000 || restore >= CAFFEINE_TIMEOUT_MS) {
                restore = 60000;
            }
            if (!setScreenTimeoutMs(context, restore)) {
                return false;
            }
            try {
                GeminiPowerService.getPrefs(context).edit()
                        .putBoolean(PREF_CAFFEINE_ACTIVE, false)
                        .apply();
            } catch (Throwable ignored) {
            }
            CaffeineTileService.requestSync(context);
            return true;
        }
    }

    static WalletRecovery.State inspectPowerWallet(Context context) {
        String[] packages = OemDriverRegistry.getActiveDriver(context).getWalletPackagesToUnfreeze();
        if (packages.length == 0) return WalletRecovery.State.NOT_APPLICABLE;
        PackageManager pm = context.getPackageManager();
        WalletRecovery.State result = WalletRecovery.State.ABSENT;
        for (String pkg : packages) {
            WalletRecovery.State state;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg,
                        PackageManager.MATCH_UNINSTALLED_PACKAGES | PackageManager.MATCH_DISABLED_COMPONENTS);
                if ((ai.flags & ApplicationInfo.FLAG_INSTALLED) == 0) {
                    if ((ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0)
                        continue;
                    state = WalletRecovery.State.REMOVED;
                } else {
                    state = ai.enabled ? WalletRecovery.State.ENABLED : WalletRecovery.State.DISABLED;
                }
            } catch (PackageManager.NameNotFoundException absent) {
                continue;
            } catch (RuntimeException unavailable) {
                state = WalletRecovery.State.UNKNOWN;
            }
            result = WalletRecovery.combine(result, state);
        }
        return result;
    }

    private static final java.util.concurrent.atomic.AtomicBoolean repairingWallet =
            new java.util.concurrent.atomic.AtomicBoolean();

    public static void repairPowerWalletPackages(final Context context, final OpCallback cb) {
        final Context appCtx = context.getApplicationContext();
        if (!repairingWallet.compareAndSet(false, true)) {
            postOpComplete(cb, false, "Проверка кошелька уже идёт");
            return;
        }
        EXECUTOR.execute(() -> {
            WalletRecovery.Result result;
            try {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postOpComplete(cb, false, "Для восстановления пакетов Wallet/QuickPay нужен активный Shizuku.");
                    return;
                }
                String[] packages = OemDriverRegistry.getActiveDriver(appCtx).getWalletPackagesToUnfreeze();
                result = WalletRecovery.repair(command -> {
                    ShizukuHelper.ExecResult r = ShizukuHelper.exec(appCtx, command);
                    return r != null && r.isSuccess() && r.stdout != null ? r.stdout.trim() : null;
                }, packages, appCtx.getPackageName(), android.os.Process.myUid());
            } catch (RuntimeException unavailable) {
                result = WalletRecovery.Result.FAILED;
            } finally {
                repairingWallet.set(false);
            }
            switch (result) {
                case RESTORED:
                    postOpComplete(cb, true, "Компоненты кошелька восстановлены. Проверьте запуск карт двойным нажатием питания.");
                    break;
                case ALREADY_ENABLED:
                    postOpComplete(cb, true, "Найденные компоненты уже включены. Проверьте, назначен ли кошелёк на двойное нажатие питания.");
                    break;
                case NO_COPY:
                    postOpComplete(cb, false, "Заводская копия кошелька не найдена. Проверьте восстановление системных приложений в настройках телефона.");
                    break;
                default:
                    postOpComplete(cb, false, "Не удалось подтвердить восстановление. Проверьте доступ Shizuku и состояние кошелька в настройках телефона.");
            }
        });
    }

    // ==================== 3. ANIMATIONS, 120HZ, DPI & SCREEN TIMEOUT ====================

    public static int getCurrentAnimationPreset(Context context) {
        try {
            float scale = Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            if (scale <= 0.58f) return 0; // 0.5x
            if (scale <= 0.85f) return 1; // 0.75x
        } catch (Throwable ignored) {
        }
        return 2; // 1.0x
    }

    public static boolean applyAnimationPreset(Context context, int preset) {
        final float scale = (preset == 0) ? 0.5f : (preset == 1 ? 0.75f : 1.0f);
        final String sStr = String.format(Locale.US, "%.2f", scale);
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Global.putFloat(context.getContentResolver(), Settings.Global.WINDOW_ANIMATION_SCALE, scale);
                Settings.Global.putFloat(context.getContentResolver(), Settings.Global.TRANSITION_ANIMATION_SCALE, scale);
                Settings.Global.putFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, scale);
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    ShizukuHelper.exec("settings put global window_animation_scale " + sStr
                            + " && settings put global transition_animation_scale " + sStr
                            + " && settings put global animator_duration_scale " + sStr);
                }
            });
            return true;
        }
        return false;
    }

    public static boolean isForced120HzEnabled(Context context) {
        try {
            float minHz = Settings.System.getFloat(context.getContentResolver(), "min_refresh_rate", 0f);
            return minHz >= 115f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setForced120Hz(Context context, final boolean force120) {
        final float minVal = force120 ? 120.0f : 0.0f;
        try {
            if (Settings.System.canWrite(context)) {
                Settings.System.putFloat(context.getContentResolver(), "min_refresh_rate", minVal);
                Settings.System.putFloat(context.getContentResolver(), "peak_refresh_rate", 120.0f);
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    String m = force120 ? "120.0" : "0.0";
                    ShizukuHelper.exec("settings put system min_refresh_rate " + m
                            + " && settings put system peak_refresh_rate 120.0");
                }
            });
            return true;
        }
        return false;
    }

    public static int getScreenTimeoutMs(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 60000);
        } catch (Throwable ignored) {
            return 60000;
        }
    }

    public static boolean setScreenTimeoutMs(Context context, final int timeoutMs) {
        try {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs);
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    ShizukuHelper.exec("settings put system screen_off_timeout " + timeoutMs);
                }
            });
            return true;
        }
        return false;
    }

    public static boolean isStayAwakeEnabled(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setStayAwake(Context context, final boolean enabled) {
        final int val = enabled ? 7 : 0; // AC | USB | Wireless
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Global.putInt(context.getContentResolver(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, val);
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    ShizukuHelper.exec("settings put global stay_on_while_plugged_in " + val);
                }
            });
            return true;
        }
        return false;
    }

    public static boolean isClockSecondsEnabled(Context context) {
        try {
            return Settings.Secure.getInt(context.getContentResolver(), "clock_seconds", 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setClockSecondsEnabled(Context context, final boolean enabled) {
        final int val = enabled ? 1 : 0;
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Secure.putInt(context.getContentResolver(), "clock_seconds", val);
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    ShizukuHelper.exec("settings put secure clock_seconds " + val);
                }
            });
            return true;
        }
        return false;
    }

    public static Intent buildMobileNetworkIntent() {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(
                "com.android.settings",
                "com.android.settings.Settings$MobileNetworkActivity"
        ));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    public static void applyDpiPreset(final int targetDpi, final OpCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postOpComplete(cb, false, "Для смены системного DPI (wm density) нужен активный Shizuku.");
                    return;
                }
                String cmd = (targetDpi <= 0) ? "wm density reset" : ("wm density " + targetDpi);
                ShizukuHelper.ExecResult r = ShizukuHelper.exec(cmd);
                if (r.exitCode == 0) {
                    postOpComplete(cb, true, targetDpi <= 0
                            ? "Плотность экрана сброшена к заводскому стандарту Vivo."
                            : ("Установлена плотность " + targetDpi + " DPI. Интерфейс перестроится мгновенно."));
                } else {
                    postOpComplete(cb, false, "Не удалось применить DPI: " + (r.stderr != null ? r.stderr : "ошибка shell"));
                }
            }
        });
    }

    // ==================== 4. LIVE HARDWARE & BATTERY TELEMETRY ====================

    public static HardwareSnapshot readHardwareSnapshot(Context context) {
        HardwareSnapshot snap = new HardwareSnapshot();
        try {
            Intent bi = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                snap.batteryLevel = (scale > 0 && level >= 0) ? (level * 100 / scale) : 0;
                snap.batteryTempC = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0f;
                snap.batteryVoltageMv = bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
                int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                snap.charging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);

                int plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (plugged == BatteryManager.BATTERY_PLUGGED_AC) snap.pluggedLabel = "Сетевая зарядка";
                else if (plugged == BatteryManager.BATTERY_PLUGGED_USB) snap.pluggedLabel = "USB-порт";
                else if (plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) snap.pluggedLabel = "Беспроводная";
                else snap.pluggedLabel = "От аккумулятора";

                int health = bi.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
                if (health == BatteryManager.BATTERY_HEALTH_GOOD) snap.healthLabel = "Отличное";
                else if (health == BatteryManager.BATTERY_HEALTH_OVERHEAT) snap.healthLabel = "Перегрев";
                else if (health == BatteryManager.BATTERY_HEALTH_COLD) snap.healthLabel = "Переохлаждение";
                else if (health == BatteryManager.BATTERY_HEALTH_DEAD) snap.healthLabel = "Износ";
                else snap.healthLabel = "Норма";

                // Android 14+ official battery cycle count
                snap.cycleCount = bi.getIntExtra("android.os.extra.CYCLE_COUNT", -1);
            }

            BatteryManager bm = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                int rawNow = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (rawNow != Integer.MIN_VALUE) {
                    // Normalize uA vs mA across Qualcomm/MediaTek/Vivo kernels
                    float ma = (Math.abs(rawNow) > 25000) ? (rawNow / 1000.0f) : (float) rawNow;
                    snap.batteryCurrentMa = Math.abs(ma);
                    if (snap.batteryVoltageMv > 0) {
                        snap.batteryPowerW = (snap.batteryVoltageMv / 1000.0f) * (snap.batteryCurrentMa / 1000.0f);
                    }
                }
                int cc = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (cc > 0) {
                    snap.chargeCounterMah = cc / 1000;
                }
            }
        } catch (Throwable ignored) {
        }

        // RAM
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                snap.ramFreeGb = mi.availMem / (1024f * 1024f * 1024f);
                snap.ramTotalGb = mi.totalMem / (1024f * 1024f * 1024f);
            }
        } catch (Throwable ignored) {
        }

        // Internal Storage
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long block = sf.getBlockSizeLong();
            snap.storageFreeGb = (sf.getAvailableBlocksLong() * block) / (1024f * 1024f * 1024f);
            snap.storageTotalGb = (sf.getBlockCountLong() * block) / (1024f * 1024f * 1024f);
        } catch (Throwable ignored) {
        }

        // Display Refresh Rate & DPI
        try {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            snap.densityDpi = dm.densityDpi;
            snap.smallestWidthDp = context.getResources().getConfiguration().smallestScreenWidthDp;
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                Display disp = wm.getDefaultDisplay();
                if (disp != null) {
                    snap.refreshRateHz = Math.round(disp.getRefreshRate());
                }
            }
        } catch (Throwable ignored) {
        }

        snap.deviceModel = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        snap.osDisplayId = RomProfile.getOsDisplayVersion(context);
        String soc = (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null && !Build.SOC_MODEL.isEmpty())
                ? Build.SOC_MODEL
                : Build.HARDWARE;
        snap.socName = soc;
        return snap;
    }

    private static String getSystemProperty(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, "");
            return val != null ? val.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    // ==================== 5. NETWORK & DNS LATENCY RADAR ====================

    public static void runNetworkPingTest(final Context context, final PingCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final List<PingNodeResult> out = new ArrayList<PingNodeResult>();
                out.add(probeHost("KAI Studio (РФ)", "kaistudio.ru", false));
                out.add(probeHost("Яндекс DNS (DoT)", HOST_YANDEX, true));
                out.add(probeHost("Яндекс Безопасный", HOST_YANDEX_SAFE, true));
                out.add(probeHost("Яндекс (РФ)", "ya.ru", false));
                out.add(probeHost("Google API", "www.googleapis.com", false));
                String activeCustom = getCustomPrivateDnsHost(context);
                if (!activeCustom.isEmpty()
                        && !HOST_YANDEX.equalsIgnoreCase(activeCustom)
                        && !HOST_YANDEX_SAFE.equalsIgnoreCase(activeCustom)) {
                    out.add(probeHost("Ваш DoT (" + activeCustom + ")", activeCustom, true));
                }
                final String dnsLabel = getCurrentPrivateDnsLabel(context);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cb != null) {
                            cb.onResult(out, dnsLabel);
                        }
                    }
                });
            }
        });
    }

    private static PingNodeResult probeHost(String label, String host, boolean checkDot853) {
        long rtt443 = probeTcpPort(host, 443, 2400);
        long rtt853 = checkDot853 ? probeTcpPort(host, 853, 2400) : -1L;
        return new PingNodeResult(label, host, rtt443, rtt853, checkDot853);
    }

    private static long probeTcpPort(String host, int port, int timeoutMs) {
        Socket socket = null;
        try {
            long t0 = android.os.SystemClock.elapsedRealtime();
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
        } catch (Throwable ignored) {
            return -1L;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ==================== 6. HIDDEN VIVO / ORIGINOS MENUS ====================

    public static void launchHiddenMenu(final Context context, final int menuId) {
        if (menuId == MENU_DEV_OPTIONS) {
            if (tryStartAction(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) return;
            L10n.makeToast(context, "Включите режим разработчика: О телефоне → 7 тапов по версии ПО", Toast.LENGTH_LONG).show();
            return;
        }
        if (menuId == MENU_DEFAULT_APPS) {
            if (tryStartAction(context, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) return;
            tryStartAction(context, Settings.ACTION_SETTINGS);
            return;
        }
        if (menuId == MENU_VIVO_BG_POWER) {
            BatteryAntiSleepSpec spec = OemDriverRegistry.getActiveDriver(context).getBatteryAndAntiSleepSpec();
            if (spec.bgPowerComponents.length > 0 && tryLaunchComponentChain(context, spec.bgPowerComponents)) return;
            if (tryStartAction(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) return;
            tryStartAction(context, Settings.ACTION_SETTINGS);
            return;
        }
        if (menuId == MENU_MOBILE_NETWORK_3G_4G) {
            final String[][] candidates = new String[][]{
                    {"com.android.settings", "com.android.settings.Settings$MobileNetworkActivity"},
                    {"com.android.settings", "com.android.settings.network.telephony.MobileNetworkActivity"}
            };
            if (tryLaunchComponentChain(context, candidates)) return;
            if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
                EXECUTOR.execute(new Runnable() {
                    @Override
                    public void run() {
                        ShizukuHelper.ExecResult r = ShizukuHelper.exec(
                                "am start -n 'com.android.settings/com.android.settings.Settings$MobileNetworkActivity'"
                                        + " || am start -a android.settings.DATA_ROAMING_SETTINGS"
                        );
                        if (r.exitCode != 0) {
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!tryStartAction(context, Settings.ACTION_DATA_ROAMING_SETTINGS)) {
                                        tryStartAction(context, Settings.ACTION_NETWORK_OPERATOR_SETTINGS);
                                    }
                                }
                            });
                        }
                    }
                });
                return;
            }
            if (tryStartAction(context, Settings.ACTION_DATA_ROAMING_SETTINGS)) return;
            if (tryStartAction(context, Settings.ACTION_NETWORK_OPERATOR_SETTINGS)) return;
            L10n.makeToast(context, "Не удалось открыть настройки 3G / 4G сети", Toast.LENGTH_LONG).show();
            return;
        }
        if (menuId == MENU_RADIO_5G) {
            final String[][] candidates = new String[][]{
                    {"com.android.phone", "com.android.phone.settings.RadioInfo"},
                    {"com.android.settings", "com.android.settings.RadioInfo"},
                    {"com.android.settings", "com.android.settings.TestingSettings"}
            };
            if (tryLaunchComponentChain(context, candidates)) return;
            // Shizuku power fallback: launches hidden RadioInfo even when Chinese ROM blocks direct Intent!
            if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
                EXECUTOR.execute(new Runnable() {
                    @Override
                    public void run() {
                        ShizukuHelper.ExecResult r = ShizukuHelper.exec(
                                "am start -n com.android.phone/.settings.RadioInfo || am start -n com.android.settings/.RadioInfo"
                        );
                        if (r.exitCode != 0) {
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    L10n.makeToast(context, "Наберите *#*#4636#*#* в звонилке для меню 4G/5G", Toast.LENGTH_LONG).show();
                                }
                            });
                        }
                    }
                });
                return;
            }
            L10n.makeToast(context, "Для прямого входа в RadioInfo нужен Shizuku (или наберите *#*#4636#*#*)", Toast.LENGTH_LONG).show();
            return;
        }
        if (menuId == MENU_VIVO_ENGINEER) {
            final BatteryAntiSleepSpec spec = OemDriverRegistry.getActiveDriver(context).getBatteryAndAntiSleepSpec();
            if (spec.engineerMenuComponents.length > 0 && tryLaunchComponentChain(context, spec.engineerMenuComponents)) return;
            final String dialCode = !spec.engineerDialCode.isEmpty() ? spec.engineerDialCode : "*#*#4636#*#*";
            if (!spec.engineerShellCommand.isEmpty() && ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
                EXECUTOR.execute(new Runnable() {
                    @Override
                    public void run() {
                        ShizukuHelper.ExecResult r = ShizukuHelper.exec(spec.engineerShellCommand);
                        if (r.exitCode != 0) {
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    L10n.makeToast(context, "Инженерное меню: наберите " + dialCode + " в звонилке", Toast.LENGTH_LONG).show();
                                }
                            });
                        }
                    }
                });
                return;
            }
            L10n.makeToast(context, "Инженерное меню: нужен Shizuku (или наберите " + dialCode + " в звонилке)", Toast.LENGTH_LONG).show();
        }
    }

    private static boolean tryStartAction(Context context, String action) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryLaunchComponentChain(Context context, String[][] comps) {
        for (int i = 0; i < comps.length; i++) {
            try {
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(comps[i][0], comps[i][1]));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    // ==================== 7. TURBO CACHE TRIM & ART DEXOPT ====================

    public static void runSystemOptimization(final int mode, final OpCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postOpComplete(cb, false, "Для системной очистки кэша и ART-ускорения нужен активный Shizuku.");
                    return;
                }
                if (mode == OPT_TRIM_CACHE) {
                    postOpProgress(cb, "Очистка системного кэша всех приложений (pm trim-caches)...");
                    ShizukuHelper.ExecResult r = ShizukuHelper.exec("pm trim-caches 999G");
                    if (r.exitCode == 0) {
                        postOpComplete(cb, true, "Временный кэш всех приложений очищен без потери данных и авторизаций.");
                    } else {
                        postOpComplete(cb, false, "Не удалось очистить кэш: " + (r.stderr != null ? r.stderr : "ошибка"));
                    }
                } else if (mode == OPT_RESTART_GOOGLE_CTS) {
                    postOpProgress(cb, "Мягкий перезапуск Google App, VoiceInteraction и Circle to Search...");
                    String gsaVis = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
                    String gsaRec = "com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService";
                    ShizukuHelper.ExecResult r = ShizukuHelper.exec(
                            "am force-stop com.google.android.googlequicksearchbox"
                                    + " && settings put secure assistant " + gsaVis
                                    + " && settings put secure voice_interaction_service " + gsaVis
                                    + " && settings put secure voice_recognition_service " + gsaRec
                                    + " && settings put secure assist_structure_enabled 1"
                                    + " && settings put secure assist_screenshot_enabled 1"
                    );
                    VoiceAssistInvoker.warmUp();
                    if (r.exitCode == 0) {
                        postOpComplete(cb, true, "Google App и движок Circle to Search перезапущены. Скриншот и микрофон обновлены!");
                    } else {
                        postOpComplete(cb, false, "Не удалось перезапустить Google App: " + (r.stderr != null ? r.stderr : "ошибка"));
                    }
                } else {
                    postOpProgress(cb, "Запуск фоновой ART-оптимизации (bg-dexopt-job) — может занять 20–60 сек...");
                    ShizukuHelper.ExecResult r = ShizukuHelper.exec("cmd package bg-dexopt-job");
                    if (r.exitCode == 0) {
                        postOpComplete(cb, true, "ART-оптимизация завершена — запуск приложений и плавность системы ускорены.");
                    } else {
                        postOpComplete(cb, false, "Статус bg-dexopt-job: " + (r.stdout != null && !r.stdout.isEmpty() ? r.stdout.trim() : "требует зарядки/ожидания"));
                    }
                }
            }
        });
    }

    private static void postOpProgress(final OpCallback cb, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static void postOpComplete(final OpCallback cb, final boolean ok, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(ok, msg);
            }
        });
    }

    // ==================== 8. HARDWARE UTILITIES & HAPTICS STUDIO ====================

    public static boolean toggleFlashlight(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return false;
            String backFlashCam = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    backFlashCam = id;
                    break;
                }
            }
            if (backFlashCam == null) return false;
            boolean next = !torchActive;
            cm.setTorchMode(backFlashCam, next);
            torchActive = next;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean clearClipboard(Context context) {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip();
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""));
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String toggleRingerMode(Context context) {
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "Аудио недоступно";
            int cur = am.getRingerMode();
            if (cur == AudioManager.RINGER_MODE_NORMAL) {
                am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
                return "Режим: Вибрация";
            } else {
                am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                return "Режим: Звук включён";
            }
        } catch (Throwable ignored) {
            return "Нет доступа к режиму звонка (Не беспокоить)";
        }
    }

    public static boolean openCamera(Context context) {
        try {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void playHapticPattern(Context context, int patternId) {
        try {
            Vibrator v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (patternId == HAPTIC_TICK) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                    return;
                } else if (patternId == HAPTIC_CLICK) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
                    return;
                } else if (patternId == HAPTIC_HEAVY) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK));
                    return;
                } else if (patternId == HAPTIC_DOUBLE) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK));
                    return;
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (patternId == HAPTIC_SHUTTER) {
                    v.vibrate(VibrationEffect.createWaveform(
                            new long[]{0, 14, 48, 22},
                            new int[]{0, 190, 0, 255},
                            -1
                    ));
                } else if (patternId == HAPTIC_HEARTBEAT) {
                    v.vibrate(VibrationEffect.createWaveform(
                            new long[]{0, 22, 95, 30, 220, 22, 95, 30},
                            new int[]{0, 180, 0, 255, 0, 160, 0, 230},
                            -1
                    ));
                } else {
                    v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ==================== 9. SYSTEM PRIVACY HARDENING & READINESS AUDIT ====================

    public static boolean isSystemPrivacyHardened(Context context) {
        try {
            int gAd = Settings.Global.getInt(context.getContentResolver(), "personalized_ad_enabled", 1);
            if (gAd == 0) return true;
            String[] oemKeys = OemDriverRegistry.getActiveDriver(context).getBatteryAndAntiSleepSpec().adSwitchSettingKeys;
            for (int i = 0; i < oemKeys.length; i++) {
                if (Settings.Secure.getInt(context.getContentResolver(), oemKeys[i], 1) == 0
                        || Settings.System.getInt(context.getContentResolver(), oemKeys[i], 1) == 0) {
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Toggles reversible system telemetry & ad personalization reduction strictly for active OEM keys. */
    public static boolean applySystemPrivacyHardening(Context context, final boolean harden) {
        final String v = harden ? "0" : "1";
        final String[] oemKeys = OemDriverRegistry.getActiveDriver(context).getBatteryAndAntiSleepSpec().adSwitchSettingKeys;
        boolean wroteLocal = false;
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Global.putString(context.getContentResolver(), "personalized_ad_enabled", v);
                Settings.Secure.putString(context.getContentResolver(), "personalized_ad_enabled", v);
                for (int i = 0; i < oemKeys.length; i++) {
                    Settings.Secure.putString(context.getContentResolver(), oemKeys[i], v);
                }
                wroteLocal = true;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (Settings.System.canWrite(context)) {
                for (int i = 0; i < oemKeys.length; i++) {
                    Settings.System.putString(context.getContentResolver(), oemKeys[i], v);
                }
                wroteLocal = true;
            }
        } catch (Throwable ignored) {
        }
        if (wroteLocal) return true;
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    StringBuilder sb = new StringBuilder();
                    sb.append("settings put global personalized_ad_enabled ").append(v)
                            .append("; settings put secure personalized_ad_enabled ").append(v);
                    for (int i = 0; i < oemKeys.length; i++) {
                        sb.append("; settings put secure ").append(oemKeys[i]).append(" ").append(v)
                                .append("; settings put system ").append(oemKeys[i]).append(" ").append(v);
                    }
                    ShizukuHelper.exec(sb.toString());
                }
            });
            return true;
        }
        return false;
    }

    public static final class ReadinessItem {
        public final String title;
        public final String detail;
        public final boolean passed;
        public final int fixActionId;

        public ReadinessItem(String title, String detail, boolean passed, int fixActionId) {
            this.title = title;
            this.detail = detail;
            this.passed = passed;
            this.fixActionId = fixActionId;
        }
    }

    public static final class ReadinessAudit {
        public final List<ReadinessItem> items = new ArrayList<ReadinessItem>();
        public int scorePercent;
        public int passedCount;
        public String romLabel;
        public boolean overlayGranted;

        boolean showGreen() {
            return overlayGranted && scorePercent >= 80;
        }
    }

    public static ReadinessAudit evaluateReadiness(Context context) {
        return evaluateReadiness(context, OverlayPermission.granted(context));
    }

    static ReadinessAudit evaluateReadiness(Context context, boolean overlayGranted) {
        ReadinessAudit audit = new ReadinessAudit();
        audit.overlayGranted = overlayGranted;
        audit.romLabel = RomProfile.getOsShortLabel(context);

        boolean a11y = GeminiPowerService.instance != null;
        boolean writeSecure = context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        boolean dozeIgnored = false;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            dozeIgnored = pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Throwable ignored) {
        }
        String assistantName = null;
        try {
            String component = Settings.Secure.getString(context.getContentResolver(), "voice_interaction_service");
            if (component == null || component.trim().isEmpty()) {
                component = Settings.Secure.getString(context.getContentResolver(), "assistant");
            }
            android.content.ComponentName parsed = component == null ? null
                    : android.content.ComponentName.unflattenFromString(component);
            if (parsed != null) {
                String pkg = parsed.getPackageName();
                if (pkg.equals(context.getPackageName())) assistantName = "KaiAssist";
                else if (pkg.equals("com.google.android.googlequicksearchbox")) assistantName = "Google / Gemini";
                else if (pkg.equals("com.openai.chatgpt")) assistantName = "ChatGPT";
                else if (pkg.equals("ai.perplexity.app.android")) assistantName = "Perplexity";
                else if (pkg.equals("com.yandex.searchapp") || pkg.equals("ru.yandex.searchplugin")
                        || pkg.equals("com.yandex.aliceapp") || pkg.equals("com.yandex.browser")) assistantName = "Алиса";
            }
        } catch (RuntimeException ignored) {
        }
        boolean shizukuOk = ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission();
        boolean notifOk = UpdateNotificationHelper.hasNotificationPermission(context);

        audit.items.add(new ReadinessItem("Служба жестов", a11y ? "Активна" : "Включите службу", a11y, 1));
        audit.items.add(new ReadinessItem("Системные права", writeSecure ? "Выданы" : "Нужна настройка", writeSecure, 2));
        audit.items.add(new ReadinessItem("Ассистент Android",
                assistantName != null ? assistantName : "Проверьте выбор", assistantName != null, 3));
        audit.items.add(new ReadinessItem("Работа в фоне", dozeIgnored ? "Разрешена" : "Ограничена", dozeIgnored, 4));
        audit.items.add(new ReadinessItem("Уведомления", notifOk ? "Разрешены" : "Выключены", notifOk, 6));
        audit.items.add(new ReadinessItem(OverlayPermission.TITLE,
                overlayGranted ? "Разрешено" : "Нет доступа", overlayGranted, 5));
        audit.items.add(new ReadinessItem("Shizuku", shizukuOk ? "Подключён" : "Нет связи", shizukuOk, 2));

        int passed = 0;
        for (ReadinessItem it : audit.items) {
            if (it.passed) passed++;
        }
        audit.passedCount = passed;
        audit.scorePercent = Math.round((passed * 100f) / audit.items.size());
        return audit;
    }
}
