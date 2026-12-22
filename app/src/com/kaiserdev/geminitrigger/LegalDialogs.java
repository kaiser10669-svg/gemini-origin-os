package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Open-Source Licenses, CreativeML OpenRAIL-M Use-based Restrictions,
 * and Trademark Disclaimer modal dialog (RF Civil Code Part 4 compliance).
 */
public final class LegalDialogs {

    private LegalDialogs() {
    }

    private static int dp(Activity a, float v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float density(Activity a) {
        return a.getResources().getDisplayMetrics().density;
    }

    public static void showOpenSourceLicensesDialog(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) {
            return;
        }
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.80f);
        }

        final float d = density(a);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                d, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x448AB4F8, 0x20FFFFFF, 0x16FFFFFF
        ));

        TextView tvTitle = new TextView(a);
        tvTitle.setText("Лицензии ПО и товарные знаки");
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setTextSize(17.5f);
        card.addView(tvTitle);

        TextView tvSub = new TextView(a);
        tvSub.setText("Уведомления о правообладателях, открытых компонентах (Apache 2.0 / MIT / OFL) и ограничениях CreativeML OpenRAIL-M.");
        AppTypography.applyBody(tvSub);
        tvSub.setPadding(0, dp(a, 5), 0, dp(a, 12));
        card.addView(tvSub);

        card.addView(createLicenseSection(a, d,
                "Товарные знаки и независимость",
                "Google, Android, Google Gemini, Circle to Search, OpenAI, ChatGPT, Perplexity, Vivo, iQOO, OriginOS, OPPO, OnePlus, Realme, ColorOS и Яндекс являются товарными знаками соответствующих правообладателей.\n\n"
                        + "KaiAssist является независимой утилитой KAI Studio (kaistudio.ru) и не аффилировано, не спонсируется и не одобрено указанными компаниями."
        ));

        card.addView(createLicenseSection(a, d,
                "Нейросети AI-Ластика (локально на устройстве)",
                "• LaMa (Large Mask Inpainting) — Samsung AI / OpenCV Zoo · Apache License 2.0\n"
                        + "• SlimSAM-77 — Zhiheng Chen et al. / Xenova · Apache License 2.0\n"
                        + "• YOLOX-s — Megvii / OpenCV Zoo · Apache License 2.0\n"
                        + "• Realistic Vision 5.1 Inpainting (опциональный модуль Ultra) — SG_161222 / latentdivergence · CreativeML OpenRAIL-M"
        ));

        card.addView(createLicenseSection(a, d,
                "Ограничения CreativeML OpenRAIL-M (Attachment A)",
                "При использовании опционального генеративного модуля Realistic Vision 5.1 запрещается применять модель: для нарушения федерального, регионального или международного законодательства; для причинения вреда или эксплуатации несовершеннолетних; для распространения заведомо ложной информации с целью причинения вреда; для создания или распространения персональных данных во вред третьим лицам; для клеветы, преследования, дискриминации или автоматизированного принятия юридически значимых решений без участия человека."
        ));

        card.addView(createLicenseSection(a, d,
                "Открытые библиотеки и шрифты",
                "• Microsoft ONNX Runtime — MIT License (Copyright © Microsoft Corporation)\n"
                        + "• Shizuku API — Apache License 2.0 (Copyright © RikkaApps)\n"
                        + "• AndroidHiddenApiBypass — Apache License 2.0 (Copyright © LSPosed)\n"
                        + "• Шрифты Manrope и JetBrains Mono — SIL Open Font License 1.1\n\n"
                        + "Компоненты под лицензиями MIT и Apache 2.0 предоставляются «как есть» (AS IS), без каких-либо явных или подразумеваемых гарантий. Полные тексты лицензий доступны на apache.org/licenses/LICENSE-2.0 и opensource.org/licenses/MIT."
        ));

        LinearLayout btnRow = new LinearLayout(a);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(a, 6), 0, 0);

        TextView btnOffer = createPill(a, "Документы · kaistudio.ru", false);
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(0, dp(a, 42), 1f);
        oLp.setMargins(0, 0, dp(a, 8), 0);
        btnOffer.setLayoutParams(oLp);
        btnOffer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LocalUsagePrefs.TERMS_URL)));
                } catch (Throwable ignored) {
                }
            }
        });
        btnRow.addView(btnOffer);

        TextView btnClose = createPill(a, "Закрыть", true);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(dp(a, 108), dp(a, 42)));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(a, v);
                dialog.dismiss();
            }
        });
        btnRow.addView(btnClose);
        card.addView(btnRow);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 14), dp(a, 16), dp(a, 14), dp(a, 16));
        outer.addView(card);
        sv.addView(outer);

        dialog.setContentView(sv);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);
    }

    private static LinearLayout createLicenseSection(Activity a, float d, String title, String body) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 13), dp(a, 11), dp(a, 13), dp(a, 11));
        box.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                d, 15f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x28FFFFFF, 0x12FFFFFF, 0x0AFFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dp(a, 9));
        box.setLayoutParams(lp);

        TextView tvT = new TextView(a);
        tvT.setText(title);
        tvT.setTextSize(12.5f);
        tvT.setTypeface(AppTypography.semiBold(a));
        tvT.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        box.addView(tvT);

        TextView tvB = new TextView(a);
        tvB.setText(body);
        tvB.setTextSize(11.3f);
        tvB.setTypeface(AppTypography.regular(a));
        tvB.setLineSpacing(dp(a, 2.5f), 1f);
        tvB.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvB.setPadding(0, dp(a, 5), 0, 0);
        box.addView(tvB);

        return box;
    }

    private static TextView createPill(Activity a, String text, boolean primary) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setTextSize(12.5f);
        tv.setTypeface(primary ? AppTypography.bold(a) : AppTypography.semiBold(a));
        tv.setTextColor(primary ? EliteUiComponents.COL_CTA_INK : EliteUiComponents.COL_INK);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(a, 999));
        if (primary) {
            bg.setColor(EliteUiComponents.COL_CTA_BG);
        } else {
            bg.setColor(0x22FFFFFF);
            bg.setStroke(dp(a, 1), 0x2EFFFFFF);
        }
        tv.setBackground(bg);
        tv.setClickable(true);
        EliteUiComponents.attachPressPhysics(tv, 0.96f);
        return tv;
    }
}
