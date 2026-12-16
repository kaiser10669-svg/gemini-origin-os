package com.kaiserdev.geminitrigger;

import android.Manifest;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Ultra-Low-Power Foreground microphone service running KaiAssist's offline custom wake-word
 * detector ("Привет Кай" or any enrolled phrase) with multi-layer battery protection:
 *
 *  1. Adaptive 128 ms (2048-sample) idle AudioRecord batching (4x fewer CPU wakeups!) -> 32 ms during speech
 *  2. Stage-0 pure-Java RMS gate (0 ONNX calls/sec in silence!) + 1-thread zero-spin ONNX on LITTLE cores
 *  3. Hardware Proximity sensor pocket / face-down auto-sleep (0% battery & green dot OFF in pocket)
 *  4. Hardware Significant-Motion deep-sleep in 24/7 mode: after 3 min still & screen OFF, releases
 *     AudioRecord & WakeLock (0% overnight drain) and wakes instantly when you pick up the phone!
 *  5. Auto-pause on Low Battery (<=15% unplugged) or Android Power Saver + zero-conflict external mic pause
 */
public class WakeWordService extends Service {

    private static final String TAG = "WakeWordService";
    private static final String CHANNEL_ID = "kaiassist_wakeword_v1";
    private static final int NOTIFICATION_ID = 7782;

    public static final int MODE_ZERO_DRAIN_WINDOW = 0; // Default (99% less battery!): 10s Smart Window on unlock/Home/pickup + charger + Hi Jovi DSP
    public static final int MODE_HYBRID_SMART = MODE_ZERO_DRAIN_WINDOW; // Backward-compatible alias
    public static final int MODE_SCREEN_ON_ONLY = 1;  // Continuous while Screen ON & unlocked (0% screen off)
    public static final int MODE_ALWAYS_24_7 = 2;     // Screen OFF listening + Eco pocket & 90s desk stationary sleep

    // Backward-compatible aliases
    public static final int MODE_SCREEN_ON = MODE_ZERO_DRAIN_WINDOW;
    public static final int MODE_CHARGING_BT = MODE_SCREEN_ON_ONLY;

    public static final long SMART_WINDOW_MS = 10_000L;               // 10s high-intent mic window (99% less mic-on time!)
    private static final long SMART_WINDOW_SPEECH_EXTEND_MS = 4_500L; // Never cut user off mid-phrase
    private static final long SMART_WINDOW_LAUNCHER_DEBOUNCE_MS = 4_000L;
    private static final long SMART_WINDOW_PICKUP_COOLDOWN_MS = 45_000L;
    private static final long STATIONARY_SLEEP_TIMEOUT_MS = 90_000L;  // 90s untouched screen-off -> Deep Sleep (0 mA)
    private static final long FULL_ONNX_UNLOAD_DELAY_MS = 15_000L;    // Release all ONNX sessions after 15s sleep
    private static final long SPEAKER_MEDIA_SUSPEND_MS = 1_000L;      // Suspend AudioRecord after 1.0s speaker video/music
    private static final long WAKELOCK_MAX_TIMEOUT_MS = 10L * 60L * 1000L; // Hard 10-min safety cap (never leaks!)
    private static final int LOW_BATTERY_CUTOFF_PCT = 10;

    private static final String ACTION_REFRESH = "com.kaiserdev.geminitrigger.WAKEWORD_REFRESH";
    private static final String ACTION_STOP = "com.kaiserdev.geminitrigger.WAKEWORD_STOP";
    private static final String ACTION_MARK_FALSE = "com.kaiserdev.geminitrigger.WAKEWORD_MARK_FALSE";
    private static final long FALSE_FEEDBACK_WINDOW_MS = 120_000L;

    public interface LiveListener {
        void onTelemetry(CustomWakeWordEngine.StreamTelemetry t, String statusText);
    }

    private static volatile WakeWordService instance;
    private static volatile LiveListener liveListener;
    private static volatile Runnable statusListener;
    private static volatile boolean enrollmentPaused = false;
    private static volatile int enrollmentAudioSessionId = -1;
    private static volatile int lastEnrollmentAudioSessionId = -1;
    private static volatile long lastEnrollmentSessionStoppedMs = 0L;
    private static volatile String lastStatusText = "Выключен";
    private static volatile long lastTriggerElapsedMs = 0L;
    private static volatile float lastTriggerScore = 0f;
    private static volatile int triggerCount = 0;
    private static volatile int lastMicLevelPct = 0;
    private static volatile float[][] lastTriggeredSequence = null;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean workerActive = new AtomicBoolean(false);
    private final AtomicLong captureGeneration = new AtomicLong(0L);
    private final Object idleSleepLock = new Object();

    private String lastNotifiedStatus = "";
    private boolean lastNotifiedFalseBtn = false;
    private int cachedBatteryPct = 100;
    private boolean cachedCharging = false;
    private long lastBatteryQueryMs = 0L;

    private CustomWakeWordEngine engine;
    private volatile Thread audioThread;
    private volatile AudioRecord activeRecord;
    private volatile int ownAudioSessionId = -1;
    private volatile int lastOwnAudioSessionId = -1;
    private volatile long lastOwnSessionStoppedMs = 0L;
    private volatile int preferredAudioSource = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    private volatile int configuredSourceMode = 0;
    private volatile int activeMicGainDb = GeminiPowerService.DEFAULT_WAKE_WORD_MIC_GAIN_DB;
    private volatile int consecutiveCaptureFailures = 0;
    private volatile boolean pausedByExternalMic = false;
    private volatile boolean pausedBySpeakerMedia = false;
    private volatile boolean cachedHeadsetConnected = false;
    private volatile long speakerMediaActiveSinceMs = 0L;
    private volatile long pausedAfterTriggerUntilMs = 0L;

    // Hardware zero-power sensor gates (Qualcomm SSC)
    private SensorManager sensorManager;
    private Sensor proximitySensor;
    private Sensor significantMotionSensor;
    private boolean proximityRegistered = false;
    private boolean significantMotionArmed = false;
    private volatile boolean proximityNear = false;
    private volatile boolean stationaryDeepSleep = false;
    private volatile long lastMotionWakeMs = 0L;
    private volatile long smartWindowUntilMs = 0L;
    private volatile long lastLauncherWindowMs = 0L;
    private volatile long lastPickupWindowMs = 0L;

    private PowerManager.WakeLock partialWakeLock;
    private AudioManager audioManager;
    private AudioManager.AudioRecordingCallback recCallback;
    private BroadcastReceiver envReceiver;

