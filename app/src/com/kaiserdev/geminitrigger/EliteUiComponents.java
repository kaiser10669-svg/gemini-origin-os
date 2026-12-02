package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Zero-dependency hardware-accelerated custom UI primitives in the KAI STUDIO / OriginOS 7 aesthetic:
 * - CosmicHeroOrbView: animated orbital rings, 4-point Gemini sparkles, and conic aurora medallion
 * - EliteToggleView: silky spring-animated pill switch with gradient active track
 * - VectorBadgeView: crisp custom Canvas vector icons inside tinted frosted squircles
 * - Tactile press physics helper for cards & buttons
 */
public final class EliteUiComponents {

    private EliteUiComponents() {
    }

    public static final int ICON_SPARKLE = 1;
    public static final int ICON_SEARCH_LENS = 2;
    public static final int ICON_CAMERA_LENS = 3;
    public static final int ICON_MIC_WAVE = 4;
    public static final int ICON_WALLET_CTS = 5;
    public static final int ICON_SPEAKER_TTS = 6;
    public static final int ICON_POWER = 7;
    public static final int ICON_SCAN_VTOUCH = 8;
    public static final int ICON_HAPTIC = 9;
    public static final int ICON_TILE_PLUS = 10;
    public static final int ICON_SHIELD_LOCK = 11;
    public static final int ICON_SHIZUKU_BOLT = 12;
    public static final int ICON_SLIDERS = 13;

