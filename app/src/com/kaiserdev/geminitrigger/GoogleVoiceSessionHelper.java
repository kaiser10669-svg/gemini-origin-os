package com.kaiserdev.geminitrigger;

import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Brand-agnostic Google App (FloatyActivity) voice-session monitor:
 *  - Verifies active hardware VOICE_RECOGNITION recording streams.
 *  - Falls back to tapping the mic button if FloatyActivity stays idle past profile.micWaitMs.
 *  - Optional Auto-TTS playback click once Gemini finishes responding.
 */
public final class GoogleVoiceSessionHelper {

    static final String GSA_PKG = "com.google.android.googlequicksearchbox";
    private static final String ID_VOICE_WAVE = "com.google.android.googlequicksearchbox:id/assistant_robin_floaty_single_line_voice_wave_view";
    private static final String ID_TEXT_QUERY = "com.google.android.googlequicksearchbox:id/assistant_robin_floaty_single_line_query";
    private static final String ID_MIC_BUTTON = "com.google.android.googlequicksearchbox:id/assistant_robin_mic_button";
    private static final String ID_PLAYBACK_ICON = "com.google.android.googlequicksearchbox:id/assistant_robin_playback_icon";

    interface ProfileSupplier {
        EffectiveDriverConfig getProfile();
        AudioManager getAudioManager();
        boolean isMasterEnabled();
    }

    private final GeminiPowerService service;
    private final Handler handler;
    private final ProfileSupplier supplier;

    private long voiceSessionStartTime = 0L;
    private long floatyVisibleSinceTime = 0L;
    private long lastFloatyAppearMs = 0L;
    private long lastEventCheckTime = 0L;
    private boolean micConfirmedActive = false;
    private int micAttemptCount = 0;
    private boolean playbackAutoClicked = false;
    private String lastPlaybackStatus = "idle";
    private String lastPlaybackDescription = "";

    final AppVoiceInput appMic;

    GoogleVoiceSessionHelper(GeminiPowerService service, Handler handler, ProfileSupplier supplier) {
        this.service = service;
        this.handler = handler;
        this.supplier = supplier;
        this.appMic = new AppVoiceInput(service, handler, this::checkIfRecordingActive);
    }

    private final PowerVoiceRetry powerRetry = new PowerVoiceRetry();
    private boolean powerSession, startedLocked, sawGeminiWindow;
    private long retryAt, activePowerTicket;
    private int micWaitMs;

    private GeminiRecovery.Source pendingSource, source;
    private GeminiRecovery monitor;
    private boolean coldRetried;
    private int baseline = -1;

    long prepareCall(GeminiRecovery.Source origin) {
        cancelPowerRetry();
        pendingSource = origin;
        long ticket = SystemClock.elapsedRealtimeNanos();
        powerRetry.prepare(ticket, SystemClock.elapsedRealtime());
        return ticket;
    }

    void onBridgePaused(long ticket) {
        if (ticket != 0L && ticket == activePowerTicket) cancelPowerRetry();
    }

    void cancelPowerRetry() {
        appMic.cancel();
        monitor = null;
        pendingSource = source = null;
        baseline = -1;
        activePowerTicket = retryAt = 0L;
        powerRetry.cancel();
        handler.removeCallbacks(rememberVoiceWindow);
        handler.removeCallbacks(recoverPowerVoice);
    }

    void observeWindow(String pkg, CharSequence cls, int id, boolean changed) {
        if (voiceSessionStartTime == 0L) return;
        if (changed && monitor != null) {
            if (GeminiRecovery.isPanel(pkg, cls)) finishCheck(true, false);
            else if (baseline >= 0 && id != baseline && !PowerVoiceRetry.googleWindow(pkg)) {
                monitor = null;
            }
        }
        if (changed && PowerVoiceRetry.googleWindow(pkg)) sawGeminiWindow = true;
        powerRetry.observe(pkg, id, changed);
    }

