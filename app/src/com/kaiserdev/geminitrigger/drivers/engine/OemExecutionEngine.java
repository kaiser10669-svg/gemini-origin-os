package com.kaiserdev.geminitrigger.drivers.engine;

import android.content.Context;
import android.media.AudioRecordingConfiguration;
import android.view.accessibility.AccessibilityEvent;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.io.PrintWriter;
import java.util.List;

/**
 * Isolated per-OS-family runtime execution engine contract.
 *
 * Strictly ONE engine instance is created and attached per device session by
 * OemExecutionEngineFactory so changes to one OS family's interception state
 * machine can never affect another OS family.
 */
public interface OemExecutionEngine {

    String ENGINE_ORIGINOS = "originos";
    String ENGINE_COLOROS = "coloros";
    String ENGINE_GENERIC = "generic";

    /** Stable engine family identifier ("originos", "coloros", "generic"). */
    String getEngineId();

    void onAttach(EngineHostBridge host, EffectiveDriverConfig cfg);

    void onProfileUpdated(EffectiveDriverConfig cfg);

    void onDetach();

    /** Called immediately after service startup to capture initial foreground package. */
    void seedInitialForegroundApp();

    /** Full accessibility event dispatch owned by this OS family engine. */
    void onAccessibilityEvent(AccessibilityEvent event, String pkg, int evType);

    /** AudioRecordingCallback hook (used only by engines that monitor early mic wakeups). */
    void onAudioRecordingChanged(List<AudioRecordingConfiguration> configs);

    /**
     * Direct double-power shortcut bridge handler (no-op on OS families without
     * a direct zero-flash double-power intent). Must tolerate cold starts when
     * no service host is currently attached.
     */
    void onDirectDoublePowerBridge(Context context);

    // BottomPill lifecycle hooks
    void onBottomPillTouchDown();

    void onBottomPillHoldArmed();

    void onBottomPillLongPress(int configuredAction);

    void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed);

    // System power menu & trigger cycle lifecycle
    void onPowerDialogShown(long nowMs);

    void onScreenOff();

    void onScreenOn(boolean unlockedHint);

    /** Elapsed-realtime deadline for immediate delivery of window changes after wake. */
    default long immediateWakeEventsUntilMs() { return 0L; }

    void resetCycleState();

    // Shared CTS session coordination
    void onCtsSessionLaunched(long nowMs, String source);

    boolean isInCtsExitCooldown(long nowMs);

    boolean hasCtsSessionSeenGsaEvent();

    void markCtsSessionSawGsaEvent();

    void setLastCtsStatus(String status);

    // Compact diagnostics & telemetry getters
    int getAssistantTriggerCount();

    String getLastAssistantEvent();

    String getLastAssistantIgnoredEvent();

    long getLastGeminiInvokeMs();

    String getLastCtsEvent();

    String getLastCtsStatus();

    long getLastCtsDismissMs();

    int getLastCtsBackCount();

    int getBottomPillReturnRestoreCount();

    String getLastNonLauncherAppPkg();

    String getLastForegroundAppPkg();

    void appendDumpDiagnostics(PrintWriter writer, long nowElapsedMs);
}
