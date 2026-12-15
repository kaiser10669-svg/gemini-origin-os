package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Lightweight rear-shell double-tap detector inspired by Tap, Tap / Columbus.
 * Uses hardware-fused linear acceleration (with high-pass accelerometer fallback)
 * plus gyroscope rotation rejection and ambient vibration tracking to prevent
 * false triggers while walking, shaking, or picking up the device.
 *
 * Battery discipline: sensors are automatically unregistered whenever the screen
 * turns off (ACTION_SCREEN_OFF) or the user disables the Back Tap toggle.
 */
public final class BackTapDetector implements SensorEventListener {

    public static final int SENSITIVITY_LOW = 0;
    public static final int SENSITIVITY_MEDIUM = 1;
    public static final int SENSITIVITY_HIGH = 2;

    public interface Listener {
        void onBackDoubleTap();
    }

    public interface TapPulseListener {
        void onTapPulse(float strengthRatio, String statusText, boolean accepted);
    }

    private static final long MIN_TAP_GAP_MS = 120L;
    private static final long MAX_TAP_GAP_MS = 500L;
    private static final long QUIET_CONFIRM_MS = 65L;
    private static final long COOLDOWN_MS = 1500L;
    private static final long GYRO_QUIET_WINDOW_MS = 190L;

    private final SensorManager sensorManager;
    private final Sensor accelSensor;
    private final boolean usingRawAccelerometer;
    private final Sensor gyroSensor;
    private final Listener listener;
    private volatile TapPulseListener pulseListener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean enabled = false;
    private boolean screenInteractive = true;
    private boolean registered = false;
    private int sensitivity = SENSITIVITY_MEDIUM;

    // Tunable thresholds derived from sensitivity preset
    private float minZAccel = 4.1f;
    private float minZJerk = 3.1f;
    private float maxGyroRadSec = 2.8f;

    // High-pass gravity estimator (only used if TYPE_LINEAR_ACCELERATION unavailable)
    private final float[] gravity = new float[]{0f, 0f, 9.81f};
    private boolean gravityInitialized = false;

    // Signal filtering & state machine
    private float prevAz = 0f;
    private float ambientZ = 0f;
    private float recentGyroPeak = 0f;
    private long lastHighGyroTimeMs = 0L;
    private long lastSpikeTimeMs = 0L;
    private long firstTapTimeMs = 0L;
    private long lastTriggerTimeMs = 0L;
    private long lastSensorTimeMs = 0L;
    private boolean awaitingQuietConfirm = false;

    private final Runnable confirmDoubleTapRunnable = new Runnable() {
        @Override
        public void run() {
            if (!awaitingQuietConfirm) {
                return;
            }
            awaitingQuietConfirm = false;
            firstTapTimeMs = 0L;
            long now = lastSensorTimeMs > 0L ? lastSensorTimeMs : SystemClock.elapsedRealtime();
            if (!enabled || !screenInteractive) {
                return;
            }
            if (now - lastHighGyroTimeMs < GYRO_QUIET_WINDOW_MS) {
                return;
            }
            lastTriggerTimeMs = now;
            if (listener != null) {
                listener.onBackDoubleTap();
            }
        }
    };

