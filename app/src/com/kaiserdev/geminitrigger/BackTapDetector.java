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

    private final BackTapSignal signal = new BackTapSignal();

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
    private long registeredAtMs, lastAccelerationMs;

    // Monotonic freshness only. No sample values are retained for diagnostics.
    static boolean stale(long now, long since, long last) {
        return now - Math.max(since, last) >= 1_200L;
    }

    boolean receiving(long now) {
        return registered && lastAccelerationMs > 0L && now - lastAccelerationMs < 1_200L;
    }

    void retryIfSilent(long now) {
        if (!registered || !enabled || !screenInteractive || !stale(now, registeredAtMs, lastAccelerationMs)) return;
        unregisterSensors();
        syncSensorRegistration();
    }
    private int sensitivity = SENSITIVITY_MEDIUM;

    // High-pass gravity estimator (only used if TYPE_LINEAR_ACCELERATION unavailable)
    private final float[] gravity = new float[]{0f, 0f, 9.81f};
    private boolean gravityInitialized = false;

    private final Runnable confirmDoubleTapRunnable = () -> confirmTap();

    private void confirmTap() {
        if (registered && enabled && screenInteractive && signal.confirm(SystemClock.elapsedRealtime())
                && listener != null) listener.onBackDoubleTap();
    }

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
        if (this.sensitivity != clamped) resetState();
        this.sensitivity = clamped;
        signal.configure(clamped);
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
            // Short impulses need 100 Hz. Keep FIFO batching below the confirmation window.
            boolean ok = sensorManager.registerListener(this, accelSensor, 10000, 40000);
            if (ok) {
                registeredAtMs = SystemClock.elapsedRealtime();
                lastAccelerationMs = 0L;
                registered = true;
                if (gyroSensor != null) {
                    sensorManager.registerListener(this, gyroSensor, 20000, 40000);
                }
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
        signal.reset();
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


        if (type == Sensor.TYPE_GYROSCOPE) {
            float wx = event.values[0];
            float wy = event.values[1];
            float wz = event.values[2];
            float mag = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
            signal.rotation(nowMs, mag);
            return;
        }

        if (type != Sensor.TYPE_LINEAR_ACCELERATION && type != Sensor.TYPE_ACCELEROMETER) {
            return;
        }

        lastAccelerationMs = nowMs;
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
            final float alpha = 0.92f;
            gravity[0] = alpha * gravity[0] + (1f - alpha) * ax;
            gravity[1] = alpha * gravity[1] + (1f - alpha) * ay;
            gravity[2] = alpha * gravity[2] + (1f - alpha) * az;
            ax -= gravity[0];
            ay -= gravity[1];
            az -= gravity[2];
        }

        BackTapSignal.Pulse pulse = signal.sample(nowMs, ax, ay, az);
        if (pulse == BackTapSignal.Pulse.PAIR) {
            handler.removeCallbacks(confirmDoubleTapRunnable);
            handler.postDelayed(confirmDoubleTapRunnable, BackTapSignal.CONFIRM_MS);
        }
        if (pulseListener == null || pulse == BackTapSignal.Pulse.NONE) return;
        float strength = signal.strength;
        String pct = " (" + Math.round(strength * 100f) + "%)";
        switch (pulse) {
            case FIRST: emitTapPulse(strength, "1-й тап" + pct, true); break;
            case PAIR: emitTapPulse(strength, "Двойной тап!" + pct, true); break;
            case WEAK: emitTapPulse(strength, "Слабо" + pct, false); break;
            case SHAKE: emitTapPulse(strength, "Тряска (отмена)", false); break;
            case ROTATION: emitTapPulse(strength, "Поворот (защита)", false); break;
            default: break;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
