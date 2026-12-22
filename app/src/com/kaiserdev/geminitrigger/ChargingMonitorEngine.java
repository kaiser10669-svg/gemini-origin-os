package com.kaiserdev.geminitrigger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Dual-Source Live Charging Monitor Engine (USB-C Input + Battery Terminal + Optional Calibration).
 *
 * Priority reading strategy:
 *  1) Real USB-C VBUS / charger input from /sys/class/power_supply/ (usb, cms, charge_pump, main, dc, charger, bms...)
 *     via direct sysfs read (if kernel allows) OR a SINGLE reusable persistent Shizuku `sh` process (zero process spam!).
 *  2) If sysfs is blocked by SELinux, falls back inside the SAME persistent shell to `dumpsys battery`.
 *  3) Battery terminal telemetry via Android BatteryManager + ACTION_BATTERY_CHANGED.
 *  4) Optional user calibration (OFF by default) for devices without USB-C sysfs telemetry:
 *     - Auto efficiency mode (converter losses + active screen load during charging only)
 *     - Manual power multiplier (default 1.20) & current coefficient/divisor (default 1.00) + Reset.
 */
public final class ChargingMonitorEngine {

    private static final String PREFS_NAME = "gemini_charge_monitor_prefs";
    private static final String KEY_CAL_ENABLED = "cal_enabled";
    private static final String KEY_CAL_MANUAL_MODE = "cal_manual_mode";
    private static final String KEY_CAL_POWER_MULT = "cal_power_mult";
    private static final String KEY_CAL_CURRENT_DIV = "cal_current_div";

    public static final float DEFAULT_POWER_MULT = 1.20f;
    public static final float DEFAULT_CURRENT_DIV = 1.00f;

    private static final String[] PREFERRED_NODES = new String[]{
            "usb", "cms", "vfcs-fchg", "vfcs-cp-0", "vfcs-cp-1", "vfcs-pi-i2c",
            "oplus_chg", "vooc", "svooc", "vooc_chg", "chg_pump",
            "charge_pump", "cp_master", "vivo_direct_charger",
            "direct_charger", "main", "dc", "charger", "pps", "buck",
            "ac", "wireless", "wls", "bq_bms", "bms"
    };

    // Per-node sticky unit flags to prevent 100%-trickle mis-scaling (e.g. 15000 uA misread as 15 A)
    private static final int UNIT_UNKNOWN = 0;
    private static final int UNIT_MICRO = 1;
    private static final int UNIT_MILLI = 2;

    public static final class CalibrationConfig {
        public boolean enabled;
        public boolean manualMode; // false = Auto efficiency, true = Manual factors
        public float powerMultiplier;
        public float currentDivisor;
    }

    public static final class ChargePoint {
        public final long timestampMs;
        public final float powerW;
        public final float tempC;
        public final int level;

        public ChargePoint(long timestampMs, float powerW, float tempC, int level) {
            this.timestampMs = timestampMs;
            this.powerW = powerW;
            this.tempC = tempC;
            this.level = level;
        }
    }

    public static final class ChargingSnapshot {
        // Real USB-C / Charger Input (from sysfs or live dumpsys charger fields)
        public boolean usbTelemetryAvailable;
        public boolean usbOnline;
        public String usbSourceNode;     // e.g. "usb", "cms", "dumpsys"
        public String usbSourceLabel;    // Human-readable Russian source badge
        public String usbType;           // e.g. "USB_PD", "FlashCharge", "USB_DCP"
        public float usbVoltageV;
        public float usbCurrentA;
        public float usbPowerW;

        // Session peak & curve telemetry
        public float sessionPeakPowerW;
        public float sessionMaxTempC;
        public int sessionSampleCount;
        public List<ChargePoint> sessionPoints;

        // Negotiated adapter capability from dumpsys (informational when live sysfs unavailable)
        public float adapterMaxVoltageV;
        public float adapterMaxCurrentA;
        public int adapterRatedPowerW;
        public boolean vivoFlashEngine;

        // Battery Terminal (BatteryManager + ACTION_BATTERY_CHANGED)
        public boolean charging;
        public boolean cablePlugged;
        public int batteryLevel;
        public float batteryTempC;
        public float batteryVoltageV;
        public float batteryCurrentA;
        public float batteryPowerW;
        public String pluggedLabel;
        public String healthLabel;
        public int cycleCount;
        public int chargeCounterMah;

        // Optional Wall Estimate / Calibration (ONLY when usbTelemetryAvailable == false && cal.enabled && charging)
        public boolean estimateActive;
        public String estimateLabel;
        public float estVoltageV;
        public float estCurrentA;
        public float estPowerW;

        // Live losses & efficiency when both USB and Battery readings exist
        public boolean hasLossStats;
        public float lossAndScreenW;
        public int efficiencyPercent;

        // Additional Hardware Context
        public float ramFreeGb;
        public float ramTotalGb;
        public float storageFreeGb;
        public float storageTotalGb;
        public int refreshRateHz;
        public int densityDpi;
        public int smallestWidthDp;
        public String deviceModel;
        public String socName;
        public String osDisplayId;
        public int cpuPeakFreqMhz;
        public float socTempC;
        public boolean shizukuReady;
        public String diagnosticNote;
    }

    public interface SnapshotListener {
        void onSnapshot(ChargingSnapshot snapshot);
    }

    private ChargingMonitorEngine() {
    }

    // ==================== CALIBRATION PERSISTENCE ====================

