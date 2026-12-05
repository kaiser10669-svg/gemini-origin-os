package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;

public class GeminiPowerService extends AccessibilityService {

    public static volatile GeminiPowerService instance;
    public static volatile Runnable statusListener;
    private long lastTriggerTime = 0L;
    private long lastGeminiOpenTime = 0L;
    private long lastCtsTriggerTime = 0L;
    private int assistantTriggerCount = 0;
    private String lastAssistantEvent = "none";
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Deterministic Wallet/VTouch dismissal before Circle to Search screenshot capture
    private String pendingCtsMatcher = null;
    private long pendingCtsStartTime = 0L;
    private long pendingCtsGoneTime = 0L;
    private long lastCtsBackTime = 0L;
    private int pendingCtsBackCount = 0;
    private boolean pendingCtsSawOverlay = false;
    private String lastCtsEvent = "none";
    private String lastCtsStatus = "idle";
    private long lastCtsDismissMs = 0L;
    private int lastCtsBackCount = 0;

    // Settings Keys
    public static final String PREFS_NAME = "gemini_trigger_prefs";
    public static final String PREF_HAPTIC = "pref_haptic";
    public static final String PREF_WALLET_CTS = "pref_wallet_cts";
    public static final String PREF_AUTO_TTS = "pref_auto_tts";
    public static final String PREF_DOUBLE_POWER_MENU = "pref_double_power_menu";
    public static final String PREF_VTOUCH_CTS = "pref_vtouch_cts";

    // v3.5.0: Multi-trigger CTS & Cinematic UI settings
    public static final String PREF_BACK_TAP_CTS = "pref_back_tap_cts";
    public static final String PREF_BACK_TAP_SENSITIVITY = "pref_back_tap_sensitivity";
    public static final String PREF_BOTTOM_PILL_CTS = "pref_bottom_pill_cts";
    public static final String PREF_BOTTOM_PILL_HOLD_MS = "pref_bottom_pill_hold_ms";
    public static final String PREF_BOTTOM_PILL_WIDTH_DP = "pref_bottom_pill_width_dp";
    public static final String PREF_BOTTOM_PILL_HEIGHT_DP = "pref_bottom_pill_height_dp";
    public static final String PREF_BOTTOM_PILL_HIGHLIGHT = "pref_bottom_pill_highlight";
    public static final String PREF_BOTTOM_PILL_IME_HIDE = "pref_bottom_pill_ime_hide";
    public static final String PREF_LIVE_VIDEO_BG = "pref_live_video_bg";
    public static final String PREF_BG_THEME = "pref_bg_theme";
    public static final String PREF_BG_STYLE_V39 = "pref_bg_style_v39";
    public static final String PREF_BG_STYLE_V391 = "pref_bg_style_v391";
    public static final String PREF_GLASS_PRESET = "pref_glass_preset";
    public static final String PREF_GYRO_PARALLAX = "pref_gyro_parallax";
    public static final String PREF_GYRO_PARALLAX_V391 = "pref_gyro_parallax_v391";
    public static final String PREF_WELCOME_SHOWN_CODE = "pref_welcome_shown_code";
    public static final String PREF_WHATS_NEW_SHOWN_CODE = "pref_whats_new_shown_code";

    // v3.8.0: 1-Click Master Switch & App Exclusion Blacklist (for offline AI models & camera)
    public static final String PREF_MASTER_ENABLED = "pref_master_enabled";
    public static final String PREF_EXCLUDED_PACKAGES = "pref_excluded_packages";
    public static final String PREF_EXCLUDED_INITIALIZED = "pref_excluded_initialized";

