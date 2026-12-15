package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import android.widget.TextView;

/**
 * Modular UI Renderer for the Cinematic OriginOS 7 & ColorOS 17 Shells,
 * plus the universal 4-Mode Visual Theme Swatch Studio (Auto / Classic / OriginOS 7 / ColorOS 17)
 * shared across both Classic and Modern Lab tabs and the 1-tap Header Style Picker.
 */
public final class ModernShellRenderer {

    public interface OnShellModeSelectedListener {
        void onShellModeSelected(String mode);
    }

    public static final class HeaderRefs {
        public LinearLayout bar;
        public TextView title;
        public View statusDot;
        public TextView statusText;
        public LinearLayout onlineBadge;
        public View onlineDot;
        public TextView onlineText;
    }

    public static final class StudioHeroRefs {
        public LinearLayout card;
        public TextView tvBadge;
        public TextView tvStatusSub;
        public TextView btnKey;
    }

    public static final class HomeRefs {
        public LinearLayout card;
        public TextView action;
        public TextView voice;
        public View phoneCommands;
    }

    public static final class TileRefs {
        public LinearLayout card;
        public TextView tvTitle;
        public TextView tvSub;
    }

    public static final class CollapsibleRefs {
        public LinearLayout sheet;
        public TextView tvSub;
    }

    private ModernShellRenderer() {
    }

