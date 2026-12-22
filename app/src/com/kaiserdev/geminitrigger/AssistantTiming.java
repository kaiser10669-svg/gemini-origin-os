package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;

/**
 * Per-driver, device-side timing snapshot. Read at gesture boundaries, never per frame.
 * No cloud changes, network access, package lists or capability overrides.
 */
public final class AssistantTiming {
    enum Field {
        OPEN(15,400,5), LOCKED(40,400,5), JOVI(40,400,5),
        DEBOUNCE(600,2500,50), MIC(300,2500,50), RETRY(800,2000,50);

        final int min, max, step;
        Field(int min, int max, int step) { this.min = min; this.max = max; this.step = step; }
        int clamp(int value) { return Math.max(min, Math.min(max, value)); }
    }

    private static final String PREFIX = "assistant_timing_v1_";
    final String driver;
    final boolean origin, manual, retry;
    private final int[] ms;

    private AssistantTiming(String driver, boolean manual, boolean retry, int... values) {
        this.driver = driver;
        this.origin = OemInterceptionDriver.DRIVER_ORIGINOS_VIVO.equals(driver)
                || OemInterceptionDriver.DRIVER_ORIGINOS_IQOO.equals(driver);
        this.manual = manual;
        this.retry = retry;
        ms = values;
        if (manual) for (Field f : Field.values()) {
            int value = ms[f.ordinal()];
            ms[f.ordinal()] = f == Field.LOCKED && !origin ? Field.OPEN.clamp(value) : f.clamp(value);
        }
    }

    static AssistantTiming defaults(EffectiveDriverConfig cfg) {
        int base = (int) cfg.assistantSettleMs;
        boolean vivo = OemInterceptionDriver.DRIVER_ORIGINOS_VIVO.equals(cfg.driverId)
                || OemInterceptionDriver.DRIVER_ORIGINOS_IQOO.equals(cfg.driverId);
        return new AssistantTiming(cfg.driverId, false, true, base, vivo ? Math.max(85,base) : base,
                Math.max(40,base), (int)cfg.assistantDebounceMs, (int)cfg.micWaitMs, PowerVoiceRetry.DELAY_MS);
    }

    static AssistantTiming decode(EffectiveDriverConfig cfg, String raw) {
        if (raw != null && !raw.isEmpty() && raw.length() <= 80) {
            String[] parts = raw.split(",", -1);
            if (parts.length == Field.values().length + 1 && ("1".equals(parts[0]) || "0".equals(parts[0]))) {
                try {
                    int[] values = new int[parts.length - 1];
                    for (int i = 0; i < values.length; i++) values[i] = Integer.parseInt(parts[i+1]);
                    return new AssistantTiming(cfg.driverId, true, "1".equals(parts[0]), values);
                } catch (NumberFormatException ignored) {}
            }
        }
        return defaults(cfg);
    }

    public static AssistantTiming read(Context c, EffectiveDriverConfig cfg) {
        return decode(cfg, c == null ? "" : GeminiPowerService.getPrefString(c, PREFIX + cfg.driverId, ""));
    }

    String encode() {
        if (!manual) return "";
        StringBuilder text = new StringBuilder(retry ? "1" : "0");
        for (int value : ms) text.append(',').append(value);
        return text.toString();
    }

    void save(Context c) {
        SharedPreferences.Editor edit = GeminiPowerService.getPrefs(c).edit();
        if (manual) edit.putString(PREFIX + driver, encode());
        else edit.remove(PREFIX + driver);
        edit.apply();
    }

    int get(Field f) { return ms[f.ordinal()]; }

    AssistantTiming with(Field f, int value) {
        int[] next = ms.clone();
        next[f.ordinal()] = value;
        return new AssistantTiming(driver, true, retry, next);
    }

    AssistantTiming withRetry(boolean enabled) {
        return new AssistantTiming(driver, true, enabled, ms.clone());
    }

    enum Preset { AUTO, QUICK, CLASSIC, STABLE }

    static AssistantTiming preset(EffectiveDriverConfig cfg, Preset preset) {
        AssistantTiming def = defaults(cfg);
        switch (preset) {
            case QUICK:
                return new AssistantTiming(cfg.driverId, true, true, 20, 50, 40, 1000, 650, 950);
            case CLASSIC:
                // OriginOS 6.9.8 timings, without the later second Google request.
                if (!def.origin) return def;
                return new AssistantTiming(cfg.driverId, true, false, 30, 85, 85, 1150, 950, 1150);
            case STABLE:
                return new AssistantTiming(cfg.driverId, true, true, 120, 160, 120, 1400, 1200, 1500);
            default: return def;
        }
    }

    public long debounce() { return get(Field.DEBOUNCE); }
    int microphone(boolean systemPanel) { return systemPanel && !manual ? 1000 : get(Field.MIC); }
    int retryDelay() { return retry ? get(Field.RETRY) : 0; }

    public long settle(long automatic, boolean locked, boolean voiceWake) {
        if (!manual) return automatic;
        return get(origin && voiceWake ? Field.JOVI : locked ? Field.LOCKED : Field.OPEN);
    }

    String summary() {
        return L10n.tr(manual ? "Вручную" : "Авто") + " · " + get(Field.OPEN) + " " + L10n.tr("мс")
                + " · " + L10n.tr("блок.") + " " + get(Field.LOCKED) + " " + L10n.tr("мс");
    }

    String diagnostic() {
        return (manual ? "manual" : "auto") + " open=" + get(Field.OPEN) + " lock=" + get(Field.LOCKED)
                + (origin ? " jovi=" + get(Field.JOVI) + " retry=" + retryDelay() : "")
                + " debounce=" + debounce() + " mic=" + microphone(false) + " panel=" + microphone(true);
    }

    // Only the most recent direct handover is kept in process memory. Measure the
    // interval from sending BACK to calling the selected action, not the action's duration.
    public static final class Sample {
        final long started;
        final long requested;
        final boolean locked, voice;
        final String driver;
        private long elapsed;

        public Sample(AssistantTiming timing, long delay, boolean locked, boolean voice) {
            this.driver = timing.driver;
            this.started = SystemClock.elapsedRealtime();
            this.requested = delay;
            this.locked = locked;
            this.voice = voice;
        }

        public void complete() {
            elapsed = SystemClock.elapsedRealtime() - started;
            last = this;
        }

        long elapsed() { return elapsed; }
    }

    private static volatile Sample last;
    static Sample latest(String driver) {
        Sample sample = last;
        return sample != null && sample.driver.equals(driver) ? sample : null;
    }
}
