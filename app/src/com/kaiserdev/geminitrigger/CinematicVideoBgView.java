package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Hardware-decoded seamless looping cosmic video background built on TextureView
 * + native MediaPlayer (zero external AAR bloat, zero audio focus hijack).
 *
 * Layered architecture:
 *  0) Static cosmic fallback frame (bg_space_static) for instant first-frame paint
 *     and zero-power mode when the user pauses Live Background.
 *  1) TextureView with center-crop RESIZE_MODE_ZOOM matrix transform, infinite loop,
 *     0f volume, and smooth fade-in on first rendered video frame.
 *  2) Multi-stop deep obsidian scrim ensuring crisp readability of all UI controls.
 */
public final class CinematicVideoBgView extends FrameLayout implements TextureView.SurfaceTextureListener {

    private final ImageView staticBackdrop;
    private final TextureView textureView;

    private MediaPlayer mediaPlayer;
    private Surface videoSurface;
    private SurfaceTexture availableSurfaceTexture;

    private boolean liveEnabled = true;
    private boolean hostResumed = false;
    private boolean playerPrepared = false;
    private int videoWidth = 720;
    private int videoHeight = 1280;

    public CinematicVideoBgView(Context context) {
        super(context);
        setBackgroundColor(EliteUiComponents.COL_BG);

        // Layer 0: Static cosmic horizon frame (instant startup & low-power fallback)
        staticBackdrop = new ImageView(context);
        staticBackdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        try {
            staticBackdrop.setImageResource(R.drawable.bg_space_static);
        } catch (Throwable ignored) {
        }
        addView(staticBackdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 1: Hardware-decoded looping TextureView
        textureView = new TextureView(context);
        textureView.setAlpha(0f);
        textureView.setSurfaceTextureListener(this);
        addView(textureView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Layer 2: Cinematic obsidian vertical gradient scrim for high-contrast glassmorphism
        View scrim = new View(context);
        GradientDrawable scrimGrad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD007080A, 0x7607080A, 0x8607080A, 0xEA07080A}
        );
        scrim.setBackground(scrimGrad);
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public boolean isLiveVideoEnabled() {
        return liveEnabled;
    }

    public void setLiveVideoEnabled(boolean enabled) {
        this.liveEnabled = enabled;
        if (!enabled) {
            releasePlayer();
            textureView.animate().cancel();
            textureView.animate().alpha(0f).setDuration(220L).start();
        } else if (hostResumed) {
            ensurePlayingIfReady();
        }
    }

    public void onHostResume() {
        hostResumed = true;
        if (liveEnabled) {
            ensurePlayingIfReady();
        }
    }

    public void onHostPause() {
        hostResumed = false;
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
        // Completely release hardware codec when Activity moves off-screen
        releasePlayer();
        textureView.animate().cancel();
        textureView.setAlpha(0f);
    }

    public void onHostDestroy() {
        hostResumed = false;
        releasePlayer();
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
                        textureView.animate().alpha(1f).setDuration(240L).start();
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
            afd = getResources().openRawResourceFd(R.raw.kai_space_bg);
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
                            textureView.animate().alpha(1f).setDuration(360L).start();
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
                            textureView.animate().alpha(1f).setDuration(360L).start();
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

        float scaleX = 1f;
        float scaleY = 1f;
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio;
        } else {
            scaleY = viewRatio / videoRatio;
        }

        Matrix matrix = new Matrix();
        matrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f);
        textureView.setTransform(matrix);
    }
}
