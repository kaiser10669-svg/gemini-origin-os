package com.kaiserdev.geminitrigger.drivers;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java immutable snapshot of device & ROM identity used by OemDriverRegistry
 * and ProfileMerger. Can be built from live Android runtime OR synthetic JVM test fixtures.
 */
public final class DeviceFingerprint {

    private static final String[] PROBE_PACKAGES = new String[]{
            "com.vivo.ai.copilot",
            "com.vivo.pem",
            "com.iqoo.secure",
            "com.iqoo.ultragamemode",
            "com.iqoo.powersaving",
            "com.heytap.speechassist",
            "com.coloros.speechassist",
            "com.oplus.speechassist",
            "com.oplus.battery",
            "com.oplus.safecenter",
            "com.oplus.mindspace",
            "com.heytap.tas",
            "com.finshell.wallet"
    };

    public final String manufacturer;
    public final String brand;
    public final String model;
    public final String marketName;
    public final int sdkInt;
    public final String region; // "CN" or "GLOBAL"
    public final String vivoOsVersion;
    public final String vivoDisplayId;
    public final String vivoProductVersion;
    public final String vivoOverseas;
    public final String oplusRomVersion;
    public final String oppoRomVersion;
    public final String oplusThemeVersion;
    public final String miuiVersion;
    public final String googleAppVersion;
    public final Set<String> installedPackages;

    public DeviceFingerprint(
            String manufacturer,
            String brand,
            String model,
            int sdkInt,
            String region,
            String vivoOsVersion,
            String vivoDisplayId,
            String vivoProductVersion,
            String vivoOverseas,
            String oplusRomVersion,
            String oppoRomVersion,
            String miuiVersion,
            String googleAppVersion,
            Set<String> installedPackages
    ) {
        this(manufacturer, brand, model, sdkInt, region,
                vivoOsVersion, vivoDisplayId, vivoProductVersion, vivoOverseas,
                oplusRomVersion, oppoRomVersion, "", miuiVersion, googleAppVersion, installedPackages);
    }

    public DeviceFingerprint(
            String manufacturer,
            String brand,
            String model,
            int sdkInt,
            String region,
            String vivoOsVersion,
            String vivoDisplayId,
            String vivoProductVersion,
            String vivoOverseas,
            String oplusRomVersion,
            String oppoRomVersion,
            String oplusThemeVersion,
            String miuiVersion,
            String googleAppVersion,
            Set<String> installedPackages
    ) {
        this(manufacturer, brand, model, "", sdkInt, region,
                vivoOsVersion, vivoDisplayId, vivoProductVersion, vivoOverseas,
                oplusRomVersion, oppoRomVersion, oplusThemeVersion, miuiVersion,
                googleAppVersion, installedPackages);
    }

    public DeviceFingerprint(
            String manufacturer,
            String brand,
            String model,
            String marketName,
            int sdkInt,
            String region,
            String vivoOsVersion,
            String vivoDisplayId,
            String vivoProductVersion,
            String vivoOverseas,
            String oplusRomVersion,
            String oppoRomVersion,
            String oplusThemeVersion,
            String miuiVersion,
            String googleAppVersion,
            Set<String> installedPackages
    ) {
        this.manufacturer = safe(manufacturer);
        this.brand = safe(brand);
        this.model = safe(model);
        this.marketName = safe(marketName);
        this.sdkInt = sdkInt;
        this.region = normalizeRegion(region, vivoOverseas);
        this.vivoOsVersion = safe(vivoOsVersion);
        this.vivoDisplayId = safe(vivoDisplayId);
        this.vivoProductVersion = safe(vivoProductVersion);
        this.vivoOverseas = safe(vivoOverseas);
        this.oplusRomVersion = safe(oplusRomVersion);
        this.oppoRomVersion = safe(oppoRomVersion);
        this.oplusThemeVersion = safe(oplusThemeVersion);
        this.miuiVersion = safe(miuiVersion);
        this.googleAppVersion = safe(googleAppVersion);
        if (installedPackages == null || installedPackages.isEmpty()) {
            this.installedPackages = Collections.emptySet();
        } else {
            this.installedPackages = Collections.unmodifiableSet(new HashSet<String>(installedPackages));
        }
    }

    public boolean hasPackage(String pkg) {
        return pkg != null && installedPackages.contains(pkg);
    }

    public String getBrandLower() {
        return brand.toLowerCase(Locale.US);
    }

    public String getManufacturerLower() {
        return manufacturer.toLowerCase(Locale.US);
    }

