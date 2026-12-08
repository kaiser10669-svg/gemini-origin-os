package com.kaiserdev.geminitrigger;

import java.util.List;
import java.util.Locale;

/**
 * Pure-JVM state-machine policy for the power-button hold cycle:
 *   1st hold (0.5 s) -> Gemini
 *   2nd hold (0.5 s) -> System Power Menu (GlobalActions)
 *   3rd hold (0.5 s) -> Gemini (both when Power Menu was closed manually AND when still open!)
 *
 * Isolates OEM window occlusion transitions (e.g. OriginOS 7 spawning CopilotPanelWindow
 * behind VivoGlobalActionsDialogPlugin so the first GLOBAL_ACTION_BACK closes only the
 * Power Menu while leaving Jovi focused on top of Gemini) plus Copilot Settings expiry.
 */
public final class PowerButtonCycleHelper {

    public static final long OCCLUDED_POLL_MS = 30L;
    public static final long OCCLUDED_MAX_WAIT_MS = 850L;
    public static final long OCCLUDED_POWER_BACK_RETRY_MS = 260L;
    public static final long OCCLUDED_ASSISTANT_BACK_GAP_MS = 45L;
    public static final long OCCLUDED_POST_POWER_GRACE_MS = 120L;
    public static final int OCCLUDED_MAX_POWER_BACKS = 2;
    public static final int OCCLUDED_MAX_ASSISTANT_BACKS = 2;

    public static final long OCCLUDED_SWEEP_WINDOW_MS = 900L;
    public static final long OCCLUDED_SWEEP_GAP_MS = 80L;
    public static final int OCCLUDED_SWEEP_MAX_BACKS = 2;

    public static final long POST_POWER_DIALOG_MIN_OPEN_MS = 300L;
    public static final long POST_POWER_DIALOG_FAST_DEBOUNCE_MS = 450L;
    public static final long POWER_DIALOG_STALE_MS = 30_000L;

    public enum OccludedPollAction {
        WAIT,
        SEND_BACK_POWER_DIALOG,
        SEND_BACK_ASSISTANT,
        LAUNCH
    }

    private PowerButtonCycleHelper() {
    }

    public static boolean isSystemPowerDialogPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        return "com.android.systemui".equals(pkg)
                || "android".equals(pkg)
                || "com.vivo.frameworkui".equals(pkg)
                || "com.vivo.systemuiplugin".equals(pkg)
                || "com.vivo.globalactions".equals(pkg)
                || "com.oplus.systemui".equals(pkg)
                || "com.coloros.systemui".equals(pkg);
    }

    /**
     * Transient biometric/HUD/IME overlays (e.g. com.vivo.fingerprintui on OriginOS 7)
     * that must NEVER clear powerDialogLikelyOpen while GlobalActions is still shown.
     */
    public static boolean isTransientSystemOverlayPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return true;
        }
        String low = pkg.toLowerCase(Locale.ROOT);
        return "com.vivo.fingerprintui".equals(low)
                || "com.vivo.udfp".equals(low)
                || "com.vivo.smartshot".equals(low)
                || "com.vivo.nightpearl".equals(low)
                || "com.vivo.floatingball".equals(low)
                || low.contains("fingerprint")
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
     * inside CopilotPanelWindow from latching copilotSettingsActive = true, while still
     * respecting genuine Settings/Chat activities & dialogs.
     */
    public static boolean shouldLatchCopilotSettings(boolean isContentEvent, boolean alreadyActive, String cls) {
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
     * Guarantees copilotSettingsActive cannot remain permanently stuck if the user returned
     * to Launcher/SystemUI without an intervening non-system TYPE_WINDOW_STATE_CHANGED event,
     * while keeping settings unlocked for users still interacting inside Copilot Settings.
     */
    public static boolean shouldAutoExpireCopilotSettings(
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
     * Relaxes the post-2nd-hold debounce after the System Power Menu has opened (>=300 ms)
     * and the user has manually dismissed it before executing a rapid 3rd hold.
     */
    public static long effectiveAssistantDebounceMs(
            long baseDebounceMs,
            boolean hasRecentGemini,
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
        return baseDebounceMs;
    }

    /**
     * Evaluates one step of dismissing a native assistant overlay that spawned behind
     * a higher-layer System Power Menu (e.g. VivoGlobalActionsDialogPlugin).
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
     * Post-launch residual sweep strictly for the occluded-by-power-dialog path:
     * if the same un-dismissed Copilot overlay gains focus after the poll budget elapsed
     * (inside assistantDebounceMs), sends a targeted BACK immediately instead of letting
     * Jovi stay visible and falsely trigger secondHoldWindow at +1150 ms.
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
}
