package com.kaiserdev.geminitrigger.drivers;

import android.content.Context;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Set;

/**
 * Strict isolated OEM interception & system integration contract.
 * Exactly ONE implementation is selected per device session by OemDriverRegistry,
 * guaranteeing foreign OEM packages/logic never run in AccessibilityService.
 */
public interface OemInterceptionDriver {

    String DRIVER_ORIGINOS_VIVO = "originos_vivo";
    String DRIVER_ORIGINOS_IQOO = "originos_iqoo";
    String DRIVER_COLOROS_OPLUS = "coloros_oplus";
    String DRIVER_GENERIC = "generic";

    /** Stable machine ID used for Remote OEM Profile lookup and 4PDA diagnostics. */
    String getDriverId();

    /** Human-readable ROM label (e.g. "OriginOS", "OriginOS (iQOO)", "ColorOS", "Realme UI", "Android"). */
    String getDisplayRomName(DeviceFingerprint fp);

    /** Compact badge for System tab Device Passport & 4PDA report (e.g. "Vivo · OriginOS"). */
    String getCompactDriverBadge(DeviceFingerprint fp);

    /** Coarse analytics family tag ("OriginOS", "ColorOS", "Android"). */
    String getAnalyticsRomTag();

    String getNativeAssistantName();

    String getTouchAssistantName();

    String getWalletName();

    /** Exact minimal set of OEM packages watched on this hardware (zero foreign OEM clutter). */
    Set<String> getWatchedPackages(EffectiveDriverConfig cfg);

    boolean isNativeAssistantPackage(String pkg, EffectiveDriverConfig cfg);

    boolean isNativeWalletPackage(String pkg, EffectiveDriverConfig cfg);

    boolean isScreenTouchPackage(String pkg, EffectiveDriverConfig cfg);

    boolean isCameraPackage(String pkg);

    boolean isLauncherPackage(String pkg);

    boolean isRecentsPackage(String pkg);

    boolean isSystemOrOverlayPackage(String pkg, EffectiveDriverConfig cfg);

    /** Transient system chrome / overlays that must never overwrite Return-to-App tracking (excludes our own app). */
    boolean isNonReturnableSystemPackage(String pkg, EffectiveDriverConfig cfg);

    String normalizeWalletMatcher(String pkg);

    /** Single OEM-isolated classifier for AccessibilityService events. */
    EventClassification classifyEvent(String pkg, String cls, int eventType, boolean cameraActive, EffectiveDriverConfig cfg);

    /** Delay (ms) between dismissing native assistant and launching Gemini overlay. */
    long getNativeAssistantSettleMs(EffectiveDriverConfig cfg);

    /** OEM-tuned dismissal policy for double-power Wallet overlays. */
    WalletDismissPolicy getWalletDismissPolicy(int speedPref, boolean isCtsAction, EffectiveDriverConfig cfg);

    /** Restores Google VoiceInteractionService and OEM-specific power-key keys (strict allowlist). */
    void restoreVoiceInteractionAndPowerSettings(Context ctx, boolean includeSystemSettings);

    /** Pauses OEM power-key wakeup switches when Master Switch is paused. */
    void pausePowerKeySettings(Context ctx);

    /** Shizuku shell commands for binding power-key wakeup on this ROM. */
    String buildShizukuPowerKeyCommands();

    /** Compact power-button Settings summary for 4PDA diagnostic reports. */
    String readPowerButtonSettingsSummary(Context ctx);

    /** Wallet packages to unfreeze/enable when user requests Wallet restore. */
    String[] getWalletPackagesToUnfreeze();

    BatteryAntiSleepSpec getBatteryAndAntiSleepSpec();

    OemDriverCapabilities getCapabilities(EffectiveDriverConfig cfg);

    /** Whether the foreground Keep-Alive shield should default to ON for this ROM family. */
    boolean isKeepAliveShieldDefaultOn();

    boolean openVoiceWakeupSettings(Context ctx);

    boolean openPowerKeySettings(Context ctx);

    void openBackgroundPermissions(Context ctx, String packageName);

    /** Built-in baseline profile values before remote JSON cascade merge. */
    EffectiveDriverConfig.DriverDefaults getDefaultProfileSection();
}
