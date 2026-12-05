package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Spatial Titanium & Optical Obsidian atmospheric backdrop:
 *  0) Crisp live optical cosmic scene ON by default (THEME_ASTROLABE), with optional
 *     THEME_SILK (Gargantua) and explicit battery-saver THEME_STUDIO_MATTE.
 *  1) Zero grey-blur wash: sharp volumetric video depth paired with a multi-layer
 *     cinema scrim (deepening top bar & bottom dock while breathing in the viewport center).
 *  2) Procedural 64x64 monochrome optical micro-grain BitmapShader (~2.8% opacity) that
 *     completely eliminates OLED gradient banding across dark obsidian tones.
 *  3) Smooth 3D gyroscope parallax + strict pause/release in onHostPause/onHostStop.
 */
public final class CinematicVideoBgView extends FrameLayout
        implements TextureView.SurfaceTextureListener, SensorEventListener {

    public static final int THEME_SILK = 0;
    public static final int THEME_ASTROLABE = 1;
    public static final int THEME_STUDIO_MATTE = 2;
    public static final int THEME_NEBULA = 3;

    private static final float PARALLAX_OVERSCAN = 1.09f;

    private static BitmapShader cachedGrainShader;

    private final float dp;
    private final ImageView staticBackdrop;
    private final TextureView textureView;
    private final OpticalAtmosphereOverlayView atmosphereOverlay;

    private final SensorManager sensorManager;
    private final Sensor rotationSensor;

    private MediaPlayer mediaPlayer;
    private Surface videoSurface;
    private SurfaceTexture availableSurfaceTexture;

    private int activeTheme = THEME_ASTROLABE;
    private boolean liveEnabled = true;
    private boolean gyroParallaxEnabled = true;
    private boolean hostResumed = false;
    private boolean playerPrepared = false;
    private boolean sensorRegistered = false;

    private int videoWidth = 720;
    private int videoHeight = 1280;

    private boolean hasRefOrientation = false;
    private float refPitch = 0f;
    private float refRoll = 0f;
    private float targetTiltX = 0f;
    private float targetTiltY = 0f;
    private float smoothTiltX = 0f;
    private float smoothTiltY = 0f;
    private final float[] rotMatrix = new float[9];
    private final float[] orientAngles = new float[3];

    public CinematicVideoBgView(Context context) {
        super(context);
        this.dp = context.getResources().getDisplayMetrics().density;
        setBackgroundColor(EliteUiComponents.COL_BG);

        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor rot = null;
        if (sensorManager != null) {
            rot = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (rot == null) {
                rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            }
        }
        rotationSensor = rot;

        // Layer 0: Crisp static frame shown immediately during cold boot (zero flash)
        staticBackdrop = new ImageView(context);
        staticBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        staticBackdrop.setScaleX(PARALLAX_OVERSCAN);
        staticBackdrop.setScaleY(PARALLAX_OVERSCAN);
        try {
            staticBackdrop.setImageResource(R.drawable.bg_astrolabe_static);
        } catch (Throwable ignored) {
        }
        addView(staticBackdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 1: Sharp hardware-decoded 30fps ambient loop (no muddying RenderEffect blur)
        textureView = new TextureView(context);
        textureView.setAlpha(0f);
        textureView.setSurfaceTextureListener(this);
        addView(textureView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 2: Multi-layer optical scrim + vignette + 64x64 anti-banding grain + shockwave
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
                // Subtle ~2.8% monochrome grain (white/silver speckle) to prevent OLED banding
                int alpha = ((seed >>> 16) & 0x07) + 3; // 3..10 (~1.2%..3.9%, mean ~2.6%)
                pixels[i] = (alpha << 24) | (v << 16) | (v << 8) | v;
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size);
            cachedGrainShader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return cachedGrainShader;
    }

    public int getBackgroundTheme() {
        return activeTheme;
    }

    public void setBackgroundTheme(int theme) {
        int clamped = (theme == THEME_SILK || theme == THEME_ASTROLABE || theme == THEME_NEBULA)
                ? theme
                : THEME_STUDIO_MATTE;
        this.activeTheme = clamped;
        if (clamped == THEME_STUDIO_MATTE || clamped == THEME_NEBULA) {
            releasePlayer();
            staticBackdrop.setVisibility(View.GONE);
            textureView.setVisibility(View.GONE);
            if (clamped == THEME_NEBULA && liveEnabled && hostResumed) {
                registerParallaxSensor();
                atmosphereOverlay.setAnimating(true);
            } else {
                unregisterParallaxSensor();
                atmosphereOverlay.setAnimating(false);
            }
            atmosphereOverlay.invalidate();
            return;
        }
        staticBackdrop.setVisibility(View.VISIBLE);
        try {
            staticBackdrop.setImageResource(
                    clamped == THEME_ASTROLABE ? R.drawable.bg_astrolabe_static : R.drawable.bg_space_static
            );
        } catch (Throwable ignored) {
        }
        if (liveEnabled && hostResumed) {
            textureView.setVisibility(View.VISIBLE);
            textureView.animate().cancel();
            textureView.setAlpha(0f);
            SurfaceTexture st = availableSurfaceTexture;
            if (st == null && textureView.isAvailable()) {
                st = textureView.getSurfaceTexture();
                availableSurfaceTexture = st;
            }
            if (st != null) {
                startFreshPlayer(st);
            }
            atmosphereOverlay.setAnimating(true);
        }
        atmosphereOverlay.invalidate();
    }

    public boolean isLiveVideoEnabled() {
        return liveEnabled && activeTheme != THEME_STUDIO_MATTE;
    }

    public void triggerShockwave(float normX, float normY) {
        atmosphereOverlay.launchShockwave(normX, normY);
    }

    public void setGyroParallaxEnabled(boolean enabled) {
        this.gyroParallaxEnabled = enabled;
        if (!enabled || activeTheme == THEME_STUDIO_MATTE) {
            unregisterParallaxSensor();
            resetParallaxTransform();
        } else if (liveEnabled && hostResumed) {
            registerParallaxSensor();
        }
    }

    public void setLiveVideoEnabled(boolean enabled) {
        this.liveEnabled = enabled;
        if (!enabled || activeTheme == THEME_STUDIO_MATTE) {
            releasePlayer();
            unregisterParallaxSensor();
            atmosphereOverlay.setAnimating(false);
            resetParallaxTransform();
            textureView.animate().cancel();
            textureView.animate().alpha(0f).setDuration(200L).start();
            if (activeTheme == THEME_STUDIO_MATTE) {
                staticBackdrop.setVisibility(View.GONE);
                textureView.setVisibility(View.GONE);
            }
        } else if (hostResumed) {
            if (activeTheme == THEME_NEBULA) {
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
        }
        atmosphereOverlay.invalidate();
    }

    public void onHostResume() {
        hostResumed = true;
        if (liveEnabled && activeTheme != THEME_STUDIO_MATTE) {
            if (activeTheme == THEME_NEBULA) {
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
            atmosphereOverlay.setAnimating(false);
        }
    }

    public void onHostPause() {
        hostResumed = false;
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
        unregisterParallaxSensor();
        atmosphereOverlay.setAnimating(false);
        releasePlayer();
        textureView.animate().cancel();
        textureView.setAlpha(0f);
    }

    public void onHostDestroy() {
        hostResumed = false;
        unregisterParallaxSensor();
        atmosphereOverlay.setAnimating(false);
        releasePlayer();
    }

    private void registerParallaxSensor() {
        if (!gyroParallaxEnabled || sensorRegistered || sensorManager == null || rotationSensor == null) {
            return;
        }
        hasRefOrientation = false;
        try {
            sensorRegistered = sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME);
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
        if (event == null || !liveEnabled || !hostResumed) {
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
            refPitch += (pitch - refPitch) * 0.008f;
            refRoll += (roll - refRoll) * 0.008f;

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

    private void stepParallax() {
        if (!liveEnabled || activeTheme == THEME_STUDIO_MATTE) {
            return;
        }
        smoothTiltX += (targetTiltX - smoothTiltX) * 0.085f;
        smoothTiltY += (targetTiltY - smoothTiltY) * 0.085f;

        if (activeTheme == THEME_NEBULA) {
            atmosphereOverlay.invalidate();
            return;
        }
        float maxShiftX = 18f * dp;
        float maxShiftY = 16f * dp;
        staticBackdrop.setTranslationX(smoothTiltX * maxShiftX);
        staticBackdrop.setTranslationY(smoothTiltY * maxShiftY);
        applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
        atmosphereOverlay.invalidate();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        availableSurfaceTexture = surface;
        applyCenterCropTransform(width, height);
        if (liveEnabled && hostResumed && activeTheme != THEME_STUDIO_MATTE) {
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
        if (!liveEnabled || !hostResumed || activeTheme == THEME_STUDIO_MATTE || activeTheme == THEME_NEBULA) {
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
        releasePlayer();
        AssetFileDescriptor afd = null;
        try {
            int rawRes = (activeTheme == THEME_ASTROLABE) ? R.raw.kai_astrolabe_bg : R.raw.kai_space_bg;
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
                        if (liveEnabled && hostResumed) {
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
                    if (liveEnabled && hostResumed) {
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

        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f);
        matrix.postTranslate(smoothTiltX * maxShiftX, smoothTiltY * maxShiftY);
        textureView.setTransform(matrix);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Multi-layer cinema vignette + edge depth scrim + anti-banding 64x64 micro-grain
     * + optical pulse ripple on reactor activation.
     */
    private final class OpticalAtmosphereOverlayView extends View {
        private final Paint verticalScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint radialVignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint matteStudioPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint nebulaDeepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint nebulaEmeraldPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint();
        private final Paint shockwavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private static final int STAR_COUNT = 34;
        private final float[] starX = new float[STAR_COUNT];
        private final float[] starY = new float[STAR_COUNT];
        private final float[] starSize = new float[STAR_COUNT];
        private final float[] starPhase = new float[STAR_COUNT];
        private float driftPhase = 0f;

        private ValueAnimator ticker;
        private ValueAnimator shockAnim;
        private float shockProgress = -1f;
        private float shockNormX = 0.5f;
        private float shockNormY = 0.34f;

        OpticalAtmosphereOverlayView(Context context) {
            super(context);
            shockwavePaint.setStyle(Paint.Style.STROKE);
            starPaint.setStyle(Paint.Style.FILL);
            grainPaint.setShader(getSharedOpticalGrainShader());
            grainPaint.setFilterBitmap(false);
            int s = 0x39E2B1;
            for (int i = 0; i < STAR_COUNT; i++) {
                s = s * 1664525 + 1013904223;
                starX[i] = ((s >>> 16) & 0x3FF) / 1024f;
                s = s * 1664525 + 1013904223;
                starY[i] = ((s >>> 16) & 0x3FF) / 1024f;
                starSize[i] = (0.75f + (i % 4) * 0.42f) * dp;
                starPhase[i] = (i * 0.37f) % 6.283f;
            }
        }

        void setAnimating(boolean run) {
            if (run) {
                if (ticker == null) {
                    ticker = ValueAnimator.ofFloat(0f, 1f);
                    ticker.setDuration(1000L);
                    ticker.setRepeatCount(ValueAnimator.INFINITE);
                    ticker.setInterpolator(new LinearInterpolator());
                    ticker.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                        @Override
                        public void onAnimationUpdate(ValueAnimator animation) {
                            driftPhase = (driftPhase + 0.025f) % 6.28318f;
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

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) {
                return;
            }
            // Layered vertical optical veil: preserves crystal depth in the middle while securing crisp contrast under top bar, captions & bottom dock
            verticalScrimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{0xDF080A0F, 0x62080A0F, 0x72080A0F, 0xF0080A0F},
                    new float[]{0f, 0.24f, 0.72f, 1f},
                    Shader.TileMode.CLAMP
            ));
            // Subtle radial perimeter vignette leaving a breathable optical window over the cosmic flow
            radialVignettePaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.36f, Math.max(w, h) * 0.65f,
                    new int[]{0x22080A0F, 0x58080A0F, 0xB4080A0F},
                    new float[]{0f, 0.54f, 1f},
                    Shader.TileMode.CLAMP
            ));
            // Battery-saver Studio Matte mode fallback
            matteStudioPaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.14f, Math.max(w, h) * 0.72f,
                    new int[]{0xFF131826, 0xFF0B0E15, 0xFF080A0F},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP
            ));
            auraPaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.30f, w * 0.58f,
                    new int[]{0x1E3B82F6, 0x0A67E8F9, 0x00080A0F},
                    new float[]{0f, 0.46f, 1f},
                    Shader.TileMode.CLAMP
            ));
            nebulaDeepPaint.setShader(new RadialGradient(
                    w * 0.24f, h * 0.26f, Math.max(w, h) * 0.58f,
                    new int[]{0x483B82F6, 0x1A67E8F9, 0x00080A0F},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP
            ));
            nebulaEmeraldPaint.setShader(new RadialGradient(
                    w * 0.78f, h * 0.62f, Math.max(w, h) * 0.54f,
                    new int[]{0x3832D583, 0x165B95FF, 0x00080A0F},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }

            if (activeTheme == THEME_STUDIO_MATTE) {
                canvas.drawRect(0f, 0f, w, h, matteStudioPaint);
                canvas.drawRect(0f, 0f, w, h, auraPaint);
            } else if (activeTheme == THEME_NEBULA) {
                canvas.drawRect(0f, 0f, w, h, matteStudioPaint);
                canvas.drawRect(0f, 0f, w, h, nebulaDeepPaint);
                canvas.drawRect(0f, 0f, w, h, nebulaEmeraldPaint);
            } else {
                canvas.drawRect(0f, 0f, w, h, radialVignettePaint);
                canvas.drawRect(0f, 0f, w, h, verticalScrimPaint);
            }

            // Twinkling multi-depth parallax starlight dust across all non-matte scenes
            if (activeTheme != THEME_STUDIO_MATTE && liveEnabled) {
                float pX = smoothTiltX * (14f * dp);
                float pY = smoothTiltY * (14f * dp);
                int maxAlpha = (activeTheme == THEME_NEBULA) ? 135 : 85;
                for (int i = 0; i < STAR_COUNT; i++) {
                    float depth = 0.45f + (i % 3) * 0.35f;
                    float sx = starX[i] * w + pX * depth;
                    float sy = starY[i] * h + pY * depth;
                    float tw = 0.45f + 0.55f * (float) Math.sin(driftPhase + starPhase[i]);
                    int a = Math.max(12, Math.round(maxAlpha * tw));
                    starPaint.setColor((a << 24) | ((i % 4 == 0) ? 0x67E8F9 : 0xDCEBFF));
                    canvas.drawCircle(sx, sy, starSize[i] * (0.8f + 0.25f * tw), starPaint);
                }
            }

            // Procedural 64x64 optical micro-grain prevents OLED gradient banding
            canvas.drawRect(0f, 0f, w, h, grainPaint);

            // Sapphire-cyan optical ripple on reactor press
            if (shockProgress >= 0f && shockProgress < 1f) {
                float cx = w * shockNormX;
                float cy = h * shockNormY;
                float maxR = Math.max(w, h) * 0.44f;
                float curR = (26f * dp) + maxR * shockProgress;
                float fade = (1f - shockProgress) * (1f - shockProgress);
                shockwavePaint.setStrokeWidth(1.8f * dp);
                shockwavePaint.setColor(((int) (fade * 140f) << 24) | 0x0067E8F9);
                canvas.drawCircle(cx, cy, curR, shockwavePaint);
            }
        }
    }
}
