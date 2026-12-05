package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OriginOS Pro Lab Engine for Chinese Vivo / iQOO smartphones (no Root required):
 *  1) Push & Doze Booster — liberates installed messengers, mail & banking apps from
 *     aggressive Vivo PEM sleep via Shizuku (deviceidle whitelist + RUN_IN_BACKGROUND + active bucket).
 *  2) System-wide Private DNS AdBlocker — 1-tap AdGuard / Comss / Cloudflare / Auto via WRITE_SECURE_SETTINGS.
 *  3) Smoothness Tuner — Animation scale (0.5x / 0.75x / 1.0x) & 120Hz priority toggle.
 *  4) Hardware Flashlight toggle (Camera2 Torch API) for Back Tap / Bottom Pill triggers.
 */
public final class OriginOsTweaksEngine {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // Private DNS Presets
    public static final int DNS_AUTO = 0;
    public static final int DNS_ADGUARD = 1;
    public static final int DNS_COMSS = 2;
    public static final int DNS_CLOUDFLARE = 3;

    public static final String HOST_ADGUARD = "dns.adguard-dns.com";
    public static final String HOST_COMSS = "dns.comss.one";
    public static final String HOST_CLOUDFLARE = "one.one.one.one";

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
        PUSH_CANDIDATES.put("com.kaiserdev.geminitrigger", "Gemini by kaiser");
    }

    public static final class InstalledPushApp {
        public final String packageName;
        public final String label;

        public InstalledPushApp(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    public interface PushBoostCallback {
        void onProgress(String msg);
        void onComplete(boolean ok, int boostedCount, String summary);
    }

    private static volatile boolean torchActive = false;

    private OriginOsTweaksEngine() {
    }

    // ==================== 1. PUSH & DOZE BOOSTER ====================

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
        return list;
    }

    public static void boostPushNotifications(final List<InstalledPushApp> apps, final PushBoostCallback cb) {
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                    postPushComplete(cb, false, 0, "Для снятия ограничений Vivo PEM нужен активный Shizuku.");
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

    // ==================== 2. PRIVATE DNS ADBLOCKER ====================

    public static int getCurrentPrivateDnsPreset(Context context) {
        try {
            String mode = Settings.Global.getString(context.getContentResolver(), "private_dns_mode");
            String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
            if ("hostname".equals(mode) && host != null) {
                String h = host.trim().toLowerCase(Locale.US);
                if (h.contains("adguard")) return DNS_ADGUARD;
                if (h.contains("comss")) return DNS_COMSS;
                if (h.contains("one.one.one.one") || h.contains("cloudflare")) return DNS_CLOUDFLARE;
            }
        } catch (Throwable ignored) {
        }
        return DNS_AUTO;
    }

    public static String getCurrentPrivateDnsLabel(Context context) {
        int p = getCurrentPrivateDnsPreset(context);
        if (p == DNS_ADGUARD) return "AdGuard DNS (без рекламы)";
        if (p == DNS_COMSS) return "Comss DNS";
        if (p == DNS_CLOUDFLARE) return "Cloudflare 1.1.1.1";
        try {
            String mode = Settings.Global.getString(context.getContentResolver(), "private_dns_mode");
            String host = Settings.Global.getString(context.getContentResolver(), "private_dns_specifier");
            if ("hostname".equals(mode) && host != null && !host.trim().isEmpty()) {
                return host.trim();
            }
        } catch (Throwable ignored) {
        }
        return "Авто (стандартный)";
    }

    public static boolean applyPrivateDnsPreset(Context context, int preset) {
        final String mode;
        final String host;
        if (preset == DNS_ADGUARD) {
            mode = "hostname";
            host = HOST_ADGUARD;
        } else if (preset == DNS_COMSS) {
            mode = "hostname";
            host = HOST_COMSS;
        } else if (preset == DNS_CLOUDFLARE) {
            mode = "hostname";
            host = HOST_CLOUDFLARE;
        } else {
            mode = "opportunistic";
            host = null;
        }

        // Fast path: direct WRITE_SECURE_SETTINGS (works without Shizuku!)
        try {
            if (context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    == PackageManager.PERMISSION_GRANTED) {
                Settings.Global.putString(context.getContentResolver(), "private_dns_mode", mode);
                if (host != null) {
                    Settings.Global.putString(context.getContentResolver(), "private_dns_specifier", host);
                }
                return true;
            }
        } catch (Throwable ignored) {
        }

        // Fallback: Shizuku shell
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            EXECUTOR.execute(new Runnable() {
                @Override
                public void run() {
                    if (host != null) {
                        ShizukuHelper.exec("settings put global private_dns_specifier " + host
                                + " && settings put global private_dns_mode hostname");
                    } else {
                        ShizukuHelper.exec("settings put global private_dns_mode opportunistic");
                    }
                }
            });
            return true;
        }
        return false;
    }

    // ==================== 3. ANIMATION SCALE & 120HZ SMOOTHNESS ====================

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

    // ==================== 4. HARDWARE FLASHLIGHT TOGGLE ====================

    public static boolean toggleFlashlight(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) {
                return false;
            }
            String targetId = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    targetId = id;
                    break;
                }
            }
            if (targetId == null) {
                return false;
            }
            boolean next = !torchActive;
            cm.setTorchMode(targetId, next);
            torchActive = next;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
