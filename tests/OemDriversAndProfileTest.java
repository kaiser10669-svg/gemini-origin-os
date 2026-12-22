import com.kaiserdev.geminitrigger.AttachmentWindow;
import com.kaiserdev.geminitrigger.ChatGptLockedVoice;
import com.kaiserdev.geminitrigger.FirmwareTerms;
import com.kaiserdev.geminitrigger.BottomPillContextHelper;
import com.kaiserdev.geminitrigger.BottomPillOverlayController;
import com.kaiserdev.geminitrigger.GoogleVoiceSessionHelper;
import com.kaiserdev.geminitrigger.GeminiPowerService;
import com.kaiserdev.geminitrigger.LocalCrashLog;
import com.kaiserdev.geminitrigger.PowerButtonCycleHelper;
import com.kaiserdev.geminitrigger.VoiceAssistInvoker;
import com.kaiserdev.geminitrigger.drivers.ColorOsOplusDriver;
import com.kaiserdev.geminitrigger.drivers.DeviceFingerprint;
import com.kaiserdev.geminitrigger.drivers.EventClassification;
import com.kaiserdev.geminitrigger.drivers.GenericAndroidDriver;
import com.kaiserdev.geminitrigger.drivers.OemDriverCapabilities;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OriginOsIqooDriver;
import com.kaiserdev.geminitrigger.drivers.OriginOsVivoDriver;
import com.kaiserdev.geminitrigger.drivers.WalletDismissPolicy;
import com.kaiserdev.geminitrigger.drivers.engine.ColorOsExecutionEngine;
import com.kaiserdev.geminitrigger.drivers.engine.GenericExecutionEngine;
import com.kaiserdev.geminitrigger.drivers.engine.OemExecutionEngine;
import com.kaiserdev.geminitrigger.drivers.engine.OemExecutionEngineFactory;
import com.kaiserdev.geminitrigger.drivers.engine.OriginOsExecutionEngine;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import com.kaiserdev.geminitrigger.drivers.profile.ProfileMerger;
import com.kaiserdev.geminitrigger.drivers.profile.RemoteProfileManager;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pure-JVM automated verification suite (December 2026 fixtures):
 *  1) OemDriverRegistry routing across all 7 December 2026 flagship groups
 *  2) Sub-profile & region detection (CN vs GLOBAL, OPPO/OnePlus/Realme unified ColorOS 17)
 *  3) Strict OEM package & event isolation (zero foreign OEM leakage)
 *  4) Remote Declarative OEM Profiles (ProfileMerger cascade, overrides isolation,
 *     schemaVersion/malformed JSON rejection, clamping, kill-switches, Hot-Reload).
 */
public final class OemDriversAndProfileTest {

