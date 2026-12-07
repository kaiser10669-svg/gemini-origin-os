package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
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
        String osAutoSub = RomProfile.isColorOs(activity) ? "ColorOS 17" : "OriginOS 7";

        View swAuto = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_AUTO,
                "Авто", "Под систему (" + osAutoSub + ")",
                0xFF131B45, 0xFF1D4E70, 0xFF3E3580,
                0xFF6E9BFF, 0xFF2DD4BF,
                false, UiShellTheme.MODE_AUTO.equals(savedMode), listener
        );
        View swClassic = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_CLASSIC,
                "Классика", "Реактор v5.7 · Obsidian",
                0xFF0A0D16, 0xFF11192C, 0xFF0C1220,
                0xFF5B95FF, 0xFF67E8F9,
                true, UiShellTheme.MODE_CLASSIC.equals(savedMode), listener
        );
        View swOrigin = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_ORIGIN7,
                "OriginOS 7", "Atomic Twilight",
                0xFF10163B, 0xFF282E7A, 0xFF5C3CA8,
                0xFF7B8BFF, 0xFFFF4B7D,
                false, UiShellTheme.MODE_ORIGIN7.equals(savedMode), listener
        );
        View swColor = createThemeSwatchCard(
                activity, dp, UiShellTheme.MODE_COLOR17,
                "ColorOS 17", "Aquamorphic Cinema",
                0xFF0A2433, 0xFF0E4D5C, 0xFF157A75,
                0xFF00E68A, 0xFF00D2FF,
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
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 108));
        r1Lp.setMargins(0, 0, 0, dpInt(dp, 10));
        row1.setLayoutParams(r1Lp);
        addGridPair(row1, swAuto, swClassic, dp);
        grid.addView(row1);

        LinearLayout row2 = new LinearLayout(activity);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setClipToPadding(false);
        row2.setClipChildren(false);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 108));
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

    private static LinearLayout createThemeSwatchCard(final Activity activity, float dp, final String targetMode,
                                                      String title, String subtitle,
                                                      int gradTop, int gradMid, int gradBot,
                                                      int dot1, int dot2,
                                                      boolean classicReactorPreview, boolean selected,
                                                      final OnShellModeSelectedListener listener) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 11), dpInt(dp, 10), dpInt(dp, 11), dpInt(dp, 10));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{gradTop, gradMid, gradBot}
        );
        bg.setCornerRadius(dpInt(dp, 20));
        bg.setStroke(dpInt(dp, selected ? 2 : 1), selected ? 0xFFFFFFFF : 0x44FFFFFF);
        card.setBackground(bg);
        if (selected) {
            EliteUiComponents.applyColoredShadow(card, dot1, 8f, dp);
        }
        card.setClickable(true);
        EliteUiComponents.attachPressPhysics(card, 0.94f);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                if (listener != null) {
                    listener.onShellModeSelected(targetMode);
                }
            }
        });

        // Top mini bar inside swatch
        LinearLayout miniTop = new LinearLayout(activity);
        miniTop.setOrientation(LinearLayout.HORIZONTAL);
        miniTop.setGravity(Gravity.CENTER_VERTICAL);
        miniTop.setPadding(dpInt(dp, 7), dpInt(dp, 5), dpInt(dp, 7), dpInt(dp, 5));
        GradientDrawable miniGlass = new GradientDrawable();
        miniGlass.setCornerRadius(dpInt(dp, 10));
        miniGlass.setColor(classicReactorPreview ? 0x26FFFFFF : 0x3AFFFFFF);
        miniGlass.setStroke(dpInt(dp, 1), 0x44FFFFFF);
        miniTop.setBackground(miniGlass);

        if (classicReactorPreview) {
            // Miniature glowing obsidian reactor circle preview
            View miniDial = new View(activity);
            GradientDrawable dialGd = new GradientDrawable();
            dialGd.setShape(GradientDrawable.OVAL);
            dialGd.setColor(0x403B82F6);
            dialGd.setStroke(dpInt(dp, 1), 0xFF67E8F9);
            miniDial.setBackground(dialGd);
            LinearLayout.LayoutParams mdLp = new LinearLayout.LayoutParams(dpInt(dp, 13), dpInt(dp, 13));
            mdLp.setMargins(0, 0, dpInt(dp, 6), 0);
            miniDial.setLayoutParams(mdLp);
            miniTop.addView(miniDial);

            TextView tvTag = new TextView(activity);
            tvTag.setText("v5.7");
            tvTag.setTextSize(9.5f);
            tvTag.setTypeface(AppTypography.monoSemiBold(activity));
            tvTag.setTextColor(0xFF93C5FD);
            miniTop.addView(tvTag);
        } else {
            View swDot1 = createLed(activity, dp, dot1, 9);
            LinearLayout.LayoutParams d1Lp = new LinearLayout.LayoutParams(dpInt(dp, 9), dpInt(dp, 9));
            d1Lp.setMargins(0, 0, dpInt(dp, 4), 0);
            swDot1.setLayoutParams(d1Lp);
            miniTop.addView(swDot1);

            View swDot2 = createLed(activity, dp, dot2, 9);
            swDot2.setLayoutParams(new LinearLayout.LayoutParams(dpInt(dp, 9), dpInt(dp, 9)));
            miniTop.addView(swDot2);
        }

        View flex = new View(activity);
        flex.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        miniTop.addView(flex);

        if (selected) {
            TextView tvCheck = new TextView(activity);
            tvCheck.setText("✓");
            tvCheck.setTextSize(11f);
            tvCheck.setTypeface(AppTypography.bold(activity));
            tvCheck.setTextColor(0xFFFFFFFF);
            miniTop.addView(tvCheck);
        }
        card.addView(miniTop);

        // Twin miniature Bento thumbnails (or subtle obsidian bar for Classic)
        LinearLayout miniBento = new LinearLayout(activity);
        miniBento.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 16));
        mbLp.setMargins(0, dpInt(dp, 5), 0, 0);
        miniBento.setLayoutParams(mbLp);

        View mLeft = new View(activity);
        GradientDrawable mLeftBg = new GradientDrawable();
        mLeftBg.setCornerRadius(dpInt(dp, 6));
        mLeftBg.setColor((classicReactorPreview ? 0x2E000000 : (0x54 << 24)) | (dot1 & 0x00FFFFFF));
        mLeftBg.setStroke(1, 0x3CFFFFFF);
        mLeft.setBackground(mLeftBg);
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        mlLp.setMargins(0, 0, dpInt(dp, 3), 0);
        mLeft.setLayoutParams(mlLp);
        miniBento.addView(mLeft);

        View mRight = new View(activity);
        GradientDrawable mRightBg = new GradientDrawable();
        mRightBg.setCornerRadius(dpInt(dp, 6));
        mRightBg.setColor((classicReactorPreview ? 0x26000000 : (0x46 << 24)) | (dot2 & 0x00FFFFFF));
        mRightBg.setStroke(1, 0x34FFFFFF);
        mRight.setBackground(mRightBg);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        mrLp.setMargins(dpInt(dp, 3), 0, 0, 0);
        mRight.setLayoutParams(mrLp);
        miniBento.addView(mRight);
        card.addView(miniBento);

        View spacer = new View(activity);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        card.addView(spacer);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13f);
        tvT.setTypeface(AppTypography.bold(activity));
        tvT.setTextColor(0xFFFFFFFF);
        tvT.setSingleLine(true);
        card.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(subtitle);
        tvS.setTextSize(10.2f);
        tvS.setTypeface(AppTypography.medium(activity));
        tvS.setTextColor(0xD8EEF4FF);
        tvS.setSingleLine(true);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(tvS);
        return card;
    }

    /**
     * Native OriginOS 7 / ColorOS 17 Top Header Bar (zero clipped pills, 1-tap style switcher modal).
     */
    public static HeaderRefs buildModernTopHeader(final Activity activity, float dp,
                                                  final View.OnClickListener onSkinClick,
                                                  final View.OnClickListener onStatusClick) {
        HeaderRefs refs = new HeaderRefs();
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(dp, 16), dpInt(dp, 42), dpInt(dp, 16), dpInt(dp, 10));
        bar.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout brandCol = new LinearLayout(activity);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBrand = new TextView(activity);
        tvBrand.setText("KaiAssist");
        tvBrand.setTypeface(AppTypography.bold(activity));
        tvBrand.setTextSize(25f);
        tvBrand.setLetterSpacing(-0.03f);
        tvBrand.setTextColor(EliteUiComponents.COL_INK);
        tvBrand.setSingleLine(true);
        brandCol.addView(tvBrand);

        boolean colorSkin = EliteUiComponents.isColorOsSkinActive();
        TextView tvSub = new TextView(activity);
        tvSub.setText(EliteUiComponents.getActiveOsDesignLabel() + " · Системный пульт");
        tvSub.setTextSize(11.5f);
        tvSub.setTypeface(AppTypography.medium(activity));
        tvSub.setTextColor(colorSkin ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_SECONDARY);
        tvSub.setSingleLine(true);
        tvSub.setPadding(0, dpInt(dp, 1), 0, 0);
        brandCol.addView(tvSub);
        bar.addView(brandCol);

        // 1-Tap Style Switcher Capsule (opens 4-mode Style Sheet: Auto / Classic / OriginOS 7 / ColorOS 17)
        LinearLayout skinPill = new LinearLayout(activity);
        skinPill.setOrientation(LinearLayout.HORIZONTAL);
        skinPill.setGravity(Gravity.CENTER_VERTICAL);
        skinPill.setPadding(dpInt(dp, 11), dpInt(dp, 7), dpInt(dp, 11), dpInt(dp, 7));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(skinPill, dp, 999f, true);
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        skLp.setMargins(0, 0, dpInt(dp, 8), 0);
        skinPill.setLayoutParams(skLp);
        skinPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(skinPill, 0.94f);
        skinPill.setOnClickListener(onSkinClick);

        TextView tvSkin = new TextView(activity);
        tvSkin.setText(UiShellTheme.getShortHeaderBadge(EliteUiComponents.getActiveResolvedStyle()) + " ⇄");
        tvSkin.setTextSize(11.3f);
        tvSkin.setTypeface(AppTypography.semiBold(activity));
        tvSkin.setTextColor(colorSkin ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_PLATINUM);
        tvSkin.setSingleLine(true);
        skinPill.addView(tvSkin);
        bar.addView(skinPill);

        // Frosted Status Capsule
        LinearLayout statusPill = new LinearLayout(activity);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dpInt(dp, 11), dpInt(dp, 7), dpInt(dp, 12), dpInt(dp, 7));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(statusPill, dp, 999f, false);
        statusPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusPill, 0.95f);
        statusPill.setOnClickListener(onStatusClick);

        View dot = createLed(activity, dp, EliteUiComponents.COL_LED_GREEN, 6);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(dp, 6), dpInt(dp, 6));
        dotLp.setMargins(0, 0, dpInt(dp, 7), 0);
        dot.setLayoutParams(dotLp);
        statusPill.addView(dot);

        TextView tvStatus = new TextView(activity);
        tvStatus.setTextSize(11.5f);
        tvStatus.setTypeface(AppTypography.semiBold(activity));
        tvStatus.setTextColor(EliteUiComponents.COL_INK);
        tvStatus.setSingleLine(true);
        statusPill.addView(tvStatus);
        bar.addView(statusPill);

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

        // Primary Gradient CTA + Frosted PRO Pill
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setClipToPadding(false);
        btnRow.setClipChildren(false);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 46)));

        boolean colorSkin = EliteUiComponents.isColorOsSkinActive();
        int[] studioCtaPal = colorSkin
                ? new int[]{0xFF00DFAA, 0xFF0EA5E9, 0xFF00C9B8}
                : new int[]{0xFF5B86FF, 0xFF9B5CFF, 0xFF7B6FFF};
        TextView btnOpen = new TextView(activity);
        btnOpen.setText("Открыть студию");
        btnOpen.setGravity(Gravity.CENTER);
        btnOpen.setSingleLine(true);
        btnOpen.setTextSize(13.8f);
        btnOpen.setTypeface(AppTypography.bold(activity));
        btnOpen.setTextColor(colorSkin ? 0xFF04221C : 0xFFFFFFFF);
        btnOpen.setBackground(new EliteUiComponents.ChromaticGradientDrawable(dp, 999f, studioCtaPal[0], studioCtaPal[1], true));
        EliteUiComponents.applyColoredShadow(btnOpen, studioCtaPal[2], 9f, dp);
        EliteUiComponents.TiltLightController.registerView(btnOpen);
        btnOpen.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnOpen, 0.95f);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                activity.startActivity(new Intent(activity, AiEraserActivity.class));
            }
        });
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.32f);
        openLp.setMargins(0, 0, dpInt(dp, 10), 0);
        btnOpen.setLayoutParams(openLp);
        btnRow.addView(btnOpen);

        TextView btnKey = new TextView(activity);
        btnKey.setText("PRO · ID");
        btnKey.setGravity(Gravity.CENTER);
        btnKey.setSingleLine(true);
        btnKey.setTextSize(13.0f);
        btnKey.setTypeface(AppTypography.semiBold(activity));
        btnKey.setTextColor(EliteUiComponents.COL_INK);
        GradientDrawable keyBg = new GradientDrawable();
        keyBg.setCornerRadius(dpInt(dp, 999));
        keyBg.setColor(0x2AFFFFFF);
        keyBg.setStroke(dpInt(dp, 1), 0x36FFFFFF);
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
        btnKey.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.68f));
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
        bentoLp.setMargins(0, dpInt(dp, 12), 0, 0);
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

        TextView btnVoice = createChromaticCtaCapsule(activity, dp, "Голосовой ИИ  ›", EliteUiComponents.PAL_EMERALD, true, false);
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

    public static TextView createChromaticCtaCapsule(Activity activity, float dp, String label,
                                                     int[] palette, boolean darkInk, boolean enableSweep) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setTextSize(12.3f);
        btn.setTypeface(AppTypography.bold(activity));
        btn.setTextColor(darkInk ? 0xFF04221A : 0xFFFFFFFF);
        btn.setBackground(new EliteUiComponents.ChromaticGradientDrawable(dp, 999f, palette[0], palette[1], enableSweep));
        EliteUiComponents.applyColoredShadow(btn, palette[2], 7f, dp);
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.95f);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 38)));
        return btn;
    }

    public static LinearLayout createStudioQuickToolTile(final Activity activity, float dp,
                                                         int iconType, String label, int[] palette,
                                                         final String toolExtra) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dpInt(dp, 4), dpInt(dp, 10), dpInt(dp, 4), dpInt(dp, 9));
        tile.setBackground(new EliteUiComponents.ChromaticGradientDrawable(dp, 18f, palette[0], palette[1], false));
        EliteUiComponents.applyColoredShadow(tile, palette[2], 7f, dp);
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.93f);
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                Intent intent = new Intent(activity, AiEraserActivity.class);
                intent.putExtra(AiEraserActivity.EXTRA_INITIAL_TOOL, toolExtra);
                activity.startActivity(intent);
            }
        });

        tile.addView(new EliteUiComponents.PureGlyphView(activity, iconType, 22, 0xFFFFFFFF));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(11.3f);
        tv.setTypeface(AppTypography.bold(activity));
        tv.setTextColor(0xFFFFFFFF);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dpInt(dp, 6), 0, 0);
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
        tile.setPadding(dpInt(dp, 14), dpInt(dp, 14), dpInt(dp, 14), dpInt(dp, 13));
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                tile, dp, EliteUiComponents.COL_CARD_RADIUS_DP - 2f,
                palette[2], 0.14f, 0.14f, 0.26f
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
        chevron.setTextColor(EliteUiComponents.COL_SECONDARY);
        top.addView(chevron);
        tile.addView(top);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.3f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        tvT.setPadding(0, dpInt(dp, 11), 0, dpInt(dp, 2));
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
        chev.setTextSize(20f);
        chev.setTextColor(EliteUiComponents.COL_TERTIARY);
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
        idBg.setColor(0x36FFFFFF);
        idBg.setStroke(dpInt(dp, 1), 0x4CFFFFFF);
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
