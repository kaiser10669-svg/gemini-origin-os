package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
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
 * Flagship cosmic cinema backdrop with:
 *  0) High-contrast static golden Gargantua horizon fallback (zero flash on launch, 0% drain when paused).
 *  1) Hardware-decoded seamless 30fps TextureView video (0f volume, zero audio focus hijack)
 *     scaled 1.10x for fluid 3D gyroscope parallax depth when tilting the phone.
 *  2) Lightweight 60fps CosmicAtmosphereOverlayView rendering:
 *     - Open-center cinema vignette (lets the golden black hole glow cleanly through liquid glass)
 *     - 2-depth-layer drifting champagne-gold & platinum bokeh stardust responding to 3D tilt
 *     - Subtle breathing amber horizon aura behind the focal cockpit dial.
 *
 * Battery discipline: video decoder, gyroscope parallax sensor, and particle animator
 * pause immediately in onHostPause()/onHostStop() and release completely when disabled.
 */
public final class CinematicVideoBgView extends FrameLayout
        implements TextureView.SurfaceTextureListener, SensorEventListener {

    public static final int THEME_SILK = 0;
    public static final int THEME_ASTROLABE = 1;

    private static final float PARALLAX_OVERSCAN = 1.10f;

    private final float dp;
    private final ImageView staticBackdrop;
    private final TextureView textureView;
    private final CosmicAtmosphereOverlayView atmosphereOverlay;

    private final SensorManager sensorManager;
    private final Sensor rotationSensor;

    private MediaPlayer mediaPlayer;
    private Surface videoSurface;
    private SurfaceTexture availableSurfaceTexture;

    private int activeTheme = THEME_SILK;
    private boolean liveEnabled = true;
    private boolean gyroParallaxEnabled = true;
    private boolean hostResumed = false;
    private boolean playerPrepared = false;
    private boolean sensorRegistered = false;

    private int videoWidth = 720;
    private int videoHeight = 1280;

    // 3D parallax state (normalized -1..+1)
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

        // Layer 0: Crisp HDR golden Gargantua static horizon (instant paint + low-power mode)
        staticBackdrop = new ImageView(context);
        staticBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        staticBackdrop.setScaleX(PARALLAX_OVERSCAN);
        staticBackdrop.setScaleY(PARALLAX_OVERSCAN);
        try {
            staticBackdrop.setImageResource(R.drawable.bg_space_static);
        } catch (Throwable ignored) {
        }
        addView(staticBackdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 1: Hardware-decoded looping TextureView with 3D parallax overscan
        textureView = new TextureView(context);
        textureView.setAlpha(0f);
        textureView.setSurfaceTextureListener(this);
        addView(textureView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 2: Open-center cinematic vignette + drifting 3D golden stardust + breathing aura
        atmosphereOverlay = new CosmicAtmosphereOverlayView(context);
        addView(atmosphereOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public int getBackgroundTheme() {
        return activeTheme;
    }

    public void setBackgroundTheme(int theme) {
        int clamped = (theme == THEME_ASTROLABE) ? THEME_ASTROLABE : THEME_SILK;
        if (this.activeTheme == clamped) {
            return;
        }
        this.activeTheme = clamped;
        try {
            staticBackdrop.setImageResource(
                    clamped == THEME_ASTROLABE ? R.drawable.bg_astrolabe_static : R.drawable.bg_space_static
            );
        } catch (Throwable ignored) {
        }
        if (liveEnabled && hostResumed) {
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
        }
    }

    public boolean isLiveVideoEnabled() {
        return liveEnabled;
    }

    /**
     * Triggers an expanding champagne-gold optical shockwave pulse across the live backdrop.
     */
    public void triggerShockwave(float normX, float normY) {
        atmosphereOverlay.launchShockwave(normX, normY);
    }

    public void setGyroParallaxEnabled(boolean enabled) {
        this.gyroParallaxEnabled = enabled;
        if (!enabled) {
            unregisterParallaxSensor();
            resetParallaxTransform();
        } else if (liveEnabled && hostResumed) {
            registerParallaxSensor();
        }
    }

    public void setLiveVideoEnabled(boolean enabled) {
        this.liveEnabled = enabled;
        if (!enabled) {
            releasePlayer();
            unregisterParallaxSensor();
            atmosphereOverlay.setAnimating(false);
            resetParallaxTransform();
            textureView.animate().cancel();
            textureView.animate().alpha(0f).setDuration(240L).start();
        } else if (hostResumed) {
            registerParallaxSensor();
            atmosphereOverlay.setAnimating(true);
            ensurePlayingIfReady();
        }
    }

    public void onHostResume() {
        hostResumed = true;
        if (liveEnabled) {
            registerParallaxSensor();
            atmosphereOverlay.setAnimating(true);
            ensurePlayingIfReady();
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
            // Gently recenter reference so prolonged holding at a new angle feels natural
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
        if (!liveEnabled) {
            return;
        }
        smoothTiltX += (targetTiltX - smoothTiltX) * 0.085f;
        smoothTiltY += (targetTiltY - smoothTiltY) * 0.085f;

        float maxShiftX = 20f * dp;
        float maxShiftY = 18f * dp;
        float tx = smoothTiltX * maxShiftX;
        float ty = smoothTiltY * maxShiftY;

        staticBackdrop.setTranslationX(tx);
        staticBackdrop.setTranslationY(ty);
        applyCenterCropTransform(textureView.getWidth(), textureView.getHeight());
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        availableSurfaceTexture = surface;
        applyCenterCropTransform(width, height);
        if (liveEnabled && hostResumed) {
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
        if (!liveEnabled || !hostResumed) {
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

        float maxShiftX = 20f * dp;
        float maxShiftY = 18f * dp;

        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f);
        matrix.postTranslate(smoothTiltX * maxShiftX, smoothTiltY * maxShiftY);
        textureView.setTransform(matrix);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Multi-layer cinema vignette + 2-depth-plane drifting golden stardust bokeh + breathing aura.
     */
    private final class CosmicAtmosphereOverlayView extends View {
        private static final int STAR_COUNT = 34;

        private final Paint verticalScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint radialVignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shockwavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final float[] sx = new float[STAR_COUNT];
        private final float[] sy = new float[STAR_COUNT];
        private final float[] sr = new float[STAR_COUNT];
        private final float[] speed = new float[STAR_COUNT];
        private final float[] phase = new float[STAR_COUNT];
        private final float[] depth = new float[STAR_COUNT];
        private final boolean[] gold = new boolean[STAR_COUNT];

        private ValueAnimator ticker;
        private ValueAnimator shockAnim;
        private float shockProgress = -1f;
        private float shockNormX = 0.5f;
        private float shockNormY = 0.36f;
        private float timeSec = 0f;
        private long lastTickMs = 0L;

        CosmicAtmosphereOverlayView(Context context) {
            super(context);
            starCorePaint.setStyle(Paint.Style.FILL);
            starHaloPaint.setStyle(Paint.Style.FILL);
            shockwavePaint.setStyle(Paint.Style.STROKE);

            // Deterministic golden-ratio star distribution (zero jitter, organic density)
            for (int i = 0; i < STAR_COUNT; i++) {
                boolean foreground = (i < 13);
                sx[i] = ((i * 0.6180339f) % 1f);
                sy[i] = ((i * 0.3819660f + 0.13f) % 1f);
                sr[i] = foreground ? (1.8f + (i % 4) * 0.55f) : (0.9f + (i % 3) * 0.35f);
                speed[i] = foreground ? (0.016f + (i % 5) * 0.003f) : (0.006f + (i % 4) * 0.002f);
                phase[i] = i * 1.37f;
                depth[i] = foreground ? 1.85f : 0.65f;
                gold[i] = (i % 3 != 0);
            }
        }

        void setAnimating(boolean run) {
            if (run) {
                if (ticker == null) {
                    lastTickMs = android.os.SystemClock.uptimeMillis();
                    ticker = ValueAnimator.ofFloat(0f, 1f);
                    ticker.setDuration(1000L);
                    ticker.setRepeatCount(ValueAnimator.INFINITE);
                    ticker.setInterpolator(new LinearInterpolator());
                    ticker.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                        @Override
                        public void onAnimationUpdate(ValueAnimator animation) {
                            long now = android.os.SystemClock.uptimeMillis();
                            float dt = Math.min(0.05f, Math.max(0.001f, (now - lastTickMs) / 1000f));
                            lastTickMs = now;
                            timeSec += dt;
                            stepParallax();
                            invalidate();
                        }
                    });
                    ticker.start();
                } else if (ticker.isPaused()) {
                    lastTickMs = android.os.SystemClock.uptimeMillis();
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
            // Open-center cinematic scrim: keeps 3D backdrop vivid while anchoring top bar & bottom dock cleanly
            verticalScrimPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{0xC8040508, 0x28040508, 0x32040508, 0xDE040508},
                    new float[]{0f, 0.19f, 0.74f, 1f},
                    Shader.TileMode.CLAMP
            ));
            // Gentle edge framing vignette
            radialVignettePaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.42f, Math.max(w, h) * 0.68f,
                    new int[]{0x08040508, 0x18040508, 0x6E040508},
                    new float[]{0f, 0.60f, 1f},
                    Shader.TileMode.CLAMP
            ));
            auraPaint.setShader(new RadialGradient(
                    w * 0.5f, h * 0.36f, w * 0.72f,
                    new int[]{0x20E5C47B, 0x0BE5C47B, 0x00E5C47B},
                    new float[]{0f, 0.48f, 1f},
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

            // 1. Open-center cinematic scrim & subtle corner vignette
            canvas.drawRect(0f, 0f, w, h, verticalScrimPaint);
            canvas.drawRect(0f, 0f, w, h, radialVignettePaint);

            // 2. Subtle breathing warm champagne-gold aura syncing video & glass UI
            float pulse = 0.72f + 0.28f * (float) Math.sin(timeSec * 0.75f);
            auraPaint.setAlpha((int) (255f * pulse));
            canvas.drawRect(0f, 0f, w, h, auraPaint);

            // 3. Drifting 3D-parallax stardust & soft bokeh motes (active when live background is ON)
            if (liveEnabled) {
                float pxShiftBase = smoothTiltX * 26f * dp;
                float pyShiftBase = smoothTiltY * 22f * dp;
                for (int i = 0; i < STAR_COUNT; i++) {
                    float yNorm = (sy[i] - timeSec * speed[i]) % 1f;
                    if (yNorm < 0f) yNorm += 1f;
                    float xDrift = (float) Math.sin(timeSec * 0.45f + phase[i]) * 0.015f;
                    float cx = ((sx[i] + xDrift + 1f) % 1f) * w + pxShiftBase * depth[i];
                    float cy = yNorm * h + pyShiftBase * depth[i];

                    float twinkle = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(timeSec * 1.4f + phase[i]));
                    // Fade softly near very top & bottom edges
                    float edgeFade = Math.min(1f, Math.min(yNorm * 6f, (1f - yNorm) * 6f));
                    float a = twinkle * edgeFade;

                    float r = sr[i] * dp;
                    int baseRgb = gold[i] ? 0x00F3D58D : 0x00E4ECFF;
                    starHaloPaint.setColor(((int) (a * 68f) << 24) | baseRgb);
                    canvas.drawCircle(cx, cy, r * 2.6f, starHaloPaint);

                    starCorePaint.setColor(((int) (a * 215f) << 24) | baseRgb);
                    canvas.drawCircle(cx, cy, r * 0.85f, starCorePaint);
                }
            }

            // 4. Interactive golden optical shockwave ring on dial / trigger press
            if (shockProgress >= 0f && shockProgress < 1f) {
                float cx = w * shockNormX;
                float cy = h * shockNormY;
                float maxR = Math.max(w, h) * 0.62f;
                float curR = (28f * dp) + maxR * shockProgress;
                float fade = (1f - shockProgress) * (1f - shockProgress);
                shockwavePaint.setStrokeWidth((14f * (1f - shockProgress) + 1.5f) * dp);
                shockwavePaint.setColor(((int) (fade * 145f) << 24) | 0x00F6D88E);
                canvas.drawCircle(cx, cy, curR, shockwavePaint);
                shockwavePaint.setStrokeWidth(2.0f * dp);
                shockwavePaint.setColor(((int) (fade * 220f) << 24) | 0x00FFF4D6);
                canvas.drawCircle(cx, cy, curR * 0.92f, shockwavePaint);
            }
        }
    }
}
