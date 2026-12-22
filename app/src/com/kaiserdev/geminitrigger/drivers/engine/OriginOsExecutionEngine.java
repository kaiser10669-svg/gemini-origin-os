package com.kaiserdev.geminitrigger.drivers.engine;

import com.kaiserdev.geminitrigger.AssistantTiming;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Rect;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.BottomPillOverlayController;
import com.kaiserdev.geminitrigger.GeminiPowerService;
import com.kaiserdev.geminitrigger.PowerButtonCycleHelper;
import com.kaiserdev.geminitrigger.VoiceAssistInvoker;
import com.kaiserdev.geminitrigger.drivers.EventClassification;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.OriginScanSession;
import com.kaiserdev.geminitrigger.drivers.WalletDismissPolicy;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.io.PrintWriter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Fully isolated runtime execution engine for OriginOS (Vivo + iQOO).
 *
 * Verbatim 1-for-1 behavioral port of v6.2.1-vivo-baseline (598bee8):
 *  - 0.5 s power-hold cycle: 1st -> Gemini, 2nd (750 ms fast debounce) -> Power Menu,
 *    3rd -> instant Gemini over back-immune VivoShutdownActionDialog (com.vivo.systemuiplugin)
 *    with 12 ms high-frequency occluded sweep + early AUDIO_MIC wakeup behind Power Menu.
 *  - Zero-Flash double-power bridge (vivo.intent.action.NFC_BUS_SWINGSPLASH).
 *  - Vivo Wallet / VTouch / Jovi Circle-to-Search overlay dismissal watcher.
 *  - BottomPill vs system_navigation_wake_up_switch touch-correlation hijack guard.
 *  - QuickStep startExistingRecents Wave-1 + Wave-2 Return-to-App guard.
 */
public final class OriginOsExecutionEngine implements OemExecutionEngine {

    private static final String TAG = "OriginOsExecEngine";
    private static final String GSA_PKG = "com.google.android.googlequicksearchbox";
    private static final String BARD_PKG = "com.google.android.apps.bard";
    private static final String VIVO_COPILOT_PKG = "com.vivo.ai.copilot";

    private static volatile long lastDirectDoublePowerMs = 0L;

    public enum HoldOutcome {
        IGNORE_DEBOUNCE,
        SECOND_HOLD_POWER_DIALOG,
        INSTANT_OVER_BACK_IMMUNE_POWER_DIALOG,
        OCCLUDED_BACK_DISMISS,
        DIRECT_GEMINI
    }

    private EngineHostBridge host;
    private EffectiveDriverConfig activeProfile;

    // Power-hold cycle & Copilot interception state
    private long lastTriggerTime = 0L;
    private long lastGeminiOpenTime = 0L;
    private long lastCtsTriggerTime = 0L;
    private int assistantTriggerCount = 0;
    private String lastAssistantEvent = "none";
    private String lastAssistantIgnoredEvent = "none";
    private long lastGeminiInvokeMs = 0L;
    private AssistantTiming.Sample pendingSample;
    private boolean copilotSettingsActive = false;
    private long copilotSettingsIgnoreUntilMs = 0L;
    private long lastSettingsContextMs = 0L;
    private long lastPowerDialogShownMs = 0L;
    private long lastPowerDialogSeenMs = 0L;
    private long lastPowerDialogDismissedMs = 0L;
    private boolean powerDialogLikelyOpen = false;
    private boolean powerDialogShownSinceLastTrigger = false;
    private boolean pendingAssistantLaunchActive = false;
    private boolean pendingAssistantOccluded = false;
    private boolean pendingAssistantSawAssistantFocused = false;
    private long pendingAssistantStartMs = 0L;
    private long pendingAssistantLastBackMs = 0L;
    private long pendingAssistantPowerDialogGoneMs = 0L;
    private int pendingAssistantPowerBacks = 0;
    private int pendingAssistantOverlayBacks = 0;
    private long occludedAssistantSweepUntilMs = 0L;
    private long occludedAssistantLastSweepMs = 0L;
    private int occludedAssistantSweepCount = 0;
    private long occludedSweepCooldownUntilMs = 0L;
    private long occludedSweepPollStartMs = 0L;
    private boolean occludedSweepSawAssistant = false;
    private boolean geminiFloatySeenSinceLastLaunch = false;
    private final Set<Integer> powerDialogBaselineRecSessions = new HashSet<Integer>();
    private boolean pendingPowerDialogRetry = false;
    private int pendingGeminiLaunchRetries = 0;
    private String lastPowerCyclePath = "idle";

    // Hi Jovi / Xiao V DSP voice-wakeup disambiguation (never triggers 2nd-hold Power Menu)
    private long lastVoiceWakeupSignalMs = 0L;
    private long lastLockedScreenOnMs = 0L;
    private long immediateWakeUntilMs;
    private long pendingBackRetryAfterMs;
    private long lastDismissStartMs;
    private long lastWakeToDismissMs = -1L;
    private long lastDismissToLaunchMs = -1L;
    private long lastWakeEventAgeMs = -1L;
    private int lastWakeEventType;
    private boolean pendingTriggerFromVoiceWakeup = false;

    // BottomPill vs native nav-bar long-press conflict guard
    private boolean bottomPillTouchingNow = false;
    private long lastBottomPillTouchDownMs = 0L;
    private long lastBottomPillHoldAttemptMs = 0L;
    private long lastBottomPillTriggerMs = 0L;
    private long lastBottomPillHijackDismissMs = 0L;
    private int bottomPillHijackCount = 0;

    // Wallet / VTouch CTS dismissal watcher state
    private String pendingCtsMatcher = null;
    private final OriginScanSession scanner = new OriginScanSession();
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

    // Foreground / camera / empty-window scan state
    private String lastForegroundAppPkg = "";
    private long lastCameraVisibleTimeMs = 0L;
    private long lastEmptyWindowScanMs = 0L;
    private boolean deferredEmptyWindowScanScheduled = false;

    // Settings/BlueAI/OfflineModels 140ms race guard (prevents ev=WINDOWS/CONTENT firing 18-40ms before ev=STATE)
    private String pendingSettingsRacePkg = "";
    private String pendingSettingsRaceCls = "";
    private int pendingSettingsRaceEvType = 0;
    private boolean pendingSettingsRaceScheduled = false;

    // QuickStep Return-to-App Guard (prevents Home hijack on CTS Back exit)
    private String lastNonLauncherAppPkg = "";
    private long lastNonLauncherAppTimeMs = 0L;
    private boolean isCurrentlyOnLauncher = false;
    private long launcherBecameVisibleMs = 0L;
    private String pendingTouchDownAppPkg = "";
    private long pendingTouchDownTimeMs = 0L;
    private String bottomPillOriginAppPkg = "";
    private long bottomPillCtsLaunchMs = 0L;
    private boolean bottomPillSawGoogleCts = false;
    private String bottomPillPostRestorePkg = "";
    private long bottomPillPostRestoreUntilMs = 0L;
    private long bottomPillLastRestoreDispatchMs = 0L;
    private int bottomPillPostRestoreRetries = 0;
    private int bottomPillReturnRestoreCount = 0;
    private boolean pillAwaitingOverlayAppearance = false;

    // ---- Pure-JVM testable OriginOS package & transition helpers ----

    public static boolean isOriginOsPowerDialogPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        return PowerButtonCycleHelper.isGenericPowerDialogPackage(pkg)
                || "com.vivo.frameworkui".equals(pkg)
                || "com.vivo.systemuiplugin".equals(pkg)
                || "com.vivo.globalactions".equals(pkg);
    }

    /**
     * OriginOS 7's VivoShutdownActionDialog (com.vivo.systemuiplugin) ignores KEYCODE_BACK
     * completely and only dismisses ~95-120 ms after VoiceInteraction showSession triggers
     * CLOSE_SYSTEM_DIALOGS in system_server.
     */
    public static boolean isBackImmunePowerDialogPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        return "com.vivo.systemuiplugin".equals(pkg)
                || "com.vivo.globalactions".equals(pkg);
    }

    /**
     * Transient biometric/HUD/IME overlays (e.g. com.vivo.fingerprintui on OriginOS 7)
     * that must NEVER clear powerDialogLikelyOpen while GlobalActions is still shown.
     */
    public static boolean isOriginOsTransientOverlayPackage(String pkg) {
        if (PowerButtonCycleHelper.isGenericTransientOverlayPackage(pkg)) {
            return true;
        }
        String low = pkg.toLowerCase(Locale.ROOT);
        return "com.vivo.fingerprintui".equals(low)
                || "com.vivo.udfp".equals(low)
                || "com.vivo.smartshot".equals(low)
                || "com.vivo.nightpearl".equals(low)
                || "com.vivo.floatingball".equals(low);
    }

    /**
     * Pure-JVM guard deciding whether leaving a Vivo settings / VoiceWakeup screen should
     * immediately clear a temporary user_settings_pause (preventing a 90s blind blackout
     * where "Hi, Jovi" opens Chinese BlueLM right after the user closes Hi Jovi settings!).
     */
    public static boolean shouldAutoClearCopilotPauseOnWindow(
            boolean isLauncher,
            boolean isOwnActivity,
            boolean isSystemOrOverlay,
            boolean isVivoSettingsOrAiHub,
            boolean isVivoSettingsClass,
            boolean blueLmWizardActive,
            long nowMs,
            long pauseSetAtMs) {
        if (blueLmWizardActive) return false;
        if (pauseSetAtMs > 0L && (nowMs - pauseSetAtMs) < 1800L) return false;
        if (isVivoSettingsOrAiHub || isVivoSettingsClass) return false;
        if (isLauncher || isOwnActivity) return true;
        return !isSystemOrOverlay;
    }

    /**
     * Pure-JVM helper distinguishing Vivo VoiceWakeup settings/training UI from
     * an active "Hi Jovi" / "Xiao V" DSP wakeup event.
     */
    public static boolean isVoiceWakeupSettingsClass(String cls) {
        if (cls == null || cls.isEmpty()) return false;
        String low = cls.toLowerCase(Locale.ROOT);
        return low.contains("setting")
                || low.contains("train")
                || low.contains("wordselect")
                || low.contains("choose")
                || low.contains("guide")
                || low.contains("privacy");
    }

    /**
     * Pure-JVM helper detecting ONLY a confirmed "Hi Jovi" / "Xiao V" DSP voice-wakeup signal
     * (com.vivo.voicewakeup window, AudioSource.HOTWORD=1999, or voicewakeup class name).
     * Never misclassifies a physical power-button hold right after turning on the lockscreen!
     */
    public static boolean isConfirmedJoviVoiceWakeup(
            long nowMs,
            long lastVoiceWakeupSignalMs,
            String cls) {
        if (lastVoiceWakeupSignalMs != 0L && (nowMs - lastVoiceWakeupSignalMs) >= 0L
                && (nowMs - lastVoiceWakeupSignalMs) <= 3000L) {
            return true;
        }
        if (cls != null && !cls.isEmpty()) {
            String low = cls.toLowerCase(Locale.ROOT);
            if (low.contains("voicewakeup") || low.contains("audiowakeup")
                    || low.contains("farfield") || low.contains("wakeupdialog")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pure-JVM helper determining whether an incoming native Copilot trigger should be treated as
     * a voice-wakeup / lockscreen trigger (e.g. to prevent opening the Shutdown Power Menu).
     */
    public static boolean isVoiceWakeupCopilotTrigger(
            long nowMs,
            long lastVoiceWakeupSignalMs,
            long lastLockedScreenOnMs,
            boolean keyguardLocked,
            String cls) {
        if (isConfirmedJoviVoiceWakeup(nowMs, lastVoiceWakeupSignalMs, cls)) {
            return true;
        }
        if (keyguardLocked && lastLockedScreenOnMs != 0L && (nowMs - lastLockedScreenOnMs) >= 0L
                && (nowMs - lastLockedScreenOnMs) <= 3500L) {
            return true;
        }
        return false;
    }

    /**
     * Pure-JVM deterministic decision probe mirroring the 1st -> 2nd -> 3rd hold routing
     * of triggerGeminiFromNativeAssistant for unit testing without Android framework mocks.
     */
    public static HoldOutcome evaluatePowerHoldDecision(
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
            boolean powerDialogVisible,
            String activePowerDialogPkg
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
        if (!activeIsAssistant && isBackImmunePowerDialogPackage(activePowerDialogPkg)) {
            return HoldOutcome.INSTANT_OVER_BACK_IMMUNE_POWER_DIALOG;
        }
        boolean recentUnclosed = !activeIsAssistant
                && powerDialogLikelyOpen
                && lastPowerDialogShownMs != 0L
                && (nowMs - lastPowerDialogShownMs) < 15_000L;
        if (!activeIsAssistant && (powerDialogVisible || recentUnclosed)) {
            return HoldOutcome.OCCLUDED_BACK_DISMISS;
        }
        return HoldOutcome.DIRECT_GEMINI;
    }

    // ---- OemExecutionEngine lifecycle ----

    @Override
    public String getEngineId() {
        return ENGINE_ORIGINOS;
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
        cancelAllEngineCallbacks();
        resetCycleState();
        pendingCtsMatcher = null;
        deferredEmptyWindowScanScheduled = false;
        this.host = null;
    }

    private void cancelAllEngineCallbacks() {
        EngineHostBridge h = host;
        if (h == null) return;
        Handler main = h.getMainHandler();
        if (main == null) return;
        main.removeCallbacks(deferredEmptyWindowScanRunnable);
        main.removeCallbacks(pendingSettingsRaceCheckRunnable);
        pendingSettingsRaceScheduled = false;
        main.removeCallbacks(bottomPillHijackLaunchRunnable);
        main.removeCallbacks(occludedSweepPollRunnable);
        main.removeCallbacks(pendingPowerDialogRunnable);
        main.removeCallbacks(pendingGeminiLaunchRunnable);
        main.removeCallbacks(ctsDismissWatcherRunnable);
        main.removeCallbacks(bottomPillPostRestoreShieldRunnable);
        main.removeCallbacks(unsuppressBottomPillRunnable);
        main.removeCallbacks(bottomPillGuardPollRunnable);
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
    public void onPowerDialogShown(long now) {
        lastPowerDialogShownMs = now;
        powerDialogLikelyOpen = true;
        powerDialogShownSinceLastTrigger = true;
        geminiFloatySeenSinceLastLaunch = false;
        copilotSettingsActive = false;
        copilotSettingsIgnoreUntilMs = 0L;
        snapshotActiveRecordingSessionsLocked();
    }

    @Override
    public void onScreenOff() {
        scanner.reset();
        immediateWakeUntilMs = 0L;
        lastLockedScreenOnMs = 0L;
        if (deferredEmptyWindowScanScheduled) {
            handler().removeCallbacks(deferredEmptyWindowScanRunnable);
            deferredEmptyWindowScanScheduled = false;
        }
        if (pendingBackRetryAfterMs != 0L) {
            handler().removeCallbacks(pendingGeminiLaunchRunnable);
            pendingAssistantLaunchActive = false;
            pendingBackRetryAfterMs = 0L;
        }
        pendingTriggerFromVoiceWakeup = false;
        copilotSettingsActive = false;
        copilotSettingsIgnoreUntilMs = 0L;
        lastSettingsContextMs = 0L;
        cancelPendingSettingsRaceCheck();
        if (!com.kaiserdev.geminitrigger.BlueLmPowerWakeupEngine.isActive()) {
            GeminiPowerService.clearCopilotInterceptPause();
        }
    }

    @Override
    public void onScreenOn(boolean unlockedHint) {
        boolean locked = !unlockedHint && host != null && host.isKeyguardLockedNow();
        immediateWakeUntilMs = 0L;
        if (locked) {
            lastLockedScreenOnMs = SystemClock.elapsedRealtime();
            EffectiveDriverConfig cfg = profile();
            if (host.isMasterEnabled() && !host.isForegroundAppBlacklisted()
                    && host.isJoviVoiceInterceptEnabled() && cfg != null && !cfg.killSwitchAssistantIntercept) {
                immediateWakeUntilMs = lastLockedScreenOnMs + 1400L;
            }
        }
    }

    @Override public long immediateWakeEventsUntilMs() { return immediateWakeUntilMs; }

    // A window event is only a reason to check the active package. It does not
    // establish a DSP wake or change the configured power-button action.
    public static long windowScanIntervalMs(long now, long wakeUntil, int changes) {
        int relevant = AccessibilityEvent.WINDOWS_CHANGE_ADDED
                | AccessibilityEvent.WINDOWS_CHANGE_ACTIVE | AccessibilityEvent.WINDOWS_CHANGE_FOCUSED;
        return now < wakeUntil && (changes == 0 || (changes & relevant) != 0) ? 16L : 180L;
    }

    public static long firstAssistantCheckMs(long baseMs, boolean locked, boolean fastWake) {
        if (!locked) return baseMs;
        // An early visibility check must not override a longer OEM profile delay.
        return Math.max(baseMs, fastWake ? 40L : 85L);
    }

    @Override
    public void resetCycleState() {
        scanner.reset();
        pillAwaitingOverlayAppearance = false;
        copilotSettingsActive = false;
        copilotSettingsIgnoreUntilMs = 0L;
        powerDialogLikelyOpen = false;
        powerDialogShownSinceLastTrigger = false;
        geminiFloatySeenSinceLastLaunch = false;
        powerDialogBaselineRecSessions.clear();
        pendingAssistantLaunchActive = false;
        pendingAssistantOccluded = false;
        pendingAssistantSawAssistantFocused = false;
        pendingAssistantStartMs = 0L;
        pendingAssistantLastBackMs = 0L;
        pendingAssistantPowerDialogGoneMs = 0L;
        pendingAssistantPowerBacks = 0;
        pendingAssistantOverlayBacks = 0;
        pendingGeminiLaunchRetries = 0;
        pendingBackRetryAfterMs = 0L;
        immediateWakeUntilMs = 0L;
        pendingPowerDialogRetry = false;
        pendingTriggerFromVoiceWakeup = false;
        lastVoiceWakeupSignalMs = 0L;
        occludedAssistantSweepUntilMs = 0L;
        occludedAssistantLastSweepMs = 0L;
        occludedAssistantSweepCount = 0;
        occludedSweepCooldownUntilMs = 0L;
        occludedSweepPollStartMs = 0L;
        occludedSweepSawAssistant = false;
        bottomPillTouchingNow = false;
        lastBottomPillTouchDownMs = 0L;
        lastBottomPillHoldAttemptMs = 0L;
        lastBottomPillTriggerMs = 0L;
        pendingCtsMatcher = null;
        deferredEmptyWindowScanScheduled = false;
        if (host != null && host.getMainHandler() != null) {
            Handler main = host.getMainHandler();
            main.removeCallbacks(occludedSweepPollRunnable);
            main.removeCallbacks(bottomPillHijackLaunchRunnable);
            main.removeCallbacks(pendingPowerDialogRunnable);
            main.removeCallbacks(pendingGeminiLaunchRunnable);
            main.removeCallbacks(ctsDismissWatcherRunnable);
            main.removeCallbacks(deferredEmptyWindowScanRunnable);
            main.removeCallbacks(pendingSettingsRaceCheckRunnable);
            pendingSettingsRaceScheduled = false;
        }
    }

    private void snapshotActiveRecordingSessionsLocked() {
        powerDialogBaselineRecSessions.clear();
        AudioManager am = host != null ? host.getAudioManager() : null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && am != null) {
            try {
                List<AudioRecordingConfiguration> cfgs = am.getActiveRecordingConfigurations();
                if (cfgs != null) {
                    for (AudioRecordingConfiguration c : cfgs) {
                        if (c != null) {
                            powerDialogBaselineRecSessions.add(c.getClientAudioSessionId());
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }

    // ---- AudioRecordingCallback early Jovi wakeup hook ----

    @Override
    public void onAudioRecordingChanged(List<AudioRecordingConfiguration> configs) {
        if (host == null || !host.isMasterEnabled() || host.isForegroundAppBlacklisted()) {
            return;
        }
        // Detect DSP Hi Jovi / Xiao V voice-wakeup HOTWORD session (strictly HOTWORD=1999; never generic VOICE_RECOGNITION
        // which is also opened by physical power-button BlueLM on the lockscreen!).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && configs != null && !configs.isEmpty()) {
            long now = SystemClock.elapsedRealtime();
            for (AudioRecordingConfiguration c : configs) {
                if (c == null) continue;
                int src = c.getClientAudioSource();
                // 1999 = MediaRecorder.AudioSource.HOTWORD (hidden AOSP constant used by VoiceWakeup DSP)
                if (src == 1999) {
                    lastVoiceWakeupSignalMs = now;
                    break;
                }
            }
        }
        if (!powerDialogLikelyOpen) {
            return;
        }
        checkEarlyAssistantAudioBehindPowerDialog(configs);
    }

    // ---- Zero-Flash Double Power Bridge (NFC_BUS_SWINGSPLASH) ----

    @Override
    public void onDirectDoublePowerBridge(Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(appCtx);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(appCtx);
        if (!GeminiPowerService.isMasterEnabled(appCtx)
                || !GeminiPowerService.isPrefEnabled(appCtx, GeminiPowerService.PREF_WALLET_CTS, true)
                || !drv.getCapabilities(cfg).supportsDirectDoublePowerBridge) {
            return;
        }
        final EngineHostBridge h = host;
        if (h != null && h.isForegroundAppBlacklisted()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastDirectDoublePowerMs < 750L) {
            return;
        }
        lastDirectDoublePowerMs = now;

        int selected = GeminiPowerService.getPrefInt(
                appCtx, GeminiPowerService.PREF_WALLET_ACTION, GeminiPowerService.ACTION_CTS);
        if (selected != GeminiPowerService.ACTION_OPEN_APP && !GeminiPowerService.isVolumeAction(selected)) {
            VoiceAssistInvoker.thawGoogleAssistant(appCtx);
        }

        if (h != null) {
            pendingCtsMatcher = null;
            h.getMainHandler().removeCallbacks(ctsDismissWatcherRunnable);
            lastCtsEvent = "direct_power_bridge/NFC_BUS_SWINGSPLASH";
            lastCtsTriggerTime = now;
            lastCtsDismissMs = 0L;
            lastCtsBackCount = 0;
            lastCtsStatus = "cts_direct_zero_flash";
            h.notifyStatusChanged();
        }

        if (com.kaiserdev.geminitrigger.PowerUnlockActivity.deferIfLocked(
                context, selected, "power_direct_zero_flash")) return;
        // Wait 50ms after NoDisplay finish() so top window focus is cleanly back on user's app (cold GSA 17.82+)
        Handler postHandler = h != null ? h.getMainHandler() : new Handler(Looper.getMainLooper());
        postHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                int configuredAct = GeminiPowerService.getPrefInt(
                        appCtx, GeminiPowerService.PREF_WALLET_ACTION, GeminiPowerService.ACTION_CTS);
                if (configuredAct == GeminiPowerService.ACTION_CTS) {
                    GeminiPowerService.triggerCircleToSearchUnified(appCtx, "power_direct_zero_flash");
                } else {
                    GeminiPowerService.executeConfiguredTriggerAction(appCtx, configuredAct, "power_direct_zero_flash");
                }
            }
        }, 50L);
    }

    // ---- BottomPill lifecycle hooks ----

    @Override
    public void onBottomPillTouchDown() {
        if (host == null) return;
        bottomPillTouchingNow = true;
        lastBottomPillTouchDownMs = SystemClock.elapsedRealtime();
        captureBottomPillTouchDownOrigin();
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
        if (configuredAction == GeminiPowerService.ACTION_CTS
                || configuredAction == GeminiPowerService.ACTION_GEMINI
                || configuredAction == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                || configuredAction == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN) {
            armBottomPillReturnGuard();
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

    // ---- CTS session coordination ----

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

    // ---- Camera context ----

    private boolean isCameraContextActive() {
        OemInterceptionDriver drv = driver();
        if (drv.isCameraPackage(lastForegroundAppPkg)) {
            return true;
        }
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

    // A generic VTouch window can arrive before the QR result activity. Cancel its
    // pending back presses and deferred search before they touch the result.
    private void enterScanner(long now) {
        scanner.enter(now);
        if (pendingCtsMatcher == null) return;
        if (driver().isNativeWalletPackage(pendingCtsMatcher, profile())
                || driver().isScreenTouchPackage(pendingCtsMatcher, profile())) {
            handler().removeCallbacks(ctsDismissWatcherRunnable);
            pendingCtsMatcher = null;
            lastCtsStatus = "scanner_ignored";
        }
    }

    // ---- Main AccessibilityEvent dispatch ----

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event, String pkg, int evType) {
        final EngineHostBridge h = host;
        if (h == null || event == null || !h.isMasterEnabled()) {
            return;
        }

        final OemInterceptionDriver drv = h.getActiveDriver();
        final EffectiveDriverConfig cfg = profile();
        final boolean blacklisted = h.isForegroundAppBlacklisted();
        if (OriginScanSession.isScanner(pkg, event.getClassName())) {
            enterScanner(SystemClock.elapsedRealtime());
        }
        boolean waking = immediateWakeUntilMs != 0L && SystemClock.elapsedRealtime() < immediateWakeUntilMs;
        if (waking && !pendingAssistantLaunchActive && lastDismissStartMs < lastLockedScreenOnMs) {
            lastWakeEventType = evType;
            lastWakeEventAgeMs = Math.max(0L, SystemClock.uptimeMillis() - event.getEventTime());
        }

        // ULTRA-FAST 3-NANOSECOND PATH FOR TYPE_WINDOW_CONTENT_CHANGED:
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (!blacklisted && !pkg.isEmpty() && drv.isNativeAssistantPackage(pkg, cfg)) {
                if (waking && (pendingAssistantLaunchActive || !isActiveWindowNativeAssistant())) return;
                CharSequence clsCs = event.getClassName();
                String cls = clsCs != null ? clsCs.toString() : "";
                EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
                dispatchClassifiedFastEvent(c, evType);
                return;
            }
            if (GSA_PKG.equals(pkg) && (ctsSessionActive || (SystemClock.elapsedRealtime() - lastCtsSessionLaunchMs) < 3500L)) {
                ctsSessionSawGsaEvent = true;
                ctsSessionActive = true;
                h.cancelCtsVerifyRetry();
            }
            if (!blacklisted && h.isVoiceSessionActive() && GSA_PKG.equals(pkg)) {
                long nowEv = SystemClock.elapsedRealtime();
                if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                        && nowEv >= occludedSweepCooldownUntilMs) {
                    geminiFloatySeenSinceLastLaunch = true;
                }
                h.onGoogleVoiceEvent(nowEv);
            }
            return;
        }

        CharSequence clsCs = event.getClassName();
        String cls = clsCs != null ? clsCs.toString() : "";

        // Track com.vivo.voicewakeup: protect settings/voiceprint training, flag DSP wakeup signals
        if ("com.vivo.voicewakeup".equals(pkg)) {
            long nowVw = SystemClock.elapsedRealtime();
            if (isVoiceWakeupSettingsClass(cls)) {
                lastSettingsContextMs = nowVw;
                copilotSettingsActive = true;
                copilotSettingsIgnoreUntilMs = nowVw + 20_000L;
            } else if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
                lastVoiceWakeupSignalMs = nowVw;
            }
        }

        // PRIORITY #0 (ZERO-IPC FAST PATH): Native Assistant (Jovi / Copilot) & Hardware Side-Key Guards
        if (!blacklisted && !pkg.isEmpty() && drv.isNativeAssistantPackage(pkg, cfg)) {
            EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
            if (dispatchClassifiedFastEvent(c, evType)) {
                return;
            }
        }

        // Track active CTS session & arm exit cooldown the instant user closes CTS with Back
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long nowCtsTrack = SystemClock.elapsedRealtime();
            if (GSA_PKG.equals(pkg) || pkg.startsWith("com.google.android.apps.search")) {
                if (ctsSessionActive || (nowCtsTrack - lastCtsSessionLaunchMs) < 3500L) {
                    ctsSessionSawGsaEvent = true;
                    ctsSessionActive = true;
                    h.cancelCtsVerifyRetry();
                }
            } else if (ctsSessionActive && (nowCtsTrack - lastCtsSessionLaunchMs) >= 350L
                    && !isReturnGuardOverlayPackage(pkg)) {
                ctsSessionActive = false;
                ctsExitCooldownUntilMs = nowCtsTrack + cfg.ctsExitCooldownMs;
            }
        }

        // Track foreground application context for Camera-safe VTouch, Settings exit, Return-to-App guard & Blacklist
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long nowWin = SystemClock.elapsedRealtime();
            if (isOriginOsPowerDialogPackage(pkg)
                    && PowerButtonCycleHelper.isPowerDialogTitleOrClass(cls, cfg.hardwareKeyGuardHints)) {
                powerDialogLikelyOpen = true;
                lastPowerDialogSeenMs = nowWin;
                Log.i(TAG, "power_dialog -> seen " + pkg + "/" + cls);
            } else if (powerDialogLikelyOpen
                    && !isOriginOsPowerDialogPackage(pkg)
                    && !isOriginOsTransientOverlayPackage(pkg)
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
            if (isLauncherOrRecentsPackage(pkg)) {
                if (!isCurrentlyOnLauncher) {
                    isCurrentlyOnLauncher = true;
                    launcherBecameVisibleMs = nowWin;
                    com.kaiserdev.geminitrigger.WakeWordService.onLauncherEntered();
                }
                if (pill != null) {
                    pill.setAppExcluded(false);
                }
            } else if (!isNonReturnableSystemPackage(pkg) && !isReturnGuardOverlayPackage(pkg)
                    && !isOwnNonActivityEvent(pkg, cls)) {
                lastNonLauncherAppPkg = pkg;
                lastNonLauncherAppTimeMs = nowWin;
                isCurrentlyOnLauncher = false;
                launcherBecameVisibleMs = 0L;
                if (pill != null) {
                    pill.setAppExcluded(h.isBottomPillPackageExcluded(pkg));
                }
            }
            handleBottomPillCtsWindowChange(pkg, evType);
            boolean isSettingsHub = isVivoSettingsOrAiHubPackage(pkg);
            boolean isSettingsCls = isVivoSettingsOrOfflineModelsClass(pkg, cls);
            boolean isLauncherWin = isLauncherOrRecentsPackage(pkg);
            boolean isOwnActivity = "com.kaiserdev.geminitrigger".equals(pkg)
                    && cls != null && cls.endsWith("Activity");
            boolean isSysOrOverlay = drv.isSystemOrOverlayPackage(pkg, cfg);
            if (scanner.active(nowWin) && (isLauncherWin || isOwnActivity
                    || (!isSysOrOverlay && !isNonReturnableSystemPackage(pkg) && !drv.isCameraPackage(pkg)))) {
                scanner.leave(nowWin);
            }
            if (isSettingsHub || isSettingsCls) {
                lastSettingsContextMs = nowWin;
            } else if (isLauncherWin || isOwnActivity || !isSysOrOverlay) {
                if (copilotSettingsActive || copilotSettingsIgnoreUntilMs != 0L || lastSettingsContextMs != 0L) {
                    copilotSettingsActive = false;
                    copilotSettingsIgnoreUntilMs = 0L;
                    lastSettingsContextMs = 0L;
                    cancelPendingSettingsRaceCheck();
                }
                if (GeminiPowerService.isCopilotInterceptTemporarilyPaused()
                        && shouldAutoClearCopilotPauseOnWindow(
                                isLauncherWin, isOwnActivity, isSysOrOverlay,
                                false, false,
                                com.kaiserdev.geminitrigger.BlueLmPowerWakeupEngine.isActive(),
                                nowWin, GeminiPowerService.getCopilotInterceptPauseSetAtMs())) {
                    GeminiPowerService.clearCopilotInterceptPause();
                    Log.i(TAG, "copilot_settings_pause -> auto_cleared on exit to " + pkg + "/" + cls);
                }
            }
            if (!isSysOrOverlay) {
                lastForegroundAppPkg = pkg;
                GeminiPowerService.notifyForegroundAppChanged(pkg);
                if (drv.isCameraPackage(pkg)) {
                    lastCameraVisibleTimeMs = nowWin;
                }
                boolean nowBlacklisted = h.isPackageExcluded(pkg);
                if (nowBlacklisted != h.isForegroundAppBlacklisted()) {
                    h.updateForegroundAppBlacklisted(nowBlacklisted);
                }
            }
            h.ensureTriggersAliveWhileUnlocked();
        } else if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && (!bottomPillOriginAppPkg.isEmpty() || !bottomPillPostRestorePkg.isEmpty()
                || (h.getBottomPillController() != null && h.getBottomPillController().isTemporarilySuppressed()))) {
            handleBottomPillCtsWindowChange(pkg, evType);
        }

        if (h.isBottomPillEnabled() && (h.isBottomPillImeHideEnabled() || h.isBottomPillLandscapeHideEnabled() || h.hasBottomPillExcludedPackages())
                && (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) {
            h.scheduleBottomPillContextSync(false);
        }

        if (h.isForegroundAppBlacklisted()) {
            return;
        }

        // Monitor Google FloatyActivity during active voice session for auto-TTS playback (throttled)
        if (GSA_PKG.equals(pkg) && h.isVoiceSessionActive()) {
            long nowEv = SystemClock.elapsedRealtime();
            if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                    && nowEv >= occludedSweepCooldownUntilMs) {
                geminiFloatySeenSinceLastLaunch = true;
            }
            h.onGoogleVoiceEvent(nowEv);
        }

        // OriginOS driver classification for Wallet (2x Power), VTouch & Side-Key Guard
        if (!pkg.isEmpty() && (drv.isNativeWalletPackage(pkg, cfg) || drv.isScreenTouchPackage(pkg, cfg))) {
            boolean camActive = drv.isScreenTouchPackage(pkg, cfg) && isCameraContextActive();
            EventClassification c = drv.classifyEvent(pkg, cls, evType, camActive, cfg);
            if (c.kind == EventClassification.Kind.WALLET_SETTINGS || c.kind == EventClassification.Kind.WALLET_OVERLAY) {
                if (h.isWalletCtsEnabled() && dispatchClassifiedFastEvent(c, evType)) {
                    return;
                }
            } else if (c.kind == EventClassification.Kind.SCREEN_TOUCH_OVERLAY && h.isVtouchCtsEnabled()) {
                handleOverlayForCircleToSearch(c.matcher, c.pkg, c.cls);
                return;
            } else if (c.kind == EventClassification.Kind.SCREEN_TOUCH_IGNORED
                    || c.kind == EventClassification.Kind.HARDWARE_KEY_GUARD) {
                return;
            }
        }

        // Empty-package fallback (TYPE_WINDOWS_CHANGED / anonymous window state)
        if (pkg.isEmpty() && (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
            if (!h.isScreenInteractiveNow() && pendingCtsMatcher == null) {
                return;
            }
            long nowScan = SystemClock.elapsedRealtime();
            if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && pendingCtsMatcher == null) {
                long interval = windowScanIntervalMs(nowScan, immediateWakeUntilMs, event.getWindowChanges());
                long elapsed = nowScan - lastEmptyWindowScanMs;
                if (elapsed < interval) {
                    if (!deferredEmptyWindowScanScheduled || interval < 180L) {
                        handler().removeCallbacks(deferredEmptyWindowScanRunnable);
                        deferredEmptyWindowScanScheduled = true;
                        handler().postDelayed(deferredEmptyWindowScanRunnable,
                                interval < 180L ? interval - elapsed : interval);
                    }
                    return;
                }
            }
            if (nowScan < immediateWakeUntilMs && deferredEmptyWindowScanScheduled) {
                handler().removeCallbacks(deferredEmptyWindowScanRunnable);
                deferredEmptyWindowScanScheduled = false;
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
                cancelPendingSettingsRaceCheck();
                boolean isContent = (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
                if (PowerButtonCycleHelper.shouldLatchAssistantSettings(isContent, copilotSettingsActive, c.cls)) {
                    copilotSettingsActive = true;
                    copilotSettingsIgnoreUntilMs = now + (isContent ? 12_000L : 20_000L);
                    lastSettingsContextMs = now;
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings]";
                    Log.i(TAG, "asst_ignore settings ev=" + eventTypeTag(evType) + " cls=" + c.cls);
                } else {
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings_widget_content]";
                }
                return true;
            }
            case NATIVE_ASSISTANT_OVERLAY: {
                if (GeminiPowerService.isCopilotInterceptTemporarilyPaused()) {
                    cancelPendingSettingsRaceCheck();
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [user_settings_pause]";
                    return true;
                }
                if (isActiveAssistantWindowSettingsOrOfflineModels(now)) {
                    cancelPendingSettingsRaceCheck();
                    copilotSettingsActive = true;
                    copilotSettingsIgnoreUntilMs = now + 20_000L;
                    lastSettingsContextMs = now;
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [offline_models_or_settings_ui]";
                    Log.i(TAG, "asst_ignore ui_settings_or_models ev=" + eventTypeTag(evType) + " cls=" + c.cls);
                    return true;
                }
                if (shouldDeferForSettingsTransitionRace(now, evType, c.cls)) {
                    scheduleSettingsRaceCheck(c.pkg, c.cls, evType);
                    return true;
                }
                boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                        copilotSettingsActive, now, copilotSettingsIgnoreUntilMs,
                        isState, isActiveWindowNativeAssistant())) {
                    Log.i(TAG, "copilot_settings -> auto_expired ev=" + eventTypeTag(evType));
                    copilotSettingsActive = false;
                    copilotSettingsIgnoreUntilMs = 0L;
                }
                if (!copilotSettingsActive && now >= copilotSettingsIgnoreUntilMs) {
                    cancelPendingSettingsRaceCheck();
                    triggerGeminiFromNativeAssistant(c.pkg, c.cls, evType);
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
                    if (c.kind == EventClassification.Kind.CAMERA && OriginScanSession.isScanner(rootPkg, cls)) {
                        enterScanner(nowScan);
                        return;
                    }
                    if (c.kind == EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY) {
                        if (GeminiPowerService.isCopilotInterceptTemporarilyPaused()
                                || isActiveAssistantWindowSettingsOrOfflineModels(nowScan)) {
                            cancelPendingSettingsRaceCheck();
                            copilotSettingsActive = true;
                            copilotSettingsIgnoreUntilMs = nowScan + 20_000L;
                            lastSettingsContextMs = nowScan;
                            return;
                        }
                        String effCls = cls.isEmpty() ? "active_root" : cls;
                        if (shouldDeferForSettingsTransitionRace(nowScan, evType, effCls)) {
                            scheduleSettingsRaceCheck(rootPkg, effCls, evType);
                            return;
                        }
                        boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                        if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                                copilotSettingsActive, nowScan, copilotSettingsIgnoreUntilMs, isState, true)) {
                            copilotSettingsActive = false;
                            copilotSettingsIgnoreUntilMs = 0L;
                        }
                        if (!copilotSettingsActive && nowScan >= copilotSettingsIgnoreUntilMs) {
                            cancelPendingSettingsRaceCheck();
                            triggerGeminiFromNativeAssistant(rootPkg, effCls, evType);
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

        // Single-pass getWindows() scan: floating Native Assistant overlays FIRST, then Wallet overlays
        scanVisibleOverlaysSinglePass(evType, cls, nowScan);
    }

    public static boolean isVivoSettingsOrAiHubPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return "com.android.settings".equals(pkg)
                || "com.vivo.aiengine".equals(pkg)
                || "com.vivo.bluelm".equals(pkg)
                || "com.vivo.voicewakeup".equals(pkg)
                || "com.vivo.aigc".equals(pkg)
                || "com.vivo.ai.gptagent".equals(pkg);
    }

    public static boolean isVivoSettingsOrOfflineModelsClass(String pkg, String cls) {
        if (pkg == null || cls == null || cls.isEmpty()) return false;
        String low = cls.toLowerCase(Locale.ROOT);
        if (low.contains("offlineai") || low.contains("largemodel") || low.contains("localalgo")
                || low.contains("llmdetail") || low.contains("llmdownload") || low.contains("modelstatus")) {
            return true;
        }
        return pkg.startsWith("com.vivo.") && (low.contains("setting") || low.contains("jovi"));
    }

    public static boolean isGenericOrEmptyClassName(String cls) {
        if (cls == null || cls.isEmpty()) return true;
        return "active_root".equals(cls)
                || cls.startsWith("win_overlay_")
                || cls.startsWith("win_occluded_")
                || cls.startsWith("android.widget.")
                || cls.startsWith("android.view.")
                || cls.startsWith("androidx.");
    }

    private boolean shouldDeferForSettingsTransitionRace(long now, int evType, String cls) {
        boolean inSettingsTransition = (lastSettingsContextMs != 0L && (now - lastSettingsContextMs) < 35_000L)
                || isVivoSettingsOrAiHubPackage(lastForegroundAppPkg);
        if (!inSettingsTransition) {
            return false;
        }
        return evType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || isGenericOrEmptyClassName(cls);
    }

    private void cancelPendingSettingsRaceCheck() {
        if (pendingSettingsRaceScheduled) {
            pendingSettingsRaceScheduled = false;
            if (host != null && host.getMainHandler() != null) {
                host.getMainHandler().removeCallbacks(pendingSettingsRaceCheckRunnable);
            }
        }
    }

    private void scheduleSettingsRaceCheck(String pkg, String cls, int evType) {
        pendingSettingsRacePkg = pkg != null ? pkg : "";
        pendingSettingsRaceCls = cls != null ? cls : "";
        pendingSettingsRaceEvType = evType;
        if (!pendingSettingsRaceScheduled && host != null && host.getMainHandler() != null) {
            pendingSettingsRaceScheduled = true;
            host.getMainHandler().postDelayed(pendingSettingsRaceCheckRunnable, 140L);
        }
    }

    private final Runnable pendingSettingsRaceCheckRunnable = new Runnable() {
        @Override
        public void run() {
            pendingSettingsRaceScheduled = false;
            if (host == null || !host.isMasterEnabled() || host.isForegroundAppBlacklisted()) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (copilotSettingsActive || now < copilotSettingsIgnoreUntilMs
                    || GeminiPowerService.isCopilotInterceptTemporarilyPaused()
                    || isActiveAssistantWindowSettingsOrOfflineModels(now)) {
                return;
            }
            if (!isActiveWindowNativeAssistant() && !isAnyNativeAssistantWindowVisible(false)) {
                return;
            }
            triggerGeminiFromNativeAssistant(
                    pendingSettingsRacePkg.isEmpty() ? VIVO_COPILOT_PKG : pendingSettingsRacePkg,
                    pendingSettingsRaceCls.isEmpty() ? "deferred_race" : pendingSettingsRaceCls,
                    pendingSettingsRaceEvType);
        }
    };

    /**
     * Pure-JVM helper recognizing Vivo "Большие модели ИИ-сервисов" (Offline Large AI Models)
     * and BlueLM Copilot "Power button wake-up / Using the power button" UI labels.
     */
    public static boolean matchesOfflineModelOrPowerSettingsText(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 140) return false;
        String s = raw.toLowerCase(Locale.ROOT);
        return s.contains("большие модели")
                || s.contains("большая модель")
                || s.contains("удаления объектов")
                || s.contains("портретных эффектов")
                || s.contains("мультимодальн")
                || s.contains("офлайн-сервис")
                || s.contains("оффлайн-сервис")
                || s.contains("офлайн-модел")
                || s.contains("оффлайн-модел")
                || s.contains("загрузить модель")
                || s.contains("удалить модель")
                || s.contains("power button wake")
                || s.contains("using the power button")
                || s.contains("use the power button")
                || s.contains("пробуждение кнопкой")
                || s.contains("использовать кнопку питания")
                || s.contains("с помощью кнопки питания")
                || s.contains("large model")
                || s.contains("offline model")
                || s.contains("ai eraser")
                || s.contains("大模型")
                || s.contains("离线模型")
                || s.contains("电源键唤醒")
                || s.contains("使用电源键");
    }

    /**
     * Zero-overhead outside Settings/BlueAI: inspects the active assistant window ONLY when the
     * user recently came from Android Settings / Vivo BlueAI / AI Engine or an active Copilot
     * settings session. Recognizes full-screen settings & offline-model download screens (Switches,
     * CheckBoxes, Large Model / Power Button Wake-up labels) while keeping 0.5s power-hold intact.
     */
    private boolean isActiveAssistantWindowSettingsOrOfflineModels(long now) {
        boolean recentSettings = (lastSettingsContextMs != 0L && (now - lastSettingsContextMs) < 35_000L)
                || copilotSettingsActive
                || isVivoSettingsOrAiHubPackage(lastForegroundAppPkg);
        if (!recentSettings || host == null) {
            return false;
        }
        AccessibilityNodeInfo root = null;
        try {
            root = host.getRootInActiveWindowSafe();
            if (root == null) return false;
            CharSequence pCs = root.getPackageName();
            String rPkg = pCs != null ? pCs.toString() : "";
            if (!driver().isNativeAssistantPackage(rPkg, profile())) {
                return false;
            }
            int[] visited = new int[]{0};
            return inspectSettingsOrOfflineModelTree(root, 0, visited);
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (root != null) {
                try { root.recycle(); } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean inspectSettingsOrOfflineModelTree(AccessibilityNodeInfo node, int depth, int[] visited) {
        if (node == null || depth > 7 || visited[0] >= 64) return false;
        visited[0]++;
        CharSequence cls = node.getClassName();
        if (cls != null) {
            String c = cls.toString();
            if (c.contains("Switch") || c.contains("CheckBox") || c.contains("RadioButton")) {
                return true;
            }
        }
        if (node.isCheckable()) {
            return true;
        }
        CharSequence txt = node.getText();
        if (txt != null && matchesOfflineModelOrPowerSettingsText(txt.toString())) {
            return true;
        }
        CharSequence desc = node.getContentDescription();
        if (desc != null && matchesOfflineModelOrPowerSettingsText(desc.toString())) {
            return true;
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            boolean hit = inspectSettingsOrOfflineModelTree(child, depth + 1, visited);
            child.recycle();
            if (hit) return true;
        }
        return false;
    }

    private static String eventTypeTag(int evType) {
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return "STATE";
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return "CONTENT";
        if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) return "WINDOWS";
        return String.valueOf(evType);
    }

    // ---- Power-button hold cycle & Jovi/Copilot interception (verbatim v6.2.1-vivo-baseline) ----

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
            if (act == GeminiPowerService.ACTION_CTS
                    || act == GeminiPowerService.ACTION_GEMINI
                    || act == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                    || act == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN) {
                armBottomPillReturnGuard();
            }
            host.executeConfiguredTriggerAction(act, "bottom_pill_overlay");
        }
    };

    private final Runnable occludedSweepPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled() || occludedAssistantSweepUntilMs == 0L) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now >= occludedAssistantSweepUntilMs
                    || (now - occludedSweepPollStartMs) >= PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_MAX_MS) {
                return;
            }
            boolean activeIsAsst = isActiveWindowNativeAssistant();
            if (activeIsAsst) {
                occludedSweepSawAssistant = true;
                if (PowerButtonCycleHelper.shouldSweepResidualAssistant(
                        now, occludedAssistantSweepUntilMs, occludedAssistantSweepCount,
                        occludedAssistantLastSweepMs, true)) {
                    occludedAssistantSweepCount++;
                    occludedAssistantLastSweepMs = now;
                    occludedSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
                    lastPowerCyclePath = "occluded_sweep_poll_" + occludedAssistantSweepCount;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_sweep_poll -> BACK #" + occludedAssistantSweepCount
                            + " dt=" + (now - occludedSweepPollStartMs) + "ms");
                }
                handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_MS);
                return;
            }
            if (occludedSweepSawAssistant && !isAnyNativeAssistantWindowVisible(false)) {
                return;
            }
            handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_MS);
        }
    };

    private String getActiveSystemPowerDialogPackageNow(long now, EffectiveDriverConfig cfg) {
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean fallbackAllowed = powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < PowerButtonCycleHelper.POWER_DIALOG_STALE_MS
                && !host.isKeyguardLockedNow();
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null || !w.isActive()) continue;
                    String wPkg = "";
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        wPkg = p != null ? p.toString() : "";
                        root.recycle();
                    }
                    CharSequence titleCs = w.getTitle();
                    if (titleCs != null && PowerButtonCycleHelper.isPowerDialogTitleOrClass(
                            titleCs.toString(), cfg.hardwareKeyGuardHints)) {
                        lastPowerDialogSeenMs = now;
                        return wPkg;
                    }
                    if (fallbackAllowed) {
                        Rect b = new Rect();
                        w.getBoundsInScreen(b);
                        if (b.width() >= 400 && b.height() >= 400
                                && isOriginOsPowerDialogPackage(wPkg)) {
                            return wPkg;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void checkEarlyAssistantAudioBehindPowerDialog(List<AudioRecordingConfiguration> configs) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || configs == null || configs.isEmpty()) {
            return;
        }
        if (lastPowerDialogShownMs == 0L || pendingAssistantLaunchActive) {
            return;
        }
        EffectiveDriverConfig cfg = profile();
        if (cfg.killSwitchAssistantIntercept || copilotSettingsActive) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long sinceShow = now - lastPowerDialogShownMs;
        if (sinceShow < 0L || sinceShow >= PowerButtonCycleHelper.POWER_DIALOG_STALE_MS) {
            return;
        }
        if (sinceShow < PowerButtonCycleHelper.EARLY_AUDIO_BASELINE_GRACE_MS) {
            for (AudioRecordingConfiguration c : configs) {
                if (c != null) {
                    powerDialogBaselineRecSessions.add(c.getClientAudioSessionId());
                }
            }
            return;
        }
        if (sinceShow < PowerButtonCycleHelper.EARLY_AUDIO_WAKEUP_MIN_POWER_OPEN_MS
                || now < occludedSweepCooldownUntilMs
                || (now - lastTriggerTime) < PowerButtonCycleHelper.FAST_SECOND_HOLD_DEBOUNCE_MS) {
            return;
        }
        AudioManager am = host.getAudioManager();
        if (am != null) {
            try {
                if (am.getMode() != AudioManager.MODE_NORMAL) {
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        int newMicSessionId = -1;
        for (AudioRecordingConfiguration c : configs) {
            if (c == null) continue;
            int src = c.getClientAudioSource();
            if (src != MediaRecorder.AudioSource.MIC) continue;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c.isClientSilenced()) continue;
            int sid = c.getClientAudioSessionId();
            if (!powerDialogBaselineRecSessions.contains(sid)) {
                newMicSessionId = sid;
                break;
            }
        }
        if (newMicSessionId < 0 || host.isKeyguardLockedNow()) {
            return;
        }
        String activePowerPkg = getActiveSystemPowerDialogPackageNow(now, cfg);
        if (!isBackImmunePowerDialogPackage(activePowerPkg)) {
            return;
        }
        powerDialogBaselineRecSessions.add(newMicSessionId);
        Log.i(TAG, "power_hold -> early_audio_wakeup_over_power sid=" + newMicSessionId
                + " sinceShow=" + sinceShow + "ms dlgPkg=" + activePowerPkg);
        launchGeminiOverBackImmunePowerDialog(now, "AUDIO_MIC", VIVO_COPILOT_PKG, "audio_mic_" + newMicSessionId);
    }

    private void launchGeminiOverBackImmunePowerDialog(long now, String evTag, String pkg, String cls) {
        handler().removeCallbacks(pendingPowerDialogRunnable);
        handler().removeCallbacks(pendingGeminiLaunchRunnable);
        handler().removeCallbacks(occludedSweepPollRunnable);

        lastAssistantEvent = pkg + "/" + cls + " [" + evTag + "]";
        lastTriggerTime = now;
        lastGeminiOpenTime = now;
        geminiFloatySeenSinceLastLaunch = false;
        assistantTriggerCount++;
        powerDialogLikelyOpen = false;
        powerDialogShownSinceLastTrigger = false;
        pendingAssistantLaunchActive = false;
        pendingAssistantOccluded = false;
        pendingGeminiLaunchRetries = 0;

        occludedAssistantSweepUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_WINDOW_MS;
        occludedAssistantSweepCount = 0;
        occludedAssistantLastSweepMs = 0L;
        occludedSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
        occludedSweepPollStartMs = now;
        occludedSweepSawAssistant = false;
        lastPowerCyclePath = "gemini_instant_over_power(" + evTag + ")";

        host.notifyStatusChanged();

        // Launch Gemini immediately: VIS showSession broadcasts CLOSE_SYSTEM_DIALOGS in system_server,
        // dismissing VivoShutdownActionDialog in ~95-120 ms (whereas GLOBAL_ACTION_BACK is ignored!).
        // High-frequency 12 ms sweep + event-driven sweep kills the revealed Copilot overlay in <=12 ms.
        long t0 = SystemClock.elapsedRealtime();
        int powerAct = host.getPowerHoldAction();
        if (powerAct == GeminiPowerService.ACTION_GEMINI) {
            host.launchGeminiVoice();
        } else {
            host.executeConfiguredTriggerAction(powerAct, "power_hold");
        }
        lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
        Log.i(TAG, "power_hold -> " + lastPowerCyclePath + " invokeMs=" + lastGeminiInvokeMs
                + " active=" + describeActiveWindowForLog());
        handler().postDelayed(occludedSweepPollRunnable, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_INITIAL_MS);
    }

    private void triggerGeminiFromNativeAssistant(String pkg, String cls, int evType) {
        EffectiveDriverConfig cfg = profile();
        if (cfg.killSwitchAssistantIntercept) {
            return;
        }
        long now = SystemClock.elapsedRealtime();

        // 0a. Event-driven fast handover while dismissing an assistant behind a BACK-dismissible Power Menu
        if (pendingAssistantLaunchActive) {
            if (pendingAssistantOccluded && isActiveWindowNativeAssistant()) {
                pendingAssistantSawAssistantFocused = true;
                powerDialogLikelyOpen = false;
                long sinceLastBack = pendingAssistantLastBackMs == 0L
                        ? Long.MAX_VALUE
                        : (now - pendingAssistantLastBackMs);
                if (pendingAssistantOverlayBacks < PowerButtonCycleHelper.OCCLUDED_MAX_ASSISTANT_BACKS
                        && sinceLastBack >= PowerButtonCycleHelper.OCCLUDED_ASSISTANT_BACK_GAP_MS) {
                    pendingAssistantOverlayBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_event -> BACK #" + pendingAssistantOverlayBacks
                            + " ev=" + eventTypeTag(evType) + " pkg=" + pkg);
                    handler().removeCallbacks(pendingGeminiLaunchRunnable);
                    handler().postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                }
            }
            return;
        }

        // 0b. Residual Jovi sweep strictly after launching Gemini over a Power Menu
        //     (Does NOT shift lastTriggerTime forward so a natural ~1.0s next hold stays instant!)
        if (occludedAssistantSweepUntilMs != 0L && now < occludedAssistantSweepUntilMs) {
            if (PowerButtonCycleHelper.shouldSweepResidualAssistant(
                    now, occludedAssistantSweepUntilMs, occludedAssistantSweepCount,
                    occludedAssistantLastSweepMs, isActiveWindowNativeAssistant())) {
                occludedSweepSawAssistant = true;
                occludedAssistantSweepCount++;
                occludedAssistantLastSweepMs = now;
                occludedSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
                lastPowerCyclePath = "occluded_sweep_" + occludedAssistantSweepCount;
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                Log.i(TAG, "asst_occluded_sweep -> BACK #" + occludedAssistantSweepCount
                        + " ev=" + eventTypeTag(evType) + " pkg=" + pkg);
                return;
            }
        }
        if (occludedSweepCooldownUntilMs != 0L && now < occludedSweepCooldownUntilMs) {
            return;
        }

        // 0c. BottomPill vs OriginOS native nav-bar long-press conflict guard (KAI-E56E-FA76 fix)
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
            Log.i(TAG, "asst_hijack_blocked_by_bottom_pill ev=" + eventTypeTag(evType)
                    + " activeAsst=" + activeIsAsstNow + " launchPill=" + needsPillLaunch);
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

        // 1. Debounce duplicate window events emitted during the same physical hold
        long sinceLastTrigger = now - lastTriggerTime;
        AssistantTiming timing = AssistantTiming.read(host.getServiceContext(), cfg);
        long effDebounce = timing.debounce();
        if (sinceLastTrigger < effDebounce) {
            boolean allowPostPowerCheck = lastGeminiOpenTime == 0L
                    && powerDialogShownSinceLastTrigger
                    && lastPowerDialogShownMs != 0L
                    && (now - lastPowerDialogShownMs) >= PowerButtonCycleHelper.POST_POWER_DIALOG_MIN_OPEN_MS
                    && sinceLastTrigger >= PowerButtonCycleHelper.POST_POWER_DIALOG_FAST_DEBOUNCE_MS;
            boolean allowFastSecondHoldCheck = lastGeminiOpenTime != 0L
                    && geminiFloatySeenSinceLastLaunch
                    && sinceLastTrigger >= PowerButtonCycleHelper.FAST_SECOND_HOLD_DEBOUNCE_MS;
            if (!allowPostPowerCheck && !allowFastSecondHoldCheck) {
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
            Log.i(TAG, "power_hold -> fast_debounce dt=" + sinceLastTrigger + "ms eff=" + effDebounce + "ms");
        }

        // 1b. Disambiguate confirmed Hi Jovi / Xiao V DSP voice wakeup vs physical power-button hold on lockscreen
        boolean confirmedVoiceWakeup = isConfirmedJoviVoiceWakeup(now, lastVoiceWakeupSignalMs, cls);
        boolean voiceWakeupTrigger = isVoiceWakeupCopilotTrigger(
                now, lastVoiceWakeupSignalMs, lastLockedScreenOnMs, host.isKeyguardLockedNow(), cls);
        if (confirmedVoiceWakeup && !host.isJoviVoiceInterceptEnabled()) {
            lastAssistantIgnoredEvent = pkg + "/" + cls + " [jovi_voice_disabled]";
            Log.i(TAG, "asst_ignore jovi_voice_disabled ev=" + eventTypeTag(evType) + " cls=" + cls);
            return;
        }

        // 2. Second deliberate hold -> System Power Dialog (Shutdown / Reboot)
        //    Voice wakeup ("Hi Jovi" / "Xiao V") NEVER opens Shutdown Power Menu!
        long sinceLastGemini = now - lastGeminiOpenTime;
        boolean secondHoldWindow = !voiceWakeupTrigger
                && host.isDoublePowerMenuEnabled()
                && lastGeminiOpenTime != 0L
                && sinceLastGemini >= effDebounce
                && (sinceLastGemini <= 3200L || (sinceLastGemini <= 5000L && host.isGoogleFloatyVisible()));

        if (secondHoldWindow && (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || cls.isEmpty())
                && !isMatchingOverlayVisible(pkg)) {
            lastAssistantIgnoredEvent = pkg + "/" + cls + " [stale_2nd_teardown]";
            return;
        }

        // 2b. Fast OriginOS 7 back-immune Power Dialog path (com.vivo.systemuiplugin/VivoShutdownActionDialog)
        boolean activeIsAsst = !secondHoldWindow && isActiveWindowNativeAssistant();
        if (!secondHoldWindow && !activeIsAsst) {
            String activePowerPkg = getActiveSystemPowerDialogPackageNow(now, cfg);
            if (isBackImmunePowerDialogPackage(activePowerPkg)) {
                launchGeminiOverBackImmunePowerDialog(now, eventTypeTag(evType), pkg, cls);
                return;
            }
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
            pendingAssistantOccluded = false;
            occludedAssistantSweepUntilMs = 0L;
            occludedAssistantSweepCount = 0;
            occludedAssistantLastSweepMs = 0L;
            occludedSweepCooldownUntilMs = 0L;
            pendingPowerDialogRetry = false;
            lastPowerCyclePath = "2nd_power_dialog";
            handler().removeCallbacks(pendingGeminiLaunchRunnable);
            handler().removeCallbacks(pendingPowerDialogRunnable);
            handler().removeCallbacks(occludedSweepPollRunnable);

            Log.i(TAG, "power_hold -> 2nd_power_dialog sinceGemini=" + sinceLastGemini
                    + "ms ev=" + eventTypeTag(evType) + " pkg=" + pkg);
            host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            handler().postDelayed(pendingPowerDialogRunnable, 60L);
            return;
        }

        // 3. First / Third hold: dismiss native assistant (and occluding Power Dialog if still open)
        handler().removeCallbacks(pendingPowerDialogRunnable);
        handler().removeCallbacks(pendingGeminiLaunchRunnable);
        handler().removeCallbacks(occludedSweepPollRunnable);
        occludedAssistantSweepUntilMs = 0L;
        occludedAssistantSweepCount = 0;
        occludedAssistantLastSweepMs = 0L;
        occludedSweepCooldownUntilMs = 0L;
        powerDialogShownSinceLastTrigger = false;
        geminiFloatySeenSinceLastLaunch = false;

        boolean powerDlgVisible = !activeIsAsst && isPowerDialogWindowVisibleNow(now, cfg, true);
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean recentUnclosedPowerDlg = !activeIsAsst
                && powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < 15_000L;
        boolean occluded = !activeIsAsst && (powerDlgVisible || recentUnclosedPowerDlg);

        lastGeminiOpenTime = now;

        boolean prepareAssistant = confirmedVoiceWakeup || !GeminiPowerService.isVolumeAction(host.getPowerHoldAction());
        if (occluded) {
            if (prepareAssistant) host.warmGoogleForVoice();
            pendingAssistantLaunchActive = true;
            pendingAssistantOccluded = true;
            pendingAssistantSawAssistantFocused = false;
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
            Log.i(TAG, "power_hold -> " + lastPowerCyclePath + " ev=" + eventTypeTag(evType)
                    + " pkg=" + pkg + " pBacks=" + pendingAssistantPowerBacks
                    + " active=" + describeActiveWindowForLog());
            handler().postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
            return;
        }

        powerDialogLikelyOpen = false;
        pendingAssistantLaunchActive = true;
        pendingAssistantOccluded = false;
        pendingGeminiLaunchRetries = 0;
        pendingTriggerFromVoiceWakeup = confirmedVoiceWakeup;
        if (confirmedVoiceWakeup) {
            lastVoiceWakeupSignalMs = 0L;
        }
        lastPowerCyclePath = confirmedVoiceWakeup ? "voice_wakeup_hi_jovi" : "gemini_direct";
        Log.i(TAG, "power_hold -> " + lastPowerCyclePath + " ev=" + eventTypeTag(evType) + " pkg=" + pkg + " cls=" + cls);
        long baseSettleMs = driver().getNativeAssistantSettleMs(cfg);
        boolean locked = host.isKeyguardLockedNow();
        boolean fastWake = locked && activeIsAsst && now < immediateWakeUntilMs
                && (confirmedVoiceWakeup || host.getPowerHoldAction() == GeminiPowerService.ACTION_GEMINI);
        if (!fastWake && prepareAssistant) host.warmGoogleForVoice();
        lastDismissStartMs = SystemClock.elapsedRealtime();
        lastWakeToDismissMs = fastWake ? lastDismissStartMs - lastLockedScreenOnMs : -1L;
        lastDismissToLaunchMs = -1L;
        long automatic = firstAssistantCheckMs(baseSettleMs, locked, fastWake);
        long settleMs = timing.settle(automatic, locked, confirmedVoiceWakeup);
        pendingSample = new AssistantTiming.Sample(timing, settleMs, locked, confirmedVoiceWakeup);
        host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        // A shorter first check is safe only when the old assistant has relinquished focus.
        // Never advance the second BACK while the system is changing windows.
        long guard = Math.max(baseSettleMs, 85L);
        pendingBackRetryAfterMs = locked && (fastWake || settleMs < guard)
                ? SystemClock.elapsedRealtime() + guard : 0L;
        handler().postDelayed(pendingGeminiLaunchRunnable, settleMs);
        // The provider call can block while Google is being resumed. Overlap it
        // with dismissal instead of leaving the Vivo panel focused until it returns.
        if (fastWake) host.warmGoogleForVoice();
    }

    private final Runnable pendingPowerDialogRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()) {
                return;
            }
            if (!pendingPowerDialogRetry && isActiveWindowNativeAssistant()) {
                pendingPowerDialogRetry = true;
                Log.i(TAG, "power_dialog -> retry_back_assistant");
                host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                handler().postDelayed(this, 45L);
                return;
            }
            pendingPowerDialogRetry = false;
            host.showSystemPowerDialogBase();
        }
    };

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

    private boolean isAnyNativeAssistantWindowVisible(boolean includeOccluded) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows == null) {
                return false;
            }
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) {
                    continue;
                }
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                if (b.width() < 120 || b.height() < 80) {
                    continue;
                }
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null) {
                    CharSequence p = root.getPackageName();
                    boolean visible = includeOccluded || root.isVisibleToUser();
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

    private boolean isPowerDialogWindowVisibleNow(long now, EffectiveDriverConfig cfg, boolean allowSystemUiFallback) {
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean fallbackAllowed = allowSystemUiFallback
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
                                if (p != null && isOriginOsPowerDialogPackage(p.toString())) {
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
        if (fallbackAllowed) {
            try {
                AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
                if (active != null) {
                    CharSequence p = active.getPackageName();
                    active.recycle();
                    return p != null && isOriginOsPowerDialogPackage(p.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private String describeActiveWindowForLog() {
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w != null && w.isActive()) {
                        String pkg = "";
                        AccessibilityNodeInfo root = w.getRoot();
                        if (root != null) {
                            CharSequence p = root.getPackageName();
                            pkg = p != null ? p.toString() : "";
                            root.recycle();
                        }
                        String title = "";
                        if (pkg.isEmpty() || isOriginOsPowerDialogPackage(pkg)) {
                            CharSequence t = w.getTitle();
                            title = t != null ? t.toString() : "";
                            if (title.length() > 36) title = title.substring(0, 36);
                        }
                        return (pkg.isEmpty() ? "empty" : pkg) + "[t=" + w.getType()
                                + ",title=" + title + ",locked=" + host.isKeyguardLockedNow() + "]";
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "none[locked=" + host.isKeyguardLockedNow() + "]";
    }

    private boolean isPowerDialogOpenForOccludedScan(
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
                        if (p != null && isOriginOsPowerDialogPackage(p.toString())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private final Runnable pendingGeminiLaunchRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()) {
                pendingBackRetryAfterMs = 0L;
                pendingAssistantLaunchActive = false;
                pendingAssistantOccluded = false;
                return;
            }
            if (pendingAssistantOccluded) {
                long now = SystemClock.elapsedRealtime();
                long elapsed = now - pendingAssistantStartMs;
                EffectiveDriverConfig cfg = profile();
                boolean activeIsAsst = isActiveWindowNativeAssistant();
                if (activeIsAsst) {
                    pendingAssistantSawAssistantFocused = true;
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
                        ? Long.MAX_VALUE
                        : (now - pendingAssistantLastBackMs);
                long sincePowerGone = pendingAssistantPowerDialogGoneMs == 0L
                        ? 0L
                        : (now - pendingAssistantPowerDialogGoneMs);

                PowerButtonCycleHelper.OccludedPollAction act = PowerButtonCycleHelper.evaluateOccludedDismissStep(
                        elapsed, activeIsAsst, powerDlgVisible, anyAsstVisible,
                        pendingAssistantSawAssistantFocused, sinceLastBack,
                        pendingAssistantPowerBacks, pendingAssistantOverlayBacks, sincePowerGone);
                if (act == PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_ASSISTANT) {
                    pendingAssistantOverlayBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_poll -> BACK_ASST #" + pendingAssistantOverlayBacks
                            + " elapsed=" + elapsed + "ms");
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_POWER_DIALOG) {
                    pendingAssistantPowerBacks++;
                    pendingAssistantLastBackMs = now;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_poll -> BACK_POWER #" + pendingAssistantPowerBacks
                            + " elapsed=" + elapsed + "ms");
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.WAIT) {
                    handler().postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }

                pendingAssistantLaunchActive = false;
                pendingAssistantOccluded = false;
                powerDialogLikelyOpen = false;
                lastTriggerTime = now;
                lastGeminiOpenTime = now;
                if (!pendingAssistantSawAssistantFocused || anyAsstVisible) {
                    occludedAssistantSweepUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_WINDOW_MS;
                    occludedAssistantSweepCount = 0;
                    occludedAssistantLastSweepMs = 0L;
                    occludedSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
                    occludedSweepPollStartMs = now;
                    occludedSweepSawAssistant = false;
                    handler().removeCallbacks(occludedSweepPollRunnable);
                    handler().postDelayed(occludedSweepPollRunnable, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_INITIAL_MS);
                }
                lastPowerCyclePath = "gemini_after_power_dialog(p=" + pendingAssistantPowerBacks
                        + ",a=" + pendingAssistantOverlayBacks + "," + elapsed + "ms)";
                Log.i(TAG, "power_hold -> " + lastPowerCyclePath
                        + " sawAsst=" + pendingAssistantSawAssistantFocused
                        + " anyAsst=" + anyAsstVisible);
            } else {
                boolean lockedNow = host.isKeyguardLockedNow();
                int maxRetries = lockedNow ? 2 : 1;
                boolean stillShowing = isActiveWindowNativeAssistant();
                if (pendingBackRetryAfterMs != 0L) {
                    // Never send an extra BACK early. Wait out the previous guard if
                    // the native assistant still owns a window or focus is in transit.
                    long remaining = pendingBackRetryAfterMs - SystemClock.elapsedRealtime();
                    if (remaining > 0L && (stillShowing || !hasNonAssistantRoot())) {
                        handler().postDelayed(this, remaining);
                        return;
                    }
                    // A closing surface can still be listed after focus has moved.
                    // Do not send BACK to the new foreground window in that case.
                } else if (lockedNow && !stillShowing) {
                    stillShowing = isAnyNativeAssistantWindowVisible(false);
                }
                if (pendingGeminiLaunchRetries < maxRetries && stillShowing) {
                    pendingGeminiLaunchRetries++;
                    host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    handler().postDelayed(this, lockedNow ? 55L : 35L);
                    return;
                }
                pendingGeminiLaunchRetries = 0;
                pendingBackRetryAfterMs = 0L;
                pendingAssistantLaunchActive = false;
                lastDismissToLaunchMs = SystemClock.elapsedRealtime() - lastDismissStartMs;
                if (pendingSample != null) pendingSample.complete();
                pendingSample = null;
            }
            long t0 = SystemClock.elapsedRealtime();
            boolean fromVoiceWakeup = pendingTriggerFromVoiceWakeup;
            pendingTriggerFromVoiceWakeup = false;
            if (fromVoiceWakeup) {
                host.launchVoiceFromWakeWord("hi_jovi_dsp");
            } else {
                int powerAct = host.getPowerHoldAction();
                if (powerAct == GeminiPowerService.ACTION_GEMINI) {
                    host.launchGeminiVoice();
                } else {
                    host.executeConfiguredTriggerAction(powerAct, "power_hold");
                }
            }
            lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
            Log.i(TAG, "power_hold -> gemini_launched invokeMs=" + lastGeminiInvokeMs
                    + " path=" + lastPowerCyclePath);
        }
    };

    private boolean hasNonAssistantRoot() {
        AccessibilityNodeInfo root = host.getRootInActiveWindowSafe();
        if (root == null) return false;
        try {
            CharSequence pkg = root.getPackageName();
            return pkg != null && pkg.length() > 0 && !driver().isNativeAssistantPackage(pkg.toString(), profile());
        } finally {
            root.recycle();
        }
    }

    // ---- Wallet / VTouch dismissal watcher (verbatim v6.2.1-vivo-baseline) ----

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

    private void scanVisibleOverlaysSinglePass(int evType, String cls, long nowScan) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        String foundWallet = null;
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows == null) {
                return;
            }
            if (PowerButtonCycleHelper.shouldAutoExpireAssistantSettings(
                    copilotSettingsActive, nowScan, copilotSettingsIgnoreUntilMs,
                    evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                    isActiveWindowNativeAssistant())) {
                copilotSettingsActive = false;
                copilotSettingsIgnoreUntilMs = 0L;
            }
            boolean canCatchAsst = !copilotSettingsActive && nowScan >= copilotSettingsIgnoreUntilMs
                    && !cfg.killSwitchAssistantIntercept
                    && !GeminiPowerService.isCopilotInterceptTemporarilyPaused()
                    && !isActiveAssistantWindowSettingsOrOfflineModels(nowScan);
            boolean canCatchWallet = host.isWalletCtsEnabled() && nowScan >= walletSettingsIgnoreUntilMs
                    && !cfg.killSwitchDoublePower;
            if (!canCatchAsst && !canCatchWallet) {
                return;
            }
            boolean allowOccludedAsst = canCatchAsst && isPowerDialogOpenForOccludedScan(nowScan, windows, cfg);
            for (AccessibilityWindowInfo w : windows) {
                if (w == null) continue;
                Rect b = new Rect();
                w.getBoundsInScreen(b);
                int bw = b.width();
                int bh = b.height();
                if (bw < 24 || bh < 24) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root != null) {
                    CharSequence p = root.getPackageName();
                    String wPkg = p != null ? p.toString() : "";
                    boolean visible = root.isVisibleToUser();
                    root.recycle();
                    if (wPkg.isEmpty()) continue;
                    boolean occludedHit = allowOccludedAsst
                            && w.getType() != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
                    if (canCatchAsst && bw >= 120 && bh >= 80 && (visible || occludedHit)
                            && drv.isNativeAssistantPackage(wPkg, cfg)) {
                        String ovCls = (visible ? "win_overlay_" : "win_occluded_") + bw + "x" + bh;
                        if (shouldDeferForSettingsTransitionRace(nowScan, evType, ovCls)) {
                            scheduleSettingsRaceCheck(wPkg, ovCls, evType);
                            return;
                        }
                        cancelPendingSettingsRaceCheck();
                        triggerGeminiFromNativeAssistant(wPkg, ovCls, evType);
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

    private void handleOverlayForCircleToSearch(String matcher, String pkg, String cls) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        long now = SystemClock.elapsedRealtime();
        if (scanner.active(now) && (drv.isNativeWalletPackage(pkg, cfg) || drv.isScreenTouchPackage(pkg, cfg))
                && scanner.blocksOverlay(now, cls, drv.isNativeWalletPackage(pkg, cfg))) return;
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

    // ---- QuickStep Return-to-App Guard (Wave-1 + Wave-2 verbatim v6.2.1-vivo-baseline) ----

    private boolean isLauncherOrRecentsPackage(String pkg) {
        OemInterceptionDriver drv = driver();
        return drv.isLauncherPackage(pkg) || drv.isRecentsPackage(pkg);
    }

    private boolean isOwnNonActivityEvent(String pkg, String cls) {
        if (!host.getOwnPackageName().equals(pkg)) {
            return false;
        }
        if (cls == null || cls.isEmpty()) {
            return true;
        }
        return !cls.endsWith(".InfoActivity") && !cls.endsWith(".AiEraserActivity");
    }

    private static boolean isReturnGuardOverlayPackage(String pkg) {
        return GSA_PKG.equals(pkg) || BARD_PKG.equals(pkg);
    }

    private boolean isNonReturnableSystemPackage(String pkg) {
        return driver().isNonReturnableSystemPackage(pkg, profile());
    }

    @Override
    public void seedInitialForegroundApp() {
        if (host == null) return;
        String top = getTopAppWindowPackageSafe();
        long now = SystemClock.elapsedRealtime();
        if (isLauncherOrRecentsPackage(top)) {
            isCurrentlyOnLauncher = true;
            launcherBecameVisibleMs = now;
        } else if (!top.isEmpty() && !isNonReturnableSystemPackage(top) && !isReturnGuardOverlayPackage(top)) {
            lastNonLauncherAppPkg = top;
            lastNonLauncherAppTimeMs = now;
            isCurrentlyOnLauncher = false;
            launcherBecameVisibleMs = 0L;
        }
    }

    /**
     * Captured immediately on MotionEvent.ACTION_DOWN BEFORE OriginOS QuickStep's
     * [Gesture Monitor] swipe-up can invoke startExistingRecents (~6ms later) and
     * push com.bbk.launcher2/.Launcher to RESUMED behind the active app.
     */
    private void captureBottomPillTouchDownOrigin() {
        clearPostRestoreShield();
        long now = SystemClock.elapsedRealtime();
        String topApp = getTopAppWindowPackageSafe();
        if (!topApp.isEmpty()
                && !isLauncherOrRecentsPackage(topApp)
                && !isReturnGuardOverlayPackage(topApp)
                && !isNonReturnableSystemPackage(topApp)) {
            pendingTouchDownAppPkg = topApp;
            pendingTouchDownTimeMs = now;
            lastNonLauncherAppPkg = topApp;
            lastNonLauncherAppTimeMs = now;
            isCurrentlyOnLauncher = false;
            launcherBecameVisibleMs = 0L;
            return;
        }
        if (isLauncherOrRecentsPackage(topApp)
                && !lastNonLauncherAppPkg.isEmpty()
                && launcherBecameVisibleMs > 0L
                && (now - launcherBecameVisibleMs) < 900L) {
            pendingTouchDownAppPkg = lastNonLauncherAppPkg;
            pendingTouchDownTimeMs = now;
            return;
        }
        pendingTouchDownAppPkg = "";
        pendingTouchDownTimeMs = now;
    }

    private void armBottomPillReturnGuard() {
        long now = SystemClock.elapsedRealtime();
        String origin = "";
        if (!pendingTouchDownAppPkg.isEmpty() && (now - pendingTouchDownTimeMs) < 3000L) {
            origin = pendingTouchDownAppPkg;
        } else {
            String top = getTopAppWindowPackageSafe();
            if (!top.isEmpty()
                    && !isLauncherOrRecentsPackage(top)
                    && !isReturnGuardOverlayPackage(top)
                    && !isNonReturnableSystemPackage(top)) {
                origin = top;
            } else if (isLauncherOrRecentsPackage(top)
                    && !lastNonLauncherAppPkg.isEmpty()
                    && launcherBecameVisibleMs > 0L
                    && (now - launcherBecameVisibleMs) < 1500L) {
                origin = lastNonLauncherAppPkg;
            }
        }
        pendingTouchDownAppPkg = "";

        if (!origin.isEmpty() && !isLauncherOrRecentsPackage(origin) && !isReturnGuardOverlayPackage(origin)) {
            bottomPillOriginAppPkg = origin;
            bottomPillCtsLaunchMs = now;
            bottomPillSawGoogleCts = false;
            handler().removeCallbacks(bottomPillGuardPollRunnable);
            handler().postDelayed(bottomPillGuardPollRunnable, 220L);
        } else {
            clearBottomPillReturnGuard();
        }
        BottomPillOverlayController pill = host.getBottomPillController();
        if (pill != null) {
            pillAwaitingOverlayAppearance = true;
            pill.setTemporarilySuppressed(true);
            handler().removeCallbacks(unsuppressBottomPillRunnable);
            handler().postDelayed(unsuppressBottomPillRunnable, 1800L);
        }
    }

    private void clearBottomPillReturnGuard() {
        if (host != null && host.getMainHandler() != null) {
            handler().removeCallbacks(bottomPillGuardPollRunnable);
        }
        bottomPillOriginAppPkg = "";
        bottomPillCtsLaunchMs = 0L;
        bottomPillSawGoogleCts = false;
    }

    private void clearPostRestoreShield() {
        if (host != null && host.getMainHandler() != null) {
            handler().removeCallbacks(bottomPillPostRestoreShieldRunnable);
        }
        bottomPillPostRestorePkg = "";
        bottomPillPostRestoreUntilMs = 0L;
        bottomPillPostRestoreRetries = 0;
    }

    private final Runnable bottomPillPostRestoreShieldRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || bottomPillPostRestorePkg.isEmpty()) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (now >= bottomPillPostRestoreUntilMs || bottomPillPostRestoreRetries >= 2) {
                clearPostRestoreShield();
                return;
            }
            String top = getTopAppWindowPackageSafe();
            if (!isReturnGuardOverlayPackage(top) && isLauncherOrRecentsPackage(top)
                    && (now - bottomPillLastRestoreDispatchMs) >= 220L) {
                bottomPillLastRestoreDispatchMs = now;
                bottomPillPostRestoreRetries++;
                bottomPillReturnRestoreCount++;
                host.bringAppTaskToFront(bottomPillPostRestorePkg);
            }
            handler().postDelayed(this, 160L);
        }
    };

    private final Runnable unsuppressBottomPillRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null) return;
            BottomPillOverlayController pill = host.getBottomPillController();
            if (pill != null) {
                String top = getTopAppWindowPackageSafe();
                if (!isReturnGuardOverlayPackage(top) && !host.isGoogleFloatyVisible()) {
                    pillAwaitingOverlayAppearance = false;
                    pill.setTemporarilySuppressed(false);
                } else {
                    handler().postDelayed(this, 800L);
                }
            }
        }
    };

    private final Runnable bottomPillGuardPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || bottomPillOriginAppPkg.isEmpty()) {
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - bottomPillCtsLaunchMs;
            if (elapsed > 45000L) {
                clearBottomPillReturnGuard();
                return;
            }
            String top = getTopAppWindowPackageSafe();
            if (isReturnGuardOverlayPackage(top)) {
                bottomPillSawGoogleCts = true;
                BottomPillOverlayController pill = host.getBottomPillController();
                if (pill != null) {
                    pill.setTemporarilySuppressed(true);
                }
            } else if (bottomPillSawGoogleCts && isLauncherOrRecentsPackage(top)) {
                dispatchBottomPillReturnRestore(bottomPillOriginAppPkg);
                return;
            } else if (bottomPillSawGoogleCts
                    && !top.isEmpty()
                    && !isNonReturnableSystemPackage(top)) {
                clearBottomPillReturnGuard();
                return;
            }
            handler().postDelayed(this, 180L);
        }
    };

    private void handleBottomPillCtsWindowChange(String eventPkg, int evType) {
        String topApp = getTopAppWindowPackageSafe();
        boolean isOverlayNow = isReturnGuardOverlayPackage(eventPkg) || isReturnGuardOverlayPackage(topApp);
        BottomPillOverlayController pill = host.getBottomPillController();

        if (isOverlayNow) {
            pillAwaitingOverlayAppearance = false;
            if (pill != null) {
                pill.setTemporarilySuppressed(true);
                handler().removeCallbacks(unsuppressBottomPillRunnable);
                handler().postDelayed(unsuppressBottomPillRunnable, 1200L);
            }
            if (!bottomPillOriginAppPkg.isEmpty()) {
                bottomPillSawGoogleCts = true;
            }
            return;
        }

        boolean waitForOverlay = pillAwaitingOverlayAppearance
                && (SystemClock.elapsedRealtime() - lastBottomPillTriggerMs) < 900L;
        if (pill != null && !waitForOverlay && !topApp.isEmpty() && !isNonReturnableSystemPackage(topApp)) {
            pillAwaitingOverlayAppearance = false;
            handler().removeCallbacks(unsuppressBottomPillRunnable);
            pill.setTemporarilySuppressed(false);
        }

        // Wave-2 Post-Restore Shield: defeats OriginOS QuickStep's delayed (~950ms) Launcher push
        if (!bottomPillPostRestorePkg.isEmpty()) {
            long nowShield = SystemClock.elapsedRealtime();
            String effShield = !topApp.isEmpty() ? topApp : eventPkg;
            if (nowShield >= bottomPillPostRestoreUntilMs || bottomPillPostRestoreRetries >= 2) {
                clearPostRestoreShield();
            } else if (isLauncherOrRecentsPackage(effShield)
                    && (nowShield - bottomPillLastRestoreDispatchMs) >= 220L) {
                bottomPillLastRestoreDispatchMs = nowShield;
                bottomPillPostRestoreRetries++;
                bottomPillReturnRestoreCount++;
                host.bringAppTaskToFront(bottomPillPostRestorePkg);
                return;
            } else if (!effShield.isEmpty()
                    && !effShield.equals(bottomPillPostRestorePkg)
                    && !isNonReturnableSystemPackage(effShield)) {
                clearPostRestoreShield();
            }
        }

        if (bottomPillOriginAppPkg.isEmpty()) {
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - bottomPillCtsLaunchMs;
        if (elapsed > 45000L) {
            clearBottomPillReturnGuard();
            return;
        }

        String effectivePkg = !topApp.isEmpty() ? topApp : eventPkg;
        if (isLauncherOrRecentsPackage(effectivePkg)) {
            if (bottomPillSawGoogleCts) {
                dispatchBottomPillReturnRestore(bottomPillOriginAppPkg);
            }
            return;
        }

        if (!effectivePkg.isEmpty() && !isNonReturnableSystemPackage(effectivePkg)) {
            if (bottomPillSawGoogleCts || elapsed > 1200L) {
                clearBottomPillReturnGuard();
            }
        }
    }

    private void dispatchBottomPillReturnRestore(final String restorePkg) {
        if (restorePkg == null || restorePkg.isEmpty()) {
            clearBottomPillReturnGuard();
            return;
        }
        clearBottomPillReturnGuard();
        long now = SystemClock.elapsedRealtime();
        bottomPillLastRestoreDispatchMs = now;
        bottomPillReturnRestoreCount++;
        host.bringAppTaskToFront(restorePkg);
        bottomPillPostRestorePkg = restorePkg;
        bottomPillPostRestoreUntilMs = now + 1800L;
        bottomPillPostRestoreRetries = 0;
        handler().removeCallbacks(bottomPillPostRestoreShieldRunnable);
        handler().postDelayed(bottomPillPostRestoreShieldRunnable, 240L);
    }

    // ---- Window inspection helpers ----

    private boolean isActiveWindowMatching(String pkgPrefix) {
        if (pkgPrefix == null || pkgPrefix.isEmpty()) {
            return false;
        }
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
        if (pkgPrefix == null) {
            return false;
        }
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                boolean hit = p != null && p.toString().startsWith(pkgPrefix);
                active.recycle();
                if (hit) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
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
                        if (hit) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private String getTopAppWindowPackageSafe() {
        String activePkg = getActiveWindowPackageSafe();
        if (!activePkg.isEmpty() && !isNonReturnableSystemPackage(activePkg)) {
            return activePkg;
        }
        String bestPkg = "";
        int bestLayer = Integer.MIN_VALUE;
        try {
            List<AccessibilityWindowInfo> windows = host.getWindowsSafe();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                        continue;
                    }
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) continue;
                    CharSequence pCs = root.getPackageName();
                    String p = pCs != null ? pCs.toString() : "";
                    root.recycle();
                    if (p.isEmpty() || isNonReturnableSystemPackage(p)) continue;
                    if (w.isFocused() || w.isActive()) {
                        return p;
                    }
                    int layer = w.getLayer();
                    if (layer > bestLayer) {
                        bestLayer = layer;
                        bestPkg = p;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return bestPkg;
    }

    private String getActiveWindowPackageSafe() {
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                String s = p != null ? p.toString() : "";
                active.recycle();
                return s;
            }
        } catch (Throwable ignored) {
        }
        return "";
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
        return bottomPillReturnRestoreCount;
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
        writer.println("copilotSettingsActive=" + copilotSettingsActive
                + " (ignoreLeftMs=" + Math.max(0L, copilotSettingsIgnoreUntilMs - dumpNow) + ")");
        writer.println("lastGeminiOpenAgeMs=" + (lastGeminiOpenTime > 0L ? (dumpNow - lastGeminiOpenTime) : -1L));
        writer.println("lastGeminiInvokeMs=" + lastGeminiInvokeMs);
        writer.println("lockWake: event=" + eventTypeTag(lastWakeEventType)
                + ", eventAgeMs=" + lastWakeEventAgeMs + ", screenToBackMs=" + lastWakeToDismissMs
                + ", backToLaunchMs=" + lastDismissToLaunchMs);
        writer.println("lastCtsEvent=" + lastCtsEvent);
        writer.println("lastCtsStatus=" + lastCtsStatus);
        writer.println("lastCtsDismissMs=" + lastCtsDismissMs);
        writer.println("lastCtsBackCount=" + lastCtsBackCount);
        writer.println("bottomPillHijackCount=" + bottomPillHijackCount);
        writer.println("lastNonLauncherAppPkg=" + lastNonLauncherAppPkg);
        writer.println("bottomPillOriginAppPkg=" + bottomPillOriginAppPkg);
        writer.println("bottomPillReturnRestoreCount=" + bottomPillReturnRestoreCount);
    }
}
