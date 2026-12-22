package com.kaiserdev.geminitrigger.drivers.engine;

import com.kaiserdev.geminitrigger.AssistantTiming;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Rect;
import android.media.AudioRecordingConfiguration;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.BottomPillOverlayController;
import com.kaiserdev.geminitrigger.GeminiPowerService;
import com.kaiserdev.geminitrigger.PowerButtonCycleHelper;
import com.kaiserdev.geminitrigger.drivers.EventClassification;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.WalletDismissPolicy;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;

/**
 * Completely independent runtime execution engine for ColorOS / OxygenOS / Realme UI
 * (OPPO, OnePlus, Realme). Zero inheritance from or coupling to other OS-family engines.
 *
 * Responsibilities:
 *  - Breeno / AI Mind Space / Pilot 3 power-hold interception with Snap Key / Plus Key guards.
 *  - BACK-dismissible ColorOS Power Menu (com.oplus.systemui / com.coloros.systemui) 3-step cycle.
 *  - Frame-0 fast dismissal of Oplus / HeyTap / FinShell Wallet (NfcConsumeActivity) overlays
 *    and post-CTS-exit residual wallet cleanup spaced >= 260 ms apart.
 *  - Clean BottomPill overlay suppression & lightweight touch-conflict guard.
 */
public final class ColorOsExecutionEngine implements OemExecutionEngine {

    private static final String TAG = "ColorOsExecEngine";
    private static final String GSA_PKG = "com.google.android.googlequicksearchbox";
    private static final String BARD_PKG = "com.google.android.apps.bard";
    private static final long RESIDUAL_WALLET_BACK_GAP_MS = 260L;

    public enum HoldOutcome {
        IGNORE_DEBOUNCE,
        SECOND_HOLD_POWER_DIALOG,
        DISMISS_POWER_MENU_THEN_GEMINI,
        DIRECT_GEMINI
    }

    private EngineHostBridge host;
    private EffectiveDriverConfig activeProfile;

    // Power-hold cycle & Breeno interception state
    private long lastTriggerTime = 0L;
    private long lastGeminiOpenTime = 0L;
    private long lastCtsTriggerTime = 0L;
    private int assistantTriggerCount = 0;
    private String lastAssistantEvent = "none";
    private String lastAssistantIgnoredEvent = "none";
    private long lastGeminiInvokeMs = 0L;
    private AssistantTiming.Sample pendingSample;
    private boolean breenoSettingsActive = false;
    private long breenoSettingsIgnoreUntilMs = 0L;
    private long lastPowerDialogShownMs = 0L;
    private long lastPowerDialogSeenMs = 0L;
    private long lastPowerDialogDismissedMs = 0L;
    private boolean powerDialogLikelyOpen = false;
    private boolean powerDialogShownSinceLastTrigger = false;
    private boolean pendingAssistantLaunchActive = false;
    private boolean pendingAssistantBehindPowerMenu = false;
    private boolean pendingAssistantSawFocus = false;
    private long pendingAssistantStartMs = 0L;
    private long pendingAssistantLastBackMs = 0L;
    private long pendingAssistantPowerDialogGoneMs = 0L;
    private int pendingAssistantPowerBacks = 0;
    private int pendingAssistantOverlayBacks = 0;
    private long residualAssistantSweepUntilMs = 0L;
    private long residualAssistantLastSweepMs = 0L;
    private int residualAssistantSweepCount = 0;
    private long residualSweepCooldownUntilMs = 0L;
    private boolean geminiFloatySeenSinceLastLaunch = false;
    private boolean pendingPowerDialogRetry = false;
    private boolean pendingGeminiLaunchRetry = false;
    private String lastPowerCyclePath = "idle";

    // BottomPill touch-correlation guard
    private boolean bottomPillTouchingNow = false;
    private long lastBottomPillTouchDownMs = 0L;
    private long lastBottomPillHoldAttemptMs = 0L;
    private long lastBottomPillTriggerMs = 0L;
    private long lastBottomPillHijackDismissMs = 0L;
    private int bottomPillHijackCount = 0;
    private boolean pillAwaitingOverlayAppearance = false;

    // Frame-0 Wallet / Breeno Touch dismissal watcher state
    private String pendingCtsMatcher = null;
    private long pendingCtsStartTime = 0L;
    private long pendingCtsFirstSeenTime = 0L;
    private long pendingCtsGoneTime = 0L;
    private long lastCtsBackTime = 0L;
    private int pendingCtsBackCount = 0;
    private boolean pendingCtsSawOverlay = false;
    private long walletSettingsIgnoreUntilMs = 0L;
    private String lastCtsEvent = "none";
    private String lastCtsStatus = "idle";
    private long lastCtsDismissMs = 0L;
    private int lastCtsBackCount = 0;
    private long lastCtsSessionLaunchMs = 0L;
    private boolean ctsSessionActive = false;
    private boolean ctsSessionSawGsaEvent = false;
    private long ctsExitCooldownUntilMs = 0L;
    private long lastCtsResidualWalletDismissMs = 0L;

    // Foreground & camera context tracking
    private String lastForegroundAppPkg = "";
    private String lastNonLauncherAppPkg = "";
    private long lastCameraVisibleTimeMs = 0L;
    private long lastEmptyWindowScanMs = 0L;
    private boolean deferredEmptyWindowScanScheduled = false;

    // ---- Pure-JVM testable ColorOS package & state-machine helpers ----

