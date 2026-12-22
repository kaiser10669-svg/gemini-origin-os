package com.kaiserdev.geminitrigger;

import java.util.List;
import java.util.Locale;

/**
 * Pure-JVM, brand-agnostic timer & state-machine math for:
 *  1) Power-button hold cycle (1st hold -> Gemini, 2nd hold -> System Power Menu, 3rd hold -> Gemini).
 *  2) Occluded-assistant dismissal polling and post-launch residual sweep windows.
 *  3) BottomPill vs native nav-bar long-press touch-correlation guard.
 *
 * All OEM-specific package lists live exclusively inside each isolated engine under drivers/engine/.
 */
public final class PowerButtonCycleHelper {

    public static final long OCCLUDED_POLL_MS = 30L;
    public static final long OCCLUDED_MAX_WAIT_MS = 450L;
    public static final long OCCLUDED_POWER_BACK_RETRY_MS = 220L;
    public static final long OCCLUDED_ASSISTANT_BACK_GAP_MS = 45L;
    public static final long OCCLUDED_POST_POWER_GRACE_MS = 110L;
    public static final int OCCLUDED_MAX_POWER_BACKS = 2;
    public static final int OCCLUDED_MAX_ASSISTANT_BACKS = 2;

    public static final long OCCLUDED_SWEEP_WINDOW_MS = 950L;
    public static final long OCCLUDED_SWEEP_POLL_INITIAL_MS = 65L;
    public static final long OCCLUDED_SWEEP_POLL_MS = 12L;
    public static final long OCCLUDED_SWEEP_POLL_MAX_MS = 650L;
    public static final long OCCLUDED_SWEEP_GAP_MS = 45L;
    public static final long OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS = 350L;
    public static final int OCCLUDED_SWEEP_MAX_BACKS = 2;

    public static final long FAST_SECOND_HOLD_DEBOUNCE_MS = 750L;
    public static final long EARLY_AUDIO_WAKEUP_MIN_POWER_OPEN_MS = 400L;
    public static final long EARLY_AUDIO_BASELINE_GRACE_MS = 350L;

    public static final long POST_POWER_DIALOG_MIN_OPEN_MS = 300L;
    public static final long POST_POWER_DIALOG_FAST_DEBOUNCE_MS = 450L;
    public static final long POWER_DIALOG_STALE_MS = 30_000L;

    public static final long BOTTOM_PILL_TOUCH_HOLDING_MAX_MS = 2500L;
    public static final long BOTTOM_PILL_HOLD_GUARD_MS = 1400L;
    public static final long BOTTOM_PILL_POST_TRIGGER_GUARD_MS = 1500L;
    public static final long BOTTOM_PILL_DEDUP_LAUNCH_MS = 900L;

    public enum OccludedPollAction {
        WAIT,
        SEND_BACK_POWER_DIALOG,
        SEND_BACK_ASSISTANT,
        LAUNCH
    }

    private PowerButtonCycleHelper() {
    }

