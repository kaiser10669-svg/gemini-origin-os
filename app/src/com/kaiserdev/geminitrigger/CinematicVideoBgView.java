package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Spatial Titanium & Optical Obsidian atmospheric backdrop (v5.7.0):
 *  0) Flagship GPU AGSL shader THEME_TITANIUM (Android 13+ RuntimeShader at native 60-120 FPS,
 *     0 KB video overhead, infinite seamless flow, gyro-reactive brushed titanium Fresnel sheen,
 *     and smooth multi-layer obsidian fallback on API 30-32).
 *  1) Optional crisp HEVC video backdrops THEME_ASTROLABE ("Аврора") and THEME_SILK ("Гаргантюа")
 *     with zero artificial overlay dots and zero-FPS idle overlay discipline when phone is still.
 *  2) Automatic Battery Saver pause (PowerManager.isPowerSaveMode) + explicit THEME_STUDIO_MATTE.
 *  3) Procedural 64x64 anti-banding micro-grain + in-shader OLED dithering + interactive shockwave.
 */
public final class CinematicVideoBgView extends FrameLayout
        implements TextureView.SurfaceTextureListener, SensorEventListener {

    public static final int THEME_SILK = 0;
    public static final int THEME_ASTROLABE = 1;
    public static final int THEME_STUDIO_MATTE = 2;
    public static final int THEME_NEBULA = 3;
    public static final int THEME_TITANIUM = THEME_NEBULA;

    private static final float PARALLAX_OVERSCAN = 1.09f;

    // Android 13+ (API 33+) Unified 3-Mode SkSL/AGSL GPU Shader:
    //  uRenderMode == 0.0 -> Classic KaiAssist v5.7.0 Liquid Titanium & Optical Obsidian
    //  uRenderMode == 1.0 -> OriginOS 7 Cinematic Volumetric Twilight & Optical Vignette
    //  uRenderMode == 2.0 -> ColorOS 17 Aquamorphic Luminous Cinema & Liquid Caustics
    private static final String TITANIUM_AGSL_SHADER =
            "uniform float2 uRes;\n"
                    + "uniform float uTime;\n"
                    + "uniform float2 uTilt;\n"
                    + "uniform float uEnergy;\n"
                    + "uniform float uRenderMode;\n"
                    + "uniform float2 uShockPos;\n"
                    + "uniform float uShockProg;\n"
                    + "half4 main(float2 fragCoord) {\n"
                    + "    float2 safeRes = max(uRes, float2(1.0, 1.0));\n"
                    + "    float2 uv = fragCoord / safeRes;\n"
                    + "    float aspect = safeRes.x / safeRes.y;\n"
                    + "    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);\n"
                    + "    float2 q = p + uTilt * 0.18;\n"
                    + "    float shockGlow = 0.0;\n"
                    + "    if (uShockProg >= 0.0 && uShockProg < 1.0) {\n"
                    + "        float2 sc = float2((uShockPos.x - 0.5) * aspect, uShockPos.y - 0.5);\n"
                    + "        float sd = length(p - sc);\n"
                    + "        float ringR = 0.05 + uShockProg * 0.94;\n"
                    + "        float dd = (sd - ringR) * 18.5;\n"
                    + "        float band = exp(-(dd * dd));\n"
                    + "        float fade = (1.0 - uShockProg) * (1.0 - uShockProg);\n"
                    + "        shockGlow = band * fade;\n"
                    + "        float2 dir = (p - sc) / max(sd, 0.001);\n"
                    + "        q -= dir * shockGlow * 0.030;\n"
                    + "    }\n"
                    + "    float3 col;\n"
                    + "    if (uRenderMode < 0.5) {\n"
                    + "        // === MODE 0: CLASSIC v5.7.0 LIQUID TITANIUM ===\n"
                    + "        float t = uTime * 0.26;\n"
                    + "        float w1 = sin(q.x * 2.5 + q.y * 1.9 + t) * cos(q.y * 2.1 - q.x * 1.35 - t * 0.72);\n"
                    + "        float w2 = sin((q.x + w1 * 0.34) * 4.0 - q.y * 3.0 + t * 1.12);\n"
                    + "        float w3 = cos((q.y - w2 * 0.24) * 3.3 + q.x * 2.35 - t * 0.84);\n"
                    + "        float silk = clamp(0.5 + 0.32 * w1 + 0.24 * w2 + 0.16 * w3, 0.0, 1.0);\n"
                    + "        float diag = q.x * 0.76 + q.y * 0.64;\n"
                    + "        float dA = (diag - 0.24 + w1 * 0.14) * 3.7;\n"
                    + "        float dB = (diag + 0.35 + w2 * 0.12) * 3.3;\n"
                    + "        float crestA = exp(-(dA * dA));\n"
                    + "        float crestB = exp(-(dB * dB));\n"
                    + "        float centerCalm = mix(0.42, 1.0, smoothstep(0.08, 0.58, length(p * float2(1.0, 0.84))));\n"
                    + "        float2 vSpec = float2(q.x + 0.16, q.y - 0.24);\n"
                    + "        vSpec /= max(length(vSpec), 0.001);\n"
                    + "        float2 tDir = float2(0.52 + uTilt.x * 0.68, -0.76 + uTilt.y * 0.56);\n"
                    + "        tDir /= max(length(tDir), 0.001);\n"
                    + "        float specRaw = clamp(dot(vSpec, tDir) * 0.5 + 0.5, 0.0, 1.0);\n"
                    + "        float brushed = (specRaw * specRaw * specRaw) * smoothstep(0.40, 0.94, silk);\n"
                    + "        col = float3(0.023, 0.030, 0.048);\n"
                    + "        float3 sapphire = float3(0.11, 0.27, 0.60);\n"
                    + "        float3 platinum = float3(0.64, 0.75, 0.92);\n"
                    + "        float3 cyanIce  = float3(0.32, 0.78, 0.95);\n"
                    + "        float e = clamp(uEnergy, 0.14, 1.0);\n"
                    + "        col += sapphire * (crestA * 0.54 + crestB * 0.36) * (0.55 + 0.45 * silk) * centerCalm * e;\n"
                    + "        col += platinum * pow(max(crestA * silk, 0.0001), 2.15) * 0.42 * centerCalm * e;\n"
                    + "        col += cyanIce  * pow(max(crestB * brushed, 0.0001), 2.3) * 0.44 * centerCalm * e;\n"
                    + "        col += platinum * brushed * 0.13 * e;\n"
                    + "        float dyTop = (uv.y - 0.04) * 4.2;\n"
                    + "        float dxTop = (uv.x - 0.5 - uTilt.x * 0.18) * 1.9;\n"
                    + "        float topCrown = exp(-(dyTop * dyTop)) * exp(-(dxTop * dxTop));\n"
                    + "        col += float3(0.14, 0.29, 0.58) * topCrown * 0.30 * e;\n"
                    + "        col += mix(cyanIce, platinum, 0.45) * shockGlow * 0.74;\n"
                    + "        float vEdge = smoothstep(0.0, 0.22, uv.y) * smoothstep(1.0, 0.78, uv.y);\n"
                    + "        col *= mix(0.62, 1.0, vEdge);\n"
                    + "    } else {\n"
                    + "        // === MODE 1 (ORIGINOS 7: MIDNIGHT OBSIDIAN & SAPPHIRE MIST) & MODE 2 (COLOROS 17: ABYSSAL TEAL & PLATINUM) ===\n"
                    + "        float skinMix = clamp(uRenderMode - 1.0, 0.0, 1.0);\n"
                    + "        float t = uTime * 0.14;\n"
                    + "        float w1 = sin(q.x * 1.9 + q.y * 1.3 + t) * cos(q.y * 1.5 - q.x * 1.0 - t * 0.55);\n"
                    + "        float w2 = sin((q.x + w1 * 0.24) * 2.8 - q.y * 2.0 + t * 0.65);\n"
                    + "        float silk = clamp(0.5 + 0.30 * w1 + 0.20 * w2, 0.0, 1.0);\n"
                    + "        float e = clamp(uEnergy, 0.24, 1.0);\n"
                    + "        float upperCanopy = smoothstep(0.68, 0.0, uv.y);\n"
                    + "        float3 oCol = mix(float3(0.026, 0.031, 0.056), float3(0.019, 0.023, 0.039), smoothstep(0.0, 0.45, uv.y));\n"
                    + "        oCol = mix(oCol, float3(0.017, 0.020, 0.032), smoothstep(0.45, 1.0, uv.y));\n"
                    + "        float2 oM1 = float2(uv.x - (0.54 + uTilt.x * 0.07 + sin(t * 0.45) * 0.05), uv.y - (0.11 + uTilt.y * 0.04));\n"
                    + "        float og1 = exp(-dot(oM1 * float2(1.15, 2.25), oM1 * float2(1.15, 2.25)) * 2.6);\n"
                    + "        float2 oM2 = float2(uv.x - (0.18 - uTilt.x * 0.05), uv.y - (0.24 + cos(t * 0.38) * 0.03));\n"
                    + "        float og2 = exp(-dot(oM2 * float2(1.45, 2.15), oM2 * float2(1.45, 2.15)) * 3.0);\n"
                    + "        float bD = (q.x * 0.68 - q.y * 0.52 + 0.10 + w1 * 0.10) * 3.8;\n"
                    + "        float silkRibbonO = exp(-(bD * bD)) * upperCanopy;\n"
                    + "        oCol += float3(0.098, 0.148, 0.335) * og1 * (0.68 + 0.32 * silk) * e;\n"
                    + "        oCol += float3(0.140, 0.102, 0.260) * og2 * (0.60 + 0.40 * silk) * e;\n"
                    + "        oCol += float3(0.165, 0.215, 0.380) * silkRibbonO * (0.11 + 0.09 * silk) * e;\n"
                    + "        float3 cCol = mix(float3(0.018, 0.045, 0.058), float3(0.015, 0.029, 0.040), smoothstep(0.0, 0.44, uv.y));\n"
                    + "        cCol = mix(cCol, float3(0.014, 0.022, 0.031), smoothstep(0.44, 1.0, uv.y));\n"
                    + "        float2 cM1 = float2(uv.x - (0.56 + uTilt.x * 0.07 + sin(t * 0.42) * 0.05), uv.y - (0.10 + uTilt.y * 0.04));\n"
                    + "        float cg1 = exp(-dot(cM1 * float2(1.12, 2.20), cM1 * float2(1.12, 2.20)) * 2.5);\n"
                    + "        float2 cM2 = float2(uv.x - (0.22 - uTilt.x * 0.05), uv.y - (0.22 + cos(t * 0.36) * 0.03));\n"
                    + "        float cg2 = exp(-dot(cM2 * float2(1.40, 2.15), cM2 * float2(1.40, 2.15)) * 2.9);\n"
                    + "        float caustA = sin(q.x * 4.2 + q.y * 2.5 + t * 0.80) * sin(q.y * 3.8 - q.x * 2.1 - t * 0.62);\n"
                    + "        float caustic = smoothstep(0.48, 0.98, abs(caustA)) * smoothstep(0.56, 0.0, uv.y);\n"
                    + "        cCol += float3(0.024, 0.210, 0.232) * cg1 * (0.68 + 0.32 * silk) * e;\n"
                    + "        cCol += float3(0.045, 0.165, 0.245) * cg2 * (0.60 + 0.40 * silk) * e;\n"
                    + "        cCol += float3(0.115, 0.270, 0.285) * caustic * 0.22 * e;\n"
                    + "        col = mix(oCol, cCol, skinMix);\n"
                    + "        float2 vp = (uv - 0.5) * float2(1.08, 0.94);\n"
                    + "        float vig = 1.0 - smoothstep(0.36, 1.0, dot(vp, vp) * 1.40) * 0.28;\n"
                    + "        col *= vig;\n"
                    + "        float3 shockTint = mix(float3(0.48, 0.62, 0.92), float3(0.28, 0.80, 0.78), skinMix);\n"
                    + "        col += shockTint * shockGlow * 0.42;\n"
                    + "    }\n"
                    + "    float n1 = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);\n"
                    + "    float n2 = fract(sin(dot(fragCoord + float2(17.1, 31.7), float2(39.346, 11.135))) * 24634.6345);\n"
                    + "    col += (n1 + n2 - 1.0) * 0.0085;\n"
                    + "    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);\n"
                    + "}\n";

    private static BitmapShader cachedGrainShader;

    private final float dp;
    private final ImageView staticBackdrop;
    private final TextureView textureView;
    private final OpticalAtmosphereOverlayView atmosphereOverlay;

    private final SensorManager sensorManager;
    private final Sensor rotationSensor;
    private final PowerManager powerManager;
    private final Matrix transformMatrix = new Matrix();

    private MediaPlayer mediaPlayer;
    private Surface videoSurface;
    private SurfaceTexture availableSurfaceTexture;

    private int activeTheme = THEME_TITANIUM;
    private boolean liveEnabled = true;
    private boolean gyroParallaxEnabled = true;
    private boolean hostResumed = false;
    private boolean playerPrepared = false;
    private boolean sensorRegistered = false;
    private boolean powerSaveReceiverRegistered = false;
    private boolean batterySaverActive = false;

    private int videoWidth = 720;
    private int videoHeight = 1280;

    private boolean hasRefOrientation = false;
    private float refPitch = 0f;
    private float refRoll = 0f;
    private float targetTiltX = 0f;
    private float targetTiltY = 0f;
    private float smoothTiltX = 0f;
    private float smoothTiltY = 0f;
    private float targetEnergy = 1.0f;
    private float smoothEnergy = 1.0f;
    private final float[] rotMatrix = new float[9];
    private final float[] orientAngles = new float[3];

    private final BroadcastReceiver powerSaveReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshBatterySaverState();
        }
    };

    public CinematicVideoBgView(Context context) {
        super(context);
        this.dp = context.getResources().getDisplayMetrics().density;
        setBackgroundColor(EliteUiComponents.COL_BG);

        powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        batterySaverActive = readBatterySaverNow();

        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor rot = null;
        if (sensorManager != null) {
            rot = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (rot == null) {
                rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            }
        }
        rotationSensor = rot;

        // Layer 0: Crisp static frame loaded lazily ONLY when a video backdrop theme is active
        staticBackdrop = new ImageView(context);
        staticBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        staticBackdrop.setScaleX(PARALLAX_OVERSCAN);
        staticBackdrop.setScaleY(PARALLAX_OVERSCAN);
        staticBackdrop.setVisibility(View.GONE);
        addView(staticBackdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 1: Sharp hardware-decoded 30fps ambient loop for optional video themes
        textureView = new TextureView(context);
        textureView.setAlpha(0f);
        textureView.setVisibility(View.GONE);
        textureView.setSurfaceTextureListener(this);
        addView(textureView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 2: AGSL Liquid Titanium GPU shader / cinema scrim + vignette + grain + shockwave
        atmosphereOverlay = new OpticalAtmosphereOverlayView(context);
        addView(atmosphereOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public static BitmapShader getSharedOpticalGrainShader() {
        if (cachedGrainShader == null) {
            final int size = 64;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            int[] pixels = new int[size * size];
            int seed = 0x51A7F3;
            for (int i = 0; i < pixels.length; i++) {
                seed = seed * 1664525 + 1013904223;
                int v = (seed >>> 24) & 0xFF;
                int alpha = ((seed >>> 16) & 0x07) + 3; // 3..10 (~1.2%..3.9%, mean ~2.6%)
                pixels[i] = (alpha << 24) | (v << 16) | (v << 8) | v;
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size);
            cachedGrainShader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return cachedGrainShader;
    }

    private boolean readBatterySaverNow() {
        try {
            return powerManager != null && powerManager.isPowerSaveMode();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isBatterySaverPausingLive() {
        return batterySaverActive;
    }

    private boolean isEffectiveLiveActive() {
        return liveEnabled && !batterySaverActive && activeTheme != THEME_STUDIO_MATTE;
    }

    private void refreshBatterySaverState() {
        boolean nowSaver = readBatterySaverNow();
        if (nowSaver == batterySaverActive) {
            return;
        }
        batterySaverActive = nowSaver;
        applyCurrentVisualMode();
    }

    public int getBackgroundTheme() {
        return activeTheme;
    }

    public void setBackgroundTheme(int theme) {
        int clamped = (theme == THEME_SILK || theme == THEME_ASTROLABE || theme == THEME_TITANIUM)
                ? theme
                : THEME_STUDIO_MATTE;
        this.activeTheme = clamped;
        applyCurrentVisualMode();
    }

    public boolean isLiveVideoEnabled() {
        return isEffectiveLiveActive();
    }

    public void setActiveEnergy(boolean masterActive) {
        targetEnergy = masterActive ? 1.0f : 0.16f;
        if (!isEffectiveLiveActive()) {
            smoothEnergy = targetEnergy;
        }
        atmosphereOverlay.invalidate();
    }

    public void triggerShockwave(float normX, float normY) {
        atmosphereOverlay.launchShockwave(normX, normY);
    }

    public void setGyroParallaxEnabled(boolean enabled) {
        this.gyroParallaxEnabled = enabled;
        if (!enabled || !isEffectiveLiveActive()) {
            unregisterParallaxSensor();
            resetParallaxTransform();
        } else if (hostResumed) {
            registerParallaxSensor();
        }
    }

    public void setLiveVideoEnabled(boolean enabled) {
        this.liveEnabled = enabled;
        this.targetEnergy = enabled ? 1.0f : 0.16f;
        if (!enabled) {
            this.smoothEnergy = this.targetEnergy;
        }
        applyCurrentVisualMode();
    }

    private void applyCurrentVisualMode() {
        if (BuildFlavor.IS_LITE && (activeTheme == THEME_ASTROLABE || activeTheme == THEME_SILK)) {
            activeTheme = THEME_TITANIUM;
        }
        boolean useMatte = (activeTheme == THEME_STUDIO_MATTE) || batterySaverActive;
        boolean useTitanium = (!useMatte && activeTheme == THEME_TITANIUM);
        boolean useVideo = (!useMatte && (activeTheme == THEME_ASTROLABE || activeTheme == THEME_SILK));

        if (useMatte || useTitanium) {
            releasePlayer();
            staticBackdrop.setVisibility(View.GONE);
            textureView.animate().cancel();
            textureView.setAlpha(0f);
            textureView.setVisibility(View.GONE);
            if (useTitanium && liveEnabled && hostResumed) {
                registerParallaxSensor();
                atmosphereOverlay.setAnimating(true);
            } else {
                unregisterParallaxSensor();
                atmosphereOverlay.setAnimating(false);
            }
            atmosphereOverlay.invalidate();
            return;
        }

        if (useVideo) {
            int staticRes = BuildFlavor.IS_LITE ? 0 : getResources().getIdentifier(
                    activeTheme == THEME_ASTROLABE ? "bg_astrolabe_static" : "bg_space_static",
                    "drawable",
                    getContext().getPackageName()
            );
            if (staticRes == 0) {
                staticBackdrop.setVisibility(View.GONE);
                textureView.setVisibility(View.GONE);
                releasePlayer();
                activeTheme = THEME_TITANIUM;
                atmosphereOverlay.setVisibility(View.VISIBLE);
                atmosphereOverlay.invalidate();
                return;
            }
            staticBackdrop.setVisibility(View.VISIBLE);
            try {
                staticBackdrop.setImageResource(staticRes);
            } catch (Throwable ignored) {
            }
            if (!liveEnabled) {
                releasePlayer();
                unregisterParallaxSensor();
                atmosphereOverlay.setAnimating(false);
                resetParallaxTransform();
                textureView.animate().cancel();
                textureView.animate().alpha(0f).setDuration(200L).start();
            } else if (hostResumed) {
                textureView.setVisibility(View.VISIBLE);
                textureView.animate().cancel();
                textureView.setAlpha(0f);
                registerParallaxSensor();
                atmosphereOverlay.setAnimating(true);
                SurfaceTexture st = availableSurfaceTexture;
                if (st == null && textureView.isAvailable()) {
                    st = textureView.getSurfaceTexture();
                    availableSurfaceTexture = st;
                }
                if (st != null) {
                    startFreshPlayer(st);
                }
            }
            atmosphereOverlay.invalidate();
        }
    }

    public void onHostResume() {
        hostResumed = true;
        batterySaverActive = readBatterySaverNow();
        registerPowerSaveReceiver();
        if (isEffectiveLiveActive()) {
            if (activeTheme == THEME_TITANIUM) {
                staticBackdrop.setVisibility(View.GONE);
                textureView.setVisibility(View.GONE);
                registerParallaxSensor();
                atmosphereOverlay.setAnimating(true);
            } else {
                staticBackdrop.setVisibility(View.VISIBLE);
                textureView.setVisibility(View.VISIBLE);
                registerParallaxSensor();
                atmosphereOverlay.setAnimating(true);
                ensurePlayingIfReady();
            }
        } else {
            applyCurrentVisualMode();
        }
    }

    public void onHostPause() {
        hostResumed = false;
        unregisterPowerSaveReceiver();
        unregisterParallaxSensor();
        atmosphereOverlay.setAnimating(false);
        if (mediaPlayer != null && playerPrepared) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public void onHostStop() {
        hostResumed = false;
        unregisterPowerSaveReceiver();
        unregisterParallaxSensor();
        atmosphereOverlay.setAnimating(false);
        releasePlayer();
        textureView.animate().cancel();
        textureView.setAlpha(0f);
    }

    public void onHostDestroy() {
        hostResumed = false;
        unregisterPowerSaveReceiver();
        unregisterParallaxSensor();
        atmosphereOverlay.releaseResources();
        releasePlayer();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onHostDestroy();
    }

    private void registerPowerSaveReceiver() {
        if (powerSaveReceiverRegistered) {
            return;
        }
        try {
            IntentFilter f = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                getContext().registerReceiver(powerSaveReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                getContext().registerReceiver(powerSaveReceiver, f);
            }
            powerSaveReceiverRegistered = true;
        } catch (Throwable ignored) {
            powerSaveReceiverRegistered = false;
        }
    }

    private void unregisterPowerSaveReceiver() {
        if (!powerSaveReceiverRegistered) {
            return;
        }
        try {
            getContext().unregisterReceiver(powerSaveReceiver);
        } catch (Throwable ignored) {
        }
        powerSaveReceiverRegistered = false;
    }

    private void registerParallaxSensor() {
        if (!gyroParallaxEnabled || sensorRegistered || sensorManager == null || rotationSensor == null) {
            return;
        }
        hasRefOrientation = false;
        try {
            // SENSOR_DELAY_UI (~16 Hz) is silky smooth after LPF and avoids 200Hz sensor wakeups
            sensorRegistered = sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        } catch (Throwable ignored) {
            sensorRegistered = false;
        }
    }

    private void unregisterParallaxSensor() {
        if (sensorRegistered && sensorManager != null) {
            try {
                sensorManager.unregisterListener(this);
            } catch (Throwable ignored) {
            }
        }
        sensorRegistered = false;
        hasRefOrientation = false;
    }

    private void resetParallaxTransform() {
        targetTiltX = 0f;
        targetTiltY = 0f;
        smoothTiltX = 0f;
        smoothTiltY = 0f;
        staticBackdrop.setTranslationX(0f);
        staticBackdrop.setTranslationY(0f);
        applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || !isEffectiveLiveActive() || !hostResumed) {
            return;
        }
        try {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values);
            SensorManager.getOrientation(rotMatrix, orientAngles);
            float pitch = orientAngles[1];
            float roll = orientAngles[2];
            if (!hasRefOrientation) {
                refPitch = pitch;
                refRoll = roll;
                hasRefOrientation = true;
                return;
            }
            refPitch += (pitch - refPitch) * 0.015f;
            refRoll += (roll - refRoll) * 0.015f;

            float dRoll = clamp((roll - refRoll) * 2.2f, -1f, 1f);
            float dPitch = clamp((pitch - refPitch) * 2.2f, -1f, 1f);
            targetTiltX = -dRoll;
            targetTiltY = dPitch;
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private long lastTitaniumDrawMs = 0L;

    private void stepParallax() {
        if (!isEffectiveLiveActive()) {
            return;
        }
        float dE = targetEnergy - smoothEnergy;
        boolean energyMoving = Math.abs(dE) > 0.002f;
        if (energyMoving) {
            smoothEnergy += dE * 0.08f;
        } else {
            smoothEnergy = targetEnergy;
        }

        float dx = targetTiltX - smoothTiltX;
        float dy = targetTiltY - smoothTiltY;
        boolean tiltMoved = gyroParallaxEnabled && (Math.abs(dx) > 0.0015f || Math.abs(dy) > 0.0015f);
        if (tiltMoved) {
            smoothTiltX += dx * 0.085f;
            smoothTiltY += dy * 0.085f;
        }

        if (activeTheme == THEME_TITANIUM) {
            long nowMs = SystemClock.uptimeMillis();
            boolean interactiveMotion = tiltMoved || energyMoving || atmosphereOverlay.isShockwaveActive();
            // Full 60-120 FPS during tilt/shockwave; calm 30 FPS (~33ms) during idle ambient silk flow (3-4x less CPU/GPU)
            if (interactiveMotion || (nowMs - lastTitaniumDrawMs) >= 33L) {
                lastTitaniumDrawMs = nowMs;
                atmosphereOverlay.invalidate();
            }
            return;
        }

        // On video themes, skip redundant matrix/overlay redraws completely when device is at rest!
        if (tiltMoved) {
            float maxShiftX = 18f * dp;
            float maxShiftY = 16f * dp;
            staticBackdrop.setTranslationX(smoothTiltX * maxShiftX);
            staticBackdrop.setTranslationY(smoothTiltY * maxShiftY);
            applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        availableSurfaceTexture = surface;
        applyCenterCropTransform(width, height);
        if (isEffectiveLiveActive() && hostResumed && activeTheme != THEME_TITANIUM) {
            ensurePlayingIfReady();
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        applyCenterCropTransform(width, height);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        availableSurfaceTexture = null;
        releasePlayer();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
    }

    private void ensurePlayingIfReady() {
        if (!isEffectiveLiveActive() || !hostResumed || activeTheme == THEME_TITANIUM) {
            return;
        }
        SurfaceTexture st = availableSurfaceTexture;
        if (st == null && textureView.isAvailable()) {
            st = textureView.getSurfaceTexture();
            availableSurfaceTexture = st;
        }
        if (st == null) {
            return;
        }

        if (mediaPlayer != null) {
            if (playerPrepared) {
                try {
                    if (!mediaPlayer.isPlaying()) {
                        mediaPlayer.start();
                    }
                    if (textureView.getAlpha() < 0.99f) {
                        textureView.animate().alpha(1f).setDuration(260L).start();
                    }
                } catch (Throwable ignored) {
                    releasePlayer();
                    startFreshPlayer(st);
                }
            }
            return;
        }

        startFreshPlayer(st);
    }

    private void startFreshPlayer(SurfaceTexture surfaceTexture) {
        if (BuildFlavor.IS_LITE) {
            return;
        }
        releasePlayer();
        AssetFileDescriptor afd = null;
        try {
            int rawRes = getResources().getIdentifier(
                    (activeTheme == THEME_ASTROLABE) ? "kai_astrolabe_bg" : "kai_space_bg",
                    "raw",
                    getContext().getPackageName()
            );
            if (rawRes == 0) {
                return;
            }
            afd = getResources().openRawResourceFd(rawRes);
            if (afd == null) {
                return;
            }
            final MediaPlayer mp = new MediaPlayer();
            videoSurface = new Surface(surfaceTexture);
            mp.setSurface(videoSurface);
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);

            mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(MediaPlayer player, int width, int height) {
                    if (width > 0 && height > 0) {
                        videoWidth = width;
                        videoHeight = height;
                        applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
                    }
                }
            });

            mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                @Override
                public boolean onInfo(MediaPlayer player, int what, int extra) {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        if (isEffectiveLiveActive() && hostResumed) {
                            textureView.animate().cancel();
                            textureView.animate().alpha(1f).setDuration(420L).start();
                        }
                    }
                    return false;
                }
            });

            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer player) {
                    if (player != mediaPlayer) {
                        try {
                            player.release();
                        } catch (Throwable ignored) {
                        }
                        return;
                    }
                    playerPrepared = true;
                    int vw = player.getVideoWidth();
                    int vh = player.getVideoHeight();
                    if (vw > 0 && vh > 0) {
                        videoWidth = vw;
                        videoHeight = vh;
                    }
                    applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
                    if (isEffectiveLiveActive() && hostResumed) {
                        try {
                            player.setVolume(0f, 0f);
                            player.start();
                            textureView.animate().cancel();
                            textureView.animate().alpha(1f).setDuration(420L).start();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });

            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer player, int what, int extra) {
                    releasePlayer();
                    textureView.setAlpha(0f);
                    return true;
                }
            });

            mediaPlayer = mp;
            mp.prepareAsync();
        } catch (Throwable ignored) {
            releasePlayer();
            textureView.setAlpha(0f);
        } finally {
            if (afd != null) {
                try {
                    afd.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void releasePlayer() {
        playerPrepared = false;
        MediaPlayer mp = mediaPlayer;
        mediaPlayer = null;
        if (mp != null) {
            try {
                if (mp.isPlaying()) {
                    mp.stop();
                }
            } catch (Throwable ignored) {
            }
            try {
                mp.setSurface(null);
            } catch (Throwable ignored) {
            }
            try {
                mp.reset();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
        }
        Surface s = videoSurface;
        videoSurface = null;
        if (s != null) {
            try {
                s.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyCenterCropTransform(int viewW, int viewH) {
        if (viewW <= 0 || viewH <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        float viewRatio = (float) viewW / (float) viewH;
        float videoRatio = (float) videoWidth / (float) videoHeight;

        float scaleX = PARALLAX_OVERSCAN;
        float scaleY = PARALLAX_OVERSCAN;
        if (videoRatio > viewRatio) {
            scaleX = (videoRatio / viewRatio) * PARALLAX_OVERSCAN;
        } else {
            scaleY = (viewRatio / videoRatio) * PARALLAX_OVERSCAN;
        }

        float maxShiftX = 18f * dp;
        float maxShiftY = 16f * dp;

        transformMatrix.reset();
        transformMatrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f);
        transformMatrix.postTranslate(smoothTiltX * maxShiftX, smoothTiltY * maxShiftY);
        textureView.setTransform(transformMatrix);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Multi-layer GPU AGSL Liquid Titanium renderer (API 33+) + smooth Canvas obsidian fallback
     * + optical cinema scrim/vignette for HEVC video themes + interactive reactor shockwave.
     */
    private final class OpticalAtmosphereOverlayView extends View {
        private final Paint verticalScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint radialVignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint matteStudioPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint titaniumFallbackA = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint titaniumFallbackB = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint agslPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint();
        private final Paint shockwavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private RuntimeShader titaniumShader;
        private boolean agslReady = false;
        private long animStartMs = SystemClock.uptimeMillis();
        private float shaderTimeSec = 0f;

        private ValueAnimator ticker;
        private ValueAnimator shockAnim;
        private float shockProgress = -1f;
        private float shockNormX = 0.5f;
        private float shockNormY = 0.34f;

        OpticalAtmosphereOverlayView(Context context) {
            super(context);
            shockwavePaint.setStyle(Paint.Style.STROKE);
            grainPaint.setShader(getSharedOpticalGrainShader());
            grainPaint.setFilterBitmap(false);
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    titaniumShader = new RuntimeShader(TITANIUM_AGSL_SHADER);
                    agslPaint.setShader(titaniumShader);
                    agslReady = true;
                } catch (Throwable ignored) {
                    titaniumShader = null;
                    agslReady = false;
                }
            }
        }

        void setAnimating(boolean run) {
            if (run) {
                animStartMs = SystemClock.uptimeMillis() - (long) (shaderTimeSec * 1000f);
                if (ticker == null) {
                    ticker = ValueAnimator.ofFloat(0f, 1f);
                    ticker.setDuration(1000L);
                    ticker.setRepeatCount(ValueAnimator.INFINITE);
                    ticker.setInterpolator(new LinearInterpolator());
                    ticker.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                        @Override
                        public void onAnimationUpdate(ValueAnimator animation) {
                            shaderTimeSec = ((SystemClock.uptimeMillis() - animStartMs) * 0.001f) % 3600f;
                            stepParallax();
                        }
                    });
                    ticker.start();
                } else if (ticker.isPaused()) {
                    ticker.resume();
                }
            } else {
                if (ticker != null) {
                    ticker.cancel();
                    ticker = null;
                }
                if (shockAnim != null) {
                    shockAnim.cancel();
                    shockAnim = null;
                }
                shockProgress = -1f;
                invalidate();
            }
        }

        boolean isShockwaveActive() {
            return shockProgress >= 0f && shockProgress < 1f;
        }

        void launchShockwave(float normX, float normY) {
            shockNormX = normX;
            shockNormY = normY;
            if (shockAnim != null) {
                shockAnim.cancel();
            }
            shockAnim = ValueAnimator.ofFloat(0f, 1f);
            shockAnim.setDuration(720L);
            shockAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.7f));
            shockAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    shockProgress = (Float) animation.getAnimatedValue();
                    if (shockProgress >= 0.999f) {
                        shockProgress = -1f;
                    }
                    invalidate();
                }
            });
            shockAnim.start();
        }

        void releaseResources() {
            setAnimating(false);
            agslPaint.setShader(null);
            titaniumShader = null;
            agslReady = false;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) {
                return;
            }
            int style = EliteUiComponents.getActiveResolvedStyle();
            int baseBg = (style == UiShellTheme.RESOLVED_COLOR17) ? 0x0004080B
                    : (style == UiShellTheme.RESOLVED_ORIGIN7 ? 0x0005060A : 0x00080A0F);
            // Layered vertical optical veil for video themes
            verticalScrimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{0xDF000000 | baseBg, 0x54000000 | baseBg, 0x66000000 | baseBg, 0xEE000000 | baseBg},
                    new float[]{0f, 0.24f, 0.72f, 1f},
                    Shader.TileMode.CLAMP
            ));
            radialVignettePaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.36f, Math.max(w, h) * 0.65f,
                    new int[]{0x18000000 | baseBg, 0x4A000000 | baseBg, 0xAE000000 | baseBg},
                    new float[]{0f, 0.54f, 1f},
                    Shader.TileMode.CLAMP
            ));
            if (style == UiShellTheme.RESOLVED_CLASSIC) {
                matteStudioPaint.setShader(new RadialGradient(
                        w * 0.5f, h * 0.14f, Math.max(w, h) * 0.72f,
                        new int[]{0xFF131826, 0xFF0A0D14, 0xFF06080D},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                ));
                auraPaint.setShader(new RadialGradient(
                        w * 0.5f, h * 0.26f, w * 0.60f,
                        new int[]{0x1E3B82F6, 0x0A67E8F9, 0x0006080D},
                        new float[]{0f, 0.46f, 1f},
                        Shader.TileMode.CLAMP
                ));
                titaniumFallbackA.setShader(new RadialGradient(
                        w * 0.80f, h * 0.20f, Math.max(w, h) * 0.56f,
                        new int[]{0x4A5B95FF, 0x1E67E8F9, 0x0006080D},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP
                ));
                titaniumFallbackB.setShader(new RadialGradient(
                        w * 0.18f, h * 0.78f, Math.max(w, h) * 0.54f,
                        new int[]{0x3C8EA9D8, 0x183B82F6, 0x0006080D},
                        new float[]{0f, 0.50f, 1f},
                        Shader.TileMode.CLAMP
                ));
            } else {
                boolean isColor = (style == UiShellTheme.RESOLVED_COLOR17);
                matteStudioPaint.setShader(new LinearGradient(
                        0f, 0f, w * 0.25f, h,
                        isColor
                                ? new int[]{0xFF07141A, 0xFF050B0F, 0xFF04070A}
                                : new int[]{0xFF090D1B, 0xFF060811, 0xFF05060A},
                        new float[]{0f, 0.42f, 1f},
                        Shader.TileMode.CLAMP
                ));
                auraPaint.setShader(new RadialGradient(
                        w * 0.54f, h * 0.12f, Math.max(w, h) * 0.48f,
                        isColor
                                ? new int[]{0x2814B8A6, 0x1038BDF8, 0x0004080B}
                                : new int[]{0x2C5B7BFF, 0x127C62F5, 0x0005060A},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP
                ));
                titaniumFallbackA.setShader(new RadialGradient(
                        w * 0.54f, h * 0.12f, Math.max(w, h) * 0.50f,
                        isColor
                                ? new int[]{0x3214B8A6, 0x1438BDF8, 0x0004080B}
                                : new int[]{0x385B7BFF, 0x167C62F5, 0x0005060A},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP
                ));
                titaniumFallbackB.setShader(new RadialGradient(
                        w * 0.20f, h * 0.24f, Math.max(w, h) * 0.44f,
                        isColor
                                ? new int[]{0x2438BDF8, 0x0E0D9488, 0x0004080B}
                                : new int[]{0x287B61FF, 0x104A72E8, 0x0005060A},
                        new float[]{0f, 0.50f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }

            boolean useMatte = (activeTheme == THEME_STUDIO_MATTE) || batterySaverActive;
            if (useMatte) {
                canvas.drawRect(0f, 0f, w, h, matteStudioPaint);
                canvas.drawRect(0f, 0f, w, h, auraPaint);
                canvas.drawRect(0f, 0f, w, h, grainPaint);
                drawCanvasShockwave(canvas, w, h);
                return;
            }

            if (activeTheme == THEME_TITANIUM) {
                if (Build.VERSION.SDK_INT >= 33 && agslReady && titaniumShader != null) {
                    try {
                        titaniumShader.setFloatUniform("uRes", (float) w, (float) h);
                        titaniumShader.setFloatUniform("uTime", liveEnabled ? shaderTimeSec : 0.8f);
                        titaniumShader.setFloatUniform("uTilt", smoothTiltX, smoothTiltY);
                        titaniumShader.setFloatUniform("uEnergy", smoothEnergy);
                        titaniumShader.setFloatUniform("uRenderMode", (float) EliteUiComponents.getActiveResolvedStyle());
                        titaniumShader.setFloatUniform("uShockPos", shockNormX, shockNormY);
                        titaniumShader.setFloatUniform("uShockProg", shockProgress);
                        canvas.drawRect(0f, 0f, w, h, agslPaint);
                        return;
                    } catch (Throwable ignored) {
                        agslReady = false;
                    }
                }
                // Silky multi-layer Canvas fallback for Android 11-12 (API 30-32)
                canvas.drawRect(0f, 0f, w, h, matteStudioPaint);
                canvas.save();
                float sx = (float) Math.sin(shaderTimeSec * 0.35f) * (20f * dp) + smoothTiltX * (16f * dp);
                float sy = (float) Math.cos(shaderTimeSec * 0.28f) * (16f * dp) + smoothTiltY * (14f * dp);
                canvas.translate(sx, sy);
                canvas.drawRect(-w * 0.15f, -h * 0.15f, w * 1.15f, h * 1.15f, titaniumFallbackA);
                canvas.restore();
                canvas.save();
                canvas.translate(-sx * 0.8f, -sy * 0.8f);
                canvas.drawRect(-w * 0.15f, -h * 0.15f, w * 1.15f, h * 1.15f, titaniumFallbackB);
                canvas.restore();
                canvas.drawRect(0f, 0f, w, h, grainPaint);
                drawCanvasShockwave(canvas, w, h);
                return;
            }

            // Video themes (THEME_ASTROLABE / THEME_SILK): crisp cinema scrim + zero artificial dots
            canvas.drawRect(0f, 0f, w, h, radialVignettePaint);
            canvas.drawRect(0f, 0f, w, h, verticalScrimPaint);
            canvas.drawRect(0f, 0f, w, h, grainPaint);
            drawCanvasShockwave(canvas, w, h);
        }

        private void drawCanvasShockwave(Canvas canvas, int w, int h) {
            if (shockProgress >= 0f && shockProgress < 1f) {
                float cx = w * shockNormX;
                float cy = h * shockNormY;
                float maxR = Math.max(w, h) * 0.44f;
                float curR = (26f * dp) + maxR * shockProgress;
                float fade = (1f - shockProgress) * (1f - shockProgress);
                shockwavePaint.setStrokeWidth(1.8f * dp);
                shockwavePaint.setColor(((int) (fade * 145f) << 24) | 0x0067E8F9);
                canvas.drawCircle(cx, cy, curR, shockwavePaint);
            }
        }
    }
}