    /**
     * Sleek 1-tap Frosted Style Picker Modal (accessible from header in Classic, OriginOS 7 & ColorOS 17).
     */
    public static void showShellPickerDialog(final Activity activity, final float dp,
                                             final OnShellModeSelectedListener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18));
        root.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 26f,
                EliteUiComponents.isModernShellActive() ? EliteUiComponents.COL_HERO_TOP : 0xF4121726,
                EliteUiComponents.isModernShellActive() ? EliteUiComponents.COL_HERO_BOT : 0xF40B0E17,
                EliteUiComponents.COL_RIM_PEAK, 0x30FFFFFF, 0x12FFFFFF
        ));

        LinearLayout hdr = new LinearLayout(activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout tCol = new LinearLayout(activity);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Стиль оболочки");
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(AppTypography.bold(activity));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        tCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText("Мгновенное переключение без потери настроек");
        tvSub.setTextSize(11.6f);
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSub.setPadding(0, dpInt(dp, 2), 0, 0);
        tCol.addView(tvSub);
        hdr.addView(tCol);

        TextView btnClose = new TextView(activity);
        btnClose.setText("✕");
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setTextSize(14f);
        btnClose.setTextColor(EliteUiComponents.COL_SECONDARY);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(0x24FFFFFF);
        btnClose.setBackground(cBg);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(dpInt(dp, 32), dpInt(dp, 32)));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        hdr.addView(btnClose);
        root.addView(hdr);

        View grid = buildShellSwatchGrid(activity, dp, new OnShellModeSelectedListener() {
            @Override
            public void onShellModeSelected(String mode) {
                dlg.dismiss();
                if (listener != null) {
                    listener.onShellModeSelected(mode);
                }
            }
        });
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gLp.setMargins(0, dpInt(dp, 14), 0, 0);
        grid.setLayoutParams(gLp);
        root.addView(grid);

        dlg.setContentView(root);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                try {
                    w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    w.getAttributes().setBlurBehindRadius(36);
                } catch (Throwable ignored) {
                }
            }
        }
        L10n.show(dlg);
    }

    /**
     * Shared 2x2 Visual Live-Swatch Theme Studio (Auto / Classic v5.7 / OriginOS 7 / ColorOS 17).
     * Used inside BOTH Classic Lab and Modern Lab so every theme is 1 tap away from any style.
     */
    public static LinearLayout buildShellSwatchGrid(final Activity activity, final float dp,
                                                    final OnShellModeSelectedListener listener) {
        String savedMode = UiShellTheme.getSavedMode(activity);
        String osAutoSub = OemDriverRegistry.getActiveDriver(activity)
                .getDisplayRomName(OemDriverRegistry.getFingerprint(activity));

        View swAuto = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_AUTO,
                "Авто", osAutoSub,
                0xFF060912, 0xFF5B86FF, 0xFF14B8A6,
                false, UiShellTheme.MODE_AUTO.equals(savedMode), listener
        );
        View swClassic = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_CLASSIC,
                "Классика", "Реактор v5.7",
                0xFF06080D, 0xFF5B95FF, 0xFF67E8F9,
                true, UiShellTheme.MODE_CLASSIC.equals(savedMode), listener
        );
        View swOrigin = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_ORIGIN7,
                "OriginOS 7", "Obsidian Mist",
                0xFF05060B, 0xFF637DFF, 0xFF8B6BFF,
                false, UiShellTheme.MODE_ORIGIN7.equals(savedMode), listener
        );
        View swColor = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_COLOR17,
                "ColorOS 17", "Abyssal Teal",
                0xFF04090C, 0xFF14B8A6, 0xFF38BDF8,
                false, UiShellTheme.MODE_COLOR17.equals(savedMode), listener
        );

        LinearLayout grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);

        LinearLayout row1 = new LinearLayout(activity);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setClipToPadding(false);
        row1.setClipChildren(false);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 98));
        r1Lp.setMargins(0, 0, 0, dpInt(dp, 10));
        row1.setLayoutParams(r1Lp);
        addGridPair(row1, swAuto, swClassic, dp);
        grid.addView(row1);

        LinearLayout row2 = new LinearLayout(activity);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setClipToPadding(false);
        row2.setClipChildren(false);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 98));
        row2.setLayoutParams(r2Lp);
        addGridPair(row2, swOrigin, swColor, dp);
        grid.addView(row2);

        return grid;
    }

    private static void addGridPair(LinearLayout row, View left, View right, float dp) {
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lLp.setMargins(0, 0, dpInt(dp, 5), 0);
        left.setLayoutParams(lLp);
        row.addView(left);

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rLp.setMargins(dpInt(dp, 5), 0, 0, 0);
        right.setLayoutParams(rLp);
        row.addView(right);
    }

    /**
     * Poetic Mini-Atmosphere Abstraction Drawable for Theme Swatches (NO clunky gray wireframe boxes or 2dp white rims).
     */
    private static final class AtmosphericSwatchDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int baseCol;
        private final int accentA;
        private final int accentB;
        private final boolean classicRing;
        private final boolean selected;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mistAPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mistBPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clipPath = new Path();

        AtmosphericSwatchDrawable(float dp, int baseCol, int accentA, int accentB, boolean classicRing, boolean selected) {
            this.radiusPx = 20f * dp;
            this.strokePx = Math.max(1f, (selected ? 1.25f : 0.75f) * dp);
            this.baseCol = baseCol;
            this.accentA = accentA & 0x00FFFFFF;
            this.accentB = accentB & 0x00FFFFFF;
            this.classicRing = classicRing;
            this.selected = selected;

            fillPaint.setStyle(Paint.Style.FILL);
            mistAPaint.setStyle(Paint.Style.FILL);
            mistBPaint.setStyle(Paint.Style.FILL);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeWidth(1.0f * dp);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            clipPath.reset();
            clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW);
            float w = Math.max(1f, rect.width());
            float h = Math.max(1f, rect.height());

            fillPaint.setColor(baseCol);
            mistAPaint.setShader(new RadialGradient(
                    rect.left + w * 0.72f, rect.top + h * 0.22f, Math.max(w, h) * 0.72f,
                    new int[]{(0x5C << 24) | accentA, (0x1C << 24) | accentA, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP
            ));
            mistBPaint.setShader(new RadialGradient(
                    rect.left + w * 0.22f, rect.top + h * 0.34f, Math.max(w, h) * 0.62f,
                    new int[]{(0x42 << 24) | accentB, (0x14 << 24) | accentB, 0x00000000},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP
            ));
            arcPaint.setShader(new LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    new int[]{(0x4C << 24) | accentA, (0x24 << 24) | accentB, 0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP
            ));
            if (selected) {
                rimPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        new int[]{(0xCC << 24) | accentA, 0xAAFFFFFF, (0x88 << 24) | accentB},
                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP
                ));
            } else {
                rimPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        new int[]{0x2CFFFFFF, 0x10FFFFFF, 0x04FFFFFF},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP
                ));
            }
        }

        @Override
        public void draw(Canvas canvas) {
            float w = rect.width();
            float h = rect.height();
            if (w <= 0f || h <= 0f) return;
            canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, mistAPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, mistBPaint);
            // Minimalist optical silhouette clipped strictly inside card rounded contour
            canvas.save();
            canvas.clipPath(clipPath);
            if (classicRing) {
                float cx = rect.left + w * 0.74f;
                float cy = rect.top + h * 0.34f;
                canvas.drawCircle(cx, cy, h * 0.19f, arcPaint);
                canvas.drawCircle(cx, cy, h * 0.10f, arcPaint);
            } else {
                canvas.drawArc(
                        rect.left - w * 0.10f, rect.top + h * 0.16f,
                        rect.right + w * 0.20f, rect.bottom + h * 0.65f,
                        205f, 110f, false, arcPaint
                );
            }
            canvas.restore();
            canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint);
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); rimPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fillPaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static LinearLayout createThemeSwatchCard(final Activity activity, float dp, final String targetMode,
                                                      String title, String subtitle,
                                                      int baseCol, int accentA, int accentB,
                                                      boolean classicReactorPreview, boolean selected,
                                                      final OnShellModeSelectedListener listener) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 14), dpInt(dp, 12), dpInt(dp, 14), dpInt(dp, 12));
        card.setBackground(new AtmosphericSwatchDrawable(dp, baseCol, accentA, accentB, classicReactorPreview, selected));
        if (selected) {
            EliteUiComponents.applyColoredShadow(card, accentA, 6f, dp);
        }
        card.setClickable(true);
        EliteUiComponents.attachPressPhysics(card, 0.95f);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                if (listener != null) {
                    listener.onShellModeSelected(targetMode);
                }
            }
        });

        LinearLayout topBadgeRow = new LinearLayout(activity);
        topBadgeRow.setOrientation(LinearLayout.HORIZONTAL);
        topBadgeRow.setGravity(Gravity.CENTER_VERTICAL);
        View tinyDot = createLed(activity, dp, accentA, 6);
        topBadgeRow.addView(tinyDot);

        View flex = new View(activity);
        flex.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topBadgeRow.addView(flex);

        if (selected) {
            TextView tvCheck = new TextView(activity);
            tvCheck.setText("✓");
            tvCheck.setTextSize(10.5f);
            tvCheck.setTypeface(AppTypography.bold(activity));
            tvCheck.setTextColor(0xFFFFFFFF);
            tvCheck.setGravity(Gravity.CENTER);
            GradientDrawable chkBg = new GradientDrawable();
            chkBg.setShape(GradientDrawable.OVAL);
            chkBg.setColor((0x54 << 24) | (accentA & 0x00FFFFFF));
            chkBg.setStroke(Math.max(1, dpInt(dp, 1)), (0x88 << 24) | (accentA & 0x00FFFFFF));
            tvCheck.setBackground(chkBg);
            tvCheck.setLayoutParams(new LinearLayout.LayoutParams(dpInt(dp, 19), dpInt(dp, 19)));
            topBadgeRow.addView(tvCheck);
        }
        card.addView(topBadgeRow);

        View spacer = new View(activity);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        card.addView(spacer);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.8f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setLetterSpacing(-0.015f);
        tvT.setTextColor(0xFFF6F8FC);
        tvT.setSingleLine(true);
        card.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(subtitle);
        tvS.setTextSize(10.6f);
        tvS.setTypeface(AppTypography.regular(activity));
        tvS.setTextColor(0xA8C8D4E8);
        tvS.setSingleLine(true);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        tvS.setPadding(0, dpInt(dp, 1), 0, 0);
        card.addView(tvS);
        return card;
    }

    public static HeaderRefs buildModernTopHeader(final Activity activity, float dp,
                                                  final View.OnClickListener onStatusClick) {
        HeaderRefs refs = new HeaderRefs();
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(dp, 18), dpInt(dp, 42), dpInt(dp, 18), dpInt(dp, 12));
        bar.setBackgroundColor(Color.TRANSPARENT);

        View symbol = new EliteUiComponents.PureGlyphView(activity,
                EliteUiComponents.ICON_VOICE_WAVE, 24, EliteUiComponents.COL_CYAN_ICE);
        LinearLayout.LayoutParams mark = new LinearLayout.LayoutParams(
                dpInt(dp, 24), dpInt(dp, 24));
        mark.setMarginEnd(dpInt(dp, 9));
        bar.addView(symbol, mark);
        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setGravity(Gravity.CENTER_VERTICAL);
        if (!BuildFlavor.IS_LITE) {
            titleCol.setClickable(true);
            titleCol.setOnClickListener(v -> {
                CommunityPulseClient.Snapshot snap = CommunityPulseClient.getCached();
                if (snap != null) {
                    HapticEngine.playClick(activity, v);
                    CommunityPulseClient.showModal(activity, snap);
                }
            });
        }
        TextView tvBrand = new TextView(activity);
        tvBrand.setText("KaiAssist");
        tvBrand.setTypeface(AppTypography.bold(activity));
        tvBrand.setTextSize(24f);
        tvBrand.setLetterSpacing(-0.025f);
        tvBrand.setTextColor(EliteUiComponents.COL_INK);
        tvBrand.setSingleLine(true);
        tvBrand.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(tvBrand);

        if (!BuildFlavor.IS_LITE) {
            LinearLayout onlineBadge = new LinearLayout(activity);
            onlineBadge.setOrientation(LinearLayout.HORIZONTAL);
            onlineBadge.setGravity(Gravity.CENTER_VERTICAL);
            onlineBadge.setPadding(0, dpInt(dp, 1), 0, 0);
            onlineBadge.setVisibility(View.GONE);

            View onlineDot = createLed(activity, dp, 0xFF34D399, 5);
            LinearLayout.LayoutParams oDotLp = new LinearLayout.LayoutParams(dpInt(dp, 5), dpInt(dp, 5));
            oDotLp.setMarginEnd(dpInt(dp, 5));
            onlineBadge.addView(onlineDot, oDotLp);

            TextView tvOnline = new TextView(activity);
            tvOnline.setTextSize(10.8f);
            tvOnline.setTypeface(AppTypography.medium(activity));
            tvOnline.setTextColor(0xA6B8CAE4);
            tvOnline.setSingleLine(true);
            onlineBadge.addView(tvOnline);
            titleCol.addView(onlineBadge);
            refs.onlineBadge = onlineBadge;
            refs.onlineDot = onlineDot;
            refs.onlineText = tvOnline;
        }
        bar.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        refs.title = tvBrand;
        LinearLayout console = new LinearLayout(activity);
        console.setOrientation(LinearLayout.HORIZONTAL);
        console.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable consBg = new GradientDrawable();
        consBg.setCornerRadius(dpInt(dp, 999));
        consBg.setColor(0x730E1528);
        consBg.setStroke(Math.max(1, (int) (0.65f * dp + 0.5f)), 0x30C9E0FF);
        console.setBackground(consBg);

        LinearLayout statusSeg = new LinearLayout(activity);
        statusSeg.setOrientation(LinearLayout.HORIZONTAL);
        statusSeg.setGravity(Gravity.CENTER_VERTICAL);
        statusSeg.setPadding(dpInt(dp, 14), dpInt(dp, 10), dpInt(dp, 14), dpInt(dp, 10));
        statusSeg.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusSeg, 0.94f);
        statusSeg.setOnClickListener(onStatusClick);

        View dot = createLed(activity, dp, EliteUiComponents.COL_LED_GREEN, 6);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(dp, 6), dpInt(dp, 6));
        dotLp.setMargins(0, 0, dpInt(dp, 6), 0);
        dot.setLayoutParams(dotLp);
        statusSeg.addView(dot);

        TextView tvStatus = new TextView(activity);
        tvStatus.setTextSize(12.5f);
        tvStatus.setTypeface(AppTypography.medium(activity));
        tvStatus.setTextColor(EliteUiComponents.COL_INK);
        tvStatus.setSingleLine(true);
        statusSeg.addView(tvStatus);
        console.addView(statusSeg);

        View headerHeart = AuthorSupport.createHeaderHeartButton(activity, dp, true);
        if (headerHeart != null) {
            bar.addView(headerHeart);
        }

        bar.addView(console);

        refs.bar = bar;
        refs.statusDot = dot;
        refs.statusText = tvStatus;
        return refs;
    }

    /**
     * Cinematic Hero Atomic Widget: AI-Студия Pro + 4 Vivid Chromatic Squircle Quick-Tools.
     */
    public static StudioHeroRefs buildModernAiStudioHeroCard(final Activity activity, float dp,
                                                             final Runnable onProLicenseUpdated) {
        StudioHeroRefs refs = new StudioHeroRefs();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18));
        EliteUiComponents.StudioAtomicHeroDrawable.attach(card, dp);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, dpInt(dp, 4), 0, dpInt(dp, 16));
        card.setLayoutParams(cardLp);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.setMargins(0, 0, dpInt(dp, 10), 0);
        titleCol.setLayoutParams(tcLp);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Фотостудия");
        tvTitle.setTextSize(21f);
        tvTitle.setTypeface(AppTypography.bold(activity));
        tvTitle.setLetterSpacing(-0.03f);
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        tvTitle.setSingleLine(true);
        titleCol.addView(tvTitle);
        topRow.addView(titleCol);

        TextView tvBadge = new TextView(activity);
        tvBadge.setText("PRO");
        tvBadge.setTextSize(10.8f);
        tvBadge.setTypeface(AppTypography.monoSemiBold(activity));
        tvBadge.setPadding(dpInt(dp, 10), dpInt(dp, 5), dpInt(dp, 10), dpInt(dp, 5));
        tvBadge.setClickable(true);
        EliteUiComponents.attachPressPhysics(tvBadge, 0.94f);
        tvBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                ProLicenseManager.LicenseStatus st = ProLicenseManager.getStatus(activity);
                if (st.isPro) {
                    ProCelebrationDialog.show(activity, true);
                } else {
                    ProLicenseDialogs.showProLicenseDialog(activity, onProLicenseUpdated);
                }
            }
        });
        topRow.addView(tvBadge);
        card.addView(topRow);

        TextView tvStatusSub = new TextView(activity);
        tvStatusSub.setText("LaMa Pro + Умный выбор + Прохожие + Приватность");
        tvStatusSub.setTextSize(12.4f);
        tvStatusSub.setTypeface(AppTypography.regular(activity));
        tvStatusSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvStatusSub.setMaxLines(2);
        tvStatusSub.setEllipsize(TextUtils.TruncateAt.END);
        tvStatusSub.setPadding(0, dpInt(dp, 5), 0, 0);
        card.addView(tvStatusSub);

        // 4 Vivid Chromatic Squircle Tool Tiles (pure crisp white vector glyphs)
        LinearLayout toolsRow = new LinearLayout(activity);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setClipToPadding(false);
        toolsRow.setClipChildren(false);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.setMargins(0, dpInt(dp, 15), 0, dpInt(dp, 15));
        toolsRow.setLayoutParams(trLp);

        View tSmart = createStudioQuickToolTile(activity, dp, EliteUiComponents.ICON_DESIGN_CRAFT, "Ластик", EliteUiComponents.PAL_CORAL, AiEraserActivity.TOOL_SMART);
        View tPeople = createStudioQuickToolTile(activity, dp, EliteUiComponents.ICON_VIEWFINDER, "Прохожие", EliteUiComponents.PAL_AMETHYST, AiEraserActivity.TOOL_PEOPLE);
        View tBlur = createStudioQuickToolTile(activity, dp, EliteUiComponents.ICON_LOCK_SHIELD, "Блюр", EliteUiComponents.PAL_CYAN, AiEraserActivity.TOOL_PRIVACY);
        View tScene = createStudioQuickToolTile(activity, dp, EliteUiComponents.ICON_PROMPT_SPARK, "Фон", EliteUiComponents.PAL_AMBER, AiEraserActivity.TOOL_SCENE);

        View[] tiles = new View[]{tSmart, tPeople, tBlur, tScene};
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dpInt(dp, 68), 1f);
            lp.setMargins(i == 0 ? 0 : dpInt(dp, 5), 0, i == tiles.length - 1 ? 0 : dpInt(dp, 5), 0);
            tiles[i].setLayoutParams(lp);
            toolsRow.addView(tiles[i]);
        }
        card.addView(toolsRow);

        // Primary Silky Platinum Capsule + Smoked Obsidian PRO Pill
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setClipToPadding(false);
        btnRow.setClipChildren(false);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 46)));

        TextView btnOpen = new TextView(activity);
        btnOpen.setText("Открыть студию");
        btnOpen.setGravity(Gravity.CENTER);
        btnOpen.setSingleLine(true);
        btnOpen.setTextSize(13.8f);
        btnOpen.setTypeface(AppTypography.semiBold(activity));
        btnOpen.setLetterSpacing(-0.01f);
        btnOpen.setTextColor(0xFF090C14);
        GradientDrawable silkCtaBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF8FAFF, 0xFFE2E8F4}
        );
        silkCtaBg.setCornerRadius(dpInt(dp, 999));
        silkCtaBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0xFFFFFFFF);
        btnOpen.setBackground(silkCtaBg);
        EliteUiComponents.applyColoredShadow(btnOpen, 0xFFCBD9F5, 6f, dp);
        btnOpen.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnOpen, 0.96f);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                activity.startActivity(new Intent(activity, AiEraserActivity.class));
            }
        });
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.38f);
        openLp.setMargins(0, 0, dpInt(dp, 10), 0);
        btnOpen.setLayoutParams(openLp);
        btnRow.addView(btnOpen);

        TextView btnKey = new TextView(activity);
        btnKey.setText("PRO · ID");
        btnKey.setGravity(Gravity.CENTER);
        btnKey.setSingleLine(true);
        btnKey.setTextSize(12.8f);
        btnKey.setTypeface(AppTypography.medium(activity));
        btnKey.setTextColor(0xE8EEF2FA);
        GradientDrawable keyBg = new GradientDrawable();
        keyBg.setCornerRadius(dpInt(dp, 999));
        keyBg.setColor(0x78141824);
        keyBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x24FFFFFF);
        btnKey.setBackground(keyBg);
        btnKey.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnKey, 0.96f);
        btnKey.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                ProLicenseDialogs.showProLicenseDialog(activity, onProLicenseUpdated);
            }
        });
        btnKey.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.66f));
        btnRow.addView(btnKey);
        card.addView(btnRow);

        refs.card = card;
        refs.tvBadge = tvBadge;
        refs.tvStatusSub = tvStatusSub;
        refs.btnKey = btnKey;
        return refs;
    }

    public static HomeRefs buildAssistantCard(Activity activity, float dp, View.OnClickListener onPick,
                                               View.OnClickListener onVoice, View.OnClickListener onSearch) {
        HomeRefs refs = new HomeRefs();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int inset = dpInt(dp, 16);
        card.setPadding(inset, dpInt(dp, 22), inset, inset);
        boolean jade = EliteUiComponents.isColorOsSkinActive();
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                jade ? new int[]{0xF11C393E, 0xF00E1B25, 0xF00A101E}
                     : new int[]{0xF0293157, 0xF00F1930, 0xF00C1023});
        surface.setCornerRadius(dpInt(dp, 30));
        surface.setStroke(Math.max(1, Math.round(dp * .7f)), 0x45B6D7FF);
        card.setBackground(surface);
        refs.card = card;

        LinearLayout picker = new LinearLayout(activity);
        picker.setOrientation(LinearLayout.VERTICAL);
        picker.setGravity(Gravity.CENTER_HORIZONTAL);
        picker.setOnClickListener(onPick);
        EliteUiComponents.attachPressPhysics(picker, 0.98f);
        TextView hint = new TextView(activity);
        hint.setText("Удержание питания   ·   0,5 с");
        hint.setTypeface(AppTypography.medium(activity));
        hint.setTextColor(EliteUiComponents.COL_SECONDARY);
        hint.setGravity(Gravity.CENTER);
        hint.setTextSize(13f);
        picker.addView(hint);

        LinearLayout choice = new LinearLayout(activity);
        choice.setGravity(Gravity.CENTER);
        choice.setPadding(0, dpInt(dp, 2), 0, 0);
        TextView action = new TextView(activity);
        action.setTextSize(33f);
        action.setGravity(Gravity.CENTER);
        action.setLetterSpacing(-0.025f);
        action.setTypeface(AppTypography.bold(activity));
        action.setTextColor(EliteUiComponents.COL_INK);
        action.setSingleLine(true);
        action.setAutoSizeTextTypeUniformWithConfiguration(16, 33, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        choice.addView(action, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                dpInt(dp, 48), 1f));
        refs.action = action;
        View arrow = new View(activity) {
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                stroke.setStrokeWidth(1.7f * dp);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setColor(EliteUiComponents.COL_CYAN_ICE);
                float y = getHeight() / 2f, x = getWidth() / 2f;
                c.drawLine(x - 4.5f * dp, y - 2*dp, x, y + 2.5f*dp, stroke);
                c.drawLine(x + 4.5f * dp, y - 2*dp, x, y + 2.5f*dp, stroke);
            }
        };
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dpInt(dp, 20), dpInt(dp, 24));
        arrowLp.setMarginStart(dpInt(dp, 6));
        choice.addView(arrow, arrowLp);
        picker.addView(choice, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(picker);

        AssistantHaloView halo = new AssistantHaloView(activity);
        LinearLayout.LayoutParams art = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 165));
        art.bottomMargin = dpInt(dp, 10);
        halo.setOnClickListener(onVoice);
        EliteUiComponents.attachPressPhysics(halo, .94f);
        card.addView(halo, art);
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        refs.voice = homeButton(activity, "Вызвать", true);
        buttons.addView(homeAction(activity, dp, refs.voice, true, onVoice));
        TextView search = homeButton(activity, "Поиск по экрану", false);
        buttons.addView(homeAction(activity, dp, search, false, onSearch));
        card.addView(buttons);
        return refs;
    }

    private static TextView homeButton(Activity activity, String label, boolean primary) {
        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextColor(primary ? 0xFF0A1426 : EliteUiComponents.COL_INK);
        text.setTypeface(AppTypography.semiBold(activity));
        text.setTextSize(14f);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private static View homeAction(Activity activity, float dp, TextView label, boolean primary,
                                   View.OnClickListener listener) {
        LinearLayout button = new LinearLayout(activity);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dpInt(dp, 8), dpInt(dp, 10), dpInt(dp, 8), dpInt(dp, 10));
        button.setMinimumHeight(dpInt(dp, 50));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                primary ? new int[]{0xFFFFFFFF, 0xFFDCE9FF} : new int[]{0x21D9E7FF, 0x0CDEEAFF});
        bg.setCornerRadius(dpInt(dp, 26));
        bg.setStroke(Math.max(1, Math.round(.7f * dp)), primary ? 0xBFFFFFFF : 0x3DB9D9FF);
        button.setBackground(bg);
        button.setOnClickListener(listener);
        button.setFocusable(true);
        EliteUiComponents.attachPressPhysics(button, .96f);
        View glyph = new EliteUiComponents.PureGlyphView(activity,
                primary ? EliteUiComponents.ICON_VOICE_WAVE : EliteUiComponents.ICON_VIEWFINDER,
                18, label.getCurrentTextColor());
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dpInt(dp, 18), dpInt(dp, 18));
        iconLp.setMarginEnd(dpInt(dp, 7));
        button.addView(glyph, iconLp);
        button.addView(label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        if (primary) lp.setMarginEnd(dpInt(dp, 10));
        button.setLayoutParams(lp);
        return button;
    }

    // Quick tools in the photo studio.
    private static final class CrystalKeyDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int jewelRgb;
        private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        CrystalKeyDrawable(float dp, int startCol) {
            this.radiusPx = 18f * dp;
            this.strokePx = Math.max(1f, 0.75f * dp);
            this.jewelRgb = startCol & 0x00FFFFFF;
            basePaint.setStyle(Paint.Style.FILL);
            basePaint.setColor(0xC80D111A);
            glowPaint.setStyle(Paint.Style.FILL);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            float half = strokePx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float w = Math.max(1f, rect.width());
            float h = Math.max(1f, rect.height());
            glowPaint.setShader(new RadialGradient(
                    rect.centerX(), rect.top + h * 0.24f, Math.max(w, h) * 0.78f,
                    new int[]{(0x3A << 24) | jewelRgb, (0x14 << 24) | jewelRgb, 0x00000000},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP
            ));
            rimPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    new int[]{(0x52 << 24) | jewelRgb, 0x18FFFFFF, 0x06FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP
            ));
        }

        @Override
        public void draw(Canvas canvas) {
            if (rect.width() <= 0f || rect.height() <= 0f) return;
            canvas.drawRoundRect(rect, radiusPx, radiusPx, basePaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, glowPaint);
            canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint);
        }

        @Override public void setAlpha(int alpha) { basePaint.setAlpha(alpha); rimPaint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { basePaint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static LinearLayout createStudioQuickToolTile(final Activity activity, float dp,
                                                         int iconType, String label, int[] palette,
                                                         final String toolExtra) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dpInt(dp, 4), dpInt(dp, 11), dpInt(dp, 4), dpInt(dp, 10));
        tile.setBackground(new CrystalKeyDrawable(dp, palette[0]));
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.94f);
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                Intent intent = new Intent(activity, AiEraserActivity.class);
                intent.putExtra(AiEraserActivity.EXTRA_INITIAL_TOOL, toolExtra);
                activity.startActivity(intent);
            }
        });

        // Luminous jewel-platinum vector glyph
        int r = (palette[0] >> 16) & 0xFF;
        int g = (palette[0] >> 8) & 0xFF;
        int b = palette[0] & 0xFF;
        int glyphCol = 0xFF000000
                | (Math.min(255, (int) (r + (255 - r) * 0.36f)) << 16)
                | (Math.min(255, (int) (g + (255 - g) * 0.36f)) << 8)
                | Math.min(255, (int) (b + (255 - b) * 0.36f));
        tile.addView(new EliteUiComponents.PureGlyphView(activity, iconType, 21, glyphCol));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(11.1f);
        tv.setTypeface(AppTypography.medium(activity));
        tv.setTextColor(0xE8F2F6FF);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dpInt(dp, 7), 0, 0);
        tile.addView(tv);
        return tile;
    }

    public static TileRefs createChromaticTileCardWithRefs(Activity activity, float dp, int iconType, int[] palette,
                                                           String title, String subtitle, View.OnClickListener onClick) {
        TileRefs refs = new TileRefs();
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dpInt(dp, 17), dpInt(dp, 17), dpInt(dp, 17), dpInt(dp, 16));
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                tile, dp, EliteUiComponents.COL_CARD_RADIUS_DP - 2f,
                palette[2], 0.14f, 0.14f, 0.16f
        );
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.96f);
        if (onClick != null) {
            tile.setOnClickListener(onClick);
        }

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new EliteUiComponents.ChromaticSquircleIconView(activity, iconType, 36, palette));

        View flex = new View(activity);
        flex.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(flex);

        TextView chevron = new TextView(activity);
        chevron.setText("›");
        chevron.setTextSize(17f);
        chevron.setTextColor(0x59FFFFFF);
        top.addView(chevron);
        tile.addView(top);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.4f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setLetterSpacing(-0.01f);
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        tvT.setPadding(0, dpInt(dp, 13), 0, dpInt(dp, 2));
        tile.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(subtitle);
        tvS.setTextSize(11.1f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setMaxLines(1);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvS);
        tile.setTag(tvS);

        refs.card = tile;
        refs.tvTitle = tvT;
        refs.tvSub = tvS;
        return refs;
    }

    public static LinearLayout createChromaticTileCard(Activity activity, float dp, int iconType, int[] palette,
                                                       String title, String subtitle, View.OnClickListener onClick) {
        return createChromaticTileCardWithRefs(activity, dp, iconType, palette, title, subtitle, onClick).card;
    }

    public static LinearLayout createChromaticSwitchRow(final Activity activity, float dp, int iconType, int[] palette,
                                                        String title, String subtitle, final String prefKey,
                                                        boolean defaultValue, boolean showDivider) {
        boolean initial = GeminiPowerService.isPrefEnabled(activity, prefKey, defaultValue);
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(activity, initial);
        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(activity, prefKey, checked);
                GeminiPowerService.performHaptic(activity);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
        return switchRow(activity, dp, iconType, palette, title, subtitle, sw, showDivider);
    }

    static LinearLayout switchRow(Activity activity, float dp, int iconType, int[] palette,
                                  String title, String subtitle, EliteUiComponents.PrecisionSwitchView sw,
                                  boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(activity);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 16), dpInt(dp, 13), dpInt(dp, 16), dpInt(dp, 13));

        row.addView(new EliteUiComponents.ChromaticSquircleIconView(activity, iconType, 36, palette));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(dp, 14), 0, dpInt(dp, 12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(subtitle);
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(dp, 2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        sw.setContentDescription(title);
        row.addView(sw);
        row.setOnClickListener(v -> sw.performClick());
        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createDivider(activity, dpInt(dp, 68)));
        }
        return wrapper;
    }

    public static LinearLayout createChromaticSheetNavRow(Activity activity, float dp, int iconType, int[] palette,
                                                          String title, String sub, boolean showDivider,
                                                          View.OnClickListener onClick) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 16), dpInt(dp, 13), dpInt(dp, 16), dpInt(dp, 13));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.ChromaticSquircleIconView(activity, iconType, 36, palette));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(dp, 14), 0, dpInt(dp, 8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(sub);
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(dp, 2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView chev = new TextView(activity);
        chev.setText("›");
        chev.setTextSize(19f);
        chev.setTextColor(0x59FFFFFF);
        row.addView(chev);

        wrap.addView(row);
        if (showDivider) {
            wrap.addView(createDivider(activity, dpInt(dp, 68)));
        }
        return wrap;
    }

    public static LinearLayout createChromaticCollapsibleSheet(final Activity activity, float dp, int iconType, int[] palette,
                                                               String title, String summary, boolean startExpanded,
                                                               final View innerContent) {
        return createChromaticCollapsibleSheet(activity, dp, iconType, palette, title, summary,
                startExpanded, innerContent, null);
    }

    static LinearLayout createChromaticCollapsibleSheet(Activity activity, float dp, int iconType, int[] palette,
                                                        String title, String summary, boolean startExpanded,
                                                        View innerContent, Runnable onOpen) {
        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(sheet, dp, EliteUiComponents.COL_CARD_RADIUS_DP, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dpInt(dp, 12));
        sheet.setLayoutParams(lp);

        LinearLayout hdr = new LinearLayout(activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dpInt(dp, 16), dpInt(dp, 13), dpInt(dp, 16), dpInt(dp, 13));
        hdr.setClickable(true);
        hdr.addView(new EliteUiComponents.ChromaticSquircleIconView(activity, iconType, 36, palette));

        LinearLayout txt = new LinearLayout(activity);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(dp, 13), 0, dpInt(dp, 8), 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        txt.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(summary);
        AppTypography.applyBody(tvS);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(dp, 2), 0, 0);
        txt.addView(tvS);
        hdr.addView(txt);

        final TextView tvArrow = new TextView(activity);
        tvArrow.setText(startExpanded ? "−" : "+");
        tvArrow.setTextSize(21f);
        tvArrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hdr.setStateDescription(startExpanded ? "Развёрнуто" : "Свёрнуто");
        tvArrow.setTextColor(EliteUiComponents.COL_SECONDARY);
        hdr.addView(tvArrow);

        final View div = createDivider(activity, dpInt(dp, 16));
        innerContent.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        div.setVisibility(startExpanded ? View.VISIBLE : View.GONE);

        hdr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(activity, v);
                boolean open = innerContent.getVisibility() != View.VISIBLE;
                innerContent.setVisibility(open ? View.VISIBLE : View.GONE);
                div.setVisibility(open ? View.VISIBLE : View.GONE);
                tvArrow.setText(open ? "−" : "+");
                hdr.setStateDescription(open ? "Развёрнуто" : "Свёрнуто");
                if (open) {
                    if (onOpen != null) onOpen.run();
                    revealExpandedSheet(sheet, dp);
                }
            }
        });

        sheet.addView(hdr);
        sheet.addView(div);
        sheet.addView(innerContent);
        sheet.setTag(tvS);
        return sheet;
    }

    // Let the expanded controls clear the floating navigation dock, keeping the heading visible.
    private static void revealExpandedSheet(LinearLayout sheet, float dp) {
        sheet.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int l, int t, int r, int b,
                                                 int oldL, int oldT, int oldR, int oldB) {
                view.removeOnLayoutChangeListener(this);
                if (!view.isShown() || !(view.getParent() instanceof ViewGroup)) return;
                ViewGroup page = (ViewGroup) view.getParent();
                if (!(page.getParent() instanceof android.widget.ScrollView)) return;
                android.widget.ScrollView scroll = (android.widget.ScrollView) page.getParent();
                int visibleBottom = scroll.getScrollY() + scroll.getHeight() - page.getPaddingBottom();
                int offset = Math.min(b - visibleBottom, t - scroll.getScrollY() - dpInt(dp, 8));
                if (offset > 0) scroll.post(() -> {
                    if (view.isShown()) scroll.smoothScrollBy(0, offset);
                });
            }
        });
    }
    public static LinearLayout createSupportIdCopyPill(final Activity activity, float dp,
                                                       final String supportCode, final View.OnClickListener onClick) {
        LinearLayout pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dpInt(dp, 10), dpInt(dp, 6), dpInt(dp, 10), dpInt(dp, 6));
        GradientDrawable idBg = new GradientDrawable();
        idBg.setCornerRadius(dpInt(dp, 999));
        idBg.setColor(0x88111520);
        idBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x24FFFFFF);
        pill.setBackground(idBg);
        pill.setClickable(true);
        EliteUiComponents.attachPressPhysics(pill, 0.94f);
        pill.setOnClickListener(onClick);

        TextView tvIdCode = new TextView(activity);
        tvIdCode.setText(supportCode);
        tvIdCode.setTextSize(10.8f);
        tvIdCode.setTypeface(AppTypography.monoSemiBold(activity));
        tvIdCode.setTextColor(EliteUiComponents.COL_INK);
        tvIdCode.setSingleLine(true);
        pill.addView(tvIdCode);

        EliteUiComponents.PureGlyphView copyGlyph = new EliteUiComponents.PureGlyphView(
                activity, EliteUiComponents.ICON_COPY, 13, EliteUiComponents.COL_CYAN_ICE);
        LinearLayout.LayoutParams cgLp = new LinearLayout.LayoutParams(dpInt(dp, 13), dpInt(dp, 13));
        cgLp.setMargins(dpInt(dp, 6), 0, 0, 0);
        copyGlyph.setLayoutParams(cgLp);
        pill.addView(copyGlyph);
        return pill;
    }

    /**
     * Prominent Style Studio Showcase Card placed on Home and Lab tabs so users immediately
     * discover the 56 Chibi Anime icons, Ultra S, Liquid Glass, Home Screen widgets, Wallpapers & Fonts.
     */
    public static LinearLayout buildStyleStudioShowcaseCard(final Activity activity, float dp,
                                                            boolean compact, final int requestCode) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        int padV = dpInt(dp, compact ? 15 : 17);
        int padH = dpInt(dp, 16);
        card.setPadding(padH, padV, padH, padV);
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                card, dp, EliteUiComponents.COL_CARD_RADIUS_DP,
                EliteUiComponents.PAL_AMETHYST[2], 0.85f, 0.14f, 0.30f);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, dpInt(dp, compact ? 4 : 2), 0, dpInt(dp, compact ? 14 : 16));
        card.setLayoutParams(cardLp);
        card.setClickable(true);
        EliteUiComponents.attachPressPhysics(card, 0.985f);

        java.util.function.BiConsumer<Integer, Boolean> openStudio = (targetPage, forceAnime) -> {
            Intent intent = new Intent(activity, PersonalizationActivity.class);
            intent.putExtra(PersonalizationActivity.EXTRA_PAGE, targetPage);
            if (forceAnime) intent.putExtra(PersonalizationActivity.EXTRA_ANIME_PACK, true);
            activity.startActivityForResult(intent, requestCode);
        };

        // Collapsible drawer holds the 5-icon preview tray + 4 section jump pills (collapsed by default on Home)
        final LinearLayout drawer = new LinearLayout(activity);
        drawer.setOrientation(LinearLayout.VERTICAL);
        final boolean startOpen = !compact;
        drawer.setVisibility(startOpen ? View.VISIBLE : View.GONE);

        // Header row: Chromatic icon + Title/Subtitle on left, "Открыть ›" pill + expand toggle on right
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        topRow.addView(new EliteUiComponents.ChromaticSquircleIconView(
                activity, EliteUiComponents.ICON_PALETTE_GLASS, compact ? 36 : 38, EliteUiComponents.PAL_AMETHYST));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.setMargins(dpInt(dp, 13), 0, dpInt(dp, 10), 0);
        titleCol.setLayoutParams(tcLp);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Студия стиля");
        AppTypography.applyRowTitle(tvTitle);
        if (!compact) tvTitle.setTextSize(17.5f);
        tvTitle.setSingleLine(true);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText("73 аниме-значка · Клавиатура · Ультра S");
        AppTypography.applyBody(tvSub);
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        tvSub.setPadding(0, dpInt(dp, 2), 0, 0);
        titleCol.addView(tvSub);
        topRow.addView(titleCol);

        TextView openPill = new TextView(activity);
        openPill.setText("Открыть ›");
        openPill.setTextSize(12.0f);
        openPill.setTypeface(AppTypography.semiBold(activity));
        openPill.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        openPill.setSingleLine(true);
        openPill.setPadding(dpInt(dp, 11), dpInt(dp, 6), dpInt(dp, 11), dpInt(dp, 6));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dpInt(dp, 999));
        pillBg.setColor(0x22A7DFFF);
        pillBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x48A7DFFF);
        openPill.setBackground(pillBg);
        openPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(openPill, 0.94f);
        openPill.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            openStudio.accept(PersonalizationActivity.LAYOUT, false);
        });
        topRow.addView(openPill);

        final TextView tvExpand = new TextView(activity);
        tvExpand.setText(startOpen ? "−" : "+");
        tvExpand.setTextSize(20f);
        tvExpand.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvExpand.setPadding(dpInt(dp, 10), 0, dpInt(dp, 2), 0);
        tvExpand.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        topRow.addView(tvExpand);

        card.setStateDescription(startOpen ? "Развёрнуто" : "Свёрнуто");
        card.setOnClickListener(v -> {
            HapticEngine.playDockTick(activity, v);
            boolean next = drawer.getVisibility() != View.VISIBLE;
            drawer.setVisibility(next ? View.VISIBLE : View.GONE);
            tvExpand.setText(next ? "−" : "+");
            card.setStateDescription(next ? "Развёрнуто" : "Свёрнуто");
        });
        card.addView(topRow);

        // Live Visual Preview Tray: 5 real Chibi Anime icons inside collapsible drawer
        LinearLayout previewTray = new LinearLayout(activity);
        previewTray.setOrientation(LinearLayout.HORIZONTAL);
        previewTray.setGravity(Gravity.CENTER);
        previewTray.setPadding(dpInt(dp, 8), dpInt(dp, 9), dpInt(dp, 8), dpInt(dp, 9));
        GradientDrawable trayBg = new GradientDrawable();
        trayBg.setCornerRadius(dpInt(dp, 16));
        trayBg.setColor(0x36070B16);
        trayBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x1EFFFFFF);
        previewTray.setBackground(trayBg);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ptLp.setMargins(0, dpInt(dp, 12), 0, dpInt(dp, 10));
        previewTray.setLayoutParams(ptLp);
        previewTray.setClickable(true);
        EliteUiComponents.attachPressPhysics(previewTray, 0.97f);
        previewTray.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            openStudio.accept(PersonalizationActivity.ICONS, true);
        });

        String[] sampleIconNames = new String[]{
                "anime_mecha_cobalt",
                "anime_pirate_captain",
                "anime_ai",
                "anime_camera",
                "anime_peek_bunny"
        };
        int iconH = dpInt(dp, compact ? 44 : 48);
        for (int i = 0; i < sampleIconNames.length; i++) {
            int resId = activity.getResources().getIdentifier(
                    sampleIconNames[i], "drawable", activity.getPackageName());
            if (resId == 0) continue;
            ImageView iv = new ImageView(activity);
            iv.setImageResource(resId);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(0, iconH, 1f);
            ivLp.setMargins(dpInt(dp, 3), 0, dpInt(dp, 3), 0);
            iv.setLayoutParams(ivLp);
            previewTray.addView(iv);
        }
        drawer.addView(previewTray);

        // 4 Quick-Jump Deep-Link Pills: Аниме 73 | Клава | Экран | Обои
        LinearLayout navRow = new LinearLayout(activity);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 36)));

        String[] labels = new String[]{"Аниме 73", "Клава", "Экран", "Обои"};
        int[] pages = new int[]{
                PersonalizationActivity.ICONS,
                PersonalizationActivity.KEYBOARD,
                PersonalizationActivity.LAYOUT,
                PersonalizationActivity.WALLPAPER
        };
        for (int i = 0; i < labels.length; i++) {
            final int targetPage = pages[i];
            final boolean isAnimePill = (i == 0);
            TextView chip = new TextView(activity);
            chip.setText(labels[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setTextSize(11.8f);
            chip.setTypeface(AppTypography.semiBold(activity));
            chip.setTextColor(isAnimePill ? 0xFFF4E8FF : EliteUiComponents.COL_INK);
            GradientDrawable cBg = new GradientDrawable();
            cBg.setCornerRadius(dpInt(dp, 11));
            cBg.setColor(isAnimePill ? 0x3A9B6BFF : 0x1AFFFFFF);
            cBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), isAnimePill ? 0x62C4A0FF : 0x22FFFFFF);
            chip.setBackground(cBg);
            chip.setClickable(true);
            EliteUiComponents.attachPressPhysics(chip, 0.94f);
            chip.setOnClickListener(v -> {
                HapticEngine.playClick(activity, v);
                openStudio.accept(targetPage, isAnimePill);
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            cLp.setMargins(i == 0 ? 0 : dpInt(dp, 4), 0, i == labels.length - 1 ? 0 : dpInt(dp, 4), 0);
            chip.setLayoutParams(cLp);
            navRow.addView(chip);
        }
        drawer.addView(navRow);
        card.addView(drawer);
        return card;
    }

    private static View createLed(Activity activity, float dp, int color, int sizeDp) {
        View dot = new View(activity);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        dot.setBackground(gd);
        dot.setLayoutParams(new LinearLayout.LayoutParams(dpInt(dp, sizeDp), dpInt(dp, sizeDp)));
        return dot;
    }

    private static View createDivider(Activity activity, int leftMarginPx) {
        View div = new View(activity);
        div.setBackgroundColor(EliteUiComponents.COL_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(leftMarginPx, 0, 0, 0);
        div.setLayoutParams(lp);
        return div;
    }

    private static int dpInt(float dp, int v) {
        return (int) (v * dp + 0.5f);
    }
}
