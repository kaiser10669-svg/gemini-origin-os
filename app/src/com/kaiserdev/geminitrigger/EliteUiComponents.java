package com.kaiserdev.geminitrigger;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Studio Ceramic Obsidian UI primitives (OriginOS 5 / Braun / Leica / Linear discipline):
 * - Calm matte obsidian surfaces, razor-thin 0.75dp hairlines, restrained Gemini Cobalt accent (#5B95FF).
 * - Zero gold neon, zero glossy card sheen, zero nested bordered boxes, zero decorative clutter.
 */
public final class EliteUiComponents {

    private EliteUiComponents() {
    }

    // Studio Ceramic Obsidian Palette (Anti-Slop Operate Mode)
    public static final int COL_BG = 0xFF0A0B0E;
    public static final int GLASS_LIGHT = 0;
    public static final int GLASS_BALANCED = 1;
    public static final int GLASS_CONTRAST = 2;

    public static int COL_SURFACE_TOP = 0xF413151C;
    public static int COL_SURFACE_BOT = 0xF413151C;
    public static int COL_HERO_TOP = 0xF6161922;
    public static int COL_HERO_BOT = 0xF613151C;
    public static final int COL_SOLID_SURFACE_TOP = 0xFF14171F;
    public static final int COL_SOLID_SURFACE_BOT = 0xFF14171F;
    public static int COL_WELL = 0xFF1B1F2A;
    public static final int COL_INK = 0xFFF4F6FA;
    public static final int COL_PLATINUM = 0xFFE6EAF2;
    public static final int COL_SECONDARY = 0xFF9AA3B5;
    public static final int COL_TERTIARY = 0xFF838CA1;
    public static final int COL_DIVIDER = 0x16FFFFFF;
    public static final int COL_ACCENT = 0xFF5B95FF;
    public static final int COL_ACCENT_SOFT = 0x205B95FF;
    public static final int COL_CTA_BG = 0xFFF4F6FA;
    public static final int COL_CTA_INK = 0xFF0A0B0E;
    // Semantic alias preserved for call-site compatibility (no yellow/gold slop!)
    public static final int COL_GOLD = COL_ACCENT;
    public static final int COL_LED_GREEN = 0xFF32D583;
    public static final int COL_LED_AMBER = 0xFFF5A524;
    public static final int COL_LED_RED = 0xFFF05252;

    public static void applyGlassPreset(int preset) {
        if (preset == GLASS_LIGHT) {
            COL_SURFACE_TOP = 0xD613151C;
            COL_SURFACE_BOT = 0xDA13151C;
            COL_HERO_TOP = 0xDC161922;
            COL_HERO_BOT = 0xDC13151C;
            COL_WELL = 0xE01B1F2A;
        } else if (preset == GLASS_CONTRAST) {
            COL_SURFACE_TOP = 0xFF14171F;
            COL_SURFACE_BOT = 0xFF14171F;
            COL_HERO_TOP = 0xFF181C26;
            COL_HERO_BOT = 0xFF14171F;
            COL_WELL = 0xFF1D222E;
        } else {
            COL_SURFACE_TOP = 0xF413151C;
            COL_SURFACE_BOT = 0xF413151C;
            COL_HERO_TOP = 0xF6161922;
            COL_HERO_BOT = 0xF613151C;
            COL_WELL = 0xFF1B1F2A;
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

    public static void attachPressPhysics(final View view, final float minScale) {
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                            .scaleX(minScale)
                            .scaleY(minScale)
                            .setDuration(95L)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(190L)
                            .setInterpolator(new DecelerateInterpolator(1.5f))
                            .start();
                }
                return false;
            }
        });
    }

    /**
     * Clean tonal matte surface with a crisp 0.75dp neutral hairline border.
     * Zero glossy top-sheen bars, zero loud gold gradient rims.
     */
    public static final class MachinedGlassDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int topFill;
        private final int botFill;
        private final int rimColor;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public MachinedGlassDrawable(float dp, float radiusDp, boolean accentRim) {
            this(
                    dp,
                    radiusDp,
                    COL_SURFACE_TOP,
                    COL_SURFACE_BOT,
                    accentRim ? 0x3C5B95FF : 0x18FFFFFF,
                    0x14FFFFFF,
                    0x14FFFFFF
            );
        }

        public MachinedGlassDrawable(float dp, float radiusDp,
                                     int topFill, int botFill,
                                     int topRim, int midRim, int botRim) {
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 0.75f * dp);
            this.topFill = topFill;
            this.botFill = botFill;
            // Tame any legacy gold/high-alpha rim passed by older call sites into a restrained hairline
            this.rimColor = sanitizeRim(topRim);

            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokePx);
            strokePaint.setColor(this.rimColor);
        }

        private static int sanitizeRim(int c) {
            int rgb = c & 0x00FFFFFF;
            int a = (c >>> 24) & 0xFF;
            if (a == 0) return 0x00000000;
            // Convert legacy champagne-gold rims to subtle cobalt accent hairline
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            if (r > 200 && g > 160 && b < 160) {
                return 0x3C5B95FF;
            }
            int cappedA = Math.min(a, 0x26);
            return (cappedA << 24) | rgb;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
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

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            if ((rimColor >>> 24) > 0) {
                canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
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
     * Minimalist geometric KAI Studio monogram (28dp) for the top header bar.
     */
    public static final class KaiMonogramView extends View {
        private final float dp;
        private final int sizePx;
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        public KaiMonogramView(Context context, int sizeDp) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);

            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(1.25f * dp);
            ringPaint.setColor(COL_PLATINUM);

            accentPaint.setStyle(Paint.Style.FILL);
            accentPaint.setColor(COL_GOLD);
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
            float r = getWidth() * 0.44f;

            // Outer precision circle
            ringPaint.setAlpha(90);
            canvas.drawCircle(cx, cy, r, ringPaint);

            // Tilted orbital ellipse
            ringPaint.setAlpha(210);
            canvas.save();
            canvas.rotate(-28f, cx, cy);
            oval.set(cx - r, cy - r * 0.46f, cx + r, cy + r * 0.46f);
            canvas.drawOval(oval, ringPaint);
            canvas.restore();

            // Warm gold core point
            canvas.drawCircle(cx, cy, 2.3f * dp, accentPaint);
        }
    }

    /**
     * Quiet hardware-grade Gemini voice actuator (Braun / Leica / OriginOS discipline).
     * Matte ceramic circular key, razor-thin precision rings, crisp 4-point Gemini star,
     * zero spinning decorative rings or loud golden watch ticks.
     */
    public static final class TactileTriggerDialView extends View {
        private final float dp;
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path starPath = new Path();

        private boolean serviceActive = true;
        private boolean pressedState = false;
        private float pressScale = 1f;
        private ValueAnimator pressAnim;

        public TactileTriggerDialView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;

            outerRingPaint.setStyle(Paint.Style.STROKE);
            outerRingPaint.setStrokeWidth(1.0f * dp);

            capPaint.setStyle(Paint.Style.FILL);
            capRimPaint.setStyle(Paint.Style.STROKE);
            capRimPaint.setStrokeWidth(1.0f * dp);

            innerRingPaint.setStyle(Paint.Style.STROKE);
            innerRingPaint.setStrokeWidth(0.75f * dp);
            innerRingPaint.setColor(0x12FFFFFF);

            starPaint.setStyle(Paint.Style.FILL);
            dotPaint.setStyle(Paint.Style.FILL);

            setClickable(true);
        }

        public void setServiceActive(boolean active) {
            if (this.serviceActive != active) {
                this.serviceActive = active;
                rebuildShaders(getWidth(), getHeight());
                invalidate();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (pressAnim != null) {
                pressAnim.cancel();
                pressAnim = null;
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
            pressAnim.setDuration(down ? 90L : 190L);
            pressAnim.setInterpolator(new DecelerateInterpolator(1.8f));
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
            rebuildShaders(w, h);
        }

        private void rebuildShaders(int w, int h) {
            if (w <= 0 || h <= 0) {
                return;
            }
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float minDim = Math.min(w, h);
            float haloR = minDim * 0.49f;

            haloPaint.setShader(new RadialGradient(
                    cx, cy, haloR,
                    serviceActive
                            ? new int[]{0x285B95FF, 0x0C5B95FF, 0x000A0B0E}
                            : new int[]{0x14FFFFFF, 0x05FFFFFF, 0x000A0B0E},
                    new float[]{0f, 0.58f, 1f},
                    Shader.TileMode.CLAMP
            ));

            float capR = minDim * 0.36f;
            capPaint.setShader(new LinearGradient(
                    cx, cy - capR, cx, cy + capR,
                    serviceActive ? 0xFF1E2433 : 0xFF171A22,
                    serviceActive ? 0xFF151924 : 0xFF12141B,
                    Shader.TileMode.CLAMP
            ));
            capRimPaint.setColor(serviceActive ? 0x4A5B95FF : 0x20FFFFFF);
            outerRingPaint.setColor(serviceActive ? 0x245B95FF : 0x12FFFFFF);
            starPaint.setColor(serviceActive ? COL_INK : 0xFF757E91);
            dotPaint.setColor(serviceActive ? COL_ACCENT : 0xFF525A6B);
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

            // 1. Calm radial cobalt/neutral ambient depth (no glowing halo ring)
            canvas.drawCircle(cx, cy, minDim * 0.49f, haloPaint);

            // 2. Precision outer hairline ring
            canvas.drawCircle(cx, cy, minDim * 0.43f, outerRingPaint);

            // 3. Tactile ceramic actuator cap
            canvas.save();
            canvas.scale(pressScale, pressScale, cx, cy);

            float capR = minDim * 0.36f;
            canvas.drawCircle(cx, cy, capR, capPaint);
            canvas.drawCircle(cx, cy, capR, capRimPaint);
            canvas.drawCircle(cx, cy, capR - 7f * dp, innerRingPaint);

            // 4. Clean sculpted 4-point Gemini star emblem
            float s = capR * 0.46f;
            float c = s * 0.16f;
            starPath.reset();
            starPath.moveTo(cx, cy - s);
            starPath.cubicTo(cx + c, cy - c, cx + c, cy - c, cx + s, cy);
            starPath.cubicTo(cx + c, cy + c, cx + c, cy + c, cx, cy + s);
            starPath.cubicTo(cx - c, cy + c, cx - c, cy + c, cx - s, cy);
            starPath.cubicTo(cx - c, cy - c, cx - c, cy - c, cx, cy - s);
            starPath.close();
            canvas.drawPath(starPath, starPaint);

            // Subtle cobalt micro-indicator dot at 12 o'clock on the precision bezel
            canvas.drawCircle(cx, cy - capR + 3.5f * dp, 2.0f * dp, dotPaint);

            canvas.restore();
        }
    }

    /**
     * Precision dark-mode pill switch:
     * OFF = matte graphite track (#242936) with steel thumb.
     * ON  = OriginOS / Gemini cobalt (#4C8DFF) with ceramic white thumb.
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
            offPaint.setColor(0xFF252A36);

            onPaint.setStyle(Paint.Style.FILL);
            onPaint.setColor(0xFF4C8DFF);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(0.75f * dp);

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
            anim.setDuration(180L);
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

            rimPaint.setColor(progress > 0.5f ? 0x30FFFFFF : 0x1AFFFFFF);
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

    /**
     * Borderless precision vector glyph on a whisper-soft circular tint.
     * Eliminates the "bordered box inside a bordered card" AI-slop habit.
     */
    public static final class MonochromeIconWell extends View {
        private final float dp;
        private final int sizePx;
        private int iconType;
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

            wellPaint.setStyle(Paint.Style.FILL);
            wellPaint.setColor(accentTint ? 0x1C5B95FF : 0x0EFFFFFF);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.55f * dp);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(accentTint ? COL_ACCENT : 0xFFD5DCE8);

            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(accentTint ? COL_ACCENT : 0xFFD5DCE8);
        }

        public void setIconState(int iconType, boolean accentTint) {
            this.iconType = iconType;
            wellPaint.setColor(accentTint ? 0x1C5B95FF : 0x0EFFFFFF);
            strokePaint.setColor(accentTint ? COL_ACCENT : 0xFFD5DCE8);
            dotPaint.setColor(accentTint ? COL_ACCENT : 0xFFD5DCE8);
            invalidate();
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

    public static void drawVectorGlyph(Canvas canvas, int iconType, float cx, float cy, float s,
                                       Paint strokePaint, Paint fillPaint, RectF rect, Path path) {
        switch (iconType) {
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
                            cx + cos * s * 0.65f,
                            cy + sin * s * 0.65f,
                            cx + cos * s * 0.95f,
                            cy + sin * s * 0.95f,
                            strokePaint
                    );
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
                // Precision tray + downward arrow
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
                // Phone body + rear-shell tap concentric waves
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
                // Bottom screen frame + long-press navigation bar pill
                rect.set(cx - s * 0.84f, cy - s * 0.86f, cx + s * 0.84f, cy + s * 0.86f);
                canvas.drawRoundRect(rect, s * 0.24f, s * 0.24f, strokePaint);
                canvas.drawLine(cx - s * 0.46f, cy + s * 0.48f, cx + s * 0.46f, cy + s * 0.48f, strokePaint);
                canvas.drawCircle(cx, cy - s * 0.08f, s * 0.22f, strokePaint);
                break;
            }
            case ICON_ENGINEERING: {
                // Hexagonal precision nut / micro-architecture core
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
                // Minimalist crisp 4-point star / zero-bloat clarity glyph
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
                // Faceted diamond / optical prism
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
                // Orbital OTA sync arcs + gold pulse dot
                rect.set(cx - s * 0.82f, cy - s * 0.82f, cx + s * 0.82f, cy + s * 0.82f);
                canvas.drawArc(rect, -60f, 130f, false, strokePaint);
                canvas.drawArc(rect, 120f, 130f, false, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.24f, fillPaint);
                break;
            }
            case ICON_BOOK_GUIDE: {
                // Open precision manual / book glyph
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
                // Precision laboratory Erlenmeyer flask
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
                // Cellular tower & radio signal arcs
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
                // Battery shell + lightning charge indicator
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
                // Edge-to-edge AMOLED display frame + diagonal sheen
                rect.set(cx - s * 0.64f, cy - s * 0.90f, cx + s * 0.64f, cy + s * 0.90f);
                canvas.drawRoundRect(rect, s * 0.20f, s * 0.20f, strokePaint);
                canvas.drawLine(cx - s * 0.32f, cy + s * 0.12f, cx + s * 0.22f, cy - s * 0.42f, strokePaint);
                canvas.drawLine(cx - s * 0.08f, cy + s * 0.38f, cx + s * 0.32f, cy - s * 0.02f, strokePaint);
                break;
            }
            case ICON_BROOM_TURBO: {
                // Turbo rocket / speed optimization chevron pair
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
                // Dual overlapping glass diamonds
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
                // Precision GNSS crosshair + orbital satellite ring
                canvas.drawCircle(cx, cy, s * 0.56f, strokePaint);
                canvas.drawCircle(cx, cy, s * 0.16f, fillPaint);
                canvas.drawLine(cx, cy - s * 0.94f, cx, cy - s * 0.56f, strokePaint);
                canvas.drawLine(cx, cy + s * 0.56f, cx, cy + s * 0.94f, strokePaint);
                canvas.drawLine(cx - s * 0.94f, cy, cx - s * 0.56f, cy, strokePaint);
                canvas.drawLine(cx + s * 0.56f, cy, cx + s * 0.94f, cy, strokePaint);
                break;
            }
            case ICON_CLOUD_DIAG: {
                // Cloud silhouette + diagnostic pulse dot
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
                // Shield with pause bars (auto-pause blacklist)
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
            default: {
                canvas.drawLine(cx - s * 0.85f, cy - s * 0.5f, cx + s * 0.85f, cy - s * 0.5f, strokePaint);
                canvas.drawLine(cx - s * 0.85f, cy, cx + s * 0.85f, cy, strokePaint);
                canvas.drawLine(cx - s * 0.85f, cy + s * 0.5f, cx + s * 0.85f, cy + s * 0.5f, strokePaint);
                break;
            }
        }
    }

    /**
     * Clean Floating Matte 4-Segment Navigation Dock (OriginOS 5 / Material 3 craft).
     * Zero gold rims, Manrope labels, smooth sliding matte pill indicator.
     */
    public static final class SegmentedDockView extends View {
        public interface OnTabSelectedListener {
            void onTabSelected(int index);
        }

        private final float dp;
        private final String[] labels = new String[]{"Пульт", "Жесты", "Лаб", "Система"};
        private final int[] icons = new int[]{ICON_TAB_COCKPIT, ICON_TAB_GESTURES, ICON_LAB_FLASK, ICON_TAB_SYSTEM};

        private final Paint shellFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shellRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pillRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF shellRect = new RectF();
        private final RectF pillRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final Path tmpPath = new Path();

        private int selectedIndex = 0;
        private float indicatorPos = 0f;
        private ValueAnimator slideAnim;
        private OnTabSelectedListener listener;

        public SegmentedDockView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;

            shellFill.setStyle(Paint.Style.FILL);
            shellFill.setColor(0xF613161E);

            shellRim.setStyle(Paint.Style.STROKE);
            shellRim.setStrokeWidth(0.75f * dp);
            shellRim.setColor(0x1CFFFFFF);

            pillFill.setStyle(Paint.Style.FILL);
            pillFill.setColor(0xFF212634);

            pillRim.setStyle(Paint.Style.STROKE);
            pillRim.setStrokeWidth(0.75f * dp);
            pillRim.setColor(0x1EFFFFFF);

            textPaint.setTypeface(AppTypography.medium(context));
            textPaint.setTextSize(10.5f * context.getResources().getDisplayMetrics().scaledDensity);
            textPaint.setTextAlign(Paint.Align.CENTER);

            iconStroke.setStyle(Paint.Style.STROKE);
            iconStroke.setStrokeWidth(1.5f * dp);
            iconStroke.setStrokeCap(Paint.Cap.ROUND);
            iconStroke.setStrokeJoin(Paint.Join.ROUND);

            iconFill.setStyle(Paint.Style.FILL);

            setElevation(8f * dp);
            setClickable(true);
        }

        public void setOnTabSelectedListener(OnTabSelectedListener l) {
            this.listener = l;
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
            if (!animate) {
                indicatorPos = index;
                invalidate();
                return;
            }
            slideAnim = ValueAnimator.ofFloat(indicatorPos, (float) index);
            slideAnim.setDuration(200L);
            slideAnim.setInterpolator(new DecelerateInterpolator(1.8f));
            slideAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    indicatorPos = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            slideAnim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float w = getWidth();
                int count = labels.length;
                if (w > 0 && count > 0) {
                    int idx = Math.min(count - 1, Math.max(0, (int) (event.getX() / (w / (float) count))));
                    if (idx != selectedIndex) {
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
            int h = (int) (58f * dp + 0.5f);
            setMeasuredDimension(w, h);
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
            shellRect.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
            canvas.drawRoundRect(shellRect, r, r, shellFill);
            canvas.drawRoundRect(shellRect, r, r, shellRim);

            float pad = 4.5f * dp;
            float segW = (w - pad * 2f) / (float) count;
            float pillLeft = pad + segW * indicatorPos;
            pillRect.set(pillLeft, pad, pillLeft + segW, h - pad);
            float pillR = pillRect.height() * 0.5f;

            canvas.drawRoundRect(pillRect, pillR, pillR, pillFill);
            canvas.drawRoundRect(pillRect, pillR, pillR, pillRim);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textBaselineOffset = -(fm.ascent + fm.descent) * 0.5f;

            for (int i = 0; i < count; i++) {
                float segCenter = pad + segW * (i + 0.5f);
                float dist = Math.min(1f, Math.abs(indicatorPos - i));
                boolean active = dist < 0.45f;
                int fg = active ? COL_INK : 0xFF8B94A8;
                int iconCol = active ? COL_ACCENT : 0xFF8B94A8;

                textPaint.setColor(fg);
                iconStroke.setColor(iconCol);
                iconFill.setColor(iconCol);

                float iconCy = h * 0.36f;
                float textCy = h * 0.74f;

                drawVectorGlyph(
                        canvas,
                        icons[i],
                        segCenter,
                        iconCy,
                        6.8f * dp,
                        iconStroke,
                        iconFill,
                        tmpRect,
                        tmpPath
                );
                canvas.drawText(labels[i], segCenter, textCy + textBaselineOffset, textPaint);
            }
        }
    }

    /**
     * Clean recessed segmented selector with matte elevated active pill & Manrope labels.
     */
    public static final class SegmentedChoiceView extends View {
        public interface OnChoiceSelectedListener {
            void onChoiceSelected(int index);
        }

        private final float dp;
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
            this.selectedIndex = Math.max(0, Math.min(labels.length - 1, initialIndex));
            this.indicatorPos = this.selectedIndex;

            trackFill.setStyle(Paint.Style.FILL);
            trackFill.setColor(0xFF0D0F15);

            trackRim.setStyle(Paint.Style.STROKE);
            trackRim.setStrokeWidth(0.75f * dp);
            trackRim.setColor(0x16FFFFFF);

            activeFill.setStyle(Paint.Style.FILL);
            activeFill.setColor(0xFF232836);

            activeRim.setStyle(Paint.Style.STROKE);
            activeRim.setStrokeWidth(0.75f * dp);
            activeRim.setColor(0x26FFFFFF);

            textPaint.setTypeface(AppTypography.semiBold(context));
            textPaint.setTextSize(11.8f * context.getResources().getDisplayMetrics().scaledDensity);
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
            int clamped = Math.max(0, Math.min(labels.length - 1, idx));
            if (clamped == selectedIndex && animate) {
                return;
            }
            selectedIndex = clamped;
            if (anim != null) {
                anim.cancel();
            }
            if (!animate) {
                indicatorPos = clamped;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(indicatorPos, (float) clamped);
            anim.setDuration(180L);
            anim.setInterpolator(new DecelerateInterpolator(1.7f));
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
            float pillLeft = pad + segW * indicatorPos;
            pillRect.set(pillLeft, pad, pillLeft + segW, h - pad);
            float pillR = 8.5f * dp;
            canvas.drawRoundRect(pillRect, pillR, pillR, activeFill);
            canvas.drawRoundRect(pillRect, pillR, pillR, activeRim);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baselineY = h * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            for (int i = 0; i < labels.length; i++) {
                boolean active = Math.abs(indicatorPos - i) < 0.45f;
                textPaint.setColor(active ? COL_INK : COL_SECONDARY);
                canvas.drawText(labels[i], pad + segW * (i + 0.5f), baselineY, textPaint);
            }
        }
    }

    /**
     * Precision matte range slider with OriginOS cobalt active fill & ceramic white thumb.
     */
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
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public PrecisionSliderView(Context context, int minVal, int maxVal, int step, int initialVal) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.minVal = minVal;
            this.maxVal = Math.max(minVal + 1, maxVal);
            this.step = Math.max(1, step);
            this.currentVal = snap(initialVal);

            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(0xFF252A36);

            activePaint.setStyle(Paint.Style.FILL);
            activePaint.setColor(COL_ACCENT);

            thumbOuter.setStyle(Paint.Style.FILL);
            thumbOuter.setColor(COL_INK);

            thumbInner.setStyle(Paint.Style.FILL);
            thumbInner.setColor(COL_ACCENT);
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
            float pad = 11f * dp;
            float usable = Math.max(1f, getWidth() - pad * 2f);
            float frac = Math.max(0f, Math.min(1f, (x - pad) / usable));
            int next = snap(Math.round(minVal + frac * (maxVal - minVal)));
            if (next != currentVal) {
                currentVal = next;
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
            float pad = 11f * dp;
            float cy = h * 0.5f;
            float trackH = 4f * dp;
            float left = pad;
            float right = w - pad;
            float frac = (float) (currentVal - minVal) / (float) (maxVal - minVal);
            float thumbX = left + (right - left) * frac;

            rect.set(left, cy - trackH * 0.5f, right, cy + trackH * 0.5f);
            canvas.drawRoundRect(rect, trackH, trackH, trackPaint);

            rect.set(left, cy - trackH * 0.5f, Math.max(left + trackH, thumbX), cy + trackH * 0.5f);
            canvas.drawRoundRect(rect, trackH, trackH, activePaint);

            float outerR = dragging ? 9.5f * dp : 8.0f * dp;
            float innerR = 3.2f * dp;
            canvas.drawCircle(thumbX, cy, outerR, thumbOuter);
            canvas.drawCircle(thumbX, cy, innerR, thumbInner);
        }
    }
}