    public static CalibrationConfig loadCalibration(Context context) {
        CalibrationConfig c = new CalibrationConfig();
        if (context == null) {
            c.enabled = false;
            c.manualMode = false;
            c.powerMultiplier = DEFAULT_POWER_MULT;
            c.currentDivisor = DEFAULT_CURRENT_DIV;
            return c;
        }
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        c.enabled = sp.getBoolean(KEY_CAL_ENABLED, false);
        c.manualMode = sp.getBoolean(KEY_CAL_MANUAL_MODE, false);
        c.powerMultiplier = clampFloat(sp.getFloat(KEY_CAL_POWER_MULT, DEFAULT_POWER_MULT), 0.50f, 3.00f);
        c.currentDivisor = clampFloat(sp.getFloat(KEY_CAL_CURRENT_DIV, DEFAULT_CURRENT_DIV), 0.25f, 3.00f);
        return c;
    }

    public static void saveCalibration(Context context, CalibrationConfig cfg) {
        if (context == null || cfg == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CAL_ENABLED, cfg.enabled)
                .putBoolean(KEY_CAL_MANUAL_MODE, cfg.manualMode)
                .putFloat(KEY_CAL_POWER_MULT, clampFloat(cfg.powerMultiplier, 0.50f, 3.00f))
                .putFloat(KEY_CAL_CURRENT_DIV, clampFloat(cfg.currentDivisor, 0.25f, 3.00f))
                .apply();
    }

    public static CalibrationConfig resetCalibration(Context context) {
        CalibrationConfig c = new CalibrationConfig();
        c.enabled = false;
        c.manualMode = false;
        c.powerMultiplier = DEFAULT_POWER_MULT;
        c.currentDivisor = DEFAULT_CURRENT_DIV;
        saveCalibration(context, c);
        return c;
    }

    // ==================== UNIT NORMALIZATION HELPERS (PACKAGE-VISIBLE FOR VERIFICATION) ====================

    static float normalizeVoltageToVolts(double raw) {
        double a = Math.abs(raw);
        if (a <= 0.0) return 0f;
        double v;
        if (a >= 100000.0) {
            v = a / 1000000.0; // microvolts -> V
        } else if (a >= 1000.0) {
            v = a / 1000.0;    // millivolts -> V
        } else if (a > 60.0) {
            v = a / 100.0;     // rare centivolt registers
        } else {
            v = a;             // already Volts
        }
        if (v < 2.5 || v > 32.0) {
            return 0f;
        }
        return (float) v;
    }

    static float normalizeCurrentToAmps(double raw, String nodeKey, Map<String, Integer> unitHints) {
        double a = Math.abs(raw);
        if (a <= 0.0) return 0f;

        int hint = (unitHints != null && nodeKey != null && unitHints.containsKey(nodeKey))
                ? unitHints.get(nodeKey) : UNIT_UNKNOWN;

        if (a >= 25000.0) {
            hint = UNIT_MICRO;
            if (unitHints != null && nodeKey != null) {
                unitHints.put(nodeKey, UNIT_MICRO);
            }
        }

        double amps;
        if (hint == UNIT_MICRO) {
            amps = a / 1000000.0;
        } else if (hint == UNIT_MILLI) {
            amps = a / 1000.0;
        } else {
            // Unknown unit & < 25000: values >= 25 are almost certainly mA (0.025A..24.9A), < 25 are Amps
            if (a >= 25.0) {
                amps = a / 1000.0;
            } else {
                amps = a;
            }
        }

        if (amps < 0.0 || amps > 25.0) {
            return 0f;
        }
        return (float) amps;
    }

