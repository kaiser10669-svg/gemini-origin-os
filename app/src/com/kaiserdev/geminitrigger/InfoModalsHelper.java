package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Modular action picker & What's New dialogs extracted from InfoActivity.
 */
public final class InfoModalsHelper {

    private InfoModalsHelper() {
    }

    public static LinearLayout createTriggerActionPickerRow(
            final Activity activity, final String label, final String prefKey, final int defaultAction
    ) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(dp, 11), dpInt(dp, 9), dpInt(dp, 11), dpInt(dp, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, dpInt(dp, 8), 0, dpInt(dp, 4));
        row.setLayoutParams(lp);
        row.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));

        TextView tvLbl = new TextView(activity);
        tvLbl.setText(label);
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvLbl);

        int saved = GeminiPowerService.getPrefInt(activity, prefKey, defaultAction);
        final TextView tvVal = new TextView(activity);
        tvVal.setText(GeminiPowerService.getTriggerActionLabel(saved) + "  ›");
        tvVal.setTextSize(12f);
        tvVal.setTypeface(AppTypography.medium());
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(tvVal);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                openTriggerActionPickerDialog(activity, label, prefKey, defaultAction, tvVal);
            }
        });
        return row;
    }

    public static void openTriggerActionPickerDialog(
            final Activity activity, String title, final String prefKey,
            final int defaultAction, final TextView targetLabel
    ) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.74f);
        }

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 16));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 14));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x52E5C47E, 0x1EFFFFFF, 0x0AFFFFFF
        ));

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(15.5f);
        tvT.setTypeface(AppTypography.semiBold());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setPadding(0, 0, 0, dpInt(dp, 10));
        card.addView(tvT);

        ScrollView optScroll = new ScrollView(activity);
        optScroll.setVerticalScrollBarEnabled(false);
        optScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout optList = new LinearLayout(activity);
        optList.setOrientation(LinearLayout.VERTICAL);

        int current = GeminiPowerService.getPrefInt(activity, prefKey, defaultAction);
        String[] labels = GeminiPowerService.TRIGGER_ACTION_LABELS;
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (i == current);
            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dpInt(dp, 12), dpInt(dp, 11), dpInt(dp, 12), dpInt(dp, 11));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            iLp.setMargins(0, 0, 0, dpInt(dp, 6));
            item.setLayoutParams(iLp);
            item.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 12f,
                    selected ? EliteUiComponents.COL_ACCENT_SOFT : EliteUiComponents.COL_WELL,
                    selected ? EliteUiComponents.COL_ACCENT_SOFT : EliteUiComponents.COL_WELL,
                    selected ? 0x485B95FF : 0x16FFFFFF,
                    0x10FFFFFF, 0x06FFFFFF
            ));
            TextView tvOpt = new TextView(activity);
            tvOpt.setText(labels[i]);
            tvOpt.setTextSize(13.5f);
            tvOpt.setTypeface(selected ? AppTypography.semiBold(activity) : AppTypography.medium(activity));
            tvOpt.setTextColor(selected ? EliteUiComponents.COL_INK : EliteUiComponents.COL_PLATINUM);
            tvOpt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.addView(tvOpt);

            if (selected) {
                TextView chk = new TextView(activity);
                chk.setText("✓");
                chk.setTextSize(14f);
                chk.setTextColor(EliteUiComponents.COL_GOLD);
                item.addView(chk);
            }
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.setPrefInt(activity, prefKey, idx);
                    GeminiPowerService.performHaptic(activity);
                    if (targetLabel != null) {
                        targetLabel.setText(GeminiPowerService.getTriggerActionLabel(idx) + "  ›");
                    }
                    dialog.dismiss();
                }
            });
            optList.addView(item);
        }
        optScroll.addView(optList);
        card.addView(optScroll);

        outer.addView(card);
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    public static void showWhatsNewDialog(final Activity activity) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.76f);
        }

        final int codeToSave = (int) Math.max(51L, AppUpdateManager.getCurrentVersionCode(activity));
        final Runnable markShown = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, codeToSave);
            }
        };
        dialog.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(android.content.DialogInterface d) {
                markShown.run();
            }
        });

        ScrollView scrollOuter = new ScrollView(activity);
        scrollOuter.setVerticalScrollBarEnabled(false);

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(dp, 16), dpInt(dp, 18), dpInt(dp, 16), dpInt(dp, 18));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 20), dpInt(dp, 20), dpInt(dp, 20), dpInt(dp, 18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x488AB4F8, 0x22FFFFFF, 0x18FFFFFF
        ));
        EliteUiComponents.TiltLightController.registerView(card);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("KaiAssist v" + AppUpdateManager.getShortCurrentVersion(activity));
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setPadding(0, 0, 0, dpInt(dp, 12));
        card.addView(tvTitle);

        card.addView(createPillarRow(
                activity, dp,
                EliteUiComponents.ICON_BOTTOM_PILL,
                "Умная нижняя планка: игры, пресеты, сдвиг X/Y и свои исключения",
                "Добавлено автоскрытие в альбомном и полноэкранном режиме (YouTube, игры), сдвиг по горизонтали (X), 3 быстрых пресета по вертикали (0 / 22 / 56 dp), отдельный чёрный список приложений только для планки и чистый выход из CTS без мелькания рабочего стола."
        ));
        card.addView(createPillarRow(
                activity, dp,
                EliteUiComponents.ICON_DESIGN_CRAFT,
                "AI-Студия Pro: шторка «До / После», Undo/Redo, Поделиться и фоновая загрузка",
                "Интерактивная шторка сравнения прямо на фото, многошаговый Undo/Redo для штрихов маски и до 10 шагов фото, мгновенная отправка результата в мессенджеры и надёжная фоновая загрузка Ultra AI (1,23 ГБ) через Foreground Service с прогрессом в шторке."
        ));
        card.addView(createPillarRow(
                activity, dp,
                EliteUiComponents.ICON_VOICE_WAVE,
                "Выбор действия для кнопки питания 0,5 с + ChatGPT, Perplexity и Алиса",
                "Теперь можно назначить любое из 15 действий на удержание питания 0,5 с и на все жесты — включая ChatGPT, Perplexity AI и Яндекс Алису (удобно без VPN/DNS)."
        ));
        card.addView(createPillarRow(
                activity, dp,
                EliteUiComponents.ICON_OTA_LIVE,
                "Новое имя KaiAssist, -3,2 МБ APK и надёжная привязка ID к железу",
                "Приложение получило собственное независимое имя KaiAssist, видеофоны сжаты в H.265/HEVC, а Support ID и Pro-доступ теперь опираются на аппаратный Widevine TEE — привязка сохраняется и автоматически восстанавливается даже после полного удаления и переустановки."
        ));

        TextView tvThanks = new TextView(activity);
        tvThanks.setText("Особая благодарность тестировщику Hongmi за поиск багов и вклад в развитие приложения.");
        tvThanks.setTextSize(12f);
        tvThanks.setTypeface(AppTypography.medium(activity));
        tvThanks.setLineSpacing(dpInt(dp, 2), 1f);
        tvThanks.setGravity(Gravity.CENTER);
        tvThanks.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvThanks.setPadding(dpInt(dp, 12), dpInt(dp, 11), dpInt(dp, 12), dpInt(dp, 11));
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        thLp.setMargins(0, dpInt(dp, 8), 0, dpInt(dp, 14));
        tvThanks.setLayoutParams(thLp);
        tvThanks.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 14f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x24FFFFFF, 0x18FFFFFF, 0x16FFFFFF
        ));
        card.addView(tvThanks);

        TextView btnOk = new TextView(activity);
        btnOk.setText("Отлично");
        btnOk.setGravity(Gravity.CENTER);
        btnOk.setTextSize(14f);
        btnOk.setTypeface(AppTypography.semiBold(activity));
        btnOk.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnOk.setPadding(dpInt(dp, 16), dpInt(dp, 13), dpInt(dp, 16), dpInt(dp, 13));
        GradientDrawable okBg = new GradientDrawable();
        okBg.setCornerRadius(dpInt(dp, 999));
        okBg.setColor(EliteUiComponents.COL_CTA_BG);
        btnOk.setBackground(okBg);
        btnOk.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnOk, 0.96f);
        btnOk.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity, v);
                markShown.run();
                dialog.dismiss();
            }
        });
        card.addView(btnOk);

        outer.addView(card);
        scrollOuter.addView(outer);
        dialog.setContentView(scrollOuter);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private static LinearLayout createPillarRow(Activity activity, float dp, int iconType, String title, String desc) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dpInt(dp, 6), 0, dpInt(dp, 8));

        EliteUiComponents.MonochromeIconWell icon = new EliteUiComponents.MonochromeIconWell(activity, iconType, 34, true);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dpInt(dp, 34), dpInt(dp, 34));
        iLp.setMargins(0, dpInt(dp, 2), dpInt(dp, 12), 0);
        icon.setLayoutParams(iLp);
        row.addView(icon);

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvD = new TextView(activity);
        tvD.setText(desc);
        tvD.setTextSize(11.8f);
        tvD.setLineSpacing(dpInt(dp, 2), 1f);
        tvD.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvD.setPadding(0, dpInt(dp, 2), 0, 0);
        col.addView(tvD);

        row.addView(col);
        return row;
    }

    private static int dpInt(float dp, int v) {
        return (int) (v * dp + 0.5f);
    }
}
