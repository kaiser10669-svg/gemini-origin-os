package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Centralized ROM / OEM detection and system abstraction for Chinese Android forks:
 * - Vivo / iQOO OriginOS (Jovi, Vivo Wallet, Vivo VTouch, PEM/ABE, Vivo CIT)
 * - OPPO / OnePlus / Realme ColorOS (Breeno / XiaoBu, FinShell Wallet, Breeno Touch, Athena)
 */
public final class RomProfile {

    public enum Family {
        ORIGIN_OS,
        COLOR_OS,
        OTHER
    }

    private static volatile Family cachedFamily;

    private RomProfile() {
    }

    public static Family detectFamily(Context context) {
        if (cachedFamily != null) {
            return cachedFamily;
        }
        String oplusVer = getSystemProperty("ro.build.version.oplusrom");
        String oppoVer = getSystemProperty("ro.build.version.opporom");
        if (!oplusVer.isEmpty() || !oppoVer.isEmpty()) {
            cachedFamily = Family.COLOR_OS;
            return cachedFamily;
        }
        String vivoVer = getSystemProperty("ro.vivo.os.build.display.id");
        String vivoProd = getSystemProperty("ro.vivo.product.version");
        if (!vivoVer.isEmpty() || !vivoProd.isEmpty()) {
            cachedFamily = Family.ORIGIN_OS;
            return cachedFamily;
        }
        String brand = ((Build.MANUFACTURER != null ? Build.MANUFACTURER : "")
                + " " + (Build.BRAND != null ? Build.BRAND : "")).toLowerCase(Locale.US);
        if (brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme")) {
            cachedFamily = Family.COLOR_OS;
            return cachedFamily;
        }
        if (brand.contains("vivo") || brand.contains("iqoo") || brand.contains("bbk")) {
            cachedFamily = Family.ORIGIN_OS;
            return cachedFamily;
        }
        if (context != null) {
            if (isPackageInstalled(context, "com.heytap.speechassist")
                    || isPackageInstalled(context, "com.coloros.speechassist")
                    || isPackageInstalled(context, "com.oplus.battery")
                    || isPackageInstalled(context, "com.oplus.safecenter")) {
                cachedFamily = Family.COLOR_OS;
                return cachedFamily;
            }
            if (isPackageInstalled(context, "com.vivo.ai.copilot")
                    || isPackageInstalled(context, "com.vivo.pem")) {
                cachedFamily = Family.ORIGIN_OS;
                return cachedFamily;
            }
        }
        cachedFamily = Family.OTHER;
        return cachedFamily;
    }

    public static boolean isColorOs(Context context) {
        return detectFamily(context) == Family.COLOR_OS;
    }

    public static boolean isOriginOs(Context context) {
        return detectFamily(context) == Family.ORIGIN_OS;
    }

    public static String getAnalyticsRomTag(Context context) {
        Family f = detectFamily(context);
        if (f == Family.COLOR_OS) return "ColorOS";
        if (f == Family.ORIGIN_OS) return "OriginOS";
        return "Android";
    }

    /**
     * Resolves a human-readable ASCII device name + model code (e.g. "vivo X200 Pro (V2405A)")
     * for 4PDA diagnostics and anonymous compatibility statistics.
     */
    public static String getAnalyticsDeviceModel() {
        String[] props = new String[]{
                "ro.vivo.market.name",
                "ro.vendor.oplus.market.name",
                "ro.oplus.market.name",
                "ro.oppo.market.name",
                "ro.product.marketname",
                "ro.product.vendor.marketname",
                "ro.config.marketing_name"
        };
        String market = "";
        for (String key : props) {
            String raw = sanitizeAscii(getSystemProperty(key));
            if (raw.length() >= 3) {
                market = raw;
                break;
            }
        }
        String brand = sanitizeAscii(Build.BRAND != null ? Build.BRAND : "");
        String manufacturer = sanitizeAscii(Build.MANUFACTURER != null ? Build.MANUFACTURER : "");
        String model = sanitizeAscii(Build.MODEL != null ? Build.MODEL : "");
        String baseBrand = !brand.isEmpty() ? brand : manufacturer;

        String result;
        if (!market.isEmpty()) {
            if (!model.isEmpty() && !market.toLowerCase(Locale.US).contains(model.toLowerCase(Locale.US))) {
                result = market + " (" + model + ")";
            } else {
                result = market;
            }
        } else if (!baseBrand.isEmpty() && !model.isEmpty()) {
            if (model.toLowerCase(Locale.US).startsWith(baseBrand.toLowerCase(Locale.US))) {
                result = model;
            } else {
                result = baseBrand + " " + model;
            }
        } else if (!model.isEmpty()) {
            result = model;
        } else {
            result = "Android";
        }
        return result.length() > 64 ? result.substring(0, 64).trim() : result;
    }