    private void finishCheck(boolean panel, boolean audio) {
        GeminiRecovery current = monitor;
        monitor = null;
        if (current == null || current != KaiGuard.voiceMonitor()) return;
        KaiGuard.voiceCompleted(current, panel, audio, coldRetried || powerRetry.attempted());
    }

    private boolean eligible() {
        if (GeminiPowerService.instance != service || !service.isMasterEnabled()
                || !service.isScreenInteractiveNow() || service.isForegroundAppBlacklisted()
                || service.isKeyguardLockedNow() != startedLocked
                || GeminiPowerService.isCopilotInterceptTemporarilyPaused()
                || AutoStartAutomationEngine.isActive() || BlueLmPowerWakeupEngine.isActive()) return false;
        if (source != GeminiRecovery.Source.HOLD && (monitor == null || monitor != KaiGuard.voiceMonitor())) return false;
        int wake = source == GeminiRecovery.Source.WAKE
                ? GeminiPowerService.getPrefInt(service, GeminiPowerService.PREF_WAKE_WORD_ACTION, 0) : 0;
        return GeminiRecovery.targetsGemini(source, service.getPowerHoldAction(), wake)
                && GoogleAssistPanel.selected(service);
    }

    boolean canRetryCold(long ticket, boolean locked) {
        if (ticket == 0 || ticket != activePowerTicket || startedLocked != locked || coldRetried
                || SystemClock.elapsedRealtime() - voiceSessionStartTime > 650L
                || micConfirmedActive || sawGoogleWindow() || !eligible() || checkIfRecordingActive()
                || (monitor != null && !powerRetry.waiting())) return false;
        coldRetried = true;
        powerRetry.cancel();
        return true;
    }

    boolean sawGoogleWindow() {
        return sawGeminiWindow || lastFloatyAppearMs > 0;
    }

    String localResult() {
        if (!powerSession) return "";
        if (sawGoogleWindow()) {
            return powerRetry.attempted() ? "После повторного запроса обнаружено окно Google"
                    : "Обнаружено окно Google";
        }
        if (micConfirmedActive) return "Есть сигнал микрофона, окно Google не подтверждено";
        if ("no_window".equals(lastPlaybackStatus)) {
            return powerRetry.attempted() ? "Окно Google не обнаружено и после повторного запроса"
                    : "Окно Google не обнаружено";
        }
        return "";
    }

    private int currentWindowId() {
        AccessibilityNodeInfo root = null;
        try {
            root = service.getRootInActiveWindow();
            if (root == null || root.getPackageName() == null) return -1;
            String name = root.getPackageName().toString();
            if (PowerVoiceRetry.googleWindow(name)) {
                sawGeminiWindow = true;
                return -1;
            }
            if (!startedLocked && (source == GeminiRecovery.Source.HOME || source == GeminiRecovery.Source.TEST)
                    && !service.getPackageName().equals(name)) return -1;
            if (startedLocked) {
                if (!service.getPackageName().equals(name) && !"com.android.systemui".equals(name)) return -1;
            } else if ("com.android.systemui".equals(name) || "android".equals(name)
                    || "com.android.settings".equals(name) || "com.vivo.systemuiplugin".equals(name)
                    || service.getActiveDriver().isNativeAssistantPackage(name, supplier.getProfile())) {
                return -1;
            }
            return root.getWindowId();
        } catch (RuntimeException unavailable) {
            return -1;
        } finally {
            if (root != null) root.recycle();
        }
    }

    private final Runnable rememberVoiceWindow = () -> {
        if (powerRetry.waiting() || monitor != null) {
            baseline = currentWindowId();
            if (powerRetry.waiting()) powerRetry.rememberWindow(baseline);
        }
    };

    private final Runnable recoverPowerVoice = this::tryRecoverPowerVoice;

