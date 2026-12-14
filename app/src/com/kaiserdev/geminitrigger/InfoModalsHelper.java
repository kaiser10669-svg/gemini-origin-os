package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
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

    public static final String TELEGRAM_CHANNEL_URL = "https://t.me/kaiStudi";

    private InfoModalsHelper() {
    }

    public static void openTelegramChannel(Activity activity) {
        if (activity == null) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_CHANNEL_URL));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    static String shortActionName(int action) {
        switch (action) {
            case GeminiPowerService.ACTION_GEMINI: return "Gemini";
            case GeminiPowerService.ACTION_CHATGPT: return "ChatGPT";
            case GeminiPowerService.ACTION_CTS: return "Поиск по экрану";
            case GeminiPowerService.ACTION_SCREEN_TRANSLATE: return "Перевод экрана";
            case GeminiPowerService.ACTION_FLASHLIGHT: return "Фонарик";
            case GeminiPowerService.ACTION_SCREENSHOT: return "Снимок экрана";
            case GeminiPowerService.ACTION_SPLIT_SCREEN: return "Два окна";
            default: return GeminiPowerService.getTriggerActionLabel(action);
        }
    }

    static String powerLabel(Activity activity, int action) {
        if (action == GeminiPowerService.ACTION_CHATGPT) {
            return GeminiPowerService.chatGptVoiceInApp(activity)
                    ? "ChatGPT · голосовой чат" : "ChatGPT · панель";
        }
        return shortActionName(action);
    }

    private static boolean isVoiceAction(int action) {
        return GeminiPowerService.voiceShortcutAction(action) == action;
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
        tvVal.setText((GeminiPowerService.PREF_POWER_HOLD_ACTION.equals(prefKey) ? powerLabel(activity, saved)
                : EliteUiComponents.isModernShellActive() ? shortActionName(saved)
                : GeminiPowerService.getTriggerActionLabel(saved)) + "  ›");
        tvVal.setTextSize(12f);
        if (EliteUiComponents.isModernShellActive()) {
            tvVal.setTypeface(AppTypography.semiBold(activity));
            tvVal.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        } else {
            tvVal.setTypeface(AppTypography.medium());
            tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        }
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
            dialog.getWindow().setDimAmount(0.68f);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                try {
                    dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    dialog.getWindow().getAttributes().setBlurBehindRadius(32);
                } catch (Throwable ignored) {
                }
            }
        }

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 16));

        boolean modern = EliteUiComponents.isModernShellActive();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 14));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, modern ? EliteUiComponents.COL_HERO_RADIUS_DP : 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                modern ? EliteUiComponents.COL_RIM_ACCENT : 0x52E5C47E, 0x22FFFFFF, 0x0EFFFFFF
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
        boolean power = GeminiPowerService.PREF_POWER_HOLD_ACTION.equals(prefKey);
        boolean groupAssistants = modern && power;
        boolean inApp = GeminiPowerService.chatGptVoiceInApp(activity);
        LinearLayout others = new LinearLayout(activity);
        others.setOrientation(LinearLayout.VERTICAL);
        // The two power choices share the established ChatGPT action ID. Other
        // gestures still open the app directly and keep their original assignments.
        for (int pos = 0; pos < labels.length + (power ? 1 : 0); pos++) {
            final int idx = power && pos > GeminiPowerService.ACTION_CHATGPT ? pos - 1 : pos;
            final boolean chat = power && idx == GeminiPowerService.ACTION_CHATGPT;
            final boolean appVoice = chat && pos != idx;
            boolean selected = idx == current && (!chat || appVoice == inApp);
            LinearLayout item = new LinearLayout(activity);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dpInt(dp, 12), dpInt(dp, 11), dpInt(dp, 12), dpInt(dp, 11));
            item.setMinimumHeight(dpInt(dp, 48));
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
            tvOpt.setText(chat ? (appVoice ? "ChatGPT · голосовой чат" : "ChatGPT · панель")
                    : modern ? shortActionName(idx) : labels[idx]);
            tvOpt.setTextSize(modern ? 15f : 13.5f);
            tvOpt.setTypeface(selected ? AppTypography.semiBold(activity) : AppTypography.medium(activity));
            tvOpt.setTextColor(selected ? EliteUiComponents.COL_INK : EliteUiComponents.COL_PLATINUM);
            tvOpt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            if (chat || (power && idx == GeminiPowerService.ACTION_GEMINI)) {
                LinearLayout caption = new LinearLayout(activity);
                caption.setOrientation(LinearLayout.VERTICAL);
                caption.addView(tvOpt, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                TextView detail = new TextView(activity);
                detail.setText(chat ? (appVoice ? "Разговор в приложении с поддержкой фона"
                        : "Быстрый разговор и вложения поверх экрана") : "Звонки, таймеры и другие команды");
                detail.setTextSize(12.5f);
                detail.setTypeface(AppTypography.medium(activity));
                detail.setTextColor(EliteUiComponents.COL_SECONDARY);
                detail.setPadding(0, dpInt(dp, 3), dpInt(dp, 6), 0);
                caption.addView(detail);
                item.addView(caption, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                item.addView(tvOpt);
            }
            item.setSelected(selected);

            if (selected) {
                TextView chk = new TextView(activity);
                chk.setText("✓");
                chk.setTextSize(14f);
                chk.setTypeface(AppTypography.bold(activity));
                chk.setTextColor(modern ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_GOLD);
                item.addView(chk);
            }
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (chat) {
                        GeminiPowerService.getPrefs(activity).edit().putInt(prefKey, idx)
                                .putBoolean(GeminiPowerService.PREF_CHATGPT_VOICE_APP, appVoice).apply();
                    } else {
                        GeminiPowerService.setPrefInt(activity, prefKey, idx);
                    }
                    GeminiPowerService.performHaptic(activity);
                    GeminiPowerService.reloadTriggerConfigs();
                    if (targetLabel != null) {
                        targetLabel.setText((power ? powerLabel(activity, idx) : modern ? shortActionName(idx)
                                : GeminiPowerService.getTriggerActionLabel(idx)) + "  ›");
                    }
                    if (activity instanceof InfoActivity) ((InfoActivity) activity).refreshActionLabels();
                    dialog.dismiss();
                }
            });
            if (groupAssistants && !isVoiceAction(idx)) others.addView(item);
            else optList.addView(item);
        }
        if (power && (current == GeminiPowerService.ACTION_CHATGPT
                || ChatGptPowerSession.isChatGptService(activity))) {
            TextView lockVoice = new TextView(activity);
            lockVoice.setText(ChatGptLockedVoice.isChatGptSelectedForAssistKey(activity)
                    ? "Без разблокировки · ChatGPT выбран в Android  ›"
                    : "Без разблокировки · выбрать ChatGPT в Android  ›");
            lockVoice.setTextSize(13.5f);
            lockVoice.setTypeface(AppTypography.medium(activity));
            lockVoice.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            lockVoice.setMinHeight(dpInt(dp, 48));
            lockVoice.setGravity(Gravity.CENTER);
            lockVoice.setOnClickListener(v -> {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
                } catch (Throwable e) {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                    } catch (Throwable fallback) {
                        try {
                            activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                        } catch (Throwable ignored) {
                        }
                    }
                }
                dialog.dismiss();
            });
            optList.addView(lockVoice);
        }
        if (groupAssistants) {
            TextView more = new TextView(activity);
            more.setTypeface(AppTypography.medium(activity));
            more.setTextSize(14.5f);
            more.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            more.setMinHeight(dpInt(dp, 48));
            more.setGravity(Gravity.CENTER);
            boolean expanded = !isVoiceAction(current);
            more.setText(expanded ? "Скрыть другие действия  −" : "Другие действия  +");
            others.setVisibility(expanded ? View.VISIBLE : View.GONE);
            more.setOnClickListener(v -> {
                boolean show = others.getVisibility() != View.VISIBLE;
                others.setVisibility(show ? View.VISIBLE : View.GONE);
                more.setText(show ? "Скрыть другие действия  −" : "Другие действия  +");
            });
            optList.addView(more);
            optList.addView(others);
        }
        optScroll.addView(optList);
        card.addView(optScroll);

        outer.addView(card);
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        L10n.show(dialog);
    }

    public static void showWhatsNewDialog(final Activity activity) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.68f);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                try {
                    dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    dialog.getWindow().getAttributes().setBlurBehindRadius(34);
                } catch (Throwable ignored) {
                }
            }
        }

        final int codeToSave = (int) Math.max(58L, AppUpdateManager.getCurrentVersionCode(activity));
        final Runnable markShown = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefInt(activity, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, codeToSave);
                // Chain Cinematic PRO celebration cleanly right after What's New closes!
                if (ProLicenseManager.shouldShowProCelebration(activity)) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            ProCelebrationDialog.showIfNeeded(activity);
                        }
                    }, 220L);
                }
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
        tvTitle.setText((BuildFlavor.IS_LITE ? "KaiAssist Lite v" : "KaiAssist v")
                + AppUpdateManager.getShortCurrentVersion(activity));
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setPadding(0, 0, 0, dpInt(dp, 12));
        card.addView(tvTitle);

        // Warm post-update community gratitude card (shown right on entry after updating)
        LinearLayout thanksCard = new LinearLayout(activity);
        thanksCard.setOrientation(LinearLayout.VERTICAL);
        thanksCard.setPadding(dpInt(dp, 14), dpInt(dp, 12), dpInt(dp, 14), dpInt(dp, 12));
        GradientDrawable thBg = new GradientDrawable();
        thBg.setCornerRadius(dpInt(dp, 16));
        thBg.setColor(0x22F43F5E);
        thBg.setStroke(dpInt(dp, 1), 0x48FB7185);
        thanksCard.setBackground(thBg);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        thLp.setMargins(0, 0, 0, dpInt(dp, 12));
        thanksCard.setLayoutParams(thLp);

        TextView tvThTitle = new TextView(activity);
        tvThTitle.setText("Спасибо за вашу поддержку и донаты (~3 000 ₽)");
        tvThTitle.setTextSize(13.8f);
        tvThTitle.setTypeface(AppTypography.bold(activity));
        tvThTitle.setTextColor(0xFFFFD6DF);
        thanksCard.addView(tvThTitle);

        TextView tvThBody = new TextView(activity);
        tvThBody.setText("Огромное спасибо всем, кто поддержал проект! Все деньги пойдут исключительно на нужды приложений: содержание OTA-сервера, доменов и дальнейшее обслуживание. Ещё раз всем большое спасибо, но это было совсем необязательно — все наши приложения полностью бесплатны.");
        tvThBody.setTextSize(12f);
        tvThBody.setTypeface(AppTypography.regular(activity));
        tvThBody.setLineSpacing(dpInt(dp, 2), 1f);
        tvThBody.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvThBody.setPadding(0, dpInt(dp, 4), 0, 0);
        thanksCard.addView(tvThBody);
        card.addView(thanksCard);

        int[] icons = {
                EliteUiComponents.ICON_BELL_BOOST,
                EliteUiComponents.ICON_PROMPT_SPARK,
                EliteUiComponents.ICON_RADIO_5G,
                EliteUiComponents.ICON_VOICE_WAVE,
                EliteUiComponents.ICON_DOWNLOAD_UPDATE
        };
        int[][] colors = {
                EliteUiComponents.PAL_AMBER,
                EliteUiComponents.PAL_EMERALD,
                EliteUiComponents.PAL_CYAN,
                EliteUiComponents.PAL_INDIGO,
                EliteUiComponents.PAL_SAPPHIRE
        };
        String[] notes = activity.getResources().getStringArray(R.array.release_notes);
        int startIdx = (notes.length > 1 && notes[0].startsWith("Спасибо за донаты")) ? 1 : 0;
        for (int i = startIdx; i < notes.length; i++) {
            int rowIdx = i - startIdx;
            int split = notes[i].indexOf(". ");
            String title = split > 0 ? notes[i].substring(0, split) : notes[i];
            String detail = split > 0 ? notes[i].substring(split + 2) : "";
            card.addView(createPillarRow(activity, dp, icons[rowIdx % icons.length], colors[rowIdx % colors.length],
                    title, detail));
        }

        TextView btnOk = new TextView(activity);
        btnOk.setText("Закрыть");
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
        L10n.show(dialog);
    }

    private static LinearLayout createPillarRow(Activity activity, float dp, int iconType, int[] palette, String title, String desc) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dpInt(dp, 6), 0, dpInt(dp, 8));

        View icon = EliteUiComponents.isModernShellActive()
                ? new EliteUiComponents.ChromaticSquircleIconView(activity, iconType, 34, palette)
                : new EliteUiComponents.MonochromeIconWell(activity, iconType, 34, true);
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
