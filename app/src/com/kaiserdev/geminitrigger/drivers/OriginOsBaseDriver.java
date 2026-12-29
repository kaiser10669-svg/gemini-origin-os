package com.kaiserdev.geminitrigger.drivers;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import com.kaiserdev.geminitrigger.RestoreScope;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Isolated OriginOS base driver shared strictly by Vivo and iQOO devices.
 * Preserves 100% of gold-standard Vivo interception behavior with ZERO foreign OEM packages/logic.
 */
public abstract class OriginOsBaseDriver implements OemInterceptionDriver {

    protected static final Set<String> DEFAULT_ASSISTANT_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.vivo.ai.copilot",
            "com.vivo.agent",
            "com.vivo.ai.base.copilot",
            "com.vivo.ai.copilot.shortcut.component"
    )));

    protected static final List<String> DEFAULT_ASSISTANT_SETTINGS_HINTS = Collections.unmodifiableList(Arrays.asList(
            "setting",
            "preference",
            "business.settings.",
            "business.circletosearch.setting.",
            "llm.setting.",
            "auth.setting.",
            "voicewakeupactivity",
            "localmodel",
            "localalgo",
            "localalgorithm",
            "offlinemodel",
            "offlineai",
            "modeldownload",
            "modelstatus",
            "modelgroup",
            "llmdetail",
            "llmdownload",
            "chatactivity",
            "largemodel",
            "bigmodel",
            "aimodel",
            "modeldetail",
            "modelinfo",
            "modellist",
            "modelmanage",
            "erasemodel",
            "multimodal",
            "offlineservice",
            "offlinemanage",
            "downloadmodel",
            "powerwakeup",
            "powerkeywakeup",
            "powerbuttonwakeup",
            "keywakeup",
            "wakeupoption",
            "wakeupmode",
            "buttonwake",
            "buttonwakeup",
            "presstime",
            "morewake",
            "gesturewakeup",
            "systemnavigationwakeup",
            "liftandtalk",
            "prefmoreaifeature",
            "morecustomsettings"
    ));

    protected static final Set<String> DEFAULT_WALLET_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.vivo.wallet",
            "com.vivo.quickpay",
            "com.vivo.pay"
    )));

    protected static final List<String> DEFAULT_WALLET_SETTINGS_HINTS = Collections.unmodifiableList(Arrays.asList(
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

    protected static final Set<String> DEFAULT_SCREEN_TOUCH_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.vivo.vtouch"
    )));

    protected static final List<String> VTOUCH_IGNORED_CLASS_HINTS = Collections.unmodifiableList(Arrays.asList(
            "scan", "camera", "qr", "barcode", "code", "doc", "ocr", "card",
            "translate", "photo", "gallery", "album", "lens", "identify",
            "vision", "shoot", "capture", "picker", "setting", "faq",
            "pref", "perm", "dialog", "toast"
    ));

    protected static final List<String> DEFAULT_HW_KEY_GUARD_HINTS = Collections.unmodifiableList(Arrays.asList(
            "globalactions",
            "powermenu",
            "shutdown"
    ));

    @Override
    public String getAnalyticsRomTag() {
        return "OriginOS";
    }

    protected static String resolveOriginOsVersionLabel(DeviceFingerprint fp) {
        if (fp != null) {
            String disp = fp.vivoDisplayId;
            if (!disp.isEmpty()) {
                String low = disp.toLowerCase(Locale.US);
                int idx = low.indexOf("originos");
                if (idx >= 0) {
                    String tail = disp.substring(idx).trim();
                    // Keep concise "OriginOS 7" / "OriginOS 6" / "OriginOS 5"
                    String[] parts = tail.split("\\s+");
                    if (parts.length >= 2 && parts[1].matches("\\d+.*")) {
                        String major = parts[1].replaceAll("[^0-9].*$", "");
                        if (!major.isEmpty()) {
                            return "OriginOS " + major;
                        }
                    }
                    return "OriginOS";
                }
            }
            if (fp.sdkInt >= 37) {
                return "OriginOS 7";
            }
        }
        return "OriginOS";
    }

    @Override
    public String getNativeAssistantName() {
        return "Jovi";
    }

    @Override
    public String getTouchAssistantName() {
        return "Vivo VTouch";
    }

    @Override
    public String getWalletName() {
        return "Vivo Wallet";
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
        if (pkg.contains("appwidget")) return false;
        if (cfg != null && cfg.walletPackages.contains(pkg)) {
            return true;
        }
        return "com.vivo.wallet".equals(pkg)
                || pkg.startsWith("com.vivo.wallet.")
                || "com.vivo.quickpay".equals(pkg)
                || "com.vivo.pay".equals(pkg)
                || pkg.startsWith("com.vivo.pay.");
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
        return "com.android.camera".equals(p)
                || "com.android.camera2".equals(p)
                || "com.vivo.alphacamera".equals(p)
                || "com.vivo.camera".equals(p)
                || "com.iqoo.camera".equals(p)
                || "com.vivo.camerascan".equals(p)
                || "com.vivo.scanner".equals(p)
                || p.contains(".camera");
    }

    @Override
    public boolean isLauncherPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return "com.bbk.launcher2".equals(p)
                || "com.vivo.launcher".equals(p)
                || "com.android.launcher".equals(p)
                || "com.android.launcher3".equals(p)
                || p.contains("launcher");
    }

    @Override
    public boolean isRecentsPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.US);
        return "com.vivo.recents".equals(p);
    }

    @Override
    public boolean isSystemOrOverlayPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg == null || pkg.isEmpty()) return true;
        return "com.android.systemui".equals(pkg)
                || "com.vivo.upslide".equals(pkg)
                || "com.vivo.frameworkui".equals(pkg)
                || "com.vivo.aiengine".equals(pkg)
                || "com.vivo.bluelm".equals(pkg)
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
                || "com.vivo.upslide".equals(p)
                || "com.vivo.frameworkui".equals(p)
                || "com.vivo.systemuiplugin".equals(p)
                || "com.vivo.globalactions".equals(p)
                || "com.vivo.fingerprintui".equals(p)
                || "com.vivo.udfp".equals(p)
                || "com.vivo.smartshot".equals(p)
                || "com.vivo.nightpearl".equals(p)
                || "com.vivo.floatingball".equals(p)
                || "com.vivo.aiengine".equals(p)
                || "com.vivo.bluelm".equals(p)
                || "com.vivo.hiboard".equals(p)
                || "com.vivo.globalsearch".equals(p)
                || "com.vivo.globalanimation".equals(p)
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
        if (pkg.startsWith("com.vivo.wallet.")) return "com.vivo.wallet";
        if (pkg.startsWith("com.vivo.pay.")) return "com.vivo.pay";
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

        if (OriginScanSession.isScanner(pkg, safeCls)) {
            return new EventClassification(EventClassification.Kind.CAMERA, pkg, pkg, safeCls, "vivo_scanner");
        }

        // Optional hardware key guard (power menu / side key)
        if (cfg != null && !cfg.killSwitchSideKeyGuard && !clsLow.isEmpty()) {
            for (int i = 0; i < cfg.hardwareKeyGuardHints.size(); i++) {
                String hint = cfg.hardwareKeyGuardHints.get(i).toLowerCase(Locale.ROOT);
                if (!hint.isEmpty() && clsLow.contains(hint)) {
                    return new EventClassification(EventClassification.Kind.HARDWARE_KEY_GUARD, pkg, pkg, safeCls, hint);
                }
            }
        }

        // 1. Native Assistant (Jovi / Vivo Copilot)
        if (isNativeAssistantPackage(pkg, cfg)) {
            if (cfg != null && cfg.killSwitchAssistantIntercept) {
                return EventClassification.NONE;
            }
            if (isCopilotOfflineOrSettingsClass(clsLow)) {
                return new EventClassification(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS, pkg, pkg, safeCls, "settings");
            }
            if (clsLow.contains("circletosearch") || clsLow.contains("circle_to_search") || clsLow.contains("systembarcall")) {
                return new EventClassification(EventClassification.Kind.SCREEN_TOUCH_OVERLAY, pkg, pkg, safeCls, "copilot_circle_to_search");
            }
            return new EventClassification(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY, pkg, pkg, safeCls, "jovi_copilot");
        }

        // 2. Vivo Wallet / QuickPay (2x Power fallback if DoublePowerBridge wasn't default)
        if (isNativeWalletPackage(pkg, cfg)) {
            if (cfg != null && cfg.killSwitchDoublePower) {
                return EventClassification.NONE;
            }
            if (isWalletSettingsOrMainClass(clsLow)) {
                return new EventClassification(EventClassification.Kind.WALLET_SETTINGS, normalizeWalletMatcher(pkg), pkg, safeCls, "wallet_settings");
            }
            return new EventClassification(EventClassification.Kind.WALLET_OVERLAY, normalizeWalletMatcher(pkg), pkg, safeCls, "vivo_wallet");
        }

        // 3. Vivo VTouch
        if (isScreenTouchPackage(pkg, cfg)) {
            if (cameraActive || isVtouchIgnoredClass(clsLow)) {
                return new EventClassification(EventClassification.Kind.SCREEN_TOUCH_IGNORED, pkg, pkg, safeCls, "vtouch_scanner_or_camera");
            }
            return new EventClassification(EventClassification.Kind.SCREEN_TOUCH_OVERLAY, pkg, pkg, safeCls, "vivo_vtouch");
        }

        if (isCameraPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.CAMERA, pkg, pkg, safeCls, "camera");
        }
        if (isLauncherPackage(pkg) || isRecentsPackage(pkg)) {
            return new EventClassification(EventClassification.Kind.LAUNCHER_OR_RECENTS, pkg, pkg, safeCls, "launcher");
        }
        return EventClassification.NONE;
    }

    protected boolean isCopilotOfflineOrSettingsClass(String clsLow) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        // Strictly filter ONLY settings/preferences/explicit local-model/chat screens.
        // NEVER filter "wakeup", "bluelm", "manager", "model" — OriginOS 5/6/7 0.5s Copilot overlay can use those!
        for (int i = 0; i < DEFAULT_ASSISTANT_SETTINGS_HINTS.size(); i++) {
            if (clsLow.contains(DEFAULT_ASSISTANT_SETTINGS_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    protected boolean isWalletSettingsOrMainClass(String clsLow) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        for (int i = 0; i < DEFAULT_WALLET_SETTINGS_HINTS.size(); i++) {
            if (clsLow.contains(DEFAULT_WALLET_SETTINGS_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    protected boolean isVtouchIgnoredClass(String clsLow) {
        if (clsLow == null || clsLow.isEmpty()) return false;
        for (int i = 0; i < VTOUCH_IGNORED_CLASS_HINTS.size(); i++) {
            if (clsLow.contains(VTOUCH_IGNORED_CLASS_HINTS.get(i))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public long getNativeAssistantSettleMs(EffectiveDriverConfig cfg) {
        return cfg != null ? cfg.assistantSettleMs : 30L;
    }

    @Override
    public WalletDismissPolicy getWalletDismissPolicy(int speedPref, boolean isCtsAction, EffectiveDriverConfig cfg) {
        long pollMs = cfg != null ? cfg.walletPollMs : 18L;
        long firstDelay = cfg != null ? cfg.walletFirstBackDelayMs : 40L;
        long retryGap = cfg != null ? cfg.walletBackRetryGapMs : 220L;
        int maxBacks = cfg != null ? cfg.walletMaxBacks : 3;
        long coldStart = cfg != null ? cfg.walletColdStartWaitMs : 520L;
        long settle;
        if (!isCtsAction) {
            settle = 25L;
        } else if (speedPref == 0) { // FAST
            settle = cfg != null ? cfg.walletSettleFastMs : 110L;
        } else if (speedPref == 2) { // MAX
            settle = cfg != null ? cfg.walletSettleMaxMs : 360L;
        } else {
            settle = cfg != null ? cfg.walletSettleReliableMs : 180L;
        }
        boolean frame0 = cfg != null && cfg.frame0WalletBack;
        boolean skipBlind = cfg != null && cfg.skipBlindCtsVerifyRetry;
        return new WalletDismissPolicy(
                frame0, pollMs, firstDelay, retryGap, maxBacks,
                coldStart, coldStart, settle, isCtsAction ? 50L : 0L,
                false, skipBlind
        );
    }

    @Override
    public void restoreVoiceInteractionAndPowerSettings(Context ctx, boolean includeSystemSettings) {
        if (ctx == null) return;
        ContentResolver cr = ctx.getContentResolver();
        if (RestoreScope.google(ctx)) OemSettingsHelper.restoreBaseGoogleVis(cr);
        if (!RestoreScope.power(ctx)) return;
        // Never force system_navigation_wake_up_switch=1 (conflicts with BottomPill CTS and makes
        // OriginOS spawn com.vivo.ai.copilot on nav-bar hold -> random Gemini / Reboot Menu!).
        // When BottomPill overlay is enabled, actively suppress OriginOS's native nav-bar wakeup.
        boolean bottomPillEnabled = false;
        try {
            bottomPillEnabled = ctx.getSharedPreferences("gemini_trigger_prefs", Context.MODE_PRIVATE)
                    .getBoolean("pref_bottom_pill_cts", false);
        } catch (Throwable ignored) {
        }
        if (bottomPillEnabled) {
            OemSettingsHelper.putGlobalInt(cr, "system_navigation_wake_up_switch", 0);
        }
        if (!RestoreScope.vivoAuto(ctx)) return;
        OemSettingsHelper.putGlobalInt(cr, "power_button_long_press", 5);
        OemSettingsHelper.putSecureInt(cr, "long_press_power_key", 1);
        OemSettingsHelper.putSecureInt(cr, "vivo.assistant.jovi.switch", 1);
        OemSettingsHelper.putSecureInt(cr, "vivo_jovi_power_wakeup_switch", 1);
        OemSettingsHelper.putSecureInt(cr, "copilot_voicewakeup_feedback", 0);
        OemSettingsHelper.putSecureInt(cr, "setting_voice_mode", 2);
        if (includeSystemSettings) {
            OemSettingsHelper.putSystemInt(cr, "vivo_jovi_power_wakeup_switch", 1);
            OemSettingsHelper.putSystemInt(cr, "voicewakeup_switch", 1);
            OemSettingsHelper.putSystemInt(cr, "wakeup_enhancement_switch", 1);
            OemSettingsHelper.putSystemInt(cr, "wakeup_enhance_enabled", 1);
        }
    }

    @Override
    public void pausePowerKeySettings(Context ctx) {
        if (ctx == null || !RestoreScope.vivoAuto(ctx)) return;
        ContentResolver cr = ctx.getContentResolver();
        OemSettingsHelper.putSecureInt(cr, "vivo_jovi_power_wakeup_switch", 0);
        OemSettingsHelper.putGlobalInt(cr, "power_button_long_press", 1);
        if (Settings.System.canWrite(ctx)) {
            OemSettingsHelper.putSystemInt(cr, "vivo_jovi_power_wakeup_switch", 0);
        }
    }

    @Override
    public String buildShizukuPowerKeyCommands() {
        return "settings put secure long_press_power_key 1"
                + " && settings put global power_button_long_press 5"
                + " && settings put system vivo_jovi_power_wakeup_switch 1"
                + " && settings put secure vivo_jovi_power_wakeup_switch 1"
                + " && settings put secure copilot_voicewakeup_feedback 0"
                + " && settings put secure setting_voice_mode 2";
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
            String jovi = Settings.Secure.getString(cr, "vivo_jovi_power_wakeup_switch");
            String vmode = Settings.Secure.getString(cr, "setting_voice_mode");
            return "pblp=" + pblp + ", dur=" + dur + ", lppk=" + lppk
                    + ", jovi=" + jovi + ", vmode=" + vmode + ", vis=" + visShort;
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    @Override
    public String[] getWalletPackagesToUnfreeze() {
        return new String[]{"com.vivo.wallet", "com.vivo.quickpay", "com.vivo.pay"};
    }

    @Override
    public OemDriverCapabilities getCapabilities(EffectiveDriverConfig cfg) {
        boolean killDp = cfg != null && cfg.killSwitchDoublePower;
        boolean killAsst = cfg != null && cfg.killSwitchAssistantIntercept;
        boolean killGuard = cfg != null && cfg.killSwitchSideKeyGuard;
        return new OemDriverCapabilities(
                !killDp,
                !killDp,
                !killAsst,
                true,
                true,
                true,
                false,
                !killGuard
        );
    }

    @Override
    public boolean isKeepAliveShieldDefaultOn() {
        return false;
    }

    @Override
    public boolean openVoiceWakeupSettings(Context ctx) {
        com.kaiserdev.geminitrigger.GeminiPowerService.pauseCopilotInterceptTemporarily(45_000L);
        String[][] comps = new String[][]{
                {"com.vivo.voicewakeup", "com.vivo.voicewakeup.activities.WakeupSettingsActivity"},
                {"com.vivo.ai.copilot", "com.vivo.ai.copilot.setting.SettingsActivity"}
        };
        if (OemSettingsHelper.tryLaunchComponentChain(ctx, comps)) return true;
        if (OemSettingsHelper.tryLaunchApp(ctx, "com.vivo.voicewakeup")) return true;
        if (OemSettingsHelper.tryLaunchApp(ctx, "com.vivo.ai.copilot")) return true;
        if (OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_VOICE_INPUT_SETTINGS)) return true;
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public boolean openPowerKeySettings(Context ctx) {
        String[][] comps = new String[][]{
                {"com.vivo.wallet", "com.vivo.pay.swing.activity.ShortCutSettingActivity"}
        };
        if (OemSettingsHelper.tryLaunchComponentChain(ctx, comps)) return true;
        return OemSettingsHelper.tryStartAction(ctx, Settings.ACTION_SETTINGS);
    }

    @Override
    public void openBackgroundPermissions(Context ctx, String packageName) {
        try {
            Intent i = new Intent();
            i.setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent intent = new Intent("permission.intent.action.softPermissionDetail");
            intent.setPackage("com.vivo.permissionmanager");
            intent.putExtra("packagename", packageName);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return;
        } catch (Throwable ignored) {
        }
        try {
            Intent intent = new Intent("com.vivo.permissionmanager.action.SOFT_PERMISSION_DETAIL");
            intent.setPackage("com.vivo.permissionmanager");
            intent.putExtra("packagename", packageName);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return;
        } catch (Throwable ignored) {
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
                Arrays.asList("copilot", "voicewakeup", "bluelm", "xiaov"),
                DEFAULT_WALLET_PKGS,
                Arrays.asList("swingsplash", "swipeactivity", "quickpay"),
                DEFAULT_SCREEN_TOUCH_PKGS,
                DEFAULT_HW_KEY_GUARD_HINTS,
                30L,
                18L,
                40L,
                220L,
                3,
                520L,
                180L,
                110L,
                360L,
                false,
                false
        );
    }
}