    private void tryRecoverPowerVoice() {
        if (!powerRetry.waiting() || voiceSessionStartTime == 0L) return;
        if (!eligible()) {
            cancelPowerRetry();
            return;
        }
        if (micConfirmedActive || lastFloatyAppearMs != 0L || playbackAutoClicked
                || sawGeminiWindow || checkIfRecordingActive() || isGoogleFloatyVisible()) {
            powerRetry.cancel();
            return;
        }
        // Never change a role, launch an activity over keyguard or ask for screen data on retry.
        String route = TriggerActivity.getLastLaunchState();
        if (coldRetried || !GeminiRecovery.canRepeat(route)) {
            powerRetry.cancel();
            return;
        }
        int id = currentWindowId();
        if (powerRetry.consume(SystemClock.elapsedRealtime() - voiceSessionStartTime, id,
                service.isKeyguardLockedNow(), true, route, sawGeminiWindow)
                && VoiceAssistInvoker.invokeGeminiOverlay(service, startedLocked,
                        VoiceAssistInvoker.INVOCATION_TYPE_GESTURE, PowerVoiceRetry.FLAGS)) {
            retryAt = SystemClock.elapsedRealtime();
        }
    }

    boolean waitingForLockedVoice() {
        if (!startedLocked || voiceSessionStartTime == 0L || sawGeminiWindow || lastFloatyAppearMs > 0L) return false;
        long now = SystemClock.elapsedRealtime();
        if (powerRetry.waiting() && now - voiceSessionStartTime < powerRetry.delayMs() + 300L) return true;
        return retryAt > 0L && now - retryAt < 1150L;
    }

    void startSession(long ticket, boolean locked) {
        WakeWordService.pauseForAssistant();
        appMic.cancel();
        handler.removeCallbacks(rememberVoiceWindow);
        handler.removeCallbacks(recoverPowerVoice);
        startedLocked = locked;
        retryAt = 0L;
        sawGeminiWindow = false;
        voiceSessionStartTime = SystemClock.elapsedRealtime();
        AssistantTiming timing = AssistantTiming.read(service, supplier.getProfile());
        micWaitMs = timing.microphone(false);
        boolean checked = powerRetry.begin(ticket, voiceSessionStartTime, locked, timing.retryDelay());
        source = checked ? pendingSource : null;
        pendingSource = null;
        monitor = checked ? KaiGuard.voiceMonitor() : null;
        powerSession = checked && source == GeminiRecovery.Source.HOLD;
        activePowerTicket = checked ? ticket : 0L;
        coldRetried = false;
        baseline = -1;
        if (powerRetry.waiting() || monitor != null) {
            // Let the native assistant and the short system disclosure animation disappear.
            handler.postDelayed(rememberVoiceWindow, 420L);
            if (powerRetry.waiting()) handler.postDelayed(recoverPowerVoice, powerRetry.delayMs());
        }
        floatyVisibleSinceTime = 0L;
        lastFloatyAppearMs = 0L;
        lastEventCheckTime = 0L;
        micConfirmedActive = false;
        micAttemptCount = 0;
        playbackAutoClicked = false;
        lastPlaybackStatus = "waiting_for_google_window";
        lastPlaybackDescription = "";

        handler.removeCallbacks(micActivationRunnable);
        handler.postDelayed(micActivationRunnable, 220L);

        handler.removeCallbacks(sessionWatcherRunnable);
        handler.postDelayed(sessionWatcherRunnable, 1800L);
    }

    void cancelSession() {
        cancelPowerRetry();
        powerSession = false;
        voiceSessionStartTime = 0L;
        floatyVisibleSinceTime = 0L;
        handler.removeCallbacks(micActivationRunnable);
        handler.removeCallbacks(sessionWatcherRunnable);
    }

    boolean isSessionActive() {
        return voiceSessionStartTime != 0L;
    }

    boolean isMicConfirmedActive() {
        return micConfirmedActive;
    }

    int getMicAttemptCount() {
        return micAttemptCount;
    }

    long getLastFloatyAppearMs() {
        return lastFloatyAppearMs;
    }

    String getLastPlaybackStatus() {
        return lastPlaybackStatus;
    }