    public String getModelLower() {
        return model.toLowerCase(Locale.US);
    }

    public String getMarketNameLower() {
        return marketName.toLowerCase(Locale.US);
    }

    /**
     * Ultra-fast zero-IPC snapshot safe for Main Thread (Build.* + SystemProperties ONLY,
     * zero PackageManager binder calls).
     */
    public static DeviceFingerprint fromAndroidFast(Context context) {
        String mfg = safe(Build.MANUFACTURER);
        String br = safe(Build.BRAND);
        String mod = safe(Build.MODEL);
        int sdk = Build.VERSION.SDK_INT;

        String market = getSysProp("ro.vivo.market.name");
        if (market.isEmpty()) market = getSysProp("ro.vendor.oplus.market.name");
        if (market.isEmpty()) market = getSysProp("ro.oplus.market.name");
        if (market.isEmpty()) market = getSysProp("ro.oppo.market.name");

        String vivoOs = getSysProp("ro.vivo.os.version");
        String vivoDisp = getSysProp("ro.vivo.os.build.display.id");
        String vivoProd = getSysProp("ro.vivo.product.version");
        String vivoOver = getSysProp("ro.vivo.product.overseas");
        String oplusRom = getSysProp("ro.build.version.oplusrom");
        String oppoRom = getSysProp("ro.build.version.opporom");
        String oplusTheme = getSysProp("ro.oplus.theme.version");
        String miuiVer = getSysProp("ro.miui.ui.version.name");

        String regionProp = getSysProp("ro.oplus.regionmark");
        if (regionProp.isEmpty()) regionProp = getSysProp("ro.oppo.regionmark");
        if (regionProp.isEmpty()) regionProp = getSysProp("ro.vendor.oplus.regionmark");
        if (regionProp.isEmpty()) regionProp = getSysProp("ro.vivo.product.region");
        if (regionProp.isEmpty()) regionProp = getSysProp("ro.product.locale.region");

        return new DeviceFingerprint(
                mfg, br, mod, market, sdk, regionProp,
                vivoOs, vivoDisp, vivoProd, vivoOver,
                oplusRom, oppoRom, oplusTheme, miuiVer, "", Collections.<String>emptySet()
        );
    }

    /** Full snapshot including PackageManager OEM probe and Google App version (call off Main Thread). */
    public static DeviceFingerprint fromAndroidFull(Context context) {
        DeviceFingerprint base = fromAndroidFast(context);
        Set<String> installed = new HashSet<String>();
        String gsaVer = "";
        if (context != null) {
            try {
                PackageManager pm = context.getPackageManager();
                if (pm != null) {
                    for (int i = 0; i < PROBE_PACKAGES.length; i++) {
                        try {
                            pm.getPackageInfo(PROBE_PACKAGES[i], 0);
                            installed.add(PROBE_PACKAGES[i]);
                        } catch (Throwable ignored) {
                        }
                    }
                    try {
                        PackageInfo gsa = pm.getPackageInfo("com.google.android.googlequicksearchbox", 0);
                        if (gsa != null && gsa.versionName != null) {
                            gsaVer = gsa.versionName.trim();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return new DeviceFingerprint(
                base.manufacturer, base.brand, base.model, base.marketName, base.sdkInt, base.region,
                base.vivoOsVersion, base.vivoDisplayId, base.vivoProductVersion, base.vivoOverseas,
                base.oplusRomVersion, base.oppoRomVersion, base.oplusThemeVersion, base.miuiVersion,
                gsaVer, installed
        );
    }

    public static DeviceFingerprint fromAndroid(Context context) {
        return fromAndroidFull(context);
    }

    public static String getSysProp(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, "");
            return val != null ? val.toString().trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String normalizeRegion(String rawRegion, String vivoOverseas) {
        if ("yes".equalsIgnoreCase(vivoOverseas) || "true".equalsIgnoreCase(vivoOverseas) || "1".equals(vivoOverseas)) {
            return "GLOBAL";
        }
        if ("no".equalsIgnoreCase(vivoOverseas) || "false".equalsIgnoreCase(vivoOverseas) || "0".equals(vivoOverseas)) {
            return "CN";
        }
        String r = safe(rawRegion).toUpperCase(Locale.US);
        if ("CN".equals(r) || "PRC".equals(r) || "CHINA".equals(r)) {
            return "CN";
        }
        if (!r.isEmpty()) {
            return "GLOBAL";
        }
        return "CN";
    }

    private static String safe(String s) {
        return s != null ? s.trim() : "";
    }
}
