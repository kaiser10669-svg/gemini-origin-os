package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import com.kaiserdev.geminitrigger.drivers.OemDriverCapabilities;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.engine.EngineHostBridge;
import com.kaiserdev.geminitrigger.drivers.engine.OemExecutionEngine;
import com.kaiserdev.geminitrigger.drivers.engine.OemExecutionEngineFactory;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import com.kaiserdev.geminitrigger.drivers.profile.RemoteProfileManager;
import java.io.File;
import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Brand-agnostic AccessibilityService host for KaiAssist.
 *
 * Strictly delegates all OS-family interception state machines, timers, overlays,
 * power-hold cycles, and launcher guards to the SINGLE isolated OemExecutionEngine
 * instantiated by OemExecutionEngineFactory for this device session.
 */
public class GeminiPowerService extends AccessibilityService implements EngineHostBridge {

    private static final String TAG = "GeminiPowerService";

    public static volatile GeminiPowerService instance;
    public static volatile Runnable statusListener;

    // Strictly ONE driver & ONE parallel execution engine per device session
    private volatile OemInterceptionDriver activeDriver;
    private volatile EffectiveDriverConfig activeProfile;
    private volatile OemExecutionEngine activeEngine;
    private volatile Set<String> activeWatchedPackages = Collections.emptySet();
    private volatile int profileHotReloadCount = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ChatGptPowerSession chatGpt = new ChatGptPowerSession(this, handler);
    private final GoogleVoiceSessionHelper voiceSession = new GoogleVoiceSessionHelper(
            this,
            handler,
            new GoogleVoiceSessionHelper.ProfileSupplier() {
                @Override
                public EffectiveDriverConfig getProfile() {
                    return profile();
                }

                @Override
                public AudioManager getAudioManager() {
                    return audioManager;
                }

                @Override
                public boolean isMasterEnabled() {
                    return masterEnabledCache;
                }
            }
    );

    // Driver discovery can finish on a worker between fast resolution and service startup.
    // Always install the current driver, its profile and its event engine on the service thread.
    private final OemDriverRegistry.ConfigUpdateListener profileUpdateListener = ignored ->
            handler.post(this::refreshLocalDriver);

    private void refreshLocalDriver() {
        if (instance != this || waitingForFirstUnlock) return;
        OemInterceptionDriver next = OemDriverRegistry.getActiveDriver(this);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(this);
        if (!next.getDriverId().equals(cfg.driverId)) return;
        boolean replaceEngine = activeEngine == null || !activeEngine.getEngineId().equals(
                OemExecutionEngineFactory.familyForDriver(next.getDriverId()));
        if (!replaceEngine && activeDriver == next && activeProfile == cfg) return;
        if (replaceEngine && activeEngine != null) {
            activeEngine.onDetach();
            activeEngine = null;
        }
        activeDriver = next;
        activeProfile = cfg;
        profileHotReloadCount = OemDriverRegistry.getHotReloadSeq();
        activeWatchedPackages = next.getWatchedPackages(cfg);
        if (replaceEngine) {
            OemExecutionEngine fresh = engine();
            if (masterEnabledCache) fresh.seedInitialForegroundApp();
        } else {
            activeEngine.onProfileUpdated(cfg);
        }
        if (masterEnabledCache) {
            applyTriggerConfigsInternal();
            GestureProtection.checkOnConnect(this);
            KeepAliveShieldService.syncState(this);
        }
        notifyStatusChanged();
    }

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

    private OemExecutionEngine engine() {
        OemExecutionEngine eng = activeEngine;
        if (eng == null) {
            OemInterceptionDriver d = driver();
            EffectiveDriverConfig cfg = profile();
            eng = OemExecutionEngineFactory.createForDriver(d);
            eng.onAttach(this, cfg);
            activeEngine = eng;
        }
        return eng;
    }

