package com.kaiserdev.geminitrigger.drivers;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Clean, safe fallback driver for standard Android / Pixel / Samsung / Motorola /
 * HyperOS (until a dedicated driver is registered).
 * Zero Chinese OEM hacks, zero false triggers; relies strictly on standard Android APIs.
 */
public final class GenericAndroidDriver implements OemInterceptionDriver {

    private static final BatteryAntiSleepSpec SPEC = new BatteryAntiSleepSpec(
            "Doze",
            "Отключите оптимизацию батареи Android (Не ограничивать)",
            new String[0][0],
            new String[0][0],
            "",
            "",
            new String[0]
    );

    @Override
    public String getDriverId() {
        return DRIVER_GENERIC;
    }

    @Override
    public String getDisplayRomName(DeviceFingerprint fp) {
        return "Android";
    }

    @Override
    public String getCompactDriverBadge(DeviceFingerprint fp) {
        if (fp != null && !fp.brand.isEmpty()) {
            String b = fp.brand.substring(0, 1).toUpperCase(Locale.US)
                    + (fp.brand.length() > 1 ? fp.brand.substring(1).toLowerCase(Locale.US) : "");
            return b + " · Android";
        }
        return "Android · Generic";
    }

    @Override
    public String getAnalyticsRomTag() {
        return "Android";
    }

    @Override
    public String getNativeAssistantName() {
        return "Ассистент";
    }

    @Override
    public String getTouchAssistantName() {
        return "Экранный поиск";
    }

    @Override
    public String getWalletName() {
        return "Кошелёк";
    }

    @Override
    public Set<String> getWatchedPackages(EffectiveDriverConfig cfg) {
        Set<String> set = new LinkedHashSet<String>();
        set.add("com.google.android.googlequicksearchbox");
        set.add("com.kaiserdev.geminitrigger");
        if (cfg != null) {
            set.addAll(cfg.nativeAssistantPackages);
            set.addAll(cfg.walletPackages);
            set.addAll(cfg.screenTouchPackages);
            set.addAll(cfg.watchedPackagesAdd);
            set.removeAll(cfg.watchedPackagesExclude);
        }
        return Collections.unmodifiableSet(set);
    }

    @Override
    public boolean isNativeAssistantPackage(String pkg, EffectiveDriverConfig cfg) {
        return pkg != null && cfg != null && cfg.nativeAssistantPackages.contains(pkg);
    }

    @Override
    public boolean isNativeWalletPackage(String pkg, EffectiveDriverConfig cfg) {
        return pkg != null && cfg != null && cfg.walletPackages.contains(pkg);
    }

    @Override
    public boolean isScreenTouchPackage(String pkg, EffectiveDriverConfig cfg) {
        return pkg != null && cfg != null && cfg.screenTouchPackages.contains(pkg);
    }