    private static int passed = 0;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAILED: " + msg);
        }
        passed++;
    }

    private static void checkEq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAILED: " + msg + " | expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static DeviceFingerprint fp(
            String mfg, String brand, String model, int sdk, String region,
            String vivoOs, String vivoDisp, String vivoOver,
            String oplusRom, String miuiVer, String gsaVer, String... pkgs
    ) {
        Set<String> set = pkgs != null && pkgs.length > 0
                ? new HashSet<String>(Arrays.asList(pkgs))
                : Collections.<String>emptySet();
        return new DeviceFingerprint(
                mfg, brand, model, sdk, region,
                vivoOs, vivoDisp, "", vivoOver,
                oplusRom, "", "", miuiVer, gsaVer, set
        );
    }

    public static void main(String[] args) throws Exception {
        String bundledPath = args.length > 0 ? args[0] : "app/assets/oem_profiles_v1.json";
        String serverPath = args.length > 1 ? args[1] : "server_kaistudio/dl/oem-profiles-v1.json";

        String bundledJson = new String(Files.readAllBytes(Paths.get(bundledPath)), StandardCharsets.UTF_8);
        String serverJson = new String(Files.readAllBytes(Paths.get(serverPath)), StandardCharsets.UTF_8);
        checkEq(bundledJson.trim(), serverJson.trim(), "Bundled APK asset matches server_kaistudio/dl/oem-profiles-v1.json");

        System.out.println("=== 1. December 2026 OemDriverRegistry Routing Tests (7 Flagship Groups) ===");

        // Fixture 1: Vivo X500 Pro Max (CN OriginOS 7 / Android 17, API 37)
        DeviceFingerprint vivoX500ProMaxCn = fp("vivo", "vivo", "V2605A", 37, "CN", "17.0", "OriginOS 7", "no", "", "", "17.85.10", "com.vivo.ai.copilot", "com.vivo.pem");
        OemDriverRegistry.ResolutionResult r1 = OemDriverRegistry.resolve(vivoX500ProMaxCn);
        check(r1.driver instanceof OriginOsVivoDriver, "[1] Vivo X500 Pro Max CN -> OriginOsVivoDriver");
        checkEq("CN", r1.fingerprint.region, "[1] Region=CN");
        checkEq("Vivo · OriginOS 7 (CN)", r1.driver.getCompactDriverBadge(vivoX500ProMaxCn), "[1] Badge");
        System.out.println("  [1] PASS: " + OemDriverRegistry.formatDiagnosticLine(r1, null));

        // Fixture 2: Vivo X500 & Vivo X300 Ultra (Global/EAEU OriginOS 7 / Android 17)
        DeviceFingerprint vivoX500Global = fp("vivo", "vivo", "V2601", 37, "RU", "17.0", "OriginOS 7", "yes", "", "", "17.85.0", "com.vivo.ai.copilot");
        DeviceFingerprint vivoX300UltraGlobal = fp("vivo", "vivo", "V2547", 37, "GLOBAL", "17.0", "OriginOS 7", "yes", "", "", "17.82.12", "com.vivo.ai.copilot");
        OemDriverRegistry.ResolutionResult r2a = OemDriverRegistry.resolve(vivoX500Global);
        OemDriverRegistry.ResolutionResult r2b = OemDriverRegistry.resolve(vivoX300UltraGlobal);
        check(r2a.driver instanceof OriginOsVivoDriver && "GLOBAL".equals(r2a.fingerprint.region), "[2a] Vivo X500 Global -> OriginOsVivoDriver (GLOBAL)");
        check(r2b.driver instanceof OriginOsVivoDriver && "GLOBAL".equals(r2b.fingerprint.region), "[2b] Vivo X300 Ultra Global -> OriginOsVivoDriver (GLOBAL)");
        checkEq("Vivo · OriginOS 7 (GLOBAL)", r2a.driver.getCompactDriverBadge(vivoX500Global), "[2a] Badge");
        System.out.println("  [2] PASS: " + OemDriverRegistry.formatDiagnosticLine(r2a, null) + " | " + r2b.driver.getCompactDriverBadge(vivoX300UltraGlobal));

        // Fixture 3: iQOO 16 & iQOO 16s (OriginOS 7 / Android 17)
        DeviceFingerprint iqoo16 = fp("vivo", "iQOO", "iQOO 16", 37, "CN", "17.0", "OriginOS 7", "no", "", "", "17.90.0", "com.vivo.ai.copilot", "com.iqoo.ultragamemode");
        DeviceFingerprint iqoo16s = fp("vivo", "iQOO", "iQOO 16s", 37, "CN", "17.0", "OriginOS 7", "no", "", "", "17.90.0", "com.vivo.ai.copilot", "com.iqoo.secure");
        OemDriverRegistry.ResolutionResult r3a = OemDriverRegistry.resolve(iqoo16);
        OemDriverRegistry.ResolutionResult r3b = OemDriverRegistry.resolve(iqoo16s);
        check(r3a.driver instanceof OriginOsIqooDriver, "[3a] iQOO 16 -> OriginOsIqooDriver");
        check(r3b.driver instanceof OriginOsIqooDriver, "[3b] iQOO 16s -> OriginOsIqooDriver");
        checkEq("iQOO · OriginOS 7 (CN)", r3a.driver.getCompactDriverBadge(iqoo16), "[3a] Badge");
        System.out.println("  [3] PASS: " + OemDriverRegistry.formatDiagnosticLine(r3a, null));

        // Fixture 4: OPPO Find X10 Pro Max & Find X9 Ultra (ColorOS 17 / Android 17)
        DeviceFingerprint oppoFindX10 = fp("OPPO", "OPPO", "Find X10 Pro Max", 37, "CN", "", "", "", "V17.0.0", "", "17.95.0", "com.heytap.speechassist", "com.oplus.mindspace");
        DeviceFingerprint oppoFindX9Ultra = fp("OPPO", "OPPO", "Find X9 Ultra", 36, "CN", "", "", "", "V17.0.0", "", "17.85.0", "com.heytap.speechassist", "com.oplus.battery");
        OemDriverRegistry.ResolutionResult r4a = OemDriverRegistry.resolve(oppoFindX10);
        OemDriverRegistry.ResolutionResult r4b = OemDriverRegistry.resolve(oppoFindX9Ultra);
        check(r4a.driver instanceof ColorOsOplusDriver, "[4a] OPPO Find X10 Pro Max -> ColorOsOplusDriver");
        check(r4b.driver instanceof ColorOsOplusDriver, "[4b] OPPO Find X9 Ultra -> ColorOsOplusDriver");
        checkEq(ColorOsOplusDriver.SubProfile.OPPO, ColorOsOplusDriver.resolveSubProfile(oppoFindX10), "[4a] SubProfile=OPPO");
        checkEq("OPPO · ColorOS 17 (CN)", r4a.driver.getCompactDriverBadge(oppoFindX10), "[4a] Badge");
        System.out.println("  [4] PASS: " + OemDriverRegistry.formatDiagnosticLine(r4a, null));

        // Fixture 5: OnePlus 16 (ColorOS 17) & OnePlus 15 (OxygenOS 16/17)
        DeviceFingerprint onePlus16 = fp("OnePlus", "OnePlus", "OnePlus 16", 37, "CN", "", "", "", "V17.0.0", "", "17.90.0", "com.oplus.battery", "com.oplus.mindspace");
        DeviceFingerprint onePlus15Global = fp("OnePlus", "OnePlus", "OnePlus 15", 36, "GLOBAL", "", "", "", "V16.0.0", "", "17.85.0", "com.oplus.battery");
        OemDriverRegistry.ResolutionResult r5a = OemDriverRegistry.resolve(onePlus16);
        OemDriverRegistry.ResolutionResult r5b = OemDriverRegistry.resolve(onePlus15Global);
        check(r5a.driver instanceof ColorOsOplusDriver, "[5a] OnePlus 16 -> ColorOsOplusDriver");
        check(r5b.driver instanceof ColorOsOplusDriver, "[5b] OnePlus 15 Global -> ColorOsOplusDriver");
        checkEq(ColorOsOplusDriver.SubProfile.ONEPLUS, ColorOsOplusDriver.resolveSubProfile(onePlus16), "[5a] SubProfile=ONEPLUS");
        checkEq("OnePlus · ColorOS 17 (CN)", r5a.driver.getCompactDriverBadge(onePlus16), "[5a] Badge");
        checkEq("OnePlus · ColorOS 16 (GLOBAL)", r5b.driver.getCompactDriverBadge(onePlus15Global), "[5b] Badge");
        System.out.println("  [5] PASS: " + OemDriverRegistry.formatDiagnosticLine(r5a, null) + " | " + r5b.driver.getCompactDriverBadge(onePlus15Global));

        // Fixture 6: Realme GT 8 Pro (unified ColorOS 17 / Android 17)
        DeviceFingerprint realmeGt8Pro = fp("realme", "realme", "RMX5010", 37, "CN", "", "", "", "V17.0.0", "", "17.88.0", "com.oplus.battery");
        OemDriverRegistry.ResolutionResult r6 = OemDriverRegistry.resolve(realmeGt8Pro);
        check(r6.driver instanceof ColorOsOplusDriver, "[6] Realme GT 8 Pro -> ColorOsOplusDriver");
        checkEq(ColorOsOplusDriver.SubProfile.REALME, ColorOsOplusDriver.resolveSubProfile(realmeGt8Pro), "[6] SubProfile=REALME");
        checkEq("ColorOS 17", r6.driver.getDisplayRomName(realmeGt8Pro), "[6] Unified ColorOS 17 ROM name");
        checkEq("Realme · ColorOS 17 (CN)", r6.driver.getCompactDriverBadge(realmeGt8Pro), "[6] Badge");
        System.out.println("  [6] PASS: " + OemDriverRegistry.formatDiagnosticLine(r6, null));

        // Fixture 7: Xiaomi 18 (HyperOS 4.0 / Android 17) & Google Pixel -> GenericAndroidDriver
        DeviceFingerprint xiaomi18 = fp("Xiaomi", "Xiaomi", "26111PN0DC", 37, "CN", "", "", "", "", "OS4.0.2.0", "17.90.0");
        DeviceFingerprint pixel11 = fp("Google", "google", "Pixel 11 Pro", 37, "GLOBAL", "", "", "", "", "", "17.90.0");
        OemDriverRegistry.ResolutionResult r7a = OemDriverRegistry.resolve(xiaomi18);
        OemDriverRegistry.ResolutionResult r7b = OemDriverRegistry.resolve(pixel11);
        check(r7a.driver instanceof GenericAndroidDriver, "[7a] Xiaomi 18 HyperOS 4.0 -> GenericAndroidDriver");
        check(r7b.driver instanceof GenericAndroidDriver, "[7b] Google Pixel -> GenericAndroidDriver");
        System.out.println("  [7] PASS: " + OemDriverRegistry.formatDiagnosticLine(r7a, null) + " | " + OemDriverRegistry.formatDiagnosticLine(r7b, null));

        System.out.println("=== 2. Strict Isolation & Hardware Key Guards ===");
        DeviceFingerprint vivoX300UltraCn = fp("vivo", "vivo", "V2547A", 37, "CN", "17.0", "OriginOS 7", "no", "", "", "17.82.12", "com.vivo.ai.copilot", "com.vivo.pem");
        OemDriverRegistry.ResolutionResult rX300Cn = OemDriverRegistry.resolve(vivoX300UltraCn);
        EffectiveDriverConfig cfgX300 = ProfileMerger.merge(
                bundledJson, "bundled", rX300Cn.driver.getDriverId(), rX300Cn.driver.getDefaultProfileSection(), vivoX300UltraCn);
        Set<String> vivoWatched = rX300Cn.driver.getWatchedPackages(cfgX300);
        check(vivoWatched.contains("com.vivo.ai.copilot"), "Vivo watches com.vivo.ai.copilot");
        check(vivoWatched.contains("com.vivo.wallet"), "Vivo watches com.vivo.wallet");
        for (String p : vivoWatched) {
            check(!p.contains("heytap") && !p.contains("oplus") && !p.contains("coloros") && !p.contains("finshell"),
                    "Vivo watchedPackages has ZERO ColorOS/Oplus package: " + p);
        }
        checkEq(EventClassification.Kind.NONE,
                rX300Cn.driver.classifyEvent("com.heytap.speechassist", "VoiceActivity", 32, false, cfgX300).kind,
                "Vivo driver ignores OPPO Breeno");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY,
                rX300Cn.driver.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.VoiceOverlay", 32, false, cfgX300).kind,
                "Vivo driver intercepts Vivo Copilot");

        EffectiveDriverConfig cfgOppoX10 = ProfileMerger.merge(
                bundledJson, "bundled", r4a.driver.getDriverId(), r4a.driver.getDefaultProfileSection(), oppoFindX10);
        Set<String> colorWatched = r4a.driver.getWatchedPackages(cfgOppoX10);
        check(colorWatched.contains("com.heytap.speechassist"), "ColorOS watches Breeno");
        check(colorWatched.contains("com.heytap.tas"), "ColorOS watches com.heytap.tas");
        for (String p : colorWatched) {
            check(!p.contains("vivo") && !p.contains("jovi") && !p.contains("iqoo"),
                    "ColorOS watchedPackages has ZERO Vivo/iQOO package: " + p);
        }
        checkEq(EventClassification.Kind.NONE,
                r4a.driver.classifyEvent("com.vivo.ai.copilot", "VoiceOverlay", 32, false, cfgOppoX10).kind,
                "ColorOS driver ignores Vivo Copilot");
        checkEq(EventClassification.Kind.HARDWARE_KEY_GUARD,
                r4a.driver.classifyEvent("com.oplus.mindspace", "com.oplus.mindspace.SnapKeyActivity", 32, false, cfgOppoX10).kind,
                "ColorOS protects Snap Key / AI Mind Space");
        checkEq(EventClassification.Kind.WALLET_OVERLAY,
                r4a.driver.classifyEvent("com.heytap.tas", "com.heytap.tas.NfcConsumeActivity", 32, false, cfgOppoX10).kind,
                "ColorOS classifies NfcConsumeActivity as WALLET_OVERLAY");

        // A successful search from the bottom pill is not evidence that the wallet path ran.
        // Match the system model string as well as the marketing name.
        DeviceFingerprint pmx = fp("OPPO", "OPPO", "PMX110", 37, "CN", "", "", "", "V17.0.0",
                "", "17.84.16.ve.arm64", "com.heytap.speechassist");
        OemDriverRegistry.ResolutionResult pmxDriver = OemDriverRegistry.resolve(pmx);
        EffectiveDriverConfig pmxConfig = ProfileMerger.merge(bundledJson, "bundled",
                pmxDriver.driver.getDriverId(), pmxDriver.driver.getDefaultProfileSection(), pmx);
        checkEq("coloros_oplus", pmxDriver.driver.getDriverId(), "PMX110 driver");
        check(pmxConfig.appliedOverrides.contains("oppo_find_x9_x10_snap_key"), "PMX110 model override");
        OemDriverCapabilities pmxCaps = pmxDriver.driver.getCapabilities(pmxConfig);
        check(!pmxCaps.supportsDirectDoublePowerBridge && pmxCaps.supportsDoublePowerWalletIntercept,
                "PMX110 double press needs the system wallet");
        for (String wallet : new String[]{"com.heytap.tas", "com.oplus.tas", "com.finshell.wallet"}) {
            check(pmxDriver.driver.getWatchedPackages(pmxConfig).contains(wallet), "PMX110 watches " + wallet);
            for (int type : new int[]{32, 2048}) {
                checkEq(EventClassification.Kind.WALLET_OVERLAY,
                        pmxDriver.driver.classifyEvent(wallet, wallet + ".NfcConsumeActivity", type, false, pmxConfig).kind,
                        "PMX110 wallet shortcut " + wallet + " event " + type);
            }
            checkEq(EventClassification.Kind.WALLET_SETTINGS,
                    pmxDriver.driver.classifyEvent(wallet, wallet + ".ShortcutSettingsActivity", 32, false, pmxConfig).kind,
                    "PMX110 leaves shortcut settings alone");
        }
        check(pmxDriver.driver.classifyEvent("com.oplus.camera", "CameraActivity", 32, false, pmxConfig).kind
                != EventClassification.Kind.WALLET_OVERLAY, "PMX110 camera is not a wallet shortcut");

        WalletDismissPolicy vivoPol = rX300Cn.driver.getWalletDismissPolicy(1, true, cfgX300);
        WalletDismissPolicy colorPol = r4a.driver.getWalletDismissPolicy(1, true, cfgOppoX10);
        check(!vivoPol.frame0Back && !vivoPol.skipBlindCtsVerifyRetry && vivoPol.settleDelayMs == 180L,
                "Vivo gold-standard WalletDismissPolicy preserved 100%");
        check(colorPol.frame0Back && colorPol.skipBlindCtsVerifyRetry && colorPol.pollMs == 12L && colorPol.settleDelayMs == 210L,
                "ColorOS X10 WalletDismissPolicy applies frame0Back + skipBlindCtsVerifyRetry + X10 override settle=210ms");
        System.out.println("  [OK] Strict isolation & hardware key guards verified.");

        System.out.println("=== 3. Cascading Remote Profile Merge & Override Isolation ===");
        checkEq("1.2", cfgX300.profileVersion, "Vivo X300 CN profileVersion=1.2");
        checkEq("bundled", cfgX300.source, "Vivo X300 CN source=bundled");
        checkEq(0, cfgX300.appliedOverrides.size(), "Vivo X300 CN receives ZERO foreign overrides");
        checkEq(30L, cfgX300.assistantSettleMs, "Vivo X300 CN assistantSettleMs=30");
        checkEq(950L, cfgX300.micWaitMs, "Vivo X300 CN micWaitMs=950");

        check(cfgOppoX10.appliedOverrides.contains("oppo_find_x9_x10_snap_key"), "OPPO Find X10 matched snap_key override");
        checkEq(75L, cfgOppoX10.assistantSettleMs, "OPPO Find X10 assistantSettleMs=75");

        EffectiveDriverConfig cfgOp16 = ProfileMerger.merge(
                bundledJson, "bundled", r5a.driver.getDriverId(), r5a.driver.getDefaultProfileSection(), onePlus16);
        check(cfgOp16.appliedOverrides.contains("oneplus_15_16_plus_key"), "OnePlus 16 matched plus_key override");
        checkEq(60L, cfgOp16.walletBackRetryGapMs, "OnePlus 16 walletBackRetryGapMs=60");

        EffectiveDriverConfig cfgRealme = ProfileMerger.merge(
                bundledJson, "bundled", r6.driver.getDriverId(), r6.driver.getDefaultProfileSection(), realmeGt8Pro);
        check(cfgRealme.appliedOverrides.contains("realme_gt8_pro_coloros17"), "Realme GT 8 Pro matched coloros17 override");
        checkEq(80L, cfgRealme.assistantSettleMs, "Realme GT 8 Pro assistantSettleMs=80");

        EffectiveDriverConfig cfgX500Global = ProfileMerger.merge(
                bundledJson, "bundled", r2a.driver.getDriverId(), r2a.driver.getDefaultProfileSection(), vivoX500Global);
        check(cfgX500Global.appliedOverrides.contains("vivo_x500_global_originos7"), "Vivo X500 Global matched override");
        checkEq(35L, cfgX500Global.assistantSettleMs, "Vivo X500 Global assistantSettleMs=35");

        DeviceFingerprint vivoGsa18 = fp("vivo", "vivo", "V2547A", 37, "CN", "17.0", "OriginOS 7", "no", "", "", "18.1.45", "com.vivo.ai.copilot");
        EffectiveDriverConfig cfgGsa18 = ProfileMerger.merge(
                bundledJson, "bundled", rX300Cn.driver.getDriverId(), rX300Cn.driver.getDefaultProfileSection(), vivoGsa18);
        check(cfgGsa18.appliedOverrides.contains("google_app_18_mic_guard"), "Google App 18.1 matched mic guard override");
        checkEq(1050L, cfgGsa18.micWaitMs, "Google App 18.1 micWaitMs=1050");

        System.out.println("=== 4. Security, Validation, Clamping, Kill-Switch & Hot-Reload ===");
        boolean rejectedBroken = false;
        try {
            ProfileMerger.parseAndValidateRoot("{broken json!!!");
        } catch (Exception expected) {
            rejectedBroken = true;
        }
        check(rejectedBroken, "Malformed JSON rejected cleanly");

        boolean rejectedSchema = false;
        try {
            ProfileMerger.parseAndValidateRoot("{\"schemaVersion\": 2, \"profileVersion\": \"2.0\"}");
        } catch (IllegalArgumentException expected) {
            rejectedSchema = true;
        }
        check(rejectedSchema, "Incompatible schemaVersion=2 rejected cleanly");

        String extremeJson = "{"
                + "\"schemaVersion\": 1,"
                + "\"profileVersion\": \"1.99-clamp-test\","
                + "\"global\": {\"gemini\": {\"micWaitMs\": 999999, \"lockscreenTimeoutMs\": 12, \"maxMicClickAttempts\": 99}},"
                + "\"drivers\": {\"originos_vivo\": {"
                + "  \"timings\": {\"ctsDebounceMs\": 99999, \"assistantSettleMs\": 2},"
                + "  \"featureFlags\": {\"killSwitchDoublePower\": true}"
                + "}}"
                + "}";
        EffectiveDriverConfig clamped = ProfileMerger.merge(
                extremeJson, "cloud", rX300Cn.driver.getDriverId(), rX300Cn.driver.getDefaultProfileSection(), vivoX300UltraCn);
        checkEq(2500L, clamped.micWaitMs, "micWaitMs=999999 clamped to 2500");
        checkEq(400L, clamped.lockscreenTimeoutMs, "lockscreenTimeoutMs=12 clamped to 400");
        checkEq(3, clamped.maxMicClickAttempts, "maxMicClickAttempts=99 clamped to 3");
        checkEq(1500L, clamped.ctsDebounceMs, "ctsDebounceMs=99999 clamped to 1500");
        checkEq(15L, clamped.assistantSettleMs, "assistantSettleMs=2 clamped to 15");

        OemDriverCapabilities killCaps = rX300Cn.driver.getCapabilities(clamped);
        check(!killCaps.supportsDirectDoublePowerBridge && !killCaps.supportsDoublePowerWalletIntercept,
                "killSwitchDoublePower disables DoublePowerBridge & Wallet intercept");

        final AtomicReference<EffectiveDriverConfig> observed = new AtomicReference<EffectiveDriverConfig>();
        OemDriverRegistry.ConfigUpdateListener listener = new OemDriverRegistry.ConfigUpdateListener() {
            @Override
            public void onProfileConfigUpdated(EffectiveDriverConfig newConfig) {
                observed.set(newConfig);
            }
        };
        OemDriverRegistry.addConfigUpdateListener(listener);
        OemDriverRegistry.applyProfileConfig(clamped);
        checkEq("1.99-clamp-test", observed.get().profileVersion, "Hot-reload delivered cloud config");
        OemDriverRegistry.applyProfileConfig(cfgX300);
        checkEq("1.2", observed.get().profileVersion, "Reset-to-bundled hot-reloaded v1.2");
        OemDriverRegistry.removeConfigUpdateListener(listener);

        // =========================================================================
        // 5. BottomPillContextHelper (fixes app w/o keyboard false-fullscreen bug)
        // =========================================================================
        check(!BottomPillContextHelper.isFullWidthStatusBarRect(300, 0, 320, 80, 1260),
                "Narrow floating top capsule / Atomic Island rejected as StatusBar");
        check(BottomPillContextHelper.isFullWidthStatusBarRect(0, 0, 1260, 110, 1260),
                "Real full-width top StatusBar accepted");
        check(!BottomPillContextHelper.isVisibleImeWindowRect(0, 2700, 1260, 2740, 1260, 2800, 3f),
                "Tiny 40px pre-warm IME window ignored");
        check(BottomPillContextHelper.isVisibleImeWindowRect(0, 1850, 1260, 2800, 1260, 2800, 3f),
                "Real expanded keyboard window detected");

        BottomPillContextHelper bpCtx = new BottomPillContextHelper();
        // Desktop with StatusBar -> must NEVER poison normal apps where StatusBar isn't exposed!
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(true, "", true, true, false),
                "Desktop shows pill");
        // User opens Telegram/Chrome on ROM/edge-to-edge app that omits TYPE_SYSTEM StatusBar:
        // Previously worked when IME open, broke when IME closed! Must stay false in both!
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(true, "org.telegram.messenger", true, false, true),
                "Edge-to-edge app with IME open not fullscreen");
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(true, "org.telegram.messenger", true, false, false),
                "Edge-to-edge app with IME CLOSED does NOT false-hide pill");
        // App that DOES expose full-width StatusBar -> enters fullscreen video -> exits fullscreen
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(true, "com.google.android.youtube", true, true, false),
                "YouTube portrait feed with StatusBar keeps pill");
        check(bpCtx.evaluatePortraitImmersiveFullscreen(true, "com.google.android.youtube", true, false, false),
                "Same-app transition losing StatusBar while full-screen triggers immersive hide");
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(true, "com.google.android.youtube", true, true, false),
                "Exiting YouTube fullscreen restores pill");
        check(!bpCtx.evaluatePortraitImmersiveFullscreen(false, "com.google.android.youtube", true, false, false),
                "Landscape-hide disabled never triggers fullscreen hide");

        // 5b. BottomPill v6.2.2 regressions: attach grace, offscreen/floating IME, 320ms fullscreen debounce, portrait games
        check(BottomPillOverlayController.isWithinAttachGrace(true, false, 10_000L, 10_000L),
                "Fresh addView() at dt=0ms is inside async attach grace (no false detached)");
        check(BottomPillOverlayController.isWithinAttachGrace(true, false, 10_000L, 10_016L),
                "Fresh addView() at dt=16ms is inside async attach grace");
        check(!BottomPillOverlayController.isWithinAttachGrace(true, false, 10_000L, 10_350L),
                "Unconfirmed addView() past 350ms grace triggers real detach recovery");
        check(!BottomPillOverlayController.isWithinAttachGrace(true, true, 10_000L, 10_010L),
                "Already confirmed attach does not report pending");

        check(!BottomPillContextHelper.isVisibleImeWindowRect(-1260, 1850, 0, 2772, 1260, 2772, 3f),
                "Offscreen-left IME window ignored");
        check(!BottomPillContextHelper.isVisibleImeWindowRect(1260, 1850, 2520, 2772, 1260, 2772, 3f),
                "Offscreen-right IME window ignored");
        check(BottomPillContextHelper.isImeOverlappingBottomZone(0, 1850, 1260, 2772, 1260, 2772, 3f, 0, 14),
                "Docked Gboard overlaps bottom pill");
        check(!BottomPillContextHelper.isImeOverlappingBottomZone(200, 600, 1060, 1350, 1260, 2772, 3f, 0, 14),
                "Floating keyboard in upper screen keeps bottom pill active");
        check(BottomPillContextHelper.isImeOverlappingBottomZone(200, 2100, 1060, 2730, 1260, 2772, 3f, 0, 14),
                "Floating keyboard dragged near bottom hides bottom pill");
        check(BottomPillContextHelper.isImeOverlappingBottomZone(200, 1800, 1060, 2450, 1260, 2772, 3f, 100, 28),
                "Floating keyboard overlapping raised pill (offsetY=100dp) hides pill");

        BottomPillContextHelper bpDeb = new BottomPillContextHelper();
        // Establish ROM StatusBar observation in YouTube
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, true, false, false, 1000L),
                "YouTube with StatusBar keeps pill");
        // Single transient missing-StatusBar frame during animation MUST NOT flicker hide_fs
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 1050L),
                "Single transient frame without StatusBar does NOT immediately hide_fs");
        check(bpDeb.hasPendingFullscreenConfirmation(),
                "Transient missing StatusBar arms 650ms fullscreen confirmation");
        // StatusBar returns at +450ms (Android 16/17 transition) -> animation flicker completely ignored
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 1500L),
                "Transient 450ms animation without StatusBar stays below 650ms threshold");
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, true, false, false, 1520L),
                "StatusBar returning before 650ms cancels pending hide_fs");
        check(!bpDeb.hasPendingFullscreenConfirmation(),
                "Pending fullscreen cleared on StatusBar return");
        // Genuine portrait fullscreen lasting >= 650ms confirms hide_fs
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 2000L),
                "Genuine fullscreen t=0ms waits for confirmation");
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 2660L),
                "Genuine fullscreen >= 650ms confirms hide_fs");
        // Brief same-app StatusBar blip (100ms) inside confirmed fullscreen MUST NOT flap ok <-> hide_fs
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, true, false, false, 2700L),
                "Same-app StatusBar blip t=0ms holds hide_fs inside 220ms exit hysteresis");
        check(bpDeb.hasPendingFullscreenConfirmation(),
                "Pending exit hysteresis armed for same-app StatusBar return");
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 2800L),
                "StatusBar disappearing again cancels exit hysteresis without flapping");
        // Sustained StatusBar >= 220ms cleanly exits hide_fs
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, true, false, false, 3000L),
                "Real exit starts 220ms hysteresis");
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, true, false, false, 3230L),
                "Sustained StatusBar >= 220ms cleanly exits hide_fs");
        // Instant 0ms restore on Launcher / app switch even from confirmed hide_fs
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 4000L),
                "Re-enter fullscreen t=0");
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.google.android.youtube", true, false, false, false, 4660L),
                "Re-enter fullscreen confirmed at 660ms");
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "", false, true, false, false, 4670L),
                "Returning to Launcher restores pill in 0ms");
        // Portrait game (CATEGORY_GAME) hides faster after 450ms even without ever showing StatusBar
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.supercell.clashroyale", true, false, false, true, 5000L),
                "Portrait game starts 450ms confirmation");
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.supercell.clashroyale", true, false, false, true, 5350L),
                "Portrait game still waits at 350ms");
        check(bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.supercell.clashroyale", true, false, false, true, 5460L),
                "Portrait game confirms hide_fs after 450ms");
        // Instant 0ms restore when IME opens inside portrait game
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "com.supercell.clashroyale", true, false, true, true, 5470L),
                "IME open restores portrait fullscreen state in 0ms");
        // Non-game edge-to-edge app that never showed StatusBar NEVER false-hides
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "org.telegram.messenger", true, false, false, false, 6000L),
                "Edge-to-edge non-game app never arms hide_fs");
        check(!bpDeb.evaluatePortraitImmersiveFullscreenDebounced(true, "org.telegram.messenger", true, false, false, false, 7000L),
                "Edge-to-edge non-game app stays visible past 1000ms");

        // Non-returnable system overlays (power menu / biometric HUD must never clobber app exclusion)
        check(rX300Cn.driver.isNonReturnableSystemPackage("com.vivo.systemuiplugin", cfgX300),
                "OriginOS driver treats com.vivo.systemuiplugin as non-returnable system overlay");
        check(rX300Cn.driver.isNonReturnableSystemPackage("com.vivo.fingerprintui", cfgX300),
                "OriginOS driver treats com.vivo.fingerprintui as non-returnable system overlay");
        check(r4a.driver.isNonReturnableSystemPackage("com.coloros.systemui", cfgOppoX10),
                "ColorOS driver treats com.coloros.systemui as non-returnable system overlay");
        check(!r4a.driver.isNonReturnableSystemPackage("com.vivo.systemuiplugin", cfgOppoX10),
                "ColorOS driver stays isolated from Vivo packages");
        check(r7a.driver.isNonReturnableSystemPackage("com.android.biometrics", null),
                "Generic driver treats biometric overlay as non-returnable system overlay");

        // =========================================================================
        // 6. LocalCrashLog PII Scrubbing & Own-App Crash Formatter
        // =========================================================================
        String scrubbed = LocalCrashLog.sanitizeDetail(
                "user test@mail.ru at 192.168.1.55 /storage/emulated/0/DCIM/a.jpg org.telegram.messenger -> com.kaiserdev.geminitrigger",
                200);
        check(!scrubbed.contains("test@mail.ru") && scrubbed.contains("[email]"), "Email scrubbed");
        check(!scrubbed.contains("192.168.1.55") && scrubbed.contains("[ip]"), "IPv4 scrubbed");
        check(!scrubbed.contains("/storage/emulated") && scrubbed.contains("[path]"), "Storage path scrubbed");
        check(!scrubbed.contains("org.telegram.messenger") && scrubbed.contains("[app]"), "Third-party user package masked");
        check(scrubbed.contains("com.kaiserdev.geminitrigger"), "Own package preserved");

        RuntimeException synth = new RuntimeException("boom at 10.0.0.1 for /data/user/0/com.bank.app");
        synth.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("android.view.ViewRootImpl", "performTraversals", "ViewRootImpl.java", 100),
                new StackTraceElement("k.x", "a", "SourceFile", 42),
                new StackTraceElement("com.kaiserdev.geminitrigger.GeminiPowerService", "syncBottomPillImeState", "GeminiPowerService.java", 1710)
        });
        String crashSum = LocalCrashLog.formatCrashSummary(synth);
        check(crashSum.contains("RuntimeException"), "Crash exception class captured");
        check(!crashSum.contains("10.0.0.1") && !crashSum.contains("ViewRootImpl"), "AOSP frame and IP stripped from crash");
        check(crashSum.contains("k.x.a:42"), "R8 repackaged frame preserved cleanly");
        check(crashSum.contains("GeminiPowerService.syncBottomPillImeState:1710"), "Own app frame preserved cleanly");

        // =========================================================================
        // The automatic upload scheduler was retired. Messages never enter the manual crash report.
        check(!crashSum.contains("boom at"), "Crash report omits free-form exception messages");

        // =========================================================================
        // 8. PowerButtonCycleHelper (3rd hold Jovi-behind-PowerMenu fix & guards)
        // =========================================================================
        check(PowerButtonCycleHelper.isPowerDialogTitleOrClass("VivoGlobalActionsDialogPlugin", Arrays.asList("globalactions", "powermenu")),
                "Recognizes OriginOS 7 VivoGlobalActionsDialogPlugin window title");
        check(PowerButtonCycleHelper.isPowerDialogTitleOrClass("com.oplus.systemui.ShutdownDialog", Collections.<String>emptyList()),
                "Recognizes ColorOS ShutdownDialog");
        check(!PowerButtonCycleHelper.isPowerDialogTitleOrClass("CopilotPanelWindow", Arrays.asList("globalactions", "powermenu")),
                "Does NOT misclassify CopilotPanelWindow as Power Menu");
        check(PowerButtonCycleHelper.isGenericPowerDialogPackage("com.android.systemui"),
                "Recognizes SystemUI as generic power dialog owner");
        check(!PowerButtonCycleHelper.isGenericPowerDialogPackage("com.vivo.ai.copilot"),
                "Copilot is not a generic power dialog owner");
        check(!PowerButtonCycleHelper.isGenericPowerDialogPackage("com.vivo.systemuiplugin"),
                "PowerButtonCycleHelper stays strictly free of Vivo packages");
        check(!PowerButtonCycleHelper.isGenericPowerDialogPackage("com.oplus.systemui"),
                "PowerButtonCycleHelper stays strictly free of Oplus packages");

        // Exact OriginOS 7 3rd-hold timeline (19:44:31):
        checkEq(PowerButtonCycleHelper.OccludedPollAction.WAIT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(30L, false, true, false, false, 30L, 1, 0, 0L),
                "Occluded t=30ms waits while VivoGlobalActionsDialogPlugin closes");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.WAIT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(125L, false, false, false, false, 125L, 1, 0, 0L),
                "Occluded waits during post-PowerMenu focus handover grace");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_ASSISTANT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(140L, true, false, true, true, 140L, 1, 0, 15L),
                "Occluded sends targeted BACK the instant Copilot gains focus");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.WAIT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(160L, true, false, true, true, 20L, 1, 1, 35L),
                "Occluded respects 45ms gap between assistant BACKs");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_ASSISTANT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(190L, true, false, true, true, 50L, 1, 1, 65L),
                "Occluded allows 2nd assistant BACK if Copilot stays focused");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.LAUNCH,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(220L, false, false, false, true, 30L, 1, 2, 95L),
                "Occluded launches Gemini immediately once Copilot disappears");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_POWER_DIALOG,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(230L, false, true, false, false, 230L, 1, 0, 0L),
                "Occluded retries Power Menu BACK after 220ms if still open");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.WAIT,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(420L, false, true, false, false, 230L, 2, 0, 0L),
                "Occluded caps Power Menu BACKs at 2");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.LAUNCH,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(260L, false, false, false, false, 260L, 1, 0, 125L),
                "Occluded launches without stray BACK if Copilot already closed with Power Menu");
        checkEq(PowerButtonCycleHelper.OccludedPollAction.LAUNCH,
                PowerButtonCycleHelper.evaluateOccludedDismissStep(460L, false, true, false, false, 120L, 2, 0, 0L),
                "Occluded never deadlocks past 450ms max budget");
        check(OriginOsExecutionEngine.isOriginOsTransientOverlayPackage("com.vivo.fingerprintui"),
                "OriginOS 7 com.vivo.fingerprintui ignored when tracking Power Menu dismissal");
        check(!OriginOsExecutionEngine.isOriginOsTransientOverlayPackage("com.bbk.launcher2"),
                "Launcher is NOT a transient biometric overlay");
        check(!OriginOsExecutionEngine.isOriginOsTransientOverlayPackage("com.google.android.googlequicksearchbox"),
                "Google app is NOT a transient biometric overlay");
        check(!PowerButtonCycleHelper.isGenericTransientOverlayPackage("com.vivo.udfp"),
                "Generic transient overlay helper contains no hardcoded Vivo packages");
        check(!PowerButtonCycleHelper.isGenericTransientOverlayPackage("com.oplus.smartsidebar"),
                "Generic transient overlay helper contains no hardcoded Oplus packages");
        check(OriginOsExecutionEngine.isOriginOsPowerDialogPackage("com.vivo.systemuiplugin"),
                "OriginOsExecutionEngine recognizes Vivo systemuiplugin as power dialog owner");
        check(OriginOsExecutionEngine.isBackImmunePowerDialogPackage("com.vivo.systemuiplugin"),
                "OriginOS 7 VivoShutdownActionDialog skips ignored BACK polling");
        check(!OriginOsExecutionEngine.isBackImmunePowerDialogPackage("com.android.systemui"),
                "Standard AOSP SystemUI Power Dialog keeps BACK dismissal path");

        // Post-launch residual sweep (blocks Jovi from surviving past 1150ms into false 2nd-hold Power Menu)
        check(PowerButtonCycleHelper.shouldSweepResidualAssistant(5000L, 5800L, 0, 0L, true),
                "Sweeps late-focused residual Copilot inside 950ms window");
        check(!PowerButtonCycleHelper.shouldSweepResidualAssistant(5030L, 5800L, 1, 5000L, true),
                "Respects 45ms gap between residual sweeps");
        check(PowerButtonCycleHelper.shouldSweepResidualAssistant(5050L, 5800L, 1, 5000L, true),
                "Allows 2nd residual sweep BACK after 45ms if Jovi still focused");
        check(!PowerButtonCycleHelper.shouldSweepResidualAssistant(5200L, 5800L, 2, 5090L, true),
                "Caps residual sweep at 2 BACKs");
        check(!PowerButtonCycleHelper.shouldSweepResidualAssistant(5200L, 5800L, 0, 0L, false),
                "Never sweeps when Copilot is not focused");

        // Fast manual Power Menu close + fast ~1.0s 2nd hold debounce relaxation
        checkEq(450L,
                PowerButtonCycleHelper.effectiveAssistantDebounceMs(1150L, false, true, 350L, true, false),
                "Rapid 3rd hold after manual Power Menu dismiss uses 450ms floor");
        checkEq(1150L,
                PowerButtonCycleHelper.effectiveAssistantDebounceMs(1150L, false, true, 180L, true, false),
                "Ignores fast debounce inside 300ms of Power Menu opening");
        checkEq(1150L,
                PowerButtonCycleHelper.effectiveAssistantDebounceMs(1150L, true, false, false, 0L, true, false),
                "1st->2nd hold before FloatyActivity renders keeps full 1150ms debounce");
        checkEq(750L,
                PowerButtonCycleHelper.effectiveAssistantDebounceMs(1150L, true, true, false, 0L, true, false),
                "1st->2nd hold AFTER FloatyActivity renders uses 750ms floor (eliminates 240ms Jovi flash)");

        // BottomPill vs OriginOS system_navigation_wake_up_switch conflict guard (iQOO 15 Ultra KAI-E56E-FA76)
        check(PowerButtonCycleHelper.isBottomPillAssistantConflict(5500L, true, 5000L, 0L, 0L),
                "Blocks Copilot hijack while finger is actively holding BottomPill");
        check(PowerButtonCycleHelper.isBottomPillAssistantConflict(5900L, false, 5000L, 5350L, 0L),
                "Blocks Copilot hijack inside 1400ms after BottomPill steady hold attempt");
        check(PowerButtonCycleHelper.isBottomPillAssistantConflict(6200L, false, 4500L, 4800L, 5200L),
                "Blocks Copilot hijack inside 1500ms after BottomPill CTS launch");
        check(!PowerButtonCycleHelper.isBottomPillAssistantConflict(9000L, false, 5000L, 5300L, 5350L),
                "Normal power button press after 3.6s is NOT blocked by BottomPill guard");
        check(!PowerButtonCycleHelper.isBottomPillAssistantConflict(5500L, false, 5200L, 0L, 0L),
                "Quick non-hold swipe over BottomPill does NOT block real power button");

        // CN iQOO 15 Ultra (V2546A: brand=vivo, marketName="iQOO 15 Ultra") -> OriginOsIqooDriver
        DeviceFingerprint iqoo15UltraCn = new DeviceFingerprint(
                "vivo", "vivo", "V2546A", "iQOO 15 Ultra", 37, "CN",
                "17.0", "OriginOS 7", "", "no",
                "", "", "", "", "17.85.10",
                new HashSet<String>(Arrays.asList("com.vivo.ai.copilot", "com.iqoo.ultragamemode")));
        OemDriverRegistry.ResolutionResult rIqoo15 = OemDriverRegistry.resolve(iqoo15UltraCn);
        check(rIqoo15.driver instanceof OriginOsIqooDriver,
                "CN iQOO 15 Ultra (V2546A with brand=vivo, marketName=iQOO 15 Ultra) -> OriginOsIqooDriver");
        check(rIqoo15.matchReason.startsWith("market=iqoo+"),
                "iQOO 15 Ultra matchReason reports market=iqoo+");
        checkEq(EventClassification.Kind.SCREEN_TOUCH_OVERLAY,
                rIqoo15.driver.classifyEvent("com.vivo.ai.copilot",
                        "com.vivo.ai.copilot.business.circletosearch.CircleToSearchOverlay", 32, false, cfgX300).kind,
                "Copilot CircleToSearch overlay routed to CTS instead of Gemini/Power Menu");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                rIqoo15.driver.classifyEvent("com.vivo.ai.copilot",
                        "com.vivo.ai.copilot.business.circletosearch.setting.PressTimeSettingActivity", 32, false, cfgX300).kind,
                "Copilot CircleToSearch settings activity remains ignored as settings");

        // Assistant settings widget-content & expiry guards (generic helper)
        check(!PowerButtonCycleHelper.shouldLatchAssistantSettings(true, false, "com.vivo.ai.copilot.widget.VoiceSettingButton"),
                "View widget class on CONTENT event does NOT latch assistantSettingsActive");
        check(PowerButtonCycleHelper.shouldLatchAssistantSettings(false, false, "com.vivo.ai.copilot.setting.SettingsActivity"),
                "Real SettingsActivity STATE event latches assistantSettingsActive");
        check(PowerButtonCycleHelper.shouldLatchAssistantSettings(true, true, "androidx.recyclerview.widget.RecyclerView"),
                "Active settings session extends ignore window on CONTENT events");
        check(!PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(true, 20000L, 15000L, false, true),
                "Keeps settings active while user stays inside assistant sending CONTENT events");
        check(PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(true, 20000L, 15000L, true, true),
                "Auto-expires stale assistantSettingsActive after timeout on fresh STATE overlay");
        check(PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(true, 20000L, 15000L, false, false),
                "Auto-expires stale assistantSettingsActive once active window is no longer assistant");

        // =========================================================================
        // 9. Parallel OEM Execution Engine Routing, Structural & State Isolation
        // =========================================================================
        OriginOsVivoDriver vivoDrv = new OriginOsVivoDriver();
        OriginOsIqooDriver iqooDrv = new OriginOsIqooDriver();
        ColorOsOplusDriver colorDrv = new ColorOsOplusDriver();
        GenericAndroidDriver genericDrv = new GenericAndroidDriver();

        OemExecutionEngine engVivo = OemExecutionEngineFactory.createForDriver(vivoDrv);
        OemExecutionEngine engIqoo = OemExecutionEngineFactory.createForDriver(iqooDrv);
        OemExecutionEngine engOppo = OemExecutionEngineFactory.createForDriver(colorDrv);
        OemExecutionEngine engOnePlus = OemExecutionEngineFactory.createForDriverId(colorDrv.getDriverId());
        OemExecutionEngine engRealme = OemExecutionEngineFactory.createForDriverId("coloros_oplus");
        OemExecutionEngine engPixel = OemExecutionEngineFactory.createForDriver(genericDrv);
        OemExecutionEngine engFallback = OemExecutionEngineFactory.createForDriver(null);

        check(engVivo instanceof OriginOsExecutionEngine, "Vivo routes strictly to OriginOsExecutionEngine");
        checkEq(OemExecutionEngine.ENGINE_ORIGINOS, engVivo.getEngineId(), "Vivo engineId is originos");
        check(engIqoo instanceof OriginOsExecutionEngine, "iQOO routes strictly to OriginOsExecutionEngine");
        check(engVivo != engIqoo, "Each factory call returns an isolated engine instance");
        check(engOppo instanceof ColorOsExecutionEngine, "OPPO routes strictly to ColorOsExecutionEngine");
        checkEq(OemExecutionEngine.ENGINE_COLOROS, engOppo.getEngineId(), "ColorOS engineId is coloros");
        check(engOnePlus instanceof ColorOsExecutionEngine, "OnePlus routes strictly to ColorOsExecutionEngine");
        check(engRealme instanceof ColorOsExecutionEngine, "Realme routes strictly to ColorOsExecutionEngine");
        check(engPixel instanceof GenericExecutionEngine, "Pixel/Xiaomi/stock routes strictly to GenericExecutionEngine");
        checkEq(OemExecutionEngine.ENGINE_GENERIC, engPixel.getEngineId(), "Generic engineId is generic");
        check(engFallback instanceof GenericExecutionEngine, "Null driver falls back safely to GenericExecutionEngine");

        // Zero inheritance between the 3 parallel engines
        checkEq(Object.class, OriginOsExecutionEngine.class.getSuperclass(), "OriginOsExecutionEngine extends Object directly");
        checkEq(Object.class, ColorOsExecutionEngine.class.getSuperclass(), "ColorOsExecutionEngine extends Object directly");
        checkEq(Object.class, GenericExecutionEngine.class.getSuperclass(), "GenericExecutionEngine extends Object directly");
        check(!OriginOsExecutionEngine.class.isAssignableFrom(ColorOsExecutionEngine.class),
                "ColorOsExecutionEngine does NOT inherit from OriginOsExecutionEngine");
        check(!ColorOsExecutionEngine.class.isAssignableFrom(OriginOsExecutionEngine.class),
                "OriginOsExecutionEngine does NOT inherit from ColorOsExecutionEngine");

        // Driver-owned Keep-Alive shield default (zero DRIVER_COLOROS_OPLUS check in GeminiPowerService)
        check(!vivoDrv.isKeepAliveShieldDefaultOn(), "Vivo Keep-Alive shield defaults OFF");
        check(!iqooDrv.isKeepAliveShieldDefaultOn(), "iQOO Keep-Alive shield defaults OFF");
        check(colorDrv.isKeepAliveShieldDefaultOn(), "ColorOS Keep-Alive shield defaults ON");
        check(!genericDrv.isKeepAliveShieldDefaultOn(), "Generic Keep-Alive shield defaults OFF");

        // Mutual state independence between OriginOS, ColorOS and Generic engine instances
        engVivo.onCtsSessionLaunched(10_000L, "bottom_pill_overlay");
        engVivo.setLastCtsStatus("cts_verified_ok");
        engOppo.setLastCtsStatus("dismissing_overlay");
        checkEq("cts_verified_ok", engVivo.getLastCtsStatus(), "OriginOS CTS status remains isolated");
        checkEq("dismissing_overlay", engOppo.getLastCtsStatus(), "ColorOS CTS status remains isolated");
        checkEq("idle", engPixel.getLastCtsStatus(), "Generic CTS status remains untouched");

        // ColorOS & Generic safely ignore OriginOS-only callbacks
        engOppo.onAudioRecordingChanged(null);
        engOppo.onDirectDoublePowerBridge(null);
        engPixel.onAudioRecordingChanged(null);
        engPixel.onDirectDoublePowerBridge(null);
        checkEq(0, engOppo.getBottomPillReturnRestoreCount(), "ColorOS has zero QuickStep restore count");
        checkEq(0, engPixel.getBottomPillReturnRestoreCount(), "Generic has zero QuickStep restore count");

        // Strict cross-OEM package boundaries inside engines
        check(OriginOsExecutionEngine.isOriginOsPowerDialogPackage("com.vivo.frameworkui"),
                "OriginOS recognizes com.vivo.frameworkui power dialog");
        check(OriginOsExecutionEngine.isOriginOsPowerDialogPackage("com.vivo.globalactions"),
                "OriginOS recognizes com.vivo.globalactions power dialog");
        check(!OriginOsExecutionEngine.isOriginOsPowerDialogPackage("com.oplus.systemui"),
                "OriginOS ignores com.oplus.systemui");
        check(!OriginOsExecutionEngine.isOriginOsPowerDialogPackage("com.coloros.systemui"),
                "OriginOS ignores com.coloros.systemui");
        check(!OriginOsExecutionEngine.isOriginOsTransientOverlayPackage("com.oplus.smartsidebar"),
                "OriginOS ignores com.oplus.smartsidebar");

        check(ColorOsExecutionEngine.isColorOsPowerDialogPackage("com.oplus.systemui"),
                "ColorOS recognizes com.oplus.systemui power dialog");
        check(ColorOsExecutionEngine.isColorOsPowerDialogPackage("com.coloros.systemui"),
                "ColorOS recognizes com.coloros.systemui power dialog");
        check(!ColorOsExecutionEngine.isColorOsPowerDialogPackage("com.vivo.systemuiplugin"),
                "ColorOS ignores com.vivo.systemuiplugin");
        check(!ColorOsExecutionEngine.isColorOsPowerDialogPackage("com.vivo.frameworkui"),
                "ColorOS ignores com.vivo.frameworkui");
        check(ColorOsExecutionEngine.isColorOsTransientOverlayPackage("com.oplus.smartsidebar"),
                "ColorOS recognizes com.oplus.smartsidebar transient overlay");
        check(ColorOsExecutionEngine.isColorOsTransientOverlayPackage("com.oplus.biometrics"),
                "ColorOS recognizes com.oplus.biometrics transient overlay");
        check(!ColorOsExecutionEngine.isColorOsTransientOverlayPackage("com.vivo.udfp"),
                "ColorOS ignores com.vivo.udfp");

        // OriginOS 1st -> 2nd (fast 750ms) -> 3rd (instant over back-immune Power Menu) parity trace
        checkEq(OriginOsExecutionEngine.HoldOutcome.DIRECT_GEMINI,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        53_185L, 0L, 0L, 1150L, true, false, false, false, 0L, false, true, false, ""),
                "OriginOS 1st hold -> DIRECT_GEMINI");
        checkEq(OriginOsExecutionEngine.HoldOutcome.IGNORE_DEBOUNCE,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        53_700L, 53_185L, 53_185L, 1150L, true, true, true, false, 0L, false, true, false, ""),
                "OriginOS duplicate inside 750ms -> IGNORE_DEBOUNCE");
        checkEq(OriginOsExecutionEngine.HoldOutcome.IGNORE_DEBOUNCE,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        54_085L, 53_185L, 53_185L, 1150L, true, false, false, false, 0L, false, true, false, ""),
                "OriginOS 2nd hold at 900ms before Floaty renders -> IGNORE_DEBOUNCE");
        checkEq(OriginOsExecutionEngine.HoldOutcome.SECOND_HOLD_POWER_DIALOG,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        54_274L, 53_185L, 53_185L, 1150L, true, true, true, false, 0L, false, true, false, ""),
                "OriginOS 2nd hold at 1089ms after Floaty -> SECOND_HOLD_POWER_DIALOG");
        checkEq(OriginOsExecutionEngine.HoldOutcome.INSTANT_OVER_BACK_IMMUNE_POWER_DIALOG,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        56_153L, 54_274L, 0L, 1150L, true, false, false, true, 54_378L, true, false, true, "com.vivo.systemuiplugin"),
                "OriginOS 3rd hold over VivoShutdownActionDialog -> INSTANT_OVER_BACK_IMMUNE_POWER_DIALOG");
        checkEq(OriginOsExecutionEngine.HoldOutcome.OCCLUDED_BACK_DISMISS,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        56_153L, 54_274L, 0L, 1150L, true, false, false, true, 54_378L, true, false, true, "com.android.systemui"),
                "OriginOS 3rd hold over AOSP SystemUI Power Dialog -> OCCLUDED_BACK_DISMISS");
        checkEq(OriginOsExecutionEngine.HoldOutcome.DIRECT_GEMINI,
                OriginOsExecutionEngine.evaluatePowerHoldDecision(
                        54_800L, 54_274L, 0L, 1150L, true, false, false, true, 54_378L, false, true, false, ""),
                "OriginOS rapid 3rd hold (526ms) after manual Power Menu dismiss -> DIRECT_GEMINI");

        // ColorOS independent 1st -> 2nd -> 3rd state machine (BACK-dismissible Power Menu) & residual wallet guard
        checkEq(ColorOsExecutionEngine.HoldOutcome.DIRECT_GEMINI,
                ColorOsExecutionEngine.evaluateColorOsHoldAction(
                        10_000L, 0L, 0L, 1150L, true, false, false, false, 0L, false, true, false),
                "ColorOS 1st hold -> DIRECT_GEMINI");
        checkEq(ColorOsExecutionEngine.HoldOutcome.SECOND_HOLD_POWER_DIALOG,
                ColorOsExecutionEngine.evaluateColorOsHoldAction(
                        11_050L, 10_000L, 10_000L, 1150L, true, true, true, false, 0L, false, true, false),
                "ColorOS 2nd hold at 1050ms after Floaty -> SECOND_HOLD_POWER_DIALOG");
        checkEq(ColorOsExecutionEngine.HoldOutcome.DISMISS_POWER_MENU_THEN_GEMINI,
                ColorOsExecutionEngine.evaluateColorOsHoldAction(
                        13_000L, 11_050L, 0L, 1150L, true, false, false, true, 11_120L, true, false, true),
                "ColorOS 3rd hold over ColorOS Power Menu -> DISMISS_POWER_MENU_THEN_GEMINI");
        check(ColorOsExecutionEngine.shouldDismissResidualWallet(20_100L, 21_500L, 0L, false),
                "ColorOS dismisses residual wallet inside CTS exit cooldown");
        check(!ColorOsExecutionEngine.shouldDismissResidualWallet(20_250L, 21_500L, 20_100L, false),
                "ColorOS spaces residual wallet BACKs by >= 260ms");
        check(ColorOsExecutionEngine.shouldDismissResidualWallet(20_360L, 21_500L, 20_100L, false),
                "ColorOS allows residual wallet BACK once 260ms elapsed");
        check(!ColorOsExecutionEngine.shouldDismissResidualWallet(20_400L, 21_500L, 20_100L, true),
                "ColorOS never sends residual wallet BACK while Google Floaty is visible");
        check(!ColorOsExecutionEngine.shouldDismissResidualWallet(22_000L, 21_500L, 0L, false),
                "ColorOS stops residual wallet cleanup after exit cooldown expires");

        // =========================================================================
        // 10. Production Profile Regressions (Profile v1.1)
        // =========================================================================
        System.out.println("=== 10. Production Profile Regressions (Profile v1.1 + Multi-OEM Fixes) ===");

        // 10a. Real live OPPO flagship model codes (PLG110, PMX110, CPH2913) match Snap Key override
        DeviceFingerprint oppoPlg110 = fp("OPPO", "OPPO", "PLG110", 36, "CN", "", "", "", "V17.0.0", "", "17.82.12", "com.heytap.speechassist");
        DeviceFingerprint oppoPmx110 = fp("OPPO", "OPPO", "PMX110", 37, "CN", "", "", "", "V17.0.0", "", "17.82.15", "com.heytap.speechassist");
        DeviceFingerprint oppoCph2913 = fp("OPPO", "OPPO", "CPH2913", 37, "GLOBAL", "", "", "", "V17.0.0", "", "17.82.15", "com.oplus.battery");
        for (DeviceFingerprint oppoFp : new DeviceFingerprint[]{oppoPlg110, oppoPmx110, oppoCph2913}) {
            OemDriverRegistry.ResolutionResult rOppo = OemDriverRegistry.resolve(oppoFp);
            check(rOppo.driver instanceof ColorOsOplusDriver, "OPPO " + oppoFp.model + " -> ColorOsOplusDriver");
            EffectiveDriverConfig cfgOppo = ProfileMerger.merge(
                    bundledJson, "bundled", rOppo.driver.getDriverId(), rOppo.driver.getDefaultProfileSection(), oppoFp);
            check(cfgOppo.appliedOverrides.contains("oppo_find_x9_x10_snap_key"),
                    "OPPO " + oppoFp.model + " matched oppo_find_x9_x10_snap_key override");
            checkEq(75L, cfgOppo.assistantSettleMs, "OPPO " + oppoFp.model + " assistantSettleMs=75");
            checkEq(210L, rOppo.driver.getWalletDismissPolicy(1, true, cfgOppo).settleDelayMs,
                    "OPPO " + oppoFp.model + " WalletDismissPolicy.settleDelayMs=210");
        }

        // 10b. Real live Vivo Global V2562 matches vivo_x500_global_originos7 override
        DeviceFingerprint vivoV2562Global = fp("vivo", "vivo", "V2562", 37, "GLOBAL", "17.0", "OriginOS 7", "yes", "", "", "17.82.12", "com.vivo.ai.copilot");
        OemDriverRegistry.ResolutionResult rV2562 = OemDriverRegistry.resolve(vivoV2562Global);
        EffectiveDriverConfig cfgV2562 = ProfileMerger.merge(
                bundledJson, "bundled", rV2562.driver.getDriverId(), rV2562.driver.getDefaultProfileSection(), vivoV2562Global);
        check(cfgV2562.appliedOverrides.contains("vivo_x500_global_originos7"),
                "Vivo Global V2562 matched vivo_x500_global_originos7 override");
        checkEq(35L, cfgV2562.assistantSettleMs, "Vivo Global V2562 assistantSettleMs=35");

        // 10c. Extended Google App 17.80+ micViewIds loaded in Profile v1.1
        check(cfgX300.micViewIds.contains("com.google.android.googlequicksearchbox:id/assistant_robin_voice_button"),
                "Profile v1.1 includes assistant_robin_voice_button");
        check(cfgX300.micViewIds.contains("com.google.android.googlequicksearchbox:id/assistant_robin_input_voice_button"),
                "Profile v1.1 includes assistant_robin_input_voice_button");
        check(cfgX300.micViewIds.contains("com.google.android.googlequicksearchbox:id/assistant_robin_floaty_mic_button"),
                "Profile v1.1 includes assistant_robin_floaty_mic_button");

        // 10d. LocalCrashLog hide_fs flapping detector (normal hide_fs silent; >=3 in 12s -> flap_fs)
        LocalCrashLog.resetHideFsFlapTrackerForTest();
        check(!LocalCrashLog.recordHideFsAndCheckFlapping(10_000L), "1st hide_fs is normal, not flapping");
        check(!LocalCrashLog.recordHideFsAndCheckFlapping(13_000L), "2nd hide_fs in 3s is not flapping yet");
        check(LocalCrashLog.recordHideFsAndCheckFlapping(18_000L), "3rd hide_fs inside 12s triggers flap_fs");
        check(!LocalCrashLog.recordHideFsAndCheckFlapping(35_000L), "hide_fs after 12s window resets cleanly");
        LocalCrashLog.resetHideFsFlapTrackerForTest();

        // 10e. RemoteProfileManager exponential failure backoff (prevents 10-min retry storms)
        checkEq(0L, RemoteProfileManager.computeFailureBackoffMs(0), "failStreak=0 -> 0ms backoff");
        checkEq(15L * 60_000L, RemoteProfileManager.computeFailureBackoffMs(1), "failStreak=1 -> 15m backoff");
        checkEq(45L * 60_000L, RemoteProfileManager.computeFailureBackoffMs(2), "failStreak=2 -> 45m backoff");
        checkEq(2L * 60L * 60_000L, RemoteProfileManager.computeFailureBackoffMs(3), "failStreak=3 -> 2h backoff");
        checkEq(6L * 60L * 60_000L, RemoteProfileManager.computeFailureBackoffMs(4), "failStreak=4 -> 6h backoff");
        checkEq(6L * 60L * 60_000L, RemoteProfileManager.computeFailureBackoffMs(9), "failStreak=9 caps at 6h backoff");

        // 10f. VoiceAssistInvoker VIS guards (GSA accepted; empty VIS + bard activity rejected so GSA VIS restores)
        check(VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService", ""),
                "GSA VIS accepted");
        check(VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "com.google.android.apps.bard/.service.BardVoiceInteractionService", ""),
                "Explicit Bard VoiceInteractionService accepted");
        check(!VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "", "com.google.android.apps.bard/.shellapp.BardEntryPointActivity"),
                "Empty VIS with Bard Activity rejected so TriggerActivity restores GsaVoiceInteractionService");
        check(VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "", "com.google.android.googlequicksearchbox/.VoiceSearchActivity"),
                "Empty VIS with GSA assistant accepted");
        check(!VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "com.vivo.ai.copilot/.service.CopilotVoiceInteractionService",
                "com.google.android.googlequicksearchbox/.Assist"),
                "Active Vivo Copilot VIS rejected even when assistant mentions Google");
        check(!VoiceAssistInvoker.isGoogleVoiceInteractionValue(
                "com.heytap.speechassist/.BreenoVoiceService", ""),
                "Active ColorOS Breeno VIS rejected");

        check(VoiceAssistInvoker.canTemporarilyReplaceGoogleService(
                "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService"),
                "ChatGPT power panel can temporarily use Google's VIS slot");
        check(!VoiceAssistInvoker.canTemporarilyReplaceGoogleService(null)
                && !VoiceAssistInvoker.canTemporarilyReplaceGoogleService(""),
                "ChatGPT panel leaves an unset Android voice service untouched");
        check(!VoiceAssistInvoker.canTemporarilyReplaceGoogleService(
                "com.openai.chatgpt/com.openai.feature.assistant.impl.AssistantVoiceInteractionService"),
                "Already-selected ChatGPT must not be reverted to Google on dismissal");
        check(!VoiceAssistInvoker.canTemporarilyReplaceGoogleService("com.vivo.ai.copilot/.Service")
                && !VoiceAssistInvoker.canTemporarilyReplaceGoogleService("com.yandex.aliceapp/.Service"),
                "Never replace Jovi or Alice for a ChatGPT power hold");
        check(!VoiceAssistInvoker.canTemporarilyReplaceGoogleService(
                "other.assistant/com.google.android.googlequicksearchbox.VoiceInteractionService"),
                "Matching a class name alone must not replace another assistant");
        check(!VoiceAssistInvoker.canTemporarilyReplaceGoogleService("com.google.android.apps.bard/.MainActivity"),
                "A launcher activity cannot be restored as a voice service");

        // 10g. Pre-release audit regressions: safe mic contentDescription guard, manual sync bypass, cache precedence, strict modelRegex
        check(GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Микрофон", cfgX300.listeningKeywords),
                "Idle Russian 'Микрофон' accepted");
        check(GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Microphone", cfgX300.listeningKeywords),
                "Idle English 'Microphone' accepted");
        check(GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Голосовой ввод", cfgX300.listeningKeywords),
                "Idle 'Голосовой ввод' accepted");
        check(!GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Отключить микрофон", cfgX300.listeningKeywords),
                "Active 'Отключить микрофон' rejected so mic is never toggled off");
        check(!GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Mute microphone", cfgX300.listeningKeywords),
                "Active 'Mute microphone' rejected");
        check(!GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Остановить запись", cfgX300.listeningKeywords),
                "Active 'Остановить запись' rejected");
        check(!GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Listening", cfgX300.listeningKeywords),
                "Active 'Listening' rejected");
        check(!GoogleVoiceSessionHelper.isSafeMicButtonContentDesc("Нажмите на микрофон чтобы начать диктовку длинной подсказки", cfgX300.listeningKeywords),
                "Long instructional banner rejected");

        long nowT = 1_800_000_000_000L;
        check(RemoteProfileManager.shouldSkipSync(false, nowT, nowT - 60_000L, 0L, 0),
                "Background sync skipped inside 6h cache window");
        check(!RemoteProfileManager.shouldSkipSync(true, nowT, nowT - 60_000L, 0L, 0),
                "Manual UI sync ALWAYS bypasses 6h cache window");
        check(RemoteProfileManager.shouldSkipSync(false, nowT, 0L, nowT - 5L * 60_000L, 2),
                "Background sync respects 45m failure backoff on streak=2");
        check(!RemoteProfileManager.shouldSkipSync(true, nowT, 0L, nowT - 5L * 60_000L, 4),
                "Manual UI sync ALWAYS bypasses 6h failure backoff");
        check(!RemoteProfileManager.shouldSkipSync(false, nowT, 0L, nowT - 16L * 60_000L, 1),
                "Background sync resumes once 15m streak=1 backoff expires");
        check(!RemoteProfileManager.shouldPreferCachedOverBundled("1.0", "1.1"),
                "Bundled v1.1 supersedes stale v1.0 cloud cache after APK upgrade");
        check(RemoteProfileManager.shouldPreferCachedOverBundled("1.1", "1.1"),
                "Matching cloud v1.1 takes precedence over bundled v1.1");
        check(RemoteProfileManager.shouldPreferCachedOverBundled("1.2", "1.1"),
                "Newer cloud v1.2 takes precedence over bundled v1.1");

        // Strict modelRegex negative checks (no false matches on unrelated model codes)
        DeviceFingerprint oppoFindX90Fake = fp("OPPO", "OPPO", "Find X90", 37, "CN", "", "", "", "V17.0.0", "", "17.82.15");
        DeviceFingerprint oppoPmx1100Fake = fp("OPPO", "OPPO", "PMX1100", 37, "CN", "", "", "", "V17.0.0", "", "17.82.15");
        DeviceFingerprint vivoV25620Fake = fp("vivo", "vivo", "V25620", 37, "GLOBAL", "17.0", "OriginOS 7", "yes", "", "", "17.82.15");
        check(!ProfileMerger.merge(bundledJson, "bundled", "coloros_oplus",
                r4a.driver.getDefaultProfileSection(), oppoFindX90Fake).appliedOverrides.contains("oppo_find_x9_x10_snap_key"),
                "OPPO Find X90 does NOT falsely match Find X9/X10 Snap Key regex");
        check(!ProfileMerger.merge(bundledJson, "bundled", "coloros_oplus",
                r4a.driver.getDefaultProfileSection(), oppoPmx1100Fake).appliedOverrides.contains("oppo_find_x9_x10_snap_key"),
                "OPPO PMX1100 does NOT falsely match PMX110 Snap Key regex");
        check(!ProfileMerger.merge(bundledJson, "bundled", "originos_vivo",
                r2a.driver.getDefaultProfileSection(), vivoV25620Fake).appliedOverrides.contains("vivo_x500_global_originos7"),
                "Vivo V25620 does NOT falsely match V2562 regex");

        for (int action : new int[]{GeminiPowerService.ACTION_CHATGPT, GeminiPowerService.ACTION_ALICE,
                GeminiPowerService.ACTION_PERPLEXITY, GeminiPowerService.ACTION_GEMINI}) {
            checkEq(action, GeminiPowerService.voiceShortcutAction(action), "Voice shortcut follows " + action);
        }
        for (int action : new int[]{GeminiPowerService.ACTION_LOCK_SCREEN, GeminiPowerService.ACTION_SCREENSHOT,
                GeminiPowerService.ACTION_CTS, GeminiPowerService.ACTION_CLEAR_CLIPBOARD, -1, 150}) {
            checkEq(GeminiPowerService.ACTION_GEMINI, GeminiPowerService.voiceShortcutAction(action),
                    "Voice shortcut never runs unrelated power action " + action);
        }
        for (String source : new String[]{"power_hold", "home_voice", "widget", "tile_voice"}) {
            check(GeminiPowerService.useChatGptPanel(source, false), "Power panel available for " + source);
            check(!GeminiPowerService.useChatGptPanel(source, true), "Direct ChatGPT voice for " + source);
        }
        for (String source : new String[]{null, "back_tap", "power_wallet", "bottom_pill", "vtouch"}) {
            check(!GeminiPowerService.useChatGptPanel(source, false), "Gesture never takes VIS " + source);
            check(!GeminiPowerService.useChatGptPanel(source, true), "Gesture stays direct " + source);
        }
        check(GeminiPowerService.useLockedChatGptVoice("power_hold"), "Locked ChatGPT voice allowed from power_hold");
        check(GeminiPowerService.useLockedChatGptVoice("tile_voice"), "Locked ChatGPT voice allowed from tile_voice");
        for (String source : new String[]{null, "", "widget", "home_voice", "back_tap", "bottom_pill",
                "bottom_pill_overlay", "power_direct_zero_flash", "voice_interaction_service"}) {
            check(!GeminiPowerService.useLockedChatGptVoice(source), "Locked ChatGPT voice blocks source " + source);
        }

        final String gptVis = "com.openai.chatgpt/com.openai.feature.assistant.impl.AssistantVoiceInteractionService";
        final String gsaVis = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
        check(VoiceAssistInvoker.isChatGptVoiceInteractionValue(gptVis), "Recognizes ChatGPT VIS");
        check(!VoiceAssistInvoker.isChatGptVoiceInteractionValue("com.openai.chatgpt/"), "Rejects empty ChatGPT component");
        check(!VoiceAssistInvoker.isChatGptVoiceInteractionValue("com.openai.chatgpt.fake/.Svc"), "Rejects lookalike ChatGPT package");
        check(!VoiceAssistInvoker.isChatGptVoiceInteractionValue(gsaVis), "Google VIS is not ChatGPT");
        check(!VoiceAssistInvoker.isChatGptVoiceInteractionValue(null), "Null VIS is not ChatGPT");

        check(ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, gptVis, gptVis),
                "KEYCODE_ASSIST safe when both VIS and assistant are ChatGPT");
        check(ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, null, gptVis),
                "KEYCODE_ASSIST safe when VIS is ChatGPT and assistant is null");
        check(ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, "", gptVis),
                "KEYCODE_ASSIST safe when VIS is ChatGPT and assistant is empty");
        check(ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, "null", gptVis),
                "KEYCODE_ASSIST safe when VIS is ChatGPT and assistant is literal null");
        check(ChatGptLockedVoice.isAssistKeySafeForChatGpt(
                "com.openai.chatgpt/.AssistantService",
                "com.openai.chatgpt/.AssistantProxyActivity",
                "com.openai.chatgpt/com.openai.chatgpt.AssistantService"),
                "KEYCODE_ASSIST normalizes short component form");
        check(!ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, gsaVis, gptVis),
                "KEYCODE_ASSIST blocked when assistant is still Google (prevents silent no-op / wrong assistant)");
        check(!ChatGptLockedVoice.isAssistKeySafeForChatGpt(gsaVis, gptVis, gptVis),
                "KEYCODE_ASSIST blocked when VIS is Google");
        check(!ChatGptLockedVoice.isAssistKeySafeForChatGpt(gptVis, "com.vivo.ai.copilot/.Svc", gptVis),
                "KEYCODE_ASSIST blocked when assistant is Jovi");

        String cmd = ChatGptLockedVoice.buildAssistKeyShellCommand(gptVis);
        check(cmd != null && cmd.contains("voice_interaction_service")
                && cmd.contains("secure assistant")
                && cmd.contains("input keyevent 219")
                && cmd.contains(gptVis),
                "Shell assist-key command verifies both VIS and assistant before keyevent 219");
        String shortCmd = ChatGptLockedVoice.buildAssistKeyShellCommand("com.openai.chatgpt/.AssistantService");
        check(shortCmd != null && shortCmd.contains("'com.openai.chatgpt/com.openai.chatgpt.AssistantService'|'com.openai.chatgpt/.AssistantService'"),
                "Shell assist-key command matches both full and short component forms");
        check(ChatGptLockedVoice.buildAssistKeyShellCommand(gsaVis) == null,
                "Shell assist-key builder rejects non-ChatGPT component");
        check(ChatGptLockedVoice.buildAssistKeyShellCommand("com.openai.chatgpt/a;id") == null,
                "Shell assist-key builder rejects shell metacharacters");
        check(ChatGptLockedVoice.buildAssistKeyShellCommand(null) == null,
                "Shell assist-key builder rejects null");
        AttachmentWindow picker = new AttachmentWindow();
        check(!picker.keepSession("com.bbk.launcher2", 100), "Normal dismissal restores VIS");
        for (String p : new String[]{"com.android.filemanager", "com.android.photopicker",
                "com.google.android.documentsui", "com.oplus.filemanager", "com.android.providers.media.module"}) {
            picker.clear();
            check(picker.keepSession(p, 0), "Session survives " + p);
            check(picker.keepSession(p, 45000), "Long file selection allowed");
            check(picker.keepSession(null, 46000), "Return animation grace");
            check(!picker.keepSession("com.bbk.launcher2", 47500), "User went home instead");
            check(!picker.keepSession(p, 300100), "Bound stale sessions");
        }
        picker.clear();
        check(!picker.awaitingReturn(), "No lingering picker on next invocation");
        check(!picker.keepSession("com.android.filemanager.fake", 0), "Reject lookalike packages");
        check(FirmwareTerms.search("").size() >= 35, "Dictionary contents");
        checkEq("自启动", FirmwareTerms.search(" Авто-запуск ").get(0).zh, "Autostart RU");
        checkEq("Уведомления", FirmwareTerms.search("通知管理").get(0).ru, "Notification CN");
        checkEq("Запретить", FirmwareTerms.search("不允许").get(0).ru, "Disallow is not allow");
        checkEq("谷歌基础服务", FirmwareTerms.search("gMs").get(0).zh, "GMS aliases");
        check(FirmwareTerms.search("!?!").isEmpty(), "Empty normalized search is not a match");

        // =========================================================================
        // 13. Vivo Offline Large Models & BlueLM Power-Button Settings Protection
        // =========================================================================
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.BigModelDetailActivity", 32, false, cfgX300).kind,
                "BigModelDetailActivity stays ignored as settings");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.EraseModelActivity", 32, false, cfgX300).kind,
                "EraseModelActivity stays ignored as settings");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.PowerKeyWakeupActivity", 32, false, cfgX300).kind,
                "PowerKeyWakeupActivity (X300 Pro / X500 Pro Max) stays ignored as settings");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.BlueLmWakeupOverlay", 32, false, cfgX300).kind,
                "0.5s BlueLmWakeupOverlay is STILL intercepted as overlay");
        check(OriginOsExecutionEngine.isVivoSettingsOrAiHubPackage("com.android.settings"),
                "Android Settings recognized as settings hub");
        check(OriginOsExecutionEngine.isVivoSettingsOrAiHubPackage("com.vivo.aiengine"),
                "Vivo AI Engine recognized as AI settings hub");
        check(!OriginOsExecutionEngine.isVivoSettingsOrAiHubPackage("org.telegram.messenger"),
                "Normal user app is NOT a settings hub");
        check(OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Большие модели ИИ-сервисов"),
                "Matches RU Large AI Models title");
        check(OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Большая модель удаления объектов с изображений"),
                "Matches RU Offline Image Eraser model");
        check(OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Мультимодальная большая модель"),
                "Matches RU Multimodal Large Model");
        check(OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Using the power button"),
                "Matches EN Using the power button toggle");
        check(OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Power button wake-up"),
                "Matches EN Power button wake-up menu");
        check(!OriginOsExecutionEngine.matchesOfflineModelOrPowerSettingsText("Слушаю вас..."),
                "Does NOT falsely match normal voice listening overlay");
        checkEq(EventClassification.Kind.NONE,
                vivoDrv.classifyEvent("com.vivo.ai.gptagent", "android.widget.FrameLayout", 2048, false, cfgX300).kind,
                "com.vivo.ai.gptagent (offline LLM downloader) is NEVER hijacked as assistant overlay");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.business.settings.activity.LocalAlgoDetailActivity", 32, false, cfgX300).kind,
                "OriginOS 7 LocalAlgoDetailActivity stays ignored as settings");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_SETTINGS,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.business.settings.activity.ButtonWakeSettingActivity", 32, false, cfgX300).kind,
                "OriginOS 7 ButtonWakeSettingActivity stays ignored as settings");
        checkEq(EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY,
                vivoDrv.classifyEvent("com.vivo.ai.copilot", "com.vivo.ai.copilot.floating.dialog.AbstractDialog", 32, false, cfgX300).kind,
                "OriginOS 7 0.5s power-hold AbstractDialog is STILL intercepted immediately");
        check(OriginOsExecutionEngine.isVivoSettingsOrOfflineModelsClass("com.vivo.gallery", "com.android.gallery3d.vivo.OfflineAIServiceSettingActivity"),
                "Gallery OfflineAIServiceSettingActivity arms settings race guard");
        check(OriginOsExecutionEngine.isGenericOrEmptyClassName("active_root")
                        && OriginOsExecutionEngine.isGenericOrEmptyClassName("android.widget.FrameLayout")
                        && !OriginOsExecutionEngine.isGenericOrEmptyClassName("com.vivo.ai.copilot.floating.dialog.AbstractDialog"),
                "Race guard defers only generic/empty classes, never real AbstractDialog");

        // 10k. v6.5.2 5-Mode Eco AccessibilityService Profile
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_OFF,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(false, false, true, true),
                "Master OFF always selects A11Y_MODE_OFF");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_BLACKLISTED,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, true, true, true),
                "Blacklisted app always selects A11Y_MODE_BLACKLISTED");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_SCREEN_OFF_SLEEP,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, false, false, false),
                "Screen OFF idle selects A11Y_MODE_SCREEN_OFF_SLEEP (0 AOD/clock wakeups)");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_ECO_IDLE,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, false, true, false),
                "Screen ON idle selects A11Y_MODE_ECO_IDLE (no global CONTENT_CHANGED storm)");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_BOOST_ACTIVE,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, false, true, true),
                "Active voice/CTS/automation selects A11Y_MODE_BOOST_ACTIVE");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_BOOST_ACTIVE,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, false, false, true),
                "Active lockscreen voice boost works even when screen was off");

        // 10l. v6.8.0 IconBadgeEngine (Telegram/Messenger unread counters, group dedup, SMS mute & label matching)
        java.util.List<com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord> badgeRecs =
                new java.util.ArrayList<com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord>();
        // Telegram: 2 child chats (MessagingStyle 2 + 3 msgs) + 1 group summary claiming 5 -> must dedup summary = 5
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "org.telegram.messenger", "tg_grp", false, false, 0, 2, 0));
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "org.telegram.messenger", "tg_grp", false, false, 0, 3, 0));
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "org.telegram.messenger", "tg_grp", true, false, 5, 0, 0));
        // Telegram ongoing VoIP/media notification must be ignored
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "org.telegram.messenger", "tg_call", false, true, 1, 0, 0));
        // WhatsApp: standalone group summary without child rows -> keeps summary count (4)
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "com.whatsapp", "wa_grp", true, false, 4, 0, 0));
        // Gmail: InboxStyle with 6 lines
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "com.google.android.gm", "", false, false, 0, 0, 6));
        // SMS: 1 regular unread notification
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "com.android.mms", "", false, false, 0, 0, 0));
        // Ongoing foreground service (e.g. VPN) must produce zero entry
        badgeRecs.add(new com.kaiserdev.geminitrigger.IconBadgeEngine.NotifRecord(
                "com.example.vpn", "", false, true, 1, 0, 0));

        java.util.Map<String, Integer> counts =
                com.kaiserdev.geminitrigger.IconBadgeEngine.computeUnreadCounts(badgeRecs);
        checkEq(Integer.valueOf(5), counts.get("org.telegram.messenger"),
                "Telegram MessagingStyle children (2+3) dedup group summary & skip ongoing call = 5");
        checkEq(Integer.valueOf(4), counts.get("com.whatsapp"),
                "Standalone group summary without children keeps explicit count = 4");
        checkEq(Integer.valueOf(6), counts.get("com.google.android.gm"),
                "Gmail InboxStyle 6 lines = 6");
        checkEq(Integer.valueOf(1), counts.get("com.android.mms"),
                "Single regular SMS notification = 1");
        check(!counts.containsKey("com.example.vpn"),
                "Ongoing foreground service notification is excluded");

        checkEq("", com.kaiserdev.geminitrigger.IconBadgeEngine.formatBadgeText(0,
                com.kaiserdev.geminitrigger.IconBadgeEngine.STYLE_NUMBER), "formatBadgeText(0) is empty");
        checkEq("7", com.kaiserdev.geminitrigger.IconBadgeEngine.formatBadgeText(7,
                com.kaiserdev.geminitrigger.IconBadgeEngine.STYLE_NUMBER), "formatBadgeText(7) is 7");
        checkEq("99", com.kaiserdev.geminitrigger.IconBadgeEngine.formatBadgeText(99,
                com.kaiserdev.geminitrigger.IconBadgeEngine.STYLE_NUMBER), "formatBadgeText(99) is 99");
        checkEq("99+", com.kaiserdev.geminitrigger.IconBadgeEngine.formatBadgeText(120,
                com.kaiserdev.geminitrigger.IconBadgeEngine.STYLE_NUMBER), "formatBadgeText(120) caps at 99+");
        checkEq("", com.kaiserdev.geminitrigger.IconBadgeEngine.formatBadgeText(5,
                com.kaiserdev.geminitrigger.IconBadgeEngine.STYLE_DOT), "STYLE_DOT returns empty label");
        checkEq("telegram", com.kaiserdev.geminitrigger.IconBadgeEngine.normalizeIconLabel(" \u00A0Telegram\u200B "),
                "normalizeIconLabel strips NBSP, ZWSP and lowercases");
        checkEq("вконтакте", com.kaiserdev.geminitrigger.IconBadgeEngine.normalizeIconLabel("ВКонтакте"),
                "normalizeIconLabel lowercases Cyrillic");
        check(com.kaiserdev.geminitrigger.GeminiPowerService.isRecentsOrOverviewClass("com.bbk.launcher2.RecentsActivity"),
                "RecentsActivity hides Home badge overlay");
        check(com.kaiserdev.geminitrigger.GeminiPowerService.isRecentsOrOverviewClass("com.android.quickstep.OverviewActivity"),
                "OverviewActivity hides Home badge overlay");
        check(!com.kaiserdev.geminitrigger.GeminiPowerService.isRecentsOrOverviewClass("com.bbk.launcher2.Launcher"),
                "Real Home Launcher allows badge overlay");

        // 10m. v6.8.3 PushPermissionsEngine & AutoStartAutomationEngine safety / anti-delay guards
        // 1) Wizard override forces A11Y_MODE_BOOST_ACTIVE even when gestures are paused or app is blacklisted
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_BOOST_ACTIVE,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(false, false, true, false, true),
                "Active AutoStart/BlueLM wizard overrides Master OFF -> BOOST_ACTIVE (FLAG_INCLUDE_NOT_IMPORTANT_VIEWS)");
        checkEq(com.kaiserdev.geminitrigger.GeminiPowerService.A11Y_MODE_BOOST_ACTIVE,
                com.kaiserdev.geminitrigger.GeminiPowerService.resolveAccessibilityProfileMode(true, true, true, false, true),
                "Active AutoStart/BlueLM wizard overrides Blacklisted -> BOOST_ACTIVE");

        // 2) Leaf Switch verifier rejects Vivo's broken outer com.vivo.permissionmanager:id/content wrapper (checked=false always!)
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isReliableLeafToggle(
                true, "android.widget.Switch", "com.vivo.permissionmanager:id/content", 3, 1138, 1260),
                "Rejects Vivo outer id/content Switch wrapper with children & full row width");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isReliableLeafToggle(
                true, "android.widget.Switch", "com.vivo.permissionmanager:id/content", 0, 1138, 1260),
                "Rejects Vivo outer id/content Switch wrapper even when childCount=0 (not-important views hidden!)");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isReliableLeafToggle(
                true, "android.widget.Switch", "", 1, 141, 1260),
                "Rejects non-leaf Switch container");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isReliableLeafToggle(
                true, "android.widget.Switch", "", 0, 900, 1260),
                "Rejects full-row-width fake Switch (>45% screen width)");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isReliableLeafToggle(
                true, "android.widget.Switch", "", 0, 141, 1260),
                "Accepts real OriginOS 7 inner leaf Switch (childCount=0, width=141/1260)");

        // 3) Autostart & Associated Startup label matchers
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAutostartLabel("Автозапуск"),
                "Matches RU Автозапуск");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAutostartLabel("Связанный запуск"),
                "Autostart matcher does NOT confuse Связанный запуск");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Связанный запуск"),
                "Matches OriginOS 7 RU Связанный запуск");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Associated startup"),
                "Matches EN Associated startup");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("关联启动"),
                "Matches CN 关联启动");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Автозапуск"),
                "Associated startup matcher does NOT match Автозапуск");

        // 4) Stale-window guard protects identical-label transitions (Telegram + Telegram Web)
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.shouldDeferForStaleWindow(
                "org.telegram.messenger", "org.telegram.messenger.web", "Telegram", "Telegram", true, true, 500L),
                "Same-label multi-app transition defers until settle window passes");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.shouldDeferForStaleWindow(
                "org.telegram.messenger", "org.telegram.messenger.web", "Telegram", "Telegram", true, true, 1000L),
                "Same-label multi-app transition proceeds after settle window");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.shouldDeferForStaleWindow(
                "com.whatsapp", "org.telegram.messenger", "WhatsApp", "Telegram", true, false, 700L),
                "Different-label stale window defers while previous app title is still visible");

        // 5) PushPermissionsEngine safety: zero auto-select, UID POST_NOTIFICATION repair, bucket ordering, safe rollback, GMS EXEMPTED
        com.kaiserdev.geminitrigger.PushPermissionsEngine.AppEntry testEntry =
                new com.kaiserdev.geminitrigger.PushPermissionsEngine.AppEntry(
                        "org.telegram.messenger", "Telegram", 10476, true, false,
                        false, true, false, true, true, false);
        check(!testEntry.selected, "Priority app is NOT blindly auto-selected on open (no 50-app mass blast)");

        String unlockCmd = com.kaiserdev.geminitrigger.PushPermissionsEngine.buildShellCommandsForPackage(
                "org.telegram.messenger", 10476,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.DEFAULT_FLAGS,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.REVERT_NONE);
        check(unlockCmd.contains("cmd appops set --uid 10476 POST_NOTIFICATION default"),
                "Unlock clears prior UID-mode POST_NOTIFICATION ignore before granting");
        check(unlockCmd.indexOf("am set-standby-bucket org.telegram.messenger active")
                        < unlockCmd.indexOf("cmd deviceidle whitelist +org.telegram.messenger"),
                "am set-standby-bucket active runs BEFORE deviceidle whitelist + so EXEMPTED (5) wins");

        String safeRevertCmd = com.kaiserdev.geminitrigger.PushPermissionsEngine.buildShellCommandsForPackage(
                "org.telegram.messenger", 10476,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.DEFAULT_FLAGS,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.REVERT_SAFE_ONLY);
        check(safeRevertCmd.contains("cmd deviceidle whitelist -org.telegram.messenger"),
                "Safe rollback removes Doze whitelist");
        check(!safeRevertCmd.contains("working_set")
                        && safeRevertCmd.contains("am set-standby-bucket org.telegram.messenger active"),
                "Safe rollback NEVER locks forced working_set (20) and heals bucket back to active (10)");
        check(!safeRevertCmd.contains("pm revoke") && !safeRevertCmd.contains("POST_NOTIFICATION ignore"),
                "Safe rollback NEVER revokes POST_NOTIFICATIONS or mutes notifications");

        String muteRevertCmd = com.kaiserdev.geminitrigger.PushPermissionsEngine.buildShellCommandsForPackage(
                "org.telegram.messenger", 10476,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.DEFAULT_FLAGS,
                com.kaiserdev.geminitrigger.PushPermissionsEngine.REVERT_FULL_MUTE);
        check(muteRevertCmd.contains("am set-standby-bucket org.telegram.messenger working_set")
                        && muteRevertCmd.contains("pm revoke org.telegram.messenger android.permission.POST_NOTIFICATIONS")
                        && muteRevertCmd.contains("cmd appops set org.telegram.messenger POST_NOTIFICATION ignore"),
                "Explicit full-mute rollback restricts bucket and disables notifications when user chooses it");

        String gmsCmd = com.kaiserdev.geminitrigger.PushPermissionsEngine.buildFcmFixCommandsForPackage(
                "com.google.android.gms", 10259);
        check(gmsCmd.contains("cmd deviceidle whitelist +com.google.android.gms")
                        && gmsCmd.contains("cmd app_hibernation set-state com.google.android.gms false")
                        && !gmsCmd.contains("am set-standby-bucket"),
                "FCM fix keeps GMS in EXEMPTED (5) and never calls am set-standby-bucket active on GMS");

        // 6) OriginOS CN 5-min push cutoff fixes: China ROM detector, Associated Startup never skipped, slide-in settle guard
        check(com.kaiserdev.geminitrigger.PushPermissionsEngine.isChinaOriginOs(true, "no"),
                "OriginOS with ro.vivo.product.overseas=no detected as China OriginOS");
        check(!com.kaiserdev.geminitrigger.PushPermissionsEngine.isChinaOriginOs(true, "yes"),
                "Global OriginOS (overseas=yes) is NOT China OriginOS");
        check(!com.kaiserdev.geminitrigger.PushPermissionsEngine.isChinaOriginOs(false, "no"),
                "Non-OriginOS is NOT China OriginOS");

        com.kaiserdev.geminitrigger.PushPermissionsEngine.AppEntry alreadyAsAllowed =
                new com.kaiserdev.geminitrigger.PushPermissionsEngine.AppEntry(
                        "com.whatsapp", "WhatsApp", 10493, true, false,
                        true, true, true, true, true, true);
        java.util.List<com.kaiserdev.geminitrigger.PushPermissionsEngine.AppEntry> twoTargets =
                Arrays.asList(testEntry, alreadyAsAllowed);
        checkEq(2, com.kaiserdev.geminitrigger.PushPermissionsEngine.resolveAutostartTargets(twoTargets, true, true).size(),
                "OriginOS Autostart enable ALWAYS visits all selected targets so Associated Startup is verified even when Autostart=ON");
        checkEq(1, com.kaiserdev.geminitrigger.PushPermissionsEngine.resolveAutostartTargets(twoTargets, false, true).size(),
                "ColorOS Autostart enable skips targets where Autostart is already ON");
        checkEq(2, com.kaiserdev.geminitrigger.PushPermissionsEngine.resolveAutostartTargets(twoTargets, true, false).size(),
                "OriginOS Autostart disable ALWAYS visits all selected targets so Associated Startup is disabled even when Autostart=OFF");
        checkEq(1, com.kaiserdev.geminitrigger.PushPermissionsEngine.resolveAutostartTargets(twoTargets, false, false).size(),
                "ColorOS Autostart disable skips targets where Autostart is already OFF");

        checkEq(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.ASSOC_ACTION_WAIT,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.decideAssociatedStartupAction(200L, true, true, false, 0),
                "Associated Startup waits instead of aborting while SoftPermissionDetailActivity slides in");
        checkEq(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.ASSOC_ACTION_WAIT,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.decideAssociatedStartupAction(300L, false, false, false, 0),
                "Associated Startup waits for RecyclerView layout before assuming row is absent");
        checkEq(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.ASSOC_ACTION_SCROLL,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.decideAssociatedStartupAction(1000L, false, false, false, 0),
                "Associated Startup scrolls once if row is not visible after 950ms");
        checkEq(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.ASSOC_ACTION_FINISH,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.decideAssociatedStartupAction(1600L, false, false, false, 1),
                "Associated Startup finishes cleanly after scroll + settle when app has no row");
        checkEq(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.ASSOC_ACTION_PROCEED,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.decideAssociatedStartupAction(600L, true, true, true, 0),
                "Associated Startup proceeds once settled and inside display bounds");

        // --- 10n. Icon Badges v6.8.4 regressions ---
        check(com.kaiserdev.geminitrigger.GeminiPowerService.isToastWindowClass("android.widget.Toast")
                        && com.kaiserdev.geminitrigger.GeminiPowerService.isToastWindowClass("android.widget.Toast$TN"),
                "Toast window detection ignores Toast overlays cleanly");
        check(!com.kaiserdev.geminitrigger.GeminiPowerService.isToastWindowClass("com.bbk.launcher2.Launcher"),
                "Launcher is not classified as Toast window");
        check(com.kaiserdev.geminitrigger.IconBadgeEngine.DEFAULT_MESSENGER_PKGS.contains("com.maxmessenger")
                        && com.kaiserdev.geminitrigger.IconBadgeEngine.DEFAULT_MESSENGER_PKGS.contains("org.telegram.messenger")
                        && com.kaiserdev.geminitrigger.IconBadgeEngine.DEFAULT_MESSENGER_PKGS.contains("ua.itaysonlab.vkx"),
                "Default badge messengers include MAX (com.maxmessenger), Telegram, and VK X");

        // --- 10o. v6.9.2 & v6.9.6 regressions: SuperPocket full-bleed geometry/tracking, RuStore unlock, APK errors, AutoStart row guard ---
        int[] payBox = com.kaiserdev.geminitrigger.PocketShortcuts.computeOverlayRect(
                90, 1020, 1170, 2680, 1260, 2800, 0,
                140, 2100, 1120, 2600, 3.0f);
        check(payBox[0] <= 90 && (payBox[0] + payBox[2]) >= 1170,
                "SuperPocket Pay full-bleed overlay covers 100% of native card width (zero white side rim)");
        check(payBox[1] <= 1020 && (payBox[1] + payBox[3]) >= 2680,
                "SuperPocket Pay full-bleed overlay covers 100% of native card height (zero white top/bottom rim)");
        int[] memBox = com.kaiserdev.geminitrigger.PocketShortcuts.computeOverlayRect(
                90, 1020, 1170, 2680, 1260, 2800, 1,
                0, 0, 0, 0, 3.0f);
        check(memBox[0] <= 90 && (memBox[0] + memBox[2]) >= 1170 && memBox[1] <= 1020 && (memBox[1] + memBox[3]) >= 2680,
                "SuperPocket Memory slot uses full-bleed Y/X coordinates covering entire native card");
        int[] fullWrapBox = com.kaiserdev.geminitrigger.PocketShortcuts.computeOverlayRect(
                120, 0, 1140, 2800, 1260, 2800, 0,
                0, 0, 0, 0, 3.0f);
        check(fullWrapBox[0] <= 120 && (fullWrapBox[0] + fullWrapBox[2]) >= 1140
                        && fullWrapBox[1] >= 950 && fullWrapBox[1] <= 1100
                        && (fullWrapBox[1] + fullWrapBox[3]) >= 2680,
                "Full-screen ViewPager wrapper fallback covers lower native card band cleanly without covering wallpaper header");
        check(com.kaiserdev.geminitrigger.PocketShortcuts.isVisualCardCandidate(
                        120, 1040, 1140, 2680, 120, 1140, 2800, 3.0f)
                        && !com.kaiserdev.geminitrigger.PocketShortcuts.isVisualCardCandidate(
                        120, 0, 1140, 2800, 120, 1140, 2800, 3.0f),
                "Visual card candidate selector accepts inner rounded card and rejects full-screen wrapper");

        int chosenCard = com.kaiserdev.geminitrigger.PocketShortcuts.selectCenteredCardIndex(
                new int[]{-900, 120, 1250},
                new int[]{100, 1180, 2250},
                new boolean[]{true, true, true},
                1260, 3.0f);
        checkEq(1, chosenCard, "SuperPocket selects closest centered card even when shifted >5dp (20px offset)");
        check(com.kaiserdev.geminitrigger.PocketShortcuts.isPocketPackage("com.vivo.card")
                        && com.kaiserdev.geminitrigger.PocketShortcuts.isPocketPackage("com.vivo.upslide")
                        && com.kaiserdev.geminitrigger.PocketShortcuts.isPocketPackage("com.vivo.cardplugin.coupon"),
                "SuperPocket recognizes card, upslide, and cardplugin packages");
        check(com.kaiserdev.geminitrigger.PocketShortcuts.isTransientOverlayPackage("com.android.systemui", "com.kaiserdev.geminitrigger")
                        && com.kaiserdev.geminitrigger.PocketShortcuts.isTransientOverlayPackage("android", "com.kaiserdev.geminitrigger")
                        && !com.kaiserdev.geminitrigger.PocketShortcuts.isTransientOverlayPackage("com.bbk.launcher2", "com.kaiserdev.geminitrigger"),
                "Transient system overlays do not kill SuperPocket while real app switches are detected");
        checkEq(0, com.kaiserdev.geminitrigger.PocketShortcuts.matchSlotFromMeta("com.vivo.card:id/pay_click", "com.vivo.card"),
                "Slot 0 matches pay_click");
        checkEq(1, com.kaiserdev.geminitrigger.PocketShortcuts.matchSlotFromMeta("com.vivo.card:id/img_memory", "com.vivo.card"),
                "Slot 1 matches img_memory");
        checkEq(2, com.kaiserdev.geminitrigger.PocketShortcuts.matchSlotFromMeta("", "com.vivo.cardplugin.coupon"),
                "Slot 2 matches cardplugin.coupon");
        checkEq(-1, com.kaiserdev.geminitrigger.PocketShortcuts.matchSlotFromMeta("com.android.camera:id/shutter", "com.android.camera"),
                "Camera card passes through untouched (-1)");

        String ruStoreCmd = com.kaiserdev.geminitrigger.DeviceToolsActivity.buildRuStoreUnlockCommands(10412);
        check(ruStoreCmd.indexOf("am set-standby-bucket ru.vk.store active")
                        < ruStoreCmd.indexOf("cmd deviceidle whitelist +ru.vk.store"),
                "RuStore unlock runs active bucket BEFORE deviceidle whitelist");
        check(ruStoreCmd.contains("cmd appops set ru.vk.store REQUEST_INSTALL_PACKAGES allow")
                        && ruStoreCmd.contains("cmd appops set ru.vk.store RUN_ANY_IN_BACKGROUND allow")
                        && ruStoreCmd.contains("cmd netpolicy add restrict-background-whitelist 10412")
                        && ruStoreCmd.endsWith("echo OK"),
                "RuStore unlock covers background, netpolicy UID, install permission, and OK sentinel");

        check(com.kaiserdev.geminitrigger.ShizukuHelper.formatInstallErrorRu("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match]")
                        .contains("Конфликт подписи"),
                "APK installer translates signature conflict into clear Russian");
        check(com.kaiserdev.geminitrigger.ShizukuHelper.formatInstallErrorRu("INSTALL_FAILED_VERSION_DOWNGRADE")
                        .contains("более новая версия"),
                "APK installer translates version downgrade into clear Russian");

        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isSameHorizontalRow(480, 560, 490, 550),
                "AutoStart row guard accepts switch vertically aligned with its label");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isSameHorizontalRow(480, 560, 740, 800),
                "AutoStart row guard rejects switch belonging to a different adjacent row");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isAllowedPackage("android")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isAllowedPackage("com.vivo.safecenter")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isAllowedPackage("com.vivo.pem"),
                "AutoStart allows Vivo/Android confirmation dialogs without cancelling batch");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Запуск другими приложениями")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Связанный запуск (рекомендуется)")
                        && !com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Запретить связанный запуск"),
                "Associated startup matcher handles OriginOS wording variants and rejects negative labels");

        // --- 10p. v6.9.3 lockscreen BlueLM power-hold vs Hi Jovi DSP regression (KAI-5887-DA86) ---
        check(!com.kaiserdev.geminitrigger.drivers.engine.OriginOsExecutionEngine.isConfirmedJoviVoiceWakeup(
                        5000L, 0L, "com.vivo.ai.copilot.floating.dialog.AbstractDialog"),
                "Physical power-button BlueLM on lockscreen right after screen-on is NOT treated as confirmed Hi Jovi");
        check(com.kaiserdev.geminitrigger.drivers.engine.OriginOsExecutionEngine.isConfirmedJoviVoiceWakeup(
                        5000L, 4200L, "com.vivo.ai.copilot.floating.dialog.AbstractDialog"),
                "Confirmed HOTWORD/voicewakeup signal IS treated as Hi Jovi DSP wakeup");
        check(com.kaiserdev.geminitrigger.drivers.engine.OriginOsExecutionEngine.isConfirmedJoviVoiceWakeup(
                        5000L, 0L, "com.vivo.ai.copilot.VoiceWakeupDialog"),
                "Explicit VoiceWakeup class IS treated as Hi Jovi DSP wakeup");

        checkEq(16L, OriginOsExecutionEngine.windowScanIntervalMs(5700, 6400,
                        android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_FOCUSED),
                "Inspect a newly focused lockscreen window without waiting for a full idle scan");
        checkEq(16L, OriginOsExecutionEngine.windowScanIntervalMs(5700, 6400,
                        android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_ADDED),
                "A new window can announce the native panel before it receives focus");
        checkEq(180L, OriginOsExecutionEngine.windowScanIntervalMs(5700, 6400,
                        android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_BOUNDS),
                "Window movement alone does not speed up scans");
        checkEq(180L, OriginOsExecutionEngine.windowScanIntervalMs(6400, 6400, 0),
                "Wake events immediately return to normal batching after the deadline");
        checkEq(180L, OriginOsExecutionEngine.windowScanIntervalMs(5700, 0, 0),
                "No acceleration outside the locked wake interval");
        checkEq(40L, OriginOsExecutionEngine.firstAssistantCheckMs(30, true, true),
                "Check for native panel dismissal early during an eligible wake");
        checkEq(85L, OriginOsExecutionEngine.firstAssistantCheckMs(30, true, false),
                "Other locked starts retain their settle time");
        checkEq(110L, OriginOsExecutionEngine.firstAssistantCheckMs(110, true, true),
                "A slower device profile still controls minimum settle time");
        checkEq(30L, OriginOsExecutionEngine.firstAssistantCheckMs(30, false, true),
                "Unlocked starts retain their previous delay");

        // --- 10q. v6.9.5 OriginOS Autostart & Associated Startup hardening (Full + Lite) ---
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isToggleInSingleRowContainer(
                        390, 770, 420, 480, 560, 645, 2800),
                "Single-row container accepts vertically centered Switch on tall 3-line Russian OriginOS row");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isToggleInSingleRowContainer(
                        0, 2200, 420, 480, 560, 645, 2800),
                "Single-row container guard rejects full-screen container (>35% height)");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isToggleInSingleRowContainer(
                        390, 770, 650, 710, 410, 490, 2800),
                "Single-row container guard rejects switch far above the row label");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAutostartLabel("Автозапуск, отключено")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAutostartLabel("Автозапуск, вкл.")
                        && !com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAutostartLabel("Отключить автозапуск"),
                "Autostart matcher handles TalkBack state suffix while rejecting negative disable verbs");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Связанный запуск, отключено")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAssociatedStartupLabel("Косвенный запуск"),
                "Associated startup matcher handles TalkBack state suffix and Vivo RU variants");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("com.vivo.frameworkui")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("com.vivo.island")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("com.android.systemui")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("ru.yandex.androidkeyboard")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("com.vivo.ime")
                        && !com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isTransientOverlayPackage("com.bbk.launcher2"),
                "Transient Vivo overlay & IME keyboard packages never abort Autostart batch while launcher navigation still aborts");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isAllowedPackage("com.android.permissioncontroller")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isAllowedPackage("com.iqoo.powersaving"),
                "PermissionController and iQOO PowerSaving are allowed during Autostart batch");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesConfirmButtonText("Всё равно разрешить", true)
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesConfirmButtonText("Разрешить", true)
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesConfirmButtonText("Отключить", false)
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesConfirmButtonText("Всё равно выключить", false)
                        && !com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesConfirmButtonText("Отмена", true),
                "Confirm button matcher recognizes Vivo RU VDialog enable/disable actions and rejects Cancel");

        // --- 10r. OriginOS 7 PermissionManager VListContent (:id/content) stateDescription & c4.g() tests ---
        checkEq(Boolean.TRUE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("Вкл.", "Вкл.", "Выкл."),
                "parseSwitchStateDescription recognizes Russian ON (Вкл.)");
        checkEq(Boolean.FALSE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("Выкл.", "Вкл.", "Выкл."),
                "parseSwitchStateDescription recognizes Russian OFF (Выкл.)");
        checkEq(Boolean.TRUE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("开启", null, null),
                "parseSwitchStateDescription recognizes Chinese ON (开启)");
        checkEq(Boolean.FALSE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("关闭", null, null),
                "parseSwitchStateDescription recognizes Chinese OFF (关闭)");
        checkEq(Boolean.TRUE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("CustomOn", "CustomOn", "CustomOff"),
                "parseSwitchStateDescription matches exact Android system resource string for any locale");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription(null, "Вкл.", "Выкл.") == null
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.parseSwitchStateDescription("Автозапуск", "Вкл.", "Выкл.") == null,
                "parseSwitchStateDescription returns null (fail-safe) for null or non-state text");
        checkEq(Boolean.TRUE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.resolveVerifiedRowCheckedState(
                        false, false, null, "Вкл.", "Вкл.", "Выкл."),
                "Hidden leaf Switch resolves ON from VListContent stateDescription instead of broken isChecked()==false");
        checkEq(Boolean.FALSE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.resolveVerifiedRowCheckedState(
                        false, false, null, "Выкл.", "Вкл.", "Выкл."),
                "Hidden leaf Switch resolves OFF from VListContent stateDescription");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.resolveVerifiedRowCheckedState(
                        false, false, null, null, "Вкл.", "Выкл.") == null,
                "Missing leaf AND missing stateDescription stays null (fail-safe, never guesses false)");
        checkEq(Boolean.TRUE,
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.resolveVerifiedRowCheckedState(
                        true, true, null, "Выкл.", "Вкл.", "Выкл."),
                "Verified inner leaf Switch isChecked() takes priority when leaf is present");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isOriginOsSwitchRowNode(
                        "com.vivo.permissionmanager:id/content", "android.widget.Switch", true, true, 240, 2800),
                "OriginOS VListContent (:id/content) single-row container recognized");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isOriginOsSwitchRowNode(
                        "com.vivo.permissionmanager:id/content", "android.widget.Switch", true, true, 2000, 2800),
                "Oversized container rejected by isOriginOsSwitchRowNode");
        check(!com.kaiserdev.geminitrigger.AutoStartAutomationEngine.isOriginOsSwitchRowNode(
                        "com.vivo.permissionmanager:id/rootview", "android.widget.RelativeLayout", false, false, 240, 2800),
                "Non-content viewId rejected by isOriginOsSwitchRowNode");
        checkEq("Telegram",
                com.kaiserdev.geminitrigger.AutoStartAutomationEngine.normalizeSearchQuery(" \u00A0Telegram\u200B  "),
                "normalizeSearchQuery strips NBSP, ZWSP and extra spaces");
        check(com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAppRowLabel("Telegram", "Telegram")
                        && com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAppRowLabel("Telegram, выкл.", "Telegram")
                        && !com.kaiserdev.geminitrigger.AutoStartAutomationEngine.matchesAppRowLabel("Telegram X", "Telegram"),
                "matchesAppRowLabel matches exact app row (with optional TalkBack suffix) and rejects partial matches");

        System.out.println("ALL " + passed + " ASSERTIONS PASSED!");
    }
}
