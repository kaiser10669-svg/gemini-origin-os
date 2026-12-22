package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Spatial Titanium & Optical Obsidian UI primitives (visionOS / Apple Card / Porsche Cockpit / Leica):
 * - Smoked obsidian translucent glass with procedural 64x64 anti-banding grain & dynamic gyro specular rim.
 * - Android 13+ AGSL Fresnel rim shader with multi-layer Canvas gradient fallback.
 * - Precision Hero Reactor with calibrated watch ticks, volumetric sapphire aura & 450ms smooth pause.
 * - Floating Optical Glass Dock with liquid spring pill indicator & synchronized icon hop.
 * - Precision Power Arc gauge with wattage-reactive gradient & flowing energy particles.
 */
public final class EliteUiComponents {

    private EliteUiComponents() {
    }

    // Unified Shell Visual System:
    //   RESOLVED_CLASSIC (0) -> Spatial Titanium & Optical Obsidian (KaiAssist v5.7.0)
    //   RESOLVED_ORIGIN7 (1) -> OriginOS 7 Cinematic Atomic Twilight Frosted Glass
    //   RESOLVED_COLOR17 (2) -> ColorOS 17 Aquamorphic Luminous Cinema
    public static final int GLASS_LIGHT = 0;
    public static final int GLASS_BALANCED = 1;
    public static final int GLASS_CONTRAST = 2;

    private static volatile int activeResolvedStyle = UiShellTheme.RESOLVED_ORIGIN7;
    private static volatile int currentGlassPreset = GLASS_BALANCED;

    public static int COL_BG = 0xFF080A0F;
    public static int COL_SURFACE_TOP = 0xC40A0E17;
    public static int COL_SURFACE_BOT = 0xBC080B12;
    public static int COL_HERO_TOP = 0xCE0B101C;
    public static int COL_HERO_BOT = 0xC2080B12;
    public static final int COL_SOLID_SURFACE_TOP = 0xF010141F;
    public static final int COL_SOLID_SURFACE_BOT = 0xF00B0E16;
    public static int COL_WELL = 0xB0141926;
    public static final int COL_INK = 0xFFF6F8FC;
    public static final int COL_PLATINUM = 0xFFE8EEF8;
    public static int COL_SECONDARY = 0xFFB8C2D6;
    public static int COL_TERTIARY = 0xFF96A0B5;
    public static final int COL_DIVIDER = 0x1EFFFFFF;
    public static int COL_ACCENT = 0xFF5B95FF;
    public static int COL_CYAN_ICE = 0xFF67E8F9;
    public static int COL_SAPPHIRE = 0xFF3B82F6;
    public static int COL_ACCENT_SOFT = 0x243B82F6;
    public static final int COL_CTA_BG = 0xFFF4F6FA;
    public static final int COL_CTA_INK = 0xFF0A0B0E;
    public static int COL_GOLD = COL_ACCENT;
    public static final int COL_LED_GREEN = 0xFF32D583;
    public static final int COL_LED_AMBER = 0xFFF5A524;
    public static final int COL_LED_RED = 0xFFF05252;

    public static float COL_CARD_RADIUS_DP = 20f;
    public static float COL_HERO_RADIUS_DP = 24f;
    public static int COL_RIM_PEAK = 0x98E0F2FF;
    public static int COL_RIM_ACCENT = 0x3667E8F9;
    public static int COL_DOCK_TOP = 0xD80D111A;
    public static int COL_DOCK_BOT = 0xE6080A10;
    public static int COL_DOCK_PILL_TOP = 0xFF202A3F;
    public static int COL_DOCK_PILL_BOT = 0xFF151C2C;
    public static int COL_SWITCH_START = 0xFF3B82F6;
    public static int COL_SWITCH_END = 0xFF5B95FF;

    // Chromatic Squircle Palette (OriginOS 7 / ColorOS 17 Flagship Gradients: {start, end, glow})
    public static final int[] PAL_CORAL    = new int[]{0xFFFF4B7D, 0xFFFF7A59, 0xFFFF5A6E};
    public static final int[] PAL_AMETHYST = new int[]{0xFF8A4DFF, 0xFFC26BFF, 0xFFA45BFF};
    public static final int[] PAL_CYAN     = new int[]{0xFF00D2FF, 0xFF2979FF, 0xFF14A8FF};
    public static final int[] PAL_AMBER    = new int[]{0xFFFFB800, 0xFFFF6B00, 0xFFFF9200};
    public static final int[] PAL_EMERALD  = new int[]{0xFF00E68A, 0xFF00B8A9, 0xFF00D09A};
    public static final int[] PAL_SAPPHIRE = new int[]{0xFF3B82F6, 0xFF6366F1, 0xFF4F75F5};
    public static final int[] PAL_ROSE     = new int[]{0xFFF43F5E, 0xFFEC4899, 0xFFF0447B};
    public static final int[] PAL_INDIGO   = new int[]{0xFF6366F1, 0xFF4338CA, 0xFF5552E0};
    public static final int[] PAL_LIME     = new int[]{0xFF22C55E, 0xFF0D9488, 0xFF16B074};

    public static int getActiveResolvedStyle() {
        return activeResolvedStyle;
    }

    public static boolean isModernShellActive() {
        return activeResolvedStyle != UiShellTheme.RESOLVED_CLASSIC;
    }

    public static boolean isColorOsSkinActive() {
        return activeResolvedStyle == UiShellTheme.RESOLVED_COLOR17;
    }

    public static String getActiveOsDesignLabel() {
        return UiShellTheme.getFullDesignLabel(activeResolvedStyle);
    }

    public static void applyShellTheme(int resolvedStyle, int glassPreset) {
        activeResolvedStyle = resolvedStyle;
        currentGlassPreset = glassPreset;
        if (resolvedStyle == UiShellTheme.RESOLVED_CLASSIC) {
            // Original KaiAssist v5.7.0 Spatial Titanium & Optical Obsidian
            COL_BG = 0xFF080A0F;
            COL_SECONDARY = 0xFFB8C2D6;
            COL_TERTIARY = 0xFF96A0B5;
            COL_ACCENT = 0xFF5B95FF;
            COL_CYAN_ICE = 0xFF67E8F9;
            COL_SAPPHIRE = 0xFF3B82F6;
            COL_ACCENT_SOFT = 0x243B82F6;
            COL_GOLD = COL_ACCENT;
            COL_CARD_RADIUS_DP = 20f;
            COL_HERO_RADIUS_DP = 24f;
            COL_RIM_PEAK = 0x98E0F2FF;
            COL_RIM_ACCENT = 0x3667E8F9;
            COL_DOCK_TOP = 0xD80D111A;
            COL_DOCK_BOT = 0xE6080A10;
            COL_DOCK_PILL_TOP = 0xFF202A3F;
            COL_DOCK_PILL_BOT = 0xFF151C2C;
            COL_SWITCH_START = 0xFF3B82F6;
            COL_SWITCH_END = 0xFF5B95FF;
        } else if (resolvedStyle == UiShellTheme.RESOLVED_COLOR17) {
            // ColorOS 17 Quiet Luxury — Abyssal Teal & Liquid Platinum
            COL_BG = 0xFF04080B;
            COL_SECONDARY = 0xFF9AB2BA;
            COL_TERTIARY = 0xFF627A84;
            COL_ACCENT = 0xFF2DD4BF;
            COL_CYAN_ICE = 0xFF8BE8E2;
            COL_SAPPHIRE = 0xFF14B8A6;
            COL_ACCENT_SOFT = 0x222DD4BF;
            COL_GOLD = COL_ACCENT;
            COL_CARD_RADIUS_DP = 24f;
            COL_HERO_RADIUS_DP = 26f;
            COL_RIM_PEAK = 0x34D6FFF9;
            COL_RIM_ACCENT = 0x1867E8F9;
            COL_DOCK_TOP = 0xDC0A1318;
            COL_DOCK_BOT = 0xEA060C10;
            COL_DOCK_PILL_TOP = 0x24FFFFFF;
            COL_DOCK_PILL_BOT = 0x0FFFFFFF;
            COL_SWITCH_START = 0xFF0E9F8B;
            COL_SWITCH_END = 0xFF2DD4BF;
        } else {
            // OriginOS 7 Quiet Luxury — Midnight Obsidian & Sapphire Mist
            COL_BG = 0xFF05060A;
            COL_SECONDARY = 0xFFA2ADC2;
            COL_TERTIARY = 0xFF69748A;
            COL_ACCENT = 0xFF7B9CFF;
            COL_CYAN_ICE = 0xFFBCD0FF;
            COL_SAPPHIRE = 0xFF5D7DF2;
            COL_ACCENT_SOFT = 0x227B9CFF;
            COL_GOLD = COL_ACCENT;
            COL_CARD_RADIUS_DP = 25f;
            COL_HERO_RADIUS_DP = 27f;
            COL_RIM_PEAK = 0x34E8EEFF;
            COL_RIM_ACCENT = 0x189BB8FF;
            COL_DOCK_TOP = 0xDC0D1019;
            COL_DOCK_BOT = 0xEA070910;
            COL_DOCK_PILL_TOP = 0x24FFFFFF;
            COL_DOCK_PILL_BOT = 0x0FFFFFFF;
            COL_SWITCH_START = 0xFF5272E5;
            COL_SWITCH_END = 0xFF7E9CFF;
        }
        applyGlassPreset(glassPreset);
    }

    public static void applyGlassPreset(int preset) {
        currentGlassPreset = preset;
        if (activeResolvedStyle == UiShellTheme.RESOLVED_CLASSIC) {
            if (preset == GLASS_LIGHT) {
                COL_SURFACE_TOP = 0x8F0D111A;
                COL_SURFACE_BOT = 0x85090C13;
                COL_HERO_TOP = 0x990E131E;
                COL_HERO_BOT = 0x8F090C13;
                COL_WELL = 0x80161B26;
            } else if (preset == GLASS_CONTRAST) {
                COL_SURFACE_TOP = 0xE60D111A;
                COL_SURFACE_BOT = 0xE2090C13;
                COL_HERO_TOP = 0xEC0E131E;
                COL_HERO_BOT = 0xE6090C13;
                COL_WELL = 0xCC161B26;
            } else {
                COL_SURFACE_TOP = 0xC40A0E17;
                COL_SURFACE_BOT = 0xBC080B12;
                COL_HERO_TOP = 0xCE0B101C;
                COL_HERO_BOT = 0xC2080B12;
                COL_WELL = 0xB0141926;
            }
            return;
        }
        if (activeResolvedStyle == UiShellTheme.RESOLVED_COLOR17) {
            if (preset == GLASS_LIGHT) {
                COL_SURFACE_TOP = 0x9E0D171C;
                COL_SURFACE_BOT = 0xAA081014;
                COL_HERO_TOP = 0xAE0F1C22;
                COL_HERO_BOT = 0xBA091217;
                COL_WELL = 0x8C122028;
            } else if (preset == GLASS_CONTRAST) {
                COL_SURFACE_TOP = 0xD80B1419;
                COL_SURFACE_BOT = 0xE2070E12;
                COL_HERO_TOP = 0xE00D181E;
                COL_HERO_BOT = 0xE8081014;
                COL_WELL = 0xC0111E25;
            } else {
                COL_SURFACE_TOP = 0xBA0C161B;
                COL_SURFACE_BOT = 0xC6081014;
                COL_HERO_TOP = 0xC80E1A20;
                COL_HERO_BOT = 0xD4091116;
                COL_WELL = 0xA8111E26;
            }
            return;
        }
        if (preset == GLASS_LIGHT) {
            COL_SURFACE_TOP = 0x9E111520;
            COL_SURFACE_BOT = 0xAA0B0E16;
            COL_HERO_TOP = 0xAE141926;
            COL_HERO_BOT = 0xBA0D101A;
            COL_WELL = 0x8C161B28;
        } else if (preset == GLASS_CONTRAST) {
            COL_SURFACE_TOP = 0xD810131C;
            COL_SURFACE_BOT = 0xE20A0C13;
            COL_HERO_TOP = 0xE0131722;
            COL_HERO_BOT = 0xE80C0F17;
            COL_WELL = 0xC0151A26;
        } else {
            COL_SURFACE_TOP = 0xBA10131C;
            COL_SURFACE_BOT = 0xC60B0D14;
            COL_HERO_TOP = 0xC8131722;
            COL_HERO_BOT = 0xD40C0F17;
            COL_WELL = 0xA8151A26;
        }
    }

    // Precision Monochrome Vector Icons
    public static final int ICON_TAB_COCKPIT = 1;
    public static final int ICON_TAB_GESTURES = 2;
    public static final int ICON_TAB_SYSTEM = 3;
    public static final int ICON_SEARCH_LENS = 4;
    public static final int ICON_CAMERA_APERTURE = 5;
    public static final int ICON_VOICE_WAVE = 6;
    public static final int ICON_POWER = 7;
    public static final int ICON_HAPTIC = 8;
    public static final int ICON_DOUBLE_PRESS = 9;
    public static final int ICON_SPEAKER = 10;
    public static final int ICON_VIEWFINDER = 11;
    public static final int ICON_TILE = 12;
    public static final int ICON_LOCK_SHIELD = 13;
    public static final int ICON_TERMINAL_BOLT = 14;
    public static final int ICON_SLIDERS = 15;
    public static final int ICON_LAYERS = 16;
    public static final int ICON_GEAR = 17;
    public static final int ICON_CLEAN_SHIELD = 18;
    public static final int ICON_DOWNLOAD_UPDATE = 19;
    public static final int ICON_PLAY = 20;
    public static final int ICON_PAUSE = 21;
    public static final int ICON_INFO_STUDIO = 22;
    public static final int ICON_BACK_TAP = 23;
    public static final int ICON_BOTTOM_PILL = 24;
    public static final int ICON_ENGINEERING = 25;
    public static final int ICON_PURE_SOFTWARE = 26;
    public static final int ICON_DESIGN_CRAFT = 27;
    public static final int ICON_OTA_LIVE = 28;
    public static final int ICON_BOOK_GUIDE = 29;
    public static final int ICON_COPY = 30;
    public static final int ICON_CHECK_CIRCLE = 31;
    public static final int ICON_BELL_BOOST = 32;
    public static final int ICON_DNS_SHIELD = 33;
    public static final int ICON_SPEED_120 = 34;
    public static final int ICON_LAB_FLASK = 35;
    public static final int ICON_RADIO_5G = 36;
    public static final int ICON_BATTERY_BOLT = 37;
    public static final int ICON_DISPLAY_AMOLED = 38;
    public static final int ICON_BROOM_TURBO = 39;
    public static final int ICON_CLIPBOARD_SHIELD = 40;
    public static final int ICON_PALETTE_GLASS = 41;
    public static final int ICON_PING_RADAR = 42;
    public static final int ICON_GPS_SAT = 43;
    public static final int ICON_CLOUD_DIAG = 44;
    public static final int ICON_APP_SHIELD = 45;
    public static final int ICON_SCREEN_ASK = 46;
    public static final int ICON_EXPORT = 47;
    public static final int ICON_CHART_CURVE = 48;
    public static final int ICON_PROMPT_SPARK = 49;
    public static final int ICON_READINESS_SHIELD = 50;
    public static final int ICON_HEART = 51;
    public static final int ICON_HOME_LOOP = 52;