    public static String sanitizeAscii(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        boolean prevSpace = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '\r' && c != '\n' && c != '|') {
                if (c == ' ') {
                    if (!prevSpace && sb.length() > 0) {
                        sb.append(' ');
                        prevSpace = true;
                    }
                } else {
                    sb.append(c);
                    prevSpace = false;
                }
            }
        }
        return sb.toString().trim();
    }

    public static String getOsShortLabel(Context context) {
        Family f = detectFamily(context);
        if (f == Family.COLOR_OS) {
            String brand = ((Build.BRAND != null ? Build.BRAND : "")
                    + " " + (Build.MANUFACTURER != null ? Build.MANUFACTURER : "")).toLowerCase(Locale.US);
            return brand.contains("realme") ? "Realme UI" : "ColorOS";
        }
        if (f == Family.ORIGIN_OS) {
            return "OriginOS";
        }
        return "Android";
    }

    public static String getOsDisplayVersion(Context context) {
        if (isColorOs(context)) {
            String oplus = getSystemProperty("ro.build.version.oplusrom");
            if (!oplus.isEmpty()) return "ColorOS " + oplus;
            String oppo = getSystemProperty("ro.build.version.opporom");
            if (!oppo.isEmpty()) return "ColorOS " + oppo;
        }
        String vivoOs = getSystemProperty("ro.vivo.os.build.display.id");
        if (!vivoOs.isEmpty()) return vivoOs;
        String vivoProd = getSystemProperty("ro.vivo.product.version");
        if (!vivoProd.isEmpty()) return vivoProd;
        return Build.DISPLAY != null && !Build.DISPLAY.isEmpty()
                ? Build.DISPLAY
                : ("Android " + Build.VERSION.RELEASE);
    }

    public static String getVoiceAssistantName(Context context) {
        return isColorOs(context) ? "Breeno (XiaoBu)" : "Jovi";
    }

    public static String getTouchAssistantName(Context context) {
        return isColorOs(context) ? "Breeno Touch" : "Vivo VTouch";
    }

    public static String getWalletName(Context context) {
        return isColorOs(context) ? "Кошелёк ColorOS (HeyTap / FinShell)" : "Vivo Wallet";
    }

    public static boolean isNativeAssistantPackage(String pkg) {
        if (pkg == null) return false;
        return "com.vivo.ai.copilot".equals(pkg)
                || "com.vivo.agent".equals(pkg)
                || "com.vivo.ai.base.copilot".equals(pkg)
                || "com.vivo.ai.gptagent".equals(pkg)
                || "com.vivo.ai.copilot.shortcut.component".equals(pkg)
                || "com.heytap.speechassist".equals(pkg)
                || "com.coloros.speechassist".equals(pkg)
                || "com.oplus.speechassist".equals(pkg)
                || "com.coloros.voiceassist".equals(pkg)
                || "com.heytap.speechassist.shortcut".equals(pkg)
                || "com.oplus.aiassistant".equals(pkg)
                || "com.oplus.ai.assistant".equals(pkg)
                || "com.oplus.breeno".equals(pkg)
                || "com.heytap.breeno".equals(pkg)
                || "com.coloros.breeno".equals(pkg)
                || "com.oplus.xiaobu".equals(pkg)
                || "com.oplus.superagent".equals(pkg);
    }

    public static boolean isNativeWalletPackage(String pkg) {
        if (pkg == null) return false;
        return "com.vivo.wallet".equals(pkg)
                || (pkg.startsWith("com.vivo.wallet.") && !pkg.contains("appwidget"))
                || "com.vivo.quickpay".equals(pkg)
                || "com.vivo.pay".equals(pkg)
                || pkg.startsWith("com.vivo.pay.")
                // ColorOS / OPPO / OnePlus / Realme native wallets & NFC system card package (2x Power)
                || "com.heytap.tas".equals(pkg)
                || "com.oplus.tas".equals(pkg)
                || "com.coloros.tas".equals(pkg)
                || "com.oplus.accesscard".equals(pkg)
                || "cn.oneplus.wallet".equals(pkg)
                || "com.nearme.wallet".equals(pkg)
                || pkg.startsWith("com.nearme.wallet.")
                || "com.finshell.wallet".equals(pkg)
                || pkg.startsWith("com.finshell.wallet.")
                || "com.coloros.wallet".equals(pkg)
                || "com.oplus.wallet".equals(pkg)
                || "com.heytap.wallet".equals(pkg)
                || "com.oppo.wallet".equals(pkg)
                || "com.heytap.pay".equals(pkg)
                || "com.oplus.pay".equals(pkg)
                || "com.coloros.pay".equals(pkg)
                || "com.oppo.pay".equals(pkg);
    }

    public static boolean isScreenTouchPackage(String pkg) {
        if (pkg == null) return false;
        return "com.vivo.vtouch".equals(pkg)
                || "com.coloros.directui".equals(pkg)
                || "com.oplus.directui".equals(pkg)
                || "com.heytap.directui".equals(pkg)
                || "com.coloros.screenrecognition".equals(pkg)
                || "com.oplus.screenrecognition".equals(pkg)
                || "com.coloros.colordirectservice".equals(pkg)
                || "com.oplus.colordirectservice".equals(pkg)
                || "com.oplus.directservice".equals(pkg);
    }

    public static boolean isCameraPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.android.camera".equals(p)
                || "com.android.camera2".equals(p)
                || "com.vivo.alphacamera".equals(p)
                || "com.vivo.camera".equals(p)
                || "com.iqoo.camera".equals(p)
                || "com.vivo.camerascan".equals(p)
                || "com.vivo.scanner".equals(p)
                || "com.oplus.camera".equals(p)
                || "com.oppo.camera".equals(p)
                || "com.oneplus.camera".equals(p)
                || p.contains(".camera");
    }

    /** Opens native voice wakeup / Breeno / Jovi settings with safe cross-OEM fallbacks. */
    public static boolean openVoiceWakeupSettings(Context context) {
        if (isColorOs(context)) {
            String[][] colorOsComps = new String[][]{
                    {"com.heytap.speechassist", "com.heytap.speechassist.setting.VoiceWakeUpActivity"},
                    {"com.heytap.speechassist", "com.heytap.speechassist.main.SpeechAssistMainActivity"},
                    {"com.coloros.speechassist", "com.coloros.speechassist.setting.VoiceWakeUpActivity"},
                    {"com.oplus.speechassist", "com.oplus.speechassist.setting.VoiceWakeUpActivity"}
            };
            if (tryLaunchComponentChain(context, colorOsComps)) return true;
            if (tryLaunchApp(context, "com.heytap.speechassist")) return true;
            if (tryLaunchApp(context, "com.coloros.speechassist")) return true;
            if (tryLaunchApp(context, "com.oplus.speechassist")) return true;
            if (tryStartAction(context, Settings.ACTION_VOICE_INPUT_SETTINGS)) return true;
            return tryStartAction(context, Settings.ACTION_SETTINGS);
        }

        String[][] vivoComps = new String[][]{
                {"com.vivo.voicewakeup", "com.vivo.voicewakeup.activities.WakeupSettingsActivity"},
                {"com.vivo.ai.copilot", "com.vivo.ai.copilot.setting.SettingsActivity"}
        };
        if (tryLaunchComponentChain(context, vivoComps)) return true;
        if (tryLaunchApp(context, "com.vivo.voicewakeup")) return true;
        if (tryLaunchApp(context, "com.vivo.ai.copilot")) return true;
        if (tryStartAction(context, Settings.ACTION_VOICE_INPUT_SETTINGS)) return true;
        return tryStartAction(context, Settings.ACTION_SETTINGS);
    }

    /** Opens OEM power button / quick launch shortcut settings. */
    public static boolean openPowerKeySettings(Context context) {
        if (isColorOs(context)) {
            String[][] comps = new String[][]{
                    {"com.android.settings", "com.android.settings.Settings$PowerAndButtonSettingsActivity"},
                    {"com.android.settings", "com.android.settings.Settings$ShortcutSettingsActivity"},
                    {"com.oplus.gesture", "com.oplus.gesture.GestureMainActivity"},
                    {"com.coloros.gesture", "com.coloros.gesture.GestureMainActivity"}
            };
            if (tryLaunchComponentChain(context, comps)) return true;
            return tryStartAction(context, Settings.ACTION_SETTINGS);
        }
        String[][] vivoComps = new String[][]{
                {"com.vivo.wallet", "com.vivo.pay.swing.activity.ShortCutSettingActivity"}
        };
        if (tryLaunchComponentChain(context, vivoComps)) return true;
        return tryStartAction(context, Settings.ACTION_SETTINGS);
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        try {
            android.os.PowerManager pm = (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean requestIgnoreBatteryOptimizations(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isIgnoringBatteryOptimizations(context)) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + context.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                return true;
            } catch (Throwable ignored) {
            }
        }
        openBackgroundPermissions(context, context.getPackageName());
        return true;
    }

    public static void openBackgroundPermissions(Context context, String packageName) {
        if (isColorOs(context)) {
            // ColorOS / OPPO / OnePlus / Realme: Auto-launch (StartupAppListActivity) & Battery unrestricted
            String[][] colorOsBg = new String[][]{
                    {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                    {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                    {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                    {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                    {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                    {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"}
            };
            if (tryLaunchComponentChain(context, colorOsBg)) {
                return;
            }
        }
        if (isOriginOs(context)) {
            try {
                Intent i = new Intent();
                i.setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                return;
            } catch (Throwable ignored) {
            }
            try {
                Intent intent = new Intent("com.vivo.permissionmanager.action.SOFT_PERMISSION_DETAIL");
                intent.setPackage("com.vivo.permissionmanager");
                intent.putExtra("packagename", packageName);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return;
            } catch (Throwable ignored) {
            }
        }
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    public static String getSystemProperty(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, "");
            return val != null ? val.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isPackageInstalled(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryLaunchApp(Context context, String pkg) {
        try {
            Intent i = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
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
}
