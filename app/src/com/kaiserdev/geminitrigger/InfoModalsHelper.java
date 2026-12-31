package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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

    private static final String TELEGRAM_CHANNEL_URL = "https://t.me/kaiStudi";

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
            case GeminiPowerService.ACTION_DEFAULT_ASSISTANT: return "MUSE / системный ИИ";
            default: return GeminiPowerService.getTriggerActionLabel(action);
        }
    }

    static String gestureLabel(Activity activity, int action) {
        return action == GeminiPowerService.ACTION_OPEN_APP
                ? PowerAppPicker.label(activity) : shortActionName(action);
    }

    static String powerLabel(Activity activity, int action) {
        if (action == GeminiPowerService.ACTION_OPEN_APP) return PowerAppPicker.label(activity, true);
        if (action == GeminiPowerService.ACTION_GEMINI_MIC) {
            if (PowerAppPicker.panelTarget(activity) != null) return L10n.tr("Gemini · системная панель");
            return L10n.tr("Микрофон в чате") + " · " + PowerAppPicker.label(activity, true);
        }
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
                : EliteUiComponents.isModernShellActive() || saved == GeminiPowerService.ACTION_OPEN_APP
                        ? gestureLabel(activity, saved)
                : GeminiPowerService.getTriggerActionLabel(saved)) + "  ›");
        tvVal.setMaxWidth((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.48f));
        tvVal.setMaxLines(2);
        tvVal.setEllipsize(android.text.TextUtils.TruncateAt.END);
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

    // Positions differ from persisted IDs: hold shows two ChatGPT modes,
    // double press moves the app picker up. Keep all other gesture actions stable.
    static int pickerAction(int pos, boolean power, boolean doublePower) {
        int id = power ? (pos > GeminiPowerService.ACTION_CHATGPT ? pos - 1 : pos)
                : doublePower && pos == 1 ? GeminiPowerService.ACTION_OPEN_APP
                : doublePower && pos > 1 && pos <= GeminiPowerService.ACTION_OPEN_APP ? pos - 1 : pos;
        if (id == GeminiPowerService.ACTION_OPEN_APP && !power && !doublePower) return -1;
        if (!power && (id == GeminiPowerService.ACTION_GOOGLE_VOICE || id == GeminiPowerService.ACTION_GEMINI_MIC
                || id == GeminiPowerService.ACTION_GOOGLE_PANEL || id == GeminiPowerService.ACTION_GEMINI_LIVE)) return -1;
        return id;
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
        boolean doublePower = GeminiPowerService.PREF_WALLET_ACTION.equals(prefKey);
        boolean groupAssistants = modern && power;
        boolean inApp = GeminiPowerService.chatGptVoiceInApp(activity);
        LinearLayout others = new LinearLayout(activity);
        others.setOrientation(LinearLayout.VERTICAL);
        // Hold and double press select independent launcher components. Only hold
        // offers a direct voice command. ChatGPT has two modes sharing one ID.
        final boolean oldPanel = power && current == GeminiPowerService.ACTION_GEMINI_MIC
                && PowerAppPicker.panelTarget(activity) != null;
        int afterGemini = -1;
        for (int pos = 0; pos < labels.length + (power ? 1 : 0); pos++) {
            final int idx = pickerAction(pos, power, doublePower);
            if (idx < 0) continue;
            final boolean appMic = idx == GeminiPowerService.ACTION_GEMINI_MIC;
            final boolean panel = idx == GeminiPowerService.ACTION_GOOGLE_PANEL;
            final boolean live = idx == GeminiPowerService.ACTION_GEMINI_LIVE;
            final boolean volumePanel = idx == GeminiPowerService.ACTION_VOLUME_PANEL;
            final boolean voiceCommand = idx == GeminiPowerService.ACTION_GOOGLE_VOICE;
            final boolean defaultAssist = idx == GeminiPowerService.ACTION_DEFAULT_ASSISTANT;
            final boolean chat = power && idx == GeminiPowerService.ACTION_CHATGPT;
            final boolean appVoice = chat && pos != idx;
            boolean selected = oldPanel ? panel : idx == current && (!chat || appVoice == inApp);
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
            tvOpt.setText(panel ? L10n.tr(labels[idx])
                    : appMic || idx == GeminiPowerService.ACTION_OPEN_APP
                    ? L10n.tr(labels[idx]) + (selected ? " · " + PowerAppPicker.label(activity, power) : "") + "  ›"
                    : chat ? (appVoice ? "ChatGPT · голосовой чат" : "ChatGPT · панель")
                    : modern ? shortActionName(idx) : labels[idx]);
            tvOpt.setTextSize(modern ? 15f : 13.5f);
            tvOpt.setTypeface(selected ? AppTypography.semiBold(activity) : AppTypography.medium(activity));
            tvOpt.setTextColor(selected ? EliteUiComponents.COL_INK : EliteUiComponents.COL_PLATINUM);
            tvOpt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            if (chat || appMic || panel || live || volumePanel || voiceCommand || defaultAssist
                    || (power && (idx == GeminiPowerService.ACTION_GEMINI
                    || idx == GeminiPowerService.ACTION_OPEN_APP))) {
                LinearLayout caption = new LinearLayout(activity);
                caption.setOrientation(LinearLayout.VERTICAL);
                caption.addView(tvOpt, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                TextView detail = new TextView(activity);
                detail.setText(panel ? L10n.tr("Панель Google поверх экрана. С Shizuku используется системная кнопка ассистента. Требуется разблокировка.")
                        : volumePanel ? L10n.tr("Показать системный ползунок без изменения громкости.")
                        : live ? L10n.tr("Разговор поверх текущего приложения. Требуется разблокировка.")
                        : defaultAssist ? L10n.tr("Активный ассистент Android (MUSE, Perplexity, DeepSeek и др.) — работает и на экране блокировки.")
                        : appMic ? L10n.tr("Выбор по значку. Для Gemini Pro голосовой ввод запускается в чате.")
                        : voiceCommand ? L10n.tr("Если панель Gemini не появляется. Google может открыть голосовой поиск. Требуется разблокировка.")
                        : idx == GeminiPowerService.ACTION_OPEN_APP
                        ? L10n.tr("Как с иконки. Если выбранный ассистент (например MUSE) стоит по умолчанию в Android, запустится поверх экрана.")
                        : chat ? (appVoice ? "Разговор в приложении с поддержкой фона"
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
                    if (appMic || idx == GeminiPowerService.ACTION_OPEN_APP) {
                        PowerAppPicker.show(activity, power, appMic, () -> {
                            GeminiPowerService.performHaptic(activity);
                            GeminiPowerService.reloadTriggerConfigs();
                            if (targetLabel != null) targetLabel.setText((power ? powerLabel(activity, idx)
                                    : PowerAppPicker.label(activity)) + "  ›");
                            if (activity instanceof InfoActivity) ((InfoActivity) activity).refreshActionLabels();
                            dialog.dismiss();
                        });
                        return;
                    }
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
            if (power && afterGemini >= 0 && (live || panel || appMic || voiceCommand || idx == GeminiPowerService.ACTION_OPEN_APP)) {
                optList.addView(item, afterGemini);
            } else if (groupAssistants && !isVoiceAction(idx)) {
                others.addView(item);
            } else {
                optList.addView(item);
                if (power && idx == GeminiPowerService.ACTION_GEMINI) afterGemini = optList.getChildCount();
            }
        }
        if (power && (current == GeminiPowerService.ACTION_CHATGPT
                || current == GeminiPowerService.ACTION_DEFAULT_ASSISTANT
                || ChatGptPowerSession.isChatGptService(activity))) {
            TextView lockVoice = new TextView(activity);
            if (current == GeminiPowerService.ACTION_DEFAULT_ASSISTANT) {
                String activePkg = VoiceAssistInvoker.getActiveCustomAssistantPackage(activity);
                lockVoice.setText(activePkg != null
                        ? L10n.tr("Системный ассистент Android: ") + activePkg + "  ›"
                        : L10n.tr("Выбрать MUSE или другого ассистента в Android  ›"));
            } else {
                lockVoice.setText(ChatGptLockedVoice.isChatGptSelectedForAssistKey(activity)
                        ? "Без разблокировки · ChatGPT выбран в Android  ›"
                        : "Без разблокировки · выбрать ChatGPT в Android  ›");
            }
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
            boolean expanded = !isVoiceAction(current) && current != GeminiPowerService.ACTION_OPEN_APP
                    && current != GeminiPowerService.ACTION_GOOGLE_VOICE && current != GeminiPowerService.ACTION_GEMINI_MIC
                    && current != GeminiPowerService.ACTION_GOOGLE_PANEL && current != GeminiPowerService.ACTION_GEMINI_LIVE;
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
        showWhatsNewDialog(activity, null);
    }

    static void showWhatsNewDialog(final Activity activity, Runnable onDismiss) {
        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        final android.media.MediaPlayer[] heroPlayer = new android.media.MediaPlayer[1];
        final android.view.Surface[] heroSurface = new android.view.Surface[1];
        final Runnable releaseHeroVideo = new Runnable() {
            @Override
            public void run() {
                android.media.MediaPlayer mp = heroPlayer[0];
                heroPlayer[0] = null;
                if (mp != null) {
                    try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
                    try { mp.setSurface(null); } catch (Throwable ignored) {}
                    try { mp.reset(); } catch (Throwable ignored) {}
                    try { mp.release(); } catch (Throwable ignored) {}
                }
                android.view.Surface sf = heroSurface[0];
                heroSurface[0] = null;
                if (sf != null) {
                    try { sf.release(); } catch (Throwable ignored) {}
                }
            }
        };
        dialog.setOnDismissListener(d -> {
            releaseHeroVideo.run();
            if (onDismiss != null) onDismiss.run();
        });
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
        card.setPadding(dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18), dpInt(dp, 18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x55F5C469, 0x26FFFFFF, 0x1AFFFFFF
        ));
        EliteUiComponents.TiltLightController.registerView(card);

        // New Year 2027 Sapphire Star live video greeting with instant poster fallback
        android.widget.FrameLayout bannerFrame = new android.widget.FrameLayout(activity);
        final float bannerRadius = dp * 16f;
        bannerFrame.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), bannerRadius);
            }
        });
        bannerFrame.setClipToOutline(true);
        android.widget.ImageView ivBanner = new android.widget.ImageView(activity);
        ivBanner.setImageResource(R.drawable.ny_2027_banner);
        ivBanner.setAdjustViewBounds(true);
        ivBanner.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        ivBanner.setContentDescription(L10n.tr("Поздравление от разработчиков с Новым 2027 годом"));
        bannerFrame.addView(ivBanner, new android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        final int videoRawId = activity.getResources().getIdentifier(
                "ny_2027_hero", "raw", activity.getPackageName());
        if (videoRawId != 0) {
            final android.view.TextureView videoView = new android.view.TextureView(activity);
            videoView.setAlpha(0f);
            videoView.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int width, int height) {
                    releaseHeroVideo.run();
                    android.content.res.AssetFileDescriptor afd = null;
                    try {
                        afd = activity.getResources().openRawResourceFd(videoRawId);
                        if (afd == null) return;
                        android.media.MediaPlayer mp = new android.media.MediaPlayer();
                        android.view.Surface sf = new android.view.Surface(st);
                        heroSurface[0] = sf;
                        heroPlayer[0] = mp;
                        mp.setSurface(sf);
                        mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                        mp.setLooping(true);
                        mp.setVolume(0f, 0f);
                        mp.setVideoScalingMode(android.media.MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                        mp.setOnInfoListener((player, what, extra) -> {
                            if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                videoView.animate().cancel();
                                videoView.animate().alpha(1f).setDuration(300L).start();
                            }
                            return false;
                        });
                        mp.setOnPreparedListener(player -> {
                            if (player != heroPlayer[0]) {
                                try { player.release(); } catch (Throwable ignored) {}
                                return;
                            }
                            try {
                                player.setVolume(0f, 0f);
                                player.start();
                                videoView.animate().cancel();
                                videoView.animate().alpha(1f).setDuration(300L).start();
                            } catch (Throwable ignored) {}
                        });
                        mp.setOnErrorListener((player, what, extra) -> {
                            releaseHeroVideo.run();
                            videoView.setAlpha(0f);
                            return true;
                        });
                        mp.prepareAsync();
                    } catch (Throwable ignored) {
                        releaseHeroVideo.run();
                        videoView.setAlpha(0f);
                    } finally {
                        if (afd != null) {
                            try { afd.close(); } catch (Throwable ignored) {}
                        }
                    }
                }

                @Override
                public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int width, int height) {}

                @Override
                public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) {
                    releaseHeroVideo.run();
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) {}
            });
            bannerFrame.addView(videoView, new android.widget.FrameLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
            ));
        }

        View rimOverlay = new View(activity);
        GradientDrawable rimBg = new GradientDrawable();
        rimBg.setColor(Color.TRANSPARENT);
        rimBg.setCornerRadius(bannerRadius);
        rimBg.setStroke(Math.max(1, dpInt(dp, 1)), 0x4DF5C469);
        rimOverlay.setBackground(rimBg);
        bannerFrame.addView(rimOverlay, new android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
        ));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bLp.bottomMargin = dpInt(dp, 14);
        card.addView(bannerFrame, bLp);

        TextView tvEyebrow = new TextView(activity);
        tvEyebrow.setText(L10n.tr("✦ ПОЗДРАВЛЕНИЕ ОТ РАЗРАБОТЧИКОВ · 2027"));
        tvEyebrow.setTextColor(0xFFF5C469);
        tvEyebrow.setTextSize(11f);
        tvEyebrow.setLetterSpacing(0.08f);
        tvEyebrow.setTypeface(AppTypography.semiBold(activity));
        tvEyebrow.setPadding(0, 0, 0, dpInt(dp, 4));
        card.addView(tvEyebrow);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText((BuildFlavor.IS_LITE ? "KaiAssist Lite v" : "KaiAssist v")
                + AppUpdateManager.getShortCurrentVersion(activity));
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setPadding(0, 0, 0, dpInt(dp, 6));
        card.addView(tvTitle);

        TextView tvGreeting = new TextView(activity);
        tvGreeting.setText(L10n.tr("С наступившим и с наступающим Новым 2027 годом — поздравляем вас от всех разработчиков! Наша страна огромная, целых 11 часовых поясов: кто-то уже встретил праздник, а у кого-то бой курантов ещё впереди. В Telegram-канале @kaiStudi мы специально открыли комментарии для всех — заходите поздравить друг друга и поделиться мнением о программе!"));
        tvGreeting.setTextColor(EliteUiComponents.COL_INK);
        tvGreeting.setTextSize(13.2f);
        tvGreeting.setLineSpacing(dpInt(dp, 2), 1f);
        tvGreeting.setPadding(0, 0, 0, dpInt(dp, 12));
        card.addView(tvGreeting);

        // Show the same current release as the OTA prompt.
        String[] notes = activity.getResources().getStringArray(R.array.release_notes);
        int[] icons = {EliteUiComponents.ICON_PROMPT_SPARK, EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.ICON_HEART, EliteUiComponents.ICON_HOME_LOOP};
        int[][] palettes = {EliteUiComponents.PAL_ROSE, EliteUiComponents.PAL_SAPPHIRE, EliteUiComponents.PAL_CYAN, EliteUiComponents.PAL_EMERALD};
        int current = Math.min(notes.length, activity.getResources().getInteger(R.integer.current_release_items));
        for (int i = 0; i < current; i++) {
            card.addView(noteRow(activity, dp, notes[i], icons[i % icons.length], palettes[i % palettes.length]));
        }

        // Festive Telegram holiday greetings & feedback button (open comments!)
        TextView btnTg = new TextView(activity);
        btnTg.setText(L10n.tr("Поздравить всех в Telegram (@kaiStudi) →"));
        btnTg.setGravity(Gravity.CENTER);
        btnTg.setTextSize(13.5f);
        btnTg.setTypeface(AppTypography.semiBold(activity));
        btnTg.setTextColor(0xFFFFE5A8);
        btnTg.setPadding(dpInt(dp, 14), dpInt(dp, 12), dpInt(dp, 14), dpInt(dp, 12));
        GradientDrawable tgBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x2CF5C469, 0x265B95FF}
        );
        tgBg.setCornerRadius(dpInt(dp, 14));
        tgBg.setStroke(Math.max(1, dpInt(dp, 1)), 0x80F5C469);
        btnTg.setBackground(tgBg);
        btnTg.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnTg, 0.97f);
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tgLp.topMargin = dpInt(dp, 6);
        card.addView(btnTg, tgLp);
        btnTg.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            markShown.run();
            openTelegramChannel(activity);
        });

        // Quick launch pill for Multi-Audio
        TextView btnTryAudio = new TextView(activity);
        btnTryAudio.setText(L10n.tr("Открыть «Мультизвук» →"));
        btnTryAudio.setGravity(Gravity.CENTER);
        btnTryAudio.setTextSize(13.2f);
        btnTryAudio.setTypeface(AppTypography.semiBold(activity));
        btnTryAudio.setTextColor(0xFF9EC5FF);
        btnTryAudio.setPadding(dpInt(dp, 14), dpInt(dp, 10), dpInt(dp, 14), dpInt(dp, 10));
        GradientDrawable tryBg = new GradientDrawable();
        tryBg.setCornerRadius(dpInt(dp, 14));
        tryBg.setColor(0x1E5B95FF);
        tryBg.setStroke(Math.max(1, dpInt(dp, 1)), 0x555B95FF);
        btnTryAudio.setBackground(tryBg);
        btnTryAudio.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnTryAudio, 0.97f);
        LinearLayout.LayoutParams tryLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tryLp.topMargin = dpInt(dp, 8);
        card.addView(btnTryAudio, tryLp);
        btnTryAudio.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            markShown.run();
            dialog.dismiss();
            activity.startActivity(new Intent(activity, MultiAudioActivity.class));
        });

        TextView help = new TextView(activity);
        help.setText(L10n.tr("Как настроить MUSE и голосовые функции →"));
        help.setTextColor(EliteUiComponents.COL_PLATINUM);
        help.setTextSize(13.2f);
        help.setTypeface(AppTypography.medium(activity));
        help.setGravity(Gravity.CENTER);
        help.setMinHeight(dpInt(dp, 42));
        help.setOnClickListener(v -> activity.startActivity(new Intent(activity, FullGuideActivity.class)
                .putExtra(FullGuideActivity.EXTRA_ARTICLE, "wake")));
        card.addView(help);

        // Free forever + voluntary project support & requisites card
        AuthorSupport.addHolidaySupportCard(activity, card, dp);

        TextView btnOk = new TextView(activity);
        btnOk.setText(L10n.tr("Отлично, с Новым годом!"));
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

    private static LinearLayout noteRow(Activity activity, float dp, String note, int icon, int[] palette) {
        int split = note.indexOf(". ");
        String title = split > 0 ? note.substring(0, split) : note;
        String detail = split > 0 ? note.substring(split + 2) : "";
        return createPillarRow(activity, dp, icon, palette, L10n.tr(title), L10n.tr(detail));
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
        tvT.setTextSize(14.5f);
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvD = new TextView(activity);
        tvD.setText(desc);
        tvD.setTextSize(13.5f);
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
