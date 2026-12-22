package com.kaiserdev.geminitrigger.drivers.engine;

import com.kaiserdev.geminitrigger.AssistantTiming;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.media.AudioRecordingConfiguration;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import com.kaiserdev.geminitrigger.BottomPillOverlayController;
import com.kaiserdev.geminitrigger.GeminiPowerService;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.io.PrintWriter;
import java.util.List;

/**
 * Minimal, clean execution engine for stock / generic Android 14-17 devices
 * (Pixel, Samsung, Xiaomi, Motorola, etc.).
 *
 * Strictly zero proprietary BACK-dismissal loops, zero wallet polling hacks,
 * zero audio mic wakeups, and zero launcher-restore workarounds.
 */
public final class GenericExecutionEngine implements OemExecutionEngine {

    private static final String GSA_PKG = "com.google.android.googlequicksearchbox";
    private static final String BARD_PKG = "com.google.android.apps.bard";

    private EngineHostBridge host;
    private EffectiveDriverConfig activeProfile;

    private long lastTriggerTime = 0L;
    private long lastGeminiOpenTime = 0L;
    private int assistantTriggerCount = 0;
    private String lastAssistantEvent = "none";
    private long lastGeminiInvokeMs = 0L;
    private AssistantTiming.Sample pendingSample;

    private String lastCtsStatus = "idle";
    private long lastCtsSessionLaunchMs = 0L;
    private boolean ctsSessionActive = false;
    private boolean ctsSessionSawGsaEvent = false;
    private long ctsExitCooldownUntilMs = 0L;

    private String lastForegroundAppPkg = "";
    private String lastNonLauncherAppPkg = "";
    private long lastBottomPillTriggerMs = 0L;
    private boolean pillAwaitingOverlayAppearance = false;

