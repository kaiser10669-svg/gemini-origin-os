package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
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
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.drivers.EventClassification;
import com.kaiserdev.geminitrigger.drivers.OemDriverCapabilities;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.WalletDismissPolicy;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import com.kaiserdev.geminitrigger.drivers.profile.RemoteProfileManager;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;

public class GeminiPowerService extends AccessibilityService {

    private static final String TAG = "GeminiPowerService";

    public static volatile GeminiPowerService instance;
    public static volatile Runnable statusListener;

    // Isolated OEM interception driver & live Hot-Reload profile (strictly ONE driver per device)
    private volatile OemInterceptionDriver activeDriver;
    private volatile EffectiveDriverConfig activeProfile;
    private volatile Set<String> activeWatchedPackages = Collections.emptySet();
    private volatile int profileHotReloadCount = 0;
    private final OemDriverRegistry.ConfigUpdateListener profileUpdateListener =
            new OemDriverRegistry.ConfigUpdateListener() {
                @Override
                public void onProfileConfigUpdated(final EffectiveDriverConfig newConfig) {
                    if (newConfig == null) return;
                    activeDriver = OemDriverRegistry.getActiveDriver(GeminiPowerService.this);
                    activeProfile = newConfig;
                    profileHotReloadCount = OemDriverRegistry.getHotReloadSeq();
                    OemInterceptionDriver drv = activeDriver;
                    if (drv != null) {
                        activeWatchedPackages = drv.getWatchedPackages(newConfig);
                    }
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            applyTriggerConfigsInternal();
                            Runnable cb = statusListener;
                            if (cb != null) cb.run();
                        }
                    });
                }
            };

    private OemInterceptionDriver driver() {
        OemInterceptionDriver d = activeDriver;
        if (d == null) {
            OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(this);
            d = res.driver;
            activeDriver = d;
            EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(this);
            activeProfile = cfg;
            activeWatchedPackages = d.getWatchedPackages(cfg);
        }
        return d;
    }

    private EffectiveDriverConfig profile() {
        EffectiveDriverConfig c = activeProfile;
        if (c == null) {
            driver();
            c = activeProfile;
        }
        return c;
    }

    private long lastTriggerTime = 0L;
    private long lastGeminiOpenTime = 0L;
    private long lastCtsTriggerTime = 0L;
    private int assistantTriggerCount = 0;
    private String lastAssistantEvent = "none";
    private String lastAssistantIgnoredEvent = "none";
    private long lastGeminiInvokeMs = 0L;
    private long lastFloatyAppearMs = 0L;
    private boolean copilotSettingsActive = false;
    private long copilotSettingsIgnoreUntilMs = 0L;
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
    private final Set<Integer> powerDialogBaselineRecSessions = new HashSet<>();
    private boolean bottomPillTouchingNow = false;
    private long lastBottomPillTouchDownMs = 0L;
    private long lastBottomPillHoldAttemptMs = 0L;
    private long lastBottomPillTriggerMs = 0L;
    private int bottomPillHijackCount = 0;
    private boolean pendingPowerDialogRetry = false;
    private String lastPowerCyclePath = "idle";

    public static final class TriggerLogEntry {
        public final long timeMs;
        public final String source;
        public final String action;
        public final String detail;

        public TriggerLogEntry(long timeMs, String source, String action, String detail) {
            this.timeMs = timeMs;
            this.source = source != null ? source : "";
            this.action = action != null ? action : "";
            this.detail = detail != null ? detail : "";
        }
    }

    private static final int MAX_TRIGGER_LOG = 8;
    private static final List<TriggerLogEntry> TRIGGER_HISTORY = new ArrayList<>();

    public static void recordTriggerHistory(String source, String action, String detail) {
        synchronized (TRIGGER_HISTORY) {
            TRIGGER_HISTORY.add(0, new TriggerLogEntry(System.currentTimeMillis(), source, action, detail));
            while (TRIGGER_HISTORY.size() > MAX_TRIGGER_LOG) {
                TRIGGER_HISTORY.remove(TRIGGER_HISTORY.size() - 1);
            }
        }
    }

    public static List<TriggerLogEntry> getRecentTriggerHistory() {
        synchronized (TRIGGER_HISTORY) {
            return new ArrayList<>(TRIGGER_HISTORY);
        }
    }
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Deterministic Wallet/VTouch dismissal before Circle to Search screenshot capture
    private String pendingCtsMatcher = null;
    private long pendingCtsStartTime = 0L;
    private long pendingCtsFirstSeenTime = 0L;
    private long pendingCtsGoneTime = 0L;
    private long lastCtsBackTime = 0L;
    private int pendingCtsBackCount = 0;
    private boolean pendingCtsSawOverlay = false;
    private long walletSettingsIgnoreUntilMs = 0L;
    private int pendingCtsRetryCount = 0;
    private String pendingCtsVerifySource = "";
    private String lastCtsEvent = "none";
    private String lastCtsStatus = "idle";
    private long lastCtsDismissMs = 0L;
    private int lastCtsBackCount = 0;
    private long lastCtsSessionLaunchMs = 0L;
    private boolean ctsSessionActive = false;
    private boolean ctsSessionSawGsaEvent = false;
    private long ctsExitCooldownUntilMs = 0L;
    private long lastCtsResidualWalletDismissMs = 0L;

    // Settings Keys
    public static final String PREFS_NAME = "gemini_trigger_prefs";
    public static final String PREF_HAPTIC = "pref_haptic";
    public static final String PREF_WALLET_CTS = "pref_wallet_cts";
    public static final String PREF_WALLET_CTS_SPEED = "pref_wallet_cts_speed";
    public static final String PREF_WALLET_ACTION = "pref_wallet_action";
    public static final String PREF_AUTO_TTS = "pref_auto_tts";
    public static final String PREF_DOUBLE_POWER_MENU = "pref_double_power_menu";
    public static final String PREF_VTOUCH_CTS = "pref_vtouch_cts";

    public static final int WALLET_SPEED_FAST = 0;
    public static final int WALLET_SPEED_RELIABLE = 1;
    public static final int WALLET_SPEED_MAX = 2;

    // v3.5.0: Multi-trigger CTS & Cinematic UI settings
    public static final String PREF_BACK_TAP_CTS = "pref_back_tap_cts";
    public static final String PREF_BACK_TAP_SENSITIVITY = "pref_back_tap_sensitivity";
    public static final String PREF_BOTTOM_PILL_CTS = "pref_bottom_pill_cts";
    public static final String PREF_BOTTOM_PILL_HOLD_MS = "pref_bottom_pill_hold_ms";
    public static final String PREF_BOTTOM_PILL_WIDTH_DP = "pref_bottom_pill_width_dp";
    public static final String PREF_BOTTOM_PILL_HEIGHT_DP = "pref_bottom_pill_height_dp";
    public static final String PREF_BOTTOM_PILL_OFFSET_Y_DP = "pref_bottom_pill_offset_y_dp";
    public static final String PREF_BOTTOM_PILL_OFFSET_X_DP = "pref_bottom_pill_offset_x_dp";
    public static final String PREF_BOTTOM_PILL_HIGHLIGHT = "pref_bottom_pill_highlight";
    public static final String PREF_BOTTOM_PILL_IME_HIDE = "pref_bottom_pill_ime_hide";
    public static final String PREF_BOTTOM_PILL_LANDSCAPE_HIDE = "pref_bottom_pill_landscape_hide";
    public static final String PREF_BOTTOM_PILL_EXCLUDED_PACKAGES = "pref_bottom_pill_excluded_packages";
    public static final String PREF_POWER_HOLD_ACTION = "pref_power_hold_action";
    public static final String PREF_LIVE_VIDEO_BG = "pref_live_video_bg";
    public static final String PREF_BG_THEME = "pref_bg_theme";
    public static final String PREF_BG_STYLE_V39 = "pref_bg_style_v39";
    public static final String PREF_BG_STYLE_V391 = "pref_bg_style_v391";
    public static final String PREF_BG_STYLE_V57 = "pref_bg_style_v57";
    public static final String PREF_LAST_LIVE_BG_THEME = "pref_last_live_bg_theme";
    public static final String PREF_KEEP_ALIVE_SHIELD = "pref_keep_alive_shield";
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
            "com.ollamachat"
    ));

    private static volatile boolean masterEnabledCache = true;
    private static volatile boolean masterCacheLoaded = false;
    private static volatile Set<String> excludedPackagesCache = null;
    private static volatile Set<String> bottomPillExcludedPackagesCache = null;

    // Active foreground tracking (for Camera-safe VTouch & Blacklist auto-pause)
    private String lastForegroundAppPkg = "";
    private long lastCameraVisibleTimeMs = 0L;
    private boolean foregroundAppBlacklisted = false;
    private boolean voiceContentEventsEnabled = false;
    private int appliedA11yProfileMode = -1; // 0=paused, 1=blacklisted, 2=active
    private long lastEmptyWindowScanMs = 0L;
    private boolean deferredEmptyWindowScanScheduled = false;
    private boolean bottomPillEnabledCache = false;
    private boolean bottomPillImeHideCache = true;
    private boolean bottomPillLandscapeHideCache = true;
    private final BottomPillContextHelper bottomPillContextHelper = new BottomPillContextHelper();
    private boolean lastImeShownState = false;
    private boolean walletCtsEnabledCache = true;
    private boolean vtouchCtsEnabledCache = true;

    public static boolean isKeepAliveShieldEnabled(Context context) {
        if (context == null) {
            return false;
        }
        boolean defaultOn = OemInterceptionDriver.DRIVER_COLOROS_OPLUS.equals(
                OemDriverRegistry.getActiveDriver(context).getDriverId());
        return isPrefEnabled(context, PREF_KEEP_ALIVE_SHIELD, defaultOn);
    }

    public static void setKeepAliveShieldEnabled(Context context, boolean enabled) {
        if (context == null) {
            return;
        }
        setPrefEnabled(context, PREF_KEEP_ALIVE_SHIELD, enabled);
        KeepAliveShieldService.syncState(context);
    }

    // v3.6.0 / v3.7.0 / v5.6.0: Configurable multi-action triggers (Power Hold / Power 2x / Back Tap / Bottom Pill)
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
    public static final int ACTION_SPLIT_SCREEN = 10;
    public static final int ACTION_NOTIFICATIONS = 11;
    public static final int ACTION_CHATGPT = 12;
    public static final int ACTION_PERPLEXITY = 13;
    public static final int ACTION_ALICE = 14;

    public static final String[] TRIGGER_ACTION_LABELS = new String[]{
            "Поиск по экрану (CTS)",
            "Голосовой Gemini",
            "Перевод экрана (Lens)",
            "Фонарик (Вкл / Выкл)",
            "Скриншот экрана",
            "Блокировка экрана",
            "Звук / Вибрация",
            "Мгновенная камера",
            "Очистить буфер обмена",
            "Спросить Gemini про экран",
            "Сплит-экран (2 окна)",
            "Шторка уведомлений",
            "ChatGPT (Голос / Чат)",
            "Perplexity AI",
            "Яндекс Алиса"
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

    // Bottom-Pill CTS Return-to-App Guard (prevents QuickStep Home hijack on Back exit)
    private static final String BARD_PKG = "com.google.android.apps.bard";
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
            GeminiPowerService svc = instance;
            if (svc != null) {
                if (PREF_WALLET_CTS.equals(key)) {
                    svc.walletCtsEnabledCache = val;
                } else if (PREF_VTOUCH_CTS.equals(key)) {
                    svc.vtouchCtsEnabledCache = val;
                }
            }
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
            KaiAssistWidgetProvider.requestUpdate(context);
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
        if (pkg == null || pkg.isEmpty() || isSystemOrOverlayPkg(context, pkg)) {
            return false;
        }
        Set<String> cached = excludedPackagesCache;
        if (cached == null) {
            getExcludedPackages(context);
            cached = excludedPackagesCache;
        }
        return cached != null && cached.contains(pkg);
    }

    public static Set<String> getBottomPillExcludedPackages(Context context) {
        if (context == null) {
            return new HashSet<String>();
        }
        try {
            SharedPreferences sp = getPrefs(context);
            Set<String> saved = sp.getStringSet(PREF_BOTTOM_PILL_EXCLUDED_PACKAGES, null);
            Set<String> copy = saved != null ? new HashSet<String>(saved) : new HashSet<String>();
            bottomPillExcludedPackagesCache = Collections.unmodifiableSet(new HashSet<String>(copy));
            return copy;
        } catch (Throwable ignored) {
            return new HashSet<String>();
        }
    }

    public static void setBottomPillExcludedPackages(Context context, Set<String> packages) {
        Set<String> copy = new HashSet<String>(packages != null ? packages : Collections.<String>emptySet());
        bottomPillExcludedPackagesCache = Collections.unmodifiableSet(new HashSet<String>(copy));
        if (context != null) {
            try {
                getPrefs(context).edit()
                        .putStringSet(PREF_BOTTOM_PILL_EXCLUDED_PACKAGES, copy)
                        .apply();
            } catch (Throwable ignored) {
            }
        }
        reloadTriggerConfigs();
    }

    public static boolean isBottomPillPackageExcluded(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty() || isNonReturnableSystemPkg(context, pkg)) {
            return false;
        }
        Set<String> cached = bottomPillExcludedPackagesCache;
        if (cached == null) {
            getBottomPillExcludedPackages(context);
            cached = bottomPillExcludedPackagesCache;
        }
        return cached != null && cached.contains(pkg);
    }

    private static boolean isSystemOrOverlayPkg(Context ctx, String pkg) {
        return OemDriverRegistry.getActiveDriver(ctx).isSystemOrOverlayPackage(pkg, OemDriverRegistry.getActiveConfig(ctx));
    }

    private static boolean isNonReturnableSystemPkg(Context ctx, String pkg) {
        return OemDriverRegistry.getActiveDriver(ctx).isNonReturnableSystemPackage(pkg, OemDriverRegistry.getActiveConfig(ctx));
    }

    public static void performHaptic(Context context) {
        HapticEngine.playClick(context);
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
                            if (masterEnabledCache && !foregroundAppBlacklisted && powerDialogLikelyOpen) {
                                checkEarlyAssistantAudioBehindPowerDialog(configs);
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
     * Checks strictly for an active, UNSILENCED voice recognition stream matching the active
     * profile's allowedVoiceAudioSources while excluding ignoredAudioSources (e.g. AudioSource.MIC=1).
     */
    private boolean isGeminiVoiceRecordingActive(List<AudioRecordingConfiguration> configs) {
        if (configs == null || configs.isEmpty()) {
            return false;
        }
        EffectiveDriverConfig cfg = profile();
        for (AudioRecordingConfiguration c : configs) {
            if (c != null) {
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
                if (lastFloatyAppearMs == 0L && voiceSessionStartTime != 0L) {
                    lastFloatyAppearMs = Math.max(1L, now - voiceSessionStartTime);
                }
                if (hasVisibleNodeWithId(root, ID_VOICE_WAVE)) {
                    micConfirmedActive = true;
                    lastPlaybackStatus = "mic_listening_wave";
                    return;
                }

                EffectiveDriverConfig cfg = profile();
                boolean barReady = hasAnyVisibleNodeWithIds(root, cfg.micViewIds)
                        || hasVisibleNodeWithId(root, ID_TEXT_QUERY);
                if (!barReady) {
                    handler.postDelayed(this, 160L);
                    return;
                }

                if (floatyVisibleSinceTime == 0L) {
                    floatyVisibleSinceTime = now;
                }
                long visibleMs = now - floatyVisibleSinceTime;

                // Give Google App 17.80+ / 18.x native VoiceInteraction profile.micWaitMs AFTER FloatyActivity renders.
                // Never click the mic button prematurely or twice (clicking while active toggles the mic OFF!).
                if (visibleMs < cfg.micWaitMs) {
                    handler.postDelayed(this, 180L);
                    return;
                }

                // Fallback: FloatyActivity has been visible >= micWaitMs and VOICE_RECOGNITION is still OFF
                if (micAttemptCount < cfg.maxMicClickAttempts && !checkIfRecordingActive()) {
                    micAttemptCount++;
                    if (activateMicButtonNode(root, false)) {
                        lastPlaybackStatus = "mic_action_click_" + micAttemptCount;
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
                    OnlineLogManager.recordWarn(GeminiPowerService.this, "mic", "timeout_att_" + micAttemptCount);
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

    public static void notifyGeminiSessionStarted() {
        final GeminiPowerService svc = instance;
        if (svc == null || !masterEnabledCache) {
            return;
        }
        svc.voiceSessionStartTime = SystemClock.elapsedRealtime();
        svc.floatyVisibleSinceTime = 0L;
        svc.lastFloatyAppearMs = 0L;
        svc.lastEventCheckTime = 0L;
        svc.micConfirmedActive = false;
        svc.micAttemptCount = 0;
        svc.playbackAutoClicked = false;
        svc.lastPlaybackStatus = "waiting_for_google_window";
        svc.lastPlaybackDescription = "";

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

    private boolean matchesListeningKeyword(String descLower, List<String> keywords) {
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

    private boolean activateMicButtonNode(AccessibilityNodeInfo root, boolean dispatchGestureAtBounds) {
        if (checkIfRecordingActive()) {
            return false;
        }
        EffectiveDriverConfig cfg = profile();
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
                                if (cd != null && matchesListeningKeyword(cd.toString().toLowerCase(Locale.ROOT), cfg.listeningKeywords)) {
                                    micConfirmedActive = true;
                                    lastPlaybackStatus = "mic_already_listening";
                                    n.recycle();
                                    return false;
                                }
                                Rect bounds = new Rect();
                                n.getBoundsInScreen(bounds);
                                boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                                        && bounds.centerX() > 0 && bounds.centerY() > 0;
                                boolean result = (dispatchGestureAtBounds && validBounds)
                                        ? tapCoordinates(bounds.centerX(), bounds.centerY())
                                        : n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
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
            AccessibilityNodeInfo micDesc = findNodeByExactContentDesc(root, "Микрофон");
            if (micDesc == null) {
                micDesc = findNodeByExactContentDesc(root, "Microphone");
            }
            if (micDesc != null) {
                Rect bounds = new Rect();
                micDesc.getBoundsInScreen(bounds);
                boolean validBounds = bounds.width() >= 60 && bounds.height() >= 60
                        && bounds.centerX() > 0 && bounds.centerY() > 0;
                boolean result = (dispatchGestureAtBounds && validBounds)
                        ? tapCoordinates(bounds.centerX(), bounds.centerY())
                        : micDesc.performAction(AccessibilityNodeInfo.ACTION_CLICK);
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

    private void snapshotActiveRecordingSessionsLocked() {
        powerDialogBaselineRecSessions.clear();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && audioManager != null) {
            try {
                List<AudioRecordingConfiguration> cfgs = audioManager.getActiveRecordingConfigurations();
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

    private void recordPowerDialogShown(long now) {
        lastPowerDialogShownMs = now;
        powerDialogLikelyOpen = true;
        powerDialogShownSinceLastTrigger = true;
        geminiFloatySeenSinceLastLaunch = false;
        copilotSettingsActive = false;
        copilotSettingsIgnoreUntilMs = 0L;
        snapshotActiveRecordingSessionsLocked();
    }

    private void resetPowerCycleState() {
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
        pendingGeminiLaunchRetry = false;
        pendingPowerDialogRetry = false;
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
        handler.removeCallbacks(occludedSweepPollRunnable);
        handler.removeCallbacks(bottomPillHijackLaunchRunnable);
    }

    public static boolean showSystemPowerDialog() {
        GeminiPowerService svc = instance;
        if (svc != null) {
            performHaptic(svc);
            boolean ok = svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
            if (ok) {
                svc.recordPowerDialogShown(SystemClock.elapsedRealtime());
            }
            Log.i(TAG, "power_dialog -> show ok=" + ok);
            return ok;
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

    public static String getWalletSpeedLabel(int speed) {
        if (speed == WALLET_SPEED_FAST) return "Быстрый (110 мс)";
        if (speed == WALLET_SPEED_MAX) return "Максимум (360 мс)";
        return "Надёжный (180 мс)";
    }

    public static String getLastAssistantDiagnosticSummary() {
        GeminiPowerService svc = instance;
        if (svc == null) {
            return "Служба не активна";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("event=").append(svc.lastAssistantEvent);
        if (svc.lastGeminiInvokeMs > 0L) {
            sb.append(", invoke=").append(svc.lastGeminiInvokeMs).append("мс");
        }
        if (svc.lastFloatyAppearMs > 0L) {
            sb.append(", floaty=").append(svc.lastFloatyAppearMs).append("мс");
        }
        sb.append(", mic=").append(svc.lastPlaybackStatus);
        if (!"none".equals(svc.lastAssistantIgnoredEvent)) {
            sb.append(", ignored=").append(svc.lastAssistantIgnoredEvent);
        }
        return sb.toString();
    }

    public static String getLastCtsDiagnosticSummary() {
        GeminiPowerService svc = instance;
        if (svc == null) {
            return "Служба не активна";
        }
        String st = svc.lastCtsStatus != null ? svc.lastCtsStatus : "idle";
        if ("idle".equals(st)) {
            return "Ожидает вызова (нажмите питание 2×)";
        }
        if ("cts_direct_zero_flash".equals(st)) {
            return "OK (0 мс · прямой перехват без Wallet)";
        }
        if ("cts_verified_ok".equals(st)) {
            return "OK (" + svc.lastCtsDismissMs + " мс · " + svc.lastCtsBackCount + "×BACK)";
        }
        if ("cts_retried_ok".equals(st)) {
            return "Авто-повтор OK (" + svc.lastCtsDismissMs + " мс)";
        }
        if ("dismiss_timeout_aborted".equals(st)) {
            return "Wallet не закрылся за " + svc.lastCtsDismissMs + " мс";
        }
        return st + (svc.lastCtsDismissMs > 0L ? (" (" + svc.lastCtsDismissMs + " мс)") : "");
    }

    private final Runnable ctsVerifyRetryRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache) {
                return;
            }
            if (ctsSessionSawGsaEvent || isGoogleFloatyVisible()) {
                ctsSessionSawGsaEvent = true;
                lastCtsStatus = pendingCtsRetryCount > 0 ? "cts_retried_ok" : "cts_verified_ok";
                Runnable cb = statusListener;
                if (cb != null) handler.post(cb);
                return;
            }
            // Some OEMs (e.g. ColorOS) isolate Omni/CTS windows from Accessibility getWindows() —
            // skip blind retry when policy declares skipBlindCtsVerifyRetry so Back never reopens CTS #2!
            if (profile().skipBlindCtsVerifyRetry) {
                lastCtsStatus = "cts_verified_ok";
                Runnable cb = statusListener;
                if (cb != null) handler.post(cb);
                return;
            }
            if (pendingCtsRetryCount == 0) {
                pendingCtsRetryCount = 1;
                lastCtsStatus = "cts_auto_retrying";
                boolean retried = false;
                try {
                    retried = VoiceAssistInvoker.invokeCircleToSearch(GeminiPowerService.this, true);
                } catch (Throwable ignored) {
                }
                if (retried) {
                    handler.postDelayed(this, 520L);
                    return;
                }
            }
            lastCtsStatus = "cts_no_window";
            OnlineLogManager.recordWarn(GeminiPowerService.this, "cts", "no_win:" + pendingCtsVerifySource);
            Runnable cb = statusListener;
            if (cb != null) handler.post(cb);
        }
    };

    private void scheduleCtsVerification(String source) {
        pendingCtsRetryCount = 0;
        pendingCtsVerifySource = source != null ? source : "";
        handler.removeCallbacks(ctsVerifyRetryRunnable);
        if (profile().skipBlindCtsVerifyRetry) {
            lastCtsStatus = "cts_verified_ok";
            return;
        }
        handler.postDelayed(ctsVerifyRetryRunnable, 550L);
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
        GeminiPowerService svc = instance;
        boolean autoTrigger = "power_wallet".equals(source) || "vtouch".equals(source)
                || "back_tap".equals(source) || "bottom_pill".equals(source);
        if (svc != null && autoTrigger && now < svc.ctsExitCooldownUntilMs) {
            return false;
        }
        synchronized (CTS_LOCK) {
            if (now - globalLastCtsLaunchMs < GLOBAL_CTS_DEBOUNCE_MS) {
                return false;
            }
            globalLastCtsLaunchMs = now;
        }
        lastCtsSource = source != null ? source : "unknown";
        if (svc != null) {
            svc.lastCtsTriggerTime = now;
            svc.lastCtsSessionLaunchMs = now;
            svc.ctsSessionActive = true;
            svc.ctsSessionSawGsaEvent = false;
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
                if (VoiceAssistInvoker.invokeCircleToSearch(context, false)) {
                    if (svc != null) {
                        svc.scheduleCtsVerification(lastCtsSource);
                    }
                    return true;
                }
                if (VoiceAssistInvoker.invokeCircleToSearch(context, true)) {
                    if (svc != null) {
                        svc.scheduleCtsVerification(lastCtsSource);
                    }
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
        OnlineLogManager.recordWarn(context, "cts", "fallback_lens:" + VoiceAssistInvoker.getLastError());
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

    private boolean isKeyguardLockedNow() {
        try {
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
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
        TelemetryHelper.recordTriggerAsync(context);
        recordTriggerHistory(
                source != null ? source : "trigger",
                getTriggerActionLabel(action),
                TriggerActivity.getLastLaunchState()
        );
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
            case ACTION_SPLIT_SCREEN: {
                GeminiPowerService svc = instance;
                if (svc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    performHaptic(context);
                    svc.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                }
                break;
            }
            case ACTION_NOTIFICATIONS: {
                GeminiPowerService svc = instance;
                if (svc != null) {
                    performHaptic(context);
                    svc.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                }
                break;
            }
            case ACTION_CHATGPT: {
                performHaptic(context);
                launchExternalAssistantApp(
                        context,
                        new String[]{"com.openai.chatgpt"},
                        new String[]{"com.openai.voice.assistant.AssistantActivity"},
                        null,
                        "ChatGPT не установлен"
                );
                break;
            }
            case ACTION_PERPLEXITY: {
                performHaptic(context);
                launchExternalAssistantApp(
                        context,
                        new String[]{"ai.perplexity.app.android"},
                        null,
                        null,
                        "Perplexity AI не установлен"
                );
                break;
            }
            case ACTION_ALICE: {
                performHaptic(context);
                launchExternalAssistantApp(
                        context,
                        new String[]{"com.yandex.searchapp", "ru.yandex.searchplugin", "com.yandex.aliceapp", "com.yandex.browser"},
                        null,
                        "ru.yandex.searchplugin.ACTION_VOICE_SEARCH",
                        "Яндекс / Алиса не установлена"
                );
                break;
            }
            case ACTION_CTS:
            default: {
                triggerCircleToSearchUnified(context, source);
                break;
            }
        }
    }

    private static void launchExternalAssistantApp(
            final Context context,
            String[] candidatePackages,
            String[] voiceActivities,
            String customVoiceAction,
            final String missingToast
    ) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        PackageManager pm = appCtx.getPackageManager();
        if (pm == null) return;

        // 1. Custom voice intent (e.g. Yandex Alice voice search)
        if (customVoiceAction != null && !customVoiceAction.isEmpty()) {
            for (String pkg : candidatePackages) {
                try {
                    Intent vi = new Intent(customVoiceAction);
                    vi.setPackage(pkg);
                    vi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    if (vi.resolveActivity(pm) != null) {
                        appCtx.startActivity(vi);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        // 2. Direct voice/assistant activity if known
        if (voiceActivities != null) {
            for (String pkg : candidatePackages) {
                for (String cls : voiceActivities) {
                    try {
                        Intent ai = new Intent();
                        ai.setComponent(new ComponentName(pkg, cls));
                        ai.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        if (ai.resolveActivity(pm) != null) {
                            appCtx.startActivity(ai);
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        // 3. Standard ACTION_ASSIST targeted to the installed assistant package
        for (String pkg : candidatePackages) {
            try {
                Intent assist = new Intent(Intent.ACTION_ASSIST);
                assist.setPackage(pkg);
                assist.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (assist.resolveActivity(pm) != null) {
                    appCtx.startActivity(assist);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        // 4. Fallback: main launcher activity of the app
        for (String pkg : candidatePackages) {
            try {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    appCtx.startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                android.widget.Toast.makeText(appCtx, missingToast, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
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
                public void onBottomPillTouchDown() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        bottomPillTouchingNow = true;
                        lastBottomPillTouchDownMs = SystemClock.elapsedRealtime();
                        captureBottomPillTouchDownOrigin();
                    }
                }

                @Override
                public void onBottomPillHoldArmed() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        lastBottomPillHoldAttemptMs = SystemClock.elapsedRealtime();
                        performHaptic(GeminiPowerService.this);
                        VoiceAssistInvoker.thawGoogleAssistant(GeminiPowerService.this);
                    }
                }

                @Override
                public void onBottomPillLongPress() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        long nowPill = SystemClock.elapsedRealtime();
                        lastBottomPillHoldAttemptMs = nowPill;
                        lastBottomPillTriggerMs = nowPill;
                        bottomPillTriggerCount++;
                        int act = getPrefInt(GeminiPowerService.this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS);
                        if (act == ACTION_CTS || act == ACTION_GEMINI
                                || act == ACTION_SCREEN_TRANSLATE || act == ACTION_ASK_GEMINI_SCREEN) {
                            armBottomPillReturnGuard();
                        }
                        executeConfiguredTriggerAction(GeminiPowerService.this, act, "bottom_pill_overlay");
                    }
                }

                @Override
                public void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed) {
                    bottomPillTouchingNow = false;
                    if (holdAttempted || triggeredOrArmed) {
                        lastBottomPillHoldAttemptMs = SystemClock.elapsedRealtime();
                    }
                }
            });
        }
        registerScreenStateReceiver();
        applyTriggerConfigsInternal();
    }

    private static volatile long lastDirectDoublePowerMs = 0L;

    /**
     * Zero-Flash direct handler invoked by DoublePowerBridgeActivity when OriginOS
     * dispatches vivo.intent.action.NFC_BUS_SWINGSPLASH directly to Gemini by kaiser.
     * Vivo Wallet never starts (0 frames, 0 ms flash, 0 BACK injections).
     */
    public static void handleDirectDoublePowerBridge(final Context context) {
        if (context == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(appCtx);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(appCtx);
        if (!isMasterEnabled(appCtx) || !isPrefEnabled(appCtx, PREF_WALLET_CTS, true)
                || !drv.getCapabilities(cfg).supportsDirectDoublePowerBridge) {
            return;
        }
        final GeminiPowerService svc = instance;
        if (svc != null && svc.foregroundAppBlacklisted) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastDirectDoublePowerMs < 750L) {
            return;
        }
        lastDirectDoublePowerMs = now;

        // Pre-thaw Google immediately on frame 0
        VoiceAssistInvoker.thawGoogleAssistant(appCtx);

        if (svc != null) {
            svc.pendingCtsMatcher = null;
            svc.handler.removeCallbacks(svc.ctsDismissWatcherRunnable);
            svc.lastCtsEvent = "direct_power_bridge/NFC_BUS_SWINGSPLASH";
            svc.lastCtsTriggerTime = now;
            svc.lastCtsDismissMs = 0L;
            svc.lastCtsBackCount = 0;
            svc.lastCtsStatus = "cts_direct_zero_flash";
            Runnable cb = statusListener;
            if (cb != null) svc.handler.post(cb);
        }

        // Wait 35ms after NoDisplay finish() so top window focus is cleanly back on user's app
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                int configuredAct = getPrefInt(appCtx, PREF_WALLET_ACTION, ACTION_CTS);
                if (configuredAct == ACTION_CTS) {
                    triggerCircleToSearchUnified(appCtx, "power_direct_zero_flash");
                } else {
                    executeConfiguredTriggerAction(appCtx, configuredAct, "power_direct_zero_flash");
                }
            }
        }, 35L);
    }

    public static void syncDoublePowerBridgeComponent(Context context, boolean enable) {
        if (context == null) {
            return;
        }
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return;
            ComponentName cn = new ComponentName(context, DoublePowerBridgeActivity.class);
            int targetState = enable
                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            int current = pm.getComponentEnabledSetting(cn);
            boolean currentlyEnabled = (current == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    || current == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
            if (currentlyEnabled != enable) {
                pm.setComponentEnabledSetting(cn, targetState, PackageManager.DONT_KILL_APP);
            }
        } catch (Throwable ignored) {
        }
    }

    private void applyTriggerConfigsInternal() {
        walletCtsEnabledCache = isPrefEnabled(this, PREF_WALLET_CTS, true);
        vtouchCtsEnabledCache = isPrefEnabled(this, PREF_VTOUCH_CTS, true);
        boolean activeAndAllowed = masterEnabledCache && !foregroundAppBlacklisted;
        OemDriverCapabilities caps = driver().getCapabilities(profile());
        syncDoublePowerBridgeComponent(this, masterEnabledCache && walletCtsEnabledCache && caps.supportsDirectDoublePowerBridge);
        boolean interactive = activeAndAllowed && isScreenInteractiveNow() && !isKeyguardLockedNow();
        if (backTapDetector != null) {
            boolean backTapOn = activeAndAllowed && isPrefEnabled(this, PREF_BACK_TAP_CTS, false);
            int sensitivity = getPrefInt(this, PREF_BACK_TAP_SENSITIVITY, BackTapDetector.SENSITIVITY_MEDIUM);
            backTapDetector.configure(backTapOn, sensitivity, interactive);
        }
        boolean prevBottomPillEnabled = bottomPillEnabledCache;
        bottomPillEnabledCache = isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false);
        if (bottomPillEnabledCache && !prevBottomPillEnabled && masterEnabledCache) {
            // Immediately suppress conflicting ROM nav-bar long-press (e.g. system_navigation_wake_up_switch=0)
            TriggerActivity.ensureSystemSettingsIfPermitted(this);
        }
        bottomPillImeHideCache = isPrefEnabled(this, PREF_BOTTOM_PILL_IME_HIDE, true);
        bottomPillLandscapeHideCache = isPrefEnabled(this, PREF_BOTTOM_PILL_LANDSCAPE_HIDE, true);
        if (bottomPillController != null) {
            boolean pillOn = activeAndAllowed && bottomPillEnabledCache;
            int holdMs = getPrefInt(this, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS);
            int widthDp = getPrefInt(this, PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP);
            int heightDp = getPrefInt(this, PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP);
            int offsetYDp = getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_Y_DP, BottomPillOverlayController.DEFAULT_OFFSET_Y_DP);
            int offsetXDp = getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_X_DP, BottomPillOverlayController.DEFAULT_OFFSET_X_DP);
            boolean highlight = isPrefEnabled(this, PREF_BOTTOM_PILL_HIGHLIGHT, false);
            String curApp = !lastNonLauncherAppPkg.isEmpty() ? lastNonLauncherAppPkg : lastForegroundAppPkg;
            bottomPillController.setAppExcluded(isBottomPillPackageExcluded(this, curApp));
            bottomPillController.configure(
                    pillOn, holdMs, widthDp, heightDp, offsetYDp, offsetXDp,
                    highlight, bottomPillImeHideCache, bottomPillLandscapeHideCache, interactive
            );
        }
    }

    public static void pulseBottomPillCalibrationPreview(final long durationMs) {
        final GeminiPowerService svc = instance;
        if (svc != null) {
            svc.handler.post(new Runnable() {
                @Override
                public void run() {
                    if (svc.bottomPillController != null) {
                        svc.bottomPillController.pulseCalibrationPreview(durationMs);
                    }
                }
            });
        }
    }

    public static void setBackTapPulseListener(BackTapDetector.TapPulseListener listener) {
        GeminiPowerService svc = instance;
        if (svc != null && svc.backTapDetector != null) {
            svc.backTapDetector.setTapPulseListener(listener);
        }
    }

    private static final long PILL_SYNC_THROTTLE_MS = 40L;
    private long lastPillContextSyncMs = 0L;
    private boolean pillContextSyncScheduled = false;

    private final Runnable trailingPillSyncRunnable = new Runnable() {
        @Override
        public void run() {
            pillContextSyncScheduled = false;
            if (bottomPillEnabledCache && masterEnabledCache) {
                syncBottomPillImeState();
                ensureTriggersAliveWhileUnlocked();
            }
        }
    };

    private void scheduleBottomPillContextSync(boolean immediate) {
        if (bottomPillController == null || !bottomPillEnabledCache) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - lastPillContextSyncMs;
        if (immediate || lastPillContextSyncMs == 0L || elapsed >= PILL_SYNC_THROTTLE_MS) {
            if (pillContextSyncScheduled) {
                handler.removeCallbacks(trailingPillSyncRunnable);
                pillContextSyncScheduled = false;
            }
            syncBottomPillImeState();
            ensureTriggersAliveWhileUnlocked();
        } else if (!pillContextSyncScheduled) {
            pillContextSyncScheduled = true;
            handler.postDelayed(trailingPillSyncRunnable, Math.max(1L, PILL_SYNC_THROTTLE_MS - elapsed));
        }
    }

    private final Runnable svcUpRecoveryFlushRunnable = new Runnable() {
        @Override
        public void run() {
            OnlineLogManager.flushIfDueAsync(GeminiPowerService.this, false);
        }
    };

    private final Runnable deferredPillResyncRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillEnabledCache && masterEnabledCache) {
                syncBottomPillImeState();
                ensureTriggersAliveWhileUnlocked();
            }
        }
    };

    private void syncBottomPillImeState() {
        lastPillContextSyncMs = SystemClock.elapsedRealtime();
        if (bottomPillController == null || !bottomPillEnabledCache) {
            return;
        }
        if (!bottomPillImeHideCache && !bottomPillLandscapeHideCache) {
            bottomPillController.setImeVisible(false);
            bottomPillController.setFullscreenAppActive(false);
            bottomPillController.syncDisplayState();
            return;
        }
        int displayW = 0;
        int displayH = 0;
        float density = 3f;
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            if (dm != null) {
                displayW = dm.widthPixels;
                displayH = dm.heightPixels;
                if (dm.density > 0f) {
                    density = dm.density;
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.view.WindowManager wm = (android.view.WindowManager) getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    Rect b = wm.getCurrentWindowMetrics().getBounds();
                    if (b != null && b.width() > 0 && b.height() > 0) {
                        displayW = b.width();
                        displayH = b.height();
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        boolean imeShown = false;
        boolean statusBarVisible = false;
        String activeNonLauncherPkg = "";
        boolean activeAppCoversFullScreen = false;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    int type = w.getType();
                    if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        Rect r = new Rect();
                        w.getBoundsInScreen(r);
                        if (BottomPillContextHelper.isVisibleImeWindowRect(
                                r.left, r.top, r.right, r.bottom, displayW, displayH, density)) {
                            imeShown = true;
                        }
                    } else if (type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                        Rect r = new Rect();
                        w.getBoundsInScreen(r);
                        if (BottomPillContextHelper.isFullWidthStatusBarRect(
                                r.left, r.top, r.width(), r.height(), displayW)) {
                            statusBarVisible = true;
                        }
                    } else if (type == AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive() || w.isFocused())) {
                        Rect appRect = new Rect();
                        w.getBoundsInScreen(appRect);
                        AccessibilityNodeInfo root = w.getRoot();
                        if (root != null) {
                            CharSequence p = root.getPackageName();
                            String pkg = p != null ? p.toString() : "";
                            root.recycle();
                            if (!pkg.isEmpty() && !isLauncherOrRecentsPackage(pkg) && !isNonReturnableSystemPackage(pkg)) {
                                activeNonLauncherPkg = pkg;
                                activeAppCoversFullScreen = appRect.left <= 8
                                        && appRect.top <= 8
                                        && (displayH <= 0 || appRect.bottom >= displayH - 8);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        boolean wasImeShown = lastImeShownState;
        lastImeShownState = imeShown;
        if (wasImeShown && !imeShown) {
            handler.removeCallbacks(deferredPillResyncRunnable);
            handler.postDelayed(deferredPillResyncRunnable, 200L);
        }

        bottomPillController.setImeVisible(bottomPillImeHideCache && imeShown);
        boolean immersiveFullscreen = bottomPillContextHelper.evaluatePortraitImmersiveFullscreen(
                bottomPillLandscapeHideCache,
                activeNonLauncherPkg,
                activeAppCoversFullScreen,
                statusBarVisible,
                imeShown
        );
        bottomPillController.setFullscreenAppActive(immersiveFullscreen);
        bottomPillController.syncDisplayState();
        OnlineLogManager.recordPillStateIfChanged(this, bottomPillController.getDiagnosticStateCode());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (bottomPillController != null && bottomPillEnabledCache) {
            syncBottomPillImeState();
            bottomPillController.syncDisplayState();
        }
    }

    /**
     * Dynamically tunes AccessibilityServiceInfo without EVER perturbing system_server during Gemini launch:
     * - Mode 0 (Master PAUSED): eventTypes = 0, flags = 0 (zero CPU/RAM pressure)
     * - Mode 1 (Excluded / Offline AI app in foreground): TYPE_WINDOW_STATE_CHANGED only, timeout 250ms
     *   (zero TYPE_WINDOW_CONTENT_CHANGED / TYPE_WINDOWS_CHANGED Binder IPC during offline LLM streaming!)
     * - Mode 2 (Active normal mode): full instant 20ms profile with TYPE_WINDOW_CONTENT_CHANGED +
     *   FLAG_INCLUDE_NOT_IMPORTANT_VIEWS so OriginOS 0.5s Copilot overlays fire at frame 0 (0 ms lag)!
     */
    private void applyDynamicAccessibilityProfile(boolean masterOn, boolean blacklisted) {
        int targetMode = !masterOn ? 0 : (blacklisted ? 1 : 2);
        if (targetMode == appliedA11yProfileMode) {
            return;
        }
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) {
                return;
            }
            if (targetMode == 0) {
                info.eventTypes = 0;
                info.flags = 0;
                info.notificationTimeout = 1000L;
                voiceContentEventsEnabled = false;
            } else if (targetMode == 1) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT;
                info.notificationTimeout = 250L;
                voiceContentEventsEnabled = false;
            } else {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT
                        | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                info.notificationTimeout = 20L;
                voiceContentEventsEnabled = true;
            }
            setServiceInfo(info);
            appliedA11yProfileMode = targetMode;
        } catch (Throwable ignored) {
        }
    }

    private final Runnable periodicUpdateCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache) {
                return;
            }
            if (AppUpdateManager.isBackgroundCheckDue(GeminiPowerService.this)) {
                UpdateNotificationHelper.checkAndNotifyInBackground(GeminiPowerService.this, false);
            }
            RemoteProfileManager.syncIfDueAsync(GeminiPowerService.this, false, null);
            OnlineLogManager.flushIfDueAsync(GeminiPowerService.this, false);
            // Poll every 10 min of uptime; real interval is enforced by wall-clock System.currentTimeMillis()
            handler.postDelayed(this, 10L * 60L * 1000L);
        }
    };

    private void applyMasterSwitchStateInternal(boolean enabled) {
        if (!enabled) {
            handler.removeCallbacksAndMessages(null);
            deferredEmptyWindowScanScheduled = false;
            pendingCtsMatcher = null;
            voiceSessionStartTime = 0L;
            floatyVisibleSinceTime = 0L;
            foregroundAppBlacklisted = false;
            resetPowerCycleState();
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
            syncDoublePowerBridgeComponent(this, false);
            KeepAliveShieldService.stopShield(this);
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
            applyDynamicAccessibilityProfile(true, foregroundAppBlacklisted);
            setupAudioRecordingMonitor();
            initCtsTriggerModules();
            KeepAliveShieldService.syncState(this);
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

    private long lastTriggerHealCheckMs = 0L;

    private final Runnable unlockReconcileRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileInteractiveTriggers(false);
        }
    };

    private void reconcileInteractiveTriggers(boolean forceUnlockedHint) {
        if (!masterEnabledCache) {
            return;
        }
        boolean activeAndAllowed = !foregroundAppBlacklisted;
        boolean screenOn = isScreenInteractiveNow();
        boolean unlocked = forceUnlockedHint ? (!isKeyguardLockedNow() || screenOn) : !isKeyguardLockedNow();
        boolean interactive = activeAndAllowed && screenOn && unlocked;
        if (backTapDetector != null) {
            backTapDetector.setScreenInteractive(interactive);
        }
        if (bottomPillController != null) {
            if (interactive) {
                bottomPillController.setTemporarilySuppressed(false);
            }
            bottomPillController.setScreenInteractive(interactive);
            if (interactive && bottomPillEnabledCache) {
                syncBottomPillImeState();
                bottomPillController.ensureAttachedIfActive();
            }
        }
        if (interactive) {
            TriggerActivity.ensureSystemSettingsIfPermitted(GeminiPowerService.this);
        }
    }

    private void scheduleStaggeredUnlockReconcile() {
        handler.removeCallbacks(unlockReconcileRunnable);
        handler.postDelayed(unlockReconcileRunnable, 250L);
        handler.postDelayed(unlockReconcileRunnable, 750L);
        handler.postDelayed(unlockReconcileRunnable, 1650L);
    }

    /**
     * Zero-cost self-healing guard called on unlocked foreground window transitions:
     * if OEM lock/AOD fingerprint unlock or freezer dropped ACTION_USER_PRESENT (or WindowManager
     * silently detached the accessibility overlay), instantly restores Bottom Pill & Back Tap
     * on the very first unlocked window event without needing the user to toggle any setting!
     */
    private void ensureTriggersAliveWhileUnlocked() {
        if (!masterEnabledCache || foregroundAppBlacklisted) {
            return;
        }
        boolean pillNeedsHeal = bottomPillEnabledCache && bottomPillController != null
                && !bottomPillController.isHiddenByContext()
                && (!bottomPillController.isScreenInteractive() || !bottomPillController.isTrulyAttached());
        boolean backTapNeedsHeal = backTapDetector != null && backTapDetector.isEnabled()
                && (!backTapDetector.isScreenInteractive() || !backTapDetector.isActiveListening());
        if (!pillNeedsHeal && !backTapNeedsHeal) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastTriggerHealCheckMs < 450L) {
            return;
        }
        lastTriggerHealCheckMs = now;
        if (isScreenInteractiveNow() && !isKeyguardLockedNow()) {
            reconcileInteractiveTriggers(false);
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
                    handler.removeCallbacks(unlockReconcileRunnable);
                    if (backTapDetector != null) {
                        backTapDetector.setScreenInteractive(false);
                    }
                    if (bottomPillController != null) {
                        bottomPillController.setScreenInteractive(false);
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(action)
                        || Intent.ACTION_USER_PRESENT.equals(action)
                        || Intent.ACTION_USER_UNLOCKED.equals(action)) {
                    boolean fromUserPresent = Intent.ACTION_USER_PRESENT.equals(action)
                            || Intent.ACTION_USER_UNLOCKED.equals(action);
                    reconcileInteractiveTriggers(fromUserPresent);
                    // Handle AOD fingerprint / Face Unlock / OriginOS keyguard dismissal races
                    scheduleStaggeredUnlockReconcile();
                    if ((fromUserPresent || !isKeyguardLockedNow()) && masterEnabledCache) {
                        if (AppUpdateManager.isBackgroundCheckDue(GeminiPowerService.this)) {
                            UpdateNotificationHelper.checkAndNotifyInBackground(GeminiPowerService.this, false);
                        }
                        RemoteProfileManager.syncIfDueAsync(GeminiPowerService.this, false, null);
                    }
                }
            }
        };
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_USER_UNLOCKED);
            if (Build.VERSION.SDK_INT >= 33) {
                // System-protected broadcasts MUST use RECEIVER_EXPORTED on Android 13-16 so
                // OriginOS / ColorOS / HyperOS never drop ACTION_USER_PRESENT after screen unlock!
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_EXPORTED);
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

    /** Copies a quick prompt to clipboard and opens Gemini overlay (or direct Gemini chat). */
    public static void triggerGeminiCustomPrompt(final Context context, final String promptText) {
        triggerGeminiCustomPrompt(context, promptText, false);
    }

    public static void triggerGeminiCustomPrompt(final Context context, final String promptText, final boolean directChat) {
        if (context == null) return;
        String clean = promptText != null ? promptText.trim() : "";
        try {
            if (!clean.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Gemini Prompt", clean));
                }
            }
        } catch (Throwable ignored) {
        }
        performHaptic(context);
        if (directChat && !clean.isEmpty()) {
            try {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, clean);
                send.setComponent(new ComponentName(
                        "com.google.android.apps.bard",
                        "com.google.android.apps.bard.shellapp.BardEntryPointActivity"
                ));
                send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(send);
                return;
            } catch (Throwable ignored) {
            }
        }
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
        OemDriverRegistry.ensureInitialized(this);
        driver();
        OemDriverRegistry.addConfigUpdateListener(profileUpdateListener);
        OemDriverRegistry.logActiveDriverSummary(this);
        TelemetryHelper.ensureInitialized(this);
        OnlineLogManager.installCrashHandler(this);
        OnlineLogManager.recordInfo(this, "svc", "up:" + driver().getDriverId());
        boolean masterOn = isMasterEnabled(this);
        getExcludedPackages(this);
        VoiceAssistInvoker.warmUp();
        applyMasterSwitchStateInternal(masterOn);
        seedInitialForegroundApp();
        RemoteProfileManager.syncIfDueAsync(this, false, null);
        OnlineLogManager.flushIfDueAsync(this, false);
        handler.removeCallbacks(svcUpRecoveryFlushRunnable);
        handler.postDelayed(svcUpRecoveryFlushRunnable, 16_000L);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (masterEnabledCache) {
            KeepAliveShieldService.syncState(this);
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
        }
    }

    @Override
    public void onDestroy() {
        OnlineLogManager.recordInfo(this, "svc", "down");
        OemDriverRegistry.removeConfigUpdateListener(profileUpdateListener);
        handler.removeCallbacksAndMessages(null);
        pillContextSyncScheduled = false;
        appliedA11yProfileMode = -1;
        deferredEmptyWindowScanScheduled = false;
        resetPowerCycleState();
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
        OemInterceptionDriver drv = driver();
        if (drv.isCameraPackage(lastForegroundAppPkg)) {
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

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || !masterEnabledCache) {
            return;
        }

        final OemInterceptionDriver drv = driver();
        final EffectiveDriverConfig cfg = profile();
        final OemDriverCapabilities caps = drv.getCapabilities(cfg);
        int evType = event.getEventType();
        CharSequence pkgCs = event.getPackageName();
        String pkg = pkgCs != null ? pkgCs.toString() : "";

        // ULTRA-FAST 3-NANOSECOND PATH FOR TYPE_WINDOW_CONTENT_CHANGED:
        // Only THIS device's isolated driver packages ever enter classifyEvent().
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (!foregroundAppBlacklisted && !pkg.isEmpty()) {
                boolean isAsst = drv.isNativeAssistantPackage(pkg, cfg);
                boolean isFastWallet = walletCtsEnabledCache && caps.supportsColorOsFastWalletDismiss
                        && drv.isNativeWalletPackage(pkg, cfg);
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
                handler.removeCallbacks(ctsVerifyRetryRunnable);
            }
            if (!foregroundAppBlacklisted && voiceSessionStartTime != 0L && GSA_PKG.equals(pkg)) {
                long nowEv = SystemClock.elapsedRealtime();
                long elapsed = nowEv - voiceSessionStartTime;
                if (lastFloatyAppearMs == 0L) {
                    lastFloatyAppearMs = Math.max(1L, elapsed);
                }
                if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                        && nowEv >= occludedSweepCooldownUntilMs) {
                    geminiFloatySeenSinceLastLaunch = true;
                }
                if (elapsed <= 35000L && (nowEv - lastEventCheckTime) >= 300L) {
                    lastEventCheckTime = nowEv;
                    checkVoiceSessionProgress(elapsed);
                }
            }
            return;
        }

        CharSequence clsCs = event.getClassName();
        String cls = clsCs != null ? clsCs.toString() : "";

        // PRIORITY #0 (ZERO-IPC FAST PATH): Native Assistant (Jovi / Breeno) & Hardware Side-Key Guards
        if (!foregroundAppBlacklisted && !pkg.isEmpty() && drv.isNativeAssistantPackage(pkg, cfg)) {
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
                    handler.removeCallbacks(ctsVerifyRetryRunnable);
                }
            } else if (ctsSessionActive && (nowCtsTrack - lastCtsSessionLaunchMs) >= 350L
                    && !isReturnGuardOverlayPackage(pkg)) {
                ctsSessionActive = false;
                ctsExitCooldownUntilMs = nowCtsTrack + cfg.ctsExitCooldownMs;
            }
        }

        // PRIORITY #0.5 (FAST WALLET DISMISSAL ON COLOROS / OPLUS): dismisses NfcConsumeActivity at frame 0!
        if (walletCtsEnabledCache && !foregroundAppBlacklisted && caps.supportsColorOsFastWalletDismiss
                && !pkg.isEmpty() && drv.isNativeWalletPackage(pkg, cfg)) {
            EventClassification c = drv.classifyEvent(pkg, cls, evType, false, cfg);
            if (dispatchClassifiedFastEvent(c, evType)) {
                return;
            }
        }

        // Track foreground application context for Camera-safe touch, Settings exit, Return-to-App guard & Blacklist
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()) {
            long nowWin = SystemClock.elapsedRealtime();
            if (PowerButtonCycleHelper.isSystemPowerDialogPackage(pkg)
                    && PowerButtonCycleHelper.isPowerDialogTitleOrClass(cls, cfg.hardwareKeyGuardHints)) {
                powerDialogLikelyOpen = true;
                lastPowerDialogSeenMs = nowWin;
                Log.i(TAG, "power_dialog -> seen " + pkg + "/" + cls);
            } else if (powerDialogLikelyOpen
                    && !PowerButtonCycleHelper.isSystemPowerDialogPackage(pkg)
                    && !PowerButtonCycleHelper.isTransientSystemOverlayPackage(pkg)
                    && !drv.isSystemOrOverlayPackage(pkg, cfg)
                    && !isNonReturnableSystemPackage(pkg)
                    && !isOwnNonActivityEvent(pkg, cls)
                    && (nowWin - lastPowerDialogShownMs) >= 220L
                    && !isPowerDialogWindowVisibleNow(nowWin, cfg, false)) {
                powerDialogLikelyOpen = false;
                lastPowerDialogDismissedMs = nowWin;
                Log.i(TAG, "power_dialog -> dismissed by " + pkg);
            }
            if (isLauncherOrRecentsPackage(pkg)) {
                if (!isCurrentlyOnLauncher) {
                    isCurrentlyOnLauncher = true;
                    launcherBecameVisibleMs = nowWin;
                }
                if (bottomPillController != null) {
                    bottomPillController.setAppExcluded(false);
                }
            } else if (!isNonReturnableSystemPackage(pkg) && !isReturnGuardOverlayPackage(pkg)
                    && !isOwnNonActivityEvent(pkg, cls)) {
                lastNonLauncherAppPkg = pkg;
                lastNonLauncherAppTimeMs = nowWin;
                isCurrentlyOnLauncher = false;
                launcherBecameVisibleMs = 0L;
                if (bottomPillController != null) {
                    bottomPillController.setAppExcluded(isBottomPillPackageExcluded(this, pkg));
                }
            }
            handleBottomPillCtsWindowChange(pkg, evType);
            if (!drv.isSystemOrOverlayPackage(pkg, cfg)) {
                lastForegroundAppPkg = pkg;
                if (copilotSettingsActive || copilotSettingsIgnoreUntilMs != 0L) {
                    copilotSettingsActive = false;
                    copilotSettingsIgnoreUntilMs = 0L;
                }
                if (drv.isCameraPackage(pkg)) {
                    lastCameraVisibleTimeMs = nowWin;
                }
                boolean nowBlacklisted = isPackageExcluded(this, pkg);
                if (nowBlacklisted != foregroundAppBlacklisted) {
                    foregroundAppBlacklisted = nowBlacklisted;
                    applyDynamicAccessibilityProfile(masterEnabledCache, foregroundAppBlacklisted);
                    applyTriggerConfigsInternal();
                }
            }
            ensureTriggersAliveWhileUnlocked();
        } else if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                && (!bottomPillOriginAppPkg.isEmpty() || !bottomPillPostRestorePkg.isEmpty())) {
            handleBottomPillCtsWindowChange(pkg, evType);
        }

        if (bottomPillEnabledCache && (bottomPillImeHideCache || bottomPillLandscapeHideCache)
                && (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED || evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) {
            scheduleBottomPillContextSync(false);
        }

        if (foregroundAppBlacklisted) {
            return;
        }

        // Monitor Google FloatyActivity during active voice session for auto-TTS playback (throttled)
        if (GSA_PKG.equals(pkg) && voiceSessionStartTime != 0L) {
            long nowEv = SystemClock.elapsedRealtime();
            long elapsed = nowEv - voiceSessionStartTime;
            if (lastFloatyAppearMs == 0L) {
                lastFloatyAppearMs = Math.max(1L, elapsed);
            }
            if (lastGeminiOpenTime != 0L && (nowEv - lastGeminiOpenTime) >= 120L
                    && nowEv >= occludedSweepCooldownUntilMs) {
                geminiFloatySeenSinceLastLaunch = true;
            }
            if (elapsed <= 35000L && (nowEv - lastEventCheckTime) >= 300L) {
                lastEventCheckTime = nowEv;
                checkVoiceSessionProgress(elapsed);
            }
        }

        // Unified OEM driver classification for Wallet (2x Power), Screen Touch (VTouch / Breeno Touch), & Side-Key Guard
        if (!pkg.isEmpty() && (drv.isNativeWalletPackage(pkg, cfg) || drv.isScreenTouchPackage(pkg, cfg))) {
            boolean camActive = drv.isScreenTouchPackage(pkg, cfg) && isCameraContextActive();
            EventClassification c = drv.classifyEvent(pkg, cls, evType, camActive, cfg);
            if (c.kind == EventClassification.Kind.WALLET_SETTINGS || c.kind == EventClassification.Kind.WALLET_OVERLAY) {
                if (walletCtsEnabledCache && dispatchClassifiedFastEvent(c, evType)) {
                    return;
                }
            } else if (c.kind == EventClassification.Kind.SCREEN_TOUCH_OVERLAY && vtouchCtsEnabledCache) {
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
            long nowScan = SystemClock.elapsedRealtime();
            if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
                    && pendingCtsMatcher == null
                    && (nowScan - lastEmptyWindowScanMs) < 25L) {
                if (!deferredEmptyWindowScanScheduled) {
                    deferredEmptyWindowScanScheduled = true;
                    handler.postDelayed(deferredEmptyWindowScanRunnable, 30L);
                }
                return;
            }
            lastEmptyWindowScanMs = nowScan;
            performEmptyWindowOverlayScan(evType, cls, nowScan);
        }
    }

    /** Routes a driver-classified OEM event without leaking brand logic into GeminiPowerService. */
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
                if (PowerButtonCycleHelper.shouldLatchCopilotSettings(isContent, copilotSettingsActive, c.cls)) {
                    copilotSettingsActive = true;
                    copilotSettingsIgnoreUntilMs = now + (isContent ? 6000L : 8000L);
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings]";
                    Log.i(TAG, "asst_ignore settings ev=" + eventTypeTag(evType) + " cls=" + c.cls);
                } else {
                    lastAssistantIgnoredEvent = c.pkg + "/" + c.cls + " [settings_widget_content]";
                }
                return true;
            }
            case NATIVE_ASSISTANT_OVERLAY: {
                boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                if (PowerButtonCycleHelper.shouldAutoExpireCopilotSettings(
                        copilotSettingsActive, now, copilotSettingsIgnoreUntilMs,
                        isState, isActiveWindowNativeAssistant())) {
                    Log.i(TAG, "copilot_settings -> auto_expired ev=" + eventTypeTag(evType));
                    copilotSettingsActive = false;
                    copilotSettingsIgnoreUntilMs = 0L;
                }
                if (!copilotSettingsActive && now >= copilotSettingsIgnoreUntilMs) {
                    triggerGeminiFromNativeAssistant(c.pkg, c.cls, evType);
                }
                return true;
            }
            case WALLET_SETTINGS:
                walletSettingsIgnoreUntilMs = now + 5000L;
                if (pendingCtsMatcher != null && drv.isNativeWalletPackage(pendingCtsMatcher, cfg)) {
                    pendingCtsMatcher = null;
                    handler.removeCallbacks(ctsDismissWatcherRunnable);
                }
                return true;
            case WALLET_OVERLAY:
                if (now < ctsExitCooldownUntilMs) {
                    if (drv.getCapabilities(cfg).supportsColorOsFastWalletDismiss
                            && (now - lastCtsResidualWalletDismissMs) >= 260L && !isGoogleFloatyVisible()) {
                        lastCtsResidualWalletDismissMs = now;
                        performGlobalAction(GLOBAL_ACTION_BACK);
                    }
                    return true;
                }
                if (now >= walletSettingsIgnoreUntilMs) {
                    handleOverlayForCircleToSearch(c.matcher, c.pkg, c.cls);
                }
                return true;
            case SCREEN_TOUCH_OVERLAY:
                if (vtouchCtsEnabledCache || bottomPillEnabledCache) {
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
            if (!masterEnabledCache || foregroundAppBlacklisted) {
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
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active != null) {
                CharSequence rootPkgCs = active.getPackageName();
                String rootPkg = rootPkgCs != null ? rootPkgCs.toString() : "";
                active.recycle();
                if (!rootPkg.isEmpty()) {
                    EventClassification c = drv.classifyEvent(rootPkg, cls, evType, false, cfg);
                    if (c.kind == EventClassification.Kind.NATIVE_ASSISTANT_OVERLAY) {
                        boolean isState = (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                        if (PowerButtonCycleHelper.shouldAutoExpireCopilotSettings(
                                copilotSettingsActive, nowScan, copilotSettingsIgnoreUntilMs, isState, true)) {
                            copilotSettingsActive = false;
                            copilotSettingsIgnoreUntilMs = 0L;
                        }
                        if (!copilotSettingsActive && nowScan >= copilotSettingsIgnoreUntilMs) {
                            triggerGeminiFromNativeAssistant(rootPkg, cls.isEmpty() ? "active_root" : cls, evType);
                            return;
                        }
                    }
                    if (c.kind == EventClassification.Kind.WALLET_OVERLAY
                            && walletCtsEnabledCache && nowScan >= walletSettingsIgnoreUntilMs) {
                        handleOverlayForCircleToSearch(c.matcher, rootPkg, cls);
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // Single-pass getWindows() scan: checks floating Native Assistant overlays FIRST, then Wallet overlays!
        scanVisibleOverlaysSinglePass(evType, cls, nowScan);
    }

    private static String eventTypeTag(int evType) {
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return "STATE";
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return "CONTENT";
        if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) return "WINDOWS";
        return String.valueOf(evType);
    }

    private long lastBottomPillHijackDismissMs = 0L;

    private final Runnable bottomPillHijackLaunchRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache || foregroundAppBlacklisted || !bottomPillEnabledCache) {
                return;
            }
            if (isActiveWindowNativeAssistant()) {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
            int act = getPrefInt(GeminiPowerService.this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS);
            if (act == ACTION_CTS || act == ACTION_GEMINI
                    || act == ACTION_SCREEN_TRANSLATE || act == ACTION_ASK_GEMINI_SCREEN) {
                armBottomPillReturnGuard();
            }
            executeConfiguredTriggerAction(GeminiPowerService.this, act, "bottom_pill_overlay");
        }
    };

    private final Runnable occludedSweepPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache || occludedAssistantSweepUntilMs == 0L) {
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
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_sweep_poll -> BACK #" + occludedAssistantSweepCount
                            + " dt=" + (now - occludedSweepPollStartMs) + "ms");
                }
                handler.postDelayed(this, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_MS);
                return;
            }
            if (occludedSweepSawAssistant && !isAnyNativeAssistantWindowVisible(false)) {
                // Assistant already revealed & dismissed cleanly -> stop high-frequency polling
                return;
            }
            handler.postDelayed(this, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_MS);
        }
    };

    private String getActiveSystemPowerDialogPackageNow(long now, EffectiveDriverConfig cfg) {
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean fallbackAllowed = powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < PowerButtonCycleHelper.POWER_DIALOG_STALE_MS
                && !isKeyguardLockedNow();
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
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
                                && PowerButtonCycleHelper.isSystemPowerDialogPackage(wPkg)) {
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
        if (audioManager != null) {
            try {
                if (audioManager.getMode() != AudioManager.MODE_NORMAL) {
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
        if (newMicSessionId < 0 || isKeyguardLockedNow()) {
            return;
        }
        String activePowerPkg = getActiveSystemPowerDialogPackageNow(now, cfg);
        if (!PowerButtonCycleHelper.isBackImmunePowerDialogPackage(activePowerPkg)) {
            return;
        }
        powerDialogBaselineRecSessions.add(newMicSessionId);
        Log.i(TAG, "power_hold -> early_audio_wakeup_over_power sid=" + newMicSessionId
                + " sinceShow=" + sinceShow + "ms dlgPkg=" + activePowerPkg);
        launchGeminiOverBackImmunePowerDialog(now, "AUDIO_MIC", "com.vivo.ai.copilot", "audio_mic_" + newMicSessionId);
    }

    private void launchGeminiOverBackImmunePowerDialog(long now, String evTag, String pkg, String cls) {
        handler.removeCallbacks(pendingPowerDialogRunnable);
        handler.removeCallbacks(pendingGeminiLaunchRunnable);
        handler.removeCallbacks(occludedSweepPollRunnable);

        lastAssistantEvent = pkg + "/" + cls + " [" + evTag + "]";
        lastTriggerTime = now;
        lastGeminiOpenTime = now;
        geminiFloatySeenSinceLastLaunch = false;
        assistantTriggerCount++;
        powerDialogLikelyOpen = false;
        powerDialogShownSinceLastTrigger = false;
        pendingAssistantLaunchActive = false;
        pendingAssistantOccluded = false;
        pendingGeminiLaunchRetry = false;

        occludedAssistantSweepUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_WINDOW_MS;
        occludedAssistantSweepCount = 0;
        occludedAssistantLastSweepMs = 0L;
        occludedSweepCooldownUntilMs = now + PowerButtonCycleHelper.OCCLUDED_SWEEP_TEARDOWN_COOLDOWN_MS;
        occludedSweepPollStartMs = now;
        occludedSweepSawAssistant = false;
        lastPowerCyclePath = "gemini_instant_over_power(" + evTag + ")";

        Runnable statusCb = statusListener;
        if (statusCb != null) {
            handler.post(statusCb);
        }

        // Launch Gemini immediately: VIS showSession broadcasts CLOSE_SYSTEM_DIALOGS in system_server,
        // dismissing VivoShutdownActionDialog in ~95-120 ms (whereas GLOBAL_ACTION_BACK is ignored!).
        // High-frequency 12 ms sweep + event-driven sweep kills the revealed Copilot overlay in <=12 ms.
        long t0 = SystemClock.elapsedRealtime();
        int powerAct = getPrefInt(GeminiPowerService.this, PREF_POWER_HOLD_ACTION, ACTION_GEMINI);
        if (powerAct == ACTION_GEMINI) {
            TriggerActivity.launchGeminiOverlay(GeminiPowerService.this);
        } else {
            executeConfiguredTriggerAction(GeminiPowerService.this, powerAct, "power_hold");
        }
        lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
        Log.i(TAG, "power_hold -> " + lastPowerCyclePath + " invokeMs=" + lastGeminiInvokeMs
                + " active=" + describeActiveWindowForLog());
        handler.postDelayed(occludedSweepPollRunnable, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_INITIAL_MS);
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
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_event -> BACK #" + pendingAssistantOverlayBacks
                            + " ev=" + eventTypeTag(evType) + " pkg=" + pkg);
                    handler.removeCallbacks(pendingGeminiLaunchRunnable);
                    handler.postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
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
                performGlobalAction(GLOBAL_ACTION_BACK);
                Log.i(TAG, "asst_occluded_sweep -> BACK #" + occludedAssistantSweepCount
                        + " ev=" + eventTypeTag(evType) + " pkg=" + pkg);
                return;
            }
        }
        if (occludedSweepCooldownUntilMs != 0L && now < occludedSweepCooldownUntilMs) {
            return;
        }

        // 0c. BottomPill vs OriginOS native nav-bar long-press conflict guard (KAI-E56E-FA76 fix):
        //     Never allow system_navigation_wake_up_switch -> com.vivo.ai.copilot while using BottomPill
        //     to hijack a CTS press into Gemini or the Reboot Menu!
        if (bottomPillEnabledCache && PowerButtonCycleHelper.isBottomPillAssistantConflict(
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
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
            boolean needsPillLaunch = lastBottomPillTriggerMs == 0L
                    || (now - lastBottomPillTriggerMs) >= PowerButtonCycleHelper.BOTTOM_PILL_DEDUP_LAUNCH_MS;
            Log.i(TAG, "asst_hijack_blocked_by_bottom_pill ev=" + eventTypeTag(evType)
                    + " activeAsst=" + activeIsAsstNow + " launchPill=" + needsPillLaunch);
            if (needsPillLaunch) {
                if (bottomPillController != null) {
                    bottomPillController.cancelPendingHoldTrigger();
                }
                lastBottomPillTriggerMs = now;
                bottomPillTriggerCount++;
                handler.removeCallbacks(bottomPillHijackLaunchRunnable);
                handler.postDelayed(bottomPillHijackLaunchRunnable, activeIsAsstNow ? 45L : 10L);
            }
            return;
        }

        // 1. Debounce duplicate window events emitted during the same physical hold
        //    (Zero-IPC fast path unless post-Power-Menu or fast ~1.0s 2nd hold after FloatyActivity rendered)
        long sinceLastTrigger = now - lastTriggerTime;
        long effDebounce = cfg.assistantDebounceMs;
        if (sinceLastTrigger < cfg.assistantDebounceMs) {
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
                    cfg.assistantDebounceMs,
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

        // 2. Second deliberate hold -> System Power Dialog (Shutdown / Reboot)
        long sinceLastGemini = now - lastGeminiOpenTime;
        boolean secondHoldWindow = isPrefEnabled(this, PREF_DOUBLE_POWER_MENU, true)
                && lastGeminiOpenTime != 0L
                && sinceLastGemini >= effDebounce
                && (sinceLastGemini <= 3200L || (sinceLastGemini <= 5000L && isGoogleFloatyVisible()));

        if (secondHoldWindow && (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || cls.isEmpty())
                && !isMatchingOverlayVisible(pkg)) {
            lastAssistantIgnoredEvent = pkg + "/" + cls + " [stale_2nd_teardown]";
            return;
        }

        // 2b. Fast OriginOS 7 back-immune Power Dialog path (com.vivo.systemuiplugin/VivoShutdownActionDialog):
        //     Saves ~850 ms of dead polling where GLOBAL_ACTION_BACK is ignored!
        if (!secondHoldWindow) {
            boolean activeIsAsstProbe = isActiveWindowNativeAssistant();
            if (!activeIsAsstProbe) {
                String activePowerPkg = getActiveSystemPowerDialogPackageNow(now, cfg);
                if (PowerButtonCycleHelper.isBackImmunePowerDialogPackage(activePowerPkg)) {
                    launchGeminiOverBackImmunePowerDialog(now, eventTypeTag(evType), pkg, cls);
                    return;
                }
            }
        }

        lastAssistantEvent = pkg + "/" + cls + " [" + eventTypeTag(evType) + "]";
        lastTriggerTime = now;
        assistantTriggerCount++;
        Runnable statusCb = statusListener;
        if (statusCb != null) {
            handler.post(statusCb);
        }

        if (secondHoldWindow) {
            lastGeminiOpenTime = 0L;
            geminiFloatySeenSinceLastLaunch = false;
            voiceSessionStartTime = 0L;
            floatyVisibleSinceTime = 0L;
            pendingAssistantLaunchActive = false;
            pendingAssistantOccluded = false;
            occludedAssistantSweepUntilMs = 0L;
            occludedAssistantSweepCount = 0;
            occludedAssistantLastSweepMs = 0L;
            occludedSweepCooldownUntilMs = 0L;
            pendingPowerDialogRetry = false;
            lastPowerCyclePath = "2nd_power_dialog";
            handler.removeCallbacks(pendingGeminiLaunchRunnable);
            handler.removeCallbacks(pendingPowerDialogRunnable);
            handler.removeCallbacks(occludedSweepPollRunnable);
            handler.removeCallbacks(micActivationRunnable);
            handler.removeCallbacks(sessionWatcherRunnable);

            Log.i(TAG, "power_hold -> 2nd_power_dialog sinceGemini=" + sinceLastGemini
                    + "ms ev=" + eventTypeTag(evType) + " pkg=" + pkg);
            performGlobalAction(GLOBAL_ACTION_BACK);
            handler.postDelayed(pendingPowerDialogRunnable, 60L);
            return;
        }

        // 3. First / Third hold: dismiss native assistant (and occluding Power Dialog if still open!),
        //    then invoke Gemini cleanly on top without leaving Jovi behind to steal focus or reopen Power Menu.
        handler.removeCallbacks(pendingPowerDialogRunnable);
        handler.removeCallbacks(pendingGeminiLaunchRunnable);
        handler.removeCallbacks(occludedSweepPollRunnable);
        occludedAssistantSweepUntilMs = 0L;
        occludedAssistantSweepCount = 0;
        occludedAssistantLastSweepMs = 0L;
        occludedSweepCooldownUntilMs = 0L;
        powerDialogShownSinceLastTrigger = false;
        geminiFloatySeenSinceLastLaunch = false;

        boolean activeIsAsst = isActiveWindowNativeAssistant();
        boolean powerDlgVisible = !activeIsAsst && isPowerDialogWindowVisibleNow(now, cfg, true);
        long lastPowerRef = Math.max(lastPowerDialogShownMs, lastPowerDialogSeenMs);
        boolean recentUnclosedPowerDlg = !activeIsAsst
                && powerDialogLikelyOpen
                && lastPowerRef != 0L
                && (now - lastPowerRef) < 15_000L;
        boolean occluded = !activeIsAsst && (powerDlgVisible || recentUnclosedPowerDlg);

        lastGeminiOpenTime = now;
        VoiceAssistInvoker.thawGoogleAssistant(this);

        if (occluded) {
            pendingAssistantLaunchActive = true;
            pendingAssistantOccluded = true;
            pendingAssistantSawAssistantFocused = false;
            pendingAssistantStartMs = now;
            pendingAssistantPowerDialogGoneMs = powerDlgVisible ? 0L : now;
            pendingAssistantOverlayBacks = 0;
            if (powerDlgVisible) {
                pendingAssistantPowerBacks = 1;
                pendingAssistantLastBackMs = now;
                performGlobalAction(GLOBAL_ACTION_BACK);
            } else {
                pendingAssistantPowerBacks = 0;
                pendingAssistantLastBackMs = 0L;
            }
            lastPowerCyclePath = powerDlgVisible ? "gemini_through_power_dialog" : "gemini_post_power_wait";
            Log.i(TAG, "power_hold -> " + lastPowerCyclePath + " ev=" + eventTypeTag(evType)
                    + " pkg=" + pkg + " pBacks=" + pendingAssistantPowerBacks
                    + " active=" + describeActiveWindowForLog());
            handler.postDelayed(pendingGeminiLaunchRunnable, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
            return;
        }

        powerDialogLikelyOpen = false;
        pendingAssistantLaunchActive = true;
        pendingAssistantOccluded = false;
        pendingGeminiLaunchRetry = false;
        lastPowerCyclePath = "gemini_direct";
        Log.i(TAG, "power_hold -> gemini_direct ev=" + eventTypeTag(evType) + " pkg=" + pkg + " cls=" + cls);
        performGlobalAction(GLOBAL_ACTION_BACK);
        long settleMs = driver().getNativeAssistantSettleMs(cfg);
        handler.postDelayed(pendingGeminiLaunchRunnable, settleMs);
    }

    private boolean pendingGeminiLaunchRetry = false;

    private final Runnable pendingPowerDialogRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache) {
                return;
            }
            if (!pendingPowerDialogRetry && isActiveWindowNativeAssistant()) {
                pendingPowerDialogRetry = true;
                Log.i(TAG, "power_dialog -> retry_back_assistant");
                performGlobalAction(GLOBAL_ACTION_BACK);
                handler.postDelayed(this, 45L);
                return;
            }
            pendingPowerDialogRetry = false;
            showSystemPowerDialog();
        }
    };

    private boolean isActiveWindowNativeAssistant() {
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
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
            List<AccessibilityWindowInfo> windows = getWindows();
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
                && !isKeyguardLockedNow();
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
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
                                if (p != null && PowerButtonCycleHelper.isSystemPowerDialogPackage(p.toString())) {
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
                AccessibilityNodeInfo active = getRootInActiveWindow();
                if (active != null) {
                    CharSequence p = active.getPackageName();
                    active.recycle();
                    return p != null && PowerButtonCycleHelper.isSystemPowerDialogPackage(p.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private String describeActiveWindowForLog() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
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
                        if (pkg.isEmpty() || PowerButtonCycleHelper.isSystemPowerDialogPackage(pkg)) {
                            CharSequence t = w.getTitle();
                            title = t != null ? t.toString() : "";
                            if (title.length() > 36) title = title.substring(0, 36);
                        }
                        return (pkg.isEmpty() ? "empty" : pkg) + "[t=" + w.getType()
                                + ",title=" + title + ",locked=" + isKeyguardLockedNow() + "]";
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "none[locked=" + isKeyguardLockedNow() + "]";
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
                && !isKeyguardLockedNow();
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
                        if (p != null && PowerButtonCycleHelper.isSystemPowerDialogPackage(p.toString())) {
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
            if (!masterEnabledCache) {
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
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_poll -> BACK_ASST #" + pendingAssistantOverlayBacks
                            + " elapsed=" + elapsed + "ms");
                    handler.postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.SEND_BACK_POWER_DIALOG) {
                    pendingAssistantPowerBacks++;
                    pendingAssistantLastBackMs = now;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    Log.i(TAG, "asst_occluded_poll -> BACK_POWER #" + pendingAssistantPowerBacks
                            + " elapsed=" + elapsed + "ms");
                    handler.postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
                    return;
                }
                if (act == PowerButtonCycleHelper.OccludedPollAction.WAIT) {
                    handler.postDelayed(this, PowerButtonCycleHelper.OCCLUDED_POLL_MS);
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
                    handler.removeCallbacks(occludedSweepPollRunnable);
                    handler.postDelayed(occludedSweepPollRunnable, PowerButtonCycleHelper.OCCLUDED_SWEEP_POLL_INITIAL_MS);
                }
                lastPowerCyclePath = "gemini_after_power_dialog(p=" + pendingAssistantPowerBacks
                        + ",a=" + pendingAssistantOverlayBacks + "," + elapsed + "ms)";
                Log.i(TAG, "power_hold -> " + lastPowerCyclePath
                        + " sawAsst=" + pendingAssistantSawAssistantFocused
                        + " anyAsst=" + anyAsstVisible);
            } else {
                if (!pendingGeminiLaunchRetry && isActiveWindowNativeAssistant()) {
                    pendingGeminiLaunchRetry = true;
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    handler.postDelayed(this, 35L);
                    return;
                }
                pendingGeminiLaunchRetry = false;
                pendingAssistantLaunchActive = false;
            }
            long t0 = SystemClock.elapsedRealtime();
            int powerAct = getPrefInt(GeminiPowerService.this, PREF_POWER_HOLD_ACTION, ACTION_GEMINI);
            if (powerAct == ACTION_GEMINI) {
                TriggerActivity.launchGeminiOverlay(GeminiPowerService.this);
            } else {
                executeConfiguredTriggerAction(GeminiPowerService.this, powerAct, "power_hold");
            }
            lastGeminiInvokeMs = Math.max(1L, SystemClock.elapsedRealtime() - t0);
            Log.i(TAG, "power_hold -> gemini_launched invokeMs=" + lastGeminiInvokeMs
                    + " path=" + lastPowerCyclePath);
        }
    };

    private final Runnable ctsDismissWatcherRunnable = new Runnable() {
        @Override
        public void run() {
            String matcher = pendingCtsMatcher;
            if (matcher == null) {
                return;
            }
            OemInterceptionDriver drv = driver();
            EffectiveDriverConfig cfg = profile();
            long now = SystemClock.elapsedRealtime();
            long totalElapsed = now - pendingCtsStartTime;
            boolean isWallet = drv.isNativeWalletPackage(matcher, cfg);
            int configuredWalletAct = getPrefInt(GeminiPowerService.this, PREF_WALLET_ACTION, ACTION_CTS);
            int speed = getPrefInt(GeminiPowerService.this, PREF_WALLET_CTS_SPEED, WALLET_SPEED_RELIABLE);
            WalletDismissPolicy policy = drv.getWalletDismissPolicy(speed, !isWallet || configuredWalletAct == ACTION_CTS, cfg);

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
                    OnlineLogManager.recordError(GeminiPowerService.this, "cts", "dismiss_timeout:b=" + pendingCtsBackCount);
                    pendingCtsMatcher = null;
                    Runnable cb = statusListener;
                    if (cb != null) handler.post(cb);
                    return;
                }
                long sinceFirstSeen = now - pendingCtsFirstSeenTime;
                boolean activeFocused = isActiveWindowMatching(matcher);
                long firstBackDelayMs = isWallet ? (activeFocused ? 0L : policy.firstBackDelayMs) : 20L;
                long backRetryGapMs = isWallet ? policy.backRetryGapMs : 180L;
                int maxBacks = isWallet ? policy.maxBacks : 2;
                boolean allowUnfocused = isWallet && policy.allowRetryWithoutActiveFocus;

                if (pendingCtsBackCount == 0 && (activeFocused || allowUnfocused || sinceFirstSeen >= firstBackDelayMs)) {
                    if (!isGoogleFloatyVisible()) {
                        performGlobalAction(GLOBAL_ACTION_BACK);
                        pendingCtsBackCount = 1;
                        lastCtsBackTime = now;
                    }
                } else if (pendingCtsBackCount > 0 && pendingCtsBackCount < maxBacks
                        && (activeFocused || allowUnfocused)
                        && !isGoogleFloatyVisible()
                        && (now - lastCtsBackTime >= backRetryGapMs)) {
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    pendingCtsBackCount++;
                    lastCtsBackTime = now;
                }
                handler.postDelayed(this, pollMs);
                return;
            }

            long coldStartWaitMs = isWallet
                    ? (pendingCtsBackCount > 0 ? policy.coldStartAfterBackWaitMs : policy.coldStartWaitMs)
                    : 200L;
            if (!pendingCtsSawOverlay && totalElapsed < coldStartWaitMs) {
                handler.postDelayed(this, pollMs);
                return;
            }

            if (pendingCtsGoneTime == 0L) {
                pendingCtsGoneTime = now;
                handler.postDelayed(this, pollMs);
                return;
            }

            long settleDelayMs = isWallet
                    ? (policy.settleDelayMs + (pendingCtsBackCount >= 2 ? policy.extraMultiBackSettleMs : 0L))
                    : 150L;

            if (now - pendingCtsGoneTime < settleDelayMs) {
                handler.postDelayed(this, pollMs);
                return;
            }

            lastCtsTriggerTime = now;
            lastCtsDismissMs = totalElapsed;
            lastCtsBackCount = pendingCtsBackCount;
            lastCtsStatus = pendingCtsSawOverlay ? "cts_launched_after_dismiss" : "cts_launched_direct";
            String srcTag = drv.isScreenTouchPackage(matcher, cfg) ? "vtouch" : "power_wallet";
            pendingCtsMatcher = null;

            if ("power_wallet".equals(srcTag)) {
                if (configuredWalletAct == ACTION_CTS) {
                    triggerCircleToSearchUnified(GeminiPowerService.this, srcTag);
                } else {
                    lastCtsStatus = "action_" + configuredWalletAct + "_ok";
                    executeConfiguredTriggerAction(GeminiPowerService.this, configuredWalletAct, srcTag);
                }
            } else {
                triggerCircleToSearchUnified(GeminiPowerService.this, srcTag);
            }
            Runnable cb = statusListener;
            if (cb != null) handler.post(cb);
        }
    };

    /**
     * Single-pass getWindows() scan catching floating Native Assistant overlays (Priority #1)
     * AND Wallet overlays (Priority #2) strictly using the active OEM driver's package set!
     */
    private void scanVisibleOverlaysSinglePass(int evType, String cls, long nowScan) {
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        String foundWallet = null;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) {
                return;
            }
            if (PowerButtonCycleHelper.shouldAutoExpireCopilotSettings(
                    copilotSettingsActive, nowScan, copilotSettingsIgnoreUntilMs,
                    evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                    isActiveWindowNativeAssistant())) {
                copilotSettingsActive = false;
                copilotSettingsIgnoreUntilMs = 0L;
            }
            boolean canCatchAsst = !copilotSettingsActive && nowScan >= copilotSettingsIgnoreUntilMs
                    && !cfg.killSwitchAssistantIntercept;
            boolean canCatchWallet = walletCtsEnabledCache && nowScan >= walletSettingsIgnoreUntilMs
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
                        triggerGeminiFromNativeAssistant(
                                wPkg,
                                (visible ? "win_overlay_" : "win_occluded_") + bw + "x" + bh,
                                evType);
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
            if (drv.getCapabilities(cfg).supportsColorOsFastWalletDismiss && drv.isNativeWalletPackage(pkg, cfg)
                    && (now - lastCtsResidualWalletDismissMs) >= 260L && !isGoogleFloatyVisible()) {
                lastCtsResidualWalletDismissMs = now;
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
            return;
        }
        if (ctsSessionActive && (now - lastCtsSessionLaunchMs) < 12000L && isGoogleFloatyVisible()) {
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

        VoiceAssistInvoker.thawGoogleAssistant(this);

        boolean isWallet = drv.isNativeWalletPackage(matcher, cfg);
        int configuredAct = getPrefInt(this, PREF_WALLET_ACTION, ACTION_CTS);
        int speed = getPrefInt(this, PREF_WALLET_CTS_SPEED, WALLET_SPEED_RELIABLE);
        WalletDismissPolicy policy = drv.getWalletDismissPolicy(speed, !isWallet || configuredAct == ACTION_CTS, cfg);

        if (isWallet && policy.frame0Back && !isGoogleFloatyVisible()) {
            boolean seenNow = isMatchingOverlayVisible(matcher);
            if (seenNow || (cls != null && cls.toLowerCase(Locale.ROOT).contains("activity"))) {
                pendingCtsSawOverlay = true;
                pendingCtsFirstSeenTime = now;
            }
            performGlobalAction(GLOBAL_ACTION_BACK);
            pendingCtsBackCount = 1;
            lastCtsBackTime = now;
        } else if (isMatchingOverlayVisible(matcher)) {
            pendingCtsSawOverlay = true;
            pendingCtsFirstSeenTime = now;
            if (isActiveWindowMatching(matcher) && !isGoogleFloatyVisible()) {
                performGlobalAction(GLOBAL_ACTION_BACK);
                pendingCtsBackCount = 1;
                lastCtsBackTime = now;
            }
        }
        handler.removeCallbacks(ctsVerifyRetryRunnable);
        handler.removeCallbacks(ctsDismissWatcherRunnable);
        handler.postDelayed(ctsDismissWatcherRunnable, isWallet ? policy.pollMs : 18L);
    }

    private boolean isActiveWindowMatching(String pkgPrefix) {
        if (pkgPrefix == null || pkgPrefix.isEmpty()) {
            return false;
        }
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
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

    private boolean isLauncherOrRecentsPackage(String pkg) {
        OemInterceptionDriver drv = driver();
        return drv.isLauncherPackage(pkg) || drv.isRecentsPackage(pkg);
    }

    private boolean isOwnNonActivityEvent(String pkg, String cls) {
        if (!getPackageName().equals(pkg)) {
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

    private void seedInitialForegroundApp() {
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
     * push com.bbk.launcher2/.Launcher to RESUMED behind the active app!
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
        // If Launcher just became visible <900ms ago (e.g. QuickStep startExistingRecents raced
        // ahead of ACTION_DOWN or on a rapid second touch), preserve the real underlying app!
        if (isLauncherOrRecentsPackage(topApp)
                && !lastNonLauncherAppPkg.isEmpty()
                && launcherBecameVisibleMs > 0L
                && (now - launcherBecameVisibleMs) < 900L) {
            pendingTouchDownAppPkg = lastNonLauncherAppPkg;
            pendingTouchDownTimeMs = now;
            return;
        }
        // User genuinely was sitting on the Home screen / App Drawer before touching the pill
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
            handler.removeCallbacks(bottomPillGuardPollRunnable);
            handler.postDelayed(bottomPillGuardPollRunnable, 220L);
        } else {
            clearBottomPillReturnGuard();
        }
        if (bottomPillController != null) {
            bottomPillController.setTemporarilySuppressed(true);
            handler.removeCallbacks(unsuppressBottomPillRunnable);
            handler.postDelayed(unsuppressBottomPillRunnable, 1800L);
        }
    }

    private void clearBottomPillReturnGuard() {
        handler.removeCallbacks(bottomPillGuardPollRunnable);
        bottomPillOriginAppPkg = "";
        bottomPillCtsLaunchMs = 0L;
        bottomPillSawGoogleCts = false;
    }

    private void clearPostRestoreShield() {
        handler.removeCallbacks(bottomPillPostRestoreShieldRunnable);
        bottomPillPostRestorePkg = "";
        bottomPillPostRestoreUntilMs = 0L;
        bottomPillPostRestoreRetries = 0;
    }

    private final Runnable bottomPillPostRestoreShieldRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillPostRestorePkg.isEmpty()) {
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
                bringAppTaskToFront(bottomPillPostRestorePkg);
            }
            handler.postDelayed(this, 160L);
        }
    };

    private final Runnable unsuppressBottomPillRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillController != null) {
                String top = getTopAppWindowPackageSafe();
                if (!isReturnGuardOverlayPackage(top) && !isGoogleFloatyVisible()) {
                    bottomPillController.setTemporarilySuppressed(false);
                } else {
                    handler.postDelayed(this, 800L);
                }
            }
        }
    };

    /**
     * Lightweight fallback watcher while CTS is open: even if OriginOS suppresses
     * TYPE_WINDOW_STATE_CHANGED when LensientActivity closes onto an already-resumed
     * Launcher (startExistingRecents), this catches Launcher focus within <=180ms
     * and brings the user's real app task straight back to front.
     */
    private final Runnable bottomPillGuardPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillOriginAppPkg.isEmpty()) {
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
                if (bottomPillController != null) {
                    bottomPillController.setTemporarilySuppressed(true);
                }
            } else if (bottomPillSawGoogleCts && isLauncherOrRecentsPackage(top)) {
                dispatchBottomPillReturnRestore(bottomPillOriginAppPkg);
                return;
            } else if (bottomPillSawGoogleCts
                    && !top.isEmpty()
                    && !isNonReturnableSystemPackage(top)) {
                // Cleanly returned to origin app OR navigated into a new app from CTS
                clearBottomPillReturnGuard();
                return;
            }
            handler.postDelayed(this, 180L);
        }
    };

    private void handleBottomPillCtsWindowChange(String eventPkg, int evType) {
        String topApp = getTopAppWindowPackageSafe();
        boolean isOverlayNow = isReturnGuardOverlayPackage(eventPkg) || isReturnGuardOverlayPackage(topApp);

        if (isOverlayNow) {
            if (bottomPillController != null) {
                bottomPillController.setTemporarilySuppressed(true);
            }
            if (!bottomPillOriginAppPkg.isEmpty()) {
                bottomPillSawGoogleCts = true;
            }
            return;
        }

        // Any non-overlay app/launcher became active: re-enable bottom pill overlay cleanly
        if (bottomPillController != null
                && !topApp.isEmpty()
                && !isNonReturnableSystemPackage(topApp)) {
            handler.removeCallbacks(unsuppressBottomPillRunnable);
            bottomPillController.setTemporarilySuppressed(false);
        }

        // Wave-2 Post-Restore Shield: defeats OriginOS QuickStep's delayed (~950ms)
        // secondary transition back to Launcher after CTS closes!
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
                bringAppTaskToFront(bottomPillPostRestorePkg);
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
                // User exited CTS and OriginOS QuickStep dropped them onto Launcher ->
                // immediately restore their original app task!
                dispatchBottomPillReturnRestore(bottomPillOriginAppPkg);
            }
            return;
        }

        if (!effectivePkg.isEmpty() && !isNonReturnableSystemPackage(effectivePkg)) {
            // User cleanly returned to their app OR opened another app from CTS search results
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
        // Immediate 0ms restore so user barely notices Launcher underneath
        bringAppTaskToFront(restorePkg);
        // Arm 1.8s Wave-2 Post-Restore Shield to catch OriginOS QuickStep's delayed (~950ms)
        // secondary Launcher push after LensientActivity finishes!
        bottomPillPostRestorePkg = restorePkg;
        bottomPillPostRestoreUntilMs = now + 1800L;
        bottomPillPostRestoreRetries = 0;
        handler.removeCallbacks(bottomPillPostRestoreShieldRunnable);
        handler.postDelayed(bottomPillPostRestoreShieldRunnable, 240L);
    }

    private String getTopAppWindowPackageSafe() {
        String activePkg = getActiveWindowPackageSafe();
        if (!activePkg.isEmpty() && !isNonReturnableSystemPackage(activePkg)) {
            return activePkg;
        }
        String bestPkg = "";
        int bestLayer = Integer.MIN_VALUE;
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) {
                        continue;
                    }
                    AccessibilityNodeInfo root = w.getRoot();
                    if (root == null) {
                        continue;
                    }
                    CharSequence pCs = root.getPackageName();
                    String p = pCs != null ? pCs.toString() : "";
                    root.recycle();
                    if (p.isEmpty() || isNonReturnableSystemPackage(p)) {
                        continue;
                    }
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
            AccessibilityNodeInfo active = getRootInActiveWindow();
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

    private void bringAppTaskToFront(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        try {
            // For our own package, moveToFront() resumes the EXACT task (InfoActivity or AiEraserActivity)
            if (getPackageName().equals(pkg)) {
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    List<ActivityManager.AppTask> tasks = am.getAppTasks();
                    if (tasks != null && !tasks.isEmpty()) {
                        tasks.get(0).moveToFront();
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(launch);
            }
        } catch (Throwable ignored) {
        }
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
                    if (b.width() < 24 || b.height() < 24) {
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

    public static String getBottomPillDiagnosticState() {
        GeminiPowerService svc = instance;
        if (svc == null) {
            return "svc_off";
        }
        return svc.bottomPillController != null ? svc.bottomPillController.getDiagnosticStateCode() : "null";
    }

    public static String getBottomPillMetaSummary(Context context) {
        GeminiPowerService svc = instance;
        boolean ime = isPrefEnabled(context, PREF_BOTTOM_PILL_IME_HIDE, true);
        boolean land = isPrefEnabled(context, PREF_BOTTOM_PILL_LANDSCAPE_HIDE, true);
        int yDp = getPrefInt(context, PREF_BOTTOM_PILL_OFFSET_Y_DP, BottomPillOverlayController.DEFAULT_OFFSET_Y_DP);
        int holdMs = getPrefInt(context, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS);
        int excl = getBottomPillExcludedPackages(context).size();
        StringBuilder sb = new StringBuilder();
        sb.append("ime=").append(ime ? 1 : 0)
                .append(";land=").append(land ? 1 : 0)
                .append(";y=").append(yDp)
                .append(";hold=").append(holdMs)
                .append(";excl=").append(excl);
        if (svc != null) {
            sb.append(";trg=").append(svc.bottomPillTriggerCount)
                    .append(";rst=").append(svc.bottomPillReturnRestoreCount)
                    .append(";sb=").append(svc.bottomPillContextHelper.getObservedStatusBarAppCount());
        }
        return sb.toString();
    }

    public static String getCompactCtsTelemetryCode() {
        GeminiPowerService svc = instance;
        return svc != null && svc.lastCtsStatus != null ? svc.lastCtsStatus : "svc_off";
    }

    public static String getCompactMicTelemetryCode() {
        GeminiPowerService svc = instance;
        if (svc == null) {
            return "svc_off";
        }
        String st = svc.lastPlaybackStatus != null ? svc.lastPlaybackStatus : "idle";
        return st + (svc.micConfirmedActive ? "|mic_ok" : "");
    }

    public static String getCompactAssistantTelemetryCode() {
        GeminiPowerService svc = instance;
        return svc != null && svc.lastAssistantEvent != null ? svc.lastAssistantEvent : "svc_off";
    }

    @Override
    protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(this);
        EffectiveDriverConfig cfg = profile();
        writer.println("KaiAssist " + AppUpdateManager.getCurrentVersionName(this));
        writer.println("activeDriver=" + res.driver.getClass().getSimpleName()
                + " (id=" + res.driver.getDriverId() + ", match=" + res.matchReason + ")");
        writer.println("profileVersion=v" + cfg.profileVersion + " (" + cfg.source + ")");
        writer.println("profileHotReloadCount=" + profileHotReloadCount);
        writer.println("appliedOverrides=" + cfg.formatOverridesSummary());
        writer.println("watchedPackagesCount=" + activeWatchedPackages.size());
        writer.println("profileTimings=micWait:" + cfg.micWaitMs + "ms,lockTimeout:" + cfg.lockscreenTimeoutMs
                + "ms,asstSettle:" + cfg.assistantSettleMs + "ms,killDp:" + cfg.killSwitchDoublePower
                + ",killAsst:" + cfg.killSwitchAssistantIntercept);
        writer.println("masterEnabled=" + masterEnabledCache);
        writer.println("powerHoldAction=" + getPrefInt(this, PREF_POWER_HOLD_ACTION, ACTION_GEMINI));
        writer.println("voiceContentEventsEnabled=" + voiceContentEventsEnabled);
        writer.println("lastForegroundAppPkg=" + lastForegroundAppPkg);
        writer.println("foregroundAppBlacklisted=" + foregroundAppBlacklisted);
        writer.println("excludedPackagesCount=" + getExcludedPackages(this).size());
        long dumpNow = SystemClock.elapsedRealtime();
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
        writer.println("lastFloatyAppearMs=" + lastFloatyAppearMs);
        writer.println("appliedA11yProfileMode=" + appliedA11yProfileMode);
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
        writer.println("bottomPillState=" + (bottomPillController != null ? bottomPillController.getDiagnosticStateCode() : "null"));
        writer.println("bottomPillObservedSbApps=" + bottomPillContextHelper.getObservedStatusBarAppCount());
        writer.println("bottomPillHoldMs=" + getPrefInt(this, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS));
        writer.println("bottomPillSizeDp=" + getPrefInt(this, PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP)
                + "x" + getPrefInt(this, PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP));
        writer.println("bottomPillOffsetYDp=" + getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_Y_DP, BottomPillOverlayController.DEFAULT_OFFSET_Y_DP));
        writer.println("bottomPillOffsetXDp=" + getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_X_DP, BottomPillOverlayController.DEFAULT_OFFSET_X_DP));
        writer.println("bottomPillLandscapeHide=" + isPrefEnabled(this, PREF_BOTTOM_PILL_LANDSCAPE_HIDE, true));
        writer.println("bottomPillExcludedCount=" + getBottomPillExcludedPackages(this).size());
        writer.println("bottomPillTriggerCount=" + bottomPillTriggerCount);
        writer.println("bottomPillHijackCount=" + bottomPillHijackCount);
        writer.println("lastNonLauncherAppPkg=" + lastNonLauncherAppPkg);
        writer.println("bottomPillOriginAppPkg=" + bottomPillOriginAppPkg);
        writer.println("bottomPillReturnRestoreCount=" + bottomPillReturnRestoreCount);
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