    @Override
    public boolean isCameraPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.android.camera".equals(p)
                || "com.android.camera2".equals(p)
                || "com.google.android.GoogleCamera".equalsIgnoreCase(pkg)
                || "com.sec.android.app.camera".equals(p)
                || p.contains(".camera");
    }

    @Override
    public boolean isLauncherPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.google.android.apps.nexuslauncher".equals(p)
                || "com.sec.android.app.launcher".equals(p)
                || "com.miui.home".equals(p)
                || "com.huawei.android.launcher".equals(p)
                || "com.android.launcher3".equals(p)
                || p.contains("launcher");
    }

    @Override
    public boolean isRecentsPackage(String pkg) {
        return pkg != null && pkg.toLowerCase(Locale.US).contains("recents");
    }

    @Override
    public boolean isSystemOrOverlayPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return true;
        return "com.android.systemui".equals(pkg)
                || "com.kaiserdev.geminitrigger".equals(pkg)
                || isNativeAssistantPackage(pkg, cfg)
                || isNativeWalletPackage(pkg, cfg);
    }

    @Override
    public boolean isNonReturnableSystemPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.US);
        return "com.android.systemui".equals(p)
                || p.contains("fingerprint")
                || p.contains("biometric")
                || p.contains("inputmethod")
                || p.contains("gboard")
                || p.contains("swiftkey")
                || isNativeAssistantPackage(pkg, cfg)
                || isNativeWalletPackage(pkg, cfg);
    }

    @Override
    public String normalizeWalletMatcher(String pkg) {
        return pkg != null ? pkg : "";
    }

    @Override
    public EventClassification classifyEvent(String pkg, String cls, int eventType,
                                             boolean cameraActive, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return EventClassification.NONE;
        String safeCls = cls != null ? cls : "";
        if (isNativeAssistantPackage(pkg, cfg) && (cfg == null || !cfg.killSwitchAssistantIntercept)) {
            return new EventClassification(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY, pkg, pkg, safeCls, "profile_assistant");
        }
        if (isNativeWalletPackage(pkg, cfg) && (cfg == null || !cfg.killSwitchDoublePower)) {
            return new EventClassification(EventClassification.Kind.WALLET_OVERLAY, pkg, pkg, safeCls, "profile_wallet");
        }
        if (isCameraPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.CAMERA, pkg, pkg, safeCls, "camera");
        }
        if (isLauncherPackage(pkg) || isRecentsPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.LAUNCHER_OR_RECENTS, pkg, pkg, safeCls, "launcher");
        }
        return EventClassification.NONE;
    }

    @Override
    public long getNativeAssistantSettleMs(EffectiveDriverConfig cfg) {
        return cfg != null ? cfg.assistantSettleMs : 40L;
    }

    @Override
    public WalletDismissPolicy getWalletDismissPolicy(int speedPref, boolean isCtsAction, EffectiveDriverConfig cfg) {
        return new WalletDismissPolicy(
                false, 18L, 30L, 180L, 2,
                300L, 200L, isCtsAction ? 140L : 25L, 0L,
                false, false
        );
    }

    @Override
    public void restoreVoiceInteractionAndPowerSettings(Context ctx, boolean includeSystemSettings) {
        if (ctx == null) return;
        ContentResolver cr = ctx.getContentResolver();
        if (com.kaiserdev.geminitrigger.RestoreScope.google(ctx)) OemSettingsHelper.restoreBaseGoogleVis(cr);
        if (!com.kaiserdev.geminitrigger.RestoreScope.power(ctx)) return;
        OemSettingsHelper.putGlobalInt(cr, "power_button_long_press", 5);
    }

    @Override
    public void pausePowerKeySettings(Context ctx) {
        // Generic Android does not mutate proprietary OEM keys on pause
    }

    @Override
    public String buildShizukuPowerKeyCommands() {
        return "settings put global power_button_long_press 5";
    }

    @Override
    public String readPowerButtonSettingsSummary(Context ctx) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            String pblp = Settings.Global.getString(cr, "power_button_long_press");
            String vis = Settings.Secure.getString(cr, "voice_interaction_service");
            String visShort = (vis != null && vis.contains("GsaVoiceInteractionService")) ? "GoogleVIS" : String.valueOf(vis);
            return "pblp=" + pblp + ", vis=" + visShort;
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    @Override
    public String[] getWalletPackagesToUnfreeze() {
        return new String[0];
    }

    @Override
    public BatteryAntiSleepSpec getBatteryAndAntiSleepSpec() {
        return SPEC;
    }

    @Override
    public OemDriverCapabilities getCapabilities(EffectiveDriverConfig cfg) {
        return new OemDriverCapabilities(false, false, false, false, false, false, false, false);
    }

    @Override
    public boolean isKeepAliveShieldDefaultOn() {
        return false;
    }

    @Override
    public boolean openVoiceWakeupSettings(Context ctx) {
        if (OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_VOICE_INPUT_SETTINGS)) return true;
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public boolean openPowerKeySettings(Context ctx) {
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public void openBackgroundPermissions(Context ctx, String packageName) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public EffectiveDriverConfig.DriverDefaults getDefaultProfileSection() {
        return new EffectiveDriverConfig.DriverDefaults(
                Collections.<String>emptySet(),
                Collections.<String>emptyList(),
                Collections.<String>emptySet(),
                Collections.<String>emptyList(),
                Collections.<String>emptySet(),
                Collections.<String>emptyList(),
                40L, 18L, 30L, 180L, 2, 300L, 140L, 90L, 260L, false, false
        );
    }
}
