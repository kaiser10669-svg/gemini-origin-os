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
        public View statusDot;
        public TextView statusText;
    }

    public static final class StudioHeroRefs {
        public LinearLayout card;
        public TextView tvBadge;
        public TextView tvStatusSub;
        public TextView btnKey;
    }

    public static final class HomeBentoRefs {
        public LinearLayout row;
        public View masterDot;
        public EliteUiComponents.PrecisionSwitchView masterSwitch;
        public TextView tvBridgeHeadline;
        public TextView tvBridgeSubline;
        public View readinessDot;
        public TextView tvReadinessBig;
        public EliteUiComponents.ReadinessProgressBarView readinessBar;
        public TextView tvReadinessMiniSub;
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
        dlg.show();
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

    /**
     * Quiet Luxury Top Header Bar — Refined Brand Mark + Unified Smoked-Glass Mini-Console.
     */
    public static HeaderRefs buildModernTopHeader(final Activity activity, float dp,
                                                  final View.OnClickListener onSkinClick,
                                                  final View.OnClickListener onStatusClick) {
        HeaderRefs refs = new HeaderRefs();
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(dp, 18), dpInt(dp, 42), dpInt(dp, 18), dpInt(dp, 12));
        bar.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout brandCol = new LinearLayout(activity);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBrand = new TextView(activity);
        tvBrand.setText("KaiAssist");
        tvBrand.setTypeface(AppTypography.bold(activity));
        tvBrand.setTextSize(23.5f);
        tvBrand.setLetterSpacing(-0.025f);
        tvBrand.setTextColor(EliteUiComponents.COL_INK);
        tvBrand.setSingleLine(true);
        brandCol.addView(tvBrand);

        boolean colorSkin = EliteUiComponents.isColorOsSkinActive();
        TextView tvSub = new TextView(activity);
        tvSub.setText(EliteUiComponents.getActiveOsDesignLabel());
        tvSub.setTextSize(11.2f);
        tvSub.setTypeface(AppTypography.regular(activity));
        tvSub.setLetterSpacing(0.01f);
        tvSub.setTextColor(colorSkin ? 0xB88BE8E2 : 0xA8A2ADC2);
        tvSub.setSingleLine(true);
        brandCol.addView(tvSub);
        bar.addView(brandCol);

        // Unified Smoked-Glass Mini-Console (Skin Switcher | Hairline | Status LED)
        LinearLayout console = new LinearLayout(activity);
        console.setOrientation(LinearLayout.HORIZONTAL);
        console.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable consBg = new GradientDrawable();
        consBg.setCornerRadius(dpInt(dp, 999));
        consBg.setColor(0x9E0E111A);
        consBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x24FFFFFF);
        console.setBackground(consBg);

        LinearLayout skinSeg = new LinearLayout(activity);
        skinSeg.setOrientation(LinearLayout.HORIZONTAL);
        skinSeg.setGravity(Gravity.CENTER_VERTICAL);
        skinSeg.setPadding(dpInt(dp, 12), dpInt(dp, 7), dpInt(dp, 10), dpInt(dp, 7));
        skinSeg.setClickable(true);
        EliteUiComponents.attachPressPhysics(skinSeg, 0.94f);
        skinSeg.setOnClickListener(onSkinClick);

        TextView tvSkin = new TextView(activity);
        tvSkin.setText(UiShellTheme.getShortHeaderBadge(EliteUiComponents.getActiveResolvedStyle()) + " ▾");
        tvSkin.setTextSize(11.2f);
        tvSkin.setTypeface(AppTypography.medium(activity));
        tvSkin.setTextColor(0xD8E2E8F5);
        tvSkin.setSingleLine(true);
        skinSeg.addView(tvSkin);
        console.addView(skinSeg);

        View sep = new View(activity);
        sep.setBackgroundColor(0x1CFFFFFF);
        sep.setLayoutParams(new LinearLayout.LayoutParams(1, dpInt(dp, 14)));
        console.addView(sep);

        LinearLayout statusSeg = new LinearLayout(activity);
        statusSeg.setOrientation(LinearLayout.HORIZONTAL);
        statusSeg.setGravity(Gravity.CENTER_VERTICAL);
        statusSeg.setPadding(dpInt(dp, 10), dpInt(dp, 7), dpInt(dp, 12), dpInt(dp, 7));
        statusSeg.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusSeg, 0.94f);
        statusSeg.setOnClickListener(onStatusClick);

        View dot = createLed(activity, dp, EliteUiComponents.COL_LED_GREEN, 6);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(dp, 6), dpInt(dp, 6));
        dotLp.setMargins(0, 0, dpInt(dp, 6), 0);
        dot.setLayoutParams(dotLp);
        statusSeg.addView(dot);

        TextView tvStatus = new TextView(activity);
        tvStatus.setTextSize(11.2f);
        tvStatus.setTypeface(AppTypography.medium(activity));
        tvStatus.setTextColor(EliteUiComponents.COL_INK);
        tvStatus.setSingleLine(true);
        statusSeg.addView(tvStatus);
        console.addView(statusSeg);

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
        cardLp.setMargins(0, dpInt(dp, 4), 0, 0);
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
        tvTitle.setText("AI-Студия Pro");
        tvTitle.setTextSize(23.5f);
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

    /**
     * Twin Atomic Bento Squircle Widgets on Home (Мост ИИ + Готовность / CTS).
     */
    public static HomeBentoRefs buildModernHomeBentoRow(final Activity activity, float dp,
                                                        final EliteUiComponents.PrecisionSwitchView.OnToggleListener onMasterToggle,
                                                        final View.OnClickListener onVoiceClick,
                                                        final View.OnClickListener onReadinessClick,
                                                        final View.OnClickListener onCtsClick) {
        HomeBentoRefs refs = new HomeBentoRefs();
        LinearLayout bentoRow = new LinearLayout(activity);
        bentoRow.setOrientation(LinearLayout.HORIZONTAL);
        bentoRow.setClipChildren(false);
        bentoRow.setClipToPadding(false);
        LinearLayout.LayoutParams bentoLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bentoLp.setMargins(0, dpInt(dp, 14), 0, 0);
        bentoRow.setLayoutParams(bentoLp);

        // Left Atomic Widget: Голосовой мост (Emerald Micro-Atmosphere)
        LinearLayout bridgeCard = new LinearLayout(activity);
        bridgeCard.setOrientation(LinearLayout.VERTICAL);
        bridgeCard.setClipChildren(false);
        bridgeCard.setClipToPadding(false);
        bridgeCard.setPadding(dpInt(dp, 15), dpInt(dp, 15), dpInt(dp, 15), dpInt(dp, 14));
        bridgeCard.setMinimumHeight(dpInt(dp, 168));
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                bridgeCard, dp, EliteUiComponents.COL_CARD_RADIUS_DP,
                EliteUiComponents.PAL_EMERALD[2], 0.14f, 0.12f, 0.28f
        );
        LinearLayout.LayoutParams bLeftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        bLeftLp.setMargins(0, 0, dpInt(dp, 6), 0);
        bridgeCard.setLayoutParams(bLeftLp);

        LinearLayout brTop = new LinearLayout(activity);
        brTop.setOrientation(LinearLayout.HORIZONTAL);
        brTop.setGravity(Gravity.CENTER_VERTICAL);

        View masterDot = createLed(activity, dp, EliteUiComponents.COL_LED_GREEN, 7);
        LinearLayout.LayoutParams mDotLp = new LinearLayout.LayoutParams(dpInt(dp, 7), dpInt(dp, 7));
        mDotLp.setMargins(0, 0, dpInt(dp, 6), 0);
        masterDot.setLayoutParams(mDotLp);
        brTop.addView(masterDot);

        TextView tvBridgeTag = new TextView(activity);
        tvBridgeTag.setText("Мост ИИ");
        tvBridgeTag.setTextSize(12.2f);
        tvBridgeTag.setTypeface(AppTypography.semiBold(activity));
        tvBridgeTag.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvBridgeTag.setSingleLine(true);
        tvBridgeTag.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        brTop.addView(tvBridgeTag);

        EliteUiComponents.PrecisionSwitchView masterSw = new EliteUiComponents.PrecisionSwitchView(
                activity, GeminiPowerService.isMasterEnabled(activity));
        masterSw.setScaleX(0.86f);
        masterSw.setScaleY(0.86f);
        masterSw.setOnToggleListener(onMasterToggle);
        brTop.addView(masterSw);
        bridgeCard.addView(brTop);

        LinearLayout brMid = new LinearLayout(activity);
        brMid.setOrientation(LinearLayout.VERTICAL);
        brMid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brMidLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        brMidLp.setMargins(0, dpInt(dp, 10), 0, dpInt(dp, 10));
        brMid.setLayoutParams(brMidLp);

        TextView tvHead = new TextView(activity);
        tvHead.setText("Активен");
        tvHead.setTextSize(22f);
        tvHead.setTypeface(AppTypography.bold(activity));
        tvHead.setLetterSpacing(-0.025f);
        tvHead.setTextColor(EliteUiComponents.COL_INK);
        tvHead.setSingleLine(true);
        brMid.addView(tvHead);

        TextView tvSub = new TextView(activity);
        tvSub.setText("0,5 с · Вызовов: 00");
        tvSub.setTextSize(11.4f);
        tvSub.setTypeface(AppTypography.monoMedium(activity));
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        tvSub.setPadding(0, dpInt(dp, 3), 0, 0);
        brMid.addView(tvSub);
        bridgeCard.addView(brMid);

        TextView btnVoice = createChromaticCtaCapsule(activity, dp, "Голосовой ИИ  ›", EliteUiComponents.PAL_EMERALD, false, false);
        btnVoice.setOnClickListener(onVoiceClick);
        bridgeCard.addView(btnVoice);
        bentoRow.addView(bridgeCard);

        // Right Atomic Widget: Готовность + CTS (Sapphire Micro-Atmosphere)
        LinearLayout readyCard = new LinearLayout(activity);
        readyCard.setOrientation(LinearLayout.VERTICAL);
        readyCard.setClipChildren(false);
        readyCard.setClipToPadding(false);
        readyCard.setPadding(dpInt(dp, 15), dpInt(dp, 15), dpInt(dp, 15), dpInt(dp, 14));
        readyCard.setMinimumHeight(dpInt(dp, 168));
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                readyCard, dp, EliteUiComponents.COL_CARD_RADIUS_DP,
                EliteUiComponents.PAL_SAPPHIRE[2], 0.86f, 0.14f, 0.30f
        );
        LinearLayout.LayoutParams bRightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        bRightLp.setMargins(dpInt(dp, 6), 0, 0, 0);
        readyCard.setLayoutParams(bRightLp);

        LinearLayout rdTop = new LinearLayout(activity);
        rdTop.setOrientation(LinearLayout.HORIZONTAL);
        rdTop.setGravity(Gravity.CENTER_VERTICAL);
        rdTop.setClickable(true);
        rdTop.setOnClickListener(onReadinessClick);

        View readyDot = createLed(activity, dp, EliteUiComponents.COL_LED_GREEN, 7);
        LinearLayout.LayoutParams rDotLp = new LinearLayout.LayoutParams(dpInt(dp, 7), dpInt(dp, 7));
        rDotLp.setMargins(0, 0, dpInt(dp, 6), 0);
        readyDot.setLayoutParams(rDotLp);
        rdTop.addView(readyDot);

        TextView tvReadyTag = new TextView(activity);
        tvReadyTag.setText("Готовность");
        tvReadyTag.setTextSize(12.2f);
        tvReadyTag.setTypeface(AppTypography.semiBold(activity));
        tvReadyTag.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvReadyTag.setSingleLine(true);
        tvReadyTag.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rdTop.addView(tvReadyTag);

        TextView tvChev = new TextView(activity);
        tvChev.setText("›");
        tvChev.setTextSize(16f);
        tvChev.setTextColor(EliteUiComponents.COL_SECONDARY);
        rdTop.addView(tvChev);
        readyCard.addView(rdTop);

        LinearLayout rdMid = new LinearLayout(activity);
        rdMid.setOrientation(LinearLayout.VERTICAL);
        rdMid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rdMidLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        rdMidLp.setMargins(0, dpInt(dp, 8), 0, dpInt(dp, 10));
        rdMid.setLayoutParams(rdMidLp);
        rdMid.setClickable(true);
        rdMid.setOnClickListener(onReadinessClick);

        TextView tvPct = new TextView(activity);
        tvPct.setText("100%");
        tvPct.setTextSize(28.5f);
        tvPct.setTypeface(AppTypography.monoSemiBold(activity));
        tvPct.setLetterSpacing(-0.04f);
        tvPct.setTextColor(EliteUiComponents.COL_INK);
        tvPct.setSingleLine(true);
        rdMid.addView(tvPct);

        EliteUiComponents.ReadinessProgressBarView readinessBar = new EliteUiComponents.ReadinessProgressBarView(activity);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 5));
        rbLp.setMargins(0, dpInt(dp, 5), 0, dpInt(dp, 6));
        readinessBar.setLayoutParams(rbLp);
        rdMid.addView(readinessBar);

        TextView tvMiniSub = new TextView(activity);
        tvMiniSub.setText("Служба · 2× Питание");
        tvMiniSub.setTextSize(11.3f);
        tvMiniSub.setTypeface(AppTypography.medium(activity));
        tvMiniSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvMiniSub.setSingleLine(true);
        tvMiniSub.setEllipsize(TextUtils.TruncateAt.END);
        rdMid.addView(tvMiniSub);
        readyCard.addView(rdMid);

        TextView btnCts = createChromaticCtaCapsule(activity, dp, "Поиск экрана  ›", EliteUiComponents.PAL_SAPPHIRE, false, false);
        btnCts.setOnClickListener(onCtsClick);
        readyCard.addView(btnCts);
        bentoRow.addView(readyCard);

        refs.row = bentoRow;
        refs.masterDot = masterDot;
        refs.masterSwitch = masterSw;
        refs.tvBridgeHeadline = tvHead;
        refs.tvBridgeSubline = tvSub;
        refs.readinessDot = readyDot;
        refs.tvReadinessBig = tvPct;
        refs.readinessBar = readinessBar;
        refs.tvReadinessMiniSub = tvMiniSub;
        return refs;
    }

    /**
     * Quiet Luxury Tinted Obsidian Glass Capsule CTA (replaces loud neon buttons inside Atomic widgets).
     */
    public static TextView createChromaticCtaCapsule(Activity activity, float dp, String label,
                                                     int[] palette, boolean darkInk, boolean enableSweep) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setTextSize(12.2f);
        btn.setTypeface(AppTypography.semiBold(activity));
        btn.setTextColor(0xF2F6F9FF);
        int rgb = palette[0] & 0x00FFFFFF;
        GradientDrawable glassPill = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(0x2A << 24) | rgb, (0x14 << 24) | rgb}
        );
        glassPill.setCornerRadius(dpInt(dp, 999));
        glassPill.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), (0x4A << 24) | rgb);
        btn.setBackground(glassPill);
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.96f);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 38)));
        return btn;
    }

    /**
     * Luxury Smoked-Obsidian Crystal Key for the 4 Home AI Studio Quick Tools:
     * deep dark crystal tile + subtle internal jewel aura + hairline jewel rim + glowing vector glyph.
     */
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

    public static LinearLayout createBentoTriggerWrapper(Activity activity, float dp, int glowColor) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                card, dp, EliteUiComponents.COL_CARD_RADIUS_DP, glowColor, 0.12f, 0.16f, 0.24f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dpInt(dp, 12));
        card.setLayoutParams(lp);
        return card;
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
        row.addView(sw);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                GeminiPowerService.setPrefEnabled(activity, prefKey, next);
                GeminiPowerService.performHaptic(activity);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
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
        tvS.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        txt.addView(tvS);
        hdr.addView(txt);

        final TextView tvArrow = new TextView(activity);
        tvArrow.setText(startExpanded ? "▾" : "›");
        tvArrow.setTextSize(18f);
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
                tvArrow.setText(open ? "▾" : "›");
            }
        });

        sheet.addView(hdr);
        sheet.addView(div);
        sheet.addView(innerContent);
        sheet.setTag(tvS);
        return sheet;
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
