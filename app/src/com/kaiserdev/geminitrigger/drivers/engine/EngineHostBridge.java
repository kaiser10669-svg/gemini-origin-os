package com.kaiserdev.geminitrigger.drivers.engine;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.BottomPillOverlayController;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.List;

/**
 * Thin brand-agnostic host bridge exposed by GeminiPowerService to the single
 * active OemExecutionEngine instance selected for this device session.
 */
public interface EngineHostBridge {

    Context getServiceContext();

    String getOwnPackageName();

    Handler getMainHandler();

    OemInterceptionDriver getActiveDriver();

    EffectiveDriverConfig getActiveProfile();

    AudioManager getAudioManager();

    BottomPillOverlayController getBottomPillController();

    List<AccessibilityWindowInfo> getWindowsSafe();

    AccessibilityNodeInfo getRootInActiveWindowSafe();

    boolean sendGlobalAction(int action);

    boolean showSystemPowerDialogBase();

    void launchGeminiVoice();

    boolean launchCircleToSearch(String source);

    void executeConfiguredTriggerAction(int action, String source);

    void thawGoogleAssistant();
    default void warmGoogleForVoice() { thawGoogleAssistant(); }

    void performHapticClick();

    boolean isGoogleFloatyVisible();

    boolean isVoiceSessionActive();

    void onGoogleVoiceEvent(long nowMs);

    void cancelActiveVoiceSessionTimers();

    void cancelCtsVerifyRetry();

    boolean isMasterEnabled();

    boolean isForegroundAppBlacklisted();

    void updateForegroundAppBlacklisted(boolean blacklisted);

    boolean isPackageExcluded(String pkg);

    boolean isBottomPillPackageExcluded(String pkg);

    boolean hasBottomPillExcludedPackages();

    boolean isWalletCtsEnabled();

    boolean isVtouchCtsEnabled();

    boolean isBottomPillEnabled();

    boolean isBottomPillImeHideEnabled();

    boolean isBottomPillLandscapeHideEnabled();

    boolean isDoublePowerMenuEnabled();

    int getPowerHoldAction();

    int getWalletAction();

    int getWalletSpeedPref();

    int getBottomPillAction();

    boolean isKeyguardLockedNow();

    boolean isScreenInteractiveNow();

    void incrementBottomPillTriggerCount();

    void ensureTriggersAliveWhileUnlocked();

    void scheduleBottomPillContextSync(boolean immediate);

    void notifyStatusChanged();

    void bringAppTaskToFront(String pkg);


    default boolean isJoviVoiceInterceptEnabled() {
        return true;
    }

    default void launchVoiceFromWakeWord(String source) {
        launchGeminiVoice();
    }
}