    /** Standard AOSP system power dialog owners (OEM extensions stay in their own engines). */
    public static boolean isGenericPowerDialogPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        return "com.android.systemui".equals(pkg) || "android".equals(pkg);
    }

    /** Generic biometric/IME overlays that must not clear power-dialog tracking prematurely. */
    public static boolean isGenericTransientOverlayPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return true;
        }
        String low = pkg.toLowerCase(Locale.ROOT);
        return low.contains("fingerprint")
                || low.contains("biometric")
                || low.contains("inputmethod")
                || low.contains("gboard")
                || low.contains("swiftkey");
    }

    public static boolean isPowerDialogTitleOrClass(String text, List<String> driverGuardHints) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("globalactions")
                || low.contains("powermenu")
                || low.contains("power menu")
                || low.contains("power options")
                || low.contains("poweroff")
                || low.contains("powerdialog")
                || low.contains("shutdown")
                || low.contains("меню питания")) {
            return true;
        }
        if (driverGuardHints != null) {
            for (int i = 0; i < driverGuardHints.size(); i++) {
                String hint = driverGuardHints.get(i);
                if (hint != null && !hint.isEmpty() && low.contains(hint.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Prevents a single TYPE_WINDOW_CONTENT_CHANGED widget class (e.g. *SettingButton*)
     * inside a native assistant panel from latching settings-ignore mode, while still
     * respecting genuine Settings/Chat activities and dialogs.
     */
    public static boolean shouldLatchAssistantSettings(boolean isContentEvent, boolean alreadyActive, String cls) {
        if (!isContentEvent || alreadyActive) {
            return true;
        }
        if (cls == null || cls.isEmpty()) {
            return false;
        }
        String low = cls.toLowerCase(Locale.ROOT);
        return low.contains("activity") || low.contains("dialog") || low.contains("fragment");
    }

    /**
     * Guarantees assistant settings-ignore mode cannot stay stuck after returning to
     * Launcher/SystemUI without an intervening non-system TYPE_WINDOW_STATE_CHANGED event,
     * while keeping settings unlocked for users still interacting inside settings UI.
     */
    public static boolean shouldAutoExpireAssistantSettings(
            boolean active,
            long nowMs,
            long ignoreUntilMs,
            boolean isStateEvent,
            boolean activeWindowIsAssistant
    ) {
        if (!active || nowMs < ignoreUntilMs) {
            return false;
        }
        return isStateEvent || !activeWindowIsAssistant;
    }

    /**
     * Computes effective assistant debounce:
     *  - 450 ms after manual Power Menu dismiss when a fresh assistant window is focused.
     *  - 750 ms for natural rapid 2nd holds (~1.0 s cadence) once Gemini FloatyActivity has
     *    already rendered and a brand-new assistant overlay genuinely holds focus.
     *  - Full baseDebounceMs (1150 ms) otherwise.
     */
    public static long effectiveAssistantDebounceMs(
            long baseDebounceMs,
            boolean hasRecentGemini,
            boolean powerDialogShownSinceLastTrigger,
            long sincePowerDialogShownMs,
            boolean activeIsAssistant,
            boolean powerDialogVisible
    ) {
        return effectiveAssistantDebounceMs(
                baseDebounceMs, hasRecentGemini, false,
                powerDialogShownSinceLastTrigger, sincePowerDialogShownMs,
                activeIsAssistant, powerDialogVisible);
    }

    public static long effectiveAssistantDebounceMs(
            long baseDebounceMs,
            boolean hasRecentGemini,
            boolean geminiFloatySeenSinceLastLaunch,
            boolean powerDialogShownSinceLastTrigger,
            long sincePowerDialogShownMs,
            boolean activeIsAssistant,
            boolean powerDialogVisible
    ) {
        if (!hasRecentGemini
                && powerDialogShownSinceLastTrigger
                && sincePowerDialogShownMs >= POST_POWER_DIALOG_MIN_OPEN_MS
                && activeIsAssistant
                && !powerDialogVisible) {
            return Math.min(baseDebounceMs, POST_POWER_DIALOG_FAST_DEBOUNCE_MS);
        }
        if (hasRecentGemini
                && geminiFloatySeenSinceLastLaunch
                && activeIsAssistant
                && !powerDialogVisible) {
            return Math.min(baseDebounceMs, FAST_SECOND_HOLD_DEBOUNCE_MS);
        }
        return baseDebounceMs;
    }

    /**
     * Evaluates one step of dismissing a native assistant overlay that spawned behind
     * a BACK-dismissible System Power Menu.
     *
     * Safety invariant:
     *  - SEND_BACK_ASSISTANT is emitted ONLY when activeIsAssistant == true (max 2).
     *  - SEND_BACK_POWER_DIALOG is emitted ONLY when powerDialogVisible == true (max 2).
     *  - Never emits BACK into Launcher, Gemini FloatyActivity, or user apps.
     */
    public static OccludedPollAction evaluateOccludedDismissStep(
            long elapsedMs,
            boolean activeIsAssistant,
            boolean powerDialogVisible,
            boolean anyAssistantVisible,
            boolean sawAssistantFocused,
            long sinceLastBackMs,
            int powerDialogBacks,
            int assistantBacks,
            long sincePowerDialogGoneMs
    ) {
        if (activeIsAssistant) {
            if (assistantBacks < OCCLUDED_MAX_ASSISTANT_BACKS
                    && sinceLastBackMs >= OCCLUDED_ASSISTANT_BACK_GAP_MS) {
                return OccludedPollAction.SEND_BACK_ASSISTANT;
            }
            return elapsedMs < OCCLUDED_MAX_WAIT_MS
                    ? OccludedPollAction.WAIT
                    : OccludedPollAction.LAUNCH;
        }

        if (powerDialogVisible) {
            if (powerDialogBacks < OCCLUDED_MAX_POWER_BACKS
                    && sinceLastBackMs >= OCCLUDED_POWER_BACK_RETRY_MS) {
                return OccludedPollAction.SEND_BACK_POWER_DIALOG;
            }
            return elapsedMs < OCCLUDED_MAX_WAIT_MS
                    ? OccludedPollAction.WAIT
                    : OccludedPollAction.LAUNCH;
        }

        if (anyAssistantVisible) {
            return elapsedMs < OCCLUDED_MAX_WAIT_MS
                    ? OccludedPollAction.WAIT
                    : OccludedPollAction.LAUNCH;
        }

        if (!sawAssistantFocused
                && sincePowerDialogGoneMs < OCCLUDED_POST_POWER_GRACE_MS
                && elapsedMs < OCCLUDED_MAX_WAIT_MS) {
            return OccludedPollAction.WAIT;
        }

        return OccludedPollAction.LAUNCH;
    }

    /**
     * Post-launch residual sweep for the occluded-by-power-dialog path:
     * sends targeted BACK strictly when the revealed native assistant window takes focus,
     * preventing native assistant flashes and false second-hold Power Menu reopens.
     */
    public static boolean shouldSweepResidualAssistant(
            long nowMs,
            long sweepUntilMs,
            int sweepCount,
            long lastSweepMs,
            boolean activeIsAssistant
    ) {
        if (!activeIsAssistant || sweepUntilMs == 0L || nowMs >= sweepUntilMs) {
            return false;
        }
        if (sweepCount >= OCCLUDED_SWEEP_MAX_BACKS) {
            return false;
        }
        return lastSweepMs == 0L || (nowMs - lastSweepMs) >= OCCLUDED_SWEEP_GAP_MS;
    }

    /**
     * Touch-correlation guard preventing a native bottom navigation-bar long-press gesture
     * from racing with KaiAssist's BottomPill overlay and misfiring Gemini or Power Menu.
     */
    public static boolean isBottomPillAssistantConflict(
            long nowMs,
            boolean pillTouchingNow,
            long lastPillDownMs,
            long lastPillHoldAttemptMs,
            long lastPillTriggerMs
    ) {
        if (pillTouchingNow && lastPillDownMs != 0L
                && (nowMs - lastPillDownMs) >= 0L
                && (nowMs - lastPillDownMs) <= BOTTOM_PILL_TOUCH_HOLDING_MAX_MS) {
            return true;
        }
        if (lastPillHoldAttemptMs != 0L
                && (nowMs - lastPillHoldAttemptMs) >= 0L
                && (nowMs - lastPillHoldAttemptMs) <= BOTTOM_PILL_HOLD_GUARD_MS) {
            return true;
        }
        if (lastPillTriggerMs != 0L
                && (nowMs - lastPillTriggerMs) >= 0L
                && (nowMs - lastPillTriggerMs) <= BOTTOM_PILL_POST_TRIGGER_GUARD_MS) {
            return true;
        }
        return false;
    }
}
