package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Modular UI builder for Trigger #3 ("Удержание нижней планки") extracted out of InfoActivity.
 * Includes action picker, IME auto-hide, landscape/fullscreen auto-hide, per-pill app blacklist,
 * hold delay, width/height, vertical position with 3 quick presets, horizontal X-offset,
 * and live calibration highlight preview.
 */
public final class BottomPillUiSection {

    public interface HostCallbacks {
        View createCollapsibleSubToggle(String title, LinearLayout panel, boolean initiallyExpanded);
        View createRowDivider(int leftMarginPx);
    }

    private BottomPillUiSection() {
    }

    public static LinearLayout build(final Activity activity, final HostCallbacks host) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);

        final boolean initialEnabled = GeminiPowerService.isPrefEnabled(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_CTS, false);
        final LinearLayout configPanel = new LinearLayout(activity);
        configPanel.setOrientation(LinearLayout.VERTICAL);
        configPanel.setPadding(dpInt(dp, 16), dpInt(dp, 2), dpInt(dp, 16), dpInt(dp, 6));
        configPanel.setAlpha(initialEnabled ? 1.0f : 0.48f);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 16), dpInt(dp, 14), dpInt(dp, 16), dpInt(dp, 10));

        if (EliteUiComponents.isModernShellActive()) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    activity, EliteUiComponents.ICON_BOTTOM_PILL, 38, EliteUiComponents.PAL_CYAN));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(activity, EliteUiComponents.ICON_BOTTOM_PILL, 34, false));
        }

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(dp, 14), 0, dpInt(dp, 12), 0);
        col.setLayoutParams(colLp);

        boolean modern = EliteUiComponents.isModernShellActive();
        TextView tvT = new TextView(activity);
        tvT.setText(modern ? "Нижняя планка" : "3. Удержание нижней планки");
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(modern
                ? "Жест поверх навигации"
                : "Сенсорная зона поверх навигации · свайпы домой сохраняются");
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(dp, 2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        final View[] subToggleRef = new View[1];
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(activity, initialEnabled);
        final Runnable onStateChanged = new Runnable() {
            @Override
            public void run() {
                boolean checked = sw.isChecked();
                GeminiPowerService.setPrefEnabled(activity, GeminiPowerService.PREF_BOTTOM_PILL_CTS, checked);
                GeminiPowerService.performHaptic(activity);
                configPanel.animate().alpha(checked ? 1.0f : 0.48f).setDuration(180L).start();
                if (checked) {
                    configPanel.setVisibility(View.VISIBLE);
                    if (subToggleRef[0] != null) {
                        View arrow = subToggleRef[0].findViewWithTag("sub_toggle_arrow");
                        if (arrow instanceof TextView) {
                            ((TextView) arrow).setText("Свернуть ▴");
                        }
                    }
                }
                GeminiPowerService.reloadTriggerConfigs();
                if (checked && GeminiPowerService.instance == null) {
                    Toast.makeText(activity, "Включите службу в «Система» для работы оверлея планки", Toast.LENGTH_SHORT).show();
                }
            }
        };
        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                onStateChanged.run();
            }
        });
        row.addView(sw);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.setChecked(!sw.isChecked(), true);
                onStateChanged.run();
            }
        });
        block.addView(row);

        // Action picker (15 actions incl. ChatGPT / Perplexity / Alice)
        configPanel.addView(InfoModalsHelper.createTriggerActionPickerRow(
                activity,
                "Действие планки",
                GeminiPowerService.PREF_BOTTOM_PILL_ACTION,
                GeminiPowerService.ACTION_CTS
        ));

        // Keyboard-aware auto-hide toggle
        configPanel.addView(createCompactSwitchRow(
                activity, dp,
                "Автоскрытие при клавиатуре",
                "Отключает зону планки, когда открыт ввод текста",
                GeminiPowerService.PREF_BOTTOM_PILL_IME_HIDE,
                true
        ));

        // Landscape & Fullscreen Games/Video auto-hide toggle
        configPanel.addView(createCompactSwitchRow(
                activity, dp,
                "Скрывать в играх и горизонтальном видео",
                "Автопауза планки в альбомном и полноэкранном режиме (YouTube, игры)",
                GeminiPowerService.PREF_BOTTOM_PILL_LANDSCAPE_HIDE,
                true
        ));

        // Dedicated Bottom-Pill-only App Blacklist row
        configPanel.addView(createPillBlacklistRow(activity, dp));

        // Hold delay slider (300 - 500 ms)
        int curHold = GeminiPowerService.getPrefInt(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS);
        configPanel.addView(createSliderRow(
                activity, dp,
                "Задержка удержания",
                " мс",
                BottomPillOverlayController.MIN_HOLD_MS,
                BottomPillOverlayController.MAX_HOLD_MS,
                10,
                curHold,
                GeminiPowerService.PREF_BOTTOM_PILL_HOLD_MS,
                false
        ));

        // Zone width slider (64 - 220 dp)
        int curW = GeminiPowerService.getPrefInt(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP);
        configPanel.addView(createSliderRow(
                activity, dp,
                "Ширина зоны",
                " dp",
                BottomPillOverlayController.MIN_WIDTH_DP,
                BottomPillOverlayController.MAX_WIDTH_DP,
                4,
                curW,
                GeminiPowerService.PREF_BOTTOM_PILL_WIDTH_DP,
                true
        ));

        // Zone height slider (14 - 52 dp)
        int curH = GeminiPowerService.getPrefInt(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP);
        configPanel.addView(createSliderRow(
                activity, dp,
                "Высота зоны",
                " dp",
                BottomPillOverlayController.MIN_HEIGHT_DP,
                BottomPillOverlayController.MAX_HEIGHT_DP,
                2,
                curH,
                GeminiPowerService.PREF_BOTTOM_PILL_HEIGHT_DP,
                true
        ));

        // Vertical position slider (0 - 120 dp) + 3 quick presets (0 | Above Bar | 56)
        int curOffsetY = GeminiPowerService.getPrefInt(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_Y_DP, BottomPillOverlayController.DEFAULT_OFFSET_Y_DP);
        final int gestureBarHintDp = BottomPillOverlayController.getRecommendedAboveGestureInsetDp(activity);
        configPanel.addView(createVerticalOffsetWithPresetsRow(activity, dp, curOffsetY, gestureBarHintDp));

        // Horizontal X-offset slider (-140 .. +140 dp)
        int curOffsetX = GeminiPowerService.getPrefInt(
                activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_X_DP, BottomPillOverlayController.DEFAULT_OFFSET_X_DP);
        configPanel.addView(createHorizontalOffsetSliderRow(activity, dp, curOffsetX));

        // Visual highlight preview toggle while calibrating
        configPanel.addView(createCompactSwitchRow(
                activity, dp,
                "Подсветить зону на время настройки",
                "Показывает контур зоны касания (при сдвиге ползунков виден автоматически)",
                GeminiPowerService.PREF_BOTTOM_PILL_HIGHLIGHT,
                false
        ));

        // Optional System VoiceInteractionService assistant link
        if (host != null) {
            configPanel.addView(host.createRowDivider(0));
        }
        LinearLayout sysRow = new LinearLayout(activity);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.setGravity(Gravity.CENTER_VERTICAL);
        sysRow.setPadding(0, dpInt(dp, 12), 0, dpInt(dp, 8));
        sysRow.setClickable(true);
        sysRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
                } catch (Throwable t) {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                    } catch (Throwable ignored) {
                    }
                }
            }
        });

        LinearLayout sysTxt = new LinearLayout(activity);
        sysTxt.setOrientation(LinearLayout.VERTICAL);
        sysTxt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvSysT = new TextView(activity);
        tvSysT.setText("Системный ассистент (VoiceInteraction)");
        tvSysT.setTextSize(13f);
        tvSysT.setTypeface(AppTypography.medium());
        tvSysT.setTextColor(EliteUiComponents.COL_PLATINUM);
        sysTxt.addView(tvSysT);

        TextView tvSysS = new TextView(activity);
        OemDriverRegistry.ResolutionResult drvRes = OemDriverRegistry.ensureInitialized(activity);
        String drvId = drvRes.driver.getDriverId();
        String romLabel = drvRes.driver.getDisplayRomName(drvRes.fingerprint);
        if (OemInterceptionDriver.DRIVER_GENERIC.equals(drvId)) {
            tvSysS.setText("Для AOSP / Pixel можно назначить системным ассистентом или оставить Google + оверлей выше");
        } else {
            tvSysS.setText("Для AOSP-прошивок · на " + romLabel + " лучше оставить Google + оверлей выше");
        }
        AppTypography.applyBody(tvSysS);
        tvSysS.setTextSize(11.5f);
        tvSysS.setPadding(0, dpInt(dp, 2), 0, 0);
        sysTxt.addView(tvSysS);
        sysRow.addView(sysTxt);

        TextView sysChev = new TextView(activity);
        sysChev.setText("›");
        sysChev.setTextSize(19f);
        sysChev.setTextColor(EliteUiComponents.COL_TERTIARY);
        sysChev.setPadding(dpInt(dp, 8), 0, 0, 0);
        sysRow.addView(sysChev);
        configPanel.addView(sysRow);

        if (host != null) {
            boolean modernMode = EliteUiComponents.isModernShellActive();
            View toggleBar = host.createCollapsibleSubToggle(
                    modernMode ? "Параметры планки" : "Положение, размеры, исключения и действие",
                    configPanel,
                    !modernMode && initialEnabled
            );
            subToggleRef[0] = toggleBar;
            block.addView(toggleBar);
        }
        block.addView(configPanel);
        return block;
    }

    private static LinearLayout createCompactSwitchRow(
            final Activity activity, float dp,
            String title, String subtitle,
            final String prefKey, boolean defaultVal
    ) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dpInt(dp, 7), 0, dpInt(dp, 5));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(12.5f);
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_PLATINUM);
        col.addView(tvT);

        TextView tvS = new TextView(activity);
        tvS.setText(subtitle);
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        col.addView(tvS);
        row.addView(col);

        boolean cur = GeminiPowerService.isPrefEnabled(activity, prefKey, defaultVal);
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(activity, cur);
        final Runnable onChange = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefEnabled(activity, prefKey, sw.isChecked());
                GeminiPowerService.performHaptic(activity);
                GeminiPowerService.reloadTriggerConfigs();
            }
        };
        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                onChange.run();
            }
        });
        row.addView(sw);
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.setChecked(!sw.isChecked(), true);
                onChange.run();
            }
        });
        return row;
    }

    private static LinearLayout createPillBlacklistRow(final Activity activity, final float dp) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 11), dpInt(dp, 9), dpInt(dp, 11), dpInt(dp, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dpInt(dp, 4), 0, dpInt(dp, 8));
        row.setLayoutParams(lp);
        row.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(activity);
        tvLbl.setText("Исключения только для планки");
        tvLbl.setTextSize(12f);
        tvLbl.setTypeface(AppTypography.medium());
        tvLbl.setTextColor(EliteUiComponents.COL_PLATINUM);
        col.addView(tvLbl);

        TextView tvSub = new TextView(activity);
        tvSub.setText("Скрыть планку в выбранных играх / мессенджерах (кнопка питания остаётся)");
        tvSub.setTextSize(10.5f);
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        col.addView(tvSub);
        row.addView(col);

        final TextView tvCount = new TextView(activity);
        int cnt = GeminiPowerService.getBottomPillExcludedPackages(activity).size();
        tvCount.setText((cnt > 0 ? (cnt + " прил.") : "Нет") + "  ›");
        tvCount.setTextSize(12f);
        tvCount.setTypeface(AppTypography.medium());
        tvCount.setTextColor(EliteUiComponents.COL_GOLD);
        tvCount.setPadding(dpInt(dp, 8), 0, 0, 0);
        row.addView(tvCount);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                showBottomPillBlacklistDialog(activity, dp, new Runnable() {
                    @Override
                    public void run() {
                        int n = GeminiPowerService.getBottomPillExcludedPackages(activity).size();
                        tvCount.setText((n > 0 ? (n + " прил.") : "Нет") + "  ›");
                    }
                });
            }
        });
        return row;
    }

    private static LinearLayout createVerticalOffsetWithPresetsRow(
            final Activity activity, final float dp,
            int initialVal, final int gestureBarHintDp
    ) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 6));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLbl = new TextView(activity);
        tvLbl.setText("Положение по вертикали");
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(tvLbl);

        final TextView tvVal = new TextView(activity);
        tvVal.setText(formatVerticalOffsetLabel(initialVal, gestureBarHintDp));
        tvVal.setTextSize(11.5f);
        tvVal.setTypeface(AppTypography.medium());
        tvVal.setFontFeatureSettings("tnum");
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        head.addView(tvVal);
        wrap.addView(head);

        final EliteUiComponents.PrecisionSliderView slider = new EliteUiComponents.PrecisionSliderView(
                activity,
                BottomPillOverlayController.MIN_OFFSET_Y_DP,
                BottomPillOverlayController.MAX_OFFSET_Y_DP,
                2,
                initialVal
        );

        // 3 Quick Presets row: У края · 0 | Над полосой · ~22 | Выше меню · 56
        final int[] presetValues = new int[]{0, gestureBarHintDp, 56};
        final String[] presetLabels = new String[]{
                "У края · 0",
                "Над полосой · " + gestureBarHintDp,
                "Выше меню · 56"
        };
        final TextView[] presetChips = new TextView[3];
        LinearLayout presetRow = new LinearLayout(activity);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        prLp.setMargins(0, dpInt(dp, 2), 0, dpInt(dp, 4));
        presetRow.setLayoutParams(prLp);

        final Runnable refreshPresets = new Runnable() {
            @Override
            public void run() {
                int cur = slider.getValue();
                for (int i = 0; i < 3; i++) {
                    boolean active = (cur == presetValues[i]);
                    stylePresetChip(presetChips[i], dp, active);
                }
            }
        };

        for (int i = 0; i < 3; i++) {
            final int pVal = presetValues[i];
            TextView chip = new TextView(activity);
            chip.setText(presetLabels[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setTextSize(10.8f);
            chip.setPadding(dpInt(dp, 6), dpInt(dp, 6), dpInt(dp, 6), dpInt(dp, 6));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            cLp.setMargins(i == 0 ? 0 : dpInt(dp, 4), 0, i == 2 ? 0 : dpInt(dp, 4), 0);
            chip.setLayoutParams(cLp);
            chip.setClickable(true);
            EliteUiComponents.attachPressPhysics(chip, 0.95f);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.performHaptic(activity);
                    slider.setValue(pVal);
                    tvVal.setText(formatVerticalOffsetLabel(pVal, gestureBarHintDp));
                    GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_Y_DP, pVal);
                    GeminiPowerService.reloadTriggerConfigs();
                    GeminiPowerService.pulseBottomPillCalibrationPreview(1400L);
                    refreshPresets.run();
                }
            });
            presetChips[i] = chip;
            presetRow.addView(chip);
        }

        slider.setOnValueChangeListener(new EliteUiComponents.PrecisionSliderView.OnValueChangeListener() {
            @Override
            public void onValueChanged(int value, boolean fromUser) {
                tvVal.setText(formatVerticalOffsetLabel(value, gestureBarHintDp));
                GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_Y_DP, value);
                GeminiPowerService.reloadTriggerConfigs();
                GeminiPowerService.pulseBottomPillCalibrationPreview(1400L);
                refreshPresets.run();
            }
        });
        wrap.addView(slider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 32)
        ));
        refreshPresets.run();
        wrap.addView(presetRow);
        return wrap;
    }

    private static LinearLayout createHorizontalOffsetSliderRow(
            final Activity activity, final float dp, int initialVal
    ) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 4));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLbl = new TextView(activity);
        tvLbl.setText("Сдвиг по горизонтали (X)");
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(tvLbl);

        final TextView tvVal = new TextView(activity);
        tvVal.setText(formatHorizontalOffsetLabel(initialVal));
        tvVal.setTextSize(11.5f);
        tvVal.setTypeface(AppTypography.medium());
        tvVal.setFontFeatureSettings("tnum");
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        head.addView(tvVal);
        wrap.addView(head);

        final EliteUiComponents.PrecisionSliderView slider = new EliteUiComponents.PrecisionSliderView(
                activity,
                BottomPillOverlayController.MIN_OFFSET_X_DP,
                BottomPillOverlayController.MAX_OFFSET_X_DP,
                4,
                initialVal
        );
        slider.setOnValueChangeListener(new EliteUiComponents.PrecisionSliderView.OnValueChangeListener() {
            @Override
            public void onValueChanged(int value, boolean fromUser) {
                tvVal.setText(formatHorizontalOffsetLabel(value));
                GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_X_DP, value);
                GeminiPowerService.reloadTriggerConfigs();
                GeminiPowerService.pulseBottomPillCalibrationPreview(1400L);
            }
        });

        // Tap readout label to snap cleanly back to 0 dp center!
        tvVal.setClickable(true);
        tvVal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                slider.setValue(0);
                tvVal.setText(formatHorizontalOffsetLabel(0));
                GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_BOTTOM_PILL_OFFSET_X_DP, 0);
                GeminiPowerService.reloadTriggerConfigs();
                GeminiPowerService.pulseBottomPillCalibrationPreview(1400L);
            }
        });

        wrap.addView(slider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 32)
        ));
        return wrap;
    }

    private static LinearLayout createSliderRow(
            final Activity activity, float dp,
            String label, final String suffix,
            int minVal, int maxVal, int step,
            int initialVal, final String prefKey,
            final boolean pulsePillPreview
    ) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 4));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLbl = new TextView(activity);
        tvLbl.setText(label);
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(tvLbl);

        final TextView tvVal = new TextView(activity);
        tvVal.setText(initialVal + suffix);
        tvVal.setTextSize(11.5f);
        tvVal.setTypeface(AppTypography.medium());
        tvVal.setFontFeatureSettings("tnum");
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        head.addView(tvVal);
        wrap.addView(head);

        EliteUiComponents.PrecisionSliderView slider = new EliteUiComponents.PrecisionSliderView(
                activity, minVal, maxVal, step, initialVal
        );
        slider.setOnValueChangeListener(new EliteUiComponents.PrecisionSliderView.OnValueChangeListener() {
            @Override
            public void onValueChanged(int value, boolean fromUser) {
                tvVal.setText(value + suffix);
                GeminiPowerService.setPrefInt(activity, prefKey, value);
                GeminiPowerService.reloadTriggerConfigs();
                if (pulsePillPreview) {
                    GeminiPowerService.pulseBottomPillCalibrationPreview(1400L);
                }
            }
        });
        wrap.addView(slider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 32)
        ));
        return wrap;
    }

    private static void stylePresetChip(TextView tv, float dp, boolean active) {
        tv.setTypeface(active ? AppTypography.semiBold() : AppTypography.medium());
        tv.setTextColor(active ? EliteUiComponents.COL_INK : EliteUiComponents.COL_SECONDARY);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpInt(dp, 99));
        bg.setColor(active ? 0x365B95FF : 0x12FFFFFF);
        bg.setStroke(dpInt(dp, 1), active ? 0x885B95FF : 0x20FFFFFF);
        tv.setBackground(bg);
    }

    private static String formatVerticalOffsetLabel(int dpVal, int gestureBarHintDp) {
        if (dpVal <= 0) {
            return "0 dp · у края";
        }
        if (Math.abs(dpVal - gestureBarHintDp) <= 1) {
            return dpVal + " dp · над полосой";
        }
        return dpVal + " dp от низа";
    }

    private static String formatHorizontalOffsetLabel(int dpVal) {
        if (dpVal == 0) {
            return "0 dp · центр";
        }
        return dpVal < 0 ? ("← " + Math.abs(dpVal) + " dp") : (dpVal + " dp →");
    }

    private static final class AppEntry {
        final String pkg;
        final String label;

        AppEntry(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private static void showBottomPillBlacklistDialog(
            final Activity activity, final float dp, final Runnable onUpdated
    ) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.76f);
        }

        final Set<String> selected = new HashSet<String>(GeminiPowerService.getBottomPillExcludedPackages(activity));
        final List<AppEntry> allApps = new ArrayList<AppEntry>();
        final boolean[] loadedRef = new boolean[]{false};

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(dp, 16), dpInt(dp, 20), dpInt(dp, 16), dpInt(dp, 20));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 14));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x525B95FF, 0x1EFFFFFF, 0x0AFFFFFF
        ));

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Исключения нижней планки");
        tvTitle.setTextSize(15.5f);
        tvTitle.setTypeface(AppTypography.semiBold());
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        card.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText("В выбранных приложениях скроется только нижняя планка — кнопка питания и Back Tap продолжат работать.");
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSub.setPadding(0, dpInt(dp, 4), 0, dpInt(dp, 10));
        card.addView(tvSub);

        EditText etSearch = new EditText(activity);
        etSearch.setHint("Поиск приложения...");
        etSearch.setSingleLine(true);
        etSearch.setTextSize(13f);
        etSearch.setTextColor(EliteUiComponents.COL_INK);
        etSearch.setHintTextColor(EliteUiComponents.COL_TERTIARY);
        etSearch.setPadding(dpInt(dp, 12), dpInt(dp, 8), dpInt(dp, 12), dpInt(dp, 8));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setCornerRadius(dpInt(dp, 12));
        sBg.setColor(0xFF101522);
        sBg.setStroke(dpInt(dp, 1), 0x2AFFFFFF);
        etSearch.setBackground(sBg);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sLp.setMargins(0, 0, 0, dpInt(dp, 10));
        etSearch.setLayoutParams(sLp);
        card.addView(etSearch);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 320));
        scroll.setLayoutParams(scLp);

        final LinearLayout listBox = new LinearLayout(activity);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox);
        card.addView(scroll);

        final Runnable[] renderRef = new Runnable[1];
        final String[] queryRef = new String[]{""};
        final TextView[] saveBtnRef = new TextView[1];
        renderRef[0] = new Runnable() {
            @Override
            public void run() {
                listBox.removeAllViews();
                if (saveBtnRef[0] != null) {
                    int selCnt = selected.size();
                    saveBtnRef[0].setText(selCnt > 0 ? ("Сохранить (" + selCnt + ")") : "Сохранить");
                }
                if (!loadedRef[0]) {
                    TextView tvLoad = new TextView(activity);
                    tvLoad.setText("Загрузка списка приложений…");
                    tvLoad.setGravity(Gravity.CENTER);
                    tvLoad.setTextSize(12.5f);
                    tvLoad.setTextColor(EliteUiComponents.COL_SECONDARY);
                    tvLoad.setPadding(dpInt(dp, 12), dpInt(dp, 28), dpInt(dp, 12), dpInt(dp, 28));
                    listBox.addView(tvLoad);
                    return;
                }
                String q = queryRef[0].toLowerCase(Locale.ROOT);
                int shown = 0;
                for (final AppEntry app : allApps) {
                    if (!q.isEmpty()
                            && !app.label.toLowerCase(Locale.ROOT).contains(q)
                            && !app.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                        continue;
                    }
                    shown++;
                    final boolean isSel = selected.contains(app.pkg);
                    LinearLayout item = new LinearLayout(activity);
                    item.setOrientation(LinearLayout.HORIZONTAL);
                    item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setPadding(dpInt(dp, 11), dpInt(dp, 9), dpInt(dp, 11), dpInt(dp, 9));
                    LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    iLp.setMargins(0, 0, 0, dpInt(dp, 5));
                    item.setLayoutParams(iLp);
                    item.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                            dp, 11f,
                            isSel ? EliteUiComponents.COL_ACCENT_SOFT : EliteUiComponents.COL_WELL,
                            isSel ? EliteUiComponents.COL_ACCENT_SOFT : EliteUiComponents.COL_WELL,
                            isSel ? 0x485B95FF : 0x16FFFFFF, 0x10FFFFFF, 0x06FFFFFF
                    ));

                    LinearLayout tc = new LinearLayout(activity);
                    tc.setOrientation(LinearLayout.VERTICAL);
                    tc.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    TextView tvN = new TextView(activity);
                    tvN.setText(app.label);
                    tvN.setTextSize(13f);
                    tvN.setTypeface(isSel ? AppTypography.semiBold() : AppTypography.medium());
                    tvN.setTextColor(EliteUiComponents.COL_INK);
                    tc.addView(tvN);

                    TextView tvP = new TextView(activity);
                    tvP.setText(app.pkg);
                    tvP.setTextSize(10.5f);
                    tvP.setTextColor(EliteUiComponents.COL_TERTIARY);
                    tc.addView(tvP);
                    item.addView(tc);

                    TextView tvMark = new TextView(activity);
                    tvMark.setText(isSel ? "Скрыто" : "Вкл");
                    tvMark.setTextSize(11.5f);
                    tvMark.setTypeface(AppTypography.medium());
                    tvMark.setTextColor(isSel ? EliteUiComponents.COL_GOLD : EliteUiComponents.COL_TERTIARY);
                    item.addView(tvMark);

                    item.setClickable(true);
                    item.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            GeminiPowerService.performHaptic(activity);
                            if (selected.contains(app.pkg)) {
                                selected.remove(app.pkg);
                            } else {
                                selected.add(app.pkg);
                            }
                            renderRef[0].run();
                        }
                    });
                    listBox.addView(item);
                }
                if (shown == 0) {
                    TextView tvEmpty = new TextView(activity);
                    tvEmpty.setText("Ничего не найдено");
                    tvEmpty.setGravity(Gravity.CENTER);
                    tvEmpty.setTextSize(12.5f);
                    tvEmpty.setTextColor(EliteUiComponents.COL_TERTIARY);
                    tvEmpty.setPadding(dpInt(dp, 12), dpInt(dp, 24), dpInt(dp, 12), dpInt(dp, 24));
                    listBox.addView(tvEmpty);
                }
            }
        };
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                queryRef[0] = s != null ? s.toString().trim() : "";
                renderRef[0].run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        renderRef[0].run();

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brLp.setMargins(0, dpInt(dp, 12), 0, 0);
        btnRow.setLayoutParams(brLp);

        TextView btnClear = new TextView(activity);
        btnClear.setText("Очистить");
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setTextSize(13f);
        btnClear.setTypeface(AppTypography.medium());
        btnClear.setTextColor(EliteUiComponents.COL_SECONDARY);
        btnClear.setPadding(dpInt(dp, 14), dpInt(dp, 11), dpInt(dp, 14), dpInt(dp, 11));
        GradientDrawable cbBg = new GradientDrawable();
        cbBg.setCornerRadius(dpInt(dp, 99));
        cbBg.setColor(0x18FFFFFF);
        btnClear.setBackground(cbBg);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clLp.setMargins(0, 0, dpInt(dp, 8), 0);
        btnClear.setLayoutParams(clLp);
        btnClear.setClickable(true);
        btnClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                selected.clear();
                renderRef[0].run();
            }
        });
        btnRow.addView(btnClear);

        TextView btnSave = new TextView(activity);
        saveBtnRef[0] = btnSave;
        int initSel = selected.size();
        btnSave.setText(initSel > 0 ? ("Сохранить (" + initSel + ")") : "Сохранить");
        btnSave.setGravity(Gravity.CENTER);
        btnSave.setTextSize(13f);
        btnSave.setTypeface(AppTypography.semiBold());
        btnSave.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnSave.setPadding(dpInt(dp, 14), dpInt(dp, 11), dpInt(dp, 14), dpInt(dp, 11));
        GradientDrawable svBg = new GradientDrawable();
        svBg.setCornerRadius(dpInt(dp, 99));
        svBg.setColor(EliteUiComponents.COL_CTA_BG);
        btnSave.setBackground(svBg);
        btnSave.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
        btnSave.setClickable(true);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                GeminiPowerService.setBottomPillExcludedPackages(activity, selected);
                if (onUpdated != null) onUpdated.run();
                dialog.dismiss();
            }
        });
        btnRow.addView(btnSave);
        card.addView(btnRow);

        outer.addView(card);
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();

        // Load installed launcher packages off the UI thread to keep 120 Hz opening completely jank-free
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> loaded = loadLaunchableApps(activity);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                            return;
                        }
                        allApps.clear();
                        allApps.addAll(loaded);
                        loadedRef[0] = true;
                        renderRef[0].run();
                    }
                });
            }
        }, "BottomPillAppLoader").start();
    }

    private static List<AppEntry> loadLaunchableApps(Activity activity) {
        List<AppEntry> out = new ArrayList<AppEntry>();
        Set<String> seen = new HashSet<String>();
        PackageManager pm = activity.getPackageManager();
        if (pm == null) return out;
        try {
            Intent main = new Intent(Intent.ACTION_MAIN);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri == null || ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || pkg.isEmpty() || pkg.equals(activity.getPackageName()) || !seen.add(pkg)) {
                        continue;
                    }
                    CharSequence lbl = ri.loadLabel(pm);
                    out.add(new AppEntry(pkg, lbl != null && lbl.length() > 0 ? lbl.toString() : pkg));
                }
            }
        } catch (Throwable ignored) {
        }
        // Include any saved packages even if not in launcher list
        for (String savedPkg : GeminiPowerService.getBottomPillExcludedPackages(activity)) {
            if (seen.add(savedPkg)) {
                String lbl = savedPkg;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(savedPkg, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && cs.length() > 0) lbl = cs.toString();
                } catch (Throwable ignored) {
                }
                out.add(new AppEntry(savedPkg, lbl));
            }
        }
        final Set<String> currentSelected = GeminiPowerService.getBottomPillExcludedPackages(activity);
        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                boolean sa = currentSelected.contains(a.pkg);
                boolean sb = currentSelected.contains(b.pkg);
                if (sa != sb) return sa ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    private static int dpInt(float dp, int v) {
        return (int) (v * dp + 0.5f);
    }
}