    String getLastPlaybackDescription() {
        return lastPlaybackDescription;
    }

    void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
        if (supplier.isMasterEnabled() && voiceSessionStartTime != 0L && !micConfirmedActive) {
            if (isGeminiVoiceRecordingActive(configs)) {
                micConfirmedActive = true;
                lastPlaybackStatus = "mic_listening_hardware";
                handler.removeCallbacks(micActivationRunnable);
            }
        }
    }

    void onGoogleVoiceEvent(long nowEv) {
        if (voiceSessionStartTime == 0L) {
            return;
        }
        powerRetry.cancel();
        long elapsed = nowEv - voiceSessionStartTime;
        if (lastFloatyAppearMs == 0L) {
            lastFloatyAppearMs = Math.max(1L, elapsed);
        }
        if (elapsed <= 35000L && (nowEv - lastEventCheckTime) >= 300L) {
            lastEventCheckTime = nowEv;
            checkVoiceSessionProgress(elapsed);
        }
    }

    boolean isGoogleFloatyVisible() {
        AccessibilityNodeInfo root = findGoogleQuickSearchBoxRoot();
        if (root != null) {
            root.recycle();
            return true;
        }
        return false;
    }

    private boolean checkIfRecordingActive() {
        AudioManager am = supplier.getAudioManager();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && am != null) {
            try {
                List<AudioRecordingConfiguration> configs = am.getActiveRecordingConfigurations();
                return isGeminiVoiceRecordingActive(configs);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private boolean isGeminiVoiceRecordingActive(List<AudioRecordingConfiguration> configs) {
        if (configs == null || configs.isEmpty()) {
            return false;
        }
        EffectiveDriverConfig cfg = supplier.getProfile();
        for (AudioRecordingConfiguration c : configs) {
            if (c != null) {
                // Both the local wake phrase and Google use VOICE_RECOGNITION.
                // A local capture (including callbacks queued during release)
                // is not proof that the assistant started listening.
                if (WakeWordService.isLocalVoiceSession(c.getClientAudioSessionId())) continue;
                int src = c.getClientAudioSource();
                if (cfg.ignoredAudioSources.contains(src)) {
                    continue;
                }
                if (cfg.allowedVoiceAudioSources.contains(src)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c.isClientSilenced()) {
                        continue;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private final Runnable micActivationRunnable = new Runnable() {
        @Override
        public void run() {
            if (voiceSessionStartTime == 0L || micConfirmedActive) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            long sessionElapsed = now - voiceSessionStartTime;
            if (sessionElapsed > 4500L) {
                return;
            }

            if (checkIfRecordingActive()) {
                micConfirmedActive = true;
                lastPlaybackStatus = "mic_listening_confirmed";
                return;
            }

            AccessibilityNodeInfo root = findGoogleQuickSearchBoxRoot();
            if (root == null) {
                floatyVisibleSinceTime = 0L;
                handler.postDelayed(this, 160L);
                return;
            }

            try {
                if (lastFloatyAppearMs == 0L && voiceSessionStartTime != 0L) {
                    lastFloatyAppearMs = Math.max(1L, now - voiceSessionStartTime);
                }
                if (hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
                    finishCheck(true, true);
                    micConfirmedActive = true;
                    lastPlaybackStatus = "mic_listening_wave";
                    return;
                }

                EffectiveDriverConfig cfg = supplier.getProfile();
                boolean query = hasVisibleNodeWithId(root, ID_TEXT_QUERY);
                if (query && monitor != null) finishCheck(true, false);
                boolean barReady = hasAnyVisibleNodeWithIds(root, cfg.micViewIds)
                        || query
                        || (sessionElapsed >= 1200L && hasVisibleMicContentDesc(root, cfg.listeningKeywords));
                if (!barReady) {
                    handler.postDelayed(this, 160L);
                    return;
                }

                if (floatyVisibleSinceTime == 0L) {
                    floatyVisibleSinceTime = now;
                }
                long visibleMs = now - floatyVisibleSinceTime;

                if (visibleMs < micWaitMs) {
                    handler.postDelayed(this, Math.min(180L, micWaitMs - visibleMs));
                    return;
                }

                if (micAttemptCount < cfg.maxMicClickAttempts && !checkIfRecordingActive()) {
                    micAttemptCount++;
                    boolean useGesture = micAttemptCount >= 2;
                    boolean clicked = activateMicButtonNode(root, useGesture);
                    if (clicked) {
                        lastPlaybackStatus = "mic_action_click_" + micAttemptCount;
                    }
                    if (micAttemptCount < cfg.maxMicClickAttempts && !micConfirmedActive) {
                        // Give audio HAL ample time after a real ACTION_CLICK before ever considering a gesture retry
                        handler.postDelayed(this, clicked ? 700L : 420L);
                    }
                }
            } finally {
                root.recycle();
            }
        }
    };

    private final Runnable sessionWatcherRunnable = new Runnable() {
        @Override
        public void run() {
            if (voiceSessionStartTime == 0L || playbackAutoClicked) {
                return;
            }
            long elapsed = SystemClock.elapsedRealtime() - voiceSessionStartTime;
            if (monitor != null && elapsed >= 5500L) {
                boolean audio = micConfirmedActive || checkIfRecordingActive();
                if (audio) finishCheck(false, true);
                else if (elapsed < 10_000L && eligible() && !sawGoogleWindow()
                        && !isGoogleFloatyVisible() && baseline >= 0 && currentWindowId() == baseline
                        && PowerVoiceRetry.accepted(TriggerActivity.getLastLaunchState())) {
                    finishCheck(false, false);
                } else monitor = null;
            }
            if (!micConfirmedActive && elapsed >= 5500L && !isGoogleFloatyVisible()) {
                if (checkIfRecordingActive()) {
                    micConfirmedActive = true;
                    lastPlaybackStatus = "mic_listening_confirmed";
                } else if (lastFloatyAppearMs > 0L || (powerSession && sawGeminiWindow)) {
                    // User closed Gemini overlay before mic activated — normal dismissal, no warning
                    lastPlaybackStatus = "closed_by_user";
                    voiceSessionStartTime = 0L;
                    handler.removeCallbacks(micActivationRunnable);
                    return;
                } else {
                    lastPlaybackStatus = "no_window";
                    voiceSessionStartTime = 0L;
                    handler.removeCallbacks(micActivationRunnable);
                    return;
                }
            }
            if (elapsed > 35000L) {
                if (!micConfirmedActive) {
                    lastPlaybackStatus = "timed_out";
                }
                voiceSessionStartTime = 0L;
                return;
            }
            checkVoiceSessionProgress(elapsed);
            if (voiceSessionStartTime != 0L && !playbackAutoClicked) {
                handler.postDelayed(this, 800L);
            }
        }
    };

    private void checkVoiceSessionProgress(long elapsed) {
        if (!micConfirmedActive && checkIfRecordingActive()) {
            micConfirmedActive = true;
            lastPlaybackStatus = "mic_listening_confirmed";
            handler.removeCallbacks(micActivationRunnable);
        }
        AccessibilityNodeInfo root = findGoogleQuickSearchBoxRoot();
        if (root == null) {
            return;
        }
        try {
            if (monitor != null && (hasVisibleNodeWithId(root, ID_VOICE_WAVE)
                    || hasVisibleNodeWithId(root, ID_TEXT_QUERY))) finishCheck(true, false);
            inspectGoogleFloatyRoot(root, elapsed);
        } finally {
            root.recycle();
        }
    }

    private AccessibilityNodeInfo findGoogleQuickSearchBoxRoot() {
        try {
            AccessibilityNodeInfo active = service.getRootInActiveWindow();
            if (active != null) {
                CharSequence pkg = active.getPackageName();
                if (pkg != null && GSA_PKG.equals(pkg.toString())) {
                    return active;
                }
                active.recycle();
            }
        } catch (Throwable ignored) {
        }
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence pkg = root.getPackageName();
                        if (pkg != null && GSA_PKG.equals(pkg.toString())) {
                            return root;
                        }
                        root.recycle();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private boolean hasAnyVisibleNodeWithIds(AccessibilityNodeInfo root, List<String> viewIds) {
        if (root == null) return false;
        if (viewIds != null && !viewIds.isEmpty()) {
            for (int i = 0; i < viewIds.size(); i++) {
                if (hasVisibleNodeWithId(root, viewIds.get(i))) {
                    return true;
                }
            }
            return false;
        }
        return hasVisibleNodeWithId(root, ID_MIC_BUTTON);
    }

    private static boolean matchesListeningKeyword(String descLower, List<String> keywords) {
        if (descLower == null || descLower.isEmpty() || keywords == null) {
            return false;
        }
        for (int i = 0; i < keywords.size(); i++) {
            String kw = keywords.get(i);
            if (kw != null && !kw.isEmpty() && descLower.contains(kw.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private boolean isGoogleAppActiveForeground() {
        try {
            AccessibilityNodeInfo active = service.getRootInActiveWindow();
            if (active != null) {
                CharSequence pkg = active.getPackageName();
                boolean match = pkg != null && GSA_PKG.equals(pkg.toString());
                active.recycle();
                return match;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Pure-JVM guard checking whether a button's contentDescription represents an idle
     * microphone trigger (never an active Stop / Listening / Mute / Pause state or long banner).
     */
    public static boolean isSafeMicButtonContentDesc(String rawDesc, List<String> listeningKeywords) {
        if (rawDesc == null) {
            return false;
        }
        String lower = rawDesc.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty() || lower.length() > 36) {
            return false;
        }
        if (isListeningOrMuteDesc(lower, listeningKeywords)) {
            return false;
        }
        return "микрофон".equals(lower)
                || "microphone".equals(lower)
                || "голосовой ввод".equals(lower)
                || "voice input".equals(lower)
                || "голосовой поиск".equals(lower)
                || "voice search".equals(lower)
                || "говорить".equals(lower)
                || "speak".equals(lower)
                || lower.contains("микрофон")
                || lower.contains("microphone");
    }

    public static boolean isListeningOrMuteDesc(String descLower, List<String> keywords) {
        if (descLower == null || descLower.isEmpty()) {
            return false;
        }
        if (matchesListeningKeyword(descLower, keywords)) {
            return true;
        }
        return descLower.contains("stop")
                || descLower.contains("listening")
                || descLower.contains("mute")
                || descLower.contains("pause")
                || descLower.contains("disable")
                || descLower.contains("recording")
                || descLower.contains("останов")
                || descLower.contains("слуша")
                || descLower.contains("выключ")
                || descLower.contains("отключ")
                || descLower.contains("пауз")
                || descLower.contains("запис");
    }

    private boolean canDispatchSafeMicGesture(AccessibilityNodeInfo root, AccessibilityNodeInfo node, List<String> listeningKeywords) {
        if (micConfirmedActive || checkIfRecordingActive() || !isGoogleAppActiveForeground()) {
            return false;
        }
        if (root != null && hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
            micConfirmedActive = true;
            lastPlaybackStatus = "mic_listening_wave";
            return false;
        }
        try {
            if (!node.refresh() || !node.isVisibleToUser() || !node.isEnabled()) {
                return false;
            }
            CharSequence freshCd = node.getContentDescription();
            if (freshCd != null && isListeningOrMuteDesc(freshCd.toString().trim().toLowerCase(Locale.ROOT), listeningKeywords)) {
                micConfirmedActive = true;
                lastPlaybackStatus = "mic_already_listening";
                return false;
            }
        } catch (Throwable ignored) {
            return false;
        }
        return true;
    }

    private boolean activateMicButtonNode(AccessibilityNodeInfo root, boolean dispatchGestureAtBounds) {
        if (dispatchGestureAtBounds && !GestureCapability.available(service)) dispatchGestureAtBounds = false;
        if (micConfirmedActive || checkIfRecordingActive()) {
            return false;
        }
        if (hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
            micConfirmedActive = true;
            lastPlaybackStatus = "mic_listening_wave";
            return false;
        }
        EffectiveDriverConfig cfg = supplier.getProfile();
        List<String> candidateIds = (cfg.micViewIds != null && !cfg.micViewIds.isEmpty())
                ? cfg.micViewIds
                : Collections.singletonList(ID_MIC_BUTTON);
        try {
            for (int idx = 0; idx < candidateIds.size(); idx++) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(candidateIds.get(idx));
                if (nodes != null && !nodes.isEmpty()) {
                    for (AccessibilityNodeInfo n : nodes) {
                        if (n != null) {
                            if (n.isVisibleToUser() && n.isEnabled()) {
                                CharSequence cd = n.getContentDescription();
                                if (cd != null && isListeningOrMuteDesc(
                                        cd.toString().trim().toLowerCase(Locale.ROOT), cfg.listeningKeywords)) {
                                    micConfirmedActive = true;
                                    lastPlaybackStatus = "mic_already_listening";
                                    n.recycle();
                                    return false;
                                }
                                Rect bounds = new Rect();
                                n.getBoundsInScreen(bounds);
                                boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                                        && bounds.centerX() > 0 && bounds.centerY() > 0;
                                boolean result = false;
                                if (dispatchGestureAtBounds && validBounds) {
                                    if (canDispatchSafeMicGesture(root, n, cfg.listeningKeywords)) {
                                        n.getBoundsInScreen(bounds);
                                        result = tapCoordinates(bounds.centerX(), bounds.centerY());
                                    }
                                } else {
                                    result = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                }
                                n.recycle();
                                if (result) {
                                    return true;
                                }
                            } else {
                                n.recycle();
                            }
                        }
                    }
                }
            }
            AccessibilityNodeInfo micDesc = findVisibleMicByContentDesc(root, cfg.listeningKeywords);
            if (micDesc != null) {
                Rect bounds = new Rect();
                micDesc.getBoundsInScreen(bounds);
                boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                        && bounds.centerX() > 0 && bounds.centerY() > 0;
                boolean result = false;
                if (dispatchGestureAtBounds && validBounds) {
                    if (canDispatchSafeMicGesture(root, micDesc, cfg.listeningKeywords)) {
                        micDesc.getBoundsInScreen(bounds);
                        result = tapCoordinates(bounds.centerX(), bounds.centerY());
                    }
                } else {
                    result = micDesc.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
                micDesc.recycle();
                return result;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean hasVisibleMicContentDesc(AccessibilityNodeInfo root, List<String> listeningKeywords) {
        AccessibilityNodeInfo node = findVisibleMicByContentDesc(root, listeningKeywords);
        if (node != null) {
            node.recycle();
            return true;
        }
        return false;
    }

    private AccessibilityNodeInfo findVisibleMicByContentDesc(AccessibilityNodeInfo root, List<String> listeningKeywords) {
        if (root == null) {
            return null;
        }
        int[] budget = new int[]{120};
        return findVisibleMicByContentDescBounded(root, listeningKeywords, budget);
    }

    private boolean isClickableNodeOrParent(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isClickable()) return true;
        AccessibilityNodeInfo parent = null;
        try {
            parent = node.getParent();
            return parent != null && parent.isClickable();
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (parent != null) {
                try {
                    parent.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private AccessibilityNodeInfo findVisibleMicByContentDescBounded(
            AccessibilityNodeInfo node, List<String> listeningKeywords, int[] budget) {
        if (node == null || budget[0] <= 0) {
            return null;
        }
        budget[0]--;
        try {
            CharSequence cd = node.getContentDescription();
            if (cd != null && node.isVisibleToUser() && node.isEnabled() && isClickableNodeOrParent(node)) {
                if (isSafeMicButtonContentDesc(cd.toString(), listeningKeywords)) {
                    return node;
                }
            }
            int childCount = node.getChildCount();
            for (int i = 0; i < childCount && budget[0] > 0; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    AccessibilityNodeInfo match = findVisibleMicByContentDescBounded(child, listeningKeywords, budget);
                    if (match != null) {
                        if (match != child) {
                            child.recycle();
                        }
                        return match;
                    }
                    child.recycle();
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private boolean hasVisibleNodeWithId(AccessibilityNodeInfo root, String viewId) {
        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(viewId);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n != null) {
                        boolean ok = n.isVisibleToUser();
                        n.recycle();
                        if (ok) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean tapNodeWithId(AccessibilityNodeInfo root, String viewId) {
        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(viewId);
            if (nodes != null && !nodes.isEmpty()) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n != null) {
                        if (n.isVisibleToUser() && n.isEnabled()) {
                            Rect bounds = new Rect();
                            n.getBoundsInScreen(bounds);
                            boolean clicked = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            n.recycle();
                            if (!clicked && bounds.centerX() > 0 && bounds.centerY() > 0
                                    && bounds.width() > 10 && bounds.height() > 10) {
                                return tapCoordinates(bounds.centerX(), bounds.centerY());
                            }
                            return true;
                        } else {
                            n.recycle();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean tapCoordinates(int x, int y) {
        if (x <= 0 || y <= 0 || !GestureCapability.available(service)) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                Path clickPath = new Path();
                clickPath.moveTo(x, y);
                clickPath.lineTo(x, y + 1);
                GestureDescription.StrokeDescription stroke =
                        new GestureDescription.StrokeDescription(clickPath, 0, 40);
                GestureDescription.Builder builder = new GestureDescription.Builder();
                builder.addStroke(stroke);
                return service.dispatchGesture(builder.build(), null, null);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private void inspectGoogleFloatyRoot(AccessibilityNodeInfo root, long elapsed) {
        Context ctx = service;
        if (!GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_AUTO_TTS, true)) {
            return;
        }
        if (!playbackAutoClicked && elapsed >= 1400L && elapsed <= 35000L) {
            if (checkIfRecordingActive() || hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
                return;
            }
            if (hasVisibleNodeWithId(root, ID_PLAYBACK_ICON)) {
                playbackAutoClicked = true;
                voiceSessionStartTime = 0L;
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (checkIfRecordingActive()) {
                                return;
                            }
                            AccessibilityNodeInfo latestRoot = findGoogleQuickSearchBoxRoot();
                            if (latestRoot != null) {
                                try {
                                    if (!hasVisibleNodeWithId(latestRoot, ID_VOICE_WAVE)) {
                                        List<AccessibilityNodeInfo> list =
                                                latestRoot.findAccessibilityNodeInfosByViewId(ID_PLAYBACK_ICON);
                                        if (list != null) {
                                            for (AccessibilityNodeInfo btn : list) {
                                                if (btn != null) {
                                                    if (btn.isVisibleToUser() && btn.isEnabled()) {
                                                        CharSequence desc = btn.getContentDescription();
                                                        lastPlaybackDescription = desc != null ? desc.toString() : "";
                                                        String d = lastPlaybackDescription.toLowerCase(Locale.ROOT);
                                                        if (d.contains("stop") || d.contains("pause")
                                                                || d.contains("останов") || d.contains("пауз")) {
                                                            lastPlaybackStatus = "already_playing";
                                                            btn.recycle();
                                                            return;
                                                        }
                                                    }
                                                    btn.recycle();
                                                }
                                            }
                                        }
                                        boolean clicked = tapNodeWithId(latestRoot, ID_PLAYBACK_ICON);
                                        lastPlaybackStatus = clicked ? "playback_clicked" : "playback_failed";
                                    }
                                } finally {
                                    latestRoot.recycle();
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }, 300L);
            }
        }
    }
}
