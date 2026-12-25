package com.kaiserdev.geminitrigger.drivers;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Completely isolated ColorOS / Oplus ecosystem driver (December 2026):
 *  - OPPO (Find X10 / X10 Pro Max / Find X9 Ultra / Find N6 / Reno16)
 *  - OnePlus (OnePlus 16 / 15 / 15T — ColorOS 17 & OxygenOS 16/17 transition)
 *  - Realme (GT 8 Pro / GT 8 / GT 7 Pro — unified ColorOS 17)
 *
 * Contains ZERO Vivo / Jovi / PEM references.
 * Encapsulates Breeno / AI Mind Space / AI Mind Pilot 3 interception,
 * Snap Key (OPPO) & Plus Key (OnePlus) conflict guards, 5x-faster frame-0
 * NfcConsumeActivity/FinShell dismissal, and CTS Back-reopen immunity.
 */
public final class ColorOsOplusDriver implements OemInterceptionDriver {

    public enum SubProfile {
        OPPO,
        ONEPLUS,
        REALME
    }

    private static final Set<String> DEFAULT_ASSISTANT_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.heytap.speechassist",
            "com.coloros.speechassist",
            "com.oplus.speechassist",
            "com.coloros.voiceassist",
            "com.heytap.speechassist.shortcut",
            "com.oplus.aiassistant",
            "com.oplus.ai.assistant",
            "com.oplus.breeno",
            "com.heytap.breeno",
            "com.coloros.breeno",
            "com.oplus.xiaobu",
            "com.oplus.superagent",
            "com.oplus.mindspace"
    )));

    private static final List<String> DEFAULT_ASSISTANT_SETTINGS_HINTS = Collections.unmodifiableList(Arrays.asList(
            "setting",
            "preference",
            "voicewakeupactivity",
            "localmodel",
            "offlinemodel",
            "modeldownload",
            "chatactivity"
    ));

    private static final Set<String> DEFAULT_WALLET_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.heytap.tas",
            "com.oplus.tas",
            "com.coloros.tas",
            "com.oplus.accesscard",
            "cn.oneplus.wallet",
            "com.nearme.wallet",
            "com.finshell.wallet",
            "com.coloros.wallet",
            "com.oplus.wallet",
            "com.heytap.wallet",
            "com.oppo.wallet",
            "com.heytap.pay",
            "com.oplus.pay",
            "com.coloros.pay",
            "com.oppo.pay"
    )));

    private static final List<String> DEFAULT_WALLET_OVERLAY_HINTS = Collections.unmodifiableList(Arrays.asList(
            "nfcconsume",
            "swipecard",
            "nfcswipe",
            "quickpay",
            "flashpay",
            "buscard",
            "paycard",
            "taptopay",
            "consumeactivity"
    ));

    private static final List<String> DEFAULT_WALLET_SETTINGS_HINTS = Collections.unmodifiableList(Arrays.asList(
            "setting",
            "preference",
            "cardbagsetting",
            "shortcutsetting",
            "mainactivity",
            "homeactivity",
            "payhome",
            "bill",
            "about",
            "login"
    ));

    private static final Set<String> DEFAULT_SCREEN_TOUCH_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.coloros.directui",
            "com.oplus.directui",
            "com.heytap.directui",
            "com.coloros.screenrecognition",
            "com.oplus.screenrecognition",
            "com.coloros.colordirectservice",
            "com.oplus.colordirectservice",
            "com.oplus.directservice"
    )));

    private static final List<String> SCREEN_TOUCH_IGNORED_HINTS = Collections.unmodifiableList(Arrays.asList(
            "scan", "camera", "qr", "barcode", "ocr", "photo", "gallery",
            "album", "lens", "setting", "pref", "perm", "dialog", "toast"
    ));

    // Hardware side-key guards for OPPO Find X9/X10 Snap Key & OnePlus 15/16 Plus Key / AI Mind Space / Pilot 3
    private static final List<String> DEFAULT_HW_KEY_GUARD_HINTS = Collections.unmodifiableList(Arrays.asList(
            "snapkey",
            "pluskey",
            "alertslider",
            "mindspace",
            "mindpilot",
            "globalactions",
            "powermenu"
    ));

    private static final BatteryAntiSleepSpec SPEC = new BatteryAntiSleepSpec(
            "Athena / Apex Guard",
            "Включите «Автозапуск» в Safecenter и «Не ограничивать» в Батарее ColorOS 17",
            new String[][]{
                    {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                    {"com.oplus.battery", "com.oplus.battery.powermanager.PowerControlActivity"},
                    {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                    {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                    {"com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"}
            },
            new String[][]{
                    {"com.oplus.engineermode", "com.oplus.engineermode.EngineerModeMain"},
                    {"com.oppo.engineermode", "com.oppo.engineermode.EngineerModeMain"},
                    {"com.oplus.factorymode", "com.oplus.factorymode.EngineerMode"}
            },
            "*#899#",
            "am start -n com.oplus.engineermode/.EngineerModeMain || am start -n com.oppo.engineermode/.EngineerModeMain",
            new String[]{"oplus_customize_ad_switch"}
    );

    public static SubProfile resolveSubProfile(DeviceFingerprint fp) {
        if (fp != null) {
            String b = fp.getBrandLower() + " " + fp.getManufacturerLower() + " " + fp.getModelLower();
            if (b.contains("oneplus")) return SubProfile.ONEPLUS;
            if (b.contains("realme")) return SubProfile.REALME;
        }
        return SubProfile.OPPO;
    }

    private static String resolveColorOsVersionLabel(DeviceFingerprint fp) {
        if (fp != null) {
            String raw = !fp.oplusRomVersion.isEmpty() ? fp.oplusRomVersion : fp.oppoRomVersion;
            if (!raw.isEmpty()) {
                String digits = raw.replaceFirst("^[Vv]+", "").replaceAll("[^0-9].*$", "");
                if (!digits.isEmpty()) {
                    return "ColorOS " + digits;
                }
            }
            if (fp.sdkInt >= 37) {
                return "ColorOS 17";
            }
            if (resolveSubProfile(fp) == SubProfile.REALME && fp.sdkInt < 36) {
                return "Realme UI";
            }
        }
        return "ColorOS";
    }

    @Override
    public String getDriverId() {
        return DRIVER_COLOROS_OPLUS;
    }

    @Override
    public String getDisplayRomName(DeviceFingerprint fp) {
        return resolveColorOsVersionLabel(fp);
    }

    @Override
    public String getCompactDriverBadge(DeviceFingerprint fp) {
        SubProfile sub = resolveSubProfile(fp);
        String brandLabel = (sub == SubProfile.ONEPLUS) ? "OnePlus"
                : (sub == SubProfile.REALME ? "Realme" : "OPPO");
        String reg = fp != null ? fp.region : "CN";
        return brandLabel + " · " + resolveColorOsVersionLabel(fp) + " (" + reg + ")";
    }

    @Override
    public String getAnalyticsRomTag() {
        return "ColorOS";
    }

    @Override
    public String getNativeAssistantName() {
        return "Breeno / AI Mind Space";
    }

    @Override
    public String getTouchAssistantName() {
        return "Breeno Touch";
    }

    @Override
    public String getWalletName() {
        return "Кошелёк ColorOS (HeyTap / FinShell)";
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
        } else {
            set.addAll(DEFAULT_ASSISTANT_PKGS);
            set.addAll(DEFAULT_WALLET_PKGS);
            set.addAll(DEFAULT_SCREEN_TOUCH_PKGS);
        }
        return Collections.unmodifiableSet(set);
    }

    @Override
    public boolean isNativeAssistantPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (cfg != null && !cfg.nativeAssistantPackages.isEmpty()) {
            return cfg.nativeAssistantPackages.contains(pkg);
        }
        return DEFAULT_ASSISTANT_PKGS.contains(pkg);
    }

    @Override
    public boolean isNativeWalletPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (cfg != null && cfg.walletPackages.contains(pkg)) {
            return true;
        }
        return DEFAULT_WALLET_PKGS.contains(pkg)
                || pkg.startsWith("com.nearme.wallet.")
                || pkg.startsWith("com.finshell.wallet.");
    }

    @Override
    public boolean isScreenTouchPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (cfg != null && !cfg.screenTouchPackages.isEmpty()) {
            return cfg.screenTouchPackages.contains(pkg);
        }
        return DEFAULT_SCREEN_TOUCH_PKGS.contains(pkg);
    }

    @Override
    public boolean isCameraPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.oplus.camera".equals(p)
                || "com.oppo.camera".equals(p)
                || "com.oneplus.camera".equals(p)
                || "com.android.camera".equals(p)
                || "com.android.camera2".equals(p)
                || p.contains(".camera");
    }

    @Override
    public boolean isLauncherPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.oplus.launcher".equals(p)
                || "com.oppo.launcher".equals(p)
                || "com.coloros.launcher".equals(p)
                || "com.oneplus.launcher".equals(p)
                || "com.android.launcher".equals(p)
                || "com.android.launcher3".equals(p)
                || p.contains("launcher");
    }

    @Override
    public boolean isRecentsPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.US);
        return "com.oplus.recents".equals(p)
                || "com.coloros.recents".equals(p)
                || p.contains("recents");
    }

    @Override
    public boolean isSystemOrOverlayPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return true;
        return "com.android.systemui".equals(pkg)
                || "com.oplus.systemui".equals(pkg)
                || "com.kaiserdev.geminitrigger".equals(pkg)
                || isScreenTouchPackage(pkg, cfg)
                || isNativeWalletPackage(pkg, cfg)
                || isNativeAssistantPackage(pkg, cfg);
    }

    @Override
    public boolean isNonReturnableSystemPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.US);
        return "com.android.systemui".equals(p)
                || "com.oplus.systemui".equals(p)
                || "com.coloros.systemui".equals(p)
                || "com.oplus.biometrics".equals(p)
                || "com.coloros.fingerprint".equals(p)
                || "com.oplus.gesture".equals(p)
                || "com.oplus.smartsidebar".equals(p)
                || "com.coloros.smartsidebar".equals(p)
                || "com.oplus.floatassistant".equals(p)
                || "com.coloros.floatassistant".equals(p)
                || "com.oplus.aod".equals(p)
                || "com.oplus.screenrecorder".equals(p)
                || "com.oplus.exsystemservice".equals(p)
                || "com.heytap.quicksearchbox".equals(p)
                || "com.oplus.notificationmanager".equals(p)
                || "com.oplus.screenshot".equals(p)
                || "com.coloros.screenshot".equals(p)
                || "com.oplus.deepthinker".equals(p)
                || "com.coloros.assistantscreen".equals(p)
                || p.contains("inputmethod")
                || p.contains("gboard")
                || p.contains("swiftkey")
                || isScreenTouchPackage(pkg, cfg)
                || isNativeWalletPackage(pkg, cfg)
                || isNativeAssistantPackage(pkg, cfg);
    }

    @Override
    public String normalizeWalletMatcher(String pkg) {
        if (pkg == null) return "";
        if (pkg.startsWith("com.finshell.wallet.")) return "com.finshell.wallet";
        if (pkg.startsWith("com.nearme.wallet.")) return "com.nearme.wallet";
        return pkg;
    }

    @Override
    public EventClassification classifyEvent(String pkg, String cls, int eventType,
                                             boolean cameraActive, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) {
            return EventClassification.NONE;
        }
        String safeCls = cls != null ? cls : "";
        String clsLow = safeCls.toLowerCase(Locale.ROOT);

        // Snap Key (OPPO Find X9/X10) / Plus Key (OnePlus 15/16) / AI Mind Space / Pilot 3 guard
        if (cfg != null && !cfg.killSwitchSideKeyGuard && !clsLow.isEmpty()) {
            for (int i = 0; i < cfg.hardwareKeyGuardHints.size(); i++) {
                String hint = cfg.hardwareKeyGuardHints.get(i).toLowerCase(Locale.ROOT);
                if (!hint.isEmpty() && clsLow.contains(hint)) {
                    return new EventClassification(EventClassification.Kind.HARDWARE_KEY_GUARD, pkg, pkg, safeCls, hint);
                }
            }
        }

        // 1. Breeno / XiaoBu / Oplus Assistant
        if (isNativeAssistantPackage(pkg, cfg)) {
            if (cfg != null && cfg.killSwitchAssistantIntercept) {
                return EventClassification.NONE;
            }
            if (isAssistantSettingsClass(clsLow)) {
                return new EventClassification(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS, pkg, pkg, safeCls, "breeno_settings");
            }
            return new EventClassification(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY, pkg, pkg, safeCls, "breeno_overlay");
        }

        // 2. ColorOS NFC Wallet / FinShell / AccessCard (2x Power)
        if (isNativeWalletPackage(pkg, cfg)) {
            if (cfg != null && cfg.killSwitchDoublePower) {
                return EventClassification.NONE;
            }
            if (isWalletSettingsOrMainClass(clsLow, cfg)) {
                return new EventClassification(EventClassification.Kind.WALLET_SETTINGS, normalizeWalletMatcher(pkg), pkg, safeCls, "wallet_settings");
            }
            return new EventClassification(EventClassification.Kind.WALLET_OVERLAY, normalizeWalletMatcher(pkg), pkg, safeCls, "coloros_wallet");
        }

        // 3. Breeno Touch / DirectUI
        if (isScreenTouchPackage(pkg, cfg)) {
            if (cameraActive || isTouchIgnoredClass(clsLow)) {
                return new EventClassification(EventClassification.Kind.SCREEN_TOUCH_IGNORED, pkg, pkg, safeCls, "breeno_touch_ignored");
            }
            return new EventClassification(EventClassification.Kind.SCREEN_TOUCH_OVERLAY, pkg, pkg, safeCls, "breeno_touch");
        }

        if (isCameraPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.CAMERA, pkg, pkg, safeCls, "camera");
        }
        if (isLauncherPackage(pkg) || isRecentsPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.LAUNCHER_OR_RECENTS, pkg, pkg, safeCls, "launcher");
        }
        return EventClassification.NONE;
    }

    private boolean isAssistantSettingsClass(String clsLow) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        for (int i = 0; i < DEFAULT_ASSISTANT_SETTINGS_HINTS.size(); i++) {
            if (clsLow.contains(DEFAULT_ASSISTANT_SETTINGS_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    private boolean isWalletSettingsOrMainClass(String clsLow, EffectiveDriverConfig cfg) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        for (int i = 0; i < DEFAULT_WALLET_OVERLAY_HINTS.size(); i++) {
            if (clsLow.contains(DEFAULT_WALLET_OVERLAY_HINTS.get(i))) {
                return false;
            }
        }
        if (cfg != null) {
            for (int i = 0; i < cfg.walletClassHints.size(); i++) {
                String h = cfg.walletClassHints.get(i).toLowerCase(Locale.ROOT);
                if (!h.isEmpty() && clsLow.contains(h)) {
                    return false;
                }
            }
        }
        for (int i = 0; i < DEFAULT_WALLET_SETTINGS_HINTS.size(); i++) {
            if (clsLow.contains(DEFAULT_WALLET_SETTINGS_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    private boolean isTouchIgnoredClass(String clsLow) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        for (int i = 0; i < SCREEN_TOUCH_IGNORED_HINTS.size(); i++) {
            if (clsLow.contains(SCREEN_TOUCH_IGNORED_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public long getNativeAssistantSettleMs(EffectiveDriverConfig cfg) {
        return cfg != null ? cfg.assistantSettleMs : 70L;
    }

    @Override
    public WalletDismissPolicy getWalletDismissPolicy(int speedPref, boolean isCtsAction, EffectiveDriverConfig cfg) {
        long pollMs = cfg != null ? cfg.walletPollMs : 12L;
        long firstDelay = cfg != null ? cfg.walletFirstBackDelayMs : 0L;
        long retryGap = cfg != null ? cfg.walletBackRetryGapMs : 65L;
        int maxBacks = cfg != null ? cfg.walletMaxBacks : 4;
        long coldStart = cfg != null ? cfg.walletColdStartWaitMs : 260L;
        long settle;
        if (!isCtsAction) {
            settle = 25L;
        } else if (speedPref == 0) {
            settle = cfg != null ? cfg.walletSettleFastMs : 55L;
        } else if (speedPref == 2) {
            settle = cfg != null ? cfg.walletSettleMaxMs : 210L;
        } else {
            settle = cfg != null ? cfg.walletSettleReliableMs : 95L;
        }
        boolean frame0 = cfg == null || cfg.frame0WalletBack;
        boolean skipBlind = cfg == null || cfg.skipBlindCtsVerifyRetry;
        return new WalletDismissPolicy(
                frame0, pollMs, firstDelay, retryGap, maxBacks,
                coldStart, 110L, settle, 0L,
                true, skipBlind
        );
    }

    @Override
    public void restoreVoiceInteractionAndPowerSettings(Context ctx, boolean includeSystemSettings) {
        if (ctx == null) return;
        ContentResolver cr = ctx.getContentResolver();
        if (com.kaiserdev.geminitrigger.RestoreScope.google(ctx)) OemSettingsHelper.restoreBaseGoogleVis(cr);
        if (!com.kaiserdev.geminitrigger.RestoreScope.power(ctx)) return;
        OemSettingsHelper.putGlobalInt(cr, "power_button_long_press", 5);
        OemSettingsHelper.putSecureInt(cr, "long_press_power_key", 1);
        OemSettingsHelper.putSecureInt(cr, "key_long_press_power_enable", 1);
        OemSettingsHelper.putSecureInt(cr, "quick_launch_voice_assistant", 1);
        OemSettingsHelper.putSecureInt(cr, "oplus_customize_power_key_long_press", 1);
        if (includeSystemSettings) {
            OemSettingsHelper.putSystemInt(cr, "key_long_press_power_enable", 1);
            OemSettingsHelper.putSystemInt(cr, "quick_launch_voice_assistant", 1);
        }
    }

    @Override
    public void pausePowerKeySettings(Context ctx) {
        if (ctx == null) return;
        ContentResolver cr = ctx.getContentResolver();
        OemSettingsHelper.putSecureInt(cr, "oplus_customize_power_key_long_press", 0);
        OemSettingsHelper.putSecureInt(cr, "key_long_press_power_enable", 0);
        OemSettingsHelper.putSecureInt(cr, "quick_launch_voice_assistant", 0);
        OemSettingsHelper.putGlobalInt(cr, "power_button_long_press", 1);
        if (Settings.System.canWrite(ctx)) {
            OemSettingsHelper.putSystemInt(cr, "key_long_press_power_enable", 0);
            OemSettingsHelper.putSystemInt(cr, "quick_launch_voice_assistant", 0);
        }
    }

    @Override
    public String buildShizukuPowerKeyCommands() {
        return "settings put secure long_press_power_key 1"
                + " && settings put global power_button_long_press 5"
                + " && settings put system key_long_press_power_enable 1"
                + " && settings put secure key_long_press_power_enable 1"
                + " && settings put system quick_launch_voice_assistant 1"
                + " && settings put secure quick_launch_voice_assistant 1"
                + " && settings put secure oplus_customize_power_key_long_press 1";
    }

    @Override
    public String readPowerButtonSettingsSummary(Context ctx) {
        try {
            ContentResolver cr = ctx.getContentResolver();
            String pblp = Settings.Global.getString(cr, "power_button_long_press");
            String dur = Settings.Global.getString(cr, "power_button_long_press_duration_ms");
            String lppk = Settings.Secure.getString(cr, "long_press_power_key");
            String vis = Settings.Secure.getString(cr, "voice_interaction_service");
            String visShort = (vis != null && vis.contains("GsaVoiceInteractionService")) ? "GoogleVIS" : String.valueOf(vis);
            String kSec = Settings.Secure.getString(cr, "key_long_press_power_enable");
            String op = Settings.Secure.getString(cr, "oplus_customize_power_key_long_press");
            return "pblp=" + pblp + ", dur=" + dur + ", lppk=" + lppk
                    + ", colorKey=" + kSec + ", oplus=" + op + ", vis=" + visShort;
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    @Override
    public String[] getWalletPackagesToUnfreeze() {
        // Some CN builds route the card shortcut to NfcConsumeActivity in TAS.
        return new String[]{"com.heytap.tas", "com.oplus.tas", "com.coloros.tas",
                "com.nearme.wallet", "com.finshell.wallet", "com.coloros.wallet", "com.oplus.wallet",
                "com.heytap.wallet", "com.oppo.wallet", "cn.oneplus.wallet"};
    }

    @Override
    public BatteryAntiSleepSpec getBatteryAndAntiSleepSpec() {
        return SPEC;
    }

    @Override
    public OemDriverCapabilities getCapabilities(EffectiveDriverConfig cfg) {
        boolean killDp = cfg != null && cfg.killSwitchDoublePower;
        boolean killAsst = cfg != null && cfg.killSwitchAssistantIntercept;
        boolean killGuard = cfg != null && cfg.killSwitchSideKeyGuard;
        return new OemDriverCapabilities(
                false,
                !killDp,
                !killAsst,
                true,
                true,
                true,
                true,
                !killGuard
        );
    }

    @Override
    public boolean isKeepAliveShieldDefaultOn() {
        return true;
    }

    @Override
    public boolean openVoiceWakeupSettings(Context ctx) {
        String[][] comps = new String[][]{
                {"com.heytap.speechassist", "com.heytap.speechassist.setting.VoiceWakeUpActivity"},
                {"com.heytap.speechassist", "com.heytap.speechassist.main.SpeechAssistMainActivity"},
                {"com.coloros.speechassist", "com.coloros.speechassist.setting.VoiceWakeUpActivity"},
                {"com.oplus.speechassist", "com.oplus.speechassist.setting.VoiceWakeUpActivity"}
        };
        if (OemSettingsHelper.tryLaunchComponentChain(ctx, comps)) return true;
        if (OemSettingsHelper.tryLaunchApp(ctx, "com.heytap.speechassist")) return true;
        if (OemSettingsHelper.tryLaunchApp(ctx, "com.coloros.speechassist")) return true;
        if (OemSettingsHelper.tryLaunchApp(ctx, "com.oplus.speechassist")) return true;
        if (OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_VOICE_INPUT_SETTINGS)) return true;
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public boolean openPowerKeySettings(Context ctx) {
        String[][] comps = new String[][]{
                {"com.android.settings", "com.android.settings.Settings$PowerAndButtonSettingsActivity"},
                {"com.android.settings", "com.android.settings.Settings$ShortcutSettingsActivity"},
                {"com.oplus.gesture", "com.oplus.gesture.GestureMainActivity"},
                {"com.coloros.gesture", "com.coloros.gesture.GestureMainActivity"}
        };
        if (OemSettingsHelper.tryLaunchComponentChain(ctx, comps)) return true;
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public void openBackgroundPermissions(Context ctx, String packageName) {
        String[][] comps = new String[][]{
                {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerConsumptionActivity"}
        };
        if (OemSettingsHelper.tryLaunchComponentChain(ctx, comps)) {
            return;
        }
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
                DEFAULT_ASSISTANT_PKGS,
                Arrays.asList("breeno", "speechassist", "xiaobu", "superagent", "mindspace", "mindpilot"),
                DEFAULT_WALLET_PKGS,
                DEFAULT_WALLET_OVERLAY_HINTS,
                DEFAULT_SCREEN_TOUCH_PKGS,
                DEFAULT_HW_KEY_GUARD_HINTS,
                70L,
                12L,
                0L,
                65L,
                4,
                260L,
                95L,
                55L,
                210L,
                true,
                true
        );
    }
}