    public static void attachPressPhysics(final View view, final float minScale) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                            .scaleX(minScale)
                            .scaleY(minScale)
                            .setDuration(110L)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(220L)
                            .setInterpolator(new OvershootInterpolator(1.6f))
                            .start();
                }
                return false;
            }
        });
    }

    public static GradientDrawable glassSurface(float density, int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusDp * density);
        gd.setStroke(Math.max(1, (int) (1.0f * density)), strokeColor);
        return gd;
    }

    public static GradientDrawable gradientSurface(float density, int[] colors, int strokeColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        gd.setCornerRadius(radiusDp * density);
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, (int) (1.0f * density)), strokeColor);
        }
        return gd;
    }

    /**
     * Animated KAI STUDIO x Gemini Hero Backdrop & Medallion.
     * Automatically pauses ValueAnimator when detached or invisible — 0% idle battery drain.
     */
    public static final class CosmicHeroOrbView extends View {
        private final float dp;
        private final Drawable appIcon;
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orbitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path starPath = new Path();
        private final Path iconClipPath = new Path();
        private final RectF iconRect = new RectF();
        private final RectF ringRect = new RectF();
        private final Matrix sweepMatrix = new Matrix();

        private SweepGradient sweepShader;
        private RadialGradient blueNebula;
        private RadialGradient violetNebula;
        private RadialGradient amberNebula;
        private float lastW = -1f;
        private float lastH = -1f;

        private float phase = 0f;
        private boolean serviceActive = true;
        private ValueAnimator animator;

        public CosmicHeroOrbView(Context context, Drawable iconDrawable) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.appIcon = iconDrawable;

            orbitPaint.setStyle(Paint.Style.STROKE);
            orbitPaint.setStrokeWidth(1.0f * dp);

            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(2.4f * dp);

            cardPaint.setStyle(Paint.Style.FILL);
            cardPaint.setColor(Color.parseColor("#0D1322"));

            starPaint.setStyle(Paint.Style.FILL);
        }

        public void setServiceActive(boolean active) {
            if (this.serviceActive != active) {
                this.serviceActive = active;
                lastW = -1f;
                invalidate();
            }
        }

        private void startAnimIfPossible() {
            if (animator != null && animator.isRunning()) {
                return;
            }
            if (getVisibility() != VISIBLE || !isAttachedToWindow()) {
                return;
            }
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(2600L);
            animator.setRepeatCount(0);
            animator.setInterpolator(new DecelerateInterpolator(1.4f));
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    phase = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            animator.start();
        }

        private void stopAnim() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startAnimIfPossible();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopAnim();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) {
                startAnimIfPossible();
            } else {
                stopAnim();
            }
        }

        private void rebuildShaders(float w, float h) {
            float cx = w * 0.5f;
            float cy = h * 0.50f;
            float maxR = Math.min(h * 0.47f, 82f * dp);
            blueNebula = new RadialGradient(
                    cx - 32f * dp,
                    cy - 8f * dp,
                    maxR,
                    new int[]{0x423B82F6, 0x162563EB, 0x0005070B},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            );
            violetNebula = new RadialGradient(
                    cx + 34f * dp,
                    cy + 8f * dp,
                    maxR,
                    new int[]{0x3E8B5CF6, 0x147C3AED, 0x0005070B},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP
            );
            amberNebula = new RadialGradient(
                    cx,
                    cy - 10f * dp,
                    maxR * 0.85f,
                    serviceActive
                            ? new int[]{0x2638BDF8, 0x0CF5A642, 0x0005070B}
                            : new int[]{0x38F59E0B, 0x12EF4444, 0x0005070B},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            );
            int[] ringColors = serviceActive
                    ? new int[]{0xFF38BDF8, 0xFF818CF8, 0xFFC084FC, 0xFFF5A642, 0xFF34D399, 0xFF38BDF8}
                    : new int[]{0xFFF59E0B, 0xFFEF4444, 0xFFFBBF24, 0xFFF59E0B};
            sweepShader = new SweepGradient(cx, cy, ringColors, null);
            lastW = w;
            lastH = h;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (w != lastW || h != lastH) {
                rebuildShaders(w, h);
            }

            float cx = w * 0.5f;
            float cy = h * 0.50f;
            float maxR = Math.min(h * 0.47f, 82f * dp);
            float pulse = (float) (0.95 + 0.05 * Math.sin(phase * Math.PI * 2.0));

            // 1. Soft cosmic nebulae (strictly contained inside view bounds — zero clipping seam)
            glowPaint.setShader(blueNebula);
            canvas.drawCircle(cx - 32f * dp, cy - 8f * dp, maxR * pulse, glowPaint);
            glowPaint.setShader(violetNebula);
            canvas.drawCircle(cx + 34f * dp, cy + 8f * dp, maxR * pulse, glowPaint);
            glowPaint.setShader(amberNebula);
            canvas.drawCircle(cx, cy - 10f * dp, maxR * 0.85f, glowPaint);

            // 2. Delicate KAI Studio orbital rings
            orbitPaint.setColor(0x2293C5FD);
            canvas.save();
            canvas.rotate(-14f + phase * 360f * 0.08f, cx, cy);
            iconRect.set(cx - 98f * dp, cy - 50f * dp, cx + 98f * dp, cy + 50f * dp);
            canvas.drawOval(iconRect, orbitPaint);
            canvas.restore();

            orbitPaint.setColor(0x1AF5A642);
            canvas.save();
            canvas.rotate(18f - phase * 360f * 0.06f, cx, cy);
            iconRect.set(cx - 114f * dp, cy - 40f * dp, cx + 114f * dp, cy + 40f * dp);
            canvas.drawOval(iconRect, orbitPaint);
            canvas.restore();

            // 3. Twinkling 4-point Gemini stars
            float twinkle1 = (float) (0.45 + 0.55 * Math.abs(Math.sin(phase * Math.PI * 2.0)));
            float twinkle2 = (float) (0.40 + 0.60 * Math.abs(Math.cos(phase * Math.PI * 2.0)));
            drawFourPointStar(canvas, cx - 80f * dp, cy - 28f * dp, 7.5f * dp, 0xFF60A5FA, twinkle1);
            drawFourPointStar(canvas, cx + 82f * dp, cy - 22f * dp, 6.0f * dp, 0xFFF5A642, twinkle2);
            drawFourPointStar(canvas, cx + 66f * dp, cy + 32f * dp, 5.0f * dp, 0xFFC084FC, twinkle1);
            drawFourPointStar(canvas, cx - 66f * dp, cy + 28f * dp, 4.5f * dp, 0xFF34D399, twinkle2);

            // 4. Medallion squircle + rotating conic aurora border
            float boxHalf = 46f * dp;
            float corner = 24f * dp;
            ringRect.set(cx - boxHalf, cy - boxHalf, cx + boxHalf, cy + boxHalf);
            canvas.drawRoundRect(ringRect, corner, corner, cardPaint);

            if (sweepShader != null) {
                sweepMatrix.reset();
                sweepMatrix.postRotate(phase * 360f, cx, cy);
                sweepShader.setLocalMatrix(sweepMatrix);
                ringPaint.setShader(sweepShader);
                RectF outerRing = new RectF(
                        ringRect.left - 1.5f * dp,
                        ringRect.top - 1.5f * dp,
                        ringRect.right + 1.5f * dp,
                        ringRect.bottom + 1.5f * dp
                );
                canvas.drawRoundRect(outerRing, corner + 1.5f * dp, corner + 1.5f * dp, ringPaint);
            }

            // 5. Crisp rounded-squircle clipped app icon inside medallion
            if (appIcon != null) {
                float pad = 5.5f * dp;
                iconRect.set(
                        ringRect.left + pad,
                        ringRect.top + pad,
                        ringRect.right - pad,
                        ringRect.bottom - pad
                );
                float innerCorner = 19f * dp;
                iconClipPath.reset();
                iconClipPath.addRoundRect(iconRect, innerCorner, innerCorner, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(iconClipPath);
                appIcon.setBounds(
                        (int) iconRect.left,
                        (int) iconRect.top,
                        (int) iconRect.right,
                        (int) iconRect.bottom
                );
                appIcon.draw(canvas);
                canvas.restore();
            }
        }

        private void drawFourPointStar(Canvas canvas, float x, float y, float r, int rgb, float alphaFactor) {
            int a = Math.min(255, Math.max(0, (int) (255f * alphaFactor)));
            starPaint.setColor((rgb & 0x00FFFFFF) | (a << 24));
            float inner = r * 0.26f;
            starPath.reset();
            starPath.moveTo(x, y - r);
            starPath.quadTo(x + inner, y - inner, x + r, y);
            starPath.quadTo(x + inner, y + inner, x, y + r);
            starPath.quadTo(x - inner, y + inner, x - r, y);
            starPath.quadTo(x - inner, y - inner, x, y - r);
            starPath.close();
            canvas.drawPath(starPath, starPaint);
        }
    }

    /**
     * Custom OriginOS 7 / iOS-grade animated gradient pill toggle.
     */
    public static final class EliteToggleView extends View {
        public interface OnToggleListener {
            void onToggle(boolean checked);
        }

        private final float dp;
        private final Paint trackOffPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackOnPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private boolean checked;
        private float progress;
        private ValueAnimator anim;
        private OnToggleListener listener;

        public EliteToggleView(Context context, boolean initialChecked) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.checked = initialChecked;
            this.progress = initialChecked ? 1f : 0f;

            trackOffPaint.setStyle(Paint.Style.FILL);
            trackOffPaint.setColor(0xFF1A2336);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(1.0f * dp);

            thumbPaint.setStyle(Paint.Style.FILL);
            thumbPaint.setColor(0xFFF8FAFC);

            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(0x38000000);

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
            anim.setDuration(210L);
            anim.setInterpolator(new OvershootInterpolator(1.3f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    progress = Math.max(0f, Math.min(1f, (Float) animation.getAnimatedValue()));
                    invalidate();
                }
            });
            anim.start();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = (int) (50f * dp);
            int h = (int) (28f * dp);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            trackOnPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{0xFF2563EB, 0xFF7C3AED},
                    null,
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = h * 0.5f;
            float inset = 1.0f * dp;
            rect.set(inset, inset, w - inset, h - inset);

            // Off track
            canvas.drawRoundRect(rect, r, r, trackOffPaint);

            // On gradient track with smooth alpha
            if (progress > 0.01f) {
                trackOnPaint.setAlpha((int) (255f * progress));
                canvas.drawRoundRect(rect, r, r, trackOnPaint);
            }

            // Rim border
            borderPaint.setColor(progress > 0.5f ? 0x5593C5FD : 0xFF2B3B59);
            canvas.drawRoundRect(rect, r, r, borderPaint);

            // Sliding thumb
            float pad = 3.2f * dp;
            float thumbR = (h - pad * 2f) * 0.5f;
            float startX = pad + thumbR;
            float endX = w - pad - thumbR;
            float cx = startX + (endX - startX) * progress;
            float cy = h * 0.5f;

            canvas.drawCircle(cx, cy + 1.0f * dp, thumbR, shadowPaint);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }
    }

    /**
     * Crisp vector icon inside a tinted rounded glass badge.
     */
    public static final class VectorBadgeView extends View {
        private final float dp;
        private final int iconType;
        private final int accentColor;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        public VectorBadgeView(Context context, int iconType, int accentColor, int sizeDp) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.iconType = iconType;
            this.accentColor = accentColor;
            this.sizePx = (int) (sizeDp * dp);

            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor((accentColor & 0x00FFFFFF) | 0x22000000);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(1.0f * dp);
            borderPaint.setColor((accentColor & 0x00FFFFFF) | 0x48000000);

            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeWidth(1.85f * dp);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
            iconPaint.setColor(accentColor);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(accentColor);
        }

        private final int sizePx;

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = w * 0.30f;
            rect.set(0.7f * dp, 0.7f * dp, w - 0.7f * dp, h - 0.7f * dp);
            canvas.drawRoundRect(rect, r, r, bgPaint);
            canvas.drawRoundRect(rect, r, r, borderPaint);

            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float s = w * 0.24f;

            switch (iconType) {
                case ICON_SPARKLE: {
                    float in = s * 0.28f;
                    path.reset();
                    path.moveTo(cx, cy - s * 1.15f);
                    path.quadTo(cx + in, cy - in, cx + s * 1.15f, cy);
                    path.quadTo(cx + in, cy + in, cx, cy + s * 1.15f);
                    path.quadTo(cx - in, cy + in, cx - s * 1.15f, cy);
                    path.quadTo(cx - in, cy - in, cx, cy - s * 1.15f);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                }
                case ICON_SEARCH_LENS: {
                    canvas.drawCircle(cx - s * 0.14f, cy - s * 0.14f, s * 0.78f, iconPaint);
                    canvas.drawLine(cx + s * 0.42f, cy + s * 0.42f, cx + s * 0.98f, cy + s * 0.98f, iconPaint);
                    canvas.drawCircle(cx - s * 0.14f, cy - s * 0.14f, s * 0.22f, fillPaint);
                    break;
                }
                case ICON_CAMERA_LENS: {
                    rect.set(cx - s, cy - s * 0.75f, cx + s, cy + s * 0.85f);
                    canvas.drawRoundRect(rect, s * 0.3f, s * 0.3f, iconPaint);
                    canvas.drawCircle(cx, cy + s * 0.06f, s * 0.38f, iconPaint);
                    canvas.drawLine(cx - s * 0.38f, cy - s * 0.98f, cx + s * 0.38f, cy - s * 0.98f, iconPaint);
                    break;
                }
                case ICON_MIC_WAVE: {
                    rect.set(cx - s * 0.38f, cy - s * 0.95f, cx + s * 0.38f, cy + s * 0.2f);
                    canvas.drawRoundRect(rect, s * 0.38f, s * 0.38f, iconPaint);
                    rect.set(cx - s * 0.76f, cy - s * 0.55f, cx + s * 0.76f, cy + s * 0.58f);
                    canvas.drawArc(rect, 0f, 180f, false, iconPaint);
                    canvas.drawLine(cx, cy + s * 0.58f, cx, cy + s * 1.0f, iconPaint);
                    break;
                }
                case ICON_WALLET_CTS: {
                    rect.set(cx - s * 1.0f, cy - s * 0.68f, cx + s * 1.0f, cy + s * 0.68f);
                    canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, iconPaint);
                    canvas.drawLine(cx - s * 1.0f, cy - s * 0.18f, cx + s * 1.0f, cy - s * 0.18f, iconPaint);
                    canvas.drawCircle(cx + s * 0.5f, cy + s * 0.22f, s * 0.18f, fillPaint);
                    break;
                }
                case ICON_SPEAKER_TTS: {
                    path.reset();
                    path.moveTo(cx - s * 0.88f, cy - s * 0.34f);
                    path.lineTo(cx - s * 0.42f, cy - s * 0.34f);
                    path.lineTo(cx + s * 0.12f, cy - s * 0.82f);
                    path.lineTo(cx + s * 0.12f, cy + s * 0.82f);
                    path.lineTo(cx - s * 0.42f, cy + s * 0.34f);
                    path.lineTo(cx - s * 0.88f, cy + s * 0.34f);
                    path.close();
                    canvas.drawPath(path, iconPaint);
                    rect.set(cx - s * 0.1f, cy - s * 0.55f, cx + s * 0.65f, cy + s * 0.55f);
                    canvas.drawArc(rect, -48f, 96f, false, iconPaint);
                    rect.set(cx - s * 0.3f, cy - s * 0.92f, cx + s * 1.02f, cy + s * 0.92f);
                    canvas.drawArc(rect, -48f, 96f, false, iconPaint);
                    break;
                }
                case ICON_POWER: {
                    rect.set(cx - s * 0.86f, cy - s * 0.78f, cx + s * 0.86f, cy + s * 0.94f);
                    canvas.drawArc(rect, -52f, 284f, false, iconPaint);
                    canvas.drawLine(cx, cy - s * 1.02f, cx, cy - s * 0.08f, iconPaint);
                    break;
                }
                case ICON_SCAN_VTOUCH: {
                    float c = s * 0.92f;
                    float l = s * 0.42f;
                    // 4 viewfinder corners
                    canvas.drawLine(cx - c, cy - c, cx - c + l, cy - c, iconPaint);
                    canvas.drawLine(cx - c, cy - c, cx - c, cy - c + l, iconPaint);
                    canvas.drawLine(cx + c, cy - c, cx + c - l, cy - c, iconPaint);
                    canvas.drawLine(cx + c, cy - c, cx + c, cy - c + l, iconPaint);
                    canvas.drawLine(cx - c, cy + c, cx - c + l, cy + c, iconPaint);
                    canvas.drawLine(cx - c, cy + c, cx - c, cy + c - l, iconPaint);
                    canvas.drawLine(cx + c, cy + c, cx + c - l, cy + c, iconPaint);
                    canvas.drawLine(cx + c, cy + c, cx + c, cy + c - l, iconPaint);
                    canvas.drawCircle(cx, cy, s * 0.26f, fillPaint);
                    break;
                }
                case ICON_HAPTIC: {
                    canvas.drawLine(cx, cy - s * 0.85f, cx, cy + s * 0.85f, iconPaint);
                    canvas.drawLine(cx - s * 0.48f, cy - s * 0.52f, cx - s * 0.48f, cy + s * 0.52f, iconPaint);
                    canvas.drawLine(cx + s * 0.48f, cy - s * 0.52f, cx + s * 0.48f, cy + s * 0.52f, iconPaint);
                    canvas.drawLine(cx - s * 0.94f, cy - s * 0.24f, cx - s * 0.94f, cy + s * 0.24f, iconPaint);
                    canvas.drawLine(cx + s * 0.94f, cy - s * 0.24f, cx + s * 0.94f, cy + s * 0.24f, iconPaint);
                    break;
                }
                case ICON_TILE_PLUS: {
                    canvas.drawLine(cx - s * 0.85f, cy, cx + s * 0.85f, cy, iconPaint);
                    canvas.drawLine(cx, cy - s * 0.85f, cx, cy + s * 0.85f, iconPaint);
                    break;
                }
                case ICON_SHIELD_LOCK: {
                    path.reset();
                    path.moveTo(cx, cy - s * 1.0f);
                    path.lineTo(cx + s * 0.85f, cy - s * 0.62f);
                    path.lineTo(cx + s * 0.85f, cy + s * 0.1f);
                    path.quadTo(cx + s * 0.75f, cy + s * 0.78f, cx, cy + s * 1.05f);
                    path.quadTo(cx - s * 0.75f, cy + s * 0.78f, cx - s * 0.85f, cy + s * 0.1f);
                    path.lineTo(cx - s * 0.85f, cy - s * 0.62f);
                    path.close();
                    canvas.drawPath(path, iconPaint);
                    canvas.drawCircle(cx, cy, s * 0.22f, fillPaint);
                    break;
                }
                case ICON_SHIZUKU_BOLT: {
                    path.reset();
                    path.moveTo(cx + s * 0.18f, cy - s * 1.05f);
                    path.lineTo(cx - s * 0.68f, cy + s * 0.08f);
                    path.lineTo(cx + s * 0.04f, cy + s * 0.08f);
                    path.lineTo(cx - s * 0.18f, cy + s * 1.05f);
                    path.lineTo(cx + s * 0.68f, cy - s * 0.08f);
                    path.lineTo(cx - s * 0.04f, cy - s * 0.08f);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                }
                default: {
                    canvas.drawLine(cx - s * 0.85f, cy - s * 0.55f, cx + s * 0.85f, cy - s * 0.55f, iconPaint);
                    canvas.drawLine(cx - s * 0.85f, cy, cx + s * 0.85f, cy, iconPaint);
                    canvas.drawLine(cx - s * 0.85f, cy + s * 0.55f, cx + s * 0.85f, cy + s * 0.55f, iconPaint);
                    canvas.drawCircle(cx - s * 0.3f, cy - s * 0.55f, s * 0.22f, fillPaint);
                    canvas.drawCircle(cx + s * 0.35f, cy, s * 0.22f, fillPaint);
                    canvas.drawCircle(cx - s * 0.15f, cy + s * 0.55f, s * 0.22f, fillPaint);
                    break;
                }
            }
        }
    }
}