    static double parseNumericLine(String raw) {
        if (raw == null) return Double.NaN;
        String s = raw.trim();
        if (s.isEmpty()) return Double.NaN;
        try {
            return Double.parseDouble(s);
        } catch (Throwable ignored) {
            // Strip units if present (e.g. "5000000 uV" or "1200mA")
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if ((ch >= '0' && ch <= '9') || ch == '.' || (ch == '-' && sb.length() == 0)) {
                    sb.append(ch);
                } else if (sb.length() > 0) {
                    break;
                }
            }
            if (sb.length() == 0 || "-".contentEquals(sb)) return Double.NaN;
            try {
                return Double.parseDouble(sb.toString());
            } catch (Throwable ignored2) {
                return Double.NaN;
            }
        }
    }

    private static float clampFloat(float v, float min, float max) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return min;
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Pure calibration / wall-estimate calculation (package-visible for automated verification).
     * Never runs when USB-C hardware telemetry is present or when cable is unplugged / not charging.
     */
    static void applyCalibrationEstimate(ChargingSnapshot s, CalibrationConfig cal) {
        if (s == null) return;
        s.estimateActive = false;
        s.estimateLabel = "";
        s.estVoltageV = 0f;
        s.estCurrentA = 0f;
        s.estPowerW = 0f;

        if (cal == null || !cal.enabled || s.usbTelemetryAvailable) return;
        if (!s.charging || !s.cablePlugged || s.batteryPowerW <= 0.05f) return;

        s.estimateActive = true;
        if (!cal.manualMode) {
            // Auto efficiency model: ~14% converter losses + active screen load capped at 1.2W -> ~15-20% total across all regimes
            float screenAddW = Math.min(1.2f, s.batteryPowerW * 0.06f);
            s.estPowerW = s.batteryPowerW * 1.14f + screenAddW;

            float estV;
            if (s.batteryPowerW > 12.0f) {
                if (s.adapterMaxVoltageV >= 5.5f) {
                    estV = s.adapterMaxVoltageV;
                } else if (s.batteryPowerW > 18.0f) {
                    estV = Math.max(9.0f, s.batteryVoltageV);
                } else {
                    estV = Math.max(5.0f, s.batteryVoltageV);
                }
            } else {
                // 5V charging or 80-100% CV taper
                if (s.adapterMaxVoltageV >= 4.5f && s.adapterMaxVoltageV <= 5.5f) {
                    estV = s.adapterMaxVoltageV;
                } else {
                    estV = Math.max(5.0f, s.batteryVoltageV);
                }
            }
            s.estVoltageV = clampFloat(estV, 4.5f, 30.0f);
            s.estCurrentA = s.estPowerW / s.estVoltageV;
            int overheadPct = Math.round(((s.estPowerW / s.batteryPowerW) - 1.0f) * 100f);
            s.estimateLabel = "Оценка от розетки (авто-КПД +" + overheadPct + "%)";
        } else {
            float pMult = clampFloat(cal.powerMultiplier, 0.50f, 3.00f);
            float cDiv = clampFloat(cal.currentDivisor, 0.25f, 3.00f);
            s.estPowerW = s.batteryPowerW * pMult;
            s.estCurrentA = s.batteryCurrentA / cDiv;
            s.estVoltageV = (s.estCurrentA > 0.02f)
                    ? clampFloat(s.estPowerW / s.estCurrentA, 3.0f, 30.0f)
                    : s.batteryVoltageV;
            s.estimateLabel = String.format(Locale.US, "Калибровка (×%.2f Вт · /%.2f А)", pMult, cDiv);
        }
    }

    /**
     * Guarantee zero stuck digits when cable is unplugged (package-visible for automated verification).
     */
    static void clearUnpluggedUsbState(ChargingSnapshot s, boolean usbNodesAvailable, boolean shizukuReady) {
        if (s == null) return;
        s.cablePlugged = false;
        s.charging = false;
        s.usbTelemetryAvailable = usbNodesAvailable;
        s.usbOnline = false;
        s.usbVoltageV = 0f;
        s.usbCurrentA = 0f;
        s.usbPowerW = 0f;
        s.usbType = "Кабель отключён";
        s.adapterMaxVoltageV = 0f;
        s.adapterMaxCurrentA = 0f;
        s.adapterRatedPowerW = 0;
        s.vivoFlashEngine = false;
        s.hasLossStats = false;
        s.lossAndScreenW = 0f;
        s.efficiencyPercent = 0;
        s.estimateActive = false;
        s.estimateLabel = "";
        s.estVoltageV = 0f;
        s.estCurrentA = 0f;
        s.estPowerW = 0f;
        s.usbSourceLabel = usbNodesAvailable
                ? "От зарядки (USB · кабель отключён)"
                : "На батарее (системный API)";
        s.diagnosticNote = usbNodesAvailable
                ? "Узлы USB-C готовы — подключите кабель для замера входа"
                : (shizukuReady
                        ? "Ядро/SELinux закрывает sysfs; при подключении используется dumpsys / API"
                        : "Shizuku не активен — показания сняты с клемм батареи");
    }

    // ==================== PERSISTENT REUSABLE SHIZUKU SHELL (ZERO PROCESS SPAM) ====================

    private static final class PersistentShizukuShell {
        private IRemoteProcess process;
        private OutputStream stdin;
        private BufferedReader stdout;
        private long seq = 0L;

        synchronized boolean ensureOpen() {
            if (process != null && stdin != null && stdout != null) {
                return true;
            }
            close();
            if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
                return false;
            }
            try {
                IShizukuService svc = IShizukuService.Stub.asInterface(Shizuku.getBinder());
                if (svc == null) return false;
                IRemoteProcess p = svc.newProcess(new String[]{"sh"}, null, null);
                if (p == null) return false;
                OutputStream os = new ParcelFileDescriptor.AutoCloseOutputStream(p.getOutputStream());
                InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(p.getInputStream());
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                this.process = p;
                this.stdin = os;
                this.stdout = br;
                return true;
            } catch (Throwable ignored) {
                close();
                return false;
            }
        }

        synchronized String runBatch(String script) {
            if (!ensureOpen()) {
                return null;
            }
            String marker = "__KAI_PSU_END_" + (++seq) + "__";
            try {
                String payload = script + "\necho " + marker + "\n";
                stdin.write(payload.getBytes(StandardCharsets.UTF_8));
                stdin.flush();

                StringBuilder sb = new StringBuilder();
                String line;
                int guard = 0;
                while ((line = stdout.readLine()) != null) {
                    if (marker.equals(line.trim())) {
                        return sb.toString();
                    }
                    sb.append(line).append('\n');
                    if (++guard > 800) {
                        break;
                    }
                }
                // EOF -> shell died, reset cleanly
                close();
                return sb.length() > 0 ? sb.toString() : null;
            } catch (Throwable ignored) {
                close();
                return null;
            }
        }

        synchronized void close() {
            if (stdin != null) {
                try {
                    stdin.write("exit\n".getBytes(StandardCharsets.UTF_8));
                    stdin.flush();
                } catch (Throwable ignored) {
                }
                try {
                    stdin.close();
                } catch (Throwable ignored) {
                }
            }
            if (stdout != null) {
                try {
                    stdout.close();
                } catch (Throwable ignored) {
                }
            }
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
            stdin = null;
            stdout = null;
            process = null;
        }
    }

    // ==================== LIVE MONITOR SESSION (PAUSEABLE & LEAK-FREE) ====================

    public static final class LiveSession {
        private static final long POLL_INTERVAL_MS = 1200L;

        private final Context appCtx;
        private final SnapshotListener listener;
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private final ExecutorService worker = Executors.newSingleThreadExecutor();
        private final PersistentShizukuShell shizukuShell = new PersistentShizukuShell();
        private final Map<String, Integer> currentUnitHints = new HashMap<String, Integer>();

        private volatile boolean running = false;
        private volatile boolean paused = false;
        private volatile boolean pollInFlight = false;
        private volatile boolean pendingRefresh = false;
        private volatile long recentUnplugUntilMs = 0L;
        private volatile boolean nodesProbed = false;
        private volatile boolean directSysfsReadable = false;
        private volatile boolean shizukuSysfsReadable = false;
        private volatile boolean useDumpsysFallback = false;
        private final List<String> detectedUsbNodes = new ArrayList<String>();
        private static final int MAX_SESSION_POINTS = 90;
        private static final long SESSION_SAMPLE_MIN_GAP_MS = 1800L;
        private final List<ChargePoint> sessionHistory = new ArrayList<ChargePoint>();
        private float sessionPeakPowerW = 0f;
        private float sessionMaxTempC = 0f;
        private long lastHistoryRecordMs = 0L;

        private BroadcastReceiver powerAndScreenReceiver;
        private boolean receiverRegistered = false;

        private final Runnable tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (!running || paused) return;
                if (!isScreenInteractive()) {
                    return;
                }
                triggerAsyncSample();
                mainHandler.postDelayed(this, POLL_INTERVAL_MS);
            }
        };

        public LiveSession(Context context, SnapshotListener listener) {
            this.appCtx = context.getApplicationContext();
            this.listener = listener;
        }

        public void start() {
            if (running) return;
            running = true;
            paused = false;
            registerReceivers();
            triggerAsyncSample();
            mainHandler.removeCallbacks(tickRunnable);
            mainHandler.postDelayed(tickRunnable, POLL_INTERVAL_MS);
        }

        public void setPaused(boolean pause) {
            if (!running || this.paused == pause) return;
            this.paused = pause;
            if (pause) {
                mainHandler.removeCallbacks(tickRunnable);
            } else {
                triggerAsyncSample();
                mainHandler.removeCallbacks(tickRunnable);
                mainHandler.postDelayed(tickRunnable, POLL_INTERVAL_MS);
            }
        }

        public void forceRefreshNow() {
            if (!running) return;
            triggerAsyncSample();
        }

        /** Clears accumulated session peak metrics and curve points, then immediately samples again. */
        public void resetSessionStats() {
            synchronized (sessionHistory) {
                sessionHistory.clear();
                sessionPeakPowerW = 0f;
                sessionMaxTempC = 0f;
                lastHistoryRecordMs = 0L;
            }
            if (running) {
                triggerAsyncSample();
            }
        }

        public void stop() {
            running = false;
            paused = true;
            pendingRefresh = false;
            mainHandler.removeCallbacksAndMessages(null);
            unregisterReceivers();
            if (!worker.isShutdown()) {
                try {
                    worker.execute(new Runnable() {
                        @Override
                        public void run() {
                            shizukuShell.close();
                        }
                    });
                } catch (Throwable ignored) {
                }
                worker.shutdown();
            }
        }

        private boolean isScreenInteractive() {
            try {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                return pm == null || pm.isInteractive();
            } catch (Throwable ignored) {
                return true;
            }
        }

        private void registerReceivers() {
            if (receiverRegistered) return;
            powerAndScreenReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!running || intent == null || intent.getAction() == null) return;
                    String act = intent.getAction();
                    if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                        setPaused(true);
                    } else if (Intent.ACTION_SCREEN_ON.equals(act)) {
                        setPaused(false);
                    } else if (Intent.ACTION_POWER_DISCONNECTED.equals(act)) {
                        // Guard against sticky ACTION_BATTERY_CHANGED lag right as cable is pulled
                        recentUnplugUntilMs = System.currentTimeMillis() + 1400L;
                        triggerAsyncSample();
                    } else if (Intent.ACTION_POWER_CONNECTED.equals(act)) {
                        recentUnplugUntilMs = 0L;
                        triggerAsyncSample();
                    }
                }
            };
            try {
                IntentFilter f = new IntentFilter();
                f.addAction(Intent.ACTION_SCREEN_OFF);
                f.addAction(Intent.ACTION_SCREEN_ON);
                f.addAction(Intent.ACTION_POWER_CONNECTED);
                f.addAction(Intent.ACTION_POWER_DISCONNECTED);
                if (Build.VERSION.SDK_INT >= 33) {
                    appCtx.registerReceiver(powerAndScreenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    appCtx.registerReceiver(powerAndScreenReceiver, f);
                }
                receiverRegistered = true;
            } catch (Throwable ignored) {
            }
        }

        private void unregisterReceivers() {
            if (receiverRegistered && powerAndScreenReceiver != null) {
                try {
                    appCtx.unregisterReceiver(powerAndScreenReceiver);
                } catch (Throwable ignored) {
                }
            }
            receiverRegistered = false;
            powerAndScreenReceiver = null;
        }

        private void triggerAsyncSample() {
            if (!running) return;
            if (pollInFlight) {
                pendingRefresh = true;
                return;
            }
            pollInFlight = true;
            try {
                worker.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (!running) return;
                            final ChargingSnapshot snap = collectSnapshot();
                            if (running && listener != null) {
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (running && listener != null) {
                                            listener.onSnapshot(snap);
                                        }
                                    }
                                });
                            }
                        } finally {
                            pollInFlight = false;
                            if (pendingRefresh && running && !paused) {
                                pendingRefresh = false;
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        triggerAsyncSample();
                                    }
                                });
                            }
                        }
                    }
                });
            } catch (Throwable ignored) {
                pollInFlight = false;
            }
        }

        private ChargingSnapshot collectSnapshot() {
            ChargingSnapshot s = new ChargingSnapshot();
            OriginOsTweaksEngine.HardwareSnapshot hw = OriginOsTweaksEngine.readHardwareSnapshot(appCtx);

            // Base battery terminal & system metrics (use sticky unit normalization for BatteryManager current too!)
            s.batteryLevel = hw.batteryLevel;
            s.batteryTempC = hw.batteryTempC;
            s.batteryVoltageV = hw.batteryVoltageMv / 1000.0f;
            float normBatA = hw.batteryCurrentMa / 1000.0f;
            try {
                BatteryManager bm = (BatteryManager) appCtx.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null) {
                    int rawNow = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    if (rawNow != Integer.MIN_VALUE) {
                        normBatA = normalizeCurrentToAmps(rawNow, "bm:cur", currentUnitHints);
                    }
                }
            } catch (Throwable ignored) {
            }
            s.batteryCurrentA = normBatA;
            s.batteryPowerW = s.batteryVoltageV * s.batteryCurrentA;
            s.charging = hw.charging;
            s.pluggedLabel = hw.pluggedLabel;
            s.healthLabel = hw.healthLabel;
            s.cycleCount = hw.cycleCount;
            s.chargeCounterMah = hw.chargeCounterMah;
            s.ramFreeGb = hw.ramFreeGb;
            s.ramTotalGb = hw.ramTotalGb;
            s.storageFreeGb = hw.storageFreeGb;
            s.storageTotalGb = hw.storageTotalGb;
            s.refreshRateHz = hw.refreshRateHz;
            s.densityDpi = hw.densityDpi;
            s.smallestWidthDp = hw.smallestWidthDp;
            s.deviceModel = hw.deviceModel;
            s.socName = hw.socName;
            s.osDisplayId = hw.osDisplayId;

            int plugged = 0;
            try {
                Intent bi = appCtx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bi != null) {
                    plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                }
            } catch (Throwable ignored) {
            }
            s.cablePlugged = (plugged != 0) && (System.currentTimeMillis() >= recentUnplugUntilMs);
            if (!s.cablePlugged) {
                s.charging = false;
            }
            s.shizukuReady = ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission();

            // Probe power_supply nodes once (or re-probe if Shizuku just became ready)
            if (!nodesProbed || (s.shizukuReady && !directSysfsReadable && !shizukuSysfsReadable && !useDumpsysFallback)) {
                probePowerSupplyNodes(s.shizukuReady);
            }

            // 1. If cable is physically unplugged -> guarantee instant zeroing of all USB readings!
            if (!s.cablePlugged) {
                clearUnpluggedUsbState(s, (directSysfsReadable || shizukuSysfsReadable), s.shizukuReady);
                return finalizeSnapshot(s);
            }

            // 2. Cable IS plugged -> read real USB-C input telemetry (direct sysfs -> Shizuku sysfs -> dumpsys battery)
            boolean gotUsb = false;
            if (directSysfsReadable && !detectedUsbNodes.isEmpty()) {
                gotUsb = readUsbNodesDirect(s);
            }
            if (!gotUsb && shizukuSysfsReadable && !detectedUsbNodes.isEmpty() && s.shizukuReady) {
                gotUsb = readUsbNodesViaPersistentShell(s);
            }
            if (!gotUsb && s.shizukuReady) {
                gotUsb = readDumpsysBatteryViaPersistentShell(s);
            }

            // Strict unplug guard: if sysfs says online==0 AND voltage < 2.5V, zero cleanly
            if (gotUsb && (!s.usbOnline || s.usbVoltageV < 2.5f)) {
                s.usbVoltageV = 0f;
                s.usbCurrentA = 0f;
                s.usbPowerW = 0f;
                gotUsb = false;
            }

            if (gotUsb) {
                s.usbTelemetryAvailable = true;
                s.usbSourceLabel = "От зарядки (USB · " + s.usbSourceNode + ")";
                if (s.usbPowerW > 0.2f && s.batteryPowerW > 0.05f && s.charging) {
                    float diff = s.usbPowerW - s.batteryPowerW;
                    if (diff >= -0.3f) {
                        s.hasLossStats = true;
                        s.lossAndScreenW = Math.max(0f, diff);
                        s.efficiencyPercent = Math.min(99, Math.max(10, Math.round((s.batteryPowerW / s.usbPowerW) * 100f)));
                    }
                }
                s.diagnosticNote = "Прямое чтение входа USB-C (" + s.usbSourceNode + (s.usbType != null && !s.usbType.isEmpty() ? " · " + s.usbType : "") + ")";
            } else {
                s.usbTelemetryAvailable = false;
                s.usbSourceLabel = "На батарее (системный API)";
                if (!s.shizukuReady) {
                    s.diagnosticNote = "Shizuku не подключён — показаны данные с клемм батареи (BatteryManager)";
                } else {
                    s.diagnosticNote = "Ядро ограничило чтение USB sysfs (SELinux) — показаны данные с клемм батареи";
                }

                // 3. Optional Calibration / Wall Estimate (OFF by default, ONLY when charging & cable plugged!)
                applyCalibrationEstimate(s, loadCalibration(appCtx));
            }
            return finalizeSnapshot(s);
        }

        private ChargingSnapshot finalizeSnapshot(ChargingSnapshot s) {
            readLiveCpuAndThermals(s);
            float effectiveChargeW = s.usbTelemetryAvailable
                    ? s.usbPowerW
                    : (s.estimateActive ? s.estPowerW : Math.max(0f, s.batteryPowerW));
            float curvePowerW = (s.cablePlugged && s.charging)
                    ? effectiveChargeW
                    : Math.max(0f, s.batteryPowerW);
            long now = System.currentTimeMillis();
            synchronized (sessionHistory) {
                if (s.cablePlugged && s.charging && effectiveChargeW > sessionPeakPowerW) {
                    sessionPeakPowerW = effectiveChargeW;
                }
                if (s.batteryTempC > 0f && s.batteryTempC > sessionMaxTempC) {
                    sessionMaxTempC = s.batteryTempC;
                }
                if (sessionHistory.isEmpty() || (now - lastHistoryRecordMs) >= SESSION_SAMPLE_MIN_GAP_MS) {
                    if (sessionHistory.size() >= MAX_SESSION_POINTS) {
                        sessionHistory.remove(0);
                    }
                    sessionHistory.add(new ChargePoint(now, curvePowerW, s.batteryTempC, s.batteryLevel));
                    lastHistoryRecordMs = now;
                }
                s.sessionPeakPowerW = sessionPeakPowerW;
                s.sessionMaxTempC = sessionMaxTempC;
                s.sessionSampleCount = sessionHistory.size();
                s.sessionPoints = new ArrayList<ChargePoint>(sessionHistory);
            }
            return s;
        }

        private void probePowerSupplyNodes(boolean shizukuReady) {
            nodesProbed = true;
            detectedUsbNodes.clear();
            directSysfsReadable = false;
            shizukuSysfsReadable = false;
            useDumpsysFallback = false;

            // A) Try unprivileged direct Java read first (works on some permissive kernels without Shizuku!)
            try {
                File dir = new File("/sys/class/power_supply");
                File[] list = dir.listFiles();
                if (list != null && list.length > 0) {
                    Set<String> available = new LinkedHashSet<String>();
                    for (File f : list) {
                        if (f != null && isCandidateUsbNode(f.getName())) {
                            if (canReadAnyVoltageOrCurrentDirect(f)) {
                                available.add(f.getName());
                            }
                        }
                    }
                    if (!available.isEmpty()) {
                        addOrderedNodes(available, detectedUsbNodes);
                        directSysfsReadable = true;
                        return;
                    }
                }
            } catch (Throwable ignored) {
            }

            // B) Try single batched discovery inside persistent Shizuku shell
            if (shizukuReady) {
                String probeCmd = "for d in /sys/class/power_supply/*; do "
                        + "n=${d##*/}; "
                        + "case \"$n\" in battery|Battery) continue;; esac; "
                        + "if [ -r \"$d/voltage_now\" ] || [ -r \"$d/input_current_now\" ] || [ -r \"$d/current_now\" ]; then "
                        + "v=$(cat \"$d/voltage_now\" 2>/dev/null); "
                        + "ic=$(cat \"$d/input_current_now\" 2>/dev/null); "
                        + "c=$(cat \"$d/current_now\" 2>/dev/null); "
                        + "if [ -n \"$v\" ] || [ -n \"$ic\" ] || [ -n \"$c\" ]; then echo \"NODE:$n\"; fi; "
                        + "fi; done";
                String out = shizukuShell.runBatch(probeCmd);
                if (out != null && !out.isEmpty()) {
                    Set<String> found = new LinkedHashSet<String>();
                    String[] lines = out.split("\n");
                    for (String line : lines) {
                        if (line.startsWith("NODE:")) {
                            String name = line.substring(5).trim();
                            if (isCandidateUsbNode(name)) {
                                found.add(name);
                            }
                        }
                    }
                    if (!found.isEmpty()) {
                        addOrderedNodes(found, detectedUsbNodes);
                        shizukuSysfsReadable = true;
                        return;
                    }
                }
                // SELinux blocked sysfs -> mark dumpsys battery fallback
                useDumpsysFallback = true;
            }
        }

        private static boolean isCandidateUsbNode(String name) {
            if (name == null || name.isEmpty()) return false;
            String n = name.toLowerCase(Locale.US);
            if ("battery".equals(n) || "display".equals(n) || "tshell".equals(n) || "bat_encryptor".equals(n)) return false;
            return n.contains("usb") || n.contains("cms") || n.contains("vfcs") || n.contains("oplus")
                    || n.contains("vooc") || n.contains("svooc") || n.contains("pps") || n.contains("buck")
                    || n.contains("main") || n.contains("dc")
                    || n.contains("chg") || n.contains("charger") || n.contains("bms")
                    || n.contains("pump") || n.contains("cp") || n.contains("direct")
                    || n.contains("ac") || n.contains("wls") || n.contains("wireless")
                    || n.contains("pd") || n.contains("ufcs") || n.contains("adapter");
        }

        private static void readLiveCpuAndThermals(ChargingSnapshot s) {
            int maxKhz = 0;
            for (int cpu = 0; cpu < 12; cpu++) {
                String raw = readSmallFile(new File("/sys/devices/system/cpu/cpu" + cpu + "/cpufreq/scaling_cur_freq"));
                if (raw == null) {
                    if (cpu >= 8) break;
                    continue;
                }
                try {
                    int khz = Integer.parseInt(raw.trim());
                    if (khz > maxKhz && khz < 10000000) {
                        maxKhz = khz;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (maxKhz > 0) {
                s.cpuPeakFreqMhz = maxKhz / 1000;
            }

            float bestSocTemp = 0f;
            try {
                File thermalDir = new File("/sys/class/thermal");
                File[] zones = thermalDir.listFiles();
                if (zones != null) {
                    for (File z : zones) {
                        if (z == null || !z.getName().startsWith("thermal_zone")) continue;
                        String type = readSmallFile(new File(z, "type"));
                        if (type == null) continue;
                        String low = type.toLowerCase(Locale.US);
                        boolean isSoc = low.contains("cpu") || low.contains("soc")
                                || low.contains("ap") || low.contains("tsens")
                                || low.contains("mtktscpu") || low.contains("cluster");
                        if (!isSoc) continue;
                        String tempStr = readSmallFile(new File(z, "temp"));
                        if (tempStr == null) continue;
                        float rawT = Float.parseFloat(tempStr.trim());
                        float c = (Math.abs(rawT) > 200f) ? (rawT / 1000f) : rawT;
                        if (c >= 15f && c <= 115f && c > bestSocTemp) {
                            bestSocTemp = c;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            s.socTempC = bestSocTemp;
        }

        private static void addOrderedNodes(Set<String> available, List<String> out) {
            for (String pref : PREFERRED_NODES) {
                for (String a : available) {
                    if (a.equalsIgnoreCase(pref) && !out.contains(a)) {
                        out.add(a);
                    }
                }
            }
            for (String a : available) {
                if (!out.contains(a)) {
                    out.add(a);
                }
            }
        }

        private static boolean canReadAnyVoltageOrCurrentDirect(File dir) {
            return readSmallFile(new File(dir, "voltage_now")) != null
                    || readSmallFile(new File(dir, "input_current_now")) != null
                    || readSmallFile(new File(dir, "current_now")) != null;
        }

        private static String readSmallFile(File f) {
            if (f == null || !f.exists() || !f.canRead()) return null;
            try (FileInputStream fis = new FileInputStream(f);
                 BufferedReader br = new BufferedReader(new InputStreamReader(fis, StandardCharsets.UTF_8))) {
                String line = br.readLine();
                return line != null ? line.trim() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static final class ParsedNode {
            String name;
            boolean online;
            boolean hasOnlineField;
            String type = "";
            float voltageV;
            float currentA;
            int priority;
        }

        private boolean readUsbNodesDirect(ChargingSnapshot out) {
            List<ParsedNode> list = new ArrayList<ParsedNode>();
            for (int i = 0; i < detectedUsbNodes.size(); i++) {
                String name = detectedUsbNodes.get(i);
                File d = new File("/sys/class/power_supply", name);
                ParsedNode pn = parseRawFields(
                        name, i,
                        readSmallFile(new File(d, "online")),
                        readSmallFile(new File(d, "type")),
                        readSmallFile(new File(d, "voltage_now")),
                        readSmallFile(new File(d, "input_current_now")),
                        readSmallFile(new File(d, "current_now"))
                );
                if (pn != null) list.add(pn);
            }
            return selectBestNode(list, out);
        }

        private boolean readUsbNodesViaPersistentShell(ChargingSnapshot out) {
            // ONE single batched shell command across all detected nodes — zero process spawning!
            StringBuilder cmd = new StringBuilder();
            for (int i = 0; i < detectedUsbNodes.size(); i++) {
                String n = detectedUsbNodes.get(i);
                // Safe node name filter
                if (!n.matches("^[a-zA-Z0-9._-]+$")) continue;
                String p = "/sys/class/power_supply/" + n;
                cmd.append("echo \"N|").append(n).append("|\"")
                        .append("\"$(cat ").append(p).append("/online 2>/dev/null)|\"")
                        .append("\"$(cat ").append(p).append("/type 2>/dev/null)|\"")
                        .append("\"$(cat ").append(p).append("/voltage_now 2>/dev/null)|\"")
                        .append("\"$(cat ").append(p).append("/input_current_now 2>/dev/null)|\"")
                        .append("\"$(cat ").append(p).append("/current_now 2>/dev/null)\"; ");
            }
            String resp = shizukuShell.runBatch(cmd.toString());
            if (resp == null || resp.isEmpty()) {
                return false;
            }
            List<ParsedNode> list = new ArrayList<ParsedNode>();
            String[] lines = resp.split("\n");
            int idx = 0;
            for (String line : lines) {
                if (!line.startsWith("N|")) continue;
                String[] parts = line.split("\\|", -1);
                if (parts.length >= 7) {
                    ParsedNode pn = parseRawFields(
                            parts[1].trim(), idx++,
                            parts[2].trim(), parts[3].trim(),
                            parts[4].trim(), parts[5].trim(), parts[6].trim()
                    );
                    if (pn != null) list.add(pn);
                }
            }
            return selectBestNode(list, out);
        }

        private ParsedNode parseRawFields(String name, int priority,
                                          String onlineStr, String typeStr,
                                          String voltStr, String inCurrStr, String currStr) {
            ParsedNode pn = new ParsedNode();
            pn.name = name;
            pn.priority = priority;
            pn.type = typeStr != null ? typeStr.trim() : "";
            if (onlineStr != null && !onlineStr.isEmpty()) {
                pn.hasOnlineField = true;
                double ov = parseNumericLine(onlineStr);
                pn.online = (!Double.isNaN(ov) && ov >= 1.0);
            } else {
                pn.hasOnlineField = false;
                pn.online = true;
            }

            double vRaw = parseNumericLine(voltStr);
            if (!Double.isNaN(vRaw)) {
                pn.voltageV = normalizeVoltageToVolts(vRaw);
            }
            // Prefer input_current_now (true USB-C VBUS current), fallback to current_now
            double icRaw = parseNumericLine(inCurrStr);
            double cRaw = parseNumericLine(currStr);
            if (!Double.isNaN(icRaw) && Math.abs(icRaw) > 0.0) {
                pn.currentA = normalizeCurrentToAmps(icRaw, name + ":in", currentUnitHints);
            } else if (!Double.isNaN(cRaw) && Math.abs(cRaw) > 0.0) {
                pn.currentA = normalizeCurrentToAmps(cRaw, name + ":cur", currentUnitHints);
            }
            return pn;
        }

        private boolean selectBestNode(List<ParsedNode> nodes, ChargingSnapshot out) {
            if (nodes.isEmpty()) return false;

            // Best candidate: online==true, valid VBUS voltage (>= 3.5V) AND non-zero current
            ParsedNode bestFull = null;
            ParsedNode bestVoltOnly = null;
            ParsedNode bestCurrOnly = null;

            for (ParsedNode pn : nodes) {
                if (pn.hasOnlineField && !pn.online) continue;
                boolean hasV = pn.voltageV >= 3.5f;
                boolean hasI = pn.currentA >= 0.01f;
                if (hasV && hasI) {
                    if (bestFull == null || isBetterNode(pn, bestFull)) {
                        bestFull = pn;
                    }
                } else if (hasV) {
                    if (bestVoltOnly == null || pn.priority < bestVoltOnly.priority) {
                        bestVoltOnly = pn;
                    }
                } else if (hasI) {
                    if (bestCurrOnly == null || pn.priority < bestCurrOnly.priority) {
                        bestCurrOnly = pn;
                    }
                }
            }

            // Combine split-node Vivo/Qualcomm designs (e.g., `usb` has voltage_now while `main`/`cms` has input_current_now!)
            if (bestFull != null) {
                out.usbOnline = true;
                out.usbSourceNode = bestFull.name;
                out.usbType = formatChargeType(bestFull.type);
                out.usbVoltageV = bestFull.voltageV;
                out.usbCurrentA = bestFull.currentA;
                out.usbPowerW = bestFull.voltageV * bestFull.currentA;
                return true;
            }
            if (bestVoltOnly != null && bestCurrOnly != null) {
                out.usbOnline = true;
                out.usbSourceNode = bestVoltOnly.name + "+" + bestCurrOnly.name;
                out.usbType = formatChargeType(!bestVoltOnly.type.isEmpty() ? bestVoltOnly.type : bestCurrOnly.type);
                out.usbVoltageV = bestVoltOnly.voltageV;
                out.usbCurrentA = bestCurrOnly.currentA;
                out.usbPowerW = bestVoltOnly.voltageV * bestCurrOnly.currentA;
                return true;
            }
            return false;
        }

        private static boolean isBetterNode(ParsedNode a, ParsedNode b) {
            // Prefer usb/cms/charge_pump over bms; on fast-charge if a charge pump carries >15W prefer it over idle 5V node
            boolean aIsBms = a.name.toLowerCase(Locale.US).contains("bms");
            boolean bIsBms = b.name.toLowerCase(Locale.US).contains("bms");
            if (aIsBms != bIsBms) return !aIsBms;
            float pA = a.voltageV * a.currentA;
            float pB = b.voltageV * b.currentA;
            if (pA > 12f && pB < 3f) return true;
            if (pB > 12f && pA < 3f) return false;
            return a.priority < b.priority;
        }

        private boolean readDumpsysBatteryViaPersistentShell(ChargingSnapshot out) {
            String dump = shizukuShell.runBatch("dumpsys battery");
            if (dump == null || dump.isEmpty()) return false;

            float liveUsbV = 0f;
            float liveUsbA = 0f;
            float maxV = 0f;
            float maxA = 0f;
            int ratedPowerW = 0;
            boolean flashEngine = false;
            String cType = "";

            String[] lines = dump.split("\n");
            for (String rawLine : lines) {
                String line = rawLine.trim();
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String key = line.substring(0, colon).trim().toLowerCase(Locale.US);
                String val = line.substring(colon + 1).trim();

                if ("max charging voltage".equals(key)) {
                    double v = parseNumericLine(val);
                    if (!Double.isNaN(v)) maxV = normalizeVoltageToVolts(v);
                } else if ("max charging current".equals(key)) {
                    double a = parseNumericLine(val);
                    if (!Double.isNaN(a)) maxA = normalizeCurrentToAmps(a, "dumpsys:max", currentUnitHints);
                } else if ("adapter power".equals(key)) {
                    double pw = parseNumericLine(val);
                    if (!Double.isNaN(pw) && pw > 0.0 && pw <= 300.0) ratedPowerW = (int) Math.round(pw);
                } else if ("engine".equals(key)) {
                    double eng = parseNumericLine(val);
                    if (!Double.isNaN(eng) && eng >= 1.0) flashEngine = true;
                } else if (key.contains("vbus") || key.contains("usb voltage") || key.contains("charger voltage")
                        || key.equals("input_voltage")) {
                    double v = parseNumericLine(val);
                    if (!Double.isNaN(v)) liveUsbV = normalizeVoltageToVolts(v);
                } else if (key.contains("input_current") || key.contains("usb current") || key.contains("charger current")) {
                    double a = parseNumericLine(val);
                    if (!Double.isNaN(a)) liveUsbA = normalizeCurrentToAmps(a, "dumpsys:in", currentUnitHints);
                } else if (key.contains("charge type") || key.contains("charger type") || key.contains("fastcharge")) {
                    cType = val;
                }
            }

            out.adapterMaxVoltageV = maxV;
            out.adapterMaxCurrentA = maxA;
            out.adapterRatedPowerW = ratedPowerW;
            out.vivoFlashEngine = flashEngine;

            if (liveUsbV >= 3.5f && liveUsbA >= 0.01f) {
                out.usbOnline = true;
                out.usbSourceNode = "dumpsys";
                out.usbType = formatChargeType(cType);
                out.usbVoltageV = liveUsbV;
                out.usbCurrentA = liveUsbA;
                out.usbPowerW = liveUsbV * liveUsbA;
                return true;
            }
            return false;
        }

        private static String formatChargeType(String raw) {
            if (raw == null || raw.trim().isEmpty()) return "";
            String t = raw.trim();
            if ("USB_PD".equalsIgnoreCase(t)) return "USB Power Delivery";
            if ("USB_DCP".equalsIgnoreCase(t)) return "Зарядка DCP";
            if ("USB_HVDCP".equalsIgnoreCase(t) || "USB_HVDCP_3".equalsIgnoreCase(t)) return "QuickCharge / HV";
            if (t.toUpperCase(Locale.US).contains("SVOOC") || t.toUpperCase(Locale.US).contains("SUPERVOOC")) return "SuperVOOC";
            if (t.toUpperCase(Locale.US).contains("VOOC")) return "VOOC Flash";
            if ("USB_CDP".equalsIgnoreCase(t)) return "USB CDP";
            if ("USB".equalsIgnoreCase(t)) return "USB 5В";
            return t;
        }
    }
}
