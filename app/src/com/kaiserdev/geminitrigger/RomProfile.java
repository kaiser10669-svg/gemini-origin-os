package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.kaiserdev.geminitrigger.drivers.DeviceFingerprint;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Locale;

/**
 * Thin backward-compatible facade delegating all OEM / ROM detection, package matching,
 * and system settings navigation to the active isolated OemInterceptionDriver in OemDriverRegistry.
 */
public final class RomProfile {

    public enum Family {
        ORIGIN_OS,
        COLOR_OS,
        OTHER
    }

    private RomProfile() {
    }

    public static Family detectFamily(Context context) {
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(context);
        String tag = drv.getAnalyticsRomTag();
        if ("ColorOS".equals(tag)) return Family.COLOR_OS;
        if ("OriginOS".equals(tag)) return Family.ORIGIN_OS;
        return Family.OTHER;
    }

    public static boolean isColorOs(Context context) {
        return detectFamily(context) == Family.COLOR_OS;
    }

    public static boolean isOriginOs(Context context) {
        return detectFamily(context) == Family.ORIGIN_OS;
    }

    public static String getAnalyticsRomTag(Context context) {
        return OemDriverRegistry.getActiveDriver(context).getAnalyticsRomTag();
    }

    /**
     * Resolves a human-readable ASCII device name + model code (e.g. "vivo X300 Ultra (V2515A)")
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
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(context);
        DeviceFingerprint fp = OemDriverRegistry.getFingerprint(context);
        return drv.getDisplayRomName(fp);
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
        return OemDriverRegistry.getActiveDriver(context).getNativeAssistantName();
    }

    public static String getTouchAssistantName(Context context) {
        return OemDriverRegistry.getActiveDriver(context).getTouchAssistantName();
    }

    public static String getWalletName(Context context) {
        return OemDriverRegistry.getActiveDriver(context).getWalletName();
    }

    public static boolean isNativeAssistantPackage(String pkg) {
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(null);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(null);
        return drv.isNativeAssistantPackage(pkg, cfg);
    }

    public static boolean isNativeWalletPackage(String pkg) {
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(null);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(null);
        return drv.isNativeWalletPackage(pkg, cfg);
    }

    public static boolean isScreenTouchPackage(String pkg) {
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(null);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(null);
        return drv.isScreenTouchPackage(pkg, cfg);
    }

    public static boolean isCameraPackage(String pkg) {
        return OemDriverRegistry.getActiveDriver(null).isCameraPackage(pkg);
    }

    public static boolean openVoiceWakeupSettings(Context context) {
        return OemDriverRegistry.getActiveDriver(context).openVoiceWakeupSettings(context);
    }

    public static boolean openPowerKeySettings(Context context) {
        return OemDriverRegistry.getActiveDriver(context).openPowerKeySettings(context);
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
        OemDriverRegistry.getActiveDriver(context).openBackgroundPermissions(context, packageName);
    }

    public static String getSystemProperty(String key) {
        return DeviceFingerprint.getSysProp(key);
    }

    public static boolean isPackageInstalled(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