    private final Runnable pendingGeminiLaunchRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null || !host.isMasterEnabled()) return;
            if (pendingSample != null) pendingSample.complete();
            pendingSample = null;
            long t0 = SystemClock.elapsedRealtime();
            int powerAct = host.getPowerHoldAction();
            if (powerAct == GeminiPowerService.ACTION_GEMINI) {
                host.launchGeminiVoice();
            } else {
                host.executeConfiguredTriggerAction(powerAct, "power_hold");
            }
            lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
        }
    };

    private final Runnable unsuppressBottomPillRunnable = new Runnable() {
        @Override
        public void run() {
            if (host == null) return;
            BottomPillOverlayController pill = host.getBottomPillController();
            if (pill != null) {
                if (!host.isGoogleFloatyVisible()) {
                    pillAwaitingOverlayAppearance = false;
                    pill.setTemporarilySuppressed(false);
                } else {
                    host.getMainHandler().postDelayed(this, 800L);
                }
            }
        }
    };

    @Override
    public String getEngineId() {
        return ENGINE_GENERIC;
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
        resetCycleState();
        if (host != null && host.getMainHandler() != null) {
            host.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
        }
        this.host = null;
    }

    @Override
    public void seedInitialForegroundApp() {
        if (host == null) return;
        try {
            AccessibilityNodeInfo active = host.getRootInActiveWindowSafe();
            if (active != null) {
                CharSequence p = active.getPackageName();
                String pkg = p != null ? p.toString() : "";
                active.recycle();
                OemInterceptionDriver drv = host.getActiveDriver();
                EffectiveDriverConfig cfg = profile();
                if (!pkg.isEmpty() && !drv.isLauncherPackage(pkg) && !drv.isRecentsPackage(pkg)
                        && !drv.isNonReturnableSystemPackage(pkg, cfg) && !isGoogleOverlay(pkg)) {
                    lastNonLauncherAppPkg = pkg;
                    lastForegroundAppPkg = pkg;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event, String pkg, int evType) {
        final EngineHostBridge h = host;
        if (h == null || event == null || !h.isMasterEnabled()) {
            return;
        }
        final OemInterceptionDriver drv = h.getActiveDriver();
        final EffectiveDriverConfig cfg = profile();
        final boolean blacklisted = h.isForegroundAppBlacklisted();

        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (GSA_PKG.equals(pkg) && (ctsSessionActive || (SystemClock.elapsedRealtime() - lastCtsSessionLaunchMs) < 3500L)) {
                ctsSessionSawGsaEvent = true;
                ctsSessionActive = true;
                h.cancelCtsVerifyRetry();
            }
            if (!blacklisted && h.isVoiceSessionActive() && GSA_PKG.equals(pkg)) {
                h.onGoogleVoiceEvent(SystemClock.elapsedRealtime());
            }
            return;
        }

        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long now = SystemClock.elapsedRealtime();

            // Optional profile-configured assistant interception
            if (!blacklisted && !cfg.killSwitchAssistantIntercept && drv.isNativeAssistantPackage(pkg, cfg)) {
                handleConfiguredAssistantOverlay(pkg, event.getClassName(), now, cfg);
                return;
            }

            if (GSA_PKG.equals(pkg) || pkg.startsWith("com.google.android.apps.search")) {
                if (ctsSessionActive || (now - lastCtsSessionLaunchMs) < 3500L) {
                    ctsSessionSawGsaEvent = true;
                    ctsSessionActive = true;
                    h.cancelCtsVerifyRetry();
                }
            } else if (ctsSessionActive && (now - lastCtsSessionLaunchMs) >= 350L && !isGoogleOverlay(pkg)) {
                ctsSessionActive = false;
                ctsExitCooldownUntilMs = now + cfg.ctsExitCooldownMs;
            }

            BottomPillOverlayController pill = h.getBottomPillController();
            if (isGoogleOverlay(pkg)) {
                pillAwaitingOverlayAppearance = false;
                if (pill != null) {
                    pill.setTemporarilySuppressed(true);
                    h.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
                    h.getMainHandler().postDelayed(unsuppressBottomPillRunnable, 1200L);
                }
            } else if (drv.isLauncherPackage(pkg) || drv.isRecentsPackage(pkg)) {
                if (pill != null) {
                    pill.setAppExcluded(false);
                    boolean waitForOverlay = pillAwaitingOverlayAppearance
                            && (now - lastBottomPillTriggerMs) < 900L;
                    if (!waitForOverlay) {
                        pillAwaitingOverlayAppearance = false;
                        h.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
                        pill.setTemporarilySuppressed(false);
                    }
                }
            } else if (!drv.isNonReturnableSystemPackage(pkg, cfg) && !isOwnNonActivity(pkg, event.getClassName())) {
                lastNonLauncherAppPkg = pkg;
                if (pill != null) {
                    pill.setAppExcluded(h.isBottomPillPackageExcluded(pkg));
                    boolean waitForOverlay = pillAwaitingOverlayAppearance
                            && (now - lastBottomPillTriggerMs) < 900L;
                    if (!waitForOverlay) {
                        pillAwaitingOverlayAppearance = false;
                        h.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
                        pill.setTemporarilySuppressed(false);
                    }
                }
            }

            if (!drv.isSystemOrOverlayPackage(pkg, cfg)) {
                lastForegroundAppPkg = pkg;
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
                if (!waitForOverlay) {
                    pillAwaitingOverlayAppearance = false;
                    h.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
                    pill.setTemporarilySuppressed(false);
                }
            }
        }

        if (h.isBottomPillEnabled() && (h.isBottomPillImeHideEnabled() || h.isBottomPillLandscapeHideEnabled() || h.hasBottomPillExcludedPackages())
                && (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) {
            h.scheduleBottomPillContextSync(false);
        }

        if (!h.isForegroundAppBlacklisted() && GSA_PKG.equals(pkg) && h.isVoiceSessionActive()) {
            h.onGoogleVoiceEvent(SystemClock.elapsedRealtime());
        }
    }

    private void handleConfiguredAssistantOverlay(String pkg, CharSequence clsCs, long now, EffectiveDriverConfig cfg) {
        AssistantTiming timing = AssistantTiming.read(host.getServiceContext(), cfg);
        if ((now - lastTriggerTime) < timing.debounce()) {
            return;
        }
        String cls = clsCs != null ? clsCs.toString() : "";
        long sinceGemini = now - lastGeminiOpenTime;
        boolean secondHold = host.isDoublePowerMenuEnabled()
                && lastGeminiOpenTime != 0L
                && sinceGemini >= timing.debounce()
                && (sinceGemini <= 3200L || (sinceGemini <= 5000L && host.isGoogleFloatyVisible()));

        lastAssistantEvent = pkg + "/" + cls + " [STATE]";
        lastTriggerTime = now;
        assistantTriggerCount++;
        host.notifyStatusChanged();

        Handler main = host.getMainHandler();
        main.removeCallbacks(pendingGeminiLaunchRunnable);
        if (secondHold) {
            lastGeminiOpenTime = 0L;
            host.cancelActiveVoiceSessionTimers();
            host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (host != null && host.isMasterEnabled()) {
                        host.showSystemPowerDialogBase();
                    }
                }
            }, 60L);
            return;
        }

        lastGeminiOpenTime = now;
        if (!GeminiPowerService.isVolumeAction(host.getPowerHoldAction())) host.thawGoogleAssistant();
        boolean locked = host.isKeyguardLockedNow();
        long delay = timing.settle(host.getActiveDriver().getNativeAssistantSettleMs(cfg), locked, false);
        pendingSample = new AssistantTiming.Sample(timing, delay, locked, false);
        host.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        main.postDelayed(pendingGeminiLaunchRunnable, delay);
    }

    @Override
    public void onAudioRecordingChanged(List<AudioRecordingConfiguration> configs) {
        // No-op on standard Android.
    }

    @Override
    public void onDirectDoublePowerBridge(Context context) {
        // No-op on standard Android.
    }

    @Override
    public void onBottomPillTouchDown() {
        // No-op on standard Android.
    }

    @Override
    public void onBottomPillHoldArmed() {
        if (host == null) return;
        host.performHapticClick();
        if (!GeminiPowerService.isVolumeAction(host.getBottomPillAction())) host.thawGoogleAssistant();
    }

    @Override
    public void onBottomPillLongPress(int configuredAction) {
        if (host == null) return;
        lastBottomPillTriggerMs = SystemClock.elapsedRealtime();
        host.incrementBottomPillTriggerCount();
        BottomPillOverlayController pill = host.getBottomPillController();
        if (pill != null && (configuredAction == GeminiPowerService.ACTION_CTS
                || configuredAction == GeminiPowerService.ACTION_GEMINI
                || configuredAction == GeminiPowerService.ACTION_SCREEN_TRANSLATE
                || configuredAction == GeminiPowerService.ACTION_ASK_GEMINI_SCREEN)) {
            pillAwaitingOverlayAppearance = true;
            pill.setTemporarilySuppressed(true);
            host.getMainHandler().removeCallbacks(unsuppressBottomPillRunnable);
            host.getMainHandler().postDelayed(unsuppressBottomPillRunnable, 1800L);
        }
        host.executeConfiguredTriggerAction(configuredAction, "bottom_pill_overlay");
    }

    @Override
    public void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed) {
        // No-op on standard Android.
    }

    @Override
    public void onPowerDialogShown(long nowMs) {
        lastGeminiOpenTime = 0L;
    }

    @Override
    public void onScreenOff() {
        // No-op on standard Android.
    }

    @Override
    public void onScreenOn(boolean unlockedHint) {
        // No-op on standard Android.
    }

    @Override
    public void resetCycleState() {
        pillAwaitingOverlayAppearance = false;
        if (host != null && host.getMainHandler() != null) {
            host.getMainHandler().removeCallbacks(pendingGeminiLaunchRunnable);
        }
        lastGeminiOpenTime = 0L;
    }

    @Override
    public void onCtsSessionLaunched(long nowMs, String source) {
        lastCtsSessionLaunchMs = nowMs;
        ctsSessionActive = true;
        ctsSessionSawGsaEvent = false;
        lastCtsStatus = "cts_launched_" + source;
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

    private EffectiveDriverConfig profile() {
        EffectiveDriverConfig c = host != null ? host.getActiveProfile() : activeProfile;
        return c != null ? c : activeProfile;
    }

    private boolean isOwnNonActivity(String pkg, CharSequence clsCs) {
        if (!host.getOwnPackageName().equals(pkg)) return false;
        String cls = clsCs != null ? clsCs.toString() : "";
        if (cls.isEmpty()) return true;
        return !cls.endsWith(".InfoActivity") && !cls.endsWith(".AiEraserActivity");
    }

    private static boolean isGoogleOverlay(String pkg) {
        return GSA_PKG.equals(pkg) || BARD_PKG.equals(pkg);
    }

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
        return "none";
    }

    @Override
    public long getLastGeminiInvokeMs() {
        return lastGeminiInvokeMs;
    }

    @Override
    public String getLastCtsEvent() {
        return "none";
    }

    @Override
    public String getLastCtsStatus() {
        return lastCtsStatus;
    }

    @Override
    public long getLastCtsDismissMs() {
        return 0L;
    }

    @Override
    public int getLastCtsBackCount() {
        return 0;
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
        writer.println("lastGeminiInvokeMs=" + lastGeminiInvokeMs);
        writer.println("lastCtsStatus=" + lastCtsStatus);
        writer.println("lastNonLauncherAppPkg=" + lastNonLauncherAppPkg);
    }
}