    public BackTapDetector(Context context, Listener listener) {
        this.listener = listener;
        this.sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor linear = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) : null;
        if (linear != null) {
            this.accelSensor = linear;
            this.usingRawAccelerometer = false;
        } else {
            this.accelSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
            this.usingRawAccelerometer = true;
        }
        this.gyroSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
        applySensitivityThresholds(SENSITIVITY_MEDIUM);
    }

    public void setTapPulseListener(TapPulseListener l) {
        this.pulseListener = l;
    }

    private void emitTapPulse(final float ratio, final String status, final boolean accepted) {
        final TapPulseListener pl = this.pulseListener;
        if (pl == null) {
            return;
        }
        handler.post(new Runnable() {
            @Override
            public void run() {
                pl.onTapPulse(ratio, status, accepted);
            }
        });
    }

    public boolean isHardwareSupported() {
        return sensorManager != null && accelSensor != null;
    }

    public boolean isActiveListening() {
        return registered;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isScreenInteractive() {
        return screenInteractive;
    }

    public int getSensitivity() {
        return sensitivity;
    }

    public void configure(boolean enabled, int sensitivityLevel, boolean interactive) {
        this.enabled = enabled;
        this.screenInteractive = interactive;
        applySensitivityThresholds(sensitivityLevel);
        syncSensorRegistration();
    }

    public void setScreenInteractive(boolean interactive) {
        boolean needsHeal = interactive && enabled && !registered;
        if (this.screenInteractive == interactive && !needsHeal) {
            return;
        }
        this.screenInteractive = interactive;
        syncSensorRegistration();
    }

    public void destroy() {
        this.enabled = false;
        unregisterSensors();
    }

    private void applySensitivityThresholds(int level) {
        int clamped = Math.max(SENSITIVITY_LOW, Math.min(SENSITIVITY_HIGH, level));
        this.sensitivity = clamped;
        if (clamped == SENSITIVITY_LOW) {
            minZAccel = 6.2f;
            minZJerk = 4.6f;
            maxGyroRadSec = 2.0f;
        } else if (clamped == SENSITIVITY_HIGH) {
            minZAccel = 2.7f;
            minZJerk = 2.0f;
            maxGyroRadSec = 3.6f;
        } else {
            minZAccel = 4.1f;
            minZJerk = 3.1f;
            maxGyroRadSec = 2.8f;
        }
    }

    private void syncSensorRegistration() {
        if (enabled && screenInteractive && isHardwareSupported()) {
            registerSensors();
        } else {
            unregisterSensors();
        }
    }

    private void registerSensors() {
        if (registered || sensorManager == null || accelSensor == null) {
            return;
        }
        resetState();
        try {
            // 25ms (40 Hz) sampling with 100ms hardware Sensor Hub FIFO batching cuts CPU wakeups by ~85%
            boolean ok = sensorManager.registerListener(this, accelSensor, 25000, 100000);
            if (ok) {
                if (gyroSensor != null) {
                    sensorManager.registerListener(this, gyroSensor, 33000, 100000);
                }
                registered = true;
            }
        } catch (Throwable ignored) {
            unregisterSensors();
        }
    }

    private void unregisterSensors() {
        handler.removeCallbacks(confirmDoubleTapRunnable);
        resetState();
        if (!registered || sensorManager == null) {
            registered = false;
            return;
        }
        try {
            sensorManager.unregisterListener(this);
        } catch (Throwable ignored) {
        }
        registered = false;
    }

    private void resetState() {
        gravityInitialized = false;
        prevAz = 0f;
        ambientZ = 0f;
        recentGyroPeak = 0f;
        lastHighGyroTimeMs = 0L;
        lastSpikeTimeMs = 0L;
        firstTapTimeMs = 0L;
        awaitingQuietConfirm = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || !registered) {
            return;
        }
        final int type = event.sensor.getType();
        final long nowMs = (event.timestamp > 0L)
                ? (event.timestamp / 1_000_000L)
                : SystemClock.elapsedRealtime();
        lastSensorTimeMs = nowMs;

        if (type == Sensor.TYPE_GYROSCOPE) {
            float wx = event.values[0];
            float wy = event.values[1];
            float wz = event.values[2];
            float mag = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
            recentGyroPeak = Math.max(mag, recentGyroPeak * 0.82f);
            if (mag > maxGyroRadSec) {
                lastHighGyroTimeMs = nowMs;
                if (awaitingQuietConfirm) {
                    cancelPendingConfirm();
                }
            }
            return;
        }

        if (type != Sensor.TYPE_LINEAR_ACCELERATION && type != Sensor.TYPE_ACCELEROMETER) {
            return;
        }

        float ax = event.values[0];
        float ay = event.values[1];
        float az = event.values[2];

        if (usingRawAccelerometer) {
            if (!gravityInitialized) {
                gravity[0] = ax;
                gravity[1] = ay;
                gravity[2] = az;
                gravityInitialized = true;
                return;
            }
            final float alpha = 0.80f;
            gravity[0] = alpha * gravity[0] + (1f - alpha) * ax;
            gravity[1] = alpha * gravity[1] + (1f - alpha) * ay;
            gravity[2] = alpha * gravity[2] + (1f - alpha) * az;
            ax -= gravity[0];
            ay -= gravity[1];
            az -= gravity[2];
        }

        float absZ = Math.abs(az);
        float jerkZ = Math.abs(az - prevAz);
        prevAz = az;

        // Track ambient walking/vehicle vibration baseline (clamp spike influence)
        float clampedForAmbient = Math.min(absZ, minZAccel * 1.25f);
        ambientZ = ambientZ * 0.90f + clampedForAmbient * 0.10f;

        if (nowMs - lastTriggerTimeMs < COOLDOWN_MS) {
            return;
        }

        float xyMag = (float) Math.hypot(ax, ay);
        float adaptiveAccelFloor = Math.max(minZAccel, ambientZ * 2.5f);
        float strengthRatio = adaptiveAccelFloor > 0f ? Math.min(1.6f, absZ / adaptiveAccelFloor) : 0f;
        boolean sharpZImpulse = absZ >= adaptiveAccelFloor
                && jerkZ >= minZJerk
                && absZ >= xyMag * 0.80f;

        if (!sharpZImpulse) {
            if (pulseListener != null && absZ >= minZAccel * 0.45f && jerkZ >= minZJerk * 0.5f && absZ >= xyMag * 0.7f) {
                emitTapPulse(strengthRatio, "Слабо (" + Math.round(strengthRatio * 100f) + "%)", false);
            }
            if (firstTapTimeMs != 0L && !awaitingQuietConfirm && (nowMs - firstTapTimeMs) > MAX_TAP_GAP_MS) {
                firstTapTimeMs = 0L;
            }
            return;
        }

        // Reject tap impulses while the phone is actively rotating/swinging (walking / picking up)
        if (nowMs - lastHighGyroTimeMs < GYRO_QUIET_WINDOW_MS || recentGyroPeak > maxGyroRadSec * 1.15f) {
            emitTapPulse(strengthRatio, "Поворот (защита)", false);
            firstTapTimeMs = 0L;
            cancelPendingConfirm();
            return;
        }

        // Ignore high-frequency ringdown from the same tap impact
        if (nowMs - lastSpikeTimeMs < MIN_TAP_GAP_MS) {
            return;
        }
        lastSpikeTimeMs = nowMs;

        // If a 3rd strong impulse hits during quiet confirm -> shake burst, abort
        if (awaitingQuietConfirm) {
            emitTapPulse(strengthRatio, "Тряска (отмена)", false);
            cancelPendingConfirm();
            firstTapTimeMs = 0L;
            return;
        }

        if (firstTapTimeMs == 0L || (nowMs - firstTapTimeMs) > MAX_TAP_GAP_MS) {
            firstTapTimeMs = nowMs;
            emitTapPulse(strengthRatio, "1-й тап (" + Math.round(strengthRatio * 100f) + "%)", true);
            return;
        }

        long gap = nowMs - firstTapTimeMs;
        if (gap >= MIN_TAP_GAP_MS && gap <= MAX_TAP_GAP_MS) {
            emitTapPulse(strengthRatio, "Двойной тап! (" + Math.round(strengthRatio * 100f) + "%)", true);
            awaitingQuietConfirm = true;
            handler.removeCallbacks(confirmDoubleTapRunnable);
            handler.postDelayed(confirmDoubleTapRunnable, QUIET_CONFIRM_MS);
        } else {
            firstTapTimeMs = nowMs;
        }
    }

    private void cancelPendingConfirm() {
        awaitingQuietConfirm = false;
        handler.removeCallbacks(confirmDoubleTapRunnable);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