    public static final List<String> DEFAULT_EXCLUDED_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.pocketpalai",
            "ai.mlc.mlcchat",
            "com.termux",
            "com.layla",
            "com.chatterui",
            "com.danemadsen.maid",
            "com.ollamachat",
            "com.vivo.aiengine",
            "com.vivo.bluelm"
    ));

    private static volatile boolean masterEnabledCache = true;
    private static volatile boolean masterCacheLoaded = false;
    private static volatile Set<String> excludedPackagesCache = null;

    // Active foreground tracking (for Camera-safe VTouch & Blacklist auto-pause)
    private String lastForegroundAppPkg = "";
    private long lastCameraVisibleTimeMs = 0L;
    private boolean foregroundAppBlacklisted = false;
    private boolean voiceContentEventsEnabled = false;

    // v3.6.0 / v3.7.0: Configurable multi-action triggers (Back Tap / Bottom Pill)
    public static final String PREF_BACK_TAP_ACTION = "pref_back_tap_action";
    public static final String PREF_BOTTOM_PILL_ACTION = "pref_bottom_pill_action";
    public static final int ACTION_CTS = 0;
    public static final int ACTION_GEMINI = 1;
    public static final int ACTION_SCREEN_TRANSLATE = 2;
    public static final int ACTION_FLASHLIGHT = 3;
    public static final int ACTION_SCREENSHOT = 4;
    public static final int ACTION_LOCK_SCREEN = 5;
    public static final int ACTION_TOGGLE_RINGER = 6;
    public static final int ACTION_OPEN_CAMERA = 7;
    public static final int ACTION_CLEAR_CLIPBOARD = 8;
    public static final int ACTION_ASK_GEMINI_SCREEN = 9;

    public static final String[] TRIGGER_ACTION_LABELS = new String[]{
            "Circle to Search",
            "Голосовой Gemini",
            "Перевод экрана (Lens)",
            "Фонарик (Вкл / Выкл)",
            "Скриншот экрана",
            "Блокировка экрана",
            "Звук / Вибрация",
            "Мгновенная камера",
            "Очистить буфер обмена",
            "Спросить Gemini про экран"
    };

    // Unified CTS cross-trigger debounce & trigger module instances
    private static final long GLOBAL_CTS_DEBOUNCE_MS = 1200L;
    private static final Object CTS_LOCK = new Object();
    private static long globalLastCtsLaunchMs = 0L;
    private static volatile String lastCtsSource = "none";

    private BackTapDetector backTapDetector;
    private BottomPillOverlayController bottomPillController;
    private BroadcastReceiver screenStateReceiver;
    private boolean screenReceiverRegistered = false;
    private int backTapTriggerCount = 0;
    private int bottomPillTriggerCount = 0;

    // Voice session tracking (mic verification + auto-TTS speech output)
    private long voiceSessionStartTime = 0L;
    private long floatyVisibleSinceTime = 0L;
    private long lastEventCheckTime = 0L;
    private boolean micConfirmedActive = false;
    private int micAttemptCount = 0;
    private boolean playbackAutoClicked = false;
    private String lastPlaybackStatus = "idle";
    private String lastPlaybackDescription = "";

    private AudioManager audioManager;
    private AudioManager.AudioRecordingCallback recordingCallback;

    private static final String GSA_PKG = "com.google.android.googlequicksearchbox";
    private static final String ID_VOICE_WAVE = "com.google.android.googlequicksearchbox:id/assistant_robin_floaty_single_line_voice_wave_view";
    private static final String ID_TEXT_QUERY = "com.google.android.googlequicksearchbox:id/assistant_robin_floaty_single_line_query";
    private static final String ID_MIC_BUTTON = "com.google.android.googlequicksearchbox:id/assistant_robin_mic_button";
    private static final String ID_PLAYBACK_ICON = "com.google.android.googlequicksearchbox:id/assistant_robin_playback_icon";

    public static SharedPreferences getPrefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isPrefEnabled(Context context, String key, boolean def) {
        try {
            return getPrefs(context).getBoolean(key, def);
        } catch (Throwable ignored) {
            return def;
        }
    }

    public static void setPrefEnabled(Context context, String key, boolean val) {
        try {
            getPrefs(context).edit().putBoolean(key, val).apply();
        } catch (Throwable ignored) {
        }
    }

    public static int getPrefInt(Context context, String key, int def) {
        try {
            return getPrefs(context).getInt(key, def);
        } catch (Throwable ignored) {
            return def;
        }
    }

    public static void setPrefInt(Context context, String key, int val) {
        try {
            getPrefs(context).edit().putInt(key, val).apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean isMasterEnabled(Context context) {
        if (!masterCacheLoaded && context != null) {
            masterEnabledCache = isPrefEnabled(context, PREF_MASTER_ENABLED, true);
            masterCacheLoaded = true;
        }
        return masterEnabledCache;
    }

    public static void setMasterEnabled(Context context, boolean enabled) {
        masterEnabledCache = enabled;
        masterCacheLoaded = true;
        if (context != null) {
            setPrefEnabled(context, PREF_MASTER_ENABLED, enabled);
        }
        final GeminiPowerService svc = instance;
        if (svc != null) {
            svc.handler.post(new Runnable() {
                @Override
                public void run() {
                    svc.applyMasterSwitchStateInternal(masterEnabledCache);
                }
            });
        } else if (context != null) {
            if (enabled) {
                TriggerActivity.ensureSystemSettingsIfPermitted(context);
            } else {
                TriggerActivity.pauseSystemSettingsIfPermitted(context);
            }
        }
        if (context != null) {
            MasterToggleTileService.requestSync(context);
        }
        final Runnable l = statusListener;
        if (l != null) {
            new Handler(Looper.getMainLooper()).post(l);
        }
    }

    public static Set<String> getExcludedPackages(Context context) {
        Set<String> cached = excludedPackagesCache;
        if (cached != null) {
            return new HashSet<String>(cached);
        }
        if (context == null) {
            return new HashSet<String>(DEFAULT_EXCLUDED_PACKAGES);
        }
        try {
            SharedPreferences sp = getPrefs(context);
            if (!sp.getBoolean(PREF_EXCLUDED_INITIALIZED, false)) {
                Set<String> initial = new HashSet<String>(DEFAULT_EXCLUDED_PACKAGES);
                sp.edit()
                        .putBoolean(PREF_EXCLUDED_INITIALIZED, true)
                        .putStringSet(PREF_EXCLUDED_PACKAGES, initial)
                        .apply();
                excludedPackagesCache = Collections.unmodifiableSet(new HashSet<String>(initial));
                return initial;
            }
            Set<String> saved = sp.getStringSet(PREF_EXCLUDED_PACKAGES, Collections.<String>emptySet());
            Set<String> copy = new HashSet<String>(saved != null ? saved : Collections.<String>emptySet());
            excludedPackagesCache = Collections.unmodifiableSet(new HashSet<String>(copy));
            return copy;
        } catch (Throwable ignored) {
            return new HashSet<String>(DEFAULT_EXCLUDED_PACKAGES);
        }
    }

    public static void setExcludedPackages(Context context, Set<String> packages) {
        Set<String> copy = new HashSet<String>(packages != null ? packages : Collections.<String>emptySet());
        excludedPackagesCache = Collections.unmodifiableSet(new HashSet<String>(copy));
        if (context != null) {
            try {
                getPrefs(context).edit()
                        .putBoolean(PREF_EXCLUDED_INITIALIZED, true)
                        .putStringSet(PREF_EXCLUDED_PACKAGES, copy)
                        .apply();
            } catch (Throwable ignored) {
            }
        }
        reloadTriggerConfigs();
    }

    public static boolean isPackageExcluded(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return false;
        }
        Set<String> cached = excludedPackagesCache;
        if (cached == null) {
            getExcludedPackages(context);
            cached = excludedPackagesCache;
        }
        return cached != null && cached.contains(pkg);
    }

    private static boolean isCameraPackage(String pkg) {
        return RomProfile.isCameraPackage(pkg);
    }

    private static boolean isVtouchScannerOrIgnoredClass(String cls) {
        if (cls == null || cls.isEmpty()) {
            return false;
        }
        String c = cls.toLowerCase(Locale.ROOT);
        return c.contains("scan")
                || c.contains("camera")
                || c.contains("qr")
                || c.contains("barcode")
                || c.contains("code")
                || c.contains("doc")
                || c.contains("ocr")
                || c.contains("card")
                || c.contains("translate")
                || c.contains("photo")
                || c.contains("gallery")
                || c.contains("album")
                || c.contains("lens")
                || c.contains("identify")
                || c.contains("vision")
                || c.contains("shoot")
                || c.contains("capture")
                || c.contains("picker")
                || c.contains("setting")
                || c.contains("faq")
                || c.contains("pref")
                || c.contains("perm")
                || c.contains("dialog")
                || c.contains("toast");
    }

    private static boolean isCopilotOfflineOrSettingsClass(String cls) {
        if (cls == null || cls.isEmpty()) {
            return false;
        }
        String c = cls.toLowerCase(Locale.ROOT);
        return c.contains("setting")
                || c.contains("preference")
                || c.contains("wakeup")
                || c.contains("voiceprint")
                || c.contains("training")
                || c.contains("guide")
                || c.contains("agreement")
                || c.contains("onboarding")
                || c.contains("permission")
                || c.contains("bluelm")
                || c.contains("offline")
                || c.contains("localmodel")
                || c.contains("model")
                || c.contains("download")
                || c.contains("manager")
                || c.contains("chatactivity")
                || c.contains("conversation");
    }

    private static boolean isSystemOrOverlayPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return true;
        }
        return "com.android.systemui".equals(pkg)
                || "com.vivo.upslide".equals(pkg)
                || "com.vivo.frameworkui".equals(pkg)
                || "com.kaiserdev.geminitrigger".equals(pkg)
                || RomProfile.isScreenTouchPackage(pkg)
                || RomProfile.isNativeWalletPackage(pkg)
                || RomProfile.isNativeAssistantPackage(pkg);
    }

    public static void performHaptic(Context context) {
        HapticEngine.playClick(context);
    }

    private static boolean isVivoCopilotPackage(String pkg) {
        return RomProfile.isNativeAssistantPackage(pkg);
    }

    private void setupAudioRecordingMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                if (recordingCallback != null) {
                    return;
                }
                audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (audioManager != null) {
                    recordingCallback = new AudioManager.AudioRecordingCallback() {
                        @Override
                        public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
                            super.onRecordingConfigChanged(configs);
                            if (masterEnabledCache && voiceSessionStartTime != 0L && !micConfirmedActive) {
                                if (isGeminiVoiceRecordingActive(configs)) {
                                    micConfirmedActive = true;
                                    lastPlaybackStatus = "mic_listening_hardware";
                                    handler.removeCallbacks(micActivationRunnable);
                                }
                            }
                        }
                    };
                    audioManager.registerAudioRecordingCallback(recordingCallback, handler);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void unregisterAudioRecordingMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && audioManager != null && recordingCallback != null) {
            try {
                audioManager.unregisterAudioRecordingCallback(recordingCallback);
            } catch (Throwable ignored) {
            }
        }
        recordingCallback = null;
    }

    private boolean checkIfRecordingActive() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && audioManager != null) {
            try {
                List<AudioRecordingConfiguration> configs = audioManager.getActiveRecordingConfigurations();
                return isGeminiVoiceRecordingActive(configs);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Checks strictly for an active, UNSILENCED VOICE_RECOGNITION stream.
     * Vivo Copilot uses AudioSource.MIC (1), whereas Google Gemini exclusively uses
     * AudioSource.VOICE_RECOGNITION (6). Filtering strictly on VOICE_RECOGNITION + !isClientSilenced()
     * prevents Vivo Copilot's transient mic capture from falsely confirming Gemini's mic!
     */
    private boolean isGeminiVoiceRecordingActive(List<AudioRecordingConfiguration> configs) {
        if (configs == null || configs.isEmpty()) {
            return false;
        }
        for (AudioRecordingConfiguration c : configs) {
            if (c != null) {
                int src = c.getClientAudioSource();
                if (src == MediaRecorder.AudioSource.VOICE_RECOGNITION) {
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

            // 1. Hardware truth: if Google's VOICE_RECOGNITION AudioRecord is active & unsilenced, we're done!
            if (checkIfRecordingActive()) {
                micConfirmedActive = true;
                lastPlaybackStatus = "mic_listening_confirmed";
                return;
            }

            // 2. Wait until Google FloatyActivity's UI is genuinely visible on screen
            AccessibilityNodeInfo root = findGoogleQuickSearchBoxRoot();
            if (root == null) {
                floatyVisibleSinceTime = 0L;
                handler.postDelayed(this, 160L);
                return;
            }

            try {
                if (hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
                    micConfirmedActive = true;
                    lastPlaybackStatus = "mic_listening_wave";
                    return;
                }

                boolean barReady = hasVisibleNodeWithId(root, ID_MIC_BUTTON)
                        || hasVisibleNodeWithId(root, ID_TEXT_QUERY);
                if (!barReady) {
                    handler.postDelayed(this, 160L);
                    return;
                }

                if (floatyVisibleSinceTime == 0L) {
                    floatyVisibleSinceTime = now;
                }
                long visibleMs = now - floatyVisibleSinceTime;

                // Give Google's native VoiceInteraction 650ms AFTER FloatyActivity renders to open AudioRecord.
                // Never click the mic button prematurely (clicking while active toggles the mic OFF!).
                if (visibleMs < 650L) {
                    handler.postDelayed(this, 180L);
                    return;
                }

                // Fallback: FloatyActivity has been visible >= 650ms and VOICE_RECOGNITION is still OFF
                if (micAttemptCount < 2 && !checkIfRecordingActive()) {
                    boolean useGestureFallback = (micAttemptCount == 1);
                    micAttemptCount++;
                    if (activateMicButtonNode(root, useGestureFallback)) {
                        lastPlaybackStatus = useGestureFallback
                                ? "mic_gesture_fallback_2"
                                : "mic_action_click_1";
                        handler.postDelayed(this, 450L);
                    } else {
                        handler.postDelayed(this, 250L);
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
            if (elapsed > 35000L) {
                if (!micConfirmedActive) {
                    lastPlaybackStatus = "timed_out";
                }
                voiceSessionStartTime = 0L;
                applyDynamicAccessibilityProfile(masterEnabledCache, false);
                return;
            }
            checkVoiceSessionProgress(elapsed);
            if (voiceSessionStartTime != 0L && !playbackAutoClicked) {
                handler.postDelayed(this, 800L);
            } else {
                applyDynamicAccessibilityProfile(masterEnabledCache, false);
            }
        }
    };

    public static void notifyGeminiSessionStarted() {
        final GeminiPowerService svc = instance;
        if (svc == null || !masterEnabledCache) {
            return;
        }
        svc.voiceSessionStartTime = SystemClock.elapsedRealtime();
        svc.floatyVisibleSinceTime = 0L;
        svc.lastEventCheckTime = 0L;
        svc.micConfirmedActive = false;
        svc.micAttemptCount = 0;
        svc.playbackAutoClicked = false;
        svc.lastPlaybackStatus = "waiting_for_google_window";
        svc.lastPlaybackDescription = "";

        // Temporarily allow TYPE_WINDOW_CONTENT_CHANGED only during active Gemini voice session
        if (isPrefEnabled(svc, PREF_AUTO_TTS, true)) {
            svc.handler.post(new Runnable() {
                @Override
                public void run() {
                    svc.applyDynamicAccessibilityProfile(masterEnabledCache, true);
                }
            });
        }

        svc.handler.removeCallbacks(svc.micActivationRunnable);
        svc.handler.postDelayed(svc.micActivationRunnable, 220L);

        svc.handler.removeCallbacks(svc.sessionWatcherRunnable);
        svc.handler.postDelayed(svc.sessionWatcherRunnable, 1800L);
    }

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
            inspectGoogleFloatyRoot(root, elapsed);
        } finally {
            root.recycle();
        }
    }

    private boolean isGoogleFloatyVisible() {
        AccessibilityNodeInfo root = findGoogleQuickSearchBoxRoot();
        if (root != null) {
            root.recycle();
            return true;
        }
        return false;
    }

    private AccessibilityNodeInfo findGoogleQuickSearchBoxRoot() {
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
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
            List<AccessibilityWindowInfo> windows = getWindows();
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

    private boolean activateMicButtonNode(AccessibilityNodeInfo root, boolean dispatchGestureAtBounds) {
        if (checkIfRecordingActive()) {
            return false;
        }
        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(ID_MIC_BUTTON);
            if (nodes != null && !nodes.isEmpty()) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n != null) {
                        if (n.isVisibleToUser() && n.isEnabled()) {
                            Rect bounds = new Rect();
                            n.getBoundsInScreen(bounds);
                            boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                                    && bounds.centerX() > 0 && bounds.centerY() > 0;
                            boolean result;
                            if (dispatchGestureAtBounds && validBounds) {
                                result = tapCoordinates(bounds.centerX(), bounds.centerY());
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
            AccessibilityNodeInfo micDesc = findNodeByExactContentDesc(root, "Микрофон");
            if (micDesc == null) {
                micDesc = findNodeByExactContentDesc(root, "Microphone");
            }
            if (micDesc != null) {
                Rect bounds = new Rect();
                micDesc.getBoundsInScreen(bounds);
                boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                        && bounds.centerX() > 0 && bounds.centerY() > 0;
                boolean result;
                if (dispatchGestureAtBounds && validBounds) {
                    result = tapCoordinates(bounds.centerX(), bounds.centerY());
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

    private AccessibilityNodeInfo findNodeByExactContentDesc(AccessibilityNodeInfo root, String expected) {
        if (root == null) {
            return null;
        }
        try {
            CharSequence cd = root.getContentDescription();
            if (cd != null && expected.equalsIgnoreCase(cd.toString().trim())) {
                if (root.isVisibleToUser() && root.isEnabled()) {
                    return root;
                }
            }
            int childCount = root.getChildCount();
            for (int i = 0; i < childCount; i++) {
                AccessibilityNodeInfo child = root.getChild(i);
                if (child != null) {
                    AccessibilityNodeInfo match = findNodeByExactContentDesc(child, expected);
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

    private boolean tapCoordinates(final int x, final int y) {
        if (x <= 0 || y <= 0) {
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
                return dispatchGesture(builder.build(), null, null);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private void inspectGoogleFloatyRoot(AccessibilityNodeInfo root, long elapsed) {
        if (!isPrefEnabled(this, PREF_AUTO_TTS, true)) {
            return;
        }

        // Never auto-click TTS playback while user is still speaking into the microphone
        if (!playbackAutoClicked && elapsed >= 1400L && elapsed <= 35000L) {
            if (checkIfRecordingActive() || hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
                return;
            }
            if (hasVisibleNodeWithId(root, ID_PLAYBACK_ICON)) {
                playbackAutoClicked = true;
                voiceSessionStartTime = 0L;
                applyDynamicAccessibilityProfile(masterEnabledCache, false);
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
                                        List<AccessibilityNodeInfo> list = latestRoot.findAccessibilityNodeInfosByViewId(ID_PLAYBACK_ICON);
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

    public static boolean showSystemPowerDialog() {
        GeminiPowerService svc = instance;
        if (svc != null) {
            performHaptic(svc);
            return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        }
        return false;
    }

    public static boolean isMictsInstalled(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            pm.getPackageInfo("com.parallelc.micts", 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isShizukuRunning(Context context) {
        return ShizukuHelper.isBinderAlive();
    }

    public static int getTriggerCount() {
        GeminiPowerService svc = instance;
        return svc != null ? svc.assistantTriggerCount : 0;
    }

    public static boolean isShizukuInstalled(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            pm.getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void triggerCircleToSearch(final Context context) {
        triggerCircleToSearchUnified(context, "direct");
    }

    /**
     * Unified debounced entry point shared across all Circle to Search triggers:
     * 1) Power button double-click (Wallet/QuickPay interception)
     * 2) Rear-shell double-tap (BackTapDetector)
     * 3) Bottom pill long-press (VoiceInteractionService or TYPE_ACCESSIBILITY_OVERLAY)
     * 4) Quick Settings tile / VTouch / Launcher shortcut
     */
    public static boolean triggerCircleToSearchUnified(final Context context, final String source) {
        if (context == null) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        synchronized (CTS_LOCK) {
            if (now - globalLastCtsLaunchMs < GLOBAL_CTS_DEBOUNCE_MS) {
                return false;
            }
            globalLastCtsLaunchMs = now;
        }
        lastCtsSource = source != null ? source : "unknown";
        GeminiPowerService svc = instance;
        if (svc != null) {
            svc.lastCtsTriggerTime = now;
            if (!"power_wallet".equals(source) && !"vtouch".equals(source)) {
                svc.lastCtsStatus = "cts_launched_" + lastCtsSource;
            }
        }

        performHaptic(context);

        // Avoid recursive VoiceInteractionManagerService call if we are currently the active VoiceInteractionService
        boolean skipVoiceInteractionApi = "voice_interaction_service".equals(source);

        // 1. TOP PRIORITY: Native Circle to Search directly via VoiceInteractionManagerService
        if (!skipVoiceInteractionApi) {
            try {
                if (VoiceAssistInvoker.invokeCircleToSearch(context)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. Fallback: External MiCTS app if installed
        try {
            PackageManager pm = context.getPackageManager();
            pm.getPackageInfo("com.parallelc.micts", 0);
            Intent micts = new Intent();
            micts.setComponent(new ComponentName("com.parallelc.micts", "com.parallelc.micts.ui.activity.MainActivity"));
            micts.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(micts);
            return true;
        } catch (Throwable ignored) {
        }

        // 3. Standalone fallback: Google Lens Screen Search
        triggerLensScreenSearch(context);
        return true;
    }

    public static void reloadTriggerConfigs() {
        final GeminiPowerService svc = instance;
        if (svc == null) {
            return;
        }
        svc.handler.post(new Runnable() {
            @Override
            public void run() {
                svc.applyTriggerConfigsInternal();
            }
        });
    }

    private boolean isScreenInteractiveNow() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static String getTriggerActionLabel(int action) {
        if (action >= 0 && action < TRIGGER_ACTION_LABELS.length) {
            return TRIGGER_ACTION_LABELS[action];
        }
        return TRIGGER_ACTION_LABELS[0];
    }

    public static void executeConfiguredTriggerAction(final Context context, int action, final String source) {
        if (context == null) {
            return;
        }
        switch (action) {
            case ACTION_GEMINI: {
                performHaptic(context);
                TriggerActivity.launchGeminiOverlay(context);
                break;
            }
            case ACTION_SCREEN_TRANSLATE: {
                performHaptic(context);
                triggerLensScreenSearch(context);
                break;
            }
            case ACTION_FLASHLIGHT: {
                performHaptic(context);
                OriginOsTweaksEngine.toggleFlashlight(context);
                break;
            }
            case ACTION_SCREENSHOT: {
                GeminiPowerService svc = instance;
                if (svc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performHaptic(context);
                    svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                }
                break;
            }
            case ACTION_LOCK_SCREEN: {
                GeminiPowerService svc = instance;
                if (svc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performHaptic(context);
                    svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                }
                break;
            }
            case ACTION_TOGGLE_RINGER: {
                performHaptic(context);
                final String msg = OriginOsTweaksEngine.toggleRingerMode(context);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        android.widget.Toast.makeText(context.getApplicationContext(), msg, android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
                break;
            }
            case ACTION_OPEN_CAMERA: {
                performHaptic(context);
                OriginOsTweaksEngine.openCamera(context);
                break;
            }
            case ACTION_CLEAR_CLIPBOARD: {
                performHaptic(context);
                final boolean ok = OriginOsTweaksEngine.clearClipboard(context);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        android.widget.Toast.makeText(
                                context.getApplicationContext(),
                                ok ? "Буфер обмена очищен" : "Не удалось очистить буфер",
                                android.widget.Toast.LENGTH_SHORT
                        ).show();
                    }
                });
                break;
            }
            case ACTION_ASK_GEMINI_SCREEN: {
                performHaptic(context);
                triggerGeminiScreenAsk(context);
                break;
            }
            case ACTION_CTS:
            default: {
                triggerCircleToSearchUnified(context, source);
                break;
            }
        }
    }

    private void initCtsTriggerModules() {
        if (backTapDetector == null) {
            backTapDetector = new BackTapDetector(this, new BackTapDetector.Listener() {
                @Override
                public void onBackDoubleTap() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BACK_TAP_CTS, false)) {
                        backTapTriggerCount++;
                        int act = getPrefInt(GeminiPowerService.this, PREF_BACK_TAP_ACTION, ACTION_CTS);
                        executeConfiguredTriggerAction(GeminiPowerService.this, act, "back_tap");
                    }
                }
            });
        }
        if (bottomPillController == null) {
            bottomPillController = new BottomPillOverlayController(this, new BottomPillOverlayController.Listener() {
                @Override
                public void onBottomPillLongPress() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        bottomPillTriggerCount++;
                        int act = getPrefInt(GeminiPowerService.this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS);
                        executeConfiguredTriggerAction(GeminiPowerService.this, act, "bottom_pill_overlay");
                    }
                }
            });
        }
        registerScreenStateReceiver();
        applyTriggerConfigsInternal();
    }

    private void applyTriggerConfigsInternal() {
        boolean activeAndAllowed = masterEnabledCache && !foregroundAppBlacklisted;
        boolean interactive = activeAndAllowed && isScreenInteractiveNow();
        if (backTapDetector != null) {
            boolean backTapOn = activeAndAllowed && isPrefEnabled(this, PREF_BACK_TAP_CTS, false);
            int sensitivity = getPrefInt(this, PREF_BACK_TAP_SENSITIVITY, BackTapDetector.SENSITIVITY_MEDIUM);
            backTapDetector.configure(backTapOn, sensitivity, interactive);
        }
        if (bottomPillController != null) {
            boolean pillOn = activeAndAllowed && isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false);
            int holdMs = getPrefInt(this, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS);
            int widthDp = getPrefInt(this, PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP);
            int heightDp = getPrefInt(this, PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP);
            boolean highlight = isPrefEnabled(this, PREF_BOTTOM_PILL_HIGHLIGHT, false);
            boolean imeHide = isPrefEnabled(this, PREF_BOTTOM_PILL_IME_HIDE, true);
            bottomPillController.configure(pillOn, holdMs, widthDp, heightDp, highlight, imeHide, interactive);
        }
    }

    public static void setBackTapPulseListener(BackTapDetector.TapPulseListener listener) {
        GeminiPowerService svc = instance;
        if (svc != null && svc.backTapDetector != null) {
            svc.backTapDetector.setTapPulseListener(listener);
        }
    }

    private void syncBottomPillImeState() {
        if (bottomPillController == null || !isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false)) {
            return;
        }
        boolean imeShown = false;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w != null && w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        imeShown = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        bottomPillController.setImeVisible(imeShown);
    }

    /**
     * Dynamically tunes AccessibilityServiceInfo so Android stops waking our process over Binder IPC:
     * - Master PAUSED: eventTypes = 0, flags = 0 (zero CPU/RAM pressure while running offline AI models)
     * - Idle ACTIVE: only TYPE_WINDOW_STATE_CHANGED | TYPE_WINDOWS_CHANGED (no content-change spam when LLMs stream tokens!)
     * - Active Gemini Voice Session: temporarily adds TYPE_WINDOW_CONTENT_CHANGED strictly for Auto-TTS
     */
    private void applyDynamicAccessibilityProfile(boolean masterOn, boolean voiceContentOn) {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) {
                return;
            }
            if (!masterOn) {
                info.eventTypes = 0;
                info.flags = 0;
                info.notificationTimeout = 1000L;
                voiceContentEventsEnabled = false;
            } else if (voiceContentOn) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                info.notificationTimeout = 100L;
                voiceContentEventsEnabled = true;
            } else {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                info.notificationTimeout = 100L;
                voiceContentEventsEnabled = false;
            }
            setServiceInfo(info);
        } catch (Throwable ignored) {
        }
    }

    private final Runnable periodicUpdateCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache) {
                return;
            }
            if (isScreenInteractiveNow()) {
                UpdateNotificationHelper.checkAndNotifyInBackground(GeminiPowerService.this, false);
            }
            handler.postDelayed(this, 2L * 60L * 60L * 1000L);
        }
    };

    private void applyMasterSwitchStateInternal(boolean enabled) {
        if (!enabled) {
            handler.removeCallbacksAndMessages(null);
            pendingCtsMatcher = null;
            voiceSessionStartTime = 0L;
            floatyVisibleSinceTime = 0L;
            foregroundAppBlacklisted = false;
            unregisterAudioRecordingMonitor();
            unregisterScreenStateReceiver();
            if (backTapDetector != null) {
                backTapDetector.configure(false, BackTapDetector.SENSITIVITY_MEDIUM, false);
            }
            if (bottomPillController != null) {
                bottomPillController.configure(false,
                        BottomPillOverlayController.DEFAULT_HOLD_MS,
                        BottomPillOverlayController.DEFAULT_WIDTH_DP,
                        BottomPillOverlayController.DEFAULT_HEIGHT_DP,
                        false, false);
            }
            applyDynamicAccessibilityProfile(false, false);
            TriggerActivity.pauseSystemSettingsIfPermitted(this);
            // Release any temporary screenshot file to keep RAM/storage footprint minimal
            try {
                File tmpShot = ScreenshotProvider.getScreenshotFile(this);
                if (tmpShot != null && tmpShot.exists()) {
                    tmpShot.delete();
                }
            } catch (Throwable ignored) {
            }
        } else {
            applyDynamicAccessibilityProfile(true, false);
            setupAudioRecordingMonitor();
            initCtsTriggerModules();
            TriggerActivity.ensureSystemSettingsIfPermitted(this);
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
            handler.removeCallbacks(periodicUpdateCheckRunnable);
            handler.postDelayed(periodicUpdateCheckRunnable, 15000L);
        }
        MasterToggleTileService.requestSync(this);
        Runnable l = statusListener;
        if (l != null) {
            handler.post(l);
        }
    }

    private void registerScreenStateReceiver() {
        if (screenReceiverRegistered) {
            return;
        }
        screenStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) {
                    return;
                }
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    if (backTapDetector != null) {
                        backTapDetector.setScreenInteractive(false);
                    }
                    if (bottomPillController != null) {
                        bottomPillController.setScreenInteractive(false);
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                    boolean activeAndAllowed = masterEnabledCache && !foregroundAppBlacklisted;
                    boolean interactive = activeAndAllowed && isScreenInteractiveNow();
                    if (backTapDetector != null) {
                        backTapDetector.setScreenInteractive(interactive);
                    }
                    if (bottomPillController != null) {
                        bottomPillController.setScreenInteractive(interactive);
                    }
                    if (Intent.ACTION_USER_PRESENT.equals(action) && masterEnabledCache) {
                        UpdateNotificationHelper.checkAndNotifyInBackground(GeminiPowerService.this, false);
                    }
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenStateReceiver, filter);
            }
            screenReceiverRegistered = true;
        } catch (Throwable ignored) {
            screenReceiverRegistered = false;
        }
    }

    private void unregisterScreenStateReceiver() {
        if (screenReceiverRegistered && screenStateReceiver != null) {
            try {
                unregisterReceiver(screenStateReceiver);
            } catch (Throwable ignored) {
            }
        }
        screenReceiverRegistered = false;
        screenStateReceiver = null;
    }

    public static void triggerLensScreenSearch(final Context context) {
        captureScreenshotAndDispatch(context, false);
    }

    public static void triggerGeminiScreenAsk(final Context context) {
        captureScreenshotAndDispatch(context, true);
    }

    /** Copies a quick prompt to clipboard and opens Gemini overlay for instant paste/dictation. */
    public static void triggerGeminiCustomPrompt(final Context context, final String promptText) {
        if (context == null) return;
        try {
            if (promptText != null && !promptText.trim().isEmpty()) {
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Gemini Prompt", promptText.trim()));
                }
            }
        } catch (Throwable ignored) {
        }
        performHaptic(context);
        TriggerActivity.launchGeminiOverlay(context.getApplicationContext());
    }

    private static void captureScreenshotAndDispatch(final Context context, final boolean toGeminiChat) {
        final GeminiPowerService svc = instance;
        if (svc != null) {
            try {
                Executor mainExec = new Executor() {
                    @Override
                    public void execute(Runnable command) {
                        svc.handler.post(command);
                    }
                };
                svc.takeScreenshot(Display.DEFAULT_DISPLAY, mainExec, new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult screenshot) {
                        Bitmap swBmp = null;
                        try (HardwareBuffer hb = screenshot.getHardwareBuffer()) {
                            ColorSpace cs = screenshot.getColorSpace();
                            Bitmap hwBmp = Bitmap.wrapHardwareBuffer(hb, cs);
                            if (hwBmp != null) {
                                try {
                                    swBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false);
                                } finally {
                                    hwBmp.recycle();
                                }
                            }
                        } catch (Throwable ignored) {
                        }

                        if (swBmp == null) {
                            return;
                        }

                        try {
                            File outFile = ScreenshotProvider.getScreenshotFile(context);
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                swBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                                fos.flush();
                            } finally {
                                swBmp.recycle();
                            }

                            Uri imageUri = ScreenshotProvider.getScreenshotUri();
                            Intent intent = new Intent(Intent.ACTION_SEND);
                            intent.setType("image/jpeg");
                            intent.putExtra(Intent.EXTRA_STREAM, imageUri);
                            intent.setClipData(ClipData.newRawUri("screenshot", imageUri));
                            if (toGeminiChat) {
                                intent.setComponent(new ComponentName(
                                        "com.google.android.apps.bard",
                                        "com.google.android.apps.bard.shellapp.BardEntryPointActivity"
                                ));
                            } else {
                                intent.setComponent(new ComponentName(
                                        GSA_PKG,
                                        "com.google.android.apps.search.lens.LensShareEntryPointActivity"
                                ));
                            }
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                            try {
                                context.startActivity(intent);
                            } catch (Throwable t) {
                                Intent fallback = new Intent(Intent.ACTION_SEND);
                                fallback.setType("image/jpeg");
                                fallback.putExtra(Intent.EXTRA_STREAM, imageUri);
                                fallback.setClipData(ClipData.newRawUri("screenshot", imageUri));
                                fallback.setComponent(new ComponentName(
                                        GSA_PKG,
                                        "com.google.android.apps.search.lens.LensShareEntryPointActivity"
                                ));
                                fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                                try {
                                    context.startActivity(fallback);
                                } catch (Throwable ignored2) {
                                    Intent generic = new Intent(Intent.ACTION_SEND);
                                    generic.setType("image/jpeg");
                                    generic.putExtra(Intent.EXTRA_STREAM, imageUri);
                                    generic.setClipData(ClipData.newRawUri("screenshot", imageUri));
                                    generic.setPackage(GSA_PKG);
                                    generic.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                                    try {
                                        context.startActivity(generic);
                                    } catch (Throwable ignored3) {
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                    }
                });
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        boolean masterOn = isMasterEnabled(this);
        getExcludedPackages(this);
        VoiceAssistInvoker.warmUp();
        applyMasterSwitchStateInternal(masterOn);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        pendingCtsMatcher = null;
        voiceSessionStartTime = 0L;
        floatyVisibleSinceTime = 0L;
        unregisterScreenStateReceiver();
        if (backTapDetector != null) {
            backTapDetector.destroy();
            backTapDetector = null;
        }
        if (bottomPillController != null) {
            bottomPillController.destroy();
            bottomPillController = null;
        }
        unregisterAudioRecordingMonitor();
        if (instance == this) {
            instance = null;
        }
        Runnable l = statusListener;
        if (l != null) {
            l.run();
        }
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (!masterEnabledCache || foregroundAppBlacklisted) {
            return false;
        }
        return super.onKeyEvent(event);
    }

    private boolean isCameraContextActive() {
        if (isCameraPackage(lastForegroundAppPkg)) {
            return true;
        }
        if (lastCameraVisibleTimeMs != 0L && (SystemClock.elapsedRealtime() - lastCameraVisibleTimeMs) < 3500L) {
            return true;
        }
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        boolean cam = p != null && isCameraPackage(p.toString());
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

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || !masterEnabledCache) {
            return;
        }

        CharSequence pkgCs = event.getPackageName();
        String pkg = pkgCs != null ? pkgCs.toString() : "";
        CharSequence clsCs = event.getClassName();
        String cls = clsCs != null ? clsCs.toString() : "";
        int evType = event.getEventType();

        // Track foreground application context for Camera-safe VTouch & Blacklist auto-pause
        if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            syncBottomPillImeState();
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty() && !isSystemOrOverlayPackage(pkg)) {
            lastForegroundAppPkg = pkg;
            if (isCameraPackage(pkg)) {
                lastCameraVisibleTimeMs = SystemClock.elapsedRealtime();
            }
            boolean nowBlacklisted = isPackageExcluded(this, pkg);
            if (nowBlacklisted != foregroundAppBlacklisted) {
                foregroundAppBlacklisted = nowBlacklisted;
                applyTriggerConfigsInternal();
            }
        }

        // Inside any excluded/offline-AI app: completely pause all interceptions
        if (foregroundAppBlacklisted) {
            return;
        }

        // Monitor Google FloatyActivity during active voice session for auto-TTS playback (throttled)
        if (GSA_PKG.equals(pkg) && voiceSessionStartTime != 0L) {
            long nowEv = SystemClock.elapsedRealtime();
            long elapsed = nowEv - voiceSessionStartTime;
            if (elapsed <= 35000L && (nowEv - lastEventCheckTime) >= 300L) {
                lastEventCheckTime = nowEv;
                checkVoiceSessionProgress(elapsed);
            }
        }

        // Intercept Vivo / OPPO Wallet / QuickPay (Double Click Power Button) -> Global Circle to Search
        if (isPrefEnabled(this, PREF_WALLET_CTS, true)) {
            if (isVivoWalletOverlay(pkg, cls)) {
                String matcher = pkg.startsWith("com.vivo.wallet.") ? "com.vivo.wallet" : pkg;
                handleOverlayForCircleToSearch(matcher, pkg, cls);
                return;
            }
            if (pkg.isEmpty() && (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
                String visibleWallet = findVisibleWalletMatcher();
                if (visibleWallet != null) {
                    handleOverlayForCircleToSearch(visibleWallet, visibleWallet, cls);
                    return;
                }
            }
        }

        // Intercept OriginOS VTouch & ColorOS Breeno Touch -> Global Circle to Search
        // CAMERA-SAFE FIX: never touch screen-touch service when stock camera or QR/OCR scanner is active.
        if (isPrefEnabled(this, PREF_VTOUCH_CTS, true) && RomProfile.isScreenTouchPackage(pkg)) {
            if (isCameraContextActive() || isVtouchScannerOrIgnoredClass(cls)) {
                return;
            }
            handleOverlayForCircleToSearch(pkg, pkg, cls);
            return;
        }

        boolean matched = isVivoCopilotPackage(pkg) && !isCopilotOfflineOrSettingsClass(cls);

        if (!matched && pkg.isEmpty() && evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            try {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null) {
                    CharSequence rootPkg = root.getPackageName();
                    if (rootPkg != null && isVivoCopilotPackage(rootPkg.toString()) && !isCopilotOfflineOrSettingsClass(cls)) {
                        matched = true;
                    }
                    root.recycle();
                }
            } catch (Throwable ignored) {
            }
        }

        if (matched) {
            lastAssistantEvent = pkg + "/" + cls;
            long now = SystemClock.elapsedRealtime();

            // 1. Debounce duplicate window events emitted during the same physical hold (~1.1s)
            if (now - lastTriggerTime < 1150L) {
                return;
            }
            lastTriggerTime = now;
            assistantTriggerCount++;
            Runnable statusCb = statusListener;
            if (statusCb != null) {
                handler.post(statusCb);
            }

            // 2. Second deliberate hold -> System Power Dialog (Shutdown / Reboot)
            // Trigger if second hold arrives within 3.2s OR up to 5.0s while Gemini overlay is still visible
            long sinceLastGemini = now - lastGeminiOpenTime;
            if (isPrefEnabled(this, PREF_DOUBLE_POWER_MENU, true)
                    && lastGeminiOpenTime != 0L
                    && sinceLastGemini >= 1150L
                    && (sinceLastGemini <= 3200L || (sinceLastGemini <= 5000L && isGoogleFloatyVisible()))) {

                lastGeminiOpenTime = 0L;
                voiceSessionStartTime = 0L;
                floatyVisibleSinceTime = 0L;
                handler.removeCallbacks(micActivationRunnable);
                handler.removeCallbacks(sessionWatcherRunnable);

                performGlobalAction(GLOBAL_ACTION_BACK);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        showSystemPowerDialog();
                    }
                }, 60L);
                return;
            }

            // 3. First press: Zero-lag Gemini launch!
            // Dispatch BACK to close Vivo Copilot immediately (prevents Copilot from grabbing AudioRecord MIC),
            // AND invoke VoiceInteraction session synchronously at 0ms BEFORE Launcher enters transition freeze!
            lastGeminiOpenTime = now;
            performGlobalAction(GLOBAL_ACTION_BACK);
            TriggerActivity.launchGeminiOverlay(GeminiPowerService.this);
        }
    }

    private final Runnable ctsDismissWatcherRunnable = new Runnable() {
        @Override
        public void run() {
            String matcher = pendingCtsMatcher;
            if (matcher == null) {
                return;
            }
            long now = SystemClock.elapsedRealtime();
            long totalElapsed = now - pendingCtsStartTime;
            boolean visible = isMatchingOverlayVisible(matcher);

            if (visible) {
                pendingCtsSawOverlay = true;
                pendingCtsGoneTime = 0L;
                if (totalElapsed > 1600L) {
                    lastCtsDismissMs = totalElapsed;
                    lastCtsBackCount = pendingCtsBackCount;
                    lastCtsStatus = "dismiss_timeout_aborted";
                    pendingCtsMatcher = null;
                    return;
                }
                if (pendingCtsBackCount == 0 || (now - lastCtsBackTime >= 160L && pendingCtsBackCount < 5)) {
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    pendingCtsBackCount++;
                    lastCtsBackTime = now;
                }
                handler.postDelayed(this, 40L);
                return;
            }

            // If event fired slightly before the window appeared in getWindows(), wait briefly
            // so we never send BACK to the user's underlying app prematurely.
            if (!pendingCtsSawOverlay && totalElapsed < 220L) {
                handler.postDelayed(this, 35L);
                return;
            }

            if (pendingCtsGoneTime == 0L) {
                pendingCtsGoneTime = now;
                handler.postDelayed(this, 40L);
                return;
            }

            // Allow OriginOS / ColorOS exit transition animation to finish before Circle to Search captures the screen.
            long settleDelayMs = RomProfile.isNativeWalletPackage(matcher) ? 280L : 220L;
            if (now - pendingCtsGoneTime < settleDelayMs) {
                handler.postDelayed(this, 40L);
                return;
            }

            lastCtsTriggerTime = now;
            lastCtsDismissMs = totalElapsed;
            lastCtsBackCount = pendingCtsBackCount;
            lastCtsStatus = pendingCtsSawOverlay ? "cts_launched_after_dismiss" : "cts_launched_direct";
            String srcTag = RomProfile.isScreenTouchPackage(matcher) ? "vtouch" : "power_wallet";
            pendingCtsMatcher = null;
            triggerCircleToSearchUnified(GeminiPowerService.this, srcTag);
        }
    };

    private static boolean isVivoWalletOverlay(String pkg, String cls) {
        if (!RomProfile.isNativeWalletPackage(pkg)) {
            return false;
        }
        return !cls.contains("Setting")
                && !cls.contains("CardBagSetting")
                && !cls.contains("Preference");
    }

    private String findVisibleWalletMatcher() {
        String[] wallets = new String[]{
                "com.vivo.wallet", "com.vivo.quickpay",
                "com.finshell.wallet", "com.coloros.wallet", "com.oplus.wallet", "com.heytap.wallet"
        };
        for (int i = 0; i < wallets.length; i++) {
            if (isMatchingOverlayVisible(wallets[i])) {
                return wallets[i];
            }
        }
        return null;
    }

    private void handleOverlayForCircleToSearch(String matcher, String pkg, String cls) {
        long now = SystemClock.elapsedRealtime();
        if (matcher.equals(pendingCtsMatcher)) {
            // Overlay emitted another event while we are waiting for it to close -> reset settle timer
            pendingCtsGoneTime = 0L;
            if (isMatchingOverlayVisible(matcher)) {
                pendingCtsSawOverlay = true;
                if (pendingCtsBackCount == 0 || (now - lastCtsBackTime >= 160L && pendingCtsBackCount < 5)) {
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    pendingCtsBackCount++;
                    lastCtsBackTime = now;
                }
            }
            return;
        }
        if (now - lastCtsTriggerTime < 1400L) {
            return;
        }
        lastCtsEvent = pkg + "/" + cls;
        pendingCtsMatcher = matcher;
        pendingCtsStartTime = now;
        pendingCtsGoneTime = 0L;
        lastCtsBackTime = 0L;
        pendingCtsBackCount = 0;
        pendingCtsSawOverlay = false;
        lastCtsStatus = "dismissing_overlay";

        if (isMatchingOverlayVisible(matcher)) {
            pendingCtsSawOverlay = true;
            performGlobalAction(GLOBAL_ACTION_BACK);
            pendingCtsBackCount = 1;
            lastCtsBackTime = now;
        }
        handler.removeCallbacks(ctsDismissWatcherRunnable);
        handler.postDelayed(ctsDismissWatcherRunnable, 40L);
    }

    private boolean isMatchingOverlayVisible(String pkgPrefix) {
        if (pkgPrefix == null) {
            return false;
        }
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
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
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) {
                        continue;
                    }
                    Rect b = new Rect();
                    w.getBoundsInScreen(b);
                    if (b.width() < 120 || b.height() < 120) {
                        continue;
                    }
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

    @Override
    public void onInterrupt() {
    }

    @Override
    protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        writer.println("Gemini by kaiser v3.8.0 Official");
        writer.println("masterEnabled=" + masterEnabledCache);
        writer.println("voiceContentEventsEnabled=" + voiceContentEventsEnabled);
        writer.println("lastForegroundAppPkg=" + lastForegroundAppPkg);
        writer.println("foregroundAppBlacklisted=" + foregroundAppBlacklisted);
        writer.println("excludedPackagesCount=" + getExcludedPackages(this).size());
        writer.println("assistantTriggerCount=" + assistantTriggerCount);
        writer.println("lastAssistantEvent=" + lastAssistantEvent);
        writer.println("lastCtsEvent=" + lastCtsEvent);
        writer.println("lastCtsStatus=" + lastCtsStatus);
        writer.println("lastCtsSource=" + lastCtsSource);
        writer.println("lastCtsDismissMs=" + lastCtsDismissMs);
        writer.println("lastCtsBackCount=" + lastCtsBackCount);
        writer.println("backTapEnabled=" + isPrefEnabled(this, PREF_BACK_TAP_CTS, false));
        writer.println("backTapListening=" + (backTapDetector != null && backTapDetector.isActiveListening()));
        writer.println("backTapSensitivity=" + getPrefInt(this, PREF_BACK_TAP_SENSITIVITY, BackTapDetector.SENSITIVITY_MEDIUM));
        writer.println("backTapTriggerCount=" + backTapTriggerCount);
        writer.println("bottomPillEnabled=" + isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false));
        writer.println("bottomPillAttached=" + (bottomPillController != null && bottomPillController.isAttached()));
        writer.println("bottomPillHoldMs=" + getPrefInt(this, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS));
        writer.println("bottomPillSizeDp=" + getPrefInt(this, PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP)
                + "x" + getPrefInt(this, PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP));
        writer.println("bottomPillTriggerCount=" + bottomPillTriggerCount);
        writer.println("voiceSessionActive=" + (voiceSessionStartTime != 0L));
        writer.println("micConfirmedActive=" + micConfirmedActive);
        writer.println("micAttemptCount=" + micAttemptCount);
        writer.println("lastPlaybackStatus=" + lastPlaybackStatus);
        writer.println("lastPlaybackDescription=" + lastPlaybackDescription);
        writer.println("mictsInstalled=" + isMictsInstalled(this));
        writer.println("shizukuRunning=" + isShizukuRunning(this));
        writer.println("hapticEnabled=" + isPrefEnabled(this, PREF_HAPTIC, true));
        writer.println("walletCtsEnabled=" + isPrefEnabled(this, PREF_WALLET_CTS, true));
        writer.println("autoTtsEnabled=" + isPrefEnabled(this, PREF_AUTO_TTS, true));
        writer.println("writeSystemSettings=" + Settings.System.canWrite(this));
        TriggerActivity.dumpState(writer);
    }
}