    // Trigger history ring buffer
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
    private static final List<TriggerLogEntry> TRIGGER_HISTORY = new ArrayList<TriggerLogEntry>();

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
            return new ArrayList<TriggerLogEntry>(TRIGGER_HISTORY);
        }
    }

    // Settings keys (stable public API)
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

    public static final String PREF_BACK_TAP_CTS = "pref_back_tap_cts";
    public static final String PREF_BACK_TAP_SENSITIVITY = "pref_back_tap_sensitivity";
    public static final String PREF_BOTTOM_PILL_CTS = "pref_bottom_pill_cts";
    public static final String PREF_BOTTOM_PILL_TAP_HOME = "pref_bottom_pill_tap_home";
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
    public static final String PREF_CHATGPT_VOICE_APP = "pref_chatgpt_voice_app";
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
            "com.alibaba.mnnllm.android",
            "io.github.shinhyo.ollama.talk"
    ));

    // Configurable multi-action trigger IDs (15 shared actions)
    public static final String PREF_BACK_TAP_ACTION = "pref_back_tap_action";
    public static final String PREF_BOTTOM_PILL_ACTION = "pref_bottom_pill_action";
    public static final String PREF_JOVI_VOICE_INTERCEPT = "pref_jovi_voice_intercept";
    public static final String PREF_WAKE_WORD_ENABLED = "pref_wake_word_enabled";
    public static final String PREF_WAKE_WORD_PHRASE = "pref_wake_word_phrase";
    public static final String PREF_WAKE_WORD_MODE = "pref_wake_word_mode";
    public static final String PREF_WAKE_WORD_SENSITIVITY = "pref_wake_word_sensitivity";
    public static final String PREF_WAKE_WORD_ACTION = "pref_wake_word_action"; // 0 follows the power button
    public static final String PREF_WAKE_WORD_ECO = "pref_wake_word_eco"; // Stage-0 gate, 128ms batch, pocket/motion sleep, <=15% guard
    public static final String PREF_WAKE_WORD_MIC_GAIN = "pref_wake_word_mic_gain"; // 0..24 dB software preamp + soft limiter
    public static final String PREF_WAKE_WORD_AUDIO_SOURCE = "pref_wake_word_audio_source"; // 0=VOICE_RECOGNITION, 1=MIC (far-field)
    public static final int DEFAULT_WAKE_WORD_MIC_GAIN_DB = 0;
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
    public static final int ACTION_OPEN_APP = 15;
    public static final int ACTION_GOOGLE_VOICE = 16;
    public static final int ACTION_GEMINI_MIC = 17;
    public static final int ACTION_GOOGLE_PANEL = 18;
    public static final int ACTION_GEMINI_LIVE = 19;
    // Persisted in gesture preferences and backups. Never renumber existing actions.
    public static final int ACTION_VOLUME_PANEL = 20;
    public static final int ACTION_VOLUME_UP = 21;
    public static final int ACTION_VOLUME_DOWN = 22;
    public static final int ACTION_DEFAULT_ASSISTANT = 23;
    private volatile int lastHoldAction = -1;
    public static final String PREF_POWER_APP = "pref_double_power_app";
    static final String PREF_HOLD_APP = "pref_hold_power_app";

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
            "Яндекс Алиса",
            "Открыть приложение",
            "Голос через Google",
            "Gemini с микрофоном",
            "Gemini · системная панель",
            "Gemini Live",
            "Панель громкости",
            "Увеличить громкость",
            "Уменьшить громкость",
            "Ассистент системы (MUSE / ИИ)"
    };

    private static volatile boolean masterEnabledCache = true;
    private static volatile boolean masterCacheLoaded = false;
    private static volatile long copilotInterceptPausedUntilMs = 0L;
    private static volatile long copilotInterceptPauseSetAtMs = 0L;
    private static volatile Set<String> excludedPackagesCache = null;

    /**
     * Temporarily pauses native Copilot interception (e.g. while user configures BlueLM
     * power-button wake-up or downloads Vivo offline Large AI Models) without stopping
     * the AccessibilityService or other triggers.
     */
    public static void pauseCopilotInterceptTemporarily(long durationMs) {
        long clamped = Math.max(0L, Math.min(300_000L, durationMs));
        long now = SystemClock.elapsedRealtime();
        copilotInterceptPauseSetAtMs = now;
        copilotInterceptPausedUntilMs = now + clamped;
    }

    public static void clearCopilotInterceptPause() {
        copilotInterceptPausedUntilMs = 0L;
        copilotInterceptPauseSetAtMs = 0L;
    }

    public static long getCopilotInterceptPauseSetAtMs() {
        return copilotInterceptPauseSetAtMs;
    }

    public static boolean isCopilotInterceptTemporarilyPaused() {
        long until = copilotInterceptPausedUntilMs;
        if (until <= 0L) return false;
        if (SystemClock.elapsedRealtime() < until) return true;
        copilotInterceptPausedUntilMs = 0L;
        copilotInterceptPauseSetAtMs = 0L;
        return false;
    }
    private static volatile Set<String> bottomPillExcludedPackagesCache = null;

    // Unified CTS cross-trigger debounce
    private static final long GLOBAL_CTS_DEBOUNCE_MS = 1200L;
    private static final Object CTS_LOCK = new Object();
    private static long globalLastCtsLaunchMs = 0L;
    private static volatile String lastCtsSource = "none";

    // Shared service caches & universal trigger modules
    private boolean foregroundAppBlacklisted = false;
    private volatile boolean foregroundGameActive = false;
    private boolean screenInteractiveCache = true;
    private long a11yBoostUntilMs = 0L;
    private boolean voiceContentEventsEnabled = false;
    private int appliedA11yProfileMode = -1; // 0=paused, 1=blacklisted, 2=screen_off_sleep, 3=eco_idle, 4=boost_active
    private boolean onLauncherForBadges = false;
    private int badgeWindowId = -1;
    private boolean badgeOverviewActive;
    private long lastBadgeLayoutCheckMs;
    private boolean appliedLauncherScrollFlag = false;
    private boolean appliedBadgeScrollFlag = false;
    private boolean appliedImmediateWakeEvents;
    private long lastLauncherMotionMs = 0L;
    private long badgeRevealAfterMs;
    private String lastBadgeStateReason = "init";
    private boolean bottomPillEnabledCache = false;
    private boolean bottomPillImeHideCache = true;
    private boolean bottomPillLandscapeHideCache = true;
    private final BottomPillContextHelper bottomPillContextHelper = new BottomPillContextHelper();
    private final Map<String, Boolean> gamePackageCache = new HashMap<String, Boolean>();
    private boolean lastImeShownState = false;
    private String lastObservedPillAppPkg = "";
    private boolean walletCtsEnabledCache = true;
    private boolean vtouchCtsEnabledCache = true;

    private int pendingCtsRetryCount = 0;
    private String pendingCtsVerifySource = "";

    private BackTapDetector backTapDetector;
    private BottomPillOverlayController bottomPillController;
    private EdgeVolumeOverlay edgeVolume;
    private HomeLoopController homeLoop;
    private boolean appliedLoopScroll;
    private HomeBadgeOverlayController homeBadgeOverlay;
    private BroadcastReceiver screenStateReceiver;
    private boolean screenReceiverRegistered = false;
    private boolean waitingForFirstUnlock = true;
    private int backTapTriggerCount = 0;
    private int bottomPillTriggerCount = 0;
    private long lastTriggerHealCheckMs = 0L;

    private AudioManager audioManager;
    private AudioManager.AudioRecordingCallback recordingCallback;

    // ---- Preferences, Master Switch & App Exclusion helpers ----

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

    public static String getPrefString(Context context, String key, String def) {
        try {
            String v = getPrefs(context).getString(key, def);
            return v != null ? v : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    public static void setPrefString(Context context, String key, String val) {
        try {
            getPrefs(context).edit().putString(key, val).apply();
        } catch (Throwable ignored) {
        }
    }

    public static boolean isKeepAliveShieldEnabled(Context context) {
        return GestureProtection.enabled(context);
    }

    public static void setKeepAliveShieldEnabled(Context context, boolean enabled) {
        if (context == null) {
            return;
        }
        setPrefEnabled(context, PREF_KEEP_ALIVE_SHIELD, enabled);
        KeepAliveShieldService.syncState(context);
    }

    public static boolean isMasterEnabled(Context context) {
        if (!masterCacheLoaded && context != null) {
            if (!BootReceiver.isUserStorageUnlocked(context)) return false;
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
            KaiGuard.masterChanged(context);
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
        return OemDriverRegistry.getActiveDriver(ctx).isSystemOrOverlayPackage(
                pkg, OemDriverRegistry.getActiveConfig(ctx));
    }

    private static boolean isNonReturnableSystemPkg(Context ctx, String pkg) {
        return OemDriverRegistry.getActiveDriver(ctx).isNonReturnableSystemPackage(
                pkg, OemDriverRegistry.getActiveConfig(ctx));
    }

    public static void performHaptic(Context context) {
        HapticEngine.playClick(context);
    }

    // ---- AudioRecordingMonitor (shared mic verification + engine hook) ----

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
                            voiceSession.onRecordingConfigChanged(configs);
                            OemExecutionEngine eng = activeEngine;
                            if (eng != null) {
                                eng.onAudioRecordingChanged(configs);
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

    static void notifyGeminiSessionStarted(long ticket, boolean locked) {
        GeminiPowerService svc = instance;
        if (svc == null || !masterEnabledCache) {
            return;
        }
        svc.voiceSession.startSession(ticket, locked);
        svc.boostAccessibilityProfileTemporarily(20_000L);
    }

    /** Public static hook for automation wizards & voice sessions to enter/exit A11y Boost mode cleanly. */
    public static void refreshAccessibilityProfileNow() {
        final GeminiPowerService svc = instance;
        if (svc == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            svc.refreshAccessibilityProfileInternal();
            return;
        }
        svc.handler.post(new Runnable() {
            @Override
            public void run() {
                svc.refreshAccessibilityProfileInternal();
            }
        });
    }

    static boolean isCurrentAppExcluded() {
        GeminiPowerService svc = instance;
        return svc != null && svc.foregroundAppBlacklisted;
    }

    /** Lightweight game/blacklist foreground hint so WakeWordService can suspend AudioRecord (0 mA) during games. */
    public static boolean isForegroundGameOrBlacklistActive() {
        GeminiPowerService svc = instance;
        return svc != null && (svc.foregroundAppBlacklisted || svc.foregroundGameActive);
    }

    /** Called by OEM execution engines when the foreground non-system app changes. */
    public static void notifyForegroundAppChanged(String pkg) {
        GeminiPowerService svc = instance;
        if (svc == null || pkg == null || pkg.isEmpty()) return;
        boolean game = svc.isGamePackageCached(pkg);
        if (game != svc.foregroundGameActive) {
            svc.foregroundGameActive = game;
            WakeWordService.onForegroundContextChanged();
        }
    }

    /** Called by OEM execution engines when Home Launcher enters/exits foreground. */
    public static void notifyLauncherStateChanged(final boolean onLauncher) {
        final GeminiPowerService svc = instance;
        if (svc == null) return;
        svc.handler.post(new Runnable() {
            @Override
            public void run() {
                svc.setOnLauncherForBadgesInternal(onLauncher, "static");
            }
        });
    }

    /** Event-driven badge refresh triggered by KaiNotificationListenerService or IconBadgesActivity. */
    public static void refreshHomeBadgesNow() {
        final GeminiPowerService svc = instance;
        if (svc == null) return;
        svc.handler.post(new Runnable() {
            @Override
            public void run() {
                if (instance != svc) return;
                if (!svc.masterEnabledCache || !svc.screenInteractiveCache || !IconBadgeEngine.isEnabled(svc)) {
                    svc.handler.removeCallbacks(svc.homeBadgeSyncRunnable);
                    if (svc.homeBadgeOverlay != null) {
                        svc.homeBadgeOverlay.hideAndDetach();
                    }
                    svc.refreshAccessibilityProfileInternal();
                    return;
                }
                svc.refreshAccessibilityProfileInternal();
                // The first notification can arrive after the initial home probes
                // have finished with an empty set. No new window event is guaranteed.
                if (svc.onLauncherForBadges || (!svc.badgeOverviewActive && !svc.isKeyguardLockedNow()
                        && IconBadgeEngine.hasAnyActiveDisplayBadges(svc) && svc.isActiveRootOnLauncherNow())) {
                    if (!svc.handler.hasCallbacks(svc.homeBadgeSyncRunnable)) svc.scheduleHomeBadgeSync(60L);
                }
            }
        });
    }

    private final Runnable homeBadgeSyncRunnable = new Runnable() {
        @Override
        public void run() {
            syncHomeBadgesInternal();
        }
    };

    private final Runnable homeBadgeSettleVerifyRunnable = new Runnable() {
        @Override
        public void run() {
            if (masterEnabledCache && screenInteractiveCache && !isKeyguardLockedNow()
                    && IconBadgeEngine.isEnabled(GeminiPowerService.this)
                    && onLauncherForBadges) {
                syncHomeBadgesInternal();
            }
        }
    };

    // The launcher can swap its own workspace for the task carousel without
    // a new activity, focus change or scroll. Check only its structural events.
    private final Runnable homeBadgeLayoutRunnable = () -> {
        if (!onLauncherForBadges || !appliedBadgeScrollFlag || !screenInteractiveCache) return;
        lastBadgeLayoutCheckMs = SystemClock.uptimeMillis();
        syncHomeBadgesInternal();
    };

    private void onBadgeLayoutChanged() {
        if (handler.hasCallbacks(homeBadgeLayoutRunnable)) return;
        long sinceLast = SystemClock.uptimeMillis() - lastBadgeLayoutCheckMs;
        handler.postDelayed(homeBadgeLayoutRunnable, Math.max(32L, 160L - sinceLast));
    }

    private final Runnable homeBadgeRecoveryRunnable = new Runnable() {
        @Override
        public void run() {
            if (masterEnabledCache && screenInteractiveCache && !isKeyguardLockedNow()
                    && IconBadgeEngine.isEnabled(GeminiPowerService.this) && !badgeOverviewActive) {
                syncHomeBadgesInternal();
            }
        }
    };

    private final HomeBadgeOverlayController.TouchInteractionListener launcherBadgeTouchListener =
            new HomeBadgeOverlayController.TouchInteractionListener() {
                @Override
                public void onLauncherTouchDown() {
                    onLauncherBadgeTouchDown();
                }
                @Override
                public void onSlideFinished() {
                    if (!onLauncherForBadges || !screenInteractiveCache || badgeOverviewActive) return;
                    badgeRevealAfterMs = 0L;
                    scheduleHomeBadgeSync(40L);
                }
            };

    private void onLauncherBadgeTouchDown() {
        if (!onLauncherForBadges || !screenInteractiveCache || !IconBadgeEngine.isEnabled(this)) {
            return;
        }
        lastLauncherMotionMs = SystemClock.uptimeMillis();
        badgeRevealAfterMs = lastLauncherMotionMs + 400L;
        handler.removeCallbacks(homeBadgeSyncRunnable);
        handler.removeCallbacks(homeBadgeSettleVerifyRunnable);
        handler.removeCallbacks(homeBadgeRecoveryRunnable);
        handler.postDelayed(homeBadgeSyncRunnable, 400L);
        handler.postDelayed(homeBadgeRecoveryRunnable, 760L);
        handler.postDelayed(homeBadgeRecoveryRunnable, 1200L);
    }

    public static boolean isToastWindowClass(String cls) {
        if (cls == null || cls.isEmpty()) return false;
        return cls.toLowerCase(java.util.Locale.ROOT).contains("toast");
    }

    public static boolean isRecentsOrOverviewClass(String cls) {
        if (cls == null || cls.isEmpty()) return false;
        String low = cls.toLowerCase(java.util.Locale.ROOT);
        return low.contains("recents") || low.contains("overview") || low.contains("quicksearch")
                || low.contains("recenttask") || low.contains("recent_task") || low.contains("recentapps")
                || low.contains("recentview") || low.contains("taskstackview") || low.endsWith("recentactivity");
    }

    private boolean isOwnNonActivityOverlayEvent(String pkg, String cls) {
        if (!getPackageName().equals(pkg)) return false;
        return cls == null || cls.isEmpty() || !cls.endsWith("Activity");
    }

    /**
     * Pure-JVM guard: generic widget/container events (e.g. googlequicksearchbox/android.widget.FrameLayout)
     * fired while the launcher remains active root must never mark the user as having left the Home Screen.
     */
    public static boolean shouldIgnoreWidgetOverlayDrop(String pkg, String cls, boolean activeRootOnLauncher) {
        if (!activeRootOnLauncher || pkg == null || pkg.isEmpty() || cls == null || cls.isEmpty()) {
            return false;
        }
        return cls.startsWith("android.widget.") || cls.startsWith("android.view.");
    }

    private boolean isTransientOrSystemBadgeWindow(String pkg, String cls) {
        return "com.android.systemui".equals(pkg)
                || "com.vivo.upslide".equals(pkg)
                || "com.vivo.hiboard".equals(pkg)
                || "com.vivo.globalsearch".equals(pkg)
                || "com.vivo.nightpearl".equals(pkg)
                || "com.vivo.fingerprintui".equals(pkg)
                || "android".equals(pkg)
                || (!getPackageName().equals(pkg) && driver().isSystemOrOverlayPackage(pkg, profile()));
    }

    private void scheduleHomeBadgeRecoveryChecks() {
        handler.removeCallbacks(homeBadgeRecoveryRunnable);
        handler.postDelayed(homeBadgeRecoveryRunnable, 240L);
        handler.postDelayed(homeBadgeRecoveryRunnable, 620L);
        handler.postDelayed(homeBadgeRecoveryRunnable, 1180L);
    }

    static boolean canShowHomeBadges(boolean launcher, boolean overview, boolean active,
                                     boolean focused, boolean differentForeground) {
        return launcher && !overview && active && focused && !differentForeground;
    }

    // getRootInActiveWindow() may still return the old launcher tree during an app
    // transition. Validate its window ID without reading the new app's content.
    boolean isBadgeHomeWindow(AccessibilityNodeInfo root) {
        CharSequence pkg = root.getPackageName();
        boolean launcher = pkg != null && driver().isLauncherPackage(pkg.toString());
        boolean overview = badgeOverviewActive || isRecentsOrOverviewClass(String.valueOf(root.getClassName()));
        if (!launcher || overview) return false;
        int id = root.getWindowId();
        List<AccessibilityWindowInfo> windows = getWindowsSafe();
        if (windows == null || windows.isEmpty()) return false;
        boolean active = false, focused = false, other = false;
        for (AccessibilityWindowInfo w : windows) {
            if (w == null || w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            if ((w.isActive() || w.isFocused()) && HomeBadgeOverlayController.isOverviewTitle(w.getTitle())) return false;
            if (w.getId() == id && w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                active = w.isActive();
                focused = w.isFocused();
            } else if (w.isFocused() || w.isActive()) {
                other = true;
            }
        }
        return canShowHomeBadges(launcher, overview, active, focused, other);
    }

    private boolean isActiveRootOnLauncherNow() {
        AccessibilityNodeInfo root = getRootInActiveWindowSafe();
        if (root == null) return false;
        try {
            return isBadgeHomeWindow(root);
        } finally {
            root.recycle();
        }
    }

    private void onBadgeWindowsChanged(AccessibilityEvent event) {
        int changes = event.getWindowChanges();
        boolean focusChanged = changes == 0 || (changes & (AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
                | AccessibilityEvent.WINDOWS_CHANGE_FOCUSED)) != 0;
        boolean lostHome = badgeWindowId >= 0 && badgeWindowId == event.getWindowId()
                && (changes & AccessibilityEvent.WINDOWS_CHANGE_REMOVED) != 0;
        if (onLauncherForBadges && (changes & (AccessibilityEvent.WINDOWS_CHANGE_TITLE
                | AccessibilityEvent.WINDOWS_CHANGE_LAYER | AccessibilityEvent.WINDOWS_CHANGE_BOUNDS)) != 0) {
            onBadgeLayoutChanged();
        }
        // Adding/removing our own two non-focusable windows must not start a refresh loop.
        if (!focusChanged && !lostHome && (changes & (AccessibilityEvent.WINDOWS_CHANGE_ADDED
                | AccessibilityEvent.WINDOWS_CHANGE_TITLE)) == 0) return;
        if (onLauncherForBadges || (homeBadgeOverlay != null && homeBadgeOverlay.isAttached())) {
            if (lostHome || !isActiveRootOnLauncherNow()) {
                setOnLauncherForBadgesInternal(false, "focus");
                scheduleHomeBadgeRecoveryChecks();
            } else if (focusChanged) {
                scheduleHomeBadgeSync(90L);
            }
        } else if ((focusChanged || (changes & AccessibilityEvent.WINDOWS_CHANGE_TITLE) != 0)
                && !badgeOverviewActive && !isKeyguardLockedNow()
                && IconBadgeEngine.hasAnyActiveDisplayBadges(this)) {
            if (!handler.hasCallbacks(homeBadgeSyncRunnable)) scheduleHomeBadgeSync(110L);
        }
    }

    private void setOnLauncherForBadgesInternal(boolean onLauncher, String reason) {
        lastBadgeStateReason = (onLauncher ? "ON:" : "OFF:") + (reason != null ? reason : "");
        boolean changed = (onLauncher != onLauncherForBadges);
        onLauncherForBadges = onLauncher;
        if (!onLauncher) {
            badgeWindowId = -1;
            handler.removeCallbacks(homeBadgeLayoutRunnable);
            handler.removeCallbacks(homeBadgeSyncRunnable);
            handler.removeCallbacks(homeBadgeSettleVerifyRunnable);
            handler.removeCallbacks(homeBadgeRecoveryRunnable);
            if (homeBadgeOverlay != null) {
                homeBadgeOverlay.hideAndDetach();
            }
            if (changed) {
                refreshAccessibilityProfileInternal();
            }
            return;
        }
        if (changed) {
            refreshAccessibilityProfileInternal();
        }
        if (masterEnabledCache && screenInteractiveCache && IconBadgeEngine.isEnabled(this)) {
            scheduleHomeBadgeSync(150L);
            handler.removeCallbacks(homeBadgeRecoveryRunnable);
            handler.postDelayed(homeBadgeRecoveryRunnable, 460L);
        }
    }

    private void scheduleHomeBadgeSync(long delayMs) {
        handler.removeCallbacks(homeBadgeSyncRunnable);
        handler.postDelayed(homeBadgeSyncRunnable, Math.max(40L, delayMs));
    }

    private void syncHomeBadgesInternal() {
        if (!masterEnabledCache || !screenInteractiveCache || isKeyguardLockedNow() || badgeOverviewActive
                || !IconBadgeEngine.isEnabled(this)) {
            if (homeBadgeOverlay != null) {
                homeBadgeOverlay.hideAndDetach();
            }
            return;
        }
        if (!IconBadgeEngine.hasAnyActiveDisplayBadges(this)) {
            if (homeBadgeOverlay != null) {
                homeBadgeOverlay.hideAndDetach();
            }
            refreshAccessibilityProfileInternal();
            return;
        }
        if (homeBadgeOverlay != null && homeBadgeOverlay.trackingPage()) {
            if (!isActiveRootOnLauncherNow()) setOnLauncherForBadgesInternal(false, "slide-focus");
            return;
        }
        // The layout callback and a push can both arrive during the slide.
        // Do not re-paint cached coordinates between successive scroll events.
        long remaining = badgeRevealAfterMs - SystemClock.uptimeMillis();
        if (remaining > 0L) {
            if (!handler.hasCallbacks(homeBadgeSyncRunnable)) scheduleHomeBadgeSync(remaining);
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindowSafe();
        if (root == null) {
            if (homeBadgeOverlay != null) {
                homeBadgeOverlay.hideAndDetach();
            }
            return;
        }
        try {
            if (!isBadgeHomeWindow(root)) {
                badgeWindowId = -1;
                onLauncherForBadges = false;
                if (homeBadgeOverlay != null) {
                    homeBadgeOverlay.hideAndDetach();
                }
                refreshAccessibilityProfileInternal();
                return;
            }
            onLauncherForBadges = true;
            badgeWindowId = root.getWindowId();
            if (homeLoop != null && !homeLoop.watching() && "com.bbk.launcher2".equals(String.valueOf(root.getPackageName()))) {
                homeLoop.refresh();
            }
            if (homeBadgeOverlay == null) {
                homeBadgeOverlay = new HomeBadgeOverlayController(this);
            }
            homeBadgeOverlay.setTouchInteractionListener(launcherBadgeTouchListener);
            long sinceMotionMs = SystemClock.uptimeMillis() - lastLauncherMotionMs;
            boolean needSettleGate = (lastLauncherMotionMs > 0L && sinceMotionMs >= 0L && sinceMotionMs < 350L)
                    || homeBadgeOverlay.isVisuallySuppressed()
                    || homeBadgeOverlay.hasPendingCandidate();
            boolean revealed = homeBadgeOverlay.updateFromLauncherRoot(root, needSettleGate,
                    () -> !isKeyguardLockedNow() && isBadgeHomeWindow(root));
            if (!revealed && homeBadgeOverlay.hasPendingCandidate()) {
                if (!handler.hasCallbacks(homeBadgeSettleVerifyRunnable)) {
                    handler.postDelayed(homeBadgeSettleVerifyRunnable, 65L);
                }
            } else if (revealed) {
                handler.removeCallbacks(homeBadgeSettleVerifyRunnable);
                // Keep the bounded recheck. The launcher can expose the grid for
                // one frame before it adds the Recents cards in this same window.
            }
            refreshAccessibilityProfileInternal();
        } finally {
            root.recycle();
        }
    }

    // ---- Shared system actions & status helpers ----

    public static boolean showSystemPowerDialog() {
        GeminiPowerService svc = instance;
        return svc != null && svc.showSystemPowerDialogBase();
    }

    public static boolean isMictsInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo("com.parallelc.micts", 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isShizukuRunning(Context context) {
        return ShizukuHelper.isBinderAlive();
    }

    public static boolean isShizukuInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int getTriggerCount() {
        GeminiPowerService svc = instance;
        if (svc == null || svc.activeEngine == null) return 0;
        return svc.activeEngine.getAssistantTriggerCount();
    }

    public static String getWalletSpeedLabel(int speed) {
        if (speed == WALLET_SPEED_FAST) return "Быстрый (110 мс)";
        if (speed == WALLET_SPEED_MAX) return "Максимум (360 мс)";
        return "Надёжный (180 мс)";
    }

    public static String getLastAssistantDiagnosticSummary() {
        GeminiPowerService svc = instance;
        if (svc == null || svc.activeEngine == null) {
            return "Служба не активна";
        }
        OemExecutionEngine eng = svc.activeEngine;
        StringBuilder sb = new StringBuilder();
        sb.append("event=").append(eng.getLastAssistantEvent());
        long invokeMs = eng.getLastGeminiInvokeMs();
        if (invokeMs > 0L) {
            sb.append(", invoke=").append(invokeMs).append("мс");
        }
        int previous = svc.lastHoldAction;
        if (previous < 0) return sb.append(", route=not_requested").toString();
        if (previous == ACTION_GEMINI_MIC || previous == ACTION_GOOGLE_PANEL || previous == ACTION_GEMINI_LIVE) {
            return sb.append(", ").append(svc.appVoiceInput().diagnostic()).toString();
        }
        if (previous != ACTION_GEMINI) return sb.append(", action=").append(getTriggerActionLabel(previous)).toString();
        sb.append(", route=gemini");
        long floatyMs = svc.voiceSession.getLastFloatyAppearMs();
        if (floatyMs > 0L) {
            sb.append(", floaty=").append(floatyMs).append("мс");
        }
        sb.append(", mic=").append(svc.voiceSession.getLastPlaybackStatus());
        String ignored = eng.getLastAssistantIgnoredEvent();
        if (ignored != null && !"none".equals(ignored)) {
            sb.append(", ignored=").append(ignored);
        }
        return sb.toString();
    }

    public static String getLastCtsDiagnosticSummary() {
        GeminiPowerService svc = instance;
        if (svc == null || svc.activeEngine == null) {
            return "Служба не активна";
        }
        OemExecutionEngine eng = svc.activeEngine;
        String st = eng.getLastCtsStatus() != null ? eng.getLastCtsStatus() : "idle";
        long dismissMs = eng.getLastCtsDismissMs();
        int backCount = eng.getLastCtsBackCount();
        if ("idle".equals(st)) {
            return "Ожидает вызова (нажмите питание 2×)";
        }
        if ("cts_direct_zero_flash".equals(st)) {
            return "OK (0 мс · прямой перехват без Wallet)";
        }
        // The bottom pill and the test button share the search engine with double power.
        if (("cts_verified_ok".equals(st) || "cts_retried_ok".equals(st))
                && !PowerUnlockActivity.fromPower(lastCtsSource)) {
            return "Поиск сработал от другого действия. Проверьте двойное нажатие питания.";
        }
        if ("cts_verified_ok".equals(st)) {
            return "OK (" + dismissMs + " мс · " + backCount + "×BACK)";
        }
        if ("cts_retried_ok".equals(st)) {
            return "Авто-повтор OK (" + dismissMs + " мс)";
        }
        if ("dismiss_timeout_aborted".equals(st)) {
            return "Wallet не закрылся за " + dismissMs + " мс";
        }
        return st + (dismissMs > 0L ? (" (" + dismissMs + " мс)") : "");
    }

    // ---- Shared Circle to Search verification & invocation ----

    private final Runnable ctsVerifyRetryRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache || chatGpt.isActive()) {
                return;
            }
            if (!isScreenInteractiveNow() || isKeyguardLockedNow()) {
                engine().setLastCtsStatus("cts_screen_locked");
                notifyStatusChanged();
                return;
            }
            OemExecutionEngine eng = engine();
            if (eng.hasCtsSessionSeenGsaEvent() || isGoogleFloatyVisible()) {
                eng.markCtsSessionSawGsaEvent();
                eng.setLastCtsStatus(pendingCtsRetryCount > 0 ? "cts_retried_ok" : "cts_verified_ok");
                notifyStatusChanged();
                return;
            }
            // Skip blind retry when active profile isolates CTS windows from Accessibility getWindows()
            if (profile().skipBlindCtsVerifyRetry) {
                eng.setLastCtsStatus("cts_verified_ok");
                notifyStatusChanged();
                return;
            }
            if (pendingCtsRetryCount == 0) {
                pendingCtsRetryCount = 1;
                eng.setLastCtsStatus("cts_auto_retrying");
                boolean retried = false;
                try {
                    retried = VoiceAssistInvoker.invokeCircleToSearch(GeminiPowerService.this, true);
                } catch (Throwable ignored) {
                }
                if (retried) {
                    handler.postDelayed(this, 650L);
                    return;
                }
            }
            eng.setLastCtsStatus("cts_no_window");
            notifyStatusChanged();
        }
    };

    private void scheduleCtsVerification(String source) {
        pendingCtsRetryCount = 0;
        pendingCtsVerifySource = source != null ? source : "";
        handler.removeCallbacks(ctsVerifyRetryRunnable);
        if (profile().skipBlindCtsVerifyRetry) {
            engine().setLastCtsStatus("cts_verified_ok");
            return;
        }
        handler.postDelayed(ctsVerifyRetryRunnable, 700L);
    }

    public static void triggerCircleToSearch(final Context context) {
        triggerCircleToSearchUnified(context, "direct");
    }

    /** Unified debounced entry point shared across all Circle to Search triggers. */
    public static boolean triggerCircleToSearchUnified(final Context context, final String source) {
        if (context == null) {
            return false;
        }
        cancelPendingPowerRetry();
        // A locked request must not consume the CTS debounce or request a screenshot.
        if (PowerUnlockActivity.deferIfLocked(context, ACTION_CTS, source)) return true;
        long now = SystemClock.elapsedRealtime();
        GeminiPowerService svc = instance;
        if (svc != null && svc.chatGpt.finish()) {
            // Wait for Android to rebind Google before requesting screen context.
            svc.handler.postDelayed(() -> {
                if (masterEnabledCache && !svc.chatGpt.isActive() && !svc.isKeyguardLockedNow()
                        && VoiceAssistInvoker.isGoogleVoiceInteractionActive(svc)) {
                    triggerCircleToSearchUnified(svc, source);
                }
            }, 150L);
            return true;
        }
        boolean autoTrigger = "power_wallet".equals(source) || "vtouch".equals(source)
                || "back_tap".equals(source) || "bottom_pill".equals(source);
        if (svc != null && autoTrigger && svc.engine().isInCtsExitCooldown(now)) {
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
            svc.engine().onCtsSessionLaunched(now, lastCtsSource);
            svc.boostAccessibilityProfileTemporarily(6_000L);
        }

        performHaptic(context);

        boolean skipVoiceInteractionApi = "voice_interaction_service".equals(source);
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
                if (instance != svc || svc.waitingForFirstUnlock) return;
                svc.applyTriggerConfigsInternal();
                if (masterEnabledCache) svc.scheduleServiceCheck();
            }
        });
    }

    public static String getTriggerActionLabel(int action) {
        if (action >= 0 && action < TRIGGER_ACTION_LABELS.length) {
            return TRIGGER_ACTION_LABELS[action];
        }
        return TRIGGER_ACTION_LABELS[0];
    }

    public static boolean isVolumeAction(int action) {
        return action == ACTION_VOLUME_PANEL || action == ACTION_VOLUME_UP || action == ACTION_VOLUME_DOWN;
    }

    static int volumeDirection(int action) {
        switch (action) {
            case ACTION_VOLUME_PANEL: return AudioManager.ADJUST_SAME;
            case ACTION_VOLUME_UP: return AudioManager.ADJUST_RAISE;
            case ACTION_VOLUME_DOWN: return AudioManager.ADJUST_LOWER;
            default: throw new IllegalArgumentException("Unknown volume action");
        }
    }

    private static void adjustSystemVolume(Context context, int action) {
        try {
            AudioManager audio = context.getSystemService(AudioManager.class);
            if (audio != null) {
                // With FLAG_SHOW_UI Android may consume the first +/- just to reveal
                // the slider when nothing is playing. Adjust once without that flag,
                // then request the native UI with a direction that never changes volume.
                int direction = volumeDirection(action);
                if (direction != AudioManager.ADJUST_SAME) audio.adjustVolume(direction, 0);
                audio.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
                return;
            }
        } catch (RuntimeException blocked) {
            // Some sound profiles or DND policies disallow an adjustment.
        }
        new Handler(Looper.getMainLooper()).post(() -> L10n.makeToast(context.getApplicationContext(),
                "Система не разрешила управлять громкостью", android.widget.Toast.LENGTH_SHORT).show());
    }

    // Voice shortcuts follow the selected assistant, never an unrelated power action.
    public static int voiceShortcutAction(int powerAction) {
        switch (powerAction) {
            case ACTION_CHATGPT:
            case ACTION_PERPLEXITY:
            case ACTION_ALICE:
            case ACTION_DEFAULT_ASSISTANT:
                return powerAction;
            default:
                return ACTION_GEMINI;
        }
    }

    // Widget and quick settings shortcuts remain independent of Live.
    static int wakeWordAction(int hold, int wake) {
        if (wake != 0) return wake;
        if (hold == ACTION_OPEN_APP) return ACTION_OPEN_APP;
        return hold == ACTION_GEMINI_LIVE ? ACTION_GEMINI_LIVE : voiceShortcutAction(hold);
    }

    public static boolean useChatGptPanel(String source, boolean voiceInApp) {
        return !voiceInApp && ("power_hold".equals(source) || "home_voice".equals(source)
                || "widget".equals(source) || "tile_voice".equals(source)
                || "hi_jovi_dsp".equals(source) || "custom_wakeword".equals(source));
    }

    public static boolean useLockedChatGptVoice(String source) {
        // Do not turn arbitrary broadcasts or exported activity launches into privileged key presses.
        return "power_hold".equals(source) || "tile_voice".equals(source)
                || "hi_jovi_dsp".equals(source) || "custom_wakeword".equals(source);
    }

    /**
     * Unified voice assistant launcher invoked by BOTH:
     *  - Variant 1: Vivo DSP "Hi Jovi" / "Xiao V" voice-wakeup interception ("hi_jovi_dsp")
     *  - Variant 2: KaiAssist offline ONNX custom wake word "Привет Кай" ("custom_wakeword")
     */
    public static void triggerVoiceAssistantFromWakeWord(Context context, String source) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        int customAct = getPrefInt(app, PREF_WAKE_WORD_ACTION, 0);
        int effectiveAction = wakeWordAction(getPrefInt(app, PREF_POWER_HOLD_ACTION, ACTION_GEMINI), customAct);

        // If waking Gemini while screen is off (24/7 mode or DSP wakeup), gently brighten screen
        if (effectiveAction != ACTION_CHATGPT) {
            try {
                PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
                if (pm != null && !pm.isInteractive()) {
                    @SuppressWarnings("deprecation")
                    PowerManager.WakeLock wl = pm.newWakeLock(
                            PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                            "KaiAssist:WakeWordScreen");
                    wl.acquire(3500L);
                }
            } catch (Throwable ignored) {
            }
        }
        executeConfiguredTriggerAction(app, effectiveAction, source);
    }

    static boolean chatGptVoiceInApp(Context context) {
        return isPrefEnabled(context, PREF_CHATGPT_VOICE_APP, false);
    }

    public static void launchVoiceShortcut(Context context, String source) {
        int hold = getPrefInt(context, PREF_POWER_HOLD_ACTION, ACTION_GEMINI);
        if (context instanceof InfoActivity && "home_voice".equals(source) && hold == ACTION_GEMINI_LIVE) {
            if (instance == null || !instance.isMasterEnabled()) {
                L10n.makeToast(context, "Для Gemini Live включите службу жестов KaiAssist",
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            executeConfiguredTriggerAction(context, hold, "home_live");
            return;
        }
        int action = voiceShortcutAction(hold);
        if (action == ACTION_GEMINI) {
            recordTriggerHistory(source, getTriggerActionLabel(action), "voice_shortcut");
            launchCheckedGemini(context, source);
            return;
        }
        executeConfiguredTriggerAction(context, action, source);
    }

    static void launchCheckedGemini(Context context, String source) {
        GeminiPowerService svc = instance;
        GeminiRecovery.Source origin = GeminiRecovery.source(source);
        if (svc != null && origin != null && KaiGuard.observing() && masterEnabledCache
                && Looper.myLooper() == svc.handler.getLooper() && !svc.chatGpt.isActive()
                && GoogleAssistPanel.selected(svc)) {
            TriggerActivity.launchCheckedVoice(context, svc.voiceSession.prepareCall(origin));
        } else {
            TriggerActivity.launchGeminiOverlay(context);
        }
    }

    // ---- Shared trigger dispatcher ----

    private static void cancelPendingPowerRetry() {
        GeminiPowerService svc = instance;
        if (svc == null) return;
        if (Looper.myLooper() == svc.handler.getLooper()) svc.voiceSession.cancelPowerRetry();
        else svc.handler.post(svc.voiceSession::cancelPowerRetry);
    }

    public static void executeConfiguredTriggerAction(final Context context, int action, final String source) {
        if (context == null) {
            return;
        }
        cancelPendingPowerRetry();
        if (action == ACTION_GEMINI_LIVE && !GeminiLive.selected(context, source)) return;
        if (action == ACTION_OPEN_APP || action == ACTION_GOOGLE_VOICE || action == ACTION_GEMINI_LIVE
                || action == ACTION_GEMINI_MIC || action == ACTION_GOOGLE_PANEL) {
            boolean isFollowSource = PowerUnlockActivity.isHoldOrWakeSource(source);
            android.content.ComponentName holdAppTarget = (action == ACTION_OPEN_APP && isFollowSource)
                    ? PowerAppPicker.selected(context, true) : null;
            boolean activeVisHold = holdAppTarget != null
                    && VoiceAssistInvoker.isActiveCustomAssistantPackage(context, holdAppTarget.getPackageName());
            if (!activeVisHold && (!PowerUnlockActivity.allowed(action, source)
                    || PowerUnlockActivity.deferIfLocked(context, action, source))) return;
            if (isFollowSource || action == ACTION_GEMINI_LIVE) {
                GeminiPowerService svc = instance;
                if (svc == null || !svc.isMasterEnabled()
                        || ("power_hold".equals(source) && svc.getPowerHoldAction() != action)
                        || svc.isForegroundAppBlacklisted()) return;
                // A manual launch must not inherit mic or auto-TTS tasks from a previous overlay.
                svc.voiceSession.cancelSession();
            }
        }
        GeminiPowerService active = instance;
        if (active != null && "power_hold".equals(source)) active.lastHoldAction = action;
        if (!"edge".equals(source)) LocalUsagePrefs.recordTriggerAsync(context);
        recordTriggerHistory(
                source != null ? source : "trigger",
                getTriggerActionLabel(action),
                action == ACTION_GOOGLE_VOICE || action == ACTION_OPEN_APP || action == ACTION_GEMINI_MIC
                        || action == ACTION_GOOGLE_PANEL || action == ACTION_GEMINI_LIVE || isVolumeAction(action)
                        ? "" : TriggerActivity.getLastLaunchState()
        );
        switch (action) {
            case ACTION_VOLUME_PANEL:
            case ACTION_VOLUME_UP:
            case ACTION_VOLUME_DOWN:
                adjustSystemVolume(context, action);
                break;
            case ACTION_GEMINI_LIVE:
                if (active != null) {
                    performHaptic(context);
                    active.boostAccessibilityProfileTemporarily(6_000L);
                    active.voiceSession.appMic.startLive(source);
                }
                break;
            case ACTION_GOOGLE_PANEL:
            case ACTION_GEMINI_MIC:
            case ACTION_OPEN_APP: {
                boolean mic = action == ACTION_GEMINI_MIC;
                GeminiPowerService svc = instance;
                android.content.ComponentName panel = mic ? PowerAppPicker.panelTarget(context) : null;
                if (action == ACTION_GOOGLE_PANEL || panel != null) {
                    if (svc != null) {
                        performHaptic(context);
                        svc.boostAccessibilityProfileTemporarily(8_000L);
                        svc.voiceSession.appMic.startPanel(panel);
                    }
                    break;
                }
                if (action == ACTION_OPEN_APP && !mic && PowerUnlockActivity.isHoldOrWakeSource(source)) {
                    android.content.ComponentName visTarget = PowerAppPicker.selected(context, true);
                    if (visTarget != null && VoiceAssistInvoker.isActiveCustomAssistantPackage(context, visTarget.getPackageName())) {
                        boolean locked = active != null && active.isKeyguardLockedNow();
                        performHaptic(context);
                        if (active != null) active.boostAccessibilityProfileTemporarily(6_000L);
                        if (VoiceAssistInvoker.invokeActiveDefaultAssistantVoice(context, locked)) {
                            break;
                        }
                        if (PowerUnlockActivity.deferIfLocked(context, action, source)) break;
                    }
                }
                android.content.ComponentName target = PowerAppPicker.launch(
                        context, PowerUnlockActivity.isHoldOrWakeSource(source), mic);
                if (mic && svc != null && instance == svc) {
                    svc.boostAccessibilityProfileTemporarily(6_000L);
                    svc.voiceSession.appMic.start(target);
                }
                break;
            }
            case ACTION_GOOGLE_VOICE:
                PowerAppPicker.launchGoogleVoice(context);
                break;
            case ACTION_GEMINI:
                performHaptic(context);
                launchCheckedGemini(context, source);
                break;
            case ACTION_SCREEN_TRANSLATE:
                performHaptic(context);
                triggerLensScreenSearch(context);
                break;
            case ACTION_FLASHLIGHT:
                performHaptic(context);
                OriginOsTweaksEngine.toggleFlashlight(context);
                break;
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
                        L10n.makeToast(
                                context.getApplicationContext(), msg, android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
                break;
            }
            case ACTION_OPEN_CAMERA:
                performHaptic(context);
                OriginOsTweaksEngine.openCamera(context);
                break;
            case ACTION_CLEAR_CLIPBOARD: {
                performHaptic(context);
                final boolean ok = OriginOsTweaksEngine.clearClipboard(context);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        L10n.makeToast(
                                context.getApplicationContext(),
                                ok ? "Буфер обмена очищен" : "Не удалось очистить буфер",
                                android.widget.Toast.LENGTH_SHORT
                        ).show();
                    }
                });
                break;
            }
            case ACTION_ASK_GEMINI_SCREEN:
                performHaptic(context);
                triggerGeminiScreenAsk(context);
                break;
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
                GeminiPowerService svc = instance;
                if (ChatGptLockedVoice.lockedOrScreenOff(context)) {
                    if (svc != null) svc.chatGpt.finish();
                    if (useLockedChatGptVoice(source)) ChatGptLockedVoice.request(context);
                    break;
                }
                boolean panel = useChatGptPanel(source, chatGptVoiceInApp(context));
                if (panel && svc != null && masterEnabledCache && svc.chatGpt.tryShow()) break;
                // The in-app conversation belongs to ChatGPT. Never bind a temporary
                // voice service or track its windows when starting this route.
                if (svc != null) svc.chatGpt.finish();
                ChatGptPowerSession.openApp(context);
                break;
            }
            case ACTION_PERPLEXITY:
                performHaptic(context);
                ScreenCaptureShareHelper.launchExternalAssistantApp(
                        context,
                        new String[]{"ai.perplexity.app.android"},
                        null,
                        null,
                        "Perplexity AI не установлен"
                );
                break;
            case ACTION_ALICE:
                performHaptic(context);
                ScreenCaptureShareHelper.launchExternalAssistantApp(
                        context,
                        new String[]{"com.yandex.searchapp", "ru.yandex.searchplugin", "com.yandex.aliceapp", "com.yandex.browser"},
                        null,
                        "ru.yandex.searchplugin.ACTION_VOICE_SEARCH",
                        "Яндекс / Алиса не установлена"
                );
                break;
            case ACTION_DEFAULT_ASSISTANT: {
                performHaptic(context);
                boolean locked = active != null && active.isKeyguardLockedNow();
                if (active != null) active.boostAccessibilityProfileTemporarily(6_000L);
                if (!VoiceAssistInvoker.invokeActiveDefaultAssistantVoice(context, locked)) {
                    String activePkg = VoiceAssistInvoker.getActiveCustomAssistantPackage(context);
                    if (activePkg != null) {
                        ScreenCaptureShareHelper.launchExternalAssistantApp(
                                context,
                                new String[]{activePkg},
                                null,
                                null,
                                "Выберите ассистента по умолчанию в настройках Android"
                        );
                    } else {
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override
                            public void run() {
                                L10n.makeToast(
                                        context.getApplicationContext(),
                                        "Выберите MUSE или другого ассистента по умолчанию в настройках Android",
                                        android.widget.Toast.LENGTH_LONG
                                ).show();
                            }
                        });
                    }
                }
                break;
            }
            case ACTION_CTS:
            default:
                triggerCircleToSearchUnified(context, source);
                break;
        }
    }

    // ---- Shared BackTap & BottomPill trigger modules (OS specifics delegated to activeEngine) ----

    private void initCtsTriggerModules() {
        if (backTapDetector == null) {
            backTapDetector = new BackTapDetector(this, new BackTapDetector.Listener() {
                @Override
                public void onBackDoubleTap() {
                    if (masterEnabledCache && !foregroundAppBlacklisted && isScreenInteractiveNow() && !isKeyguardLockedNow()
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
                        engine().onBottomPillTouchDown();
                    }
                }

                @Override
                public void onBottomPillHoldArmed() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        engine().onBottomPillHoldArmed();
                    }
                }

                @Override
                public void onBottomPillLongPress() {
                    if (masterEnabledCache && !foregroundAppBlacklisted
                            && isPrefEnabled(GeminiPowerService.this, PREF_BOTTOM_PILL_CTS, false)) {
                        int act = getPrefInt(GeminiPowerService.this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS);
                        engine().onBottomPillLongPress(act);
                    }
                }

                @Override
                public void onBottomPillTouchEnd(boolean holdAttempted, boolean triggeredOrArmed) {
                    engine().onBottomPillTouchEnd(holdAttempted, triggeredOrArmed);
                }
            });
            bottomPillController.setAttachStateObserver(new BottomPillOverlayController.AttachStateObserver() {
                @Override
                public void onOverlayAttachStateChanged(String diagnosticState, boolean unexpectedDetach) {
                    if (unexpectedDetach && masterEnabledCache && bottomPillEnabledCache && !foregroundAppBlacklisted) {
                        ensureTriggersAliveWhileUnlocked();
                    }
                }
            });
        }
        registerScreenStateReceiver();
        applyTriggerConfigsInternal();
    }

    /** Delegates direct double-power shortcut activity straight to the active OEM execution engine. */
    public static void handleDirectDoublePowerBridge(final Context context) {
        if (context == null) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        GeminiPowerService svc = instance;
        if (svc != null) {
            svc.engine().onDirectDoublePowerBridge(context);
            return;
        }
        OemInterceptionDriver drv = OemDriverRegistry.getActiveDriver(appCtx);
        OemExecutionEngineFactory.createForDriver(drv).onDirectDoublePowerBridge(context);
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

    private PocketShortcuts pocket;
    private boolean pocketVisible, appliedPocketVisible;

    boolean pocketAvailable() {
        return masterEnabledCache && screenInteractiveCache && !foregroundAppBlacklisted
                && (!isKeyguardLockedNow() || (pocket != null && pocket.showWhenLocked()));
    }

    void setPocketVisible(boolean visible) {
        if (pocketVisible == visible) return;
        pocketVisible = visible;
        syncHomeLoop();
        refreshAccessibilityProfileInternal();
    }

    static void refreshEdgeVolume() {
        GeminiPowerService svc = instance;
        if (svc == null) return;
        svc.handler.removeCallbacks(svc.applyEdgeSettings);
        svc.handler.post(svc.applyEdgeSettings);
    }

    void executeEdgeAction(int action) {
        if (isVolumeAction(action)) adjustSystemVolume(this, action);
        else executeConfiguredTriggerAction(this, action, "edge");
    }

    private final Runnable applyEdgeSettings = () -> {
        if (instance == this && !waitingForFirstUnlock) syncEdgeVolume();
    };

    private void stopEdgeVolume() {
        if (edgeVolume != null) edgeVolume.close();
        edgeVolume = null;
    }

    private void syncEdgeVolume() {
        if (waitingForFirstUnlock || !masterEnabledCache || foregroundAppBlacklisted
                || !isPrefEnabled(this, EdgeVolumeOverlay.ENABLED, false)) {
            stopEdgeVolume();
            return;
        }
        if (edgeVolume == null) {
            edgeVolume = new EdgeVolumeOverlay(this);
        }
        edgeVolume.sync();
    }

    String homeLoopSummary() {
        return homeLoop == null ? "off" : homeLoop.status();
    }

    static void refreshHomeLoop() {
        GeminiPowerService svc = instance;
        if (svc != null) svc.handler.post(svc::syncHomeLoop);
    }

    void homeLoopProfileChanged() {
        if (instance == this && !waitingForFirstUnlock) refreshAccessibilityProfileInternal();
    }

    void onHomeLoopWrapState(boolean active) {
        if (instance != this || waitingForFirstUnlock) return;
        if (active) {
            badgeRevealAfterMs = SystemClock.uptimeMillis() + 700L;
            if (homeBadgeOverlay != null) homeBadgeOverlay.hideVisualTemporarily();
        } else {
            badgeRevealAfterMs = 0L;
            if (onLauncherForBadges && screenInteractiveCache && IconBadgeEngine.isEnabled(this)) {
                scheduleHomeBadgeSync(50L);
            }
        }
    }

    private void stopHomeLoop() {
        HomeLoopController old = homeLoop;
        homeLoop = null;
        if (old != null) old.close();
    }

    private void pauseHomeLoop() {
        if (homeLoop != null) homeLoop.pauseKeepingCache();
    }

    private void syncHomeLoop() {
        if (instance != this || waitingForFirstUnlock || !masterEnabledCache
                || !isPrefEnabled(this, HomeLoopController.ENABLED, false)
                || !RomProfile.isOriginOs(this)) {
            stopHomeLoop();
            return;
        }
        if (foregroundAppBlacklisted || !screenInteractiveCache || pocketVisible || isKeyguardLockedNow()) {
            pauseHomeLoop();
            return;
        }
        boolean keep = isPrefEnabled(this, HomeLoopController.KEEP_FEED, false);
        boolean smooth = isPrefEnabled(this, HomeLoopController.SMOOTH, true);
        if (homeLoop == null || homeLoop.keepsFeed() != keep || homeLoop.isSmoothWrap() != smooth) {
            stopHomeLoop();
            homeLoop = new HomeLoopController(this, keep, smooth);
        }
        homeLoop.refresh();
    }

    private void applyTriggerConfigsInternal() {
        syncHomeLoop();
        syncEdgeVolume();
        if (pocket != null && !pocketAvailable()) pocket.hide();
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
        boolean prevImeHide = bottomPillImeHideCache;
        boolean prevLandHide = bottomPillLandscapeHideCache;
        bottomPillEnabledCache = isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false);
        if (bottomPillEnabledCache && !prevBottomPillEnabled && masterEnabledCache) {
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
            if (!bottomPillLandscapeHideCache) {
                bottomPillContextHelper.clearPendingFullscreen();
                handler.removeCallbacks(fullscreenConfirmRunnable);
            }
            if (!bottomPillImeHideCache) {
                handler.removeCallbacks(imeDismissWatchdogRunnable);
            }
            boolean hasExcl = hasBottomPillExcludedPackages();
            if (!hasExcl) {
                bottomPillController.setAppExcluded(false);
            }
            bottomPillController.setTapHomeEnabled(isPrefEnabled(this, PREF_BOTTOM_PILL_TAP_HOME, false));
            bottomPillController.configure(
                    pillOn, holdMs, widthDp, heightDp, offsetYDp, offsetXDp,
                    highlight, bottomPillImeHideCache, bottomPillLandscapeHideCache, interactive
            );
            if (pillOn && interactive && (bottomPillImeHideCache || bottomPillLandscapeHideCache || hasExcl)) {
                boolean toggleChanged = (bottomPillEnabledCache != prevBottomPillEnabled)
                        || (bottomPillImeHideCache != prevImeHide)
                        || (bottomPillLandscapeHideCache != prevLandHide)
                        || hasExcl;
                if (toggleChanged) {
                    syncBottomPillImeState();
                } else {
                    scheduleBottomPillContextSync(false);
                }
            }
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

    // ---- BottomPill IME / immersive-fullscreen sync (40 ms trailing-edge throttle) ----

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

    private final Runnable deferredPillResyncRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillEnabledCache && masterEnabledCache) {
                syncBottomPillImeState();
                ensureTriggersAliveWhileUnlocked();
            }
        }
    };

    private final Runnable deferredPillResyncLateRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillEnabledCache && masterEnabledCache) {
                syncBottomPillImeState();
                ensureTriggersAliveWhileUnlocked();
            }
        }
    };

    private final Runnable fullscreenConfirmRunnable = new Runnable() {
        @Override
        public void run() {
            if (bottomPillEnabledCache && bottomPillLandscapeHideCache && masterEnabledCache) {
                syncBottomPillImeState();
            }
        }
    };

    private final Runnable imeDismissWatchdogRunnable = new Runnable() {
        @Override
        public void run() {
            if (!bottomPillEnabledCache || !bottomPillImeHideCache || !masterEnabledCache
                    || bottomPillController == null || !bottomPillController.isImeVisible()) {
                return;
            }
            // Ultra-lightweight check: only inspect window types (ZERO w.getRoot() Binder IPC!)
            if (isAnyImeWindowPresentFast()) {
                handler.postDelayed(this, 2000L);
            } else {
                syncBottomPillImeState();
            }
        }
    };

    private boolean isAnyImeWindowPresentFast() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w != null && w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isGamePackageCached(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        Boolean cached = gamePackageCache.get(pkg);
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean isGame = false;
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            if (ai != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ai.category == ApplicationInfo.CATEGORY_GAME) {
                    isGame = true;
                } else if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) {
                    isGame = true;
                }
            }
        } catch (Throwable ignored) {
        }
        if (gamePackageCache.size() >= 64) {
            gamePackageCache.clear();
        }
        gamePackageCache.put(pkg, Boolean.valueOf(isGame));
        return isGame;
    }

    private void syncBottomPillImeState() {
        long now = SystemClock.elapsedRealtime();
        lastPillContextSyncMs = now;
        if (bottomPillController == null || !bottomPillEnabledCache) {
            return;
        }
        boolean hasExcl = hasBottomPillExcludedPackages();
        if (!bottomPillImeHideCache && !bottomPillLandscapeHideCache && !hasExcl) {
            handler.removeCallbacks(fullscreenConfirmRunnable);
            handler.removeCallbacks(imeDismissWatchdogRunnable);
            bottomPillContextHelper.clearPendingFullscreen();
            bottomPillController.updateContextFlags(false, false, Boolean.FALSE);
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
        boolean onLauncher = false;
        String activeNonLauncherPkg = "";
        boolean activeAppCoversFullScreen = false;
        String fallbackAppPkg = "";
        boolean fallbackAppCovers = false;
        int fallbackBestLayer = Integer.MIN_VALUE;
        int pillOffsetYDp = bottomPillController.getOffsetYDp();
        int pillHeightDp = bottomPillController.getHeightDp();
        OemInterceptionDriver drv = driver();
        EffectiveDriverConfig cfg = profile();
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w == null) continue;
                    int type = w.getType();
                    if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        Rect r = new Rect();
                        w.getBoundsInScreen(r);
                        if (BottomPillContextHelper.isImeOverlappingBottomZone(
                                r.left, r.top, r.right, r.bottom,
                                displayW, displayH, density, pillOffsetYDp, pillHeightDp)) {
                            imeShown = true;
                        }
                    } else if (type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                        Rect r = new Rect();
                        w.getBoundsInScreen(r);
                        if (BottomPillContextHelper.isFullWidthStatusBarRect(
                                r.left, r.top, r.width(), r.height(), displayW)) {
                            statusBarVisible = true;
                        }
                    } else if (type == AccessibilityWindowInfo.TYPE_APPLICATION
                            && (hasExcl || bottomPillLandscapeHideCache)) {
                        Rect appRect = new Rect();
                        w.getBoundsInScreen(appRect);
                        AccessibilityNodeInfo root = w.getRoot();
                        if (root != null) {
                            CharSequence p = root.getPackageName();
                            String pkg = p != null ? p.toString() : "";
                            root.recycle();
                            if (!pkg.isEmpty() && !drv.isNonReturnableSystemPackage(pkg, cfg)) {
                                boolean covers = appRect.left <= 8
                                        && appRect.top <= 8
                                        && (displayW <= 0 || appRect.right >= displayW - 8)
                                        && (displayH <= 0 || appRect.bottom >= displayH - 8);
                                if (w.isActive() || w.isFocused()) {
                                    if (drv.isLauncherPackage(pkg) || drv.isRecentsPackage(pkg)) {
                                        onLauncher = true;
                                        lastObservedPillAppPkg = pkg;
                                    } else {
                                        activeNonLauncherPkg = pkg;
                                        activeAppCoversFullScreen = covers;
                                        lastObservedPillAppPkg = pkg;
                                    }
                                } else if (w.getLayer() > fallbackBestLayer) {
                                    fallbackBestLayer = w.getLayer();
                                    fallbackAppPkg = pkg;
                                    fallbackAppCovers = covers;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        if (!onLauncher && activeNonLauncherPkg.isEmpty() && !fallbackAppPkg.isEmpty()) {
            if (drv.isLauncherPackage(fallbackAppPkg) || drv.isRecentsPackage(fallbackAppPkg)) {
                onLauncher = true;
                lastObservedPillAppPkg = fallbackAppPkg;
            } else {
                activeNonLauncherPkg = fallbackAppPkg;
                activeAppCoversFullScreen = fallbackAppCovers;
                lastObservedPillAppPkg = fallbackAppPkg;
            }
        }

        boolean wasImeShown = lastImeShownState;
        lastImeShownState = imeShown;
        if (imeShown && bottomPillImeHideCache) {
            handler.removeCallbacks(imeDismissWatchdogRunnable);
            handler.postDelayed(imeDismissWatchdogRunnable, 2000L);
        } else {
            handler.removeCallbacks(imeDismissWatchdogRunnable);
            if (wasImeShown) {
                handler.removeCallbacks(deferredPillResyncRunnable);
                handler.removeCallbacks(deferredPillResyncLateRunnable);
                handler.postDelayed(deferredPillResyncRunnable, 180L);
                handler.postDelayed(deferredPillResyncLateRunnable, 420L);
            }
        }

        boolean isGameApp = bottomPillLandscapeHideCache
                && !activeNonLauncherPkg.isEmpty()
                && isGamePackageCached(activeNonLauncherPkg);
        boolean immersiveFullscreen = bottomPillContextHelper.evaluatePortraitImmersiveFullscreenDebounced(
                bottomPillLandscapeHideCache,
                activeNonLauncherPkg,
                activeAppCoversFullScreen,
                statusBarVisible,
                imeShown,
                isGameApp,
                now
        );
        handler.removeCallbacks(fullscreenConfirmRunnable);
        if (bottomPillLandscapeHideCache && bottomPillContextHelper.hasPendingFullscreenConfirmation()) {
            handler.postDelayed(fullscreenConfirmRunnable, bottomPillContextHelper.getRemainingFullscreenConfirmMs(now));
        }

        Boolean excludedUpdate = null;
        if (!hasExcl) {
            excludedUpdate = Boolean.FALSE;
        } else if (onLauncher) {
            excludedUpdate = Boolean.FALSE;
        } else if (!activeNonLauncherPkg.isEmpty()
                && !GoogleVoiceSessionHelper.GSA_PKG.equals(activeNonLauncherPkg)
                && !"com.google.android.apps.bard".equals(activeNonLauncherPkg)) {
            excludedUpdate = Boolean.valueOf(isBottomPillPackageExcluded(this, activeNonLauncherPkg));
        }

        bottomPillController.updateContextFlags(
                bottomPillImeHideCache && imeShown,
                immersiveFullscreen,
                excludedUpdate
        );
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        syncHomeLoop();
        if (edgeVolume != null) edgeVolume.sync();
        if (bottomPillController != null && bottomPillEnabledCache) {
            syncBottomPillImeState();
            handler.removeCallbacks(deferredPillResyncRunnable);
            handler.postDelayed(deferredPillResyncRunnable, 180L);
        }
    }

    // ---- Dynamic 5-Mode Eco AccessibilityService profile, Master Switch & Unlock self-healing ----

    public static final int A11Y_MODE_OFF = 0;
    public static final int A11Y_MODE_BLACKLISTED = 1;
    public static final int A11Y_MODE_SCREEN_OFF_SLEEP = 2;
    public static final int A11Y_MODE_ECO_IDLE = 3;
    public static final int A11Y_MODE_BOOST_ACTIVE = 4;

    /**
     * Pure-JVM 5-mode Accessibility profile selector:
     *  - OFF / Blacklisted -> minimal/zero events
     *  - Screen OFF -> STATE_CHANGED only (no AOD clock/notification wakeups; catches Hi Jovi & Power wakes)
     *  - Eco Idle (99.5% of daytime) -> STATE_CHANGED + WINDOWS_CHANGED @ 100ms, NO CONTENT_CHANGED,
     *    NO FLAG_INCLUDE_NOT_IMPORTANT_VIEWS, NO FLAG_REPORT_VIEW_IDS (restores ViewRootImpl pruning!)
     *  - Boost Active (only ~15s during voice session / CTS / ChatGPT / setup wizards) -> full inspection
     */
    public static int resolveAccessibilityProfileMode(
            boolean masterOn, boolean blacklisted, boolean screenOn, boolean boostActive) {
        return resolveAccessibilityProfileMode(masterOn, blacklisted, screenOn, boostActive, false);
    }

    /**
     * Explicit user-initiated automation wizards (e.g. AutoStart / BlueLM setup) MUST always receive
     * A11Y_MODE_BOOST_ACTIVE (with FLAG_INCLUDE_NOT_IMPORTANT_VIEWS + FLAG_REPORT_VIEW_IDS), even
     * if gestures are paused or an app is blacklisted — otherwise OriginOS SoftPermissionDetailActivity
     * hides the real inner leaf Switch and exposes only the broken outer wrapper (checked=false!).
     */
    public static int resolveAccessibilityProfileMode(
            boolean masterOn, boolean blacklisted, boolean screenOn, boolean boostActive, boolean wizardActive) {
        if (wizardActive) return A11Y_MODE_BOOST_ACTIVE;
        if (!masterOn) return A11Y_MODE_OFF;
        if (blacklisted) return A11Y_MODE_BLACKLISTED;
        if (boostActive) return A11Y_MODE_BOOST_ACTIVE;
        if (!screenOn) return A11Y_MODE_SCREEN_OFF_SLEEP;
        return A11Y_MODE_ECO_IDLE;
    }

    private final Runnable a11yBoostExpireRunnable = new Runnable() {
        @Override
        public void run() {
            refreshAccessibilityProfileInternal();
        }
    };

    private final Runnable wakeEventsExpireRunnable = this::refreshAccessibilityProfileInternal;

    private void boostAccessibilityProfileTemporarily(long durationMs) {
        long targetUntil = SystemClock.elapsedRealtime() + Math.max(2000L, durationMs);
        if (targetUntil > a11yBoostUntilMs) {
            a11yBoostUntilMs = targetUntil;
        }
        handler.removeCallbacks(a11yBoostExpireRunnable);
        handler.postDelayed(a11yBoostExpireRunnable, Math.max(2000L, a11yBoostUntilMs - SystemClock.elapsedRealtime()) + 120L);
        refreshAccessibilityProfileInternal();
    }

    private boolean isAccessibilityBoostActiveNow() {
        long now = SystemClock.elapsedRealtime();
        if (a11yBoostUntilMs > 0L && now < a11yBoostUntilMs) {
            return true;
        }
        return voiceSession.isSessionActive()
                || chatGpt.isActive()
                || AutoStartAutomationEngine.isActive()
                || BlueLmPowerWakeupEngine.isActive();
    }

    private void refreshAccessibilityProfileInternal() {
        applyDynamicAccessibilityProfile(masterEnabledCache, foregroundAppBlacklisted);
    }

    public static boolean shouldIncludeLauncherScrollEvents(
            int targetMode, boolean badgesEnabled, boolean onLauncher, boolean hasBadges, boolean pocketVisible) {
        if (pocketVisible && targetMode != A11Y_MODE_OFF) {
            return true;
        }
        return (targetMode == A11Y_MODE_ECO_IDLE || targetMode == A11Y_MODE_BOOST_ACTIVE)
                && onLauncher && badgesEnabled && hasBadges;
    }

    public static long resolveNotificationTimeoutMs(int targetMode, boolean wantBadgeScroll, boolean pocketVisible) {
        if (pocketVisible && targetMode != A11Y_MODE_OFF) {
            return 35L;
        }
        if (targetMode == A11Y_MODE_OFF) return 1000L;
        if (targetMode == A11Y_MODE_BLACKLISTED) return 250L;
        if (targetMode == A11Y_MODE_SCREEN_OFF_SLEEP) return 120L;
        if (targetMode == A11Y_MODE_ECO_IDLE) {
            return wantBadgeScroll ? 0L : 100L;
        }
        return 30L;
    }

    private void applyDynamicAccessibilityProfile(boolean masterOn, boolean blacklisted) {
        boolean wizardActive = AutoStartAutomationEngine.isActive() || BlueLmPowerWakeupEngine.isActive();
        boolean boost = masterOn && !blacklisted && isAccessibilityBoostActiveNow();
        int targetMode = resolveAccessibilityProfileMode(masterOn, blacklisted, screenInteractiveCache, boost, wizardActive);
        boolean badgesWanted = IconBadgeEngine.isEnabled(this) && IconBadgeEngine.hasAnyActiveDisplayBadges(this);
        boolean wantBadgeScroll = (targetMode == A11Y_MODE_ECO_IDLE || targetMode == A11Y_MODE_BOOST_ACTIVE)
                && onLauncherForBadges && badgesWanted;
        boolean loopScroll = (targetMode == A11Y_MODE_ECO_IDLE || targetMode == A11Y_MODE_BOOST_ACTIVE)
                && homeLoop != null && homeLoop.watching() && !pocketVisible && !wizardActive;
        boolean wantScroll = loopScroll || shouldIncludeLauncherScrollEvents(
                targetMode, badgesWanted, onLauncherForBadges, badgesWanted, pocketVisible);
        // OriginOS can announce its panel via content before the window list is ready.
        // Keep this window short and never enable it while asleep or in a wizard.
        boolean immediateWakeEvents = screenInteractiveCache && !pocketVisible && !wizardActive
                && (targetMode == A11Y_MODE_ECO_IDLE || targetMode == A11Y_MODE_BOOST_ACTIVE)
                && activeEngine != null && activeEngine.immediateWakeEventsUntilMs() > SystemClock.elapsedRealtime();
        if (targetMode == appliedA11yProfileMode && wantScroll == appliedLauncherScrollFlag
                && loopScroll == appliedLoopScroll
                && immediateWakeEvents == appliedImmediateWakeEvents
                && wantBadgeScroll == appliedBadgeScrollFlag && appliedPocketVisible == pocketVisible) {
            return;
        }
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) {
                // A failed wake transition must not validate the old sleep profile.
                invalidateGestureProfile();
                return;
            }
            if (targetMode == A11Y_MODE_OFF) {
                info.eventTypes = 0;
                info.flags = 0;
                info.notificationTimeout = 1000L;
                voiceContentEventsEnabled = false;
            } else if (targetMode == A11Y_MODE_BLACKLISTED) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT;
                info.notificationTimeout = 250L;
                voiceContentEventsEnabled = false;
            } else if (targetMode == A11Y_MODE_SCREEN_OFF_SLEEP) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
                info.flags = AccessibilityServiceInfo.DEFAULT;
                info.notificationTimeout = 120L;
                voiceContentEventsEnabled = false;
            } else if (targetMode == A11Y_MODE_ECO_IDLE) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                        | (wantScroll ? AccessibilityEvent.TYPE_VIEW_SCROLLED : 0);
                info.flags = AccessibilityServiceInfo.DEFAULT
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                info.notificationTimeout = resolveNotificationTimeoutMs(targetMode, wantBadgeScroll, pocketVisible);
                voiceContentEventsEnabled = false;
            } else {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                        | (wantScroll ? AccessibilityEvent.TYPE_VIEW_SCROLLED : 0);
                info.flags = AccessibilityServiceInfo.DEFAULT
                        | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                info.notificationTimeout = resolveNotificationTimeoutMs(targetMode, wantBadgeScroll, pocketVisible);
                voiceContentEventsEnabled = true;
            }
            if (immediateWakeEvents) {
                info.eventTypes |= AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
                info.notificationTimeout = 0L;
            }
            if (loopScroll) {
                info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                if (RomProfile.isOriginOs(this)) {
                    // OriginOS prunes workspace ExploreCellLayout containers in ECO_IDLE without this flag.
                    info.flags |= AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                }
                info.notificationTimeout = 0L;
            }
            if (wantBadgeScroll) {
                // In the compact OriginOS tree the page containers are pruned.
                // Keep them only while following visible badges on the launcher.
                if (RomProfile.isOriginOs(this)) {
                    info.flags |= AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                }
                info.eventTypes |= AccessibilityEvent.TYPE_VIEW_CLICKED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
                info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            }
            if (pocketVisible && targetMode != A11Y_MODE_OFF) {
                info.eventTypes |= AccessibilityEvent.TYPE_VIEW_SCROLLED
                        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
                info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                info.notificationTimeout = 35L;
            }
            setServiceInfo(info);
            expectedEventMask = info.eventTypes;
            expectedEventFlags = info.flags;
            expectedEventTimeout = info.notificationTimeout;
            appliedA11yProfileMode = targetMode;
            appliedLauncherScrollFlag = wantScroll;
            appliedLoopScroll = loopScroll;
            appliedBadgeScrollFlag = wantBadgeScroll;
            appliedImmediateWakeEvents = immediateWakeEvents;
            appliedPocketVisible = pocketVisible;
        } catch (RuntimeException unavailable) {
            invalidateGestureProfile();
        }
    }

    private void invalidateGestureProfile() {
        boolean wasValid = appliedA11yProfileMode >= 0;
        appliedA11yProfileMode = -1;
        // Only the first failure can start a check. A failed retry cannot rearm itself.
        if (wasValid && KaiGuard.observing()) requestKaiGuardCheck();
    }

    private final Runnable periodicUpdateCheckRunnable = new Runnable() {
        @Override
        public void run() {
            if (!masterEnabledCache) {
                return;
            }
            // Never wake Wi-Fi/cellular radio while screen is off (zero overnight modem drain)
            if (isScreenInteractiveNow()) {
                if (AppUpdateManager.isBackgroundCheckDue(GeminiPowerService.this)) {
                    UpdateNotificationHelper.checkAndNotifyInBackground(GeminiPowerService.this, false);
                }
                RemoteProfileManager.syncIfDueAsync(GeminiPowerService.this, false, null);
            }
            handler.postDelayed(this, 30L * 60L * 1000L);
        }
    };

    private void applyMasterSwitchStateInternal(boolean enabled) {
        if (!enabled) {
            stopHomeLoop();
            stopEdgeVolume();
            chatGpt.finish();
            handler.removeCallbacksAndMessages(null);
            pillContextSyncScheduled = false;
            voiceSession.cancelSession();
            foregroundAppBlacklisted = false;
            if (activeEngine != null) {
                activeEngine.resetCycleState();
            }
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
            onLauncherForBadges = false;
            badgeOverviewActive = false;
            badgeWindowId = -1;
            if (homeBadgeOverlay != null) {
                homeBadgeOverlay.hideAndDetach();
            }
            applyDynamicAccessibilityProfile(false, false);
            syncDoublePowerBridgeComponent(this, false);
            KeepAliveShieldService.stopShield(this);
            WakeWordService.stopServiceSafe(this);
            TriggerActivity.pauseSystemSettingsIfPermitted(this);
            try {
                File tmpShot = ScreenshotProvider.getScreenshotFile(this);
                if (tmpShot != null && tmpShot.exists()) {
                    tmpShot.delete();
                }
            } catch (Throwable ignored) {
            }
        } else {
            screenInteractiveCache = isScreenInteractiveNow();
            applyDynamicAccessibilityProfile(true, foregroundAppBlacklisted);
            setupAudioRecordingMonitor();
            initCtsTriggerModules();
            GestureProtection.checkOnConnect(this);
            scheduleServiceCheck();
            if (IconBadgeEngine.isEnabled(this)) {
                KaiNotificationListenerService.requestResync(this);
                scheduleHomeBadgeRecoveryChecks();
            }
            KeepAliveShieldService.syncState(this);
            WakeWordService.syncState(this);
            TriggerActivity.ensureSystemSettingsIfPermitted(this);
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
            handler.removeCallbacks(periodicUpdateCheckRunnable);
            handler.postDelayed(periodicUpdateCheckRunnable, 15000L);
        }
        MasterToggleTileService.requestSync(this);
        notifyStatusChanged();
    }

    private int expectedEventMask, expectedEventFlags, recoveryCount, checkAttempts;
    private long expectedEventTimeout;
    private int guardCheckCount;
    // Main-thread only, used to confirm delivery of our own dialog's window event.
    private int ownWindowSequence;

    int ownWindowSequence() { return ownWindowSequence; }

    // Session-local proof from the explicit "Check service" dialog only.
    private volatile String ownWindowProbe = "not_tested";
    void recordWindowProbe(boolean received) { ownWindowProbe = received ? "received" : "unconfirmed"; }
    String windowProbe() { return ownWindowProbe; }

    private AccessibilityServiceInfo currentServiceInfo() {
        try {
            return getServiceInfo();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private boolean profileMatches(AccessibilityServiceInfo actual) {
        return actual != null && !needsProfileRestore(appliedA11yProfileMode, expectedEventMask,
                expectedEventFlags, actual.eventTypes, actual.flags, expectedEventTimeout, actual.notificationTimeout);
    }

    boolean gestureProfileReady() {
        return masterEnabledCache && screenReceiverRegistered && screenInteractiveCache
                && (expectedEventMask & AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) != 0
                && profileMatches(currentServiceInfo());
    }

    boolean gesturesExcluded() { return foregroundAppBlacklisted; }

    boolean rearSensorReceiving() {
        return backTapDetector != null && backTapDetector.receiving(SystemClock.elapsedRealtime());
    }

    boolean pillHidden() {
        return bottomPillController != null && bottomPillController.isHiddenByContext();
    }

    boolean pillAttached() {
        return bottomPillController != null && bottomPillController.isTrulyAttached();
    }

    private long nextWakeCheckMs;
    private final Runnable serviceCheck = this::checkServiceConnection;

    // Bounded checks after bind, wake or settings changes. No polling in sleep.
    private void scheduleServiceCheck() {
        handler.removeCallbacks(guardProfileCheck);
        handler.removeCallbacks(serviceCheck);
        checkAttempts = 0;
        handler.postDelayed(serviceCheck, 600L);
    }

    static boolean needsProfileRestore(int mode, int mask, int flags, int actualMask, int actualFlags,
                                       long timeout, long actualTimeout) {
        return mode < 0 || mask != actualMask || (flags & actualFlags) != flags || timeout != actualTimeout;
    }

    // Local checks on an authorised connection and after its stability window.
    // Existing wake/bind checks take priority. Never change permission settings.
    void requestKaiGuardCheck() {
        if (instance != this || waitingForFirstUnlock || !masterEnabledCache || foregroundAppBlacklisted
                || !screenInteractiveCache || handler.hasCallbacks(serviceCheck)
                || handler.hasCallbacks(guardProfileCheck)) return;
        handler.postDelayed(guardProfileCheck, 600L);
    }

    private final Runnable guardProfileCheck = () -> {
        if (instance != this || waitingForFirstUnlock || !masterEnabledCache || foregroundAppBlacklisted
                || !KaiGuard.observing() || !screenInteractiveCache || !isScreenInteractiveNow()
                || handler.hasCallbacks(serviceCheck)) return;
        GestureSetupCheck.State state = GestureSetupCheck.read(this);
        if (!state.ready() || state.global != 1) return;
        guardCheckCount++;
        if (!checkGestureProfile() || isKeyguardLockedNow()) return;
        // Only local repairs. The regular wake path also reapplies power key
        // settings and must not run as a side effect of a KaiGuard check.
        if (backTapDetector != null && backTapDetector.isEnabled()) {
            backTapDetector.setScreenInteractive(true);
            backTapDetector.retryIfSilent(SystemClock.elapsedRealtime());
        }
        if (bottomPillEnabledCache && bottomPillController != null
                && !bottomPillController.isHiddenByContext() && !bottomPillController.isAttachedOrPending()
                && !isGoogleFloatyVisible()) {
            bottomPillController.setScreenInteractive(true);
        }
    };

    private boolean checkGestureProfile() {
        AccessibilityServiceInfo actual = currentServiceInfo();
        if (actual == null) return false;
        if (profileMatches(actual)) return true;
        appliedA11yProfileMode = -1;
        refreshAccessibilityProfileInternal();
        // Re-read the service configuration before counting a recovery.
        if (!profileMatches(currentServiceInfo())) return false;
        recoveryCount++;
        return true;
    }

    private void checkServiceConnection() {
        if (instance != this || waitingForFirstUnlock || !masterEnabledCache) return;
        if (!screenReceiverRegistered) registerScreenStateReceiver();
        if (!isScreenInteractiveNow()) return;
        recoverMissedWake();
        boolean profileReady = checkGestureProfile();
        ensureTriggersAliveWhileUnlocked();
        boolean pending = !profileReady || !screenReceiverRegistered;
        if (!foregroundAppBlacklisted && !isKeyguardLockedNow()) {
            if (backTapDetector != null && backTapDetector.isEnabled() && backTapDetector.isHardwareSupported()) {
                long now = SystemClock.elapsedRealtime();
                // A registration can survive sleep while its data stream has stopped.
                if (checkAttempts == 1) backTapDetector.retryIfSilent(now);
                pending |= !backTapDetector.receiving(now);
            }
            pending |= bottomPillEnabledCache && !pillHidden() && !pillAttached();
        }
        if (pending && ++checkAttempts < 3) {
            handler.postDelayed(serviceCheck, checkAttempts * 1200L);
        }
    }

    private void notifyEngineAwake(boolean unlocked) {
        handler.removeCallbacks(wakeEventsExpireRunnable);
        if (activeEngine == null) return;
        activeEngine.onScreenOn(unlocked);
        long remaining = activeEngine.immediateWakeEventsUntilMs() - SystemClock.elapsedRealtime();
        if (remaining > 0L) handler.postDelayed(wakeEventsExpireRunnable, remaining);
    }

    private void recoverMissedWake() {
        if (screenInteractiveCache || !masterEnabledCache) return;
        screenInteractiveCache = true;
        recoveryCount++;
        notifyEngineAwake(!isKeyguardLockedNow());
        refreshAccessibilityProfileInternal();
        reconcileInteractiveTriggers(false);
        scheduleStaggeredUnlockReconcile();
        WakeWordService.onScreenStateChanged(true);
        if (IconBadgeEngine.isEnabled(this) && !isKeyguardLockedNow()) {
            KaiNotificationListenerService.requestResync(this);
            scheduleHomeBadgeRecoveryChecks();
        }
    }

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
        syncHomeLoop();
        if (screenOn) syncEdgeVolume();
        else stopEdgeVolume();
        if (backTapDetector != null) {
            backTapDetector.setScreenInteractive(interactive);
        }
        if (bottomPillController != null) {
            if (interactive && !isGoogleFloatyVisible()) {
                bottomPillController.setTemporarilySuppressed(false);
            }
            bottomPillController.setScreenInteractive(interactive);
            if (interactive && bottomPillEnabledCache) {
                syncBottomPillImeState();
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
                if (waitingForFirstUnlock) {
                    if (BootReceiver.isUserStorageUnlocked(GeminiPowerService.this)) {
                        initializeAfterUnlock();
                    }
                    return;
                }
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    voiceSession.cancelPowerRetry();
                    screenInteractiveCache = false;
                    handler.removeCallbacks(serviceCheck);
                    handler.removeCallbacks(guardProfileCheck);
                    handler.removeCallbacks(wakeEventsExpireRunnable);
                    if (pocket != null) pocket.screenOff();
                    pauseHomeLoop();
                    stopEdgeVolume();
                    a11yBoostUntilMs = 0L;
                    handler.removeCallbacks(a11yBoostExpireRunnable);
                    chatGpt.finish();
                    handler.removeCallbacks(unlockReconcileRunnable);
                    if (backTapDetector != null) {
                        backTapDetector.setScreenInteractive(false);
                    }
                    if (bottomPillController != null) {
                        bottomPillController.setScreenInteractive(false);
                    }
                    onLauncherForBadges = false;
                    badgeOverviewActive = false;
                    badgeWindowId = -1;
                    handler.removeCallbacks(homeBadgeSyncRunnable);
                    handler.removeCallbacks(homeBadgeSettleVerifyRunnable);
                    handler.removeCallbacks(homeBadgeRecoveryRunnable);
                    if (homeBadgeOverlay != null) {
                        homeBadgeOverlay.hideAndDetach();
                    }
                    if (activeEngine != null) {
                        activeEngine.onScreenOff();
                    }
                    applyDynamicAccessibilityProfile(masterEnabledCache, foregroundAppBlacklisted);
                    WakeWordService.onScreenStateChanged(false);
                } else if (Intent.ACTION_SCREEN_ON.equals(action)
                        || Intent.ACTION_USER_PRESENT.equals(action)
                        || Intent.ACTION_USER_UNLOCKED.equals(action)) {
                    screenInteractiveCache = true;
                    boolean fromUserPresent = Intent.ACTION_USER_PRESENT.equals(action)
                            || Intent.ACTION_USER_UNLOCKED.equals(action);
                    notifyEngineAwake(fromUserPresent);
                    applyDynamicAccessibilityProfile(masterEnabledCache, foregroundAppBlacklisted);
                    reconcileInteractiveTriggers(fromUserPresent);
                    if (pocket != null) pocket.resumeIfExpanded();
                    scheduleStaggeredUnlockReconcile();
                    scheduleServiceCheck();
                    WakeWordService.onScreenStateChanged(true);
                    if (fromUserPresent) {
                        WakeWordService.onUserUnlocked();
                        if (masterEnabledCache && IconBadgeEngine.isEnabled(GeminiPowerService.this)) {
                            KaiNotificationListenerService.requestResync(GeminiPowerService.this);
                            scheduleHomeBadgeRecoveryChecks();
                        }
                    }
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

    // ---- Screenshot capture & Lens / Gemini Screen Ask dispatch ----

    public static void triggerLensScreenSearch(final Context context) {
        GeminiPowerService svc = instance;
        if (svc != null) ScreenCaptureShareHelper.captureAndDispatch(svc, svc.handler, context, false);
    }

    public static void triggerGeminiScreenAsk(final Context context) {
        GeminiPowerService svc = instance;
        if (svc != null) ScreenCaptureShareHelper.captureAndDispatch(svc, svc.handler, context, true);
    }

    public static void triggerGeminiCustomPrompt(final Context context, final String promptText) {
        ScreenCaptureShareHelper.dispatchCustomPrompt(context, promptText, false);
    }

    public static void triggerGeminiCustomPrompt(final Context context, final String promptText, final boolean directChat) {
        ScreenCaptureShareHelper.dispatchCustomPrompt(context, promptText, directChat);
    }

    // ---- AccessibilityService lifecycle ----

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        ownWindowProbe = "not_tested";
        appliedA11yProfileMode = -1;
        if (instance == this && !waitingForFirstUnlock) {
            screenInteractiveCache = isScreenInteractiveNow();
            refreshAccessibilityProfileInternal();
            if (masterEnabledCache) {
                reconcileInteractiveTriggers(false);
                scheduleServiceCheck();
            }
            KaiGuard.bindingChanged();
            return;
        }
        if (!BootReceiver.isUserStorageUnlocked(this)) {
            registerScreenStateReceiver();
            if (!BootReceiver.isUserStorageUnlocked(this)) return;
        }
        initializeAfterUnlock();
    }

    private void initializeAfterUnlock() {
        waitingForFirstUnlock = false;
        instance = this;
        if (pocket == null) pocket = new PocketShortcuts(this);
        OemDriverRegistry.addConfigUpdateListener(profileUpdateListener);
        OemDriverRegistry.ensureInitialized(this);
        driver();
        OemExecutionEngine eng = engine();
        handler.post(this::refreshLocalDriver);
        OemDriverRegistry.logActiveDriverSummary(this);
        Log.i(TAG, "activeEngine=" + eng.getClass().getSimpleName() + " (family=" + eng.getEngineId() + ")");
        LocalCrashLog.installCrashHandler(this);
        boolean masterOn = isMasterEnabled(this);
        getExcludedPackages(this);
        VoiceAssistInvoker.warmUp();
        if (ShizukuHelper.isShizukuInstalled(this)) {
            ShizukuHelper.requestBinderAsync(this);
        }
        applyMasterSwitchStateInternal(masterOn);
        if (pocket != null) pocket.resumeIfExpanded();
        KaiGuard.bindingChanged();
        eng.seedInitialForegroundApp();
        RemoteProfileManager.syncIfDueAsync(this, false, null);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        if (!waitingForFirstUnlock && masterEnabledCache) {
            KeepAliveShieldService.syncState(this);
            UpdateNotificationHelper.schedulePeriodicAlarm(this);
        }
    }

    @Override
    public void onDestroy() {
        stopHomeLoop();
        stopEdgeVolume();
        if (waitingForFirstUnlock) {
            unregisterScreenStateReceiver();
            handler.removeCallbacksAndMessages(null);
            super.onDestroy();
            return;
        }
        if (pocket != null) pocket.close();
        chatGpt.finish();
        OemDriverRegistry.removeConfigUpdateListener(profileUpdateListener);
        OemExecutionEngine eng = activeEngine;
        if (eng != null) {
            eng.onDetach();
            activeEngine = null;
        }
        handler.removeCallbacksAndMessages(null);
        pillContextSyncScheduled = false;
        appliedA11yProfileMode = -1;
        onLauncherForBadges = false;
        badgeOverviewActive = false;
        badgeWindowId = -1;
        appliedLauncherScrollFlag = false;
        voiceSession.cancelSession();
        unregisterScreenStateReceiver();
        if (backTapDetector != null) {
            backTapDetector.destroy();
            backTapDetector = null;
        }
        if (bottomPillController != null) {
            bottomPillController.destroy();
            bottomPillController = null;
        }
        if (homeBadgeOverlay != null) {
            homeBadgeOverlay.destroy();
            homeBadgeOverlay = null;
        }
        unregisterAudioRecordingMonitor();
        if (instance == this) {
            boolean adaptive = GestureProtection.automatic(this);
            instance = null;
            KaiGuard.bindingChanged();
            if (adaptive) KeepAliveShieldService.stopShield(this);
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

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (waitingForFirstUnlock) {
            if (!screenReceiverRegistered && BootReceiver.isUserStorageUnlocked(this)) initializeAfterUnlock();
            else return;
        }
        if (!screenInteractiveCache && masterEnabledCache
                && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            long now = SystemClock.elapsedRealtime();
            if (now >= nextWakeCheckMs) {
                nextWakeCheckMs = now + 350L;
                if (isScreenInteractiveNow()) {
                    recoverMissedWake();
                    scheduleServiceCheck();
                }
            }
        }
        CharSequence pkgCs = event.getPackageName();
        String pkg = pkgCs != null ? pkgCs.toString() : "";
        int evType = event.getEventType();
        if (homeLoop != null && !pocketVisible && !AutoStartAutomationEngine.isActive()
                && !BlueLmPowerWakeupEngine.isActive()) {
            try { homeLoop.event(event, pkg, evType); } catch (RuntimeException ignored) { }
        }
        if (edgeVolume != null && evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            edgeVolume.onWindow(pkg);
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && voiceSession.appMic.pending()) {
                voiceSession.appMic.observe(pkg, event.getClassName(), event.getWindowId());
            }
            voiceSession.observeWindow(pkg, event.getClassName(), event.getWindowId(),
                    evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && masterEnabledCache
                && getPackageName().equals(pkg)) ownWindowSequence++;
        if (evType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && masterEnabledCache
                && screenInteractiveCache && IconBadgeEngine.isEnabled(this)) {
            onBadgeWindowsChanged(event);
        }
        if (AutoStartAutomationEngine.isActive()) {
            AutoStartAutomationEngine.onAccessibilityEvent(this, event, pkg);
            return;
        }
        if (BlueLmPowerWakeupEngine.isActive()) {
            BlueLmPowerWakeupEngine.onAccessibilityEvent(this, event, pkg);
            return;
        }
        if (!masterEnabledCache) {
            return;
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && appliedBadgeScrollFlag
                && onLauncherForBadges && !pkg.isEmpty() && driver().isLauncherPackage(pkg)) {
            int change = event.getContentChangeTypes();
            if (change == AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED
                    || (change & (AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
                    | AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED
                    | AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED
                    | AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_TITLE)) != 0) {
                onBadgeLayoutChanged();
            }
            if (appliedA11yProfileMode == A11Y_MODE_ECO_IDLE && !pocketVisible) return;
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && appliedImmediateWakeEvents && appliedA11yProfileMode == A11Y_MODE_ECO_IDLE) {
            // Only route the assistant's own events. Do not inspect unrelated lockscreen content.
            if (!pkg.isEmpty() && driver().isNativeAssistantPackage(pkg, getActiveProfile())) {
                engine().onAccessibilityEvent(event, pkg, evType);
            }
            return;
        }
        if (pocket != null) pocket.event(pkg, evType);
        if (evType == AccessibilityEvent.TYPE_VIEW_CLICKED && appliedBadgeScrollFlag) {
            if (onLauncherForBadges && homeBadgeOverlay != null && driver().isLauncherPackage(pkg)) {
                homeBadgeOverlay.hideVisualTemporarily();
                onLauncherBadgeTouchDown();
                // A cold-start splash can keep the previous window active until
                // Android delivers the new app's first window event.
                badgeRevealAfterMs = lastLauncherMotionMs + 720L;
            }
            if (!pocketVisible) return;
        }
        if (evType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            if (onLauncherForBadges && screenInteractiveCache && IconBadgeEngine.isEnabled(this)
                    && driver().isLauncherPackage(pkg)) {
                lastLauncherMotionMs = SystemClock.uptimeMillis();
                badgeRevealAfterMs = lastLauncherMotionMs + 140L;
                if (homeBadgeOverlay != null && !homeBadgeOverlay.startPageMotion()) {
                    homeBadgeOverlay.hideVisualTemporarily();
                }
                handler.removeCallbacks(homeBadgeSettleVerifyRunnable);
                handler.removeCallbacks(homeBadgeRecoveryRunnable);
                scheduleHomeBadgeSync(170L);
                handler.postDelayed(homeBadgeRecoveryRunnable, 420L);
                handler.postDelayed(homeBadgeRecoveryRunnable, 800L);
                handler.postDelayed(homeBadgeRecoveryRunnable, 1250L);
            }
            return;
        }
        if (evType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !pkg.isEmpty()
                && (IconBadgeEngine.isEnabled(this) || (homeBadgeOverlay != null && homeBadgeOverlay.isAttached()))) {
            CharSequence clsCs = event.getClassName();
            String cls = clsCs != null ? clsCs.toString() : "";
            if (!isOwnNonActivityOverlayEvent(pkg, cls) && !isToastWindowClass(cls)) {
                boolean launcher = driver().isLauncherPackage(pkg);
                boolean overview = driver().isRecentsPackage(pkg)
                        || ((launcher || "com.android.systemui".equals(pkg)) && isRecentsOrOverviewClass(cls));
                if (overview) {
                    badgeOverviewActive = true;
                    setOnLauncherForBadgesInternal(false, "overview");
                } else if (launcher) {
                    // A generic widget event can come from the background launcher beneath Recents.
                    if (!badgeOverviewActive || (!cls.isEmpty() && !cls.startsWith("android.widget.")
                            && !cls.startsWith("android.view."))) {
                        badgeOverviewActive = false;
                        setOnLauncherForBadgesInternal(true, pkg);
                    }
                } else if (isTransientOrSystemBadgeWindow(pkg, cls)) {
                    if (!isActiveRootOnLauncherNow()) {
                        setOnLauncherForBadgesInternal(false, "sys:" + pkg);
                        if (IconBadgeEngine.isEnabled(this) && screenInteractiveCache && !isKeyguardLockedNow()) {
                            scheduleHomeBadgeRecoveryChecks();
                        }
                    }
                } else if (shouldIgnoreWidgetOverlayDrop(pkg, cls, true) && isActiveRootOnLauncherNow()) {
                    if (onLauncherForBadges && IconBadgeEngine.isEnabled(this)) {
                        scheduleHomeBadgeSync(150L);
                    }
                } else {
                    badgeOverviewActive = false;
                    setOnLauncherForBadgesInternal(false, "app:" + pkg + "/" + cls);
                    if ((getPackageName().equals(pkg) || "com.google.android.googlequicksearchbox".equals(pkg))
                            && IconBadgeEngine.isEnabled(this)) {
                        scheduleHomeBadgeRecoveryChecks();
                    }
                }
            }
        }
        if (chatGpt.isActive()) chatGpt.onWindowEvent(event, pkg);
        engine().onAccessibilityEvent(event, pkg, evType);
    }

    @Override
    public void onInterrupt() {
        voiceSession.cancelPowerRetry();
    }

    // ---- EngineHostBridge implementation ----

    @Override public Context getServiceContext() { return this; }
    @Override public String getOwnPackageName() { return getPackageName(); }
    @Override public Handler getMainHandler() { return handler; }
    @Override public OemInterceptionDriver getActiveDriver() { return driver(); }
    @Override public EffectiveDriverConfig getActiveProfile() { return profile(); }
    @Override public AudioManager getAudioManager() { return audioManager; }
    @Override public BottomPillOverlayController getBottomPillController() { return bottomPillController; }
    @Override public void launchGeminiVoice() {
        lastHoldAction = ACTION_GEMINI;
        boostAccessibilityProfileTemporarily(20_000L);
        if ((RomProfile.isOriginOs(this) || KaiGuard.observing()) && getPowerHoldAction() == ACTION_GEMINI) {
            TriggerActivity.launchCheckedVoice(this, voiceSession.prepareCall(GeminiRecovery.Source.HOLD));
        } else {
            TriggerActivity.launchGeminiOverlay(this);
        }
    }

    boolean lastHoldWasGemini() { return lastHoldAction == ACTION_GEMINI; }
    String lastHoldFeedback() {
        if (lastHoldAction == ACTION_GOOGLE_PANEL || lastHoldAction == ACTION_GEMINI_MIC
                || lastHoldAction == ACTION_GEMINI_LIVE)
            return voiceSession.appMic.result();
        return lastHoldWasGemini() ? voiceSession.localResult() : "";
    }
    AppVoiceInput appVoiceInput() { return voiceSession.appMic; }
    String localVoiceResult() { return voiceSession.localResult(); }
    boolean sawGoogleVoiceWindow() { return voiceSession.sawGoogleWindow(); }

    static void onVoiceBridgePaused(long ticket) {
        GeminiPowerService svc = instance;
        if (svc != null) svc.voiceSession.onBridgePaused(ticket);
    }

    static boolean allowDelayedGoogleRequest(long ticket, boolean locked) {
        GeminiPowerService svc = instance;
        return svc != null && svc.voiceSession.canRetryCold(ticket, locked);
    }

    static boolean waitingForLockedVoice() {
        GeminiPowerService svc = instance;
        return svc != null && svc.voiceSession.waitingForLockedVoice();
    }

    @Override public boolean launchCircleToSearch(String source) { return triggerCircleToSearchUnified(this, source); }
    @Override public void executeConfiguredTriggerAction(int action, String source) {
        if (!isVolumeAction(action)) boostAccessibilityProfileTemporarily(18_000L);
        executeConfiguredTriggerAction(this, action, source);
    }
    @Override public void thawGoogleAssistant() { VoiceAssistInvoker.thawGoogleAssistant(this); }
    @Override public void warmGoogleForVoice() { VoiceAssistInvoker.warmForVoice(this); }
    @Override public void performHapticClick() { performHaptic(this); }
    @Override public boolean isGoogleFloatyVisible() { return voiceSession.isGoogleFloatyVisible(); }
    @Override public boolean isVoiceSessionActive() { return voiceSession.isSessionActive(); }
    @Override public void onGoogleVoiceEvent(long nowMs) { voiceSession.onGoogleVoiceEvent(nowMs); }
    @Override public void cancelActiveVoiceSessionTimers() {
        voiceSession.cancelSession();
        refreshAccessibilityProfileInternal();
    }
    @Override public void cancelCtsVerifyRetry() { handler.removeCallbacks(ctsVerifyRetryRunnable); }
    @Override public boolean isMasterEnabled() { return masterEnabledCache; }
    @Override public boolean isForegroundAppBlacklisted() { return foregroundAppBlacklisted; }
    @Override public boolean isPackageExcluded(String pkg) { return isPackageExcluded(this, pkg); }
    @Override public boolean isBottomPillPackageExcluded(String pkg) { return isBottomPillPackageExcluded(this, pkg); }
    @Override public boolean hasBottomPillExcludedPackages() {
        Set<String> c = bottomPillExcludedPackagesCache;
        if (c == null) { getBottomPillExcludedPackages(this); c = bottomPillExcludedPackagesCache; }
        return c != null && !c.isEmpty();
    }
    @Override public boolean isWalletCtsEnabled() { return walletCtsEnabledCache; }
    @Override public boolean isVtouchCtsEnabled() { return vtouchCtsEnabledCache; }
    @Override public boolean isBottomPillEnabled() { return bottomPillEnabledCache; }
    @Override public boolean isBottomPillImeHideEnabled() { return bottomPillImeHideCache; }
    @Override public boolean isBottomPillLandscapeHideEnabled() { return bottomPillLandscapeHideCache; }
    @Override public boolean isDoublePowerMenuEnabled() { return isPrefEnabled(this, PREF_DOUBLE_POWER_MENU, true); }
    @Override public int getPowerHoldAction() { return getPrefInt(this, PREF_POWER_HOLD_ACTION, ACTION_GEMINI); }
    @Override public int getWalletAction() { return getPrefInt(this, PREF_WALLET_ACTION, ACTION_CTS); }
    @Override public int getWalletSpeedPref() { return getPrefInt(this, PREF_WALLET_CTS_SPEED, WALLET_SPEED_RELIABLE); }
    @Override public int getBottomPillAction() { return getPrefInt(this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS); }
    @Override public void incrementBottomPillTriggerCount() { bottomPillTriggerCount++; }
    @Override public boolean isJoviVoiceInterceptEnabled() { return isPrefEnabled(this, PREF_JOVI_VOICE_INTERCEPT, true); }
    @Override public void launchVoiceFromWakeWord(String source) { triggerVoiceAssistantFromWakeWord(this, source); }

    @Override
    public List<AccessibilityWindowInfo> getWindowsSafe() {
        try { return getWindows(); } catch (Throwable ignored) { return null; }
    }

    @Override
    public AccessibilityNodeInfo getRootInActiveWindowSafe() {
        try { return getRootInActiveWindow(); } catch (Throwable ignored) { return null; }
    }

    @Override
    public boolean sendGlobalAction(int action) {
        try { return performGlobalAction(action); } catch (Throwable ignored) { return false; }
    }

    @Override
    public boolean showSystemPowerDialogBase() {
        voiceSession.cancelPowerRetry();
        performHaptic(this);
        boolean ok = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        if (ok) {
            engine().onPowerDialogShown(SystemClock.elapsedRealtime());
        }
        Log.i(TAG, "power_dialog -> show ok=" + ok);
        return ok;
    }

    @Override
    public void updateForegroundAppBlacklisted(boolean blacklisted) {
        if (blacklisted != foregroundAppBlacklisted) {
            foregroundAppBlacklisted = blacklisted;
            applyDynamicAccessibilityProfile(masterEnabledCache, foregroundAppBlacklisted);
            applyTriggerConfigsInternal();
            WakeWordService.onForegroundContextChanged();
        }
    }

    @Override
    public boolean isScreenInteractiveNow() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean isGoogleVoiceOrFloatyActiveNow() {
        GeminiPowerService svc = instance;
        if (svc == null) return false;
        return svc.isGoogleFloatyVisible() || svc.voiceSession.isMicConfirmedActive();
    }

    @Override
    public boolean isKeyguardLockedNow() {
        try {
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void ensureTriggersAliveWhileUnlocked() {
        if (!masterEnabledCache || foregroundAppBlacklisted) {
            return;
        }
        boolean pillNeedsHeal = bottomPillEnabledCache && bottomPillController != null
                && !bottomPillController.isHiddenByContext()
                && (!bottomPillController.isScreenInteractive() || !bottomPillController.isAttachedOrPending());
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

    @Override
    public void scheduleBottomPillContextSync(boolean immediate) {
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

    @Override
    public void notifyStatusChanged() {
        Runnable cb = statusListener;
        if (cb != null) {
            handler.post(cb);
        }
    }

    @Override
    public void bringAppTaskToFront(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        try {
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
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(launch);
            }
        } catch (Throwable ignored) {
        }
    }

    // ---- Compact telemetry & dumpsys ----

    public static String getBottomPillDiagnosticState() {
        GeminiPowerService svc = instance;
        if (svc == null) return "svc_off";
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
            int rst = svc.activeEngine != null ? svc.activeEngine.getBottomPillReturnRestoreCount() : 0;
            sb.append(";trg=").append(svc.bottomPillTriggerCount)
                    .append(";rst=").append(rst)
                    .append(";sb=").append(svc.bottomPillContextHelper.getObservedStatusBarAppCount());
        }
        return sb.toString();
    }

    public static String getCompactCtsTelemetryCode() {
        GeminiPowerService svc = instance;
        if (svc == null || svc.activeEngine == null) return "svc_off";
        String st = svc.activeEngine.getLastCtsStatus();
        return st != null ? st : "idle";
    }

    public static String getCompactMicTelemetryCode() {
        GeminiPowerService svc = instance;
        if (svc == null) return "svc_off";
        String st = svc.voiceSession.getLastPlaybackStatus();
        return (st != null ? st : "idle") + (svc.voiceSession.isMicConfirmedActive() ? "|mic_ok" : "");
    }

    public static String getCompactAssistantTelemetryCode() {
        GeminiPowerService svc = instance;
        if (svc == null || svc.activeEngine == null) return "svc_off";
        String ev = svc.activeEngine.getLastAssistantEvent();
        return ev != null ? ev : "none";
    }

    @Override
    protected void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        if (waitingForFirstUnlock) {
            writer.println("waitingForFirstUnlock=true");
            return;
        }
        OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(this);
        EffectiveDriverConfig cfg = profile();
        OemExecutionEngine eng = engine();
        long dumpNow = SystemClock.elapsedRealtime();
        writer.println("KaiAssist " + AppUpdateManager.getCurrentVersionName(this));
        writer.println("activeDriver=" + res.driver.getClass().getSimpleName()
                + " (id=" + res.driver.getDriverId() + ", match=" + res.matchReason + ")");
        writer.println("activeEngine=" + eng.getClass().getSimpleName()
                + " (family=" + eng.getEngineId() + ")");
        writer.println("profileVersion=v" + cfg.profileVersion + " (" + cfg.source + ")");
        writer.println("profileHotReloadCount=" + profileHotReloadCount);
        writer.println("appliedOverrides=" + cfg.formatOverridesSummary());
        writer.println("watchedPackagesCount=" + activeWatchedPackages.size());
        writer.println("profileTimings=micWait:" + cfg.micWaitMs + "ms,lockTimeout:" + cfg.lockscreenTimeoutMs
                + "ms,asstSettle:" + cfg.assistantSettleMs + "ms,killDp:" + cfg.killSwitchDoublePower
                + ",killAsst:" + cfg.killSwitchAssistantIntercept);
        writer.println("masterEnabled=" + masterEnabledCache);
        writer.println("gestureSetup=" + GestureSetupCheck.result(GestureSetupCheck.read(this))
                + " windowProbe=" + windowProbe());
        writer.println("powerHoldAction=" + getPrefInt(this, PREF_POWER_HOLD_ACTION, ACTION_GEMINI));
        writer.println("holdTiming=" + AssistantTiming.read(this, cfg).diagnostic());
        writer.println("holdAttempt=" + getLastAssistantDiagnosticSummary());
        writer.println("chatGptPowerSession=" + chatGpt.isActive());
        writer.println("chatGptVoiceInApp=" + chatGptVoiceInApp(this));
        writer.println("chatGptLockedVoice=" + ChatGptLockedVoice.lastResult());
        writer.println("voiceContentEventsEnabled=" + voiceContentEventsEnabled);
        writer.println("foregroundAppBlacklisted=" + foregroundAppBlacklisted);
        writer.println("excludedPackagesCount=" + getExcludedPackages(this).size());
        eng.appendDumpDiagnostics(writer, dumpNow);
        writer.println("lastFloatyAppearMs=" + voiceSession.getLastFloatyAppearMs());
        writer.println("appliedA11yProfileMode=" + appliedA11yProfileMode);
        writer.println("kaiGuard=" + KaiGuard.localStats() + " profileChecks=" + guardCheckCount);
        writer.println("recovery=" + recoveryCount + " screenInteractiveCache=" + screenInteractiveCache
                + " events=" + expectedEventMask + " receiver=" + screenReceiverRegistered);
        if (pocket != null) writer.println("pocket=" + pocket.summary());
        writer.println("iconBadgesEnabled=" + IconBadgeEngine.isEnabled(this)
                + " (onLauncher=" + onLauncherForBadges
                + ",scrollListen=" + appliedLauncherScrollFlag
                + ",reason=" + lastBadgeStateReason
                + "," + (homeBadgeOverlay != null ? homeBadgeOverlay.getDiagnosticSummary() : "overlay=null") + ")");
        writer.println("lastCtsSource=" + lastCtsSource);
        writer.println("backTapEnabled=" + isPrefEnabled(this, PREF_BACK_TAP_CTS, false));
        writer.println("backTapListening=" + (backTapDetector != null && backTapDetector.isActiveListening()));
        writer.println("backTapSensitivity=" + getPrefInt(this, PREF_BACK_TAP_SENSITIVITY, BackTapDetector.SENSITIVITY_MEDIUM));
        writer.println("backTapTriggerCount=" + backTapTriggerCount);
        writer.println("bottomPillEnabled=" + isPrefEnabled(this, PREF_BOTTOM_PILL_CTS, false));
        writer.println("bottomPillTapHome=" + isPrefEnabled(this, PREF_BOTTOM_PILL_TAP_HOME, false));
        writer.println("homeLoop=" + homeLoopSummary());
        writer.println("edgeHandle=" + (edgeVolume == null ? "off" : edgeVolume.status()));
        writer.println("bottomPillAction=" + getPrefInt(this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS)
                + " (" + getTriggerActionLabel(getPrefInt(this, PREF_BOTTOM_PILL_ACTION, ACTION_CTS)) + ")");
        writer.println("bottomPillAttached=" + (bottomPillController != null && bottomPillController.isAttached()));
        writer.println("bottomPillAttachPending=" + (bottomPillController != null && bottomPillController.isAttachPending()));
        writer.println("bottomPillAttachStats=att:" + (bottomPillController != null ? bottomPillController.getAttachCount() : 0)
                + ",unexpDetach:" + (bottomPillController != null ? bottomPillController.getUnexpectedDetachCount() : 0)
                + ",err:" + (bottomPillController != null ? bottomPillController.getLastAttachError() : ""));
        writer.println("bottomPillState=" + (bottomPillController != null ? bottomPillController.getDiagnosticStateCode() : "null"));
        writer.println("bottomPillObservedSbApps=" + bottomPillContextHelper.getObservedStatusBarAppCount());
        writer.println("bottomPillHoldMs=" + getPrefInt(this, PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS));
        writer.println("bottomPillSizeDp=" + getPrefInt(this, PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP)
                + "x" + getPrefInt(this, PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP));
        writer.println("bottomPillOffsetYDp=" + getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_Y_DP, BottomPillOverlayController.DEFAULT_OFFSET_Y_DP));
        writer.println("bottomPillOffsetXDp=" + getPrefInt(this, PREF_BOTTOM_PILL_OFFSET_X_DP, BottomPillOverlayController.DEFAULT_OFFSET_X_DP));
        writer.println("bottomPillImeHide=" + isPrefEnabled(this, PREF_BOTTOM_PILL_IME_HIDE, true)
                + " (visible=" + (bottomPillController != null && bottomPillController.isImeVisible()) + ")");
        writer.println("bottomPillLandscapeHide=" + isPrefEnabled(this, PREF_BOTTOM_PILL_LANDSCAPE_HIDE, true)
                + " (land=" + (bottomPillController != null && bottomPillController.isLandscapeNow())
                + ",fs=" + (bottomPillController != null && bottomPillController.isFullscreenAppActive())
                + ",fsPending=" + bottomPillContextHelper.hasPendingFullscreenConfirmation() + ")");
        writer.println("bottomPillHighlight=" + isPrefEnabled(this, PREF_BOTTOM_PILL_HIGHLIGHT, false)
                + " (temp=" + (bottomPillController != null && bottomPillController.isTemporaryPreview()) + ")");
        writer.println("bottomPillExcludedCount=" + getBottomPillExcludedPackages(this).size()
                + " (excludedNow=" + (bottomPillController != null && bottomPillController.isAppExcluded())
                + ",suppr=" + (bottomPillController != null && bottomPillController.isTemporarilySuppressed())
                + ",app=" + lastObservedPillAppPkg + ")");
        writer.println("bottomPillTriggerCount=" + bottomPillTriggerCount);
        writer.println("voiceSessionActive=" + voiceSession.isSessionActive());
        writer.println("micConfirmedActive=" + voiceSession.isMicConfirmedActive());
        writer.println("micAttemptCount=" + voiceSession.getMicAttemptCount());
        writer.println("lastPlaybackStatus=" + voiceSession.getLastPlaybackStatus());
        writer.println("lastPlaybackDescription=" + voiceSession.getLastPlaybackDescription());
        writer.println("mictsInstalled=" + isMictsInstalled(this));
        writer.println("shizukuRunning=" + isShizukuRunning(this));
        writer.println("hapticEnabled=" + isPrefEnabled(this, PREF_HAPTIC, true));
        writer.println("walletCtsEnabled=" + isPrefEnabled(this, PREF_WALLET_CTS, true));
        writer.println("autoTtsEnabled=" + isPrefEnabled(this, PREF_AUTO_TTS, true));
        writer.println("writeSystemSettings=" + Settings.System.canWrite(this));
        TriggerActivity.dumpState(writer);
    }
}