    public static boolean isColorOsPowerDialogPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        return PowerButtonCycleHelper.isGenericPowerDialogPackage(pkg)
                || "com.oplus.systemui".equals(pkg)
                || "com.coloros.systemui".equals(pkg);
    }

    public static boolean isColorOsTransientOverlayPackage(String pkg) {
        if (PowerButtonCycleHelper.isGenericTransientOverlayPackage(pkg)) {
            return true;
        }
        String low = pkg.toLowerCase(Locale.ROOT);
        return "com.oplus.biometrics".equals(low)
                || "com.coloros.fingerprint".equals(low)
                || "com.oplus.screenshot".equals(low)
                || "com.coloros.screenshot".equals(low)
                || "com.oplus.smartsidebar".equals(low)
                || "com.coloros.smartsidebar".equals(low);
    }

    public static HoldOutcome evaluateColorOsHoldAction(
            long nowMs,
            long lastTriggerMs,
            long lastGeminiOpenMs,
            long baseDebounceMs,
            boolean doublePowerMenuEnabled,
            boolean floatySeenSinceLastLaunch,
            boolean floatyVisibleNow,
            boolean powerDialogShownSinceLastTrigger,
            long lastPowerDialogShownMs,
            boolean powerDialogLikelyOpen,
            boolean activeIsAssistant,
            boolean powerDialogVisible
    ) {
        long sinceLastTrigger = nowMs - lastTriggerMs;
        long effDebounce = baseDebounceMs;
        if (sinceLastTrigger < baseDebounceMs) {
            boolean allowPostPower = lastGeminiOpenMs == 0L
                    && powerDialogShownSinceLastTrigger
                    && lastPowerDialogShownMs != 0L
                    && (nowMs - lastPowerDialogShownMs) >= PowerButtonCycleHelper.POST_POWER_DIALOG_MIN_OPEN_MS
                    && sinceLastTrigger >= PowerButtonCycleHelper.POST_POWER_DIALOG_FAST_DEBOUNCE_MS;
            boolean allowFastSecond = lastGeminiOpenMs != 0L
                    && floatySeenSinceLastLaunch
                    && sinceLastTrigger >= PowerButtonCycleHelper.FAST_SECOND_HOLD_DEBOUNCE_MS;
            if (!allowPostPower && !allowFastSecond) {
                return HoldOutcome.IGNORE_DEBOUNCE;
            }
            effDebounce = PowerButtonCycleHelper.effectiveAssistantDebounceMs(
                    baseDebounceMs,
                    lastGeminiOpenMs != 0L,
                    floatySeenSinceLastLaunch,
                    powerDialogShownSinceLastTrigger,
                    lastPowerDialogShownMs != 0L ? (nowMs - lastPowerDialogShownMs) : 0L,
                    activeIsAssistant,
                    powerDialogVisible);
            if (sinceLastTrigger < effDebounce) {
                return HoldOutcome.IGNORE_DEBOUNCE;
            }
        }
        long sinceLastGemini = nowMs - lastGeminiOpenMs;
        boolean secondHold = doublePowerMenuEnabled
                && lastGeminiOpenMs != 0L
                && sinceLastGemini >= effDebounce
                && (sinceLastGemini <= 3200L || (sinceLastGemini <= 5000L && floatyVisibleNow));
        if (secondHold) {
            return HoldOutcome.SECOND_HOLD_POWER_DIALOG;
        }
        boolean recentUnclosed = !activeIsAssistant
                && powerDialogLikelyOpen
                && lastPowerDialogShownMs != 0L
                && (nowMs - lastPowerDialogShownMs) < 15_000L;
        if (!activeIsAssistant && (powerDialogVisible || recentUnclosed)) {
            return HoldOutcome.DISMISS_POWER_MENU_THEN_GEMINI;
        }
        return HoldOutcome.DIRECT_GEMINI;
    }

    public static boolean shouldDismissResidualWallet(
            long nowMs,
            long exitCooldownUntilMs,
            long lastResidualDismissMs,
            boolean googleFloatyVisible
    ) {
        return nowMs < exitCooldownUntilMs
                && !googleFloatyVisible
                && (lastResidualDismissMs == 0L || (nowMs - lastResidualDismissMs) >= RESIDUAL_WALLET_BACK_GAP_MS);
    }

    // ---- OemExecutionEngine lifecycle ----

    @Override
    public String getEngineId() {
        return ENGINE_COLOROS;
    }

    @Override
    public void onAttach(EngineHostBridge host, EffectiveDriverConfig cfg) {
        this.host = host;
        this.activeProfile = cfg;
    }

    @Override
    public void onProfileUpdated(EffectiveDriverConfig cfg) {
        this.activeProfile = cfg;
    }

    @Override
    public void onDetach() {
        if (host != null && host.getMainHandler() != null) {
            Handler main = host.getMainHandler();
            main.removeCallbacks(deferredEmptyWindowScanRunnable);
            main.removeCallbacks(bottomPillHijackLaunchRunnable);
            main.removeCallbacks(pendingPowerDialogRunnable);
            main.removeCallbacks(pendingGeminiLaunchRunnable);
            main.removeCallbacks(ctsDismissWatcherRunnable);
            main.removeCallbacks(unsuppressBottomPillRunnable);
        }
        resetCycleState();
        this.host = null;
    }

    private OemInterceptionDriver driver() {
        return host.getActiveDriver();
    }

    private EffectiveDriverConfig profile() {
        EffectiveDriverConfig c = host != null ? host.getActiveProfile() : activeProfile;
        return c != null ? c : activeProfile;
    }

    private Handler handler() {
        return host.getMainHandler();
    }

    @Override
    public void seedInitialForegroundApp() {
        if (host == null) return;
        String top = getTopAppWindowPackageSafe();
        if (!top.isEmpty() && !isLauncherOrRecentsPackage(top)
                && !isNonReturnableSystemPackage(top) && !isGoogleOverlayPackage(top)) {
            lastNonLauncherAppPkg = top;
            lastForegroundAppPkg = top;
        }
    }

    @Override
    public void onAudioRecordingChanged(List<AudioRecordingConfiguration> configs) {
        // ColorOS Power Menu is BACK-dismissible; no early audio mic wakeup hook needed.
    }

    @Override
    public void onDirectDoublePowerBridge(Context context) {
        // ColorOS uses fast frame-0 Wallet dismissal rather than a direct shortcut bridge.
    }

    @Override
    public void onBottomPillTouchDown() {
        bottomPillTouchingNow = true;
        lastBottomPillTouchDownMs = SystemClock.elapsedRealtime();
    }

    @Override
    public void onBottomPillHoldArmed() {
        if (host == null) return;
        lastBottomPillHoldAttemptMs = SystemClock.elapsedRealtime();
        host.performHapticClick();
        if (!GeminiPowerService.isVolumeAction(host.getBottomPillAction())) host.thawGoogleAssistant();
    }

    @Override
    public void onBottomPillLongPress(int configuredAction) {
        if (host == null) return;
        long nowPill = SystemClock.elapsedRealtime();
        lastBottomPillHoldAttemptMs = nowPill;
        lastBottomPillTriggerMs = nowPill;
        host.incrementBottomPillTriggerCount();
        BottomPillOverlayController pill = host.getBottomPillController();
        if (pill != null && (configuredAction == GeminiPowerService.ACTION_CTS
                || configuredAction == GeminiPowerService.ACTION_GEMINI
                || configuredAction == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                || configuredAction == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN)) {
            pillAwaitingOverlayAppearance = true;
            pill.setTemporarilySuppressed(true);
            handler().removeCallbacks(unsuppressBottomPillRunnable);
            handler().postDelayed(unsuppressBottomPillRunnable, 1800L);
        }
        host.executeConfiguredTriggerAction(configuredAction, "bottom_pill_overlay");
    }

    @Override
    public void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed) {
        bottomPillTouchingNow = false;
        if (holdAttempted || triggeredOrArmed) {
            lastBottomPillHoldAttemptMs = SystemClock.elapsedRealtime();
        }
    }

    @Override
    public void onPowerDialogShown(long nowMs) {
        lastPowerDialogShownMs = nowMs;
        powerDialogLikelyOpen = true;
        powerDialogShownSinceLastTrigger = true;
        geminiFloatySeenSinceLastLaunch = false;
        breenoSettingsActive = false;
        breenoSettingsIgnoreUntilMs = 0L;
    }

    @Override
    public void onScreenOff() {
        // Handled cleanly by host screen-state receiver.
    }

    @Override
    public void onScreenOn(boolean unlockedHint) {
        // Handled cleanly by host reconcileInteractiveTriggers.
    }

    @Override
    public void resetCycleState() {
        pillAwaitingOverlayAppearance = false;
        breenoSettingsActive = false;
        breenoSettingsIgnoreUntilMs = 0L;
        powerDialogLikelyOpen = false;
        powerDialogShownSinceLastTrigger = false;
        geminiFloatySeenSinceLastLaunch = false;
        pendingAssistantLaunchActive = false;
        pendingAssistantBehindPowerMenu = false;
        pendingAssistantSawFocus = false;
        pendingAssistantStartMs = 0L;
        pendingAssistantLastBackMs = 0L;
        pendingAssistantPowerDialogGoneMs = 0L;
        pendingAssistantPowerBacks = 0;
        pendingAssistantOverlayBacks = 0;
        pendingGeminiLaunchRetry = false;
        pendingPowerDialogRetry = false;
        residualAssistantSweepUntilMs = 0L;
        residualAssistantLastSweepMs = 0L;
        residualAssistantSweepCount = 0;
        residualSweepCooldownUntilMs = 0L;
        bottomPillTouchingNow = false;
        lastBottomPillTouchDownMs = 0L;
        lastBottomPillHoldAttemptMs = 0L;
        lastBottomPillTriggerMs = 0L;
        pendingCtsMatcher = null;
        deferredEmptyWindowScanScheduled = false;
        if (host != null && host.getMainHandler() != null) {
            Handler main = host.getMainHandler();
            main.removeCallbacks(bottomPillHijackLaunchRunnable);
            main.removeCallbacks(pendingPowerDialogRunnable);
            main.removeCallbacks(pendingGeminiLaunchRunnable);
            main.removeCallbacks(ctsDismissWatcherRunnable);
            main.removeCallbacks(deferredEmptyWindowScanRunnable);
        }
    }

    @Override
    public void onCtsSessionLaunched(long nowMs, String source) {
        lastCtsTriggerTime = nowMs;
        lastCtsSessionLaunchMs = nowMs;
        ctsSessionActive = true;
        ctsSessionSawGsaEvent = false;
        if (!"power_wallet".equals(source) && !"vtouch".equals(source)) {
            lastCtsStatus = "cts_launched_" + source;
        }
    }

    @Override
    public boolean isInCtsExitCooldown(long nowMs) {
        return nowMs < ctsExitCooldownUntilMs;
    }

    @Override
    public boolean hasCtsSessionSeenGsaEvent() {
        return ctsSessionSawGsaEvent;
    }

    @Override
    public void markCtsSessionSawGsaEvent() {
        ctsSessionSawGsaEvent = true;
    }

    @Override
    public void setLastCtsStatus(String status) {
        if (status != null) {
            lastCtsStatus = status;
        }
    }

    // ---- Main ColorOS AccessibilityEvent dispatch ----

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event, String pkg, int evType) {
        final EngineHostBridge h = host;
        if (h == null || event == null || !h.isMasterEnabled()) {
            return;
        }

        final OemInterceptionDriver drv = h.getActiveDriver();
        final EffectiveDriverConfig cfg = profile();
        final boolean blacklisted = h.isForegroundAppBlacklisted();

        // Fast path for TYPE_WINDOW_CONTENT_CHANGED: Breeno / Mind Space + frame-0 Wallet
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (!blacklisted && !pkg.isEmpty()) {
                boolean isAsst = drv.isNativeAssistantPackage(pkg, cfg);
                boolean isFastWallet = h.isWalletCtsEnabled() && drv.isNativeWalletPackage(pkg, cfg);
                if (isAsst || isFastWallet) {
                    CharSequence clsCs = event.getClassName();
                    String cls = clsCs != null ? clsCs.toString() : "";
                    EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
                    dispatchClassifiedFastEvent(c, evType);
                    return;
                }
            }
            if (GSA_PKG.equals(pkg) && (ctsSessionActive || (SystemClock.elapsedRealtime() - lastCtsSessionLaunchMs) < 3500L)) {
                ctsSessionSawGsaEvent = true;
                ctsSessionActive = true;
                h.cancelCtsVerifyRetry();
            }
            if (!blacklisted && h.isVoiceSessionActive() && GSA_PKG.equals(pkg)) {
                long nowEv = SystemClock.elapsedRealtime();
                if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                        && nowEv >= residualSweepCooldownUntilMs) {
                    geminiFloatySeenSinceLastLaunch = true;
                }
                h.onGoogleVoiceEvent(nowEv);
            }
            return;
        }

        CharSequence clsCs = event.getClassName();
        String cls = clsCs != null ? clsCs.toString() : "";

        // PRIORITY #0: Breeno / AI Mind Space / Pilot 3 + Snap Key / Plus Key hardware key guards
        if (!blacklisted && !pkg.isEmpty() && drv.isNativeAssistantPackage(pkg, cfg)) {
            EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
            if (dispatchClassifiedFastEvent(c, evType)) {
                return;
            }
        }

        // Track active CTS session & arm exit cooldown once user leaves CTS
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long nowCtsTrack = SystemClock.elapsedRealtime();
            if (GSA_PKG.equals(pkg) || pkg.startsWith("com.google.android.apps.search")) {
                if (ctsSessionActive || (nowCtsTrack - lastCtsSessionLaunchMs) < 3500L) {
                    ctsSessionSawGsaEvent = true;
                    ctsSessionActive = true;
                    h.cancelCtsVerifyRetry();
                }
            } else if (ctsSessionActive && (nowCtsTrack - lastCtsSessionLaunchMs) >= 350L
                    && !isGoogleOverlayPackage(pkg)) {
                ctsSessionActive = false;
                ctsExitCooldownUntilMs = nowCtsTrack + cfg.ctsExitCooldownMs;
            }
        }

        // PRIORITY #0.5: Frame-0 Wallet dismissal (Oplus / HeyTap / FinShell NfcConsumeActivity)
        if (h.isWalletCtsEnabled() && !blacklisted && !pkg.isEmpty() && drv.isNativeWalletPackage(pkg, cfg)) {
            EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
            if (dispatchClassifiedFastEvent(c, evType)) {
                return;
            }
        }

        // Foreground app, ColorOS Power Menu, BottomPill suppression & Blacklist tracking
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long nowWin = SystemClock.elapsedRealtime();
            if (isColorOsPowerDialogPackage(pkg)
                    && PowerButtonCycleHelper.isPowerDialogTitleOrClass(cls, cfg.hardwareKeyGuardHints)) {
                powerDialogLikelyOpen = true;
                lastPowerDialogSeenMs = nowWin;
                Log.i(TAG, "power_dialog -> seen " + pkg + "/" + cls);
            } else if (powerDialogLikelyOpen
                    && !isColorOsPowerDialogPackage(pkg)
                    && !isColorOsTransientOverlayPackage(pkg)
                    && !drv.isSystemOrOverlayPackage(pkg, cfg)
                    && !isNonReturnableSystemPackage(pkg)
                    && !isOwnNonActivityEvent(pkg, cls)
                    && (nowWin - lastPowerDialogShownMs) >= 220L
                    && !isPowerDialogWindowVisibleNow(nowWin, cfg, false)) {
                powerDialogLikelyOpen = false;
                lastPowerDialogDismissedMs = nowWin;
                Log.i(TAG, "power_dialog -> dismissed by " + pkg);
            }

            BottomPillOverlayController pill = h.getBottomPillController();
            if (isGoogleOverlayPackage(pkg)) {
                pillAwaitingOverlayAppearance = false;
                if (pill != null) {
                    pill.setTemporarilySuppressed(true);
                    handler().removeCallbacks(unsuppressBottomPillRunnable);
                    handler().postDelayed(unsuppressBottomPillRunnable, 1200L);
                }
            } else if (isLauncherOrRecentsPackage(pkg)) {
                com.kaiserdev.geminitrigger.WakeWordService.onLauncherEntered();
                if (pill != null) {
                    pill.setAppExcluded(false);
                    boolean waitForOverlay = pillAwaitingOverlayAppearance
                            && (nowWin - lastBottomPillTriggerMs) < 900L;
                    if (!waitForOverlay) {
                        pillAwaitingOverlayAppearance = false;
                        handler().removeCallbacks(unsuppressBottomPillRunnable);
                        pill.setTemporarilySuppressed(false);
                    }
                }
            } else if (!isNonReturnableSystemPackage(pkg) && !isOwnNonActivityEvent(pkg, cls)) {
                lastNonLauncherAppPkg = pkg;
                if (pill != null) {
                    pill.setAppExcluded(h.isBottomPillPackageExcluded(pkg));
                    boolean waitForOverlay = pillAwaitingOverlayAppearance
                            && (nowWin - lastBottomPillTriggerMs) < 900L;
                    if (!waitForOverlay) {
                        pillAwaitingOverlayAppearance = false;
                        handler().removeCallbacks(unsuppressBottomPillRunnable);
                        pill.setTemporarilySuppressed(false);
                    }
                }
            }

            if (!drv.isSystemOrOverlayPackage(pkg, cfg)) {
                lastForegroundAppPkg = pkg;
                GeminiPowerService.notifyForegroundAppChanged(pkg);
                if (breenoSettingsActive || breenoSettingsIgnoreUntilMs != 0L) {
                    breenoSettingsActive = false;
                    breenoSettingsIgnoreUntilMs = 0L;
                }
                if (drv.isCameraPackage(pkg)) {
                    lastCameraVisibleTimeMs = nowWin;
                }
                boolean nowBlacklisted = h.isPackageExcluded(pkg);
                if (nowBlacklisted != h.isForegroundAppBlacklisted()) {
                    h.updateForegroundAppBlacklisted(nowBlacklisted);
                }
            }
            h.ensureTriggersAliveWhileUnlocked();
        } else if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            BottomPillOverlayController pill = h.getBottomPillController();
            if (pill != null && pill.isTemporarilySuppressed() && !h.isGoogleFloatyVisible()) {
                boolean waitForOverlay = pillAwaitingOverlayAppearance
                        && (SystemClock.elapsedRealtime() - lastBottomPillTriggerMs) < 900L;
                String topApp = getTopAppWindowPackageSafe();
                if (!waitForOverlay && !topApp.isEmpty() && !isGoogleOverlayPackage(topApp) && !isNonReturnableSystemPackage(topApp)) {
                    pillAwaitingOverlayAppearance = false;
                    handler().removeCallbacks(unsuppressBottomPillRunnable);
                    pill.setTemporarilySuppressed(false);
                }
            }
        }

        if (h.isBottomPillEnabled() && (h.isBottomPillImeHideEnabled() || h.isBottomPillLandscapeHideEnabled() || h.hasBottomPillExcludedPackages())
                && (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) {
            h.scheduleBottomPillContextSync(false);
        }

        if (h.isForegroundAppBlacklisted()) {
            return;
        }

        if (GSA_PKG.equals(pkg) && h.isVoiceSessionActive()) {
            long nowEv = SystemClock.elapsedRealtime();
            if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                    && nowEv >= residualSweepCooldownUntilMs) {
                geminiFloatySeenSinceLastLaunch = true;
            }
            h.onGoogleVoiceEvent(nowEv);
        }

        // Breeno Screen Touch / side-key guard classification
        if (!pkg.isEmpty() && drv.isScreenTouchPackage(pkg, cfg)) {
            boolean camActive = isCameraContextActive();
            EventClassification c = drv.classifyEvent(pkg, cls, evType, camActive, cfg);
            if (c.kind == EventClassification.Kind.SCREEN_TOUCH_OVERLAY && h.isVtouchCtsEnabled()) {
                handleOverlayForCircleToSearch(c.matcher, c.pkg, c.cls);
                return;
            }
            if (c.kind == EventClassification.Kind.SCREEN_TOUCH_IGNORED
                    || c.kind == EventClassification.Kind.HARDWARE_KEY_GUARD) {
                return;
            }
        }

        // Empty-package fallback scan (throttled 180 ms; skipped when screen is off)
        if (pkg.isEmpty() && (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
            if (!h.isScreenInteractiveNow() && pendingCtsMatcher == null) {
                return;
            }
            long nowScan = SystemClock.elapsedRealtime();
            if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    && pendingCtsMatcher == null
                    && (nowScan - lastEmptyWindowScanMs) < 180L) {
                if (!deferredEmptyWindowScanScheduled) {
                    deferredEmptyWindowScanScheduled = true;
                    handler().postDelayed(deferredEmptyWindowScanRunnable, 180L);
                }
                return;
            }
            lastEmptyWindowScanMs = nowScan;
            performEmptyWindowOverlayScan(evType, cls, nowScan);
        }
    }

    private boolean dispatchClassifiedFastEvent(EventClassification c, int evType) {
        if (c == null || c.kind == EventClassification.Kind.NONE) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        switch (c.kind) {
            case HARDWARE_KEY_GUARD:
                lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [hw_key_guard:" + c.reason + "]";
                return true;
            case NATIVE_ASSISTANT_SETTINGS: {
                boolean isContent = (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
                if (PowerButtonCycleHelper.shouldLatchAssistantSettings(isContent, breenoSettingsActive, c.cls)) {
                    breenoSettingsActive = true;
                    breenoSettingsIgnoreUntilMs = now + (isContent ? 6000L : 8000L);
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings]";
                    Log.i(TAG, "breeno_ignore settings ev=" + eventTypeTag(evType) + " cls=" + c.cls);
                } else {
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings_widget_content]";
                }
                return true;
            }
            case NATIVE_ASSISTANT_OVERLAY: {
                boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                        breenoSettingsActive, now, breenoSettingsIgnoreUntilMs,
                        isState, isActiveWindowNativeAssistant())) {
                    breenoSettingsActive = false;
                    breenoSettingsIgnoreUntilMs = 0L;
                }
                if (!breenoSettingsActive && now >= breenoSettingsIgnoreUntilMs) {
                    triggerGeminiFromBreeno(c.pkg, c.cls, evType);
                }
                return true;
            }
            case WALLET_SETTINGS:
                walletSettingsIgnoreUntilMs = now + 5000L;
                if (pendingCtsMatcher != null && drv.isNativeWalletPackage(pendingCtsMatcher, cfg)) {
                    pendingCtsMatcher = null;
                    handler().removeCallbacks(ctsDismissWatcherRunnable);
                }
                return true;
            case WALLET_OVERLAY:
                if (now < ctsExitCooldownUntilMs) {
                    if (shouldDismissResidualWallet(now, ctsExitCooldownUntilMs,
                            lastCtsResidualWalletDismissMs, host.isGoogleFloatyVisible())) {
                        lastCtsResidualWalletDismissMs = now;
                        host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    }
                    return true;
                }
                if (now >= walletSettingsIgnoreUntilMs) {
                    handleOverlayForCircleToSearch(c.matcher, c.pkg, c.cls);
                }
                return true;
            case SCREEN_TOUCH_OVERLAY:
                if (host.isVtouchCtsEnabled() || host.isBottomPillEnabled()) {
                    handleOverlayForCircleToSearch(c.matcher, c.pkg, c.cls);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    // ---- ColorOS Breeno / Mind Space 0.5 s power-hold cycle ----

    private final Runnable bottomPillHijackLaunchRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()
                    || host.isForegroundAppBlacklisted() || !host.isBottomPillEnabled()) {
                return;
            }
            if (isActiveWindowNativeAssistant()) {
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            }
            int act = host.getBottomPillAction();
            BottomPillOverlayController pill = host.getBottomPillController();
            if (pill != null && (act == GeminiPowerService.ACTION_CTS
                    || act == GeminiPowerService.ACTION_GEMINI
                    || act == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                    || act == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN)) {
                pill.setTemporarilySuppressed(true);
                handler().removeCallbacks(unsuppressBottomPillRunnable);
                handler().postDelayed(unsuppressBottomPillRunnable, 1800L);
            }
            host.executeConfiguredTriggerAction(act, "bottom_pill_overlay");
        }
    };

    private void triggerGeminiFromBreeno(String pkg, String cls, int evType) {
        EffectiveDriverConfig cfg = profile();
        if (cfg.killSwitchAssistantIntercept) {
            return;
        }
        long now = SystemClock.elapsedRealtime();

        if (pendingAssistantLaunchActive) {
            if (pendingAssistantBehindPowerMenu && isActiveWindowNativeAssistant()) {
                pendingAssistantSawFocus = true;
                powerDialogLikelyOpen = false;
                long sinceLastBack = pendingAssistantLastBackMs == 0L
                        ? Long.MAX_VALUE : (now - pendingAssistantLastBackMs);
                if (pendingAssistantOverlayBacks < PowerButtonCycleHelper.OCCLUDED_MAX_ASSISTANT_BACKS
                        && sinceLastBack >= PowerButtonCycleHelper.OCCLUDED_ASSISTANT_BACK_GAP_MS) {
                    pendingAssistantOverlayBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    handler().removeCallbacks(pendingGeminiLaunchRunnable);
                    handler().postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                }
            }
            return;
        }

        if (residualAssistantSweepUntilMs != 0L && now < residualAssistantSweepUntilMs) {
            if (PowerButtonCycleHelper.shouldSweepResidualAssistant(
                    now, residualAssistantSweepUntilMs, residualAssistantSweepCount,
                    residualAssistantLastSweepMs, isActiveWindowNativeAssistant())) {
                residualAssistantSweepCount++;
                residualAssistantLastSweepMs = now;
                residualSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
                lastPowerCyclePath = "residual_sweep_" + residualAssistantSweepCount;
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                return;
            }
        }
        if (residualSweepCooldownUntilMs != 0L && now < residualSweepCooldownUntilMs) {
            return;
        }

        // BottomPill vs native nav-bar long-press conflict guard
        if (host.isBottomPillEnabled() && PowerButtonCycleHelper.isBottomPillAssistantConflict(
                now, bottomPillTouchingNow, lastBottomPillTouchDownMs,
                lastBottomPillHoldAttemptMs, lastBottomPillTriggerMs)) {
            if ((now - lastBottomPillHijackDismissMs) < 220L) {
                return;
            }
            lastBottomPillHijackDismissMs = now;
            lastAssistantIgnoredEvent = pkg + "/" + cls + " [bottom_pill_guard]";
            lastPowerCyclePath = "bottom_pill_guard";
            bottomPillHijackCount++;
            boolean activeIsAsstNow = isActiveWindowNativeAssistant();
            if (activeIsAsstNow) {
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            }
            boolean needsPillLaunch = lastBottomPillTriggerMs == 0L
                    || (now - lastBottomPillTriggerMs) >= PowerButtonCycleHelper.BOTTOM_PILL_DEDUP_LAUNCH_MS;
            if (needsPillLaunch) {
                BottomPillOverlayController pill = host.getBottomPillController();
                if (pill != null) {
                    pill.cancelPendingHoldTrigger();
                }
                lastBottomPillTriggerMs = now;
                host.incrementBottomPillTriggerCount();
                handler().removeCallbacks(bottomPillHijackLaunchRunnable);
                handler().postDelayed(bottomPillHijackLaunchRunnable, activeIsAsstNow ? 45L : 10L);
            }
            return;
        }

        long sinceLastTrigger = now - lastTriggerTime;
        AssistantTiming timing = AssistantTiming.read(host.getServiceContext(), cfg);
        long effDebounce = timing.debounce();
        if (sinceLastTrigger < effDebounce) {
            boolean allowPostPower = lastGeminiOpenTime == 0L
                    && powerDialogShownSinceLastTrigger
                    && lastPowerDialogShownMs != 0L
                    && (now - lastPowerDialogShownMs) >= PowerButtonCycleHelper.POST_POWER_DIALOG_MIN_OPEN_MS
                    && sinceLastTrigger >= PowerButtonCycleHelper.POST_POWER_DIALOG_FAST_DEBOUNCE_MS;
            boolean allowFastSecond = lastGeminiOpenTime != 0L
                    && geminiFloatySeenSinceLastLaunch
                    && sinceLastTrigger >= PowerButtonCycleHelper.FAST_SECOND_HOLD_DEBOUNCE_MS;
            if (!allowPostPower && !allowFastSecond) {
                return;
            }
            boolean activeIsAsstFast = isActiveWindowNativeAssistant();
            boolean powerDlgFast = !activeIsAsstFast && isPowerDialogWindowVisibleNow(now, cfg, true);
            effDebounce = PowerButtonCycleHelper.effectiveAssistantDebounceMs(
                    timing.debounce(),
                    lastGeminiOpenTime != 0L,
                    geminiFloatySeenSinceLastLaunch,
                    powerDialogShownSinceLastTrigger,
                    lastPowerDialogShownMs != 0L ? (now - lastPowerDialogShownMs) : 0L,
                    activeIsAsstFast,
                    powerDlgFast);
            if (sinceLastTrigger < effDebounce) {
                return;
            }
        }

        long sinceLastGemini = now - lastGeminiOpenTime;
        boolean secondHoldWindow = host.isDoublePowerMenuEnabled()
                && lastGeminiOpenTime != 0L
                && sinceLastGemini >= effDebounce
                && (sinceLastGemini <= 3200L || (sinceLastGemini <= 5000L && host.isGoogleFloatyVisible()));

        if (secondHoldWindow && (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || cls.isEmpty())
                && !isMatchingOverlayVisible(pkg)) {
            lastAssistantIgnoredEvent = pkg + "/" + cls + " [stale_2nd_teardown]";
            return;
        }

        lastAssistantEvent = pkg + "/" + cls + " [" + eventTypeTag(evType) + "]";
        lastTriggerTime = now;
        assistantTriggerCount++;
        host.notifyStatusChanged();

        if (secondHoldWindow) {
            lastGeminiOpenTime = 0L;
            geminiFloatySeenSinceLastLaunch = false;
            host.cancelActiveVoiceSessionTimers();
            pendingAssistantLaunchActive = false;
            pendingAssistantBehindPowerMenu = false;
            residualAssistantSweepUntilMs = 0L;
            residualAssistantSweepCount = 0;
            residualAssistantLastSweepMs = 0L;
            residualSweepCooldownUntilMs = 0L;
            pendingPowerDialogRetry = false;
            lastPowerCyclePath = "2nd_power_dialog";
            handler().removeCallbacks(pendingGeminiLaunchRunnable);
            handler().removeCallbacks(pendingPowerDialogRunnable);

            Log.i(TAG, "power_hold -> 2nd_power_dialog sinceGemini=" + sinceLastGemini + "ms pkg=" + pkg);
            host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            handler().postDelayed(pendingPowerDialogRunnable, 60L);
            return;
        }

        handler().removeCallbacks(pendingPowerDialogRunnable);
        handler().removeCallbacks(pendingGeminiLaunchRunnable);
        residualAssistantSweepUntilMs = 0L;
        residualAssistantSweepCount = 0;
        residualAssistantLastSweepMs = 0L;
        residualSweepCooldownUntilMs = 0L;
        powerDialogShownSinceLastTrigger = false;
        geminiFloatySeenSinceLastLaunch = false;

        boolean activeIsAsst = isActiveWindowNativeAssistant();
        boolean powerDlgVisible = !activeIsAsst && isPowerDialogWindowVisibleNow(now, cfg, true);
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean recentUnclosed = !activeIsAsst
                && powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < 15_000L;
        boolean behindPowerMenu = !activeIsAsst && (powerDlgVisible || recentUnclosed);

        lastGeminiOpenTime = now;
        if (!GeminiPowerService.isVolumeAction(host.getPowerHoldAction())) host.thawGoogleAssistant();

        if (behindPowerMenu) {
            pendingAssistantLaunchActive = true;
            pendingAssistantBehindPowerMenu = true;
            pendingAssistantSawFocus = false;
            pendingAssistantStartMs = now;
            pendingAssistantPowerDialogGoneMs = powerDlgVisible ? 0L : now;
            pendingAssistantOverlayBacks = 0;
            if (powerDlgVisible) {
                pendingAssistantPowerBacks = 1;
                pendingAssistantLastBackMs = now;
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            } else {
                pendingAssistantPowerBacks = 0;
                pendingAssistantLastBackMs = 0L;
            }
            lastPowerCyclePath = powerDlgVisible ? "gemini_through_power_dialog" : "gemini_post_power_wait";
            handler().postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
            return;
        }

        powerDialogLikelyOpen = false;
        pendingAssistantLaunchActive = true;
        pendingAssistantBehindPowerMenu = false;
        pendingGeminiLaunchRetry = false;
        lastPowerCyclePath = "gemini_direct";
        Log.i(TAG, "power_hold -> gemini_direct ev=" + eventTypeTag(evType) + " pkg=" + pkg);
        boolean locked = host.isKeyguardLockedNow();
        long delay = timing.settle(driver().getNativeAssistantSettleMs(cfg), locked, false);
        pendingSample = new AssistantTiming.Sample(timing, delay, locked, false);
        host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        handler().postDelayed(pendingGeminiLaunchRunnable, delay);
    }

    private final Runnable pendingPowerDialogRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()) {
                return;
            }
            if (!pendingPowerDialogRetry && isActiveWindowNativeAssistant()) {
                pendingPowerDialogRetry = true;
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                handler().postDelayed(this, 45L);
                return;
            }
            pendingPowerDialogRetry = false;
            host.showSystemPowerDialogBase();
        }
    };

    private final Runnable pendingGeminiLaunchRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()) {
                pendingAssistantLaunchActive = false;
                pendingAssistantBehindPowerMenu = false;
                return;
            }
            if (pendingAssistantBehindPowerMenu) {
                long now = SystemClock.elapsedRealtime();
                long elapsed = now - pendingAssistantStartMs;
                EffectiveDriverConfig cfg = profile();
                boolean activeIsAsst = isActiveWindowNativeAssistant();
                if (activeIsAsst) {
                    pendingAssistantSawFocus = true;
                    powerDialogLikelyOpen = false;
                }
                boolean powerDlgVisible = !activeIsAsst && isPowerDialogWindowVisibleNow(now, cfg, true);
                if (powerDlgVisible) {
                    pendingAssistantPowerDialogGoneMs = 0L;
                } else if (pendingAssistantPowerDialogGoneMs == 0L) {
                    pendingAssistantPowerDialogGoneMs = now;
                }
                boolean anyAsstVisible = activeIsAsst || isAnyNativeAssistantWindowVisible(true);
                long sinceLastBack = pendingAssistantLastBackMs == 0L
                        ? Long.MAX_VALUE : (now - pendingAssistantLastBackMs);
                long sincePowerGone = pendingAssistantPowerDialogGoneMs == 0L
                        ? 0L : (now - pendingAssistantPowerDialogGoneMs);

                PowerButtonCycleHelper.OccludedPollAction act = PowerButtonCycleHelper.evaluateOccludedDismissStep(
                        elapsed, activeIsAsst, powerDlgVisible, anyAsstVisible,
                        pendingAssistantSawFocus, sinceLastBack,
                        pendingAssistantPowerBacks, pendingAssistantOverlayBacks, sincePowerGone);
                if (act == PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_ASSISTANT) {
                    pendingAssistantOverlayBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_POWER_DIALOG) {
                    pendingAssistantPowerBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.WAIT) {
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }

                pendingAssistantLaunchActive = false;
                pendingAssistantBehindPowerMenu = false;
                powerDialogLikelyOpen = false;
                lastTriggerTime = now;
                lastGeminiOpenTime = now;
                if (!pendingAssistantSawFocus || anyAsstVisible) {
                    residualAssistantSweepUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_WINDOW_MS;
                    residualAssistantSweepCount = 0;
                    residualAssistantLastSweepMs = 0L;
                    residualSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
                }
                lastPowerCyclePath = "gemini_after_power_dialog(p=" + pendingAssistantPowerBacks
                        + ",a=" + pendingAssistantOverlayBacks + "," + elapsed + "ms)";
            } else {
                if (!pendingGeminiLaunchRetry && isActiveWindowNativeAssistant()) {
                    pendingGeminiLaunchRetry = true;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    handler().postDelayed(this, 35L);
                    return;
                }
                pendingGeminiLaunchRetry = false;
                pendingAssistantLaunchActive = false;
                if (pendingSample != null) pendingSample.complete();
                pendingSample = null;
            }
            long t0 = SystemClock.elapsedRealtime();
            int powerAct = host.getPowerHoldAction();
            if (powerAct == GeminiPowerService.ACTION_GEMINI) {
                host.launchGeminiVoice();
            } else {
                host.executeConfiguredTriggerAction(powerAct, "power_hold");
            }
            lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
            Log.i(TAG, "power_hold -> gemini_launched invokeMs=" + lastGeminiInvokeMs + " path=" + lastPowerCyclePath);
        }
    };

    // ---- Frame-0 Wallet / Breeno Touch CTS dismissal ----

    private final Runnable ctsDismissWatcherRunnable = new Runnable() {
        @Override
        public void run() {
            String matcher = pendingCtsMatcher;
            if (host == null || matcher == null) {
                return;
            }
            OemInterceptionDriver drv = driver();
            EffectiveDriverConfig cfg = profile();
            long now = SystemClock.elapsedRealtime();
            long totalElapsed = now - pendingCtsStartTime;
            boolean isWallet = drv.isNativeWalletPackage(matcher, cfg);
            int configuredWalletAct = host.getWalletAction();
            int speed = host.getWalletSpeedPref();
            WalletDismissPolicy policy = drv.getWalletDismissPolicy(
                    speed, !isWallet || configuredWalletAct == GeminiPowerService.ACTION_CTS, cfg);

            long pollMs = isWallet ? policy.pollMs : 18L;
            boolean visible = isMatchingOverlayVisible(matcher);

            if (visible) {
                if (!pendingCtsSawOverlay) {
                    pendingCtsSawOverlay = true;
                    pendingCtsFirstSeenTime = now;
                }
                pendingCtsGoneTime = 0L;
                if (totalElapsed > 2400L) {
                    lastCtsDismissMs = totalElapsed;
                    lastCtsBackCount = pendingCtsBackCount;
                    lastCtsStatus = "dismiss_timeout_aborted";
                    pendingCtsMatcher = null;
                    host.notifyStatusChanged();
                    return;
                }
                long sinceFirstSeen = now - pendingCtsFirstSeenTime;
                boolean activeFocused = isActiveWindowMatching(matcher);
                long firstBackDelayMs = isWallet ? (activeFocused ? 0L : policy.firstBackDelayMs) : 20L;
                long backRetryGapMs = isWallet ? policy.backRetryGapMs : 180L;
                int maxBacks = isWallet ? policy.maxBacks : 2;
                boolean allowUnfocused = isWallet && policy.allowRetryWithoutActiveFocus;

                if (pendingCtsBackCount == 0 && (activeFocused || allowUnfocused || sinceFirstSeen >= firstBackDelayMs)) {
                    if (!host.isGoogleFloatyVisible()) {
                        host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                        pendingCtsBackCount = 1;
                        lastCtsBackTime = now;
                    }
                } else if (pendingCtsBackCount > 0 && pendingCtsBackCount < maxBacks
                        && (activeFocused || allowUnfocused)
                        && !host.isGoogleFloatyVisible()
                        && (now - lastCtsBackTime >= backRetryGapMs)) {
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    pendingCtsBackCount++;
                    lastCtsBackTime = now;
                }
                handler().postDelayed(this, pollMs);
                return;
            }

            long coldStartWaitMs = isWallet
                    ? (pendingCtsBackCount > 0 ? policy.coldStartAfterBackWaitMs : policy.coldStartWaitMs)
                    : 200L;
            if (!pendingCtsSawOverlay && totalElapsed < coldStartWaitMs) {
                handler().postDelayed(this, pollMs);
                return;
            }

            if (pendingCtsGoneTime == 0L) {
                pendingCtsGoneTime = now;
                handler().postDelayed(this, pollMs);
                return;
            }

            long settleDelayMs = isWallet
                    ? (policy.settleDelayMs + (pendingCtsBackCount >= 2 ? policy.extraMultiBackSettleMs : 0L))
                    : 150L;
            if (now - pendingCtsGoneTime < settleDelayMs) {
                handler().postDelayed(this, pollMs);
                return;
            }

            lastCtsTriggerTime = now;
            lastCtsDismissMs = totalElapsed;
            lastCtsBackCount = pendingCtsBackCount;
            lastCtsStatus = pendingCtsSawOverlay ? "cts_launched_after_dismiss" : "cts_launched_direct";
            String srcTag = drv.isScreenTouchPackage(matcher, cfg) ? "vtouch" : "power_wallet";
            pendingCtsMatcher = null;

            if ("power_wallet".equals(srcTag)) {
                if (configuredWalletAct == GeminiPowerService.ACTION_CTS) {
                    host.launchCircleToSearch(srcTag);
                } else {
                    lastCtsStatus = "action_" + configuredWalletAct + "_ok";
                    host.executeConfiguredTriggerAction(configuredWalletAct, srcTag);
                }
            } else {
                host.launchCircleToSearch(srcTag);
            }
            host.notifyStatusChanged();
        }
    };

    private void handleOverlayForCircleToSearch(String matcher, String pkg, String cls) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        long now = SystemClock.elapsedRealtime();
        if (matcher.equals(pendingCtsMatcher)) {
            if (isMatchingOverlayVisible(matcher)) {
                if (!pendingCtsSawOverlay) {
                    pendingCtsSawOverlay = true;
                    pendingCtsFirstSeenTime = now;
                }
                pendingCtsGoneTime = 0L;
            }
            return;
        }
        if (now < ctsExitCooldownUntilMs) {
            if (drv.isNativeWalletPackage(pkg, cfg) && shouldDismissResidualWallet(
                    now, ctsExitCooldownUntilMs, lastCtsResidualWalletDismissMs, host.isGoogleFloatyVisible())) {
                lastCtsResidualWalletDismissMs = now;
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            }
            return;
        }
        if (ctsSessionActive && (now - lastCtsSessionLaunchMs) < 12000L && host.isGoogleFloatyVisible()) {
            return;
        }
        if (now - lastCtsTriggerTime < cfg.ctsDebounceMs) {
            return;
        }
        lastCtsEvent = pkg + "/" + cls;
        pendingCtsMatcher = matcher;
        pendingCtsStartTime = now;
        pendingCtsFirstSeenTime = 0L;
        pendingCtsGoneTime = 0L;
        lastCtsBackTime = 0L;
        pendingCtsBackCount = 0;
        pendingCtsSawOverlay = false;
        lastCtsStatus = "dismissing_overlay";

        boolean isWallet = drv.isNativeWalletPackage(matcher, cfg);
        int configuredAct = host.getWalletAction();
        if (!isWallet || !GeminiPowerService.isVolumeAction(configuredAct)) host.thawGoogleAssistant();
        int speed = host.getWalletSpeedPref();
        WalletDismissPolicy policy = drv.getWalletDismissPolicy(
                speed, !isWallet || configuredAct == GeminiPowerService.ACTION_CTS, cfg);

        if (isWallet && policy.frame0Back && !host.isGoogleFloatyVisible()) {
            boolean seenNow = isMatchingOverlayVisible(matcher);
            if (seenNow || (cls != null && cls.toLowerCase(Locale.ROOT).contains("activity"))) {
                pendingCtsSawOverlay = true;
                pendingCtsFirstSeenTime = now;
            }
            host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            pendingCtsBackCount = 1;
            lastCtsBackTime = now;
        } else if (isMatchingOverlayVisible(matcher)) {
            pendingCtsSawOverlay = true;
            pendingCtsFirstSeenTime = now;
            if (isActiveWindowMatching(matcher) && !host.isGoogleFloatyVisible()) {
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                pendingCtsBackCount = 1;
                lastCtsBackTime = now;
            }
        }
        host.cancelCtsVerifyRetry();
        handler().removeCallbacks(ctsDismissWatcherRunnable);
        handler().postDelayed(ctsDismissWatcherRunnable, isWallet ? policy.pollMs : 18L);
    }

    // ---- Empty-package overlay scan ----

    private final Runnable deferredEmptyWindowScanRunnable = new Runnable() {
        @Override
        public void run() {
            deferredEmptyWindowScanScheduled = false;
            if (host == null || !host.isMasterEnabled() || host.isForegroundAppBlacklisted()) {
                return;
            }
            long nowScan = SystemClock.elapsedRealtime();
            lastEmptyWindowScanMs = nowScan;
            performEmptyWindowOverlayScan(AccessibilityEvent.TYPE_WINDOWS_CHANGED, "", nowScan);
        }
    };

    private void performEmptyWindowOverlayScan(int evType, String cls, long nowScan) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence rootPkgCs = active.getPackageName();
                String rootPkg = rootPkgCs != null ? rootPkgCs.toString() : "";
                active.recycle();
                if (!rootPkg.isEmpty()) {
                    EventClassification c = drv.classifyEvent(rootPkg, cls, evType, false, cfg);
                    if (c.kind == EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY) {
                        boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                        if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                                breenoSettingsActive, nowScan, breenoSettingsIgnoreUntilMs, isState, true)) {
                            breenoSettingsActive = false;
                            breenoSettingsIgnoreUntilMs = 0L;
                        }
                        if (!breenoSettingsActive && nowScan >= breenoSettingsIgnoreUntilMs) {
                            triggerGeminiFromBreeno(rootPkg, cls.isEmpty() ? "active_root" : cls, evType);
                            return;
                        }
                    }
                    if (c.kind == EventClassification.Kind.WALLET_OVERLAY
                            && host.isWalletCtsEnabled() && nowScan >= walletSettingsIgnoreUntilMs) {
                        handleOverlayForCircleToSearch(c.matcher, rootPkg, cls);
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        String foundWallet = null;
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows == null) return;
            if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                    breenoSettingsActive, nowScan, breenoSettingsIgnoreUntilMs,
                    evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                    isActiveWindowNativeAssistant())) {
                breenoSettingsActive = false;
                breenoSettingsIgnoreUntilMs = 0L;
            }
            boolean canCatchAsst = !breenoSettingsActive && nowScan >= breenoSettingsIgnoreUntilMs
                    && !cfg.killSwitchAssistantIntercept;
            boolean canCatchWallet = host.isWalletCtsEnabled() && nowScan >= walletSettingsIgnoreUntilMs
                    && !cfg.killSwitchDoublePower;
            if (!canCatchAsst && !canCatchWallet) return;
            boolean allowBehindPower = canCatchAsst && isPowerDialogOpenForScan(nowScan, windows, cfg);
            for (AccessibilityWindowInfo w : windows) {
                if (w == null) continue;
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                if (b.width() < 24 || b.height() < 24) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null) {
                    CharSequence p = root.getPackageName();
                    String wPkg = p != null ? p.toString() : "";
                    boolean visible = root.isVisibleToUser();
                    root.recycle();
                    if (wPkg.isEmpty()) continue;
                    boolean behindHit = allowBehindPower
                            && w.getType() != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
                    if (canCatchAsst && b.width() >= 120 && b.height() >= 80 && (visible || behindHit)
                            && drv.isNativeAssistantPackage(wPkg, cfg)) {
                        triggerGeminiFromBreeno(wPkg, (visible ? "win_overlay_" : "win_behind_") + b.width() + "x" + b.height(), evType);
                        return;
                    }
                    if (canCatchWallet && foundWallet == null && drv.isNativeWalletPackage(wPkg, cfg)) {
                        foundWallet = drv.normalizeWalletMatcher(wPkg);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (foundWallet != null) {
            handleOverlayForCircleToSearch(foundWallet, foundWallet, cls);
        }
    }

    private final Runnable unsuppressBottomPillRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null) return;
            BottomPillOverlayController pill = host.getBottomPillController();
            if (pill != null) {
                String top = getTopAppWindowPackageSafe();
                if (!isGoogleOverlayPackage(top) && !host.isGoogleFloatyVisible()) {
                    pillAwaitingOverlayAppearance = false;
                    pill.setTemporarilySuppressed(false);
                } else {
                    handler().postDelayed(this, 800L);
                }
            }
        }
    };

    // ---- Lightweight window helpers ----

    private boolean isCameraContextActive() {
        OemInterceptionDriver drv = driver();
        if (drv.isCameraPackage(lastForegroundAppPkg)) return true;
        if (lastCameraVisibleTimeMs != 0L && (SystemClock.elapsedRealtime() - lastCameraVisibleTimeMs) < 3500L) {
            return true;
        }
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        boolean cam = p != null && drv.isCameraPackage(p.toString());
                        root.recycle();
                        if (cam) {
                            lastCameraVisibleTimeMs = SystemClock.elapsedRealtime();
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isActiveWindowNativeAssistant() {
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                boolean hit = p != null && driver().isNativeAssistantPackage(p.toString(), profile());
                active.recycle();
                return hit;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isAnyNativeAssistantWindowVisible(boolean includeHidden) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows == null) return false;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                if (b.width() < 120 || b.height() < 80) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null) {
                    CharSequence p = root.getPackageName();
                    boolean visible = includeHidden || root.isVisibleToUser();
                    root.recycle();
                    if (visible && p != null && drv.isNativeAssistantPackage(p.toString(), cfg)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isPowerDialogWindowVisibleNow(long now, EffectiveDriverConfig cfg, boolean allowFallback) {
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean fallbackAllowed = allowFallback
                && powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < PowerButtonCycleHelper.POWER_DIALOG_STALE_MS
                && !host.isKeyguardLockedNow();
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null && !windows.isEmpty()) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    CharSequence titleCs = w.getTitle();
                    if (titleCs != null && PowerButtonCycleHelper.isPowerDialogTitleOrClass(
                            titleCs.toString(), cfg.hardwareKeyGuardHints)) {
                        lastPowerDialogSeenMs = now;
                        return true;
                    }
                    if (fallbackAllowed && w.isActive()) {
                        Rect b = new Rect();
                        w.getBoundsInScreen(b);
                        if (b.width() >= 400 && b.height() >= 400) {
                            AccessibilityNodeInfo root = w.getRoot();
                            if (root != null) {
                                CharSequence p = root.getPackageName();
                                root.recycle();
                                if (p != null && isColorOsPowerDialogPackage(p.toString())) {
                                    return true;
                                }
                            } else if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM) {
                                return true;
                            }
                        }
                    }
                }
                return false;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isPowerDialogOpenForScan(
            long nowScan, List<AccessibilityWindowInfo> windows, EffectiveDriverConfig cfg) {
        if (lastPowerDialogShownMs != 0L
                && (nowScan - lastPowerDialogShownMs) < PowerButtonCycleHelper.POST_POWER_DIALOG_MIN_OPEN_MS) {
            return false;
        }
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean fallbackAllowed = powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (nowScan - lastPowerRef) < PowerButtonCycleHelper.POWER_DIALOG_STALE_MS
                && !host.isKeyguardLockedNow();
        for (AccessibilityWindowInfo w : windows) {
            if (w == null) continue;
            CharSequence titleCs = w.getTitle();
            if (titleCs != null && PowerButtonCycleHelper.isPowerDialogTitleOrClass(
                    titleCs.toString(), cfg.hardwareKeyGuardHints)) {
                lastPowerDialogSeenMs = nowScan;
                return true;
            }
            if (fallbackAllowed && w.isActive()) {
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                if (b.width() >= 400 && b.height() >= 400) {
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        root.recycle();
                        if (p != null && isColorOsPowerDialogPackage(p.toString())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean isActiveWindowMatching(String pkgPrefix) {
        if (pkgPrefix == null || pkgPrefix.isEmpty()) return false;
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                boolean hit = p != null && p.toString().startsWith(pkgPrefix);
                active.recycle();
                return hit;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isMatchingOverlayVisible(String pkgPrefix) {
        if (pkgPrefix == null) return false;
        if (isActiveWindowMatching(pkgPrefix)) return true;
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    Rect b = new Rect();
                    w.getBoundsInScreen(b);
                    if (b.width() < 24 || b.height() < 24) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        boolean hit = p != null && p.toString().startsWith(pkgPrefix);
                        root.recycle();
                        if (hit) return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private String getTopAppWindowPackageSafe() {
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                String s = p != null ? p.toString() : "";
                active.recycle();
                if (!s.isEmpty() && !isNonReturnableSystemPackage(s)) {
                    return s;
                }
            }
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    if (!w.isFocused() && !w.isActive()) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence pCs = root.getPackageName();
                        String p = pCs != null ? pCs.toString() : "";
                        root.recycle();
                        if (!p.isEmpty() && !isNonReturnableSystemPackage(p)) {
                            return p;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private boolean isLauncherOrRecentsPackage(String pkg) {
        OemInterceptionDriver drv = driver();
        return drv.isLauncherPackage(pkg) || drv.isRecentsPackage(pkg);
    }

    private boolean isNonReturnableSystemPackage(String pkg) {
        return driver().isNonReturnableSystemPackage(pkg, profile());
    }

    private boolean isOwnNonActivityEvent(String pkg, String cls) {
        if (!host.getOwnPackageName().equals(pkg)) return false;
        if (cls == null || cls.isEmpty()) return true;
        return !cls.endsWith(".InfoActivity") && !cls.endsWith(".AiEraserActivity");
    }

    private static boolean isGoogleOverlayPackage(String pkg) {
        return GSA_PKG.equals(pkg) || BARD_PKG.equals(pkg);
    }

    private static String eventTypeTag(int evType) {
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return "STATE";
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return "CONTENT";
        if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) return "WINDOWS";
        return String.valueOf(evType);
    }

    // ---- Diagnostics & telemetry getters ----

    @Override
    public int getAssistantTriggerCount() {
        return assistantTriggerCount;
    }

    @Override
    public String getLastAssistantEvent() {
        return lastAssistantEvent;
    }

    @Override
    public String getLastAssistantIgnoredEvent() {
        return lastAssistantIgnoredEvent;
    }

    @Override
    public long getLastGeminiInvokeMs() {
        return lastGeminiInvokeMs;
    }

    @Override
    public String getLastCtsEvent() {
        return lastCtsEvent;
    }

    @Override
    public String getLastCtsStatus() {
        return lastCtsStatus;
    }

    @Override
    public long getLastCtsDismissMs() {
        return lastCtsDismissMs;
    }

    @Override
    public int getLastCtsBackCount() {
        return lastCtsBackCount;
    }

    @Override
    public int getBottomPillReturnRestoreCount() {
        return 0;
    }

    @Override
    public String getLastNonLauncherAppPkg() {
        return lastNonLauncherAppPkg;
    }

    @Override
    public String getLastForegroundAppPkg() {
        return lastForegroundAppPkg;
    }

    @Override
    public void appendDumpDiagnostics(PrintWriter writer, long dumpNow) {
        writer.println("lastForegroundAppPkg=" + lastForegroundAppPkg);
        writer.println("assistantTriggerCount=" + assistantTriggerCount);
        writer.println("lastAssistantEvent=" + lastAssistantEvent);
        writer.println("lastAssistantIgnoredEvent=" + lastAssistantIgnoredEvent);
        writer.println("lastPowerCyclePath=" + lastPowerCyclePath);
        writer.println("powerDialogLikelyOpen=" + powerDialogLikelyOpen
                + " (shownAgeMs=" + (lastPowerDialogShownMs > 0L ? (dumpNow - lastPowerDialogShownMs) : -1L)
                + ", dismissedAgeMs=" + (lastPowerDialogDismissedMs > 0L ? (dumpNow - lastPowerDialogDismissedMs) : -1L) + ")");
        writer.println("breenoSettingsActive=" + breenoSettingsActive
                + " (ignoreLeftMs=" + Math.max(0L, breenoSettingsIgnoreUntilMs - dumpNow) + ")");
        writer.println("lastGeminiOpenAgeMs=" + (lastGeminiOpenTime > 0L ? (dumpNow - lastGeminiOpenTime) : -1L));
        writer.println("lastGeminiInvokeMs=" + lastGeminiInvokeMs);
        writer.println("lastCtsEvent=" + lastCtsEvent);
        writer.println("lastCtsStatus=" + lastCtsStatus);
        writer.println("lastCtsDismissMs=" + lastCtsDismissMs);
        writer.println("lastCtsBackCount=" + lastCtsBackCount);
        writer.println("bottomPillHijackCount=" + bottomPillHijackCount);
        writer.println("lastNonLauncherAppPkg=" + lastNonLauncherAppPkg);
    }
}