    /**
     * Tactile spring press physics (scale down to minScale on press -> overshoot spring rebound on release).
     */
    public static void attachPressPhysics(final View view, final float minScale) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                            .scaleX(minScale)
                            .scaleY(minScale)
                            .setDuration(85L)
                            .setInterpolator(new DecelerateInterpolator(1.6f))
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(240L)
                            .setInterpolator(new OvershootInterpolator(1.5f))
                            .start();
                }
                return false;
            }
        });
    }

    /** Hardware-accelerated colored ambient/spot shadow (API 28+, zero software blur overhead). */
    public static void applyColoredShadow(View v, int glowColor, float elevationDp, float dp) {
        if (v == null) return;
        v.setElevation(elevationDp * dp);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                int spot = (glowColor & 0x00FFFFFF) | 0xD8000000;
                int amb = (glowColor & 0x00FFFFFF) | 0x90000000;
                v.setOutlineSpotShadowColor(spot);
                v.setOutlineAmbientShadowColor(amb);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Gentle living breathing animation for active status LED dots (cleanly detached on stop/pause). */
    public static void attachBreathingPulse(final View dot, boolean active) {
        if (dot == null) return;
        Object old = dot.getTag(0x7F0A0091);
        if (old instanceof ValueAnimator) {
            ((ValueAnimator) old).cancel();
            dot.setTag(0x7F0A0091, null);
        }
        dot.setScaleX(1f);
        dot.setScaleY(1f);
        dot.setAlpha(1f);
        if (!active) {
            return;
        }
        ValueAnimator pulse = ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(2200L);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setInterpolator(new LinearInterpolator());
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                if (!dot.isAttachedToWindow()) {
                    animation.cancel();
                    return;
                }
                float t = (Float) animation.getAnimatedValue();
                float wave = 0.5f - 0.5f * (float) Math.cos(t * Math.PI * 2.0);
                float sc = 1.0f + 0.24f * wave;
                dot.setScaleX(sc);
                dot.setScaleY(sc);
                dot.setAlpha(0.72f + 0.28f * wave);
            }
        });
        dot.setTag(0x7F0A0091, pulse);
        pulse.start();
    }

    /**
     * Cinematic Staggered Entrance Choreography (12dp rise + 0.975 -> 1.0 micro-scale + fade, 260ms).
     */
    public static void animateStaggeredEntrance(ViewGroup container, float dp) {
        if (container == null) {
            return;
        }
        int delayIdx = 0;
        for (int i = 0; i < container.getChildCount(); i++) {
            final View child = container.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) {
                continue;
            }
            child.animate().cancel();
            child.setAlpha(0.10f);
            child.setTranslationY(12f * dp);
            child.setScaleX(0.975f);
            child.setScaleY(0.975f);
            long delay = Math.min(210L, delayIdx * 30L);
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(delay)
                    .setDuration(260L)
                    .setInterpolator(new DecelerateInterpolator(2.15f))
                    .start();
            delayIdx++;
        }
    }

    /**
     * Shared foreground-only gyroscope lighting controller (zero background sensor or battery usage).
     * Combines hardware TYPE_ROTATION_VECTOR / TYPE_GRAVITY with a subtle sinusoidal ambient drift
     * when stationary or on devices/emulators without gyro events.
     */
    public static final class TiltLightController implements SensorEventListener {
        private static final TiltLightController INSTANCE = new TiltLightController();
        private final WeakHashMap<View, Boolean> trackedViews = new WeakHashMap<>();
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private final float[] rotMatrix = new float[9];
        private final float[] orient = new float[3];

        private SensorManager sensorManager;
        private Sensor activeSensor;
        private boolean isGravitySensor = false;
        private boolean running = false;
        private boolean sensorRegistered = false;
        private boolean hasRef = false;
        private float refPitch = 0f;
        private float refRoll = 0f;
        private long lastRealSensorMs = 0L;

        private float targetTiltX = 0.45f;
        private float targetTiltY = -0.35f;
        private float smoothTiltX = 0.45f;
        private float smoothTiltY = -0.35f;
        private float fallbackPhase = 0.65f;

        private final Runnable tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (!running) {
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
                    mainHandler.postDelayed(this, 450L);
                    return;
                }
                long now = SystemClock.uptimeMillis();
                if (now - lastRealSensorMs > 650L) {
                    fallbackPhase += 0.026f;
                    targetTiltX = (float) Math.cos(fallbackPhase) * 0.72f;
                    targetTiltY = (float) Math.sin(fallbackPhase * 0.72f) * 0.52f;
                }
                smoothTiltX += (targetTiltX - smoothTiltX) * 0.10f;
                smoothTiltY += (targetTiltY - smoothTiltY) * 0.10f;

                List<View> views = new ArrayList<>(trackedViews.keySet());
                for (View v : views) {
                    if (v != null && v.isAttachedToWindow() && v.getVisibility() == View.VISIBLE) {
                        v.invalidate();
                    }
                }
                mainHandler.postDelayed(this, 36L);
            }
        };

        public static void start(Context context) {
            INSTANCE.startInternal(context);
        }

        public static void stop() {
            INSTANCE.stopInternal();
        }

        public static void registerView(View view) {
            if (view != null) {
                INSTANCE.trackedViews.put(view, Boolean.TRUE);
            }
        }

        public static float getTiltX() {
            return INSTANCE.smoothTiltX;
        }

        public static float getTiltY() {
            return INSTANCE.smoothTiltY;
        }

        private void startInternal(Context context) {
            if (context != null && sensorManager == null) {
                sensorManager = (SensorManager) context.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
                if (sensorManager != null) {
                    activeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
                    isGravitySensor = false;
                    if (activeSensor == null) {
                        activeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                    }
                    if (activeSensor == null) {
                        activeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
                        isGravitySensor = activeSensor != null;
                    }
                }
            }
            if (!sensorRegistered && sensorManager != null && activeSensor != null) {
                hasRef = false;
                try {
                    sensorRegistered = sensorManager.registerListener(this, activeSensor, SensorManager.SENSOR_DELAY_UI);
                } catch (Throwable ignored) {
                    sensorRegistered = false;
                }
            }
            if (!running) {
                running = true;
                mainHandler.removeCallbacks(tickRunnable);
                mainHandler.post(tickRunnable);
            }
        }

        private void stopInternal() {
            running = false;
            mainHandler.removeCallbacks(tickRunnable);
            if (sensorRegistered && sensorManager != null) {
                try {
                    sensorManager.unregisterListener(this);
                } catch (Throwable ignored) {
                }
            }
            sensorRegistered = false;
            hasRef = false;
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || !running || event.values == null) {
                return;
            }
            try {
                float dx;
                float dy;
                if (isGravitySensor && event.values.length >= 2) {
                    dx = clamp(-event.values[0] / 6.5f, -1f, 1f);
                    dy = clamp((event.values[1] - 4.5f) / 6.5f, -1f, 1f);
                } else {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values);
                    SensorManager.getOrientation(rotMatrix, orient);
                    float pitch = orient[1];
                    float roll = orient[2];
                    if (!hasRef) {
                        refPitch = pitch;
                        refRoll = roll;
                        hasRef = true;
                        return;
                    }
                    refPitch += (pitch - refPitch) * 0.012f;
                    refRoll += (roll - refRoll) * 0.012f;
                    dx = clamp((roll - refRoll) * 2.4f, -1f, 1f);
                    dy = clamp((pitch - refPitch) * 2.4f, -1f, 1f);
                }
                if (Math.abs(dx - targetTiltX) > 0.008f || Math.abs(dy - targetTiltY) > 0.008f) {
                    lastRealSensorMs = SystemClock.uptimeMillis();
                }
                targetTiltX = dx;
                targetTiltY = dy;
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }

        private static float clamp(float v, float min, float max) {
            return Math.max(min, Math.min(max, v));
        }
    }

    /**
     * API 33+ AGSL optical Fresnel glow & spatial glass interior shader helper.
     * Isolated into a separate static class so API 30-32 ART verifiers never see RuntimeShader.
     */
    private static final class AgslGlassHelper {
        private static final String OPTICAL_GLASS_AGSL =
                "uniform float2 uRes;"
                        + "uniform float2 uTilt;"
                        + "uniform float uRadius;"
                        + "uniform float4 uBaseTop;"
                        + "uniform float4 uBaseBot;"
                        + "uniform float uAccentStrength;"
                        + "uniform float uStyleMode;"
                        + "float sdRoundedRect(float2 p, float2 b, float r) {"
                        + "  float2 q = abs(p) - b + float2(r);"
                        + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;"
                        + "}"
                        + "half4 main(float2 fragCoord) {"
                        + "  float2 uv = fragCoord / max(uRes, float2(1.0));"
                        + "  float4 body = mix(uBaseTop, uBaseBot, clamp(uv.y, 0.0, 1.0));"
                        + "  float2 center = uRes * 0.5;"
                        + "  float2 p = fragCoord - center;"
                        + "  float d = sdRoundedRect(p, center, uRadius);"
                        + "  float edgeDist = clamp(1.0 - abs(d) / max(18.0, min(uRes.x, uRes.y) * 0.24), 0.0, 1.0);"
                        + "  float fresnel = pow(max(edgeDist, 0.0001), 2.35);"
                        + "  float2 dir = normalize(uTilt + float2(0.001, -0.001));"
                        + "  float2 pNorm = normalize(p + float2(0.001, 0.001));"
                        + "  float rimBias = clamp(dot(pNorm, dir) * 0.5 + 0.5, 0.0, 1.0);"
                        + "  float3 classicSpec = mix(float3(0.23, 0.51, 0.96), float3(0.78, 0.92, 1.0), rimBias);"
                        + "  float3 originSpec  = mix(float3(0.46, 0.54, 0.96), float3(0.86, 0.91, 1.0), rimBias);"
                        + "  float3 colorSpec   = mix(float3(0.16, 0.78, 0.74), float3(0.78, 0.98, 1.0), rimBias);"
                        + "  float3 iceSpec = uStyleMode < 0.5 ? classicSpec : mix(originSpec, colorSpec, clamp(uStyleMode - 1.0, 0.0, 1.0));"
                        + "  float sheen = smoothstep(0.35, 0.0, uv.y) * (uStyleMode < 0.5 ? 0.065 : 0.085);"
                        + "  float3 col = body.rgb + iceSpec * (fresnel * rimBias * uAccentStrength) + float3(sheen);"
                        + "  float outA = clamp(body.a + fresnel * 0.045, 0.0, 1.0);"
                        + "  return half4(col * outA, outA);"
                        + "}";

        final RuntimeShader shader;

        AgslGlassHelper() {
            RuntimeShader rs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    rs = new RuntimeShader(OPTICAL_GLASS_AGSL);
                } catch (Throwable ignored) {
                    rs = null;
                }
            }
            this.shader = rs;
        }

        boolean update(float w, float h, float radiusPx, int topCol, int botCol, float tiltX, float tiltY, float strength) {
            if (shader == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return false;
            }
            try {
                shader.setFloatUniform("uRes", w, h);
                shader.setFloatUniform("uTilt", tiltX, tiltY);
                shader.setFloatUniform("uRadius", Math.max(2f, Math.min(radiusPx, Math.min(w, h) * 0.5f)));
                shader.setFloatUniform("uBaseTop",
                        ((topCol >>> 16) & 0xFF) / 255f,
                        ((topCol >>> 8) & 0xFF) / 255f,
                        (topCol & 0xFF) / 255f,
                        ((topCol >>> 24) & 0xFF) / 255f);
                shader.setFloatUniform("uBaseBot",
                        ((botCol >>> 16) & 0xFF) / 255f,
                        ((botCol >>> 8) & 0xFF) / 255f,
                        (botCol & 0xFF) / 255f,
                        ((botCol >>> 24) & 0xFF) / 255f);
                shader.setFloatUniform("uAccentStrength", strength);
                shader.setFloatUniform("uStyleMode", (float) activeResolvedStyle);
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    /**
     * Spatial Optical Obsidian Glass Drawable:
     * - Semi-translucent smoked obsidian fill (lets live optical background breathe naturally).
     * - Android 13+ AGSL Fresnel inner luminescence + multi-layer Canvas gradient fallback.
     * - Subtle top internal white sheen (0.07 -> 0.00).
     * - 64x64 procedural anti-banding micro-grain inside bounds.
     * - Directional 1dp Gyro Specular Rim Light rotating smoothly with phone tilt.
     */
    public static class MachinedGlassDrawable extends Drawable {
        protected final float dp;
        protected final float radiusPx;
        protected final float strokePx;
        protected final int topFill;
        protected final int botFill;
        protected final boolean isAccentGlass;
        protected final boolean drawRim;
        protected final boolean useGrainAndSheen;
        protected final float agslGlowStrength;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private AgslGlassHelper agslHelper;
        private boolean isSolidFill = false;

        public MachinedGlassDrawable(float dp, float radiusDp, boolean accentRim) {
            this(
                    dp,
                    radiusDp,
                    COL_SURFACE_TOP,
                    COL_SURFACE_BOT,
                    accentRim ? 0x485B95FF : 0x26FFFFFF,
                    0x14FFFFFF,
                    0x14FFFFFF
            );
        }

        public MachinedGlassDrawable(float dp, float radiusDp,
                                     int topFill, int botFill,
                                     int topRim, int midRim, int botRim) {
            this.dp = dp;
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 0.95f * dp);
            this.topFill = topFill;
            this.botFill = botFill;
            int rimAlpha = (topRim >>> 24) & 0xFF;
            this.drawRim = rimAlpha > 0;
            this.isAccentGlass = (rimAlpha > 0x28) || ((topRim & 0x00FFFFFF) == 0x5B95FF) || ((topRim & 0x00FFFFFF) == 0x8AB4F8);
            int baseAlpha = (topFill >>> 24) & 0xFF;
            this.isSolidFill = (baseAlpha >= 0xFA && (topFill & 0x00FFFFFF) > 0x00808080);
            this.useGrainAndSheen = !this.isSolidFill && baseAlpha > 0x40;
            this.agslGlowStrength = isAccentGlass ? 0.16f : 0.09f;

            fillPaint.setStyle(Paint.Style.FILL);
            sheenPaint.setStyle(Paint.Style.FILL);
            grainPaint.setShader(CinematicVideoBgView.getSharedOpticalGrainShader());
            grainPaint.setFilterBitmap(false);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(isModernShellActive() ? Math.max(1f, 0.75f * dp) : strokePx);

            if (useGrainAndSheen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                agslHelper = new AgslGlassHelper();
                if (agslHelper.shader == null) {
                    agslHelper = null;
                }
            }
        }

        public static MachinedGlassDrawable attachSpatial(View v, float dp, float radiusDp, boolean accentHero) {
            MachinedGlassDrawable d = new MachinedGlassDrawable(
                    dp,
                    radiusDp,
                    accentHero ? COL_HERO_TOP : COL_SURFACE_TOP,
                    accentHero ? COL_HERO_BOT : COL_SURFACE_BOT,
                    accentHero ? 0x528AB4F8 : 0x26FFFFFF,
                    0x14FFFFFF,
                    0x10FFFFFF
            );
            if (v != null) {
                v.setBackground(d);
                TiltLightController.registerView(v);
            }
            return d;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float h = Math.max(1f, rect.height());

            if (agslHelper == null) {
                if (topFill == botFill) {
                    fillPaint.setShader(null);
                    fillPaint.setColor(topFill);
                } else {
                    fillPaint.setShader(new LinearGradient(
                            0f, rect.top, 0f, rect.bottom,
                            topFill, botFill, Shader.TileMode.CLAMP
                    ));
                }
            }

            if (useGrainAndSheen) {
                if (isModernShellActive()) {
                    sheenPaint.setShader(new LinearGradient(
                            0f, rect.top, 0f, rect.top + h * 0.28f,
                            0x0AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
                    ));
                } else {
                    sheenPaint.setShader(new LinearGradient(
                            0f, rect.top, 0f, rect.top + h * 0.45f,
                            isAccentGlass ? 0x20E4F1FF : 0x16FFFFFF,
                            0x00FFFFFF,
                            Shader.TileMode.CLAMP
                    ));
                }
            }
        }

        private float lastRimTiltX = Float.NaN;
        private float lastRimTiltY = Float.NaN;
        private float lastRimW = -1f;
        private float lastRimH = -1f;

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float tiltX = TiltLightController.getTiltX();
            float tiltY = TiltLightController.getTiltY();

            // 1. Glass base fill (AGSL Fresnel shader on API 33+, linear obsidian gradient fallback below 33)
            if (agslHelper != null && agslHelper.update(w, h, radiusPx, topFill, botFill, tiltX, tiltY, agslGlowStrength)) {
                fillPaint.setShader(agslHelper.shader);
            }
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);

            // 2. Subtle top internal edge highlight + procedural 64x64 anti-banding grain
            if (useGrainAndSheen) {
                canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
                canvas.drawRoundRect(rect, radiusPx, radiusPx, grainPaint);
            }

            // 3. Directional Gyro Specular Rim Light along glass chamfer (zero-alloc cached)
            if (drawRim) {
                if (w != lastRimW || h != lastRimH
                        || Math.abs(tiltX - lastRimTiltX) > 0.005f
                        || Math.abs(tiltY - lastRimTiltY) > 0.005f) {
                    lastRimW = w;
                    lastRimH = h;
                    lastRimTiltX = tiltX;
                    lastRimTiltY = tiltY;
                    float cx = rect.centerX();
                    float cy = rect.centerY();
                    float angleRad = (float) Math.atan2(tiltY - 0.35f, tiltX + 0.15f);
                    float dx = (float) Math.cos(angleRad) * w * 0.55f;
                    float dy = (float) Math.sin(angleRad) * h * 0.55f;
                    if (isModernShellActive()) {
                        int specPeak = isAccentGlass ? 0x34FFFFFF : 0x2CFFFFFF;
                        int specMid = 0x10FFFFFF;
                        int specShadow = 0x04FFFFFF;
                        strokePaint.setShader(new LinearGradient(
                                cx + dx, cy + dy,
                                cx - dx, cy - dy,
                                new int[]{specPeak, specMid, specShadow},
                                new float[]{0f, 0.44f, 1f},
                                Shader.TileMode.CLAMP
                        ));
                    } else {
                        int specPeak = isAccentGlass ? COL_RIM_PEAK : 0x68EEF4FF;
                        int specMid = isAccentGlass ? COL_RIM_ACCENT : 0x20FFFFFF;
                        int specShadow = 0x0CFFFFFF;
                        strokePaint.setShader(new LinearGradient(
                                cx + dx, cy + dy,
                                cx - dx, cy - dy,
                                new int[]{specPeak, specMid, specShadow},
                                new float[]{0f, 0.45f, 1f},
                                Shader.TileMode.CLAMP
                        ));
                    }
                }
                canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Native OriginOS 7 / ColorOS 17 Atomic Hero Card Drawable (AI-Студия Pro).
     */
    public static final class StudioAtomicHeroDrawable extends Drawable {
        private final float dp;
        private final float radiusPx;
        private final float strokePx;
        private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bloomPrimary = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bloomSecondary = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final long startMs = SystemClock.uptimeMillis();

        public StudioAtomicHeroDrawable(float dp, float radiusDp) {
            this.dp = dp;
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 0.75f * dp);
            basePaint.setStyle(Paint.Style.FILL);
            bloomPrimary.setStyle(Paint.Style.FILL);
            bloomSecondary.setStyle(Paint.Style.FILL);
            sheenPaint.setStyle(Paint.Style.FILL);
            sweepPaint.setStyle(Paint.Style.FILL);
            grainPaint.setShader(CinematicVideoBgView.getSharedOpticalGrainShader());
            grainPaint.setFilterBitmap(false);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        public static StudioAtomicHeroDrawable attach(View v, float dp) {
            StudioAtomicHeroDrawable d = new StudioAtomicHeroDrawable(dp, COL_HERO_RADIUS_DP);
            if (v != null) {
                v.setBackground(d);
                applyColoredShadow(v, isColorOsSkinActive() ? 0xFF0A3D42 : 0xFF18224A, 8f, dp);
                TiltLightController.registerView(v);
            }
            return d;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float w = Math.max(1f, rect.width());
            float h = Math.max(1f, rect.height());
            boolean colorSkin = isColorOsSkinActive();

            // Quiet Luxury Tinted Obsidian Glass base — serene, uniform, deep
            basePaint.setShader(new LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    colorSkin
                            ? new int[]{0xD20C181E, 0xDA081116, 0xE2060D11}
                            : new int[]{0xD2111521, 0xDA0D101A, 0xE2090B12},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
            bloomPrimary.setShader(new RadialGradient(
                    rect.left + w * 0.84f, rect.top + h * 0.12f, Math.max(w, h) * 0.76f,
                    colorSkin
                            ? new int[]{0x242DD4BF, 0x0C38BDF8, 0x00000000}
                            : new int[]{0x267B9CFF, 0x0E8A6BFF, 0x00000000},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP
            ));
            bloomSecondary.setShader(new RadialGradient(
                    rect.left + w * 0.16f, rect.top + h * 0.06f, Math.max(w, h) * 0.54f,
                    colorSkin
                            ? new int[]{0x148BE8E2, 0x0600D2C4, 0x00000000}
                            : new int[]{0x16BCD0FF, 0x065B7FFF, 0x00000000},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP
            ));
            sheenPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.top + h * 0.28f,
                    0x0CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
        }

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) return;

            canvas.drawRoundRect(rect, radiusPx, radiusPx, basePaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, bloomPrimary);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, bloomSecondary);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, grainPaint);

            // Hairline directional top specular light chamfer (top 22%, sides 7%, bottom 2%)
            float tiltX = TiltLightController.getTiltX();
            float shiftX = tiltX * w * 0.18f;
            rimPaint.setShader(new LinearGradient(
                    rect.centerX() + shiftX, rect.top,
                    rect.centerX() - shiftX, rect.bottom,
                    new int[]{0x38FFFFFF, 0x12FFFFFF, 0x04FFFFFF},
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            basePaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            basePaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Cinematic Bento Card with Localized Micro-Atmosphere Corner Glow & 1px Studio Specular Rim.
     */
    public static final class BentoAtmosphereDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int glowRgb;
        private final float glowXFrac;
        private final float glowYFrac;
        private final float glowIntensity;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public BentoAtmosphereDrawable(float dp, float radiusDp, int glowColor, float glowXFrac, float glowYFrac, float glowIntensity) {
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 0.75f * dp);
            this.glowRgb = glowColor & 0x00FFFFFF;
            this.glowXFrac = glowXFrac;
            this.glowYFrac = glowYFrac;
            this.glowIntensity = Math.min(0.085f, glowIntensity * 0.30f);
            fillPaint.setStyle(Paint.Style.FILL);
            glowPaint.setStyle(Paint.Style.FILL);
            sheenPaint.setStyle(Paint.Style.FILL);
            grainPaint.setShader(CinematicVideoBgView.getSharedOpticalGrainShader());
            grainPaint.setFilterBitmap(false);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        public static BentoAtmosphereDrawable attach(View v, float dp, float radiusDp, int glowColor, float glowXFrac, float glowYFrac, float intensity) {
            BentoAtmosphereDrawable d = new BentoAtmosphereDrawable(dp, radiusDp, glowColor, glowXFrac, glowYFrac, intensity);
            if (v != null) {
                v.setBackground(d);
                TiltLightController.registerView(v);
            }
            return d;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float w = Math.max(1f, rect.width());
            float h = Math.max(1f, rect.height());

            fillPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    COL_SURFACE_TOP, COL_SURFACE_BOT, Shader.TileMode.CLAMP
            ));
            // Whisper-subtle atmospheric depth without colored corner blotches
            int peakA = Math.min(0x18, Math.max(0, Math.round(255f * glowIntensity)));
            int midA = Math.min(0x0A, Math.max(0, Math.round(255f * glowIntensity * 0.35f)));
            glowPaint.setShader(new RadialGradient(
                    rect.left + w * glowXFrac, rect.top + h * glowYFrac, Math.max(w, h) * 0.95f,
                    new int[]{(peakA << 24) | glowRgb, (midA << 24) | glowRgb, 0x00000000},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP
            ));
            sheenPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.top + h * 0.28f,
                    0x0AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
        }

        private float lastRimTiltX = Float.NaN;
        private float lastRimW = -1f;

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) return;

            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, glowPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, grainPaint);

            // Hairline directional light rim (cached to avoid per-frame gradient allocations)
            float tiltX = TiltLightController.getTiltX();
            if (w != lastRimW || Math.abs(tiltX - lastRimTiltX) > 0.005f) {
                lastRimW = w;
                lastRimTiltX = tiltX;
                float shiftX = tiltX * w * 0.16f;
                rimPaint.setShader(new LinearGradient(
                        rect.centerX() + shiftX, rect.top,
                        rect.centerX() - shiftX, rect.bottom,
                        new int[]{0x2EFFFFFF, 0x10FFFFFF, 0x04FFFFFF},
                        new float[]{0f, 0.44f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }
            canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Chromatic Multi-Stop Gradient Drawable for Vivid Flagship Buttons, Studio Tiles & CTA Capsules.
     */
    public static final class ChromaticGradientDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int startCol;
        private final int endCol;
        private final boolean enableSweep;
        private final Paint gradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final long startMs = SystemClock.uptimeMillis();

        public ChromaticGradientDrawable(float dp, float radiusDp, int startCol, int endCol, boolean enableSweep) {
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 0.95f * dp);
            this.startCol = startCol;
            this.endCol = endCol;
            this.enableSweep = enableSweep;
            gradPaint.setStyle(Paint.Style.FILL);
            glossPaint.setStyle(Paint.Style.FILL);
            sweepPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float h = Math.max(1f, rect.height());
            gradPaint.setShader(new LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    startCol, endCol, Shader.TileMode.CLAMP
            ));
            glossPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.top + h * 0.48f,
                    0x42FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            rimPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    new int[]{0xAAFFFFFF, 0x2EFFFFFF, 0x18000000},
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) return;
            float r = Math.min(radiusPx, Math.min(w, h) * 0.5f);
            canvas.drawRoundRect(rect, r, r, gradPaint);
            canvas.drawRoundRect(rect, r, r, glossPaint);

            if (enableSweep) {
                long elapsed = (SystemClock.uptimeMillis() - startMs) % 4800L;
                if (elapsed < 860L) {
                    float t = elapsed / 860f;
                    float sx = rect.left - w * 0.35f + (w * 1.70f) * t;
                    float bw = Math.max(w * 0.25f, 34f);
                    sweepPaint.setShader(new LinearGradient(
                            sx - bw, rect.top, sx + bw, rect.bottom,
                            new int[]{0x00FFFFFF, 0x4CFFFFFF, 0x00FFFFFF},
                            new float[]{0f, 0.5f, 1f},
                            Shader.TileMode.CLAMP
                    ));
                    canvas.drawRoundRect(rect, r, r, sweepPaint);
                }
            }
            canvas.drawRoundRect(rect, r, r, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            gradPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            gradPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Sleek 4dp Luminous Atomic Readiness Progress Bar for the Home Readiness Bento Widget.
     */
    public static final class ReadinessProgressBarView extends View {
        private final float dp;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private int percent = 100;

        public ReadinessProgressBarView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(0x28FFFFFF);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void setPercent(int pct) {
            int clamped = Math.max(0, Math.min(100, pct));
            if (this.percent != clamped) {
                this.percent = clamped;
                updateFillShader(getWidth());
                invalidate();
            }
        }

        private void updateFillShader(int w) {
            if (w <= 0) return;
            float fillW = Math.max(4f * dp, w * (percent / 100f));
            int c0 = percent >= 80 ? 0xFF00E5A0 : 0xFFFFB547;
            int c1 = percent >= 80 ? 0xFF38BDF8 : 0xFFFF6B3D;
            fillPaint.setShader(new LinearGradient(0f, 0f, fillW, 0f, c0, c1, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateFillShader(w);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int h = (int) (5f * dp + 0.5f);
            setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec), h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = h * 0.5f;
            trackRect.set(0f, 0f, w, h);
            canvas.drawRoundRect(trackRect, r, r, trackPaint);
            if (percent > 0) {
                float fillW = Math.max(h, w * (percent / 100f));
                fillRect.set(0f, 0f, Math.min(w, fillW), h);
                if (fillPaint.getShader() == null) {
                    updateFillShader(w);
                }
                canvas.drawRoundRect(fillRect, r, r, fillPaint);
            }
        }
    }

    /**
     * Jewel-Tinted Obsidian Glass Squircle Medallion (Quiet Luxury):
     * Dark translucent obsidian crystal + 18-26% noble jewel tint + 0.75dp jewel light rim + crisp luminous glyph.
     */
    public static final class ChromaticSquircleIconView extends View {
        private final float dp;
        private final int sizePx;
        private final int iconType;
        private final int jewelRgb;
        private final int endRgb;
        private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF boxRect = new RectF();
        private final RectF glyphRect = new RectF();
        private final Path glyphPath = new Path();

        public ChromaticSquircleIconView(Context context, int iconType, int sizeDp, int[] palette) {
            this(context, iconType, sizeDp, palette[0], palette[1]);
        }

        public ChromaticSquircleIconView(Context context, int iconType, int sizeDp, int startCol, int endCol) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);
            this.iconType = iconType;
            this.jewelRgb = startCol & 0x00FFFFFF;
            this.endRgb = endCol & 0x00FFFFFF;

            basePaint.setStyle(Paint.Style.FILL);
            basePaint.setColor(0xC80D1018);

            bgPaint.setStyle(Paint.Style.FILL);
            glossPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(1f, 0.75f * dp));

            // Crisp luminous jewel-tinted platinum glyph (blended 42% towards pure white for diamond legibility)
            int r = ((startCol >> 16) & 0xFF);
            int g = ((startCol >> 8) & 0xFF);
            int b = (startCol & 0xFF);
            int lr = Math.min(255, (int) (r + (255 - r) * 0.42f));
            int lg = Math.min(255, (int) (g + (255 - g) * 0.42f));
            int lb = Math.min(255, (int) (b + (255 - b) * 0.42f));
            int glyphCol = 0xFF000000 | (lr << 16) | (lg << 8) | lb;

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.65f * dp);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(glyphCol);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(glyphCol);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float inset = 0.5f * dp;
            boxRect.set(inset, inset, w - inset, h - inset);
            // Soft internal jewel gradient: 24% top-left -> 10% bottom-right
            bgPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    (0x3D << 24) | jewelRgb, (0x1A << 24) | endRgb, Shader.TileMode.CLAMP
            ));
            glossPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h * 0.45f,
                    0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            // Razor 0.75dp jewel light rim: 35% top -> 12% mid -> 5% bottom
            rimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{(0x5A << 24) | jewelRgb, (0x20 << 24) | jewelRgb, 0x0DFFFFFF},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float r = Math.min(w, h) * 0.30f;
            canvas.drawRoundRect(boxRect, r, r, basePaint);
            canvas.drawRoundRect(boxRect, r, r, bgPaint);
            canvas.drawRoundRect(boxRect, r, r, glossPaint);
            canvas.drawRoundRect(boxRect, r, r, rimPaint);
            drawVectorGlyph(canvas, iconType, w * 0.5f, h * 0.5f, w * 0.25f, strokePaint, fillPaint, glyphRect, glyphPath);
        }
    }

    /**
     * Pure crisp monochrome vector glyph with ZERO backdrop circle (ideal on top of vivid chromatic tiles/pills).
     */
    public static final class PureGlyphView extends View {
        private final int sizePx;
        private final int iconType;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF glyphRect = new RectF();
        private final Path glyphPath = new Path();

        public PureGlyphView(Context context, int iconType, int sizeDp, int color) {
            super(context);
            float dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);
            this.iconType = iconType;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1.35f * dp, sizeDp * 0.082f * dp));
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(color);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            drawVectorGlyph(canvas, iconType, w * 0.5f, h * 0.5f, Math.min(w, h) * 0.42f, strokePaint, fillPaint, glyphRect, glyphPath);
        }
    }

    /**
     * Premium CTA pill with periodic subtle metallic specular sweep (every ~4.5s)
     * plus optional gyro rim for secondary glass capsules.
     */
    public static final class ShimmerCtaDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final boolean primaryCeramic;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final boolean enableSweep;
        private long startMs = SystemClock.uptimeMillis();

        public ShimmerCtaDrawable(float dp, boolean primaryCeramic, boolean enableSweep) {
            this.radiusPx = 999f * dp;
            this.strokePx = Math.max(1f, 0.95f * dp);
            this.primaryCeramic = primaryCeramic;
            this.enableSweep = enableSweep;

            bgPaint.setStyle(Paint.Style.FILL);
            sweepPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            bgPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    primaryCeramic ? 0xFFFFFFFF : 0xB8182032,
                    primaryCeramic ? 0xFFE5EBF5 : 0xB00E131D,
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float r = Math.min(radiusPx, h * 0.5f);
            canvas.drawRoundRect(rect, r, r, bgPaint);

            if (enableSweep) {
                long elapsed = (SystemClock.uptimeMillis() - startMs) % 4500L;
                if (elapsed < 950L) {
                    float t = elapsed / 950f;
                    float sx = rect.left - w * 0.35f + (w * 1.70f) * t;
                    float bandW = Math.max(w * 0.28f, 36f);
                    sweepPaint.setShader(new LinearGradient(
                            sx - bandW, rect.top, sx + bandW, rect.bottom,
                            primaryCeramic
                                    ? new int[]{0x00FFFFFF, 0x48DCEBFF, 0x00FFFFFF}
                                    : new int[]{0x00FFFFFF, 0x26DCEBFF, 0x00FFFFFF},
                            new float[]{0f, 0.5f, 1f},
                            Shader.TileMode.CLAMP
                    ));
                    canvas.drawRoundRect(rect, r, r, sweepPaint);
                }
            }

            float tiltX = TiltLightController.getTiltX();
            float tiltY = TiltLightController.getTiltY();
            float angleRad = (float) Math.atan2(tiltY - 0.4f, tiltX + 0.1f);
            float dx = (float) Math.cos(angleRad) * w * 0.5f;
            float dy = (float) Math.sin(angleRad) * h * 0.5f;
            rimPaint.setShader(new LinearGradient(
                    rect.centerX() + dx, rect.centerY() + dy,
                    rect.centerX() - dx, rect.centerY() - dy,
                    primaryCeramic ? new int[]{0x90FFFFFF, 0x208AB4F8, 0x10000000} : new int[]{0x66DCEBFF, 0x265B95FF, 0x12FFFFFF},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(rect, r, r, rimPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            bgPaint.setAlpha(alpha);
            rimPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            bgPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Minimalist geometric KAI Studio monogram (28dp) with subtle volumetric halo option.
     */
    public static final class KaiMonogramView extends View {
        private final float dp;
        private final int sizePx;
        private final boolean showHalo;
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        public KaiMonogramView(Context context, int sizeDp) {
            this(context, sizeDp, false);
        }

        public KaiMonogramView(Context context, int sizeDp, boolean showHalo) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);
            this.showHalo = showHalo;

            haloPaint.setStyle(Paint.Style.FILL);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(1.35f * dp);
            ringPaint.setColor(COL_PLATINUM);

            accentPaint.setStyle(Paint.Style.FILL);
            accentPaint.setColor(COL_CYAN_ICE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (showHalo && w > 0 && h > 0) {
                haloPaint.setShader(new RadialGradient(
                        w * 0.5f, h * 0.5f, Math.min(w, h) * 0.6f,
                        new int[]{0x483B82F6, 0x1E67E8F9, 0x00080A0F},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = getWidth() * (showHalo ? 0.34f : 0.44f);

            if (showHalo) {
                canvas.drawCircle(cx, cy, getWidth() * 0.58f, haloPaint);
            }
            ringPaint.setAlpha(105);
            canvas.drawCircle(cx, cy, r, ringPaint);

            ringPaint.setAlpha(230);
            canvas.save();
            canvas.rotate(-28f, cx, cy);
            oval.set(cx - r, cy - r * 0.46f, cx + r, cy + r * 0.46f);
            canvas.drawOval(oval, ringPaint);
            canvas.restore();

            canvas.drawCircle(cx, cy, 2.5f * dp, accentPaint);
        }
    }

    /**
     * Jewel-Grade Precision Cockpit Hero Reactor (Porsche Cockpit / Horological Chronometer / visionOS):
     * - 60 calibrated bezel tick marks (major ticks every 5).
     * - Continuously rotating sapphire-ice-white energy arc during Active mode.
     * - Deep layered volumetric breathing aura (4s smooth harmonic cycle).
     * - Cinematic 450ms deceleration transition into brushed matte titanium + restrained amber on Pause.
     */
    public static final class TactileTriggerDialView extends View {
        private final float dp;
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path starPath = new Path();
        private final RectF arcBounds = new RectF();
        private final Matrix sweepMatrix = new Matrix();
        private SweepGradient activeArcShader;

        private boolean serviceActive = true;
        private float activeMix = 1.0f; // 1.0 active, 0.0 paused (smooth 450ms transition)
        private float spinAngleDeg = -90f;
        private float breathPhase = 0f;
        private boolean pressedState = false;
        private float pressScale = 1f;
        private ValueAnimator pressAnim;
        private ValueAnimator modeAnim;
        private ValueAnimator spinAnim;
        private long lastSpinMs = 0L;

        public TactileTriggerDialView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;

            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);

            trackRingPaint.setStyle(Paint.Style.STROKE);
            trackRingPaint.setStrokeWidth(1.2f * dp);

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStrokeWidth(2.4f * dp);

            capPaint.setStyle(Paint.Style.FILL);
            capRimPaint.setStyle(Paint.Style.STROKE);
            capRimPaint.setStrokeWidth(1.05f * dp);

            innerRingPaint.setStyle(Paint.Style.STROKE);
            innerRingPaint.setStrokeWidth(0.75f * dp);
            innerRingPaint.setColor(0x18FFFFFF);

            starPaint.setStyle(Paint.Style.FILL);
            dotPaint.setStyle(Paint.Style.FILL);

            setClickable(true);
            setFocusable(true);
            startAmbientTicker();
        }

        public void setServiceActive(boolean active) {
            if (this.serviceActive == active) {
                return;
            }
            this.serviceActive = active;
            if (modeAnim != null) {
                modeAnim.cancel();
            }
            modeAnim = ValueAnimator.ofFloat(activeMix, active ? 1f : 0f);
            modeAnim.setDuration(450L);
            modeAnim.setInterpolator(new DecelerateInterpolator(2.0f));
            modeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    activeMix = (Float) animation.getAnimatedValue();
                    rebuildModeShaders(getWidth(), getHeight());
                    invalidate();
                }
            });
            modeAnim.start();
        }

        private void startAmbientTicker() {
            if (spinAnim != null) {
                return;
            }
            lastSpinMs = SystemClock.uptimeMillis();
            spinAnim = ValueAnimator.ofFloat(0f, 1f);
            spinAnim.setDuration(1000L);
            spinAnim.setRepeatCount(ValueAnimator.INFINITE);
            spinAnim.setInterpolator(new LinearInterpolator());
            spinAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    float dt = Math.min(0.05f, Math.max(0.001f, (now - lastSpinMs) / 1000f));
                    lastSpinMs = now;
                    // Smooth slow rotation (28 deg/s) + 4s harmonic breathing aura
                    spinAngleDeg = (spinAngleDeg + dt * (10f + 22f * activeMix)) % 360f;
                    breathPhase = (breathPhase + dt * (float) (Math.PI * 2.0 / 4.0)) % (float) (Math.PI * 2.0);
                    invalidate();
                }
            });
            spinAnim.start();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startAmbientTicker();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (pressAnim != null) {
                pressAnim.cancel();
                pressAnim = null;
            }
            if (modeAnim != null) {
                modeAnim.cancel();
                modeAnim = null;
            }
            if (spinAnim != null) {
                spinAnim.cancel();
                spinAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                animatePress(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                animatePress(false);
            }
            return super.onTouchEvent(event);
        }

        private void animatePress(boolean down) {
            if (pressedState == down) {
                return;
            }
            pressedState = down;
            if (pressAnim != null) {
                pressAnim.cancel();
            }
            pressAnim = ValueAnimator.ofFloat(pressScale, down ? 0.945f : 1.0f);
            pressAnim.setDuration(down ? 85L : 240L);
            pressAnim.setInterpolator(down ? new DecelerateInterpolator(1.6f) : new OvershootInterpolator(1.5f));
            pressAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    pressScale = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            pressAnim.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rebuildModeShaders(w, h);
        }

        private void rebuildModeShaders(int w, int h) {
            if (w <= 0 || h <= 0) {
                return;
            }
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float minDim = Math.min(w, h);
            float capR = minDim * 0.31f;

            int capTop = blendColor(0xFF1A1E28, 0xFF18243A, activeMix);
            int capBot = blendColor(0xFF10131A, 0xFF0D1424, activeMix);
            capPaint.setShader(new LinearGradient(
                    cx, cy - capR, cx, cy + capR,
                    capTop, capBot, Shader.TileMode.CLAMP
            ));
            capRimPaint.setColor(blendColor(0x38F5A524, 0x7067E8F9, activeMix));
            trackRingPaint.setColor(blendColor(0x22F5A524, 0x265B95FF, activeMix));
            starPaint.setColor(blendColor(0xFF98A2B3, 0xFFFFFFFF, activeMix));
            dotPaint.setColor(blendColor(COL_LED_AMBER, COL_CYAN_ICE, activeMix));

            activeArcShader = new SweepGradient(
                    cx, cy,
                    new int[]{0x003B82F6, 0x803B82F6, 0xFF67E8F9, 0xFFFFFFFF},
                    new float[]{0f, 0.55f, 0.88f, 1.0f}
            );
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float minDim = Math.min(w, h);

            // 1. Multi-layer volumetric ambient breathing aura (4s breath cycle)
            float breath = 0.5f + 0.5f * (float) Math.sin(breathPhase);
            float auraR = minDim * (0.46f + 0.04f * breath * activeMix);
            int coreAura = blendColor(0x16F5A524, applyAlpha(0x4E3B82F6, 0.72f + 0.28f * breath), activeMix);
            int midAura = blendColor(0x06FFFFFF, applyAlpha(0x2067E8F9, 0.7f + 0.3f * breath), activeMix);
            auraPaint.setShader(new RadialGradient(
                    cx, cy, auraR,
                    new int[]{coreAura, midAura, 0x00080A0F},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawCircle(cx, cy, auraR, auraPaint);

            // 2. Calibrated precision horological tick ring (60 ticks, every 5th accented)
            float outerTickR = minDim * 0.445f;
            for (int i = 0; i < 60; i++) {
                boolean major = (i % 5 == 0);
                double rad = Math.toRadians(i * 6.0 - 90.0);
                float cos = (float) Math.cos(rad);
                float sin = (float) Math.sin(rad);
                float len = major ? 5.2f * dp : 2.6f * dp;
                tickPaint.setStrokeWidth((major ? 1.25f : 0.75f) * dp);
                int tickCol = major
                        ? blendColor(0x36FFFFFF, 0x70A5C8FF, activeMix)
                        : blendColor(0x16FFFFFF, 0x2667E8F9, activeMix);
                tickPaint.setColor(tickCol);
                canvas.drawLine(
                        cx + cos * (outerTickR - len),
                        cy + sin * (outerTickR - len),
                        cx + cos * outerTickR,
                        cy + sin * outerTickR,
                        tickPaint
                );
            }

            // 3. Sub-bezel precision track ring + rotating luminous orbital activity arc
            float arcR = minDim * 0.375f;
            canvas.drawCircle(cx, cy, arcR, trackRingPaint);
            if (activeMix > 0.02f && activeArcShader != null) {
                arcBounds.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);
                sweepMatrix.setRotate(spinAngleDeg, cx, cy);
                activeArcShader.setLocalMatrix(sweepMatrix);
                arcPaint.setShader(activeArcShader);
                arcPaint.setAlpha((int) (255f * activeMix));
                float sweepAngle = 148f * activeMix;
                canvas.drawArc(arcBounds, spinAngleDeg, sweepAngle, false, arcPaint);

                // Leading luminous photon core
                double leadRad = Math.toRadians(spinAngleDeg + sweepAngle);
                float lx = cx + (float) Math.cos(leadRad) * arcR;
                float ly = cy + (float) Math.sin(leadRad) * arcR;
                dotPaint.setColor(0xFFFFFFFF);
                dotPaint.setAlpha((int) (245f * activeMix));
                canvas.drawCircle(lx, ly, 2.3f * dp, dotPaint);
            }

            // 4. Tactile optical-titanium actuator cap with spring press physics
            canvas.save();
            canvas.scale(pressScale, pressScale, cx, cy);

            float capR = minDim * 0.31f;
            canvas.drawCircle(cx, cy, capR, capPaint);
            canvas.drawCircle(cx, cy, capR, capRimPaint);
            canvas.drawCircle(cx, cy, capR - 6f * dp, innerRingPaint);

            // 5. Crisp 4-point sculpted Gemini core emblem
            float s = capR * 0.45f;
            float c = s * 0.16f;
            starPath.reset();
            starPath.moveTo(cx, cy - s);
            starPath.cubicTo(cx + c, cy - c, cx + c, cy - c, cx + s, cy);
            starPath.cubicTo(cx + c, cy + c, cx + c, cy + c, cx, cy + s);
            starPath.cubicTo(cx - c, cy + c, cx - c, cy + c, cx - s, cy);
            starPath.cubicTo(cx - c, cy - c, cx - c, cy - c, cx, cy - s);
            starPath.close();
            canvas.drawPath(starPath, starPaint);

            dotPaint.setAlpha(255);
            dotPaint.setColor(blendColor(COL_LED_AMBER, COL_CYAN_ICE, activeMix));
            canvas.drawCircle(cx, cy - capR + 3.5f * dp, 2.0f * dp, dotPaint);

            canvas.restore();
        }
    }

    /**
     * Porsche Taycan / Lucid Air Telemetry Power Arc Gauge:
     * - Dynamic sweep color by power tier (ice blue -> rich sapphire -> platinum-cyan surge).
     * - Animated micro-particles orbiting along the power arc scaled by wattage.
     * - Smooth interpolated digital JetBrains Mono readout at the center.
     */
    public static final class PrecisionPowerArcView extends View {
        private final float dp;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcRect = new RectF();

        private float targetWatts = 0f;
        private float displayWatts = 0f;
        private boolean isCharging = false;
        private boolean isUsbSource = false;
        private String metricsSubtext = "Опрос контроллера...";
        private ValueAnimator numberAnim;
        private ValueAnimator flowAnim;
        private float particlePhase = 0f;
        private long lastFlowMs = 0L;

        public PrecisionPowerArcView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;

            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            trackPaint.setStrokeWidth(7.5f * dp);
            trackPaint.setColor(0xFF1A202D);

            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeCap(Paint.Cap.ROUND);
            glowPaint.setStrokeWidth(15f * dp);

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStrokeWidth(7.5f * dp);

            particlePaint.setStyle(Paint.Style.FILL);

            valuePaint.setTypeface(AppTypography.monoSemiBold(context));
            valuePaint.setTextSize(25f * context.getResources().getDisplayMetrics().scaledDensity);
            valuePaint.setTextAlign(Paint.Align.CENTER);
            valuePaint.setFontFeatureSettings("tnum");

            unitPaint.setTypeface(AppTypography.medium(context));
            unitPaint.setTextSize(11f * context.getResources().getDisplayMetrics().scaledDensity);
            unitPaint.setTextAlign(Paint.Align.CENTER);
            unitPaint.setColor(COL_SECONDARY);

            subPaint.setTypeface(AppTypography.monoMedium(context));
            subPaint.setTextSize(11.5f * context.getResources().getDisplayMetrics().scaledDensity);
            subPaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setColor(COL_PLATINUM);
            subPaint.setFontFeatureSettings("tnum");

            startParticleFlow();
        }

        public void setPowerTelemetry(float watts, boolean charging, boolean usbSource, String metricsLine) {
            float cleanW = Math.max(0f, watts);
            this.isCharging = charging;
            this.isUsbSource = usbSource;
            this.metricsSubtext = metricsLine != null ? metricsLine : "";

            if (Math.abs(cleanW - targetWatts) > 0.05f) {
                targetWatts = cleanW;
                if (numberAnim != null) {
                    numberAnim.cancel();
                }
                numberAnim = ValueAnimator.ofFloat(displayWatts, targetWatts);
                numberAnim.setDuration(480L);
                numberAnim.setInterpolator(new DecelerateInterpolator(1.8f));
                numberAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(ValueAnimator animation) {
                        displayWatts = (Float) animation.getAnimatedValue();
                        invalidate();
                    }
                });
                numberAnim.start();
            } else {
                invalidate();
            }
        }

        private void startParticleFlow() {
            if (flowAnim != null) {
                return;
            }
            lastFlowMs = SystemClock.uptimeMillis();
            flowAnim = ValueAnimator.ofFloat(0f, 1f);
            flowAnim.setDuration(1000L);
            flowAnim.setRepeatCount(ValueAnimator.INFINITE);
            flowAnim.setInterpolator(new LinearInterpolator());
            flowAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFlowMs) / 1000f));
                    lastFlowMs = now;
                    float speedMult = isCharging ? (0.35f + Math.min(2.2f, displayWatts / 30f)) : 0.2f;
                    particlePhase = (particlePhase + dt * speedMult) % 1.0f;
                    invalidate();
                }
            });
            flowAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (numberAnim != null) {
                numberAnim.cancel();
                numberAnim = null;
            }
            if (flowAnim != null) {
                flowAnim.cancel();
                flowAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = (int) (132f * dp + 0.5f);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float cx = w * 0.5f;
            float r = Math.min(w * 0.36f, h * 0.52f);
            float cy = r + 14f * dp;
            arcRect.set(cx - r, cy - r, cx + r, cy + r);

            float startAngle = 155f;
            float fullSweep = 230f;
            canvas.drawArc(arcRect, startAngle, fullSweep, false, trackPaint);

            // Scale max gauge ceiling smoothly (45W baseline or 100W/120W hypercharge)
            float maxScaleW = displayWatts > 50f ? 120f : (displayWatts > 22f ? 55f : 25f);
            float frac = Math.max(0.03f, Math.min(1.0f, displayWatts / maxScaleW));
            float activeSweep = fullSweep * frac;

            // Color tier gradient: <15W ice blue | 15..45W rich sapphire | >45W platinum cyan surge
            int cStart;
            int cEnd;
            if (!isCharging && !isUsbSource) {
                cStart = 0xFF64748B;
                cEnd = 0xFF94A3B8;
            } else if (displayWatts >= 45f) {
                cStart = 0xFF2563EB;
                cEnd = 0xFF67E8F9;
            } else if (displayWatts >= 15f) {
                cStart = 0xFF3B82F6;
                cEnd = 0xFF38BDF8;
            } else {
                cStart = 0xFF5B95FF;
                cEnd = 0xFF93C5FD;
            }

            arcPaint.setShader(new LinearGradient(
                    arcRect.left, cy, arcRect.right, cy,
                    cStart, cEnd, Shader.TileMode.CLAMP
            ));
            glowPaint.setShader(new LinearGradient(
                    arcRect.left, cy, arcRect.right, cy,
                    applyAlpha(cStart, 0.25f), applyAlpha(cEnd, 0.30f), Shader.TileMode.CLAMP
            ));

            if (displayWatts > 0.05f) {
                canvas.drawArc(arcRect, startAngle, activeSweep, false, glowPaint);
                canvas.drawArc(arcRect, startAngle, activeSweep, false, arcPaint);

                // Animated energy flow particles along active power arc
                if (isCharging || isUsbSource) {
                    for (int p = 0; p < 3; p++) {
                        float t = (particlePhase + p / 3.0f) % 1.0f;
                        double angleRad = Math.toRadians(startAngle + activeSweep * t);
                        float px = cx + (float) Math.cos(angleRad) * r;
                        float py = cy + (float) Math.sin(angleRad) * r;
                        float alpha = (float) Math.sin(t * Math.PI);
                        particlePaint.setColor(0xFFFFFFFF);
                        particlePaint.setAlpha((int) (235f * alpha));
                        canvas.drawCircle(px, py, (2.2f + 1.0f * alpha) * dp, particlePaint);
                    }
                }
            }

            // Center JetBrains Mono readout
            String sign = (isUsbSource || isCharging) ? "+" : "-";
            String wText = L10n.tr(String.format(java.util.Locale.US, "%s%.1f Вт",
                    displayWatts > 0.04f ? sign : "", displayWatts));
            valuePaint.setColor(displayWatts > 0.04f
                    ? (isCharging || isUsbSource ? COL_INK : COL_PLATINUM)
                    : COL_TERTIARY);
            canvas.drawText(wText, cx, cy + 4f * dp, valuePaint);

            String unitLbl = L10n.tr(isUsbSource ? "Вход USB-C" : (isCharging ? "Клеммы АКБ" : "Разряд батареи"));
            canvas.drawText(unitLbl, cx, cy + 20f * dp, unitPaint);

            // Live V · A metrics tucked cleanly beneath the arc opening
            canvas.drawText(L10n.tr(metricsSubtext), cx, h - 8f * dp, subPaint);
        }
    }

    /**
     * Floating Optical Glass Dock (4 tabs):
     * - Floating smoked glass capsule with top gyro specular chamfer, micro-grain, soft floor elevation.
     * - Liquid Pill Indicator sliding with Overshoot spring physics + synchronized tab icon hop.
     */
    public static final class SegmentedDockView extends View {
        public interface OnTabSelectedListener {
            void onTabSelected(int index);
        }

        private final float dp;
        private final String[] labels;
        private final int[] icons = new int[]{ICON_TAB_COCKPIT, ICON_TAB_GESTURES, ICON_LAB_FLASK, ICON_TAB_SYSTEM};

        private final Paint shellFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shellSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shellGrain = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shellRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF shellRect = new RectF();
        private final RectF pillRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final Path tmpPath = new Path();

        private int selectedIndex = 0;
        private float indicatorPos = 0f;
        private float hopProgress = 0f;
        private ValueAnimator slideAnim;
        private ValueAnimator hopAnim;
        private OnTabSelectedListener listener;
        private final boolean[] tabBadges = new boolean[4];
        private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint badgeRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public SegmentedDockView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.labels = isModernShellActive()
                    ? new String[]{"Главная", "Жесты", "Ещё", "Система"}
                    : new String[]{"Пульт", "Жесты", "Лаб", "Система"};

            shellFill.setStyle(Paint.Style.FILL);
            shellSheen.setStyle(Paint.Style.FILL);
            shellGrain.setShader(CinematicVideoBgView.getSharedOpticalGrainShader());
            shellGrain.setFilterBitmap(false);

            shellRim.setStyle(Paint.Style.STROKE);
            shellRim.setStrokeWidth(isModernShellActive() ? Math.max(1f, 0.75f * dp) : 0.95f * dp);

            pillFill.setStyle(Paint.Style.FILL);
            pillRim.setStyle(Paint.Style.STROKE);
            pillRim.setStrokeWidth(isModernShellActive() ? Math.max(0.8f, 0.65f * dp) : 0.85f * dp);

            iconGlow.setStyle(Paint.Style.FILL);

            textPaint.setTypeface(AppTypography.medium(context));
            textPaint.setTextSize(10.5f * context.getResources().getDisplayMetrics().scaledDensity);
            textPaint.setTextAlign(Paint.Align.CENTER);

            iconStroke.setStyle(Paint.Style.STROKE);
            iconStroke.setStrokeWidth(1.55f * dp);
            iconStroke.setStrokeCap(Paint.Cap.ROUND);
            iconStroke.setStrokeJoin(Paint.Join.ROUND);

            iconFill.setStyle(Paint.Style.FILL);

            setElevation(isModernShellActive() ? 8f * dp : 14f * dp);
            setClickable(true);
            TiltLightController.registerView(this);
        }

        public void setOnTabSelectedListener(OnTabSelectedListener l) {
            this.listener = l;
        }

        public void setTabBadge(int tabIndex, boolean visible) {
            if (tabIndex < 0 || tabIndex >= tabBadges.length) {
                return;
            }
            if (tabBadges[tabIndex] != visible) {
                tabBadges[tabIndex] = visible;
                invalidate();
            }
        }

        public void selectTab(int index, boolean animate) {
            int maxIdx = labels.length - 1;
            if (index < 0 || index > maxIdx || index == selectedIndex) {
                return;
            }
            selectedIndex = index;
            if (slideAnim != null) {
                slideAnim.cancel();
            }
            if (hopAnim != null) {
                hopAnim.cancel();
            }
            if (!animate) {
                indicatorPos = index;
                hopProgress = 0f;
                invalidate();
                return;
            }
            slideAnim = ValueAnimator.ofFloat(indicatorPos, (float) index);
            slideAnim.setDuration(290L);
            slideAnim.setInterpolator(new OvershootInterpolator(1.25f));
            slideAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    indicatorPos = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            slideAnim.start();

            hopAnim = ValueAnimator.ofFloat(0f, 1f);
            hopAnim.setDuration(300L);
            hopAnim.setInterpolator(new DecelerateInterpolator(1.5f));
            hopAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    hopProgress = (Float) animation.getAnimatedValue();
                    if (hopProgress >= 0.99f) {
                        hopProgress = 0f;
                    }
                    invalidate();
                }
            });
            hopAnim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float w = getWidth();
                int count = labels.length;
                if (w > 0 && count > 0) {
                    int idx = Math.min(count - 1, Math.max(0, (int) (event.getX() / (w / (float) count))));
                    if (idx != selectedIndex) {
                        HapticEngine.playDockTick(getContext(), this);
                        selectTab(idx, true);
                        if (listener != null) {
                            listener.onTabSelected(idx);
                        }
                    }
                }
                return true;
            }
            return true;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = (int) ((isModernShellActive() ? 58f : 60f) * dp + 0.5f);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) {
                return;
            }
            shellFill.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    COL_DOCK_TOP, COL_DOCK_BOT, Shader.TileMode.CLAMP
            ));
            shellSheen.setShader(new LinearGradient(
                    0f, 0f, 0f, h * 0.42f,
                    isModernShellActive() ? 0x0CFFFFFF : 0x1AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
            ));
            pillFill.setShader(new LinearGradient(
                    0f, 4f * dp, 0f, h - 4f * dp,
                    COL_DOCK_PILL_TOP, COL_DOCK_PILL_BOT, Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            int count = labels.length;
            if (w <= 0 || h <= 0 || count == 0) {
                return;
            }
            float r = h * 0.5f;
            float inset = 0.5f * dp;
            shellRect.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(shellRect, r, r, shellFill);
            canvas.drawRoundRect(shellRect, r, r, shellSheen);
            canvas.drawRoundRect(shellRect, r, r, shellGrain);

            // Hairline directional specular rim along dock edge
            float tiltX = TiltLightController.getTiltX();
            float tiltY = TiltLightController.getTiltY();
            float angleRad = (float) Math.atan2(tiltY - 0.5f, tiltX + 0.1f);
            float dx = (float) Math.cos(angleRad) * w * 0.5f;
            float dy = (float) Math.sin(angleRad) * h * 0.5f;
            shellRim.setShader(new LinearGradient(
                    w * 0.5f + dx, h * 0.5f + dy,
                    w * 0.5f - dx, h * 0.5f - dy,
                    isModernShellActive()
                            ? new int[]{0x2EFFFFFF, 0x0EFFFFFF, 0x04FFFFFF}
                            : new int[]{0x70DCEBFF, 0x285B95FF, 0x10FFFFFF},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(shellRect, r, r, shellRim);

            // Weightless Soft Frosted Active Pill (ZERO harsh white border oval in Modern mode!)
            float pad = 4.5f * dp;
            float segW = (w - pad * 2f) / (float) count;
            float pillLeft = pad + segW * indicatorPos;
            pillRect.set(pillLeft, pad, pillLeft + segW, h - pad);
            float pillR = pillRect.height() * 0.5f;

            boolean modern = isModernShellActive();
            if (modern) {
                int skinTint = isColorOsSkinActive() ? 0x002DD4BF : 0x007B9CFF;
                pillFill.setShader(new LinearGradient(
                        pillRect.left, pillRect.top, pillRect.left, pillRect.bottom,
                        0x1CFFFFFF, (0x14 << 24) | skinTint, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(pillRect, pillR, pillR, pillFill);
                // Barely perceptible 0.65dp top-edge glass whisper (no harsh white oval)
                pillRim.setShader(new LinearGradient(
                        pillRect.left, pillRect.top, pillRect.left, pillRect.bottom,
                        0x18FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(pillRect, pillR, pillR, pillRim);
            } else {
                pillRim.setShader(new LinearGradient(
                        pillRect.left, pillRect.top, pillRect.left, pillRect.bottom,
                        0x4E8AB4F8, 0x14FFFFFF, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(pillRect, pillR, pillR, pillFill);
                canvas.drawRoundRect(pillRect, pillR, pillR, pillRim);
            }

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textBaselineOffset = -(fm.ascent + fm.descent) * 0.5f;

            for (int i = 0; i < count; i++) {
                float segCenter = pad + segW * (i + 0.5f);
                float dist = Math.min(1f, Math.abs(indicatorPos - i));
                boolean active = dist < 0.45f;
                int fg = active ? 0xFFFFFFFF : (modern ? 0x85FFFFFF : 0xFF8B95AA);
                int iconCol = active ? 0xFFFFFFFF : (modern ? 0x85FFFFFF : 0xFF8B95AA);

                textPaint.setColor(fg);
                iconStroke.setColor(iconCol);
                iconFill.setColor(iconCol);

                float hopWave = (i == selectedIndex && hopProgress > 0f)
                        ? (float) Math.sin(hopProgress * Math.PI)
                        : 0f;
                float iconCy = h * 0.36f - 2.0f * dp * hopWave;
                float iconScale = 6.7f * dp * (1f + 0.12f * hopWave);
                float textCy = h * 0.74f;

                if (active) {
                    if (modern) {
                        int tabTint = isColorOsSkinActive() ? 0xFF2DD4BF : 0xFF7B9CFF;
                        int glowInner = (0x36 << 24) | (tabTint & 0x00FFFFFF);
                        int glowMid = (0x12 << 24) | (tabTint & 0x00FFFFFF);
                        iconGlow.setShader(new RadialGradient(
                                segCenter, iconCy, 14f * dp,
                                new int[]{glowInner, glowMid, 0x00000000},
                                new float[]{0f, 0.55f, 1f},
                                Shader.TileMode.CLAMP
                        ));
                        canvas.drawCircle(segCenter, iconCy, 14f * dp, iconGlow);
                    } else {
                        iconGlow.setShader(new RadialGradient(
                                segCenter, iconCy, 14f * dp,
                                new int[]{0x4267E8F9, 0x163B82F6, 0x00000000},
                                new float[]{0f, 0.55f, 1f},
                                Shader.TileMode.CLAMP
                        ));
                        canvas.drawCircle(segCenter, iconCy, 14f * dp, iconGlow);
                    }
                }

                drawVectorGlyph(
                        canvas,
                        icons[i],
                        segCenter,
                        iconCy,
                        iconScale,
                        iconStroke,
                        iconFill,
                        tmpRect,
                        tmpPath
                );
                if (i < tabBadges.length && tabBadges[i]) {
                    float bx = segCenter + 9.5f * dp;
                    float by = iconCy - 6.0f * dp;
                    badgeRingPaint.setStyle(Paint.Style.FILL);
                    badgeRingPaint.setColor(0xE80A0D14);
                    canvas.drawCircle(bx, by, 4.3f * dp, badgeRingPaint);
                    badgePaint.setStyle(Paint.Style.FILL);
                    badgePaint.setColor(modern ? (isColorOsSkinActive() ? 0xFF34D399 : 0xFF60A5FA) : COL_GOLD);
                    canvas.drawCircle(bx, by, 2.8f * dp, badgePaint);
                }
                canvas.drawText(L10n.tr(labels[i]), segCenter, textCy + textBaselineOffset, textPaint);
            }
        }

        private int getTabChromaticAccent(int idx) {
            if (idx == 1) return 0xFF4F8BFF;
            if (idx == 2) return 0xFFA855F7;
            if (idx == 3) return 0xFF10B981;
            return isColorOsSkinActive() ? 0xFF2DD4BF : 0xFF7B8BFF;
        }
    }

    /**
     * Borderless precision vector glyph on a whisper-soft circular tint with gentle pinpoint aura.
     */
    public static final class MonochromeIconWell extends View {
        private final float dp;
        private final int sizePx;
        private int iconType;
        private boolean accentTint;
        private final Paint wellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();

        public MonochromeIconWell(Context context, int iconType, int sizeDp, boolean accentTint) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);
            this.iconType = iconType;
            this.accentTint = accentTint;

            wellPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.55f * dp);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            dotPaint.setStyle(Paint.Style.FILL);
            applyColors();
        }

        public void setIconState(int iconType, boolean accentTint) {
            this.iconType = iconType;
            this.accentTint = accentTint;
            applyColors();
            invalidate();
        }

        private void applyColors() {
            strokePaint.setColor(accentTint ? COL_CYAN_ICE : 0xFFE2E8F4);
            dotPaint.setColor(accentTint ? COL_CYAN_ICE : 0xFFE2E8F4);
            updateShader(getWidth(), getHeight());
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateShader(w, h);
        }

        private void updateShader(int w, int h) {
            if (w <= 0 || h <= 0) {
                return;
            }
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.5f;
            wellPaint.setShader(new RadialGradient(
                    cx, cy, r,
                    accentTint
                            ? new int[]{0x383B82F6, 0x1A67E8F9, 0x06000000}
                            : new int[]{0x1CFFFFFF, 0x0BFFFFFF, 0x00000000},
                    new float[]{0f, 0.58f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) * 0.5f;
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, wellPaint);

            drawVectorGlyph(canvas, iconType, w * 0.5f, h * 0.5f, w * 0.24f, strokePaint, dotPaint, rect, path);
        }
    }

    /**
     * Optical Glass Capsule CTA with inline vector glyph + localized pinpoint glow behind glyph (zero square box inside button).
     */
    public static final class OpticalCtaButton extends View {
        private final float dp;
        private final String label;
        private final int iconType;
        private final boolean primary;
        private final ShimmerCtaDrawable bgDrawable;
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphAuraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmpRect = new RectF();
        private final Path tmpPath = new Path();

        public OpticalCtaButton(Context context, String label, int iconType, boolean primary) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.label = label;
            this.iconType = iconType;
            this.primary = primary;
            this.bgDrawable = new ShimmerCtaDrawable(dp, primary, primary);
            setBackground(bgDrawable);

            textPaint.setTypeface(AppTypography.semiBold(context));
            textPaint.setTextSize(13.2f * context.getResources().getDisplayMetrics().scaledDensity);
            textPaint.setColor(primary ? COL_CTA_INK : COL_INK);

            iconStroke.setStyle(Paint.Style.STROKE);
            iconStroke.setStrokeWidth(1.6f * dp);
            iconStroke.setStrokeCap(Paint.Cap.ROUND);
            iconStroke.setStrokeJoin(Paint.Join.ROUND);
            iconStroke.setColor(primary ? 0xFF1D4ED8 : COL_CYAN_ICE);

            iconFill.setStyle(Paint.Style.FILL);
            iconFill.setColor(primary ? 0xFF1D4ED8 : COL_CYAN_ICE);

            glyphAuraPaint.setStyle(Paint.Style.FILL);
            setClickable(true);
            setFocusable(true);
            setContentDescription(label);
            attachPressPhysics(this, 0.96f);
            TiltLightController.registerView(this);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int minH = (int) (46f * dp + 0.5f);
            setMeasuredDimension(w, minH);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float padX = 10f * dp;
            float iconR = 7.5f * dp;
            float gap = 7f * dp;

            // Measure single-line text and scale down gracefully at large font_scale if needed
            float maxTextW = Math.max(20f, w - padX * 2f - iconR * 2f - gap);
            float origSize = textPaint.getTextSize();
            String drawTxt = L10n.tr(label);
            float tw = textPaint.measureText(drawTxt);
            if (tw > maxTextW) {
                float factor = Math.max(0.82f, maxTextW / tw);
                textPaint.setTextSize(origSize * factor);
                tw = textPaint.measureText(drawTxt);
            }

            float totalContentW = iconR * 2f + gap + tw;
            float startX = (w - totalContentW) * 0.5f;
            float cy = h * 0.5f;
            float iconCx = startX + iconR;

            // Localized glow right behind glyph
            glyphAuraPaint.setShader(new RadialGradient(
                    iconCx, cy, 14f * dp,
                    primary
                            ? new int[]{0x283B82F6, 0x00000000}
                            : new int[]{0x4267E8F9, 0x163B82F6, 0x00000000},
                    primary ? new float[]{0f, 1f} : new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawCircle(iconCx, cy, 14f * dp, glyphAuraPaint);

            drawVectorGlyph(canvas, iconType, iconCx, cy, iconR * 0.9f, iconStroke, iconFill, tmpRect, tmpPath);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textY = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(drawTxt, startX + iconR * 2f + gap, textY, textPaint);
            textPaint.setTextSize(origSize);
        }
    }

    /**
     * Precision dark-mode pill switch:
     * OFF = matte graphite track with brushed titanium thumb.
     * ON  = sapphire-cobalt gradient track with ceramic white thumb.
     */
    public static final class PrecisionSwitchView extends View {
        public interface OnToggleListener {
            void onToggle(boolean checked);
        }

        private final float dp;
        private final Paint offPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint onPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private boolean checked;
        private float progress;
        private ValueAnimator anim;
        private OnToggleListener listener;

        public PrecisionSwitchView(Context context, boolean initialChecked) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.checked = initialChecked;
            this.progress = initialChecked ? 1f : 0f;

            offPaint.setStyle(Paint.Style.FILL);
            offPaint.setColor(isModernShellActive() ? 0x52FFFFFF : 0xFF212633);

            onPaint.setStyle(Paint.Style.FILL);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(0.85f * dp);

            thumbPaint.setStyle(Paint.Style.FILL);

            setClickable(true);
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    setChecked(!checked, true);
                    if (listener != null) {
                        listener.onToggle(checked);
                    }
                }
            });
        }

        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(checked);
        }

        public void setOnToggleListener(OnToggleListener l) {
            this.listener = l;
        }

        public boolean isChecked() {
            return checked;
        }

        public void setChecked(boolean value, boolean animate) {
            if (this.checked == value && animate) {
                return;
            }
            this.checked = value;
            if (anim != null) {
                anim.cancel();
            }
            if (!animate) {
                progress = value ? 1f : 0f;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(progress, value ? 1f : 0f);
            anim.setDuration(200L);
            anim.setInterpolator(new DecelerateInterpolator(1.7f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    progress = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                onPaint.setShader(new LinearGradient(
                        0f, 0f, w, h,
                        COL_SWITCH_START, COL_SWITCH_END, Shader.TileMode.CLAMP
                ));
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension((int) (46f * dp + 0.5f), (int) (26f * dp + 0.5f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = h * 0.5f;
            float inset = 0.6f * dp;
            rect.set(inset, inset, w - inset, h - inset);

            canvas.drawRoundRect(rect, r, r, offPaint);
            if (progress > 0.01f) {
                onPaint.setAlpha((int) (255f * progress));
                canvas.drawRoundRect(rect, r, r, onPaint);
            }

            rimPaint.setColor(progress > 0.5f ? 0x4893C5FD : 0x20FFFFFF);
            canvas.drawRoundRect(rect, r, r, rimPaint);

            float pad = 3.0f * dp;
            float thumbR = (h - pad * 2f) * 0.5f;
            float startX = pad + thumbR;
            float endX = w - pad - thumbR;
            float cx = startX + (endX - startX) * progress;
            float cy = h * 0.5f;

            thumbPaint.setColor(progress > 0.5f ? COL_INK : 0xFFB0B8C9);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }
    }

    public static final class SegmentedChoiceView extends View {
        public interface OnChoiceSelectedListener {
            void onChoiceSelected(int index);
        }

        private final float dp;
        private final float baseTextSize;
        private final float minTextSize;
        private final String[] labels;
        private final Paint trackFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activeRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF pillRect = new RectF();

        private int selectedIndex;
        private float indicatorPos;
        private ValueAnimator anim;
        private OnChoiceSelectedListener listener;

        public SegmentedChoiceView(Context context, String[] labels, int initialIndex) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.labels = labels;
            this.selectedIndex = (initialIndex < 0 || initialIndex >= labels.length) ? -1 : initialIndex;
            this.indicatorPos = this.selectedIndex;

            trackFill.setStyle(Paint.Style.FILL);
            trackFill.setColor(isModernShellActive() ? 0x8A0A0D15 : 0xA80A0D14);

            trackRim.setStyle(Paint.Style.STROKE);
            trackRim.setStrokeWidth(isModernShellActive() ? Math.max(1f, 0.75f * dp) : 0.85f * dp);
            trackRim.setColor(isModernShellActive() ? 0x1AFFFFFF : 0x1EFFFFFF);

            activeFill.setStyle(Paint.Style.FILL);
            activeFill.setColor(isModernShellActive()
                    ? (isColorOsSkinActive() ? 0xB8122E38 : 0xB81F2640)
                    : 0xFF1F2739);

            activeRim.setStyle(Paint.Style.STROKE);
            activeRim.setStrokeWidth(isModernShellActive() ? Math.max(1f, 0.75f * dp) : 0.85f * dp);
            activeRim.setColor(isModernShellActive() ? 0x2CFFFFFF : 0x408AB4F8);

            textPaint.setTypeface(AppTypography.semiBold(context));
            float scaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
            this.baseTextSize = 11.8f * scaledDensity;
            this.minTextSize = 8.5f * scaledDensity;
            textPaint.setTextSize(baseTextSize);
            textPaint.setTextAlign(Paint.Align.CENTER);
            setClickable(true);
        }

        public void setOnChoiceSelectedListener(OnChoiceSelectedListener l) {
            this.listener = l;
        }

        public int getSelectedIndex() {
            return selectedIndex;
        }

        public void setSelectedIndex(int idx, boolean animate) {
            int clamped = (idx < 0 || idx >= labels.length) ? -1 : idx;
            if (clamped == selectedIndex && animate) {
                return;
            }
            boolean jump = !animate || clamped < 0 || indicatorPos < -0.5f;
            selectedIndex = clamped;
            if (anim != null) {
                anim.cancel();
            }
            if (jump) {
                indicatorPos = clamped;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(indicatorPos, (float) clamped);
            anim.setDuration(240L);
            anim.setInterpolator(new OvershootInterpolator(1.1f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    indicatorPos = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = (int) (38f * dp + 0.5f);
            setMeasuredDimension(w, h);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float w = getWidth();
                if (w > 0 && labels.length > 0) {
                    int idx = Math.max(0, Math.min(labels.length - 1, (int) (event.getX() / (w / labels.length))));
                    if (idx != selectedIndex) {
                        HapticEngine.playDockTick(getContext(), this);
                        setSelectedIndex(idx, true);
                        if (listener != null) {
                            listener.onChoiceSelected(idx);
                        }
                    }
                }
                return true;
            }
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0 || labels.length == 0) {
                return;
            }
            float r = 11f * dp;
            trackRect.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
            canvas.drawRoundRect(trackRect, r, r, trackFill);
            canvas.drawRoundRect(trackRect, r, r, trackRim);

            float pad = 3f * dp;
            float segW = (w - pad * 2f) / labels.length;
            if (indicatorPos >= -0.45f) {
                float pillLeft = pad + segW * indicatorPos;
                pillRect.set(pillLeft, pad, pillLeft + segW, h - pad);
                float pillR = 8.5f * dp;
                canvas.drawRoundRect(pillRect, pillR, pillR, activeFill);
                canvas.drawRoundRect(pillRect, pillR, pillR, activeRim);
            }

            boolean skipTr = L10n.isSkipped(this);
            float maxAllowedW = Math.max(24f * dp, segW - 6f * dp);
            float fitSize = baseTextSize;
            textPaint.setTextSize(fitSize);
            for (int i = 0; i < labels.length; i++) {
                String lbl = skipTr ? labels[i] : L10n.tr(labels[i]);
                float tw = textPaint.measureText(lbl);
                if (tw > maxAllowedW && tw > 0f) {
                    fitSize = Math.min(fitSize, baseTextSize * (maxAllowedW / tw));
                }
            }
            textPaint.setTextSize(Math.max(minTextSize, fitSize));

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baselineY = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            for (int i = 0; i < labels.length; i++) {
                boolean active = indicatorPos >= -0.45f && Math.abs(indicatorPos - i) < 0.45f;
                textPaint.setColor(active ? COL_INK : COL_SECONDARY);
                String lbl = skipTr ? labels[i] : L10n.tr(labels[i]);
                canvas.drawText(lbl, pad + segW * (i + 0.5f), baselineY, textPaint);
            }
        }
    }

    public static final class PrecisionSliderView extends View {
        public interface OnValueChangeListener {
            void onValueChanged(int value, boolean fromUser);
        }

        private final float dp;
        private final int minVal;
        private final int maxVal;
        private final int step;
        private int currentVal;
        private boolean dragging = false;
        private OnValueChangeListener listener;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clipPath = new Path();

        public PrecisionSliderView(Context context, int minVal, int maxVal, int step, int initialVal) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.minVal = minVal;
            this.maxVal = Math.max(minVal + 1, maxVal);
            this.step = Math.max(1, step);
            this.currentVal = snap(initialVal);

            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(isModernShellActive() ? 0x900B0E17 : 0xFF212633);

            trackRimPaint.setStyle(Paint.Style.STROKE);
            trackRimPaint.setStrokeWidth(Math.max(1f, 0.75f * dp));
            trackRimPaint.setColor(0x1CFFFFFF);

            activePaint.setStyle(Paint.Style.FILL);
            activePaint.setColor(COL_SAPPHIRE);

            thumbOuter.setStyle(Paint.Style.FILL);
            thumbOuter.setColor(COL_INK);

            thumbInner.setStyle(Paint.Style.FILL);
            thumbInner.setColor(COL_SAPPHIRE);
        }

        public void setOnValueChangeListener(OnValueChangeListener l) {
            this.listener = l;
        }

        public int getValue() {
            return currentVal;
        }

        public void setValue(int val) {
            int snapped = snap(val);
            if (snapped != currentVal) {
                currentVal = snapped;
                invalidate();
            }
        }

        private int snap(int raw) {
            int clamped = Math.max(minVal, Math.min(maxVal, raw));
            int offset = clamped - minVal;
            int snappedOffset = Math.round((float) offset / (float) step) * step;
            return Math.max(minVal, Math.min(maxVal, minVal + snappedOffset));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = (int) (32f * dp + 0.5f);
            setMeasuredDimension(w, h);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromTouchX(event.getX());
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && dragging) {
                updateFromTouchX(event.getX());
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        private void updateFromTouchX(float x) {
            float pad = isModernShellActive() ? 4f * dp : 11f * dp;
            float usable = Math.max(1f, getWidth() - pad * 2f);
            float frac = Math.max(0f, Math.min(1f, (x - pad) / usable));
            int next = snap(Math.round(minVal + frac * (maxVal - minVal)));
            if (next != currentVal) {
                currentVal = next;
                HapticEngine.playDockTick(getContext(), this);
                invalidate();
                if (listener != null) {
                    listener.onValueChanged(currentVal, true);
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float frac = (float) (currentVal - minVal) / (float) (maxVal - minVal);
            if (isModernShellActive()) {
                // Luxury iOS / OriginOS 26dp Capsule Pill Slider (no clunky white circle thumb)
                float pillH = Math.min(h - 2f * dp, 26f * dp);
                float top = (h - pillH) * 0.5f;
                float bot = top + pillH;
                float r = pillH * 0.5f;
                float inset = 0.5f * dp;
                rect.set(inset, top, w - inset, bot);
                canvas.drawRoundRect(rect, r, r, trackPaint);

                float fillW = Math.max(pillH, (w - inset * 2f) * frac);
                int c0 = isColorOsSkinActive() ? 0xCC0E8C7A : 0xCC3E59C9;
                int c1 = isColorOsSkinActive() ? 0xE62DD4BF : 0xE67B9CFF;
                activePaint.setShader(new LinearGradient(inset, top, inset + fillW, top, c0, c1, Shader.TileMode.CLAMP));

                canvas.save();
                clipPath.reset();
                clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
                canvas.clipPath(clipPath);
                canvas.drawRect(inset, top, inset + fillW, bot, activePaint);
                // Refined vertical specular indicator notch near active edge
                float barX = Math.max(inset + r * 0.55f, inset + fillW - 7.5f * dp);
                float barW = dragging ? 2.6f * dp : 2.0f * dp;
                float barH = pillH * 0.44f;
                float barTop = (top + bot - barH) * 0.5f;
                thumbOuter.setColor(0xD8FFFFFF);
                canvas.drawRoundRect(barX - barW * 0.5f, barTop, barX + barW * 0.5f, barTop + barH, barW, barW, thumbOuter);
                canvas.restore();

                canvas.drawRoundRect(rect, r, r, trackRimPaint);
                return;
            }

            float pad = 11f * dp;
            float cy = h * 0.5f;
            float trackH = 4f * dp;
            float left = pad;
            float right = w - pad;
            float thumbX = left + (right - left) * frac;

            rect.set(left, cy - trackH * 0.5f, right, cy + trackH * 0.5f);
            canvas.drawRoundRect(rect, trackH, trackH, trackPaint);

            activePaint.setShader(null);
            rect.set(left, cy - trackH * 0.5f, Math.max(left + trackH, thumbX), cy + trackH * 0.5f);
            canvas.drawRoundRect(rect, trackH, trackH, activePaint);

            float outerR = dragging ? 9.5f * dp : 8.0f * dp;
            float innerR = 3.2f * dp;
            thumbOuter.setColor(COL_INK);
            canvas.drawCircle(thumbX, cy, outerR, thumbOuter);
            canvas.drawCircle(thumbX, cy, innerR, thumbInner);
        }
    }

    public static void drawVectorGlyph(Canvas canvas, int iconType, float cx, float cy, float s,
                                       Paint strokePaint, Paint fillPaint, RectF rect, Path path) {
        switch (iconType) {
            case ICON_HOME_LOOP: {
                path.reset();
                path.moveTo(cx, cy);
                path.cubicTo(cx - .45f*s, cy - .77f*s, cx - s, cy - .55f*s, cx - s, cy);
                path.cubicTo(cx - s, cy + .55f*s, cx - .45f*s, cy + .77f*s, cx, cy);
                path.cubicTo(cx + .45f*s, cy - .77f*s, cx + s, cy - .55f*s, cx + s, cy);
                path.cubicTo(cx + s, cy + .55f*s, cx + .45f*s, cy + .77f*s, cx, cy);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_TAB_COCKPIT: {
                canvas.drawCircle(cx, cy, s * 0.92f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.28f, fillPaint);
                break;
            }
            case ICON_TAB_GESTURES: {
                rect.set(cx - s * 0.95f, cy - s * 0.52f, cx + s * 0.95f, cy + s * 0.52f);
                canvas.drawRoundRect(rect, s * 0.52f, s * 0.52f, strokePaint);
                canvas.drawCircle(cx + s * 0.40f, cy, s * 0.26f, fillPaint);
                break;
            }
            case ICON_TAB_SYSTEM: {
                canvas.drawLine(cx - s * 0.88f, cy - s * 0.5f, cx + s * 0.88f, cy - s * 0.5f, strokePaint);
                canvas.drawLine(cx - s * 0.88f, cy + s * 0.5f, cx + s * 0.88f, cy + s * 0.5f, strokePaint);
                canvas.drawCircle(cx - s * 0.28f, cy - s * 0.5f, s * 0.24f, fillPaint);
                canvas.drawCircle(cx + s * 0.28f, cy + s * 0.5f, s * 0.24f, fillPaint);
                break;
            }
            case ICON_SEARCH_LENS: {
                canvas.drawCircle(cx - s * 0.14f, cy - s * 0.14f, s * 0.74f, strokePaint);
                canvas.drawLine(cx + s * 0.38f, cy + s * 0.38f, cx + s * 0.94f, cy + s * 0.94f, strokePaint);
                break;
            }
            case ICON_CAMERA_APERTURE: {
                rect.set(cx - s * 0.94f, cy - s * 0.74f, cx + s * 0.94f, cy + s * 0.82f);
                canvas.drawRoundRect(rect, s * 0.26f, s * 0.26f, strokePaint);
                canvas.drawCircle(cx, cy + s * 0.04f, s * 0.36f, strokePaint);
                break;
            }
            case ICON_VOICE_WAVE: {
                canvas.drawLine(cx, cy - s * 0.9f, cx, cy + s * 0.9f, strokePaint);
                canvas.drawLine(cx - s * 0.52f, cy - s * 0.5f, cx - s * 0.52f, cy + s * 0.5f, strokePaint);
                canvas.drawLine(cx + s * 0.52f, cy - s * 0.5f, cx + s * 0.52f, cy + s * 0.5f, strokePaint);
                break;
            }
            case ICON_POWER: {
                rect.set(cx - s * 0.84f, cy - s * 0.76f, cx + s * 0.84f, cy + s * 0.92f);
                canvas.drawArc(rect, -52f, 284f, false, strokePaint);
                canvas.drawLine(cx, cy - s * 0.98f, cx, cy - s * 0.08f, strokePaint);
                break;
            }
            case ICON_HAPTIC: {
                canvas.drawCircle(cx, cy, s * 0.32f, strokePaint);
                rect.set(cx - s * 0.85f, cy - s * 0.75f, cx + s * 0.85f, cy + s * 0.75f);
                canvas.drawArc(rect, -42f, 84f, false, strokePaint);
                canvas.drawArc(rect, 138f, 84f, false, strokePaint);
                break;
            }
            case ICON_DOUBLE_PRESS: {
                rect.set(cx - s * 0.92f, cy - s * 0.62f, cx + s * 0.92f, cy + s * 0.62f);
                canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, strokePaint);
                canvas.drawLine(cx - s * 0.92f, cy - s * 0.14f, cx + s * 0.92f, cy - s * 0.14f, strokePaint);
                break;
            }
            case ICON_SPEAKER: {
                path.reset();
                path.moveTo(cx - s * 0.82f, cy - s * 0.32f);
                path.lineTo(cx - s * 0.38f, cy - s * 0.32f);
                path.lineTo(cx + s * 0.14f, cy - s * 0.78f);
                path.lineTo(cx + s * 0.14f, cy + s * 0.78f);
                path.lineTo(cx - s * 0.38f, cy + s * 0.32f);
                path.lineTo(cx - s * 0.82f, cy + s * 0.32f);
                path.close();
                canvas.drawPath(path, strokePaint);
                rect.set(cx - s * 0.05f, cy - s * 0.56f, cx + s * 0.76f, cy + s * 0.56f);
                canvas.drawArc(rect, -48f, 96f, false, strokePaint);
                break;
            }
            case ICON_VIEWFINDER: {
                float c = s * 0.88f;
                float l = s * 0.38f;
                canvas.drawLine(cx - c, cy - c, cx - c + l, cy - c, strokePaint);
                canvas.drawLine(cx - c, cy - c, cx - c, cy - c + l, strokePaint);
                canvas.drawLine(cx + c, cy - c, cx + c - l, cy - c, strokePaint);
                canvas.drawLine(cx + c, cy - c, cx + c, cy - c + l, strokePaint);
                canvas.drawLine(cx - c, cy + c, cx - c + l, cy + c, strokePaint);
                canvas.drawLine(cx - c, cy + c, cx - c, cy + c - l, strokePaint);
                canvas.drawLine(cx + c, cy + c, cx + c - l, cy + c, strokePaint);
                canvas.drawLine(cx + c, cy + c, cx + c, cy + c - l, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.2f, fillPaint);
                break;
            }
            case ICON_TILE: {
                float g = s * 0.16f;
                float b = s * 0.86f;
                rect.set(cx - b, cy - b, cx - g, cy - g);
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, strokePaint);
                rect.set(cx + g, cy - b, cx + b, cy - g);
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, strokePaint);
                rect.set(cx - b, cy + g, cx - g, cy + b);
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, strokePaint);
                canvas.drawLine(cx + s * 0.5f, cy + g, cx + s * 0.5f, cy + b, strokePaint);
                canvas.drawLine(cx + g, cy + s * 0.5f, cx + b, cy + s * 0.5f, strokePaint);
                break;
            }
            case ICON_LOCK_SHIELD: {
                path.reset();
                path.moveTo(cx, cy - s * 0.96f);
                path.lineTo(cx + s * 0.80f, cy - s * 0.58f);
                path.lineTo(cx + s * 0.80f, cy + s * 0.08f);
                path.quadTo(cx + s * 0.70f, cy + s * 0.74f, cx, cy + s * 0.98f);
                path.quadTo(cx - s * 0.70f, cy + s * 0.74f, cx - s * 0.80f, cy + s * 0.08f);
                path.lineTo(cx - s * 0.80f, cy - s * 0.58f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_TERMINAL_BOLT: {
                path.reset();
                path.moveTo(cx + s * 0.14f, cy - s * 0.95f);
                path.lineTo(cx - s * 0.58f, cy + s * 0.06f);
                path.lineTo(cx + s * 0.04f, cy + s * 0.06f);
                path.lineTo(cx - s * 0.14f, cy + s * 0.95f);
                path.lineTo(cx + s * 0.58f, cy - s * 0.06f);
                path.lineTo(cx - s * 0.04f, cy - s * 0.06f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_LAYERS: {
                path.reset();
                path.moveTo(cx, cy - s * 0.86f);
                path.lineTo(cx + s * 0.86f, cy - s * 0.36f);
                path.lineTo(cx, cy + s * 0.14f);
                path.lineTo(cx - s * 0.86f, cy - s * 0.36f);
                path.close();
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.86f, cy + s * 0.04f);
                path.lineTo(cx, cy + s * 0.54f);
                path.lineTo(cx + s * 0.86f, cy + s * 0.04f);
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.86f, cy + s * 0.44f);
                path.lineTo(cx, cy + s * 0.94f);
                path.lineTo(cx + s * 0.86f, cy + s * 0.44f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_GEAR: {
                canvas.drawCircle(cx, cy, s * 0.30f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.65f, strokePaint);
                for (int i = 0; i < 8; i++) {
                    double angle = i * (Math.PI / 4.0);
                    float cos = (float) Math.cos(angle);
                    float sin = (float) Math.sin(angle);
                    canvas.drawLine(
                            cx + cos * s * 0.65f, cy + sin * s * 0.65f,
                            cx + cos * s * 0.95f, cy + sin * s * 0.95f, strokePaint);
                }
                break;
            }
            case ICON_CLEAN_SHIELD: {
                path.reset();
                path.moveTo(cx, cy - s * 0.96f);
                path.lineTo(cx + s * 0.80f, cy - s * 0.58f);
                path.lineTo(cx + s * 0.80f, cy + s * 0.08f);
                path.quadTo(cx + s * 0.70f, cy + s * 0.74f, cx, cy + s * 0.98f);
                path.quadTo(cx - s * 0.70f, cy + s * 0.74f, cx - s * 0.80f, cy + s * 0.08f);
                path.lineTo(cx - s * 0.80f, cy - s * 0.58f);
                path.close();
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.32f, cy + s * 0.04f);
                path.lineTo(cx - s * 0.06f, cy + s * 0.32f);
                path.lineTo(cx + s * 0.36f, cy - s * 0.22f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_DOWNLOAD_UPDATE: {
                canvas.drawLine(cx, cy - s * 0.88f, cx, cy + s * 0.34f, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.42f, cy - s * 0.06f);
                path.lineTo(cx, cy + s * 0.38f);
                path.lineTo(cx + s * 0.42f, cy - s * 0.06f);
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.84f, cy + s * 0.46f);
                path.lineTo(cx - s * 0.84f, cy + s * 0.78f);
                path.lineTo(cx + s * 0.84f, cy + s * 0.78f);
                path.lineTo(cx + s * 0.84f, cy + s * 0.46f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_PLAY: {
                path.reset();
                path.moveTo(cx - s * 0.48f, cy - s * 0.78f);
                path.lineTo(cx + s * 0.76f, cy);
                path.lineTo(cx - s * 0.48f, cy + s * 0.78f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_PAUSE: {
                canvas.drawLine(cx - s * 0.38f, cy - s * 0.72f, cx - s * 0.38f, cy + s * 0.72f, strokePaint);
                canvas.drawLine(cx + s * 0.38f, cy - s * 0.72f, cx + s * 0.38f, cy + s * 0.72f, strokePaint);
                break;
            }
            case ICON_INFO_STUDIO: {
                canvas.drawCircle(cx, cy, s * 0.90f, strokePaint);
                canvas.drawCircle(cx, cy - s * 0.40f, s * 0.13f, fillPaint);
                canvas.drawLine(cx, cy - s * 0.06f, cx, cy + s * 0.50f, strokePaint);
                break;
            }
            case ICON_BACK_TAP: {
                rect.set(cx - s * 0.72f, cy - s * 0.90f, cx + s * 0.34f, cy + s * 0.90f);
                canvas.drawRoundRect(rect, s * 0.22f, s * 0.22f, strokePaint);
                canvas.drawCircle(cx - s * 0.19f, cy - s * 0.46f, s * 0.13f, fillPaint);
                rect.set(cx + s * 0.12f, cy - s * 0.44f, cx + s * 0.82f, cy + s * 0.44f);
                canvas.drawArc(rect, -52f, 104f, false, strokePaint);
                rect.set(cx + s * 0.34f, cy - s * 0.72f, cx + s * 1.12f, cy + s * 0.72f);
                canvas.drawArc(rect, -46f, 92f, false, strokePaint);
                break;
            }
            case ICON_BOTTOM_PILL: {
                rect.set(cx - s * 0.84f, cy - s * 0.86f, cx + s * 0.84f, cy + s * 0.86f);
                canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, strokePaint);
                canvas.drawLine(cx - s * 0.46f, cy + s * 0.48f, cx + s * 0.46f, cy + s * 0.48f, strokePaint);
                canvas.drawCircle(cx, cy - s * 0.08f, s * 0.22f, strokePaint);
                break;
            }
            case ICON_ENGINEERING: {
                path.reset();
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(-90.0 + i * 60.0);
                    float px = cx + (float) Math.cos(a) * s * 0.90f;
                    float py = cy + (float) Math.sin(a) * s * 0.90f;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.28f, strokePaint);
                break;
            }
            case ICON_PURE_SOFTWARE: {
                path.reset();
                path.moveTo(cx, cy - s * 0.94f);
                path.quadTo(cx + s * 0.14f, cy - s * 0.14f, cx + s * 0.94f, cy);
                path.quadTo(cx + s * 0.14f, cy + s * 0.14f, cx, cy + s * 0.94f);
                path.quadTo(cx - s * 0.14f, cy + s * 0.14f, cx - s * 0.94f, cy);
                path.quadTo(cx - s * 0.14f, cy - s * 0.14f, cx, cy - s * 0.94f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_DESIGN_CRAFT: {
                path.reset();
                path.moveTo(cx - s * 0.56f, cy - s * 0.76f);
                path.lineTo(cx + s * 0.56f, cy - s * 0.76f);
                path.lineTo(cx + s * 0.94f, cy - s * 0.18f);
                path.lineTo(cx, cy + s * 0.88f);
                path.lineTo(cx - s * 0.94f, cy - s * 0.18f);
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawLine(cx - s * 0.94f, cy - s * 0.18f, cx + s * 0.94f, cy - s * 0.18f, strokePaint);
                break;
            }
            case ICON_OTA_LIVE: {
                rect.set(cx - s * 0.82f, cy - s * 0.82f, cx + s * 0.82f, cy + s * 0.82f);
                canvas.drawArc(rect, -60f, 130f, false, strokePaint);
                canvas.drawArc(rect, 120f, 130f, false, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.24f, fillPaint);
                break;
            }
            case ICON_BOOK_GUIDE: {
                path.reset();
                path.moveTo(cx, cy - s * 0.56f);
                path.quadTo(cx - s * 0.45f, cy - s * 0.84f, cx - s * 0.90f, cy - s * 0.66f);
                path.lineTo(cx - s * 0.90f, cy + s * 0.62f);
                path.quadTo(cx - s * 0.45f, cy + s * 0.46f, cx, cy + s * 0.74f);
                path.quadTo(cx + s * 0.45f, cy + s * 0.46f, cx + s * 0.90f, cy + s * 0.62f);
                path.lineTo(cx + s * 0.90f, cy - s * 0.66f);
                path.quadTo(cx + s * 0.45f, cy - s * 0.84f, cx, cy - s * 0.56f);
                canvas.drawPath(path, strokePaint);
                canvas.drawLine(cx, cy - s * 0.56f, cx, cy + s * 0.74f, strokePaint);
                break;
            }
            case ICON_COPY: {
                rect.set(cx - s * 0.24f, cy - s * 0.24f, cx + s * 0.84f, cy + s * 0.84f);
                canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.24f, cy + s * 0.36f);
                path.lineTo(cx - s * 0.64f, cy + s * 0.36f);
                path.quadTo(cx - s * 0.84f, cy + s * 0.36f, cx - s * 0.84f, cy + s * 0.16f);
                path.lineTo(cx - s * 0.84f, cy - s * 0.64f);
                path.quadTo(cx - s * 0.84f, cy - s * 0.84f, cx - s * 0.64f, cy - s * 0.84f);
                path.lineTo(cx + s * 0.16f, cy - s * 0.84f);
                path.quadTo(cx + s * 0.36f, cy - s * 0.84f, cx + s * 0.36f, cy - s * 0.64f);
                path.lineTo(cx + s * 0.36f, cy - s * 0.24f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_CHECK_CIRCLE: {
                canvas.drawCircle(cx, cy, s * 0.88f, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.38f, cy + s * 0.04f);
                path.lineTo(cx - s * 0.08f, cy + s * 0.34f);
                path.lineTo(cx + s * 0.42f, cy - s * 0.28f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_BELL_BOOST: {
                path.reset();
                path.moveTo(cx - s * 0.72f, cy + s * 0.48f);
                path.lineTo(cx + s * 0.72f, cy + s * 0.48f);
                path.lineTo(cx + s * 0.56f, cy + s * 0.12f);
                path.lineTo(cx + s * 0.56f, cy - s * 0.16f);
                path.quadTo(cx + s * 0.56f, cy - s * 0.78f, cx, cy - s * 0.78f);
                path.quadTo(cx - s * 0.56f, cy - s * 0.78f, cx - s * 0.56f, cy - s * 0.16f);
                path.lineTo(cx - s * 0.56f, cy + s * 0.12f);
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(cx, cy + s * 0.78f, s * 0.16f, fillPaint);
                break;
            }
            case ICON_DNS_SHIELD: {
                canvas.drawCircle(cx, cy, s * 0.86f, strokePaint);
                rect.set(cx - s * 0.42f, cy - s * 0.86f, cx + s * 0.42f, cy + s * 0.86f);
                canvas.drawOval(rect, strokePaint);
                canvas.drawLine(cx - s * 0.86f, cy, cx + s * 0.86f, cy, strokePaint);
                break;
            }
            case ICON_SPEED_120: {
                rect.set(cx - s * 0.88f, cy - s * 0.72f, cx + s * 0.88f, cy + s * 0.94f);
                canvas.drawArc(rect, 185f, 170f, false, strokePaint);
                canvas.drawLine(cx, cy + s * 0.22f, cx + s * 0.52f, cy - s * 0.36f, strokePaint);
                canvas.drawCircle(cx, cy + s * 0.22f, s * 0.16f, fillPaint);
                break;
            }
            case ICON_LAB_FLASK: {
                canvas.drawLine(cx - s * 0.34f, cy - s * 0.86f, cx + s * 0.34f, cy - s * 0.86f, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.24f, cy - s * 0.86f);
                path.lineTo(cx - s * 0.24f, cy - s * 0.28f);
                path.lineTo(cx - s * 0.82f, cy + s * 0.64f);
                path.quadTo(cx - s * 0.88f, cy + s * 0.86f, cx - s * 0.62f, cy + s * 0.86f);
                path.lineTo(cx + s * 0.62f, cy + s * 0.86f);
                path.quadTo(cx + s * 0.88f, cy + s * 0.86f, cx + s * 0.82f, cy + s * 0.64f);
                path.lineTo(cx + s * 0.24f, cy - s * 0.28f);
                path.lineTo(cx + s * 0.24f, cy - s * 0.86f);
                canvas.drawPath(path, strokePaint);
                canvas.drawLine(cx - s * 0.48f, cy + s * 0.38f, cx + s * 0.48f, cy + s * 0.38f, strokePaint);
                break;
            }
            case ICON_RADIO_5G: {
                canvas.drawCircle(cx, cy - s * 0.12f, s * 0.16f, fillPaint);
                canvas.drawLine(cx, cy + s * 0.04f, cx, cy + s * 0.88f, strokePaint);
                canvas.drawLine(cx - s * 0.34f, cy + s * 0.88f, cx + s * 0.34f, cy + s * 0.88f, strokePaint);
                rect.set(cx - s * 0.56f, cy - s * 0.68f, cx + s * 0.56f, cy + s * 0.44f);
                canvas.drawArc(rect, -42f, 84f, false, strokePaint);
                canvas.drawArc(rect, 138f, 84f, false, strokePaint);
                rect.set(cx - s * 0.90f, cy - s * 1.00f, cx + s * 0.90f, cy + s * 0.78f);
                canvas.drawArc(rect, -36f, 72f, false, strokePaint);
                canvas.drawArc(rect, 144f, 72f, false, strokePaint);
                break;
            }
            case ICON_BATTERY_BOLT: {
                rect.set(cx - s * 0.54f, cy - s * 0.70f, cx + s * 0.54f, cy + s * 0.90f);
                canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, strokePaint);
                canvas.drawLine(cx - s * 0.24f, cy - s * 0.90f, cx + s * 0.24f, cy - s * 0.90f, strokePaint);
                path.reset();
                path.moveTo(cx + s * 0.08f, cy - s * 0.36f);
                path.lineTo(cx - s * 0.22f, cy + s * 0.12f);
                path.lineTo(cx + s * 0.04f, cy + s * 0.12f);
                path.lineTo(cx - s * 0.08f, cy + s * 0.56f);
                path.lineTo(cx + s * 0.22f, cy + s * 0.06f);
                path.lineTo(cx - s * 0.04f, cy + s * 0.06f);
                path.close();
                canvas.drawPath(path, fillPaint);
                break;
            }
            case ICON_DISPLAY_AMOLED: {
                rect.set(cx - s * 0.64f, cy - s * 0.90f, cx + s * 0.64f, cy + s * 0.90f);
                canvas.drawRoundRect(rect, s * 0.20f, s * 0.20f, strokePaint);
                canvas.drawLine(cx - s * 0.32f, cy + s * 0.12f, cx + s * 0.22f, cy - s * 0.42f, strokePaint);
                canvas.drawLine(cx - s * 0.08f, cy + s * 0.38f, cx + s * 0.32f, cy - s * 0.02f, strokePaint);
                break;
            }
            case ICON_BROOM_TURBO: {
                path.reset();
                path.moveTo(cx - s * 0.68f, cy + s * 0.10f);
                path.lineTo(cx, cy - s * 0.62f);
                path.lineTo(cx + s * 0.68f, cy + s * 0.10f);
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.68f, cy + s * 0.68f);
                path.lineTo(cx, cy - s * 0.04f);
                path.lineTo(cx + s * 0.68f, cy + s * 0.68f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_CLIPBOARD_SHIELD: {
                rect.set(cx - s * 0.68f, cy - s * 0.66f, cx + s * 0.68f, cy + s * 0.88f);
                canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, strokePaint);
                rect.set(cx - s * 0.32f, cy - s * 0.88f, cx + s * 0.32f, cy - s * 0.48f);
                canvas.drawRoundRect(rect, s * 0.14f, s * 0.14f, strokePaint);
                canvas.drawLine(cx - s * 0.30f, cy + s * 0.02f, cx + s * 0.30f, cy + s * 0.02f, strokePaint);
                canvas.drawLine(cx - s * 0.30f, cy + s * 0.38f, cx + s * 0.14f, cy + s * 0.38f, strokePaint);
                break;
            }
            case ICON_PALETTE_GLASS: {
                path.reset();
                path.moveTo(cx, cy - s * 0.88f);
                path.lineTo(cx + s * 0.84f, cy - s * 0.16f);
                path.lineTo(cx, cy + s * 0.56f);
                path.lineTo(cx - s * 0.84f, cy - s * 0.16f);
                path.close();
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.72f, cy + s * 0.28f);
                path.lineTo(cx, cy + s * 0.90f);
                path.lineTo(cx + s * 0.72f, cy + s * 0.28f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_PING_RADAR: {
                canvas.drawCircle(cx, cy, s * 0.88f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.46f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.14f, fillPaint);
                canvas.drawLine(cx, cy, cx + s * 0.62f, cy - s * 0.62f, strokePaint);
                break;
            }
            case ICON_GPS_SAT: {
                canvas.drawCircle(cx, cy, s * 0.56f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.16f, fillPaint);
                canvas.drawLine(cx, cy - s * 0.94f, cx, cy - s * 0.56f, strokePaint);
                canvas.drawLine(cx, cy + s * 0.56f, cx, cy + s * 0.94f, strokePaint);
                canvas.drawLine(cx - s * 0.94f, cy, cx - s * 0.56f, cy, strokePaint);
                canvas.drawLine(cx + s * 0.56f, cy, cx + s * 0.94f, cy, strokePaint);
                break;
            }
            case ICON_CLOUD_DIAG: {
                path.reset();
                path.moveTo(cx - s * 0.60f, cy + s * 0.54f);
                path.lineTo(cx + s * 0.60f, cy + s * 0.54f);
                path.quadTo(cx + s * 0.96f, cy + s * 0.54f, cx + s * 0.92f, cy + s * 0.10f);
                path.quadTo(cx + s * 0.88f, cy - s * 0.24f, cx + s * 0.48f, cy - s * 0.24f);
                path.quadTo(cx + s * 0.36f, cy - s * 0.78f, cx - s * 0.14f, cy - s * 0.68f);
                path.quadTo(cx - s * 0.62f, cy - s * 0.58f, cx - s * 0.60f, cy - s * 0.12f);
                path.quadTo(cx - s * 0.96f, cy - s * 0.04f, cx - s * 0.92f, cy + s * 0.28f);
                path.quadTo(cx - s * 0.88f, cy + s * 0.54f, cx - s * 0.60f, cy + s * 0.54f);
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(cx, cy + s * 0.12f, s * 0.16f, fillPaint);
                break;
            }
            case ICON_APP_SHIELD: {
                path.reset();
                path.moveTo(cx, cy - s * 0.92f);
                path.lineTo(cx + s * 0.78f, cy - s * 0.56f);
                path.lineTo(cx + s * 0.78f, cy + s * 0.06f);
                path.quadTo(cx + s * 0.68f, cy + s * 0.72f, cx, cy + s * 0.96f);
                path.quadTo(cx - s * 0.68f, cy + s * 0.72f, cx - s * 0.78f, cy + s * 0.06f);
                path.lineTo(cx - s * 0.78f, cy - s * 0.56f);
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawLine(cx - s * 0.22f, cy - s * 0.26f, cx - s * 0.22f, cy + s * 0.32f, strokePaint);
                canvas.drawLine(cx + s * 0.22f, cy - s * 0.26f, cx + s * 0.22f, cy + s * 0.32f, strokePaint);
                break;
            }
            case ICON_SCREEN_ASK: {
                rect.set(cx - s * 0.84f, cy - s * 0.74f, cx + s * 0.84f, cy + s * 0.74f);
                canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, strokePaint);
                path.reset();
                path.moveTo(cx, cy - s * 0.46f);
                path.lineTo(cx + s * 0.13f, cy - s * 0.13f);
                path.lineTo(cx + s * 0.46f, cy);
                path.lineTo(cx + s * 0.13f, cy + s * 0.13f);
                path.lineTo(cx, cy + s * 0.46f);
                path.lineTo(cx - s * 0.13f, cy + s * 0.13f);
                path.lineTo(cx - s * 0.46f, cy);
                path.lineTo(cx - s * 0.13f, cy - s * 0.13f);
                path.close();
                canvas.drawPath(path, fillPaint);
                break;
            }
            case ICON_EXPORT: {
                canvas.drawLine(cx, cy - s * 0.88f, cx, cy + s * 0.28f, strokePaint);
                canvas.drawLine(cx, cy - s * 0.88f, cx - s * 0.34f, cy - s * 0.48f, strokePaint);
                canvas.drawLine(cx, cy - s * 0.88f, cx + s * 0.34f, cy - s * 0.48f, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.76f, cy + s * 0.18f);
                path.lineTo(cx - s * 0.76f, cy + s * 0.78f);
                path.lineTo(cx + s * 0.76f, cy + s * 0.78f);
                path.lineTo(cx + s * 0.76f, cy + s * 0.18f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_CHART_CURVE: {
                path.reset();
                path.moveTo(cx - s * 0.86f, cy + s * 0.56f);
                path.lineTo(cx - s * 0.32f, cy + s * 0.06f);
                path.lineTo(cx + s * 0.14f, cy + s * 0.28f);
                path.lineTo(cx + s * 0.84f, cy - s * 0.58f);
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(cx + s * 0.84f, cy - s * 0.58f, s * 0.16f, fillPaint);
                break;
            }
            case ICON_PROMPT_SPARK: {
                path.reset();
                path.moveTo(cx, cy - s * 0.88f);
                path.lineTo(cx + s * 0.22f, cy - s * 0.22f);
                path.lineTo(cx + s * 0.88f, cy);
                path.lineTo(cx + s * 0.22f, cy + s * 0.22f);
                path.lineTo(cx, cy + s * 0.88f);
                path.lineTo(cx - s * 0.22f, cy + s * 0.22f);
                path.lineTo(cx - s * 0.88f, cy);
                path.lineTo(cx - s * 0.22f, cy - s * 0.22f);
                path.close();
                canvas.drawPath(path, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.14f, fillPaint);
                break;
            }
            case ICON_HEART: {
                path.reset();
                path.moveTo(cx, cy + s * 0.85f);
                path.cubicTo(cx - s * 0.30f, cy + s * 0.54f, cx - s * 0.90f, cy + s * 0.10f, cx - s * 0.90f, cy - s * 0.32f);
                path.cubicTo(cx - s * 0.90f, cy - s * 0.90f, cx - s * 0.28f, cy - s * 1.03f, cx, cy - s * 0.51f);
                path.cubicTo(cx + s * 0.28f, cy - s * 1.03f, cx + s * 0.90f, cy - s * 0.90f, cx + s * 0.90f, cy - s * 0.32f);
                path.cubicTo(cx + s * 0.90f, cy + s * 0.10f, cx + s * 0.30f, cy + s * 0.54f, cx, cy + s * 0.85f);
                path.close();
                canvas.drawPath(path, strokePaint);
                break;
            }
            case ICON_READINESS_SHIELD: {
                path.reset();
                path.moveTo(cx, cy - s * 0.92f);
                path.lineTo(cx + s * 0.78f, cy - s * 0.56f);
                path.lineTo(cx + s * 0.78f, cy + s * 0.06f);
                path.quadTo(cx + s * 0.68f, cy + s * 0.72f, cx, cy + s * 0.96f);
                path.quadTo(cx - s * 0.68f, cy + s * 0.72f, cx - s * 0.78f, cy + s * 0.06f);
                path.lineTo(cx - s * 0.78f, cy - s * 0.56f);
                path.close();
                canvas.drawPath(path, strokePaint);
                path.reset();
                path.moveTo(cx - s * 0.30f, cy + s * 0.04f);
                path.lineTo(cx - s * 0.06f, cy + s * 0.28f);
                path.lineTo(cx + s * 0.34f, cy - s * 0.24f);
                canvas.drawPath(path, strokePaint);
                break;
            }
            default: {
                canvas.drawLine(cx - s * 0.85f, cy - s * 0.5f, cx + s * 0.85f, cy - s * 0.5f, strokePaint);
                canvas.drawLine(cx - s * 0.85f, cy, cx + s * 0.85f, cy, strokePaint);
                canvas.drawLine(cx - s * 0.85f, cy + s * 0.5f, cx + s * 0.85f, cy + s * 0.5f, strokePaint);
                break;
            }
        }
    }

    private static int blendColor(int from, int to, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        int fa = (from >>> 24) & 0xFF;
        int fr = (from >>> 16) & 0xFF;
        int fg = (from >>> 8) & 0xFF;
        int fb = from & 0xFF;
        int ta = (to >>> 24) & 0xFF;
        int tr = (to >>> 16) & 0xFF;
        int tg = (to >>> 8) & 0xFF;
        int tb = to & 0xFF;
        int a = Math.round(fa + (ta - fa) * r);
        int red = Math.round(fr + (tr - fr) * r);
        int green = Math.round(fg + (tg - fg) * r);
        int blue = Math.round(fb + (tb - fb) * r);
        return (a << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int applyAlpha(int color, float factor) {
        int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /**
     * Compact live telemetry graph plotting charging power (W) and battery temperature (C) over the session.
     */
    public static final class ChargingCurveView extends View {
        private final float dp;
        private final Paint cardFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint areaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint powerLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tempLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final Path linePath = new Path();
        private final Path fillPath = new Path();
        private final Path tempPath = new Path();

        private List<ChargingMonitorEngine.ChargePoint> points = new ArrayList<ChargingMonitorEngine.ChargePoint>();
        private float peakPowerW = 0f;
        private float maxTempC = 0f;

        public ChargingCurveView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            float sd = context.getResources().getDisplayMetrics().scaledDensity;

            cardFill.setStyle(Paint.Style.FILL);
            cardFill.setColor(0x900A0E17);

            cardRim.setStyle(Paint.Style.STROKE);
            cardRim.setStrokeWidth(0.9f * dp);
            cardRim.setColor(0x22FFFFFF);

            gridPaint.setStyle(Paint.Style.STROKE);
            gridPaint.setStrokeWidth(0.7f * dp);
            gridPaint.setColor(0x16FFFFFF);

            areaPaint.setStyle(Paint.Style.FILL);

            powerLine.setStyle(Paint.Style.STROKE);
            powerLine.setStrokeWidth(2.2f * dp);
            powerLine.setStrokeCap(Paint.Cap.ROUND);
            powerLine.setStrokeJoin(Paint.Join.ROUND);
            powerLine.setColor(COL_LED_GREEN);

            tempLine.setStyle(Paint.Style.STROKE);
            tempLine.setStrokeWidth(1.3f * dp);
            tempLine.setStrokeCap(Paint.Cap.ROUND);
            tempLine.setColor(applyAlpha(COL_LED_AMBER, 0.78f));

            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(COL_CYAN_ICE);

            labelPaint.setTypeface(AppTypography.monoSemiBold(context));
            labelPaint.setTextSize(10.0f * sd);
            labelPaint.setColor(COL_SECONDARY);
        }

        public void setPoints(List<ChargingMonitorEngine.ChargePoint> pts, float peakW, float maxTempC) {
            this.points = pts != null ? new ArrayList<ChargingMonitorEngine.ChargePoint>(pts) : new ArrayList<ChargingMonitorEngine.ChargePoint>();
            this.peakPowerW = peakW;
            this.maxTempC = maxTempC;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = (int) (104f * dp + 0.5f);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            float rad = 14f * dp;
            bounds.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
            canvas.drawRoundRect(bounds, rad, rad, cardFill);
            canvas.drawRoundRect(bounds, rad, rad, cardRim);

            float padL = 12f * dp;
            float padR = 12f * dp;
            float padT = 22f * dp;
            float padB = 12f * dp;
            float chartW = Math.max(20f * dp, w - padL - padR);
            float chartH = Math.max(20f * dp, h - padT - padB);

            for (int g = 0; g <= 2; g++) {
                float gy = padT + (chartH * g) / 2f;
                canvas.drawLine(padL, gy, w - padR, gy, gridPaint);
            }

            labelPaint.setTextAlign(Paint.Align.LEFT);
            labelPaint.setColor(COL_SECONDARY);
            String leftLbl = L10n.tr(peakPowerW > 0.1f
                    ? String.format(java.util.Locale.US, "ПИК %.1f Вт", peakPowerW)
                    : "ГРАФИК СЕССИИ");
            canvas.drawText(leftLbl, padL, 14f * dp, labelPaint);

            labelPaint.setTextAlign(Paint.Align.RIGHT);
            labelPaint.setColor(maxTempC >= 42f ? COL_LED_RED : COL_LED_AMBER);
            String rightLbl = maxTempC > 0f
                    ? String.format(java.util.Locale.US, "MAX %.1f °C", maxTempC)
                    : "";
            if (!rightLbl.isEmpty()) {
                canvas.drawText(rightLbl, w - padR, 14f * dp, labelPaint);
            }

            if (points.size() < 2) {
                labelPaint.setTextAlign(Paint.Align.CENTER);
                labelPaint.setColor(COL_TERTIARY);
                canvas.drawText(L10n.tr("Сбор точек кривой зарядки..."), w * 0.5f, padT + chartH * 0.55f, labelPaint);
                return;
            }

            float maxW = Math.max(15f, peakPowerW * 1.15f);
            for (ChargingMonitorEngine.ChargePoint p : points) {
                if (p.powerW * 1.15f > maxW) maxW = p.powerW * 1.15f;
            }

            linePath.reset();
            fillPath.reset();
            tempPath.reset();

            int n = points.size();
            float lastX = padL;
            float lastY = padT + chartH;
            for (int i = 0; i < n; i++) {
                ChargingMonitorEngine.ChargePoint p = points.get(i);
                float x = padL + (chartW * i) / (n - 1);
                float normP = Math.max(0f, Math.min(1f, p.powerW / maxW));
                float y = padT + chartH * (1f - normP);
                float normT = Math.max(0f, Math.min(1f, (p.tempC - 20f) / 30f));
                float ty = padT + chartH * (1f - normT);

                if (i == 0) {
                    linePath.moveTo(x, y);
                    fillPath.moveTo(x, padT + chartH);
                    fillPath.lineTo(x, y);
                    tempPath.moveTo(x, ty);
                } else {
                    linePath.lineTo(x, y);
                    fillPath.lineTo(x, y);
                    tempPath.lineTo(x, ty);
                }
                lastX = x;
                lastY = y;
            }
            fillPath.lineTo(lastX, padT + chartH);
            fillPath.close();

            areaPaint.setShader(new LinearGradient(
                    0f, padT, 0f, padT + chartH,
                    applyAlpha(COL_LED_GREEN, 0.34f),
                    0x04000000,
                    Shader.TileMode.CLAMP
            ));
            canvas.drawPath(fillPath, areaPaint);
            canvas.drawPath(tempPath, tempLine);
            canvas.drawPath(linePath, powerLine);
            canvas.drawCircle(lastX, lastY, 3.2f * dp, dotPaint);
        }
    }
}
