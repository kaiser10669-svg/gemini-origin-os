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
 * Industrial luxury UI primitives (Leica / B&O / Nothing / Linear discipline):
 * - Strictly monochromatic obsidian, smoked glass, brushed platinum, and warm champagne gold (#D6B370).
 * - Zero rainbow gradients, zero emojis, zero decorative clutter.
 * - Real top-lit directional specular rim borders on every machined surface.
 */
public final class EliteUiComponents {

    private EliteUiComponents() {
    }

    // Strict Architectural Palette (High-Contrast Smoked Obsidian Glass over Vivid 3D Video Backdrop)
    public static final int COL_BG = 0xFF040508;
    public static final int GLASS_LIGHT = 0;
    public static final int GLASS_BALANCED = 1;
    public static final int GLASS_CONTRAST = 2;

    public static int COL_SURFACE_TOP = 0xC6080B13;
    public static int COL_SURFACE_BOT = 0xD405070C;
    public static int COL_HERO_TOP = 0xB0070A12;
    public static int COL_HERO_BOT = 0xC604060B;
    public static final int COL_SOLID_SURFACE_TOP = 0xF50E111A;
    public static final int COL_SOLID_SURFACE_BOT = 0xF806080E;
    public static int COL_WELL = 0xCE0F1320;
    public static final int COL_INK = 0xFFFFFFFF;
    public static final int COL_PLATINUM = 0xFFF3F6FC;
    public static final int COL_SECONDARY = 0xFFD8DFEB;
    public static final int COL_TERTIARY = 0xFFB0B9CC;
    public static final int COL_DIVIDER = 0x38FFFFFF;
    public static final int COL_GOLD = 0xFFF3D48E;
    public static final int COL_LED_GREEN = 0xFF2ECC71;
    public static final int COL_LED_AMBER = 0xFFF0B442;
    public static final int COL_LED_RED = 0xFFE85A5A;

    public static void applyGlassPreset(int preset) {
        if (preset == GLASS_LIGHT) {
            COL_SURFACE_TOP = 0x9C080B13;
            COL_SURFACE_BOT = 0xAE05070C;
            COL_HERO_TOP = 0x7E070A12;
            COL_HERO_BOT = 0x9604060B;
            COL_WELL = 0xB00F1320;
        } else if (preset == GLASS_CONTRAST) {
            COL_SURFACE_TOP = 0xE2080B13;
            COL_SURFACE_BOT = 0xEE05070C;
            COL_HERO_TOP = 0xD4070A12;
            COL_HERO_BOT = 0xE604060B;
            COL_WELL = 0xE40F1320;
        } else {
            COL_SURFACE_TOP = 0xC6080B13;
            COL_SURFACE_BOT = 0xD405070C;
            COL_HERO_TOP = 0xB0070A12;
            COL_HERO_BOT = 0xC604060B;
            COL_WELL = 0xCE0F1320;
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
     * Custom Drawable with liquid smoked-obsidian glass fill, subtle top specular sheen,
     * and directional diamond-cut rim highlight.
     */
    public static final class MachinedGlassDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int topFill;
        private final int botFill;
        private final int topRim;
        private final int midRim;
        private final int botRim;
        private final boolean goldSheen;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public MachinedGlassDrawable(float dp, float radiusDp, boolean goldAccentRim) {
            this(
                    dp,
                    radiusDp,
                    COL_SURFACE_TOP,
                    COL_SURFACE_BOT,
                    goldAccentRim ? 0x9CF5D892 : 0x58FFFFFF,
                    goldAccentRim ? 0x38E5C47E : 0x20FFFFFF,
                    0x12FFFFFF,
                    goldAccentRim
            );
        }

        public MachinedGlassDrawable(float dp, float radiusDp,
                                     int topFill, int botFill,
                                     int topRim, int midRim, int botRim) {
            this(dp, radiusDp, topFill, botFill, topRim, midRim, botRim, false);
        }

        private MachinedGlassDrawable(float dp, float radiusDp,
                                      int topFill, int botFill,
                                      int topRim, int midRim, int botRim,
                                      boolean goldSheen) {
            this.radiusPx = radiusDp * dp;
            this.strokePx = Math.max(1f, 1.1f * dp);
            this.topFill = topFill;
            this.botFill = botFill;
            this.topRim = topRim;
            this.midRim = midRim;
            this.botRim = botRim;
            this.goldSheen = goldSheen;

            fillPaint.setStyle(Paint.Style.FILL);
            sheenPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float h = Math.max(1f, rect.height());
            fillPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    topFill, botFill, Shader.TileMode.CLAMP
            ));
            sheenPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.top + h * 0.34f,
                    goldSheen ? 0x20E8C984 : 0x16FFFFFF,
                    0x00FFFFFF,
                    Shader.TileMode.CLAMP
            ));
            strokePaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.top + h,
                    new int[]{topRim, midRim, botRim},
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP
            ));
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheenPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            sheenPaint.setColorFilter(colorFilter);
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
     * Centerpiece Leica / B&O / Nothing-grade machined rotary actuator dial.
     * Pressing triggers Gemini Voice Overlay with physical compression & crisp haptic click.
     */
    public static final class TactileTriggerDialView extends View {
        private final float dp;
        private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint majorTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wellRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint capRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerHairlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orbitalSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint goldBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private boolean serviceActive = true;
        private boolean pressedState = false;
        private float introSweep = 1f;
        private float pressScale = 1f;
        private float orbitalAngle = 0f;
        private ValueAnimator introAnim;
        private ValueAnimator pressAnim;
        private ValueAnimator orbitalAnim;

        public TactileTriggerDialView(Context context) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;

            tickPaint.setStyle(Paint.Style.STROKE);
            tickPaint.setStrokeWidth(1.0f * dp);
            tickPaint.setStrokeCap(Paint.Cap.ROUND);
            tickPaint.setColor(0x48FFFFFF);

            majorTickPaint.setStyle(Paint.Style.STROKE);
            majorTickPaint.setStrokeWidth(1.45f * dp);
            majorTickPaint.setStrokeCap(Paint.Cap.ROUND);

            wellPaint.setStyle(Paint.Style.FILL);
            wellPaint.setColor(0xC006080E);

            wellRimPaint.setStyle(Paint.Style.STROKE);
            wellRimPaint.setStrokeWidth(1.1f * dp);
            wellRimPaint.setColor(0x42FFFFFF);

            capPaint.setStyle(Paint.Style.FILL);
            capRimPaint.setStyle(Paint.Style.STROKE);
            capRimPaint.setStrokeWidth(1.45f * dp);

            orbitalSheenPaint.setStyle(Paint.Style.STROKE);
            orbitalSheenPaint.setStrokeWidth(1.9f * dp);

            innerHairlinePaint.setStyle(Paint.Style.STROKE);
            innerHairlinePaint.setStrokeWidth(0.95f * dp);
            innerHairlinePaint.setColor(0x1EFFFFFF);

            glyphPaint.setStyle(Paint.Style.STROKE);
            glyphPaint.setStrokeWidth(2.4f * dp);
            glyphPaint.setStrokeCap(Paint.Cap.ROUND);
            glyphPaint.setColor(COL_INK);

            goldBarPaint.setStyle(Paint.Style.STROKE);
            goldBarPaint.setStrokeWidth(2.6f * dp);
            goldBarPaint.setStrokeCap(Paint.Cap.ROUND);
            goldBarPaint.setColor(COL_GOLD);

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
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (introAnim != null) {
                introAnim.cancel();
            }
            introSweep = 0f;
            introAnim = ValueAnimator.ofFloat(0f, 1f);
            introAnim.setDuration(900L);
            introAnim.setInterpolator(new DecelerateInterpolator(1.8f));
            introAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    introSweep = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            introAnim.start();

            if (orbitalAnim != null) {
                orbitalAnim.cancel();
            }
            orbitalAnim = ValueAnimator.ofFloat(0f, 360f);
            orbitalAnim.setDuration(8500L);
            orbitalAnim.setRepeatCount(ValueAnimator.INFINITE);
            orbitalAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            orbitalAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    orbitalAngle = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            orbitalAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (introAnim != null) {
                introAnim.cancel();
                introAnim = null;
            }
            if (pressAnim != null) {
                pressAnim.cancel();
                pressAnim = null;
            }
            if (orbitalAnim != null) {
                orbitalAnim.cancel();
                orbitalAnim = null;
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
            pressAnim = ValueAnimator.ofFloat(pressScale, down ? 0.955f : 1.0f);
            pressAnim.setDuration(down ? 85L : 210L);
            pressAnim.setInterpolator(down ? new DecelerateInterpolator() : new OvershootInterpolator(1.5f));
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
            float ambR = Math.min(w, h) * 0.49f;
            ambientPaint.setShader(new RadialGradient(
                    cx, cy, ambR,
                    serviceActive
                            ? new int[]{0x3EE5C47E, 0x16E5C47E, 0x0007080A}
                            : new int[]{0x20FFFFFF, 0x08FFFFFF, 0x0007080A},
                    new float[]{0f, 0.56f, 1f},
                    Shader.TileMode.CLAMP
            ));

            float capR = 66f * dp;
            capPaint.setShader(new LinearGradient(
                    cx - capR * 0.6f, cy - capR,
                    cx + capR * 0.6f, cy + capR,
                    new int[]{0xE41E2230, 0xDA12151F, 0xD4080A10},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP
            ));
            capRimPaint.setShader(new LinearGradient(
                    cx, cy - capR, cx, cy + capR,
                    serviceActive
                            ? new int[]{0x94F2D794, 0x3CFFFFFF, 0x12FFFFFF}
                            : new int[]{0x48FFFFFF, 0x1CFFFFFF, 0x0AFFFFFF},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP
            ));
            orbitalSheenPaint.setShader(new android.graphics.SweepGradient(
                    cx, cy,
                    serviceActive
                            ? new int[]{0x00F6DC9B, 0x00F6DC9B, 0xC8F6DC9B, 0x00F6DC9B, 0x00F6DC9B}
                            : new int[]{0x00FFFFFF, 0x00FFFFFF, 0x60FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.78f, 0.90f, 0.98f, 1f}
            ));
            majorTickPaint.setColor(serviceActive ? 0x94E5C47E : 0x48FFFFFF);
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

            // 1. Subtle warm champagne ambient halo (strictly inside bounds)
            float ambR = Math.min(w, h) * 0.48f;
            canvas.drawCircle(cx, cy, ambR, ambientPaint);

            // 2. Outer 72-tick precision watchmaker scale
            float tickOuter = 94f * dp;
            int visibleTicks = Math.round(72 * introSweep);
            for (int i = 0; i < visibleTicks; i++) {
                double deg = -90.0 + i * 5.0;
                double rad = Math.toRadians(deg);
                boolean major = (i % 6 == 0);
                float tickInner = major ? (85.5f * dp) : (88.5f * dp);
                float x1 = cx + (float) Math.cos(rad) * tickInner;
                float y1 = cy + (float) Math.sin(rad) * tickInner;
                float x2 = cx + (float) Math.cos(rad) * tickOuter;
                float y2 = cy + (float) Math.sin(rad) * tickOuter;
                canvas.drawLine(x1, y1, x2, y2, major ? majorTickPaint : tickPaint);
            }

            // 3. Recessed obsidian bezel well
            float wellR = 76f * dp;
            canvas.drawCircle(cx, cy, wellR, wellPaint);
            canvas.drawCircle(cx, cy, wellR, wellRimPaint);

            // 4. Tactile brushed dark-titanium actuator cap
            canvas.save();
            canvas.scale(pressScale, pressScale, cx, cy);

            float capR = 66f * dp;
            canvas.drawCircle(cx, cy, capR, capPaint);
            canvas.drawCircle(cx, cy, capR, capRimPaint);

            // Live orbital champagne-gold specular reflection sweeping around the sapphire bezel
            canvas.save();
            canvas.rotate(orbitalAngle, cx, cy);
            canvas.drawCircle(cx, cy, capR, orbitalSheenPaint);
            canvas.restore();

            canvas.drawCircle(cx, cy, capR - 8f * dp, innerHairlinePaint);

            // 5. Minimalist 5-bar acoustic voice precision glyph (center bar in warm champagne gold)
            float spacing = 7.5f * dp;
            canvas.drawLine(cx - spacing * 2f, cy - 5.5f * dp, cx - spacing * 2f, cy + 5.5f * dp, glyphPaint);
            canvas.drawLine(cx - spacing, cy - 11.5f * dp, cx - spacing, cy + 11.5f * dp, glyphPaint);
            canvas.drawLine(cx, cy - 17.5f * dp, cx, cy + 17.5f * dp, serviceActive ? goldBarPaint : glyphPaint);
            canvas.drawLine(cx + spacing, cy - 11.5f * dp, cx + spacing, cy + 11.5f * dp, glyphPaint);
            canvas.drawLine(cx + spacing * 2f, cy - 5.5f * dp, cx + spacing * 2f, cy + 5.5f * dp, glyphPaint);

            canvas.restore();
        }
    }

    /**
     * Precision hardware pill switch:
     * OFF = recessed dark slot (#161920) with muted steel thumb.
     * ON  = warm brushed champagne gold (#D6B370) with deep obsidian thumb.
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
            offPaint.setColor(0xFF171A21);

            onPaint.setStyle(Paint.Style.FILL);
            onPaint.setColor(COL_GOLD);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(1.0f * dp);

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
            anim.setDuration(190L);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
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
            float inset = 0.8f * dp;
            rect.set(inset, inset, w - inset, h - inset);

            canvas.drawRoundRect(rect, r, r, offPaint);
            if (progress > 0.01f) {
                onPaint.setAlpha((int) (255f * progress));
                canvas.drawRoundRect(rect, r, r, onPaint);
            }

            rimPaint.setColor(progress > 0.5f ? 0x55FFF3D6 : 0x1EFFFFFF);
            canvas.drawRoundRect(rect, r, r, rimPaint);

            float pad = 3.0f * dp;
            float thumbR = (h - pad * 2f) * 0.5f;
            float startX = pad + thumbR;
            float endX = w - pad - thumbR;
            float cx = startX + (endX - startX) * progress;
            float cy = h * 0.5f;

            // Interpolate thumb from muted platinum (#7C8290) when off to deep obsidian (#0A0B0E) when on gold track
            thumbPaint.setColor(progress > 0.5f ? 0xFF0A0B0E : 0xFF8B919E);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }
    }

    /**
     * Monochrome precision vector badge inside a recessed dark squircle well.
     */
    public static final class MonochromeIconWell extends View {
        private final float dp;
        private final int sizePx;
        private int iconType;
        private boolean goldStroke;
        private final Paint wellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();

        public MonochromeIconWell(Context context, int iconType, int sizeDp, boolean goldAccent) {
            super(context);
            this.dp = context.getResources().getDisplayMetrics().density;
            this.sizePx = (int) (sizeDp * dp + 0.5f);
            this.iconType = iconType;
            this.goldStroke = goldAccent;

            wellPaint.setStyle(Paint.Style.FILL);
            wellPaint.setColor(COL_WELL);

            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(0.95f * dp);
            rimPaint.setColor(goldAccent ? 0x42D6B370 : 0x22FFFFFF);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(1.5f * dp);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(goldAccent ? COL_GOLD : COL_PLATINUM);

            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(goldAccent ? COL_GOLD : COL_PLATINUM);
        }

        public void setIconState(int iconType, boolean goldAccent) {
            this.iconType = iconType;
            this.goldStroke = goldAccent;
            rimPaint.setColor(goldAccent ? 0x42D6B370 : 0x22FFFFFF);
            strokePaint.setColor(goldAccent ? COL_GOLD : COL_PLATINUM);
            dotPaint.setColor(goldAccent ? COL_GOLD : COL_PLATINUM);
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
            float r = w * 0.28f;
            rect.set(0.6f * dp, 0.6f * dp, w - 0.6f * dp, h - 0.6f * dp);
            canvas.drawRoundRect(rect, r, r, wellPaint);
            canvas.drawRoundRect(rect, r, r, rimPaint);

            drawVectorGlyph(canvas, iconType, w * 0.5f, h * 0.5f, w * 0.23f, strokePaint, dotPaint, rect, path);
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
     * Floating Smoked-Glass 4-Segment Navigation Dock with sliding machined indicator pill.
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
            shellRim.setStyle(Paint.Style.STROKE);
            shellRim.setStrokeWidth(1.0f * dp);

            pillFill.setStyle(Paint.Style.FILL);
            pillRim.setStyle(Paint.Style.STROKE);
            pillRim.setStrokeWidth(1.0f * dp);

            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            textPaint.setTextSize(10.5f * context.getResources().getDisplayMetrics().scaledDensity);
            textPaint.setTextAlign(Paint.Align.CENTER);

            iconStroke.setStyle(Paint.Style.STROKE);
            iconStroke.setStrokeWidth(1.45f * dp);
            iconStroke.setStrokeCap(Paint.Cap.ROUND);
            iconStroke.setStrokeJoin(Paint.Join.ROUND);

            iconFill.setStyle(Paint.Style.FILL);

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
            slideAnim.setDuration(220L);
            slideAnim.setInterpolator(new DecelerateInterpolator(1.7f));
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
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shellFill.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    0xE4080B13, 0xF005070C, Shader.TileMode.CLAMP
            ));
            shellRim.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{0x5CFFFFFF, 0x22FFFFFF, 0x10FFFFFF},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP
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
            shellRect.set(0.6f * dp, 0.6f * dp, w - 0.6f * dp, h - 0.6f * dp);
            canvas.drawRoundRect(shellRect, r, r, shellFill);
            canvas.drawRoundRect(shellRect, r, r, shellRim);

            float pad = 4.5f * dp;
            float segW = (w - pad * 2f) / (float) count;
            float pillLeft = pad + segW * indicatorPos;
            pillRect.set(pillLeft, pad, pillLeft + segW, h - pad);
            float pillR = pillRect.height() * 0.5f;

            pillFill.setShader(new LinearGradient(
                    0f, pillRect.top, 0f, pillRect.bottom,
                    0xEC242938, 0xDE161A26, Shader.TileMode.CLAMP
            ));
            pillRim.setShader(new LinearGradient(
                    0f, pillRect.top, 0f, pillRect.bottom,
                    0x94F2D794, 0x1CFFFFFF, Shader.TileMode.CLAMP
            ));
            canvas.drawRoundRect(pillRect, pillR, pillR, pillFill);
            canvas.drawRoundRect(pillRect, pillR, pillR, pillRim);

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float textBaselineOffset = -(fm.ascent + fm.descent) * 0.5f;

            for (int i = 0; i < count; i++) {
                float segCenter = pad + segW * (i + 0.5f);
                float dist = Math.min(1f, Math.abs(indicatorPos - i));
                boolean active = dist < 0.45f;
                int fg = active ? COL_INK : COL_SECONDARY;
                int iconCol = active ? COL_GOLD : COL_SECONDARY;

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
     * Compact 3-segment hardware choice bar (e.g. Sensitivity: Low / Medium / High).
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
            trackFill.setColor(0xDC080A10);

            trackRim.setStyle(Paint.Style.STROKE);
            trackRim.setStrokeWidth(1.0f * dp);
            trackRim.setColor(0x30FFFFFF);

            activeFill.setStyle(Paint.Style.FILL);
            activeFill.setColor(0x46E6C47E);

            activeRim.setStyle(Paint.Style.STROKE);
            activeRim.setStrokeWidth(1.0f * dp);
            activeRim.setColor(0x9CF3D48E);

            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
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
            int h = (int) (36f * dp + 0.5f);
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
                textPaint.setColor(active ? COL_GOLD : COL_SECONDARY);
                canvas.drawText(labels[i], pad + segW * (i + 0.5f), baselineY, textPaint);
            }
        }
    }

    /**
     * Machined anodized range slider with champagne-gold active track & tactile thumb.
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
            trackPaint.setColor(0x33FFFFFF);

            activePaint.setStyle(Paint.Style.FILL);
            activePaint.setColor(COL_GOLD);

            thumbOuter.setStyle(Paint.Style.FILL);
            thumbOuter.setColor(COL_GOLD);

            thumbInner.setStyle(Paint.Style.FILL);
            thumbInner.setColor(0xFF0A0C10);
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