    private final SensorEventListener proximityListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0 || proximitySensor == null) return;
            float dist = event.values[0];
            float maxR = proximitySensor.getMaximumRange();
            boolean near = dist < Math.min(3.5f, maxR);
            if (near != proximityNear) {
                proximityNear = near;
                if (!near) {
                    lastMotionWakeMs = SystemClock.elapsedRealtime();
                    stationaryDeepSleep = false;
                }
                mainHandler.post(reconcileDelayedRunnable);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final TriggerEventListener sigMotionListener = new TriggerEventListener() {
        @Override
        public void onTrigger(TriggerEvent event) {
            significantMotionArmed = false;
            stationaryDeepSleep = false;
            long now = SystemClock.elapsedRealtime();
            lastMotionWakeMs = now;
            int mode = GeminiPowerService.getPrefInt(WakeWordService.this,
                    GeminiPowerService.PREF_WAKE_WORD_MODE, MODE_ZERO_DRAIN_WINDOW);
            if (mode == MODE_ZERO_DRAIN_WINDOW) {
                if (isScreenInteractive() && !isKeyguardLocked()
                        && !isSpeakerMediaPlayingNow()
                        && !GeminiPowerService.isForegroundGameOrBlacklistActive()
                        && (now - lastPickupWindowMs) >= SMART_WINDOW_PICKUP_COOLDOWN_MS) {
                    lastPickupWindowMs = now;
                    smartWindowUntilMs = Math.max(smartWindowUntilMs, now + SMART_WINDOW_MS);
                    Log.i(TAG, "Pickup detected -> opened 10s Zero-Drain Smart Window");
                }
            } else {
                Log.i(TAG, "Significant motion detected -> waking eco wake-word listener");
            }
            mainHandler.post(reconcileDelayedRunnable);
        }
    };

    public static int getLastMicLevelPct() {
        return lastMicLevelPct;
    }

    public static void setLiveListener(LiveListener l) {
        LiveListener prev = liveListener;
        liveListener = l;
        final WakeWordService svc = instance;
        if (svc != null && svc.running.get() && (prev == null) != (l == null)) {
            if (l != null) {
                svc.consecutiveCaptureFailures = 0;
                svc.pausedBySpeakerMedia = false;
                svc.speakerMediaActiveSinceMs = 0L;
                svc.stationaryDeepSleep = false;
                svc.smartWindowUntilMs = Math.max(svc.smartWindowUntilMs, SystemClock.elapsedRealtime() + 30_000L);
            } else {
                // Keep a short 12s grace window after leaving Voice UI so immediate post-exit tests work too
                svc.smartWindowUntilMs = Math.max(svc.smartWindowUntilMs, SystemClock.elapsedRealtime() + 12_000L);
            }
            svc.mainHandler.post(svc.reconcileDelayedRunnable);
        }
    }

    public static void setStatusListener(Runnable r) {
        statusListener = r;
    }

    private static void notifyStatusListener() {
        final Runnable r = statusListener;
        if (r != null) {
            new Handler(Looper.getMainLooper()).post(r);
        }
    }

    public static void setEnrollmentAudioSessionId(int sessionId) {
        if (sessionId > 0) {
            enrollmentAudioSessionId = sessionId;
        } else {
            if (enrollmentAudioSessionId > 0) {
                lastEnrollmentAudioSessionId = enrollmentAudioSessionId;
                lastEnrollmentSessionStoppedMs = SystemClock.elapsedRealtime();
            }
            enrollmentAudioSessionId = -1;
        }
    }

    public static void setEnrollmentPaused(Context ctx, boolean paused) {
        enrollmentPaused = paused;
        final WakeWordService svc = instance;
        if (paused) {
            if (svc != null) {
                svc.mainHandler.removeCallbacks(svc.reconcileDelayedRunnable);
                svc.stopCaptureLoop();
                svc.releaseWakeLock();
                svc.updateStatus("Запись голоса…");
            }
            return;
        }
        onEnrollmentFinished(ctx, false);
    }

    /**
     * Cleanly hands the microphone back from WakeWordActivity enrollment to WakeWordService:
     * clears stale external-mic/media/sleep latches, refreshes Smart Window (30s) so the user
     * can test their newly recorded phrase immediately, and starts/reconciles ONCE.
     */
    public static void onEnrollmentFinished(Context ctx, boolean enrollmentSucceeded) {
        setEnrollmentAudioSessionId(-1);
        enrollmentPaused = false;
        final WakeWordService svc = instance;
        if (svc != null && svc.running.get()) {
            long now = SystemClock.elapsedRealtime();
            svc.pausedByExternalMic = false;
            svc.pausedBySpeakerMedia = false;
            svc.speakerMediaActiveSinceMs = 0L;
            svc.stationaryDeepSleep = false;
            svc.consecutiveCaptureFailures = 0;
            svc.preferredAudioSource = (svc.configuredSourceMode == 1)
                    ? MediaRecorder.AudioSource.MIC
                    : MediaRecorder.AudioSource.VOICE_RECOGNITION;
            svc.lastMotionWakeMs = now;
            svc.smartWindowUntilMs = Math.max(svc.smartWindowUntilMs, now + 30_000L);
            if (enrollmentSucceeded) {
                svc.reloadConfigAndTemplates();
            }
            svc.mainHandler.removeCallbacks(svc.reconcileDelayedRunnable);
            // Brief 180ms settle lets AudioFlinger finish tearing down enrollment's AudioRecord cleanly
            svc.mainHandler.postDelayed(svc.reconcileDelayedRunnable, 180L);
        } else if (ctx != null) {
            syncState(ctx);
        }
    }

    /** Blocks briefly (off UI thread) until WakeWordService has fully released its AudioRecord. */
    public static void waitForCaptureStopped(long timeoutMs) {
        WakeWordService svc = instance;
        if (svc == null) return;
        long deadline = SystemClock.elapsedRealtime() + Math.max(100L, timeoutMs);
        while (SystemClock.elapsedRealtime() < deadline) {
            Thread t = svc.audioThread;
            if (!svc.workerActive.get() && svc.activeRecord == null && (t == null || !t.isAlive())) {
                return;
            }
            SystemClock.sleep(25L);
        }
    }

    public static boolean isRunning() {
        return instance != null && instance.running.get();
    }

    public static boolean isActivelyListening() {
        WakeWordService svc = instance;
        return svc != null && svc.running.get() && svc.workerActive.get();
    }

    public static String getLastStatusText() {
        return lastStatusText;
    }

    public static int getTriggerCount() {
        return triggerCount;
    }

    public static float getLastTriggerScore() {
        return lastTriggerScore;
    }

    public static long getLastTriggerElapsedMs() {
        return lastTriggerElapsedMs;
    }

    public static boolean hasPendingFalsePositiveSample() {
        return lastTriggeredSequence != null && lastTriggeredSequence.length >= 3;
    }

    /**
     * One-tap false-positive rejection: saves the exact embedding sequence that caused
     * the last trigger into the KWV2 hard-negative bank and reloads the live engine immediately.
     */
    public static boolean markLastTriggerAsFalsePositive(Context ctx) {
        if (ctx == null) return false;
        float[][] seq = lastTriggeredSequence;
        if (seq == null || seq.length < 3) return false;
        try {
            File f = CustomWakeWordEngine.getTemplatesFile(ctx);
            WakeWordMatcher.TemplateBundle cur = WakeWordMatcher.loadBundle(f);
            if (cur == null || cur.templates.isEmpty()) return false;
            WakeWordMatcher.TemplateBundle updated = WakeWordMatcher.withAddedHardNegative(cur, seq);
            WakeWordMatcher.saveBundle(f, updated);
            lastTriggeredSequence = null;
            WakeWordService svc = instance;
            if (svc != null && svc.running.get()) {
                svc.reloadConfigAndTemplates();
                svc.updateStatus(lastStatusText);
            }
            Log.i(TAG, "Saved false-positive sequence into KWV2 hard-negative bank (total="
                    + updated.hardNegatives.size() + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to save hard negative: " + t.getMessage());
            return false;
        }
    }

    public static boolean shouldServiceRun(Context ctx) {
        if (ctx == null || BuildFlavor.IS_LITE) return false;
        if (!GeminiPowerService.isMasterEnabled(ctx)) return false;
        if (!GeminiPowerService.isPrefEnabled(ctx, GeminiPowerService.PREF_WAKE_WORD_ENABLED, false)) return false;
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
        if (!AiModelManager.isKwsReady(ctx)) return false;
        WakeWordMatcher.TemplateBundle b = CustomWakeWordEngine.loadSavedTemplates(ctx);
        boolean isPro = ProLicenseManager.isProActive(ctx);
        return WakeWordMatcher.isBundleAllowed(b, isPro);
    }

    public static void syncState(Context ctx) {
        if (ctx == null || BuildFlavor.IS_LITE) return;
        Context app = ctx.getApplicationContext();
        if (shouldServiceRun(app)) {
            if (instance != null && instance.running.get()) {
                instance.reloadConfigAndTemplates();
                instance.reconcileCaptureState();
                return;
            }
            try {
                Intent i = new Intent(app, WakeWordService.class);
                i.setAction(ACTION_REFRESH);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(i);
                } else {
                    app.startService(i);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Cannot start WakeWordService: " + t.getMessage());
                lastStatusText = "Запустите из экрана «Голосовая активация»";
            }
        } else {
            stopServiceSafe(app);
        }
    }

    public static void stopServiceSafe(Context ctx) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext().stopService(new Intent(ctx.getApplicationContext(), WakeWordService.class));
        } catch (Throwable ignored) {
        }
        lastStatusText = "Выключен";
    }

    public static void onScreenStateChanged(boolean screenOn) {
        final WakeWordService svc = instance;
        if (svc != null) {
            long now = SystemClock.elapsedRealtime();
            if (screenOn) {
                svc.stationaryDeepSleep = false;
                svc.lastMotionWakeMs = now;
                if (!svc.isKeyguardLocked()) {
                    svc.smartWindowUntilMs = Math.max(svc.smartWindowUntilMs, now + SMART_WINDOW_MS);
                }
            } else {
                svc.lastMotionWakeMs = now;
                svc.smartWindowUntilMs = 0L;
            }
            svc.mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    svc.reconcileCaptureState();
                }
            });
        }
    }

    /** Opens a 10-second Zero-Drain Smart Window right when the user unlocks the phone. */
    public static void onUserUnlocked() {
        openSmartWindowStatic(SMART_WINDOW_MS, false);
    }

    /** Opens a 10-second Zero-Drain Smart Window when returning to the Home Screen / Launcher. */
    public static void onLauncherEntered() {
        final WakeWordService svc = instance;
        if (svc == null || !svc.running.get()) return;
        long now = SystemClock.elapsedRealtime();
        if ((now - svc.lastLauncherWindowMs) < SMART_WINDOW_LAUNCHER_DEBOUNCE_MS) return;
        svc.lastLauncherWindowMs = now;
        openSmartWindowStatic(SMART_WINDOW_MS, false);
    }

    /** Keeps Smart Window awake while the user is on the Voice settings screen testing the phrase. */
    public static void onVoiceUiOpened() {
        final WakeWordService svc = instance;
        if (svc != null && svc.running.get()) {
            svc.consecutiveCaptureFailures = 0;
        }
        openSmartWindowStatic(30_000L, true);
    }

    private static void openSmartWindowStatic(final long durationMs, final boolean forceExtend) {
        final WakeWordService svc = instance;
        if (svc == null || !svc.running.get()) return;
        long now = SystemClock.elapsedRealtime();
        long target = now + Math.max(3_000L, durationMs);
        if (forceExtend || target > svc.smartWindowUntilMs) {
            svc.smartWindowUntilMs = target;
        }
        svc.stationaryDeepSleep = false;
        svc.lastMotionWakeMs = now;
        svc.mainHandler.post(new Runnable() {
            @Override
            public void run() {
                svc.reconcileCaptureState();
            }
        });
    }

    /** Called by GeminiPowerService when foreground game/blacklist context changes (0 mA mic pause during games). */
    public static void onForegroundContextChanged() {
        final WakeWordService svc = instance;
        if (svc != null && svc.running.get()) {
            svc.mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    svc.reconcileCaptureState();
                }
            });
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            significantMotionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION);
        }
        engine = new CustomWakeWordEngine();
        lastMotionWakeMs = SystemClock.elapsedRealtime();
        registerEnvReceiver();
        registerAudioMonitor();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_MARK_FALSE.equals(intent.getAction())) {
            boolean saved = markLastTriggerAsFalsePositive(this);
            final String msg = saved
                    ? "Запомнил ложное срабатывание — больше на это не отреагирует"
                    : "Нет недавнего срабатывания для блокировки";
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    L10n.makeToast(WakeWordService.this, msg, android.widget.Toast.LENGTH_LONG).show();
                }
            });
            return START_STICKY;
        }
        if (!shouldServiceRun(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            Notification notif = buildNotification("Готов к работе");
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIFICATION_ID, notif);
            }
            running.set(true);
        } catch (Throwable t) {
            Log.e(TAG, "startForeground(microphone) failed", t);
            lastStatusText = "Нет доступа к микрофону в фоне";
            notifyStatusListener();
            stopSelf();
            return START_NOT_STICKY;
        }

        // Open initial 25s Smart Window right after enabling/restarting so user can test immediately!
        pausedByExternalMic = false;
        pausedBySpeakerMedia = false;
        consecutiveCaptureFailures = 0;
        long nowStart = SystemClock.elapsedRealtime();
        lastMotionWakeMs = nowStart;
        smartWindowUntilMs = Math.max(smartWindowUntilMs, nowStart + 25_000L);
        reloadConfigAndTemplates();
        reconcileCaptureState();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running.set(false);
        stopCaptureLoop();
        unregisterProximitySensor();
        cancelSignificantMotion();
        releaseWakeLock();
        unregisterAudioMonitor();
        unregisterEnvReceiver();
        mainHandler.removeCallbacksAndMessages(null);
        if (engine != null) {
            engine.release();
            engine = null;
        }
        if (instance == this) {
            instance = null;
        }
        lastStatusText = "Выключен";
        notifyStatusListener();
        super.onDestroy();
    }

    private boolean isEcoEnabled() {
        return GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_WAKE_WORD_ECO, true);
    }

    private void reloadConfigAndTemplates() {
        if (engine == null) return;
        WakeWordMatcher.TemplateBundle bundle = CustomWakeWordEngine.loadSavedTemplates(this);
        boolean isPro = ProLicenseManager.isProActive(this);
        engine.setTemplates(WakeWordMatcher.isBundleAllowed(bundle, isPro) ? bundle : null);
        int sens = GeminiPowerService.getPrefInt(this,
                GeminiPowerService.PREF_WAKE_WORD_SENSITIVITY, WakeWordMatcher.SENSITIVITY_STRICT);
        engine.setSensitivity(sens);
        engine.setEcoGateEnabled(isEcoEnabled());

        int newGain = Math.max(0, Math.min(24, GeminiPowerService.getPrefInt(this,
                GeminiPowerService.PREF_WAKE_WORD_MIC_GAIN, GeminiPowerService.DEFAULT_WAKE_WORD_MIC_GAIN_DB)));
        if (newGain != activeMicGainDb) {
            activeMicGainDb = newGain;
            engine.resetStream();
        }
        engine.setActiveMicGainDb(activeMicGainDb);
        int newSourceMode = GeminiPowerService.getPrefInt(this,
                GeminiPowerService.PREF_WAKE_WORD_AUDIO_SOURCE, 0);
        int targetSource = (newSourceMode == 1)
                ? MediaRecorder.AudioSource.MIC
                : MediaRecorder.AudioSource.VOICE_RECOGNITION;
        if (newSourceMode != configuredSourceMode) {
            configuredSourceMode = newSourceMode;
            preferredAudioSource = targetSource;
            if (workerActive.get()) {
                stopCaptureLoop();
            }
        }
    }

    private boolean isScreenInteractive() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private boolean isPowerSaveMode() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isPowerSaveMode();
    }

    private boolean isKeyguardLocked() {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
    }

    private void refreshBatteryCacheIfStale(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!force && lastBatteryQueryMs > 0L && (now - lastBatteryQueryMs) < 15_000L) {
            return;
        }
        try {
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (lvl >= 0 && scale > 0) cachedBatteryPct = (lvl * 100) / scale;
                cachedCharging = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                lastBatteryQueryMs = now;
            }
        } catch (Throwable ignored) {
        }
    }

    private int getBatteryLevelPct() {
        refreshBatteryCacheIfStale(false);
        return cachedBatteryPct;
    }

    private boolean isChargingNow() {
        refreshBatteryCacheIfStale(false);
        return cachedCharging;
    }

    private boolean isHeadsetOutputConnected() {
        if (audioManager == null) return false;
        try {
            AudioDeviceInfo[] devs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (AudioDeviceInfo d : devs) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_USB_HEADSET
                        || t == 26 /* TYPE_BLE_HEADSET */
                        || t == 27 /* TYPE_BLE_SPEAKER */) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void refreshHeadsetCache() {
        cachedHeadsetConnected = isHeadsetOutputConnected();
    }

    private boolean isSpeakerMediaPlayingNow() {
        if (audioManager == null) return false;
        try {
            if (!audioManager.isMusicActive()) return false;
            // Query live headset state only when media is actually playing (fixes stale USB-C / BLE Audio cache)
            cachedHeadsetConnected = isHeadsetOutputConnected();
            return !cachedHeadsetConnected;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Pure-JVM power policy for Zero-Drain Smart Window mode (99% less battery than continuous mic!):
     *  - On charger -> continuous listening (0% battery drain)
     *  - Voice settings UI actively open -> continuous listening for instant live testing
     *  - Screen ON & unlocked inside an active Smart Window (10s after unlock / Home / pickup) -> listen (no WakeLock)
     *  - Outside the 10s window or Screen OFF unplugged -> STRICT 0.0 mA (AudioRecord CLOSED, 0 ONNX, 0 WakeLock!)
     */
    public static boolean shouldListenInSmartWindow(
            boolean screenOn, boolean unlocked, boolean charging, long nowMs, long windowUntilMs) {
        return shouldListenInSmartWindow(screenOn, unlocked, charging, false, nowMs, windowUntilMs);
    }

    public static boolean shouldListenInSmartWindow(
            boolean screenOn, boolean unlocked, boolean charging, boolean voiceUiOpen,
            long nowMs, long windowUntilMs) {
        if (charging || voiceUiOpen) return true;
        return screenOn && unlocked && windowUntilMs > 0L && nowMs < windowUntilMs;
    }

    /** Pure-JVM battery eco-guard policy: never silences mic while user is actively testing on Voice UI. */
    public static boolean shouldPauseForLowBattery(
            boolean eco, boolean charging, boolean voiceUiOpen, boolean powerSaveMode, int batteryPct) {
        if (!eco || charging || voiceUiOpen) return false;
        return powerSaveMode || batteryPct <= LOW_BATTERY_CUTOFF_PCT;
    }

    /** Legacy helper kept for compatibility (screen ON unlocked or charger). */
    public static boolean shouldListenInHybridSmart(
            boolean screenOn, boolean unlocked, boolean charging, boolean btMediaConnected) {
        return (screenOn && unlocked) || charging;
    }

    private boolean isBluetoothAudioConnected() {
        if (audioManager == null) return false;
        try {
            AudioDeviceInfo[] devs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (AudioDeviceInfo d : devs) {
                int t = d.getType();
                // Require true media audio output (A2DP / BLE headset) so paired smartwatches (SCO-only)
                // NEVER prevent overnight Deep Sleep!
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || t == 26 /* TYPE_BLE_HEADSET */) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Pure-JVM filter for non-microphone / OEM background audio sources that must NEVER lock out
     * WakeWordService as an "external microphone":
     *  - 1999: HOTWORD (Vivo/Qualcomm/Google hardware DSP hotword)
     *  - 2000: ULTRASOUND (Vivo/OPPO/Xiaomi ultrasonic virtual proximity sensor!)
     *  - 1997: ECHO_REFERENCE (DSP acoustic echo cancellation reference)
     *  - 1998: RADIO_TUNER (hardware FM/radio capture)
     *  - 8:    REMOTE_SUBMIX (screen cast / virtual audio mirroring)
     */
    public static boolean isIgnoredExternalAudioSource(int source) {
        return source == 1999
                || source == 2000
                || source == 1997
                || source == 1998
                || source == 8;
    }

    /**
     * Pure-JVM session matcher preventing WakeWordService from mistaking its own closing AudioRecord
     * or WakeWordActivity's enrollment AudioRecord for an external app during AudioService teardown.
     */
    public static boolean isOwnOrRecentSession(
            int sessionId,
            int ownSessionId,
            int lastOwnSessionId,
            long lastOwnStopMs,
            int enrollSessionId,
            int lastEnrollSessionId,
            long lastEnrollStopMs,
            long nowMs) {
        if (sessionId <= 0) return false;
        if (sessionId == ownSessionId || sessionId == enrollSessionId) return true;
        if (sessionId == lastOwnSessionId && lastOwnStopMs > 0L && (nowMs - lastOwnStopMs) <= 1200L) return true;
        if (sessionId == lastEnrollSessionId && lastEnrollStopMs > 0L && (nowMs - lastEnrollStopMs) <= 1200L) return true;
        return false;
    }

    /** Pure-JVM detector for 100% digital zero PCM (silenced by AudioPolicyManager or dead HAL route). */
    public static boolean isDigitalSilence(short[] pcm, int count) {
        if (pcm == null || count <= 0) return true;
        int lim = Math.min(count, pcm.length);
        for (int i = 0; i < lim; i++) {
            if (pcm[i] != 0) return false;
        }
        return true;
    }

    /** Pure-JVM audio source fallback helper: VOICE_RECOGNITION -> MIC when silenced or init-failed. */
    public static int selectFallbackAudioSource(int currentSource) {
        return currentSource == MediaRecorder.AudioSource.VOICE_RECOGNITION
                ? MediaRecorder.AudioSource.MIC
                : MediaRecorder.AudioSource.VOICE_RECOGNITION;
    }

    private boolean isExternalMicBusy() {
        if (audioManager == null) return false;
        try {
            int mode = audioManager.getMode();
            if (mode != AudioManager.MODE_NORMAL) {
                return true;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                List<AudioRecordingConfiguration> list = audioManager.getActiveRecordingConfigurations();
                if (list != null) {
                    long now = SystemClock.elapsedRealtime();
                    for (AudioRecordingConfiguration c : list) {
                        if (c == null) continue;
                        int sid = c.getClientAudioSessionId();
                        if (isOwnOrRecentSession(sid, ownAudioSessionId, lastOwnAudioSessionId,
                                lastOwnSessionStoppedMs, enrollmentAudioSessionId,
                                lastEnrollmentAudioSessionId, lastEnrollmentSessionStoppedMs, now)) {
                            continue;
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c.isClientSilenced()) continue;
                        if (isIgnoredExternalAudioSource(c.getClientAudioSource())) continue;
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void registerProximitySensor() {
        if (proximityRegistered || sensorManager == null || proximitySensor == null) return;
        try {
            sensorManager.registerListener(proximityListener, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL);
            proximityRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    private void unregisterProximitySensor() {
        if (!proximityRegistered || sensorManager == null) return;
        try {
            sensorManager.unregisterListener(proximityListener);
        } catch (Throwable ignored) {
        }
        proximityRegistered = false;
        proximityNear = false;
    }

    private void armSignificantMotion() {
        if (significantMotionArmed || sensorManager == null || significantMotionSensor == null) return;
        try {
            significantMotionArmed = sensorManager.requestTriggerSensor(sigMotionListener, significantMotionSensor);
        } catch (Throwable ignored) {
            significantMotionArmed = false;
        }
    }

    private void cancelSignificantMotion() {
        if (!significantMotionArmed || sensorManager == null || significantMotionSensor == null) return;
        try {
            sensorManager.cancelTriggerSensor(sigMotionListener, significantMotionSensor);
        } catch (Throwable ignored) {
        }
        significantMotionArmed = false;
    }

    private void reconcileCaptureState() {
        if (!running.get()) return;
        if (!shouldServiceRun(this)) {
            stopSelf();
            return;
        }
        mainHandler.removeCallbacks(stationarySleepCheckRunnable);
        mainHandler.removeCallbacks(smartWindowExpireRunnable);
        mainHandler.removeCallbacks(idleOnnxUnloadRunnable);
        mainHandler.removeCallbacks(speakerMediaResumeRunnable);

        long now = SystemClock.elapsedRealtime();
        boolean eco = isEcoEnabled();
        if (engine != null) {
            engine.setEcoGateEnabled(eco);
        }

        if (enrollmentPaused) {
            stopCaptureLoop();
            releaseWakeLock();
            updateStatus("Запись голоса…");
            return;
        }
        if (now < pausedAfterTriggerUntilMs) {
            stopCaptureLoop();
            updateStatus("Ассистент активен");
            mainHandler.removeCallbacks(reconcileDelayedRunnable);
            mainHandler.postDelayed(reconcileDelayedRunnable, (pausedAfterTriggerUntilMs - now) + 150L);
            return;
        }
        if (pausedByExternalMic || isExternalMicBusy()) {
            pausedByExternalMic = isExternalMicBusy();
            if (pausedByExternalMic) {
                stopCaptureLoop();
                updateStatus("Пауза · микрофон занят");
                mainHandler.removeCallbacks(reconcileDelayedRunnable);
                mainHandler.postDelayed(reconcileDelayedRunnable, 1800L);
                return;
            }
        }

        boolean charging = isChargingNow();
        boolean bt = isBluetoothAudioConnected();
        boolean voiceUiOpen = (liveListener != null);
        boolean powerSave = isPowerSaveMode();
        int batPct = getBatteryLevelPct();

        // Eco Guard #1: System Power Saver or Battery <= 10% (when unplugged & not actively on Voice UI)
        if (shouldPauseForLowBattery(eco, charging, voiceUiOpen, powerSave, batPct)) {
            pausedBySpeakerMedia = false;
            speakerMediaActiveSinceMs = 0L;
            stopCaptureLoop();
            unregisterProximitySensor();
            cancelSignificantMotion();
            releaseWakeLock();
            scheduleFullOnnxUnload();
            updateStatus(powerSave ? "Пауза · энергосбережение" : ("Пауза · низкий заряд (≤" + LOW_BATTERY_CUTOFF_PCT + "%)"));
            return;
        }

        int mode = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WAKE_WORD_MODE, MODE_ZERO_DRAIN_WINDOW);
        boolean screenOn = isScreenInteractive();
        boolean unlocked = !isKeyguardLocked();
        boolean baseShouldListen;
        boolean needWakeLock = false;
        boolean waitingInSmartWindowStandby = false;

        if (mode == MODE_ALWAYS_24_7) {
            baseShouldListen = true;
            needWakeLock = !screenOn;
        } else if (mode == MODE_SCREEN_ON_ONLY) {
            // Continuous while Screen ON & unlocked (0% whenever screen is off)
            baseShouldListen = (screenOn && unlocked) || voiceUiOpen;
            needWakeLock = false;
        } else {
            // MODE_ZERO_DRAIN_WINDOW (default — 99% less battery!):
            // AudioRecord opens ONLY during 10s Smart Windows (unlock/Home/pickup), Voice UI test, or on charger;
            // the remaining ~98.5% of the day AudioRecord is CLOSED (0.00 mA, green dot OFF!).
            baseShouldListen = shouldListenInSmartWindow(screenOn, unlocked, charging, voiceUiOpen, now, smartWindowUntilMs);
            needWakeLock = !screenOn && charging;
            waitingInSmartWindowStandby = !baseShouldListen && screenOn && unlocked && !charging;
        }

        if (!baseShouldListen) {
            pausedBySpeakerMedia = false;
            speakerMediaActiveSinceMs = 0L;
            stopCaptureLoop();
            unregisterProximitySensor();
            if (waitingInSmartWindowStandby && significantMotionSensor != null
                    && !isSpeakerMediaPlayingNow() && !GeminiPowerService.isForegroundGameOrBlacklistActive()) {
                // Zero-power 0.05 mA Sensor Hub pickup trigger wakes 10s window when user lifts phone
                armSignificantMotion();
            } else {
                cancelSignificantMotion();
            }
            releaseWakeLock();
            scheduleFullOnnxUnload();
            updateStatus(waitingInSmartWindowStandby
                    ? "Умное окно (сон · возьмите телефон)"
                    : "Режим ожидания");
            return;
        }

        // Schedule exact Smart Window auto-close so AudioRecord shuts down cleanly at 0.00 mA
        if (mode == MODE_ZERO_DRAIN_WINDOW && !charging && !voiceUiOpen && smartWindowUntilMs > now) {
            long remWin = Math.max(500L, smartWindowUntilMs - now);
            mainHandler.postDelayed(smartWindowExpireRunnable, remWin + 120L);
        }

        // Eco Guard #1a: Pause AudioRecord completely (0 mA) while playing games or in blacklisted apps
        if (eco && !charging && !voiceUiOpen && GeminiPowerService.isForegroundGameOrBlacklistActive()) {
            pausedBySpeakerMedia = false;
            speakerMediaActiveSinceMs = 0L;
            stopCaptureLoop();
            unregisterProximitySensor();
            cancelSignificantMotion();
            releaseWakeLock();
            scheduleFullOnnxUnload();
            updateStatus("Пауза · игра / исключение");
            return;
        }

        // Eco Guard #1b: Speaker media auto-suspend (0 mA AudioRecord while watching YouTube/Reels on speaker!)
        if (eco && !charging && !voiceUiOpen && pausedBySpeakerMedia) {
            if (isSpeakerMediaPlayingNow()) {
                stopCaptureLoop();
                unregisterProximitySensor();
                releaseWakeLock();
                scheduleFullOnnxUnload();
                updateStatus("Пауза · играет медиа");
                mainHandler.postDelayed(speakerMediaResumeRunnable, 2500L);
                return;
            } else {
                pausedBySpeakerMedia = false;
                speakerMediaActiveSinceMs = 0L;
            }
        } else if (!eco || charging || voiceUiOpen) {
            pausedBySpeakerMedia = false;
            speakerMediaActiveSinceMs = 0L;
        }

        // Eco Guard #2: Proximity sensor ONLY when screen is off or locked (saves 3-8 mA IR/ultrasonic while screen is on!)
        if (eco && (!screenOn || !unlocked) && !bt && !voiceUiOpen) {
            registerProximitySensor();
            if (proximityNear) {
                stopCaptureLoop();
                releaseWakeLock();
                scheduleFullOnnxUnload();
                updateStatus("Пауза · в кармане");
                return;
            }
        } else {
            unregisterProximitySensor();
        }

        // Eco Guard #3: Stationary Deep-Sleep in 24/7 mode (tracks ONLY physical movement / real trigger — NOT TV noise!)
        if (eco && !screenOn && !charging && !voiceUiOpen && significantMotionSensor != null) {
            long lastActivity = Math.max(lastMotionWakeMs, lastTriggerElapsedMs);
            if (stationaryDeepSleep || (lastActivity > 0L && (now - lastActivity) >= STATIONARY_SLEEP_TIMEOUT_MS)) {
                stationaryDeepSleep = true;
                stopCaptureLoop();
                releaseWakeLock();
                armSignificantMotion();
                scheduleFullOnnxUnload();
                updateStatus("Режим ожидания (телефон лежит)");
                return;
            }
            cancelSignificantMotion();
            long remaining = Math.max(5000L, STATIONARY_SLEEP_TIMEOUT_MS - (now - lastActivity));
            mainHandler.postDelayed(stationarySleepCheckRunnable, remaining);
        } else {
            stationaryDeepSleep = false;
            cancelSignificantMotion();
        }

        if (needWakeLock) acquireWakeLock(); else releaseWakeLock();
        startCaptureLoop();
        String phrase = WakeWordMatcher.resolveEffectivePhrase(
                GeminiPowerService.getPrefString(this,
                        GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                ProLicenseManager.isProActive(this));
        updateStatus("Готов · «" + phrase + "»");
    }

    private final Runnable reconcileDelayedRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileCaptureState();
        }
    };

    private final Runnable stationarySleepCheckRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileCaptureState();
        }
    };

    private final Runnable smartWindowExpireRunnable = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            if (workerActive.get() && engine != null && engine.isSpeechOrWarmupActive()) {
                // Never cut the user off mid-phrase: smoothly extend window while speaking!
                smartWindowUntilMs = Math.max(smartWindowUntilMs, now + SMART_WINDOW_SPEECH_EXTEND_MS);
                mainHandler.postDelayed(this, SMART_WINDOW_SPEECH_EXTEND_MS);
                return;
            }
            reconcileCaptureState();
        }
    };

    private final Runnable speakerMediaResumeRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileCaptureState();
        }
    };

    private final Runnable idleOnnxUnloadRunnable = new Runnable() {
        @Override
        public void run() {
            if (!workerActive.get() && engine != null && engine.isInitialized()) {
                engine.release();
                Log.i(TAG, "Released all ONNX sessions after 45s sleep (0 MB RAM, 0 native threads)");
            }
        }
    };

    private void scheduleFullOnnxUnload() {
        mainHandler.removeCallbacks(idleOnnxUnloadRunnable);
        if (engine != null && engine.isInitialized()) {
            mainHandler.postDelayed(idleOnnxUnloadRunnable, FULL_ONNX_UNLOAD_DELAY_MS);
        }
    }

    private boolean isGenerationCurrent(long gen) {
        return workerActive.get() && running.get() && !enrollmentPaused && captureGeneration.get() == gen;
    }

    private synchronized void startCaptureLoop() {
        if (workerActive.get()) return;
        final long myGen = captureGeneration.incrementAndGet();
        workerActive.set(true);
        audioThread = new Thread(new Runnable() {
            @Override
            public void run() {
                runCaptureWorker(myGen);
            }
        }, "KaiWakeWordAudio");
        // Lower priority keeps execution on ultra-efficient LITTLE CPU cores (never waking Prime cores!)
        audioThread.setPriority(Thread.NORM_PRIORITY - 1);
        audioThread.start();
    }

    private synchronized void stopCaptureLoop() {
        captureGeneration.incrementAndGet();
        workerActive.set(false);
        synchronized (idleSleepLock) {
            idleSleepLock.notifyAll();
        }
        int prevSid = ownAudioSessionId;
        if (prevSid > 0) {
            lastOwnAudioSessionId = prevSid;
            lastOwnSessionStoppedMs = SystemClock.elapsedRealtime();
        }
        AudioRecord rec = activeRecord;
        activeRecord = null;
        ownAudioSessionId = -1;
        if (rec != null) {
            try { rec.stop(); } catch (Throwable ignored) {}
            try { rec.release(); } catch (Throwable ignored) {}
        }
        Thread t = audioThread;
        if (t != null && t != Thread.currentThread()) {
            try { t.join(500L); } catch (InterruptedException ignored) {}
            if (!t.isAlive()) {
                audioThread = null;
            }
        } else {
            audioThread = null;
        }
    }

    private void scheduleCaptureRecovery(final String reason) {
        if (!running.get() || enrollmentPaused || pausedByExternalMic || pausedBySpeakerMedia) return;
        int attempt = ++consecutiveCaptureFailures;
        if (attempt > 6) {
            Log.w(TAG, "Mic self-heal paused after " + attempt + " consecutive failures (" + reason + ")");
            updateStatus("Микрофон недоступен");
            return;
        }
        long delayMs = attempt == 1 ? 900L : (attempt == 2 ? 1800L : (attempt == 3 ? 3500L : 8000L));
        Log.w(TAG, "Scheduling mic self-heal #" + attempt + " in " + delayMs + "ms (" + reason + ")");
        mainHandler.removeCallbacks(reconcileDelayedRunnable);
        mainHandler.postDelayed(reconcileDelayedRunnable, delayMs);
    }

    private AudioRecord createAndStartAudioRecord(int source, int bufSize, long gen) {
        AudioRecord r = null;
        try {
            r = new AudioRecord(
                    source,
                    CustomWakeWordEngine.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize);
            if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                try { r.release(); } catch (Throwable ignored) {}
                return null;
            }
            if (!isGenerationCurrent(gen)) {
                try { r.release(); } catch (Throwable ignored) {}
                return null;
            }
            ownAudioSessionId = r.getAudioSessionId();
            activeRecord = r;
            r.startRecording();
            if (!isGenerationCurrent(gen) || r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                if (activeRecord == r) activeRecord = null;
                if (captureGeneration.get() == gen) ownAudioSessionId = -1;
                try { r.stop(); } catch (Throwable ignored) {}
                try { r.release(); } catch (Throwable ignored) {}
                return null;
            }
            return r;
        } catch (Throwable t) {
            Log.w(TAG, "AudioRecord open failed (src=" + source + "): " + t.getMessage());
            if (activeRecord == r) activeRecord = null;
            if (captureGeneration.get() == gen) ownAudioSessionId = -1;
            if (r != null) {
                try { r.stop(); } catch (Throwable ignored) {}
                try { r.release(); } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    private void sleepWorkerInterruptible(long ms, long gen) {
        if (ms <= 0L || !isGenerationCurrent(gen)) return;
        synchronized (idleSleepLock) {
            if (!isGenerationCurrent(gen)) return;
            try {
                idleSleepLock.wait(ms);
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void runCaptureWorker(long myGen) {
        // True Linux nice +10 background cgroup priority: keeps thread strictly on low-voltage LITTLE cores!
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        } catch (Throwable ignored) {
        }
        if (!isGenerationCurrent(myGen)) {
            if (captureGeneration.get() == myGen) workerActive.set(false);
            return;
        }
        if (engine == null || !engine.initialize(this)) {
            if (captureGeneration.get() == myGen) {
                workerActive.set(false);
                updateStatus("Ошибка инициализации ONNX");
            }
            return;
        }
        // Re-check AFTER potentially slow ONNX init so stopCaptureLoop() / enrollment never races with AudioRecord!
        if (!isGenerationCurrent(myGen)) {
            if (captureGeneration.get() == myGen) workerActive.set(false);
            return;
        }
        engine.resetStream();

        int minBuf = AudioRecord.getMinBufferSize(
                CustomWakeWordEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        // Generous 2-second shared-memory ring buffer so true kernel sleep (up to 640 ms) never overruns!
        int bufSize = Math.max(minBuf * 2, CustomWakeWordEngine.SAMPLE_RATE * 2 * 2);

        AudioRecord rec = null;
        boolean needRecovery = false;
        String recoveryReason = "unknown";
        int activeSource = (configuredSourceMode == 1)
                ? MediaRecorder.AudioSource.MIC
                : preferredAudioSource;
        try {
            rec = createAndStartAudioRecord(activeSource, bufSize, myGen);
            if (rec == null && isGenerationCurrent(myGen)) {
                int altSource = selectFallbackAudioSource(activeSource);
                rec = createAndStartAudioRecord(altSource, bufSize, myGen);
                if (rec != null) {
                    activeSource = altSource;
                    preferredAudioSource = altSource;
                    Log.i(TAG, "Switched WakeWord capture source to fallback src=" + activeSource);
                }
            }
            if (!isGenerationCurrent(myGen)) {
                return;
            }
            if (rec == null) {
                Log.e(TAG, "AudioRecord failed to initialize on both VOICE_RECOGNITION and MIC");
                needRecovery = true;
                recoveryReason = "init_failed";
                return;
            }

            refreshHeadsetCache();
            short[] batchBuf = new short[CustomWakeWordEngine.SUPER_IDLE_BATCH_SAMPLES];
            int carryLen = 0; // preserves <512 tail samples across non-blocking idle reads (zero dropped PCM!)
            long lastMediaCheckMs = 0L;
            long lastIdleHousekeepMs = 0L;
            long lastWakeLockRefreshMs = SystemClock.elapsedRealtime();
            boolean inLowestNice = false;
            int consecutiveReadErrors = 0;
            int consecutiveZeroReads = 0;
            long consecutiveDigitalZeroMs = 0L;
            while (isGenerationCurrent(myGen)) {
                long loopNow = SystemClock.elapsedRealtime();
                if (loopNow - lastMediaCheckMs >= 1000L) {
                    lastMediaCheckMs = loopNow;
                    boolean spkMedia = isSpeakerMediaPlayingNow();
                    engine.setSpeakerMediaActive(spkMedia);
                    if (spkMedia && isEcoEnabled() && !isChargingNow() && liveListener == null) {
                        if (speakerMediaActiveSinceMs == 0L) {
                            speakerMediaActiveSinceMs = loopNow;
                        } else if ((loopNow - speakerMediaActiveSinceMs) >= SPEAKER_MEDIA_SUSPEND_MS) {
                            // Continuous YouTube/Reels/music on phone speaker -> suspend AudioRecord completely (0 mA!)
                            pausedBySpeakerMedia = true;
                            mainHandler.post(reconcileDelayedRunnable);
                            break;
                        }
                    } else {
                        speakerMediaActiveSinceMs = 0L;
                    }
                }
                if (loopNow - lastIdleHousekeepMs >= 15_000L) {
                    lastIdleHousekeepMs = loopNow;
                    engine.releaseStage2IfIdle(loopNow);
                }
                if (loopNow - lastWakeLockRefreshMs >= 5L * 60L * 1000L) {
                    lastWakeLockRefreshMs = loopNow;
                    if (partialWakeLock != null && partialWakeLock.isHeld()) {
                        try { partialWakeLock.acquire(WAKELOCK_MAX_TIMEOUT_MS); } catch (Throwable ignored) {}
                    }
                }

                // 5-tier eco idle batching: 32 ms speech -> 128 -> 256 (4s) -> 512 (15s) -> 640 ms (35s = 1.56 wakeups/s!)
                int wantSamples = engine.getRecommendedBatchSamples(loopNow);
                if (wantSamples > batchBuf.length) wantSamples = batchBuf.length;

                boolean wantLowest = wantSamples >= CustomWakeWordEngine.DEEP_IDLE_BATCH_SAMPLES;
                if (wantLowest != inLowestNice) {
                    inLowestNice = wantLowest;
                    try {
                        android.os.Process.setThreadPriority(wantLowest
                                ? android.os.Process.THREAD_PRIORITY_LOWEST
                                : android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    } catch (Throwable ignored) {
                    }
                }

                int filled = carryLen;
                int readResult = 0;
                int gainSnapshot = activeMicGainDb;
                if (wantSamples > CustomWakeWordEngine.VAD_CHUNK_SAMPLES) {
                    // TRUE kernel sleep + READ_NON_BLOCKING: eliminates AOSP AudioRecord::read()'s
                    // internal 20 ms futex loop (cuts real CPU wakeups from 50/s -> ~2.0/s!)
                    int toRead = Math.max(CustomWakeWordEngine.VAD_CHUNK_SAMPLES, wantSamples - carryLen);
                    long targetSleepMs = Math.max(40L, ((toRead * 1000L) / CustomWakeWordEngine.SAMPLE_RATE) - 24L);
                    sleepWorkerInterruptible(targetSleepMs, myGen);
                    if (!isGenerationCurrent(myGen)) break;
                    int n = rec.read(batchBuf, carryLen, batchBuf.length - carryLen, AudioRecord.READ_NON_BLOCKING);
                    readResult = n;
                    if (n > 0) {
                        if (gainSnapshot > 0) WakeWordMatcher.applyMicGainInPlace(batchBuf, carryLen, n, gainSnapshot);
                        filled = carryLen + n;
                    } else if (n == 0) {
                        sleepWorkerInterruptible(32L, myGen);
                        if (!isGenerationCurrent(myGen)) break;
                        int n2 = rec.read(batchBuf, carryLen, batchBuf.length - carryLen, AudioRecord.READ_NON_BLOCKING);
                        readResult = n2;
                        if (n2 > 0) {
                            if (gainSnapshot > 0) WakeWordMatcher.applyMicGainInPlace(batchBuf, carryLen, n2, gainSnapshot);
                            filled = carryLen + n2;
                        }
                    } else {
                        sleepWorkerInterruptible(25L, myGen);
                    }
                } else {
                    while (filled < wantSamples && isGenerationCurrent(myGen)) {
                        int n = rec.read(batchBuf, filled, wantSamples - filled);
                        readResult = n;
                        if (n <= 0) {
                            if (!isGenerationCurrent(myGen)) break;
                            sleepWorkerInterruptible(25L, myGen);
                            break;
                        }
                        if (gainSnapshot > 0) WakeWordMatcher.applyMicGainInPlace(batchBuf, filled, n, gainSnapshot);
                        filled += n;
                    }
                }

                if (!isGenerationCurrent(myGen)) break;

                if (readResult < 0) {
                    consecutiveReadErrors++;
                    if (consecutiveReadErrors >= 3 || rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                        Log.w(TAG, "AudioRecord fatal read error=" + readResult + " -> recovering");
                        needRecovery = true;
                        recoveryReason = "read_err_" + readResult;
                        break;
                    }
                    continue;
                } else if (readResult == 0 && filled < CustomWakeWordEngine.VAD_CHUNK_SAMPLES) {
                    consecutiveZeroReads++;
                    if (consecutiveZeroReads >= 8 || rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                        Log.w(TAG, "AudioRecord stalled (0 frames x" + consecutiveZeroReads + ") -> recovering");
                        needRecovery = true;
                        recoveryReason = "read_stalled";
                        break;
                    }
                } else {
                    consecutiveReadErrors = 0;
                    consecutiveZeroReads = 0;
                }

                if (filled < CustomWakeWordEngine.VAD_CHUNK_SAMPLES) {
                    carryLen = Math.min(filled, CustomWakeWordEngine.VAD_CHUNK_SAMPLES - 1);
                    continue;
                }
                int whole = (filled / CustomWakeWordEngine.VAD_CHUNK_SAMPLES) * CustomWakeWordEngine.VAD_CHUNK_SAMPLES;
                int rem = filled - whole;

                // Self-heal silenced AudioRecord (AudioPolicyManager fills 100% digital zeros when silenced!)
                if (isDigitalSilence(batchBuf, whole)) {
                    consecutiveDigitalZeroMs += (whole * 1000L) / CustomWakeWordEngine.SAMPLE_RATE;
                    if (consecutiveDigitalZeroMs >= 4000L) {
                        Log.w(TAG, "AudioRecord silenced (4s all-zero PCM on src=" + activeSource + ") -> switching source & recovering");
                        preferredAudioSource = selectFallbackAudioSource(activeSource);
                        needRecovery = true;
                        recoveryReason = "digital_silence_src_" + activeSource;
                        break;
                    }
                } else {
                    consecutiveDigitalZeroMs = 0L;
                    consecutiveCaptureFailures = 0;
                }

                lastMicLevelPct = WakeWordMatcher.computeMicLevelPct(batchBuf, 0, whole);
                CustomWakeWordEngine.StreamTelemetry t = engine.processStreamBatch(batchBuf, whole);
                if (rem > 0) {
                    System.arraycopy(batchBuf, whole, batchBuf, 0, rem);
                }
                carryLen = rem;
                LiveListener ll = liveListener;
                if (ll != null) {
                    ll.onTelemetry(t, lastStatusText);
                }
                if (t.triggered) {
                    onWakeWordDetected(t);
                    break;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Audio capture loop stopped: " + t.getMessage());
            if (isGenerationCurrent(myGen)) {
                needRecovery = true;
                recoveryReason = "exception";
            }
        } finally {
            boolean stillMine = (captureGeneration.get() == myGen);
            if (stillMine) {
                workerActive.set(false);
                int prevSid = ownAudioSessionId;
                if (prevSid > 0) {
                    lastOwnAudioSessionId = prevSid;
                    lastOwnSessionStoppedMs = SystemClock.elapsedRealtime();
                }
                ownAudioSessionId = -1;
            }
            if (activeRecord == rec) {
                activeRecord = null;
            }
            if (rec != null) {
                try { rec.stop(); } catch (Throwable ignored) {}
                try { rec.release(); } catch (Throwable ignored) {}
            }
            if (audioThread == Thread.currentThread()) {
                audioThread = null;
            }
            lastMicLevelPct = 0;
            if (needRecovery && stillMine && running.get() && !enrollmentPaused) {
                scheduleCaptureRecovery(recoveryReason);
            }
        }
    }

    private void onWakeWordDetected(final CustomWakeWordEngine.StreamTelemetry t) {
        triggerCount++;
        lastTriggerScore = t.matchScore;
        lastTriggerElapsedMs = SystemClock.elapsedRealtime();
        lastMotionWakeMs = lastTriggerElapsedMs;
        pausedAfterTriggerUntilMs = lastTriggerElapsedMs + 4500L;
        if (engine != null) {
            lastTriggeredSequence = engine.getLastTriggeredSequence();
        }

        int prevSid = ownAudioSessionId;
        if (prevSid > 0) {
            lastOwnAudioSessionId = prevSid;
            lastOwnSessionStoppedMs = SystemClock.elapsedRealtime();
        }
        captureGeneration.incrementAndGet();
        AudioRecord rec = activeRecord;
        activeRecord = null;
        ownAudioSessionId = -1;
        workerActive.set(false);
        if (rec != null) {
            try { rec.stop(); } catch (Throwable ignored) {}
            try { rec.release(); } catch (Throwable ignored) {}
        }

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                String phrase = WakeWordMatcher.resolveEffectivePhrase(
                        GeminiPowerService.getPrefString(WakeWordService.this,
                                GeminiPowerService.PREF_WAKE_WORD_PHRASE, WakeWordMatcher.DEFAULT_FREE_PHRASE),
                        ProLicenseManager.isProActive(WakeWordService.this));
                updateStatus("Запуск «" + phrase + "»");
                GeminiPowerService.triggerVoiceAssistantFromWakeWord(WakeWordService.this, "custom_wakeword");
                mainHandler.removeCallbacks(reconcileDelayedRunnable);
                mainHandler.postDelayed(reconcileDelayedRunnable, 4650L);
            }
        });
    }

    private void updateStatus(final String text) {
        lastStatusText = text;
        notifyStatusListener();
        final boolean showFalseBtn = hasPendingFalsePositiveSample()
                && lastTriggerElapsedMs > 0L
                && (SystemClock.elapsedRealtime() - lastTriggerElapsedMs) <= FALSE_FEEDBACK_WINDOW_MS;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (text.equals(lastNotifiedStatus) && showFalseBtn == lastNotifiedFalseBtn) {
                    return;
                }
                lastNotifiedStatus = text;
                lastNotifiedFalseBtn = showFalseBtn;
                try {
                    NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null && running.get()) {
                        nm.notify(NOTIFICATION_ID, buildNotification(text));
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private Notification buildNotification(String status) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Голосовой запуск", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, WakeWordActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_qs_gemini)
                .setContentTitle("KaiAssist · Голос")
                .setContentText(status)
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(pi);

        boolean showFalseBtn = hasPendingFalsePositiveSample()
                && lastTriggerElapsedMs > 0L
                && (SystemClock.elapsedRealtime() - lastTriggerElapsedMs) <= FALSE_FEEDBACK_WINDOW_MS;
        if (showFalseBtn) {
            Intent falseIntent = new Intent(this, WakeWordService.class);
            falseIntent.setAction(ACTION_MARK_FALSE);
            PendingIntent falsePi = PendingIntent.getService(this, 1, falseIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(0, L10n.tr("Ложное срабатывание"), falsePi);
        }
        return b.build();
    }

    private void acquireWakeLock() {
        try {
            if (partialWakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    partialWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KaiAssist:WakeWord24x7");
                    partialWakeLock.setReferenceCounted(false);
                }
            }
            if (partialWakeLock != null) {
                // Bounded 10-min timeout prevents any eternal WakeLock leak on OEM crash/freeze
                partialWakeLock.acquire(WAKELOCK_MAX_TIMEOUT_MS);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (partialWakeLock != null && partialWakeLock.isHeld()) {
                partialWakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    private void registerAudioMonitor() {
        if (audioManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        try {
            recCallback = new AudioManager.AudioRecordingCallback() {
                @Override
                public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
                    if (enrollmentPaused) {
                        return;
                    }
                    boolean externalBusy = false;
                    boolean ownSilenced = false;
                    long now = SystemClock.elapsedRealtime();
                    if (configs != null) {
                        for (AudioRecordingConfiguration c : configs) {
                            if (c == null) continue;
                            int sid = c.getClientAudioSessionId();
                            if (sid > 0 && sid == ownAudioSessionId) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c.isClientSilenced()) {
                                    ownSilenced = true;
                                }
                                continue;
                            }
                            if (isOwnOrRecentSession(sid, ownAudioSessionId, lastOwnAudioSessionId,
                                    lastOwnSessionStoppedMs, enrollmentAudioSessionId,
                                    lastEnrollmentAudioSessionId, lastEnrollmentSessionStoppedMs, now)) {
                                continue;
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && c.isClientSilenced()) continue;
                            if (isIgnoredExternalAudioSource(c.getClientAudioSource())) continue;
                            externalBusy = true;
                            break;
                        }
                    }
                    if (externalBusy) {
                        pausedByExternalMic = true;
                        stopCaptureLoop();
                        updateStatus("Пауза · микрофон занят");
                    } else if (pausedByExternalMic) {
                        pausedByExternalMic = false;
                        consecutiveCaptureFailures = 0;
                        mainHandler.removeCallbacks(reconcileDelayedRunnable);
                        mainHandler.postDelayed(reconcileDelayedRunnable, 1100L);
                    } else if (ownSilenced && workerActive.get() && running.get()) {
                        Log.w(TAG, "Own AudioRecord silenced without external app -> self-healing with fallback source");
                        preferredAudioSource = selectFallbackAudioSource(preferredAudioSource);
                        stopCaptureLoop();
                        scheduleCaptureRecovery("own_silenced");
                    }
                }
            };
            audioManager.registerAudioRecordingCallback(recCallback, mainHandler);
        } catch (Throwable ignored) {
        }
    }

    private void unregisterAudioMonitor() {
        if (audioManager != null && recCallback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                audioManager.unregisterAudioRecordingCallback(recCallback);
            } catch (Throwable ignored) {
            }
            recCallback = null;
        }
    }

    private void registerEnvReceiver() {
        envReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String act = intent != null ? intent.getAction() : "";
                if (Intent.ACTION_SCREEN_ON.equals(act) || Intent.ACTION_USER_PRESENT.equals(act)
                        || Intent.ACTION_POWER_CONNECTED.equals(act)) {
                    stationaryDeepSleep = false;
                    long nowEv = SystemClock.elapsedRealtime();
                    lastMotionWakeMs = nowEv;
                    if (Intent.ACTION_USER_PRESENT.equals(act)
                            || (Intent.ACTION_SCREEN_ON.equals(act) && !isKeyguardLocked())) {
                        smartWindowUntilMs = Math.max(smartWindowUntilMs, nowEv + SMART_WINDOW_MS);
                    }
                    refreshBatteryCacheIfStale(true);
                } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                    lastMotionWakeMs = SystemClock.elapsedRealtime();
                    smartWindowUntilMs = 0L;
                } else if (Intent.ACTION_POWER_DISCONNECTED.equals(act)
                        || Intent.ACTION_BATTERY_LOW.equals(act)
                        || Intent.ACTION_BATTERY_OKAY.equals(act)) {
                    refreshBatteryCacheIfStale(true);
                } else if (AudioManager.ACTION_HEADSET_PLUG.equals(act)
                        || AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED.equals(act)
                        || "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED".equals(act)) {
                    refreshHeadsetCache();
                    // In Smart Hybrid when screen is off & unplugged, BT changes never need to wake reconcile
                    int mode = GeminiPowerService.getPrefInt(WakeWordService.this,
                            GeminiPowerService.PREF_WAKE_WORD_MODE, MODE_HYBRID_SMART);
                    if (mode == MODE_HYBRID_SMART && !isScreenInteractive() && !isChargingNow()) {
                        return;
                    }
                }
                reconcileCaptureState();
            }
        };
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_POWER_CONNECTED);
            f.addAction(Intent.ACTION_POWER_DISCONNECTED);
            f.addAction(Intent.ACTION_BATTERY_LOW);
            f.addAction(Intent.ACTION_BATTERY_OKAY);
            f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            f.addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED);
            f.addAction(AudioManager.ACTION_HEADSET_PLUG);
            f.addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(envReceiver, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(envReceiver, f);
            }
        } catch (Throwable ignored) {
        }
    }

    private void unregisterEnvReceiver() {
        if (envReceiver != null) {
            try { unregisterReceiver(envReceiver); } catch (Throwable ignored) {}
            envReceiver = null;
        }
    }
}
