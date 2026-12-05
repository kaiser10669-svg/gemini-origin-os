package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Interactive built-in Setup Guide & Script Center for Gemini by kaiser (OriginOS).
 * Features live hardware/permission checks, 1-tap action buttons, gesture cheat-sheet,
 * copyable ADB/Shizuku scripts, direct download of Setup_Gemini_OriginOS.bat, and FAQ.
 */
public final class SetupGuideDialog {

    public static final int TAB_STEPS = 0;
    public static final int TAB_GESTURES = 1;
    public static final int TAB_SCRIPT = 2;
    public static final int TAB_FAQ = 3;

    public static final int TOTAL_AUTO_CHECKS = 4;

    public static final String SCRIPT_DOWNLOAD_URL = "https://kaistudio.ru/dl/Setup_Gemini_OriginOS.bat";
    public static final String GUIDE_GITHUB_URL = "https://github.com/kaiser10669-svg/gemini-origin-os/blob/main/docs/GUIDE_RU.md";

    public interface HostActions {
        void openAccessibilitySettings();
        void openOriginPermissions(String packageName);
        void openOrDownloadShizuku();
        void triggerShizukuAutoConfig();
        void switchToGesturesTab();
    }

    public static final class DiagnosticSummary {
        public boolean googleInstalled;
        public boolean geminiInstalled;
        public boolean hasWriteSecure;
        public boolean a11yRunning;
        public boolean googleIsAssistant;
        public boolean shizukuRunning;
        public boolean shizukuPerm;

        public int getReadyCount() {
            int c = 0;
            if (googleInstalled) c++;
            if (hasWriteSecure) c++;
            if (a11yRunning) c++;
            if (googleIsAssistant) c++;
            return c;
        }
    }

    private SetupGuideDialog() {
    }

    public static DiagnosticSummary inspect(Context context) {
        DiagnosticSummary s = new DiagnosticSummary();
        s.googleInstalled = isPackageInstalled(context, "com.google.android.googlequicksearchbox");
        s.geminiInstalled = isPackageInstalled(context, "com.google.android.apps.bard");
        s.hasWriteSecure = context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        s.a11yRunning = GeminiPowerService.instance != null;
        s.shizukuRunning = GeminiPowerService.isShizukuRunning(context);
        s.shizukuPerm = ShizukuHelper.hasPermission();
        try {
            String vis = Settings.Secure.getString(context.getContentResolver(), "voice_interaction_service");
            s.googleIsAssistant = vis != null && vis.contains("com.google.android.googlequicksearchbox");
        } catch (Throwable ignored) {
            s.googleIsAssistant = false;
        }
        return s;
    }

    private static boolean isPackageInstalled(Context context, String pkg) {
        try {
            context.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String buildAdbCommands() {
        return "adb shell pm grant com.kaiserdev.geminitrigger android.permission.WRITE_SECURE_SETTINGS\n"
                + "adb shell cmd appops set com.kaiserdev.geminitrigger WRITE_SETTINGS allow\n"
                + "adb shell cmd appops set com.kaiserdev.geminitrigger SYSTEM_ALERT_WINDOW allow\n"
                + "adb shell cmd appops set com.kaiserdev.geminitrigger ACCESS_RESTRICTED_SETTINGS allow\n"
                + "adb shell dumpsys deviceidle whitelist +com.kaiserdev.geminitrigger\n"
                + "adb shell dumpsys deviceidle whitelist +com.google.android.googlequicksearchbox\n"
                + "adb shell dumpsys deviceidle whitelist +com.google.android.apps.bard\n"
                + "adb shell settings put secure assistant com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService\n"
                + "adb shell settings put secure voice_interaction_service com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService\n"
                + "adb shell settings put secure voice_recognition_service com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService\n"
                + "adb shell settings put secure assist_structure_enabled 1\n"
                + "adb shell settings put secure assist_screenshot_enabled 1\n"
                + "adb shell settings put secure long_press_power_key 1\n"
                + "adb shell settings put global power_button_long_press 5\n"
                + "adb shell settings put system vivo_jovi_power_wakeup_switch 1\n"
                + "adb shell settings put secure vivo_jovi_power_wakeup_switch 1\n"
                + "adb shell settings put secure copilot_voicewakeup_feedback 0\n"
                + "adb shell settings put secure setting_voice_mode 2\n"
                + "adb shell \"S='com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService'; C=$(settings get secure enabled_accessibility_services); case $C in *$S*) ;; ''|null) settings put secure enabled_accessibility_services $S ;; *) settings put secure enabled_accessibility_services $C:$S ;; esac\"\n"
                + "adb shell settings put secure accessibility_enabled 1";
    }

    public static String buildShellScript() {
        return "pm grant com.kaiserdev.geminitrigger android.permission.WRITE_SECURE_SETTINGS\n"
                + "cmd appops set com.kaiserdev.geminitrigger WRITE_SETTINGS allow\n"
                + "cmd appops set com.kaiserdev.geminitrigger SYSTEM_ALERT_WINDOW allow\n"
                + "cmd appops set com.kaiserdev.geminitrigger ACCESS_RESTRICTED_SETTINGS allow\n"
                + "dumpsys deviceidle whitelist +com.kaiserdev.geminitrigger\n"
                + "dumpsys deviceidle whitelist +com.google.android.googlequicksearchbox\n"
                + "dumpsys deviceidle whitelist +com.google.android.apps.bard\n"
                + "GSA='com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService'\n"
                + "settings put secure assistant \"$GSA\"\n"
                + "settings put secure voice_interaction_service \"$GSA\"\n"
                + "settings put secure voice_recognition_service com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService\n"
                + "settings put secure assist_structure_enabled 1\n"
                + "settings put secure assist_screenshot_enabled 1\n"
                + "settings put secure long_press_power_key 1\n"
                + "settings put global power_button_long_press 5\n"
                + "settings put system vivo_jovi_power_wakeup_switch 1\n"
                + "settings put secure vivo_jovi_power_wakeup_switch 1\n"
                + "settings put secure copilot_voicewakeup_feedback 0\n"
                + "settings put secure setting_voice_mode 2\n"
                + "S='com.kaiserdev.geminitrigger/com.kaiserdev.geminitrigger.GeminiPowerService'\n"
                + "C=$(settings get secure enabled_accessibility_services)\n"
                + "case \"$C\" in *$S*) ;; ''|null) settings put secure enabled_accessibility_services \"$S\" ;; *) settings put secure enabled_accessibility_services \"$C:$S\" ;; esac\n"
                + "settings put secure accessibility_enabled 1";
    }

    public static void show(final Activity activity, final HostActions actions, int initialTab) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final float dp = activity.getResources().getDisplayMetrics().density;
        final DiagnosticSummary diag = inspect(activity);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.78f);
        }

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(dp, 12), dpInt(dp, 20), dpInt(dp, 12), dpInt(dp, 20));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 16), dpInt(dp, 14));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x52D6B370, 0x20FFFFFF, 0x0AFFFFFF
        ));

        // 1. Header bar
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(new EliteUiComponents.MonochromeIconWell(activity, EliteUiComponents.ICON_BOOK_GUIDE, 36, true));

        LinearLayout hTxt = new LinearLayout(activity);
        hTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hLp.setMargins(dpInt(dp, 11), 0, dpInt(dp, 8), 0);
        hTxt.setLayoutParams(hLp);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Гайд по настройке OriginOS");
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hTxt.addView(tvTitle);

        int ready = diag.getReadyCount();
        TextView tvSub = new TextView(activity);
        tvSub.setText(ready == TOTAL_AUTO_CHECKS
                ? "Все 4 системные проверки пройдены · Готово к работе"
                : "Пройдено проверок: " + ready + " из " + TOTAL_AUTO_CHECKS + " · Следуйте шагам ниже");
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(ready == TOTAL_AUTO_CHECKS ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_GOLD);
        tvSub.setPadding(0, dpInt(dp, 2), 0, 0);
        hTxt.addView(tvSub);
        header.addView(hTxt);

        TextView btnClose = new TextView(activity);
        btnClose.setText("✕");
        btnClose.setTextSize(15f);
        btnClose.setTextColor(EliteUiComponents.COL_SECONDARY);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setPadding(dpInt(dp, 10), dpInt(dp, 6), dpInt(dp, 10), dpInt(dp, 6));
        btnClose.setClickable(true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        header.addView(btnClose);
        card.addView(header);

        // 2. 4-segment tab switcher
        final String[] tabNames = new String[]{"Шаги", "Жесты", "Скрипт", "FAQ"};
        int startTab = Math.max(0, Math.min(tabNames.length - 1, initialTab));
        EliteUiComponents.SegmentedChoiceView tabs = new EliteUiComponents.SegmentedChoiceView(activity, tabNames, startTab);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 36)
        );
        tabLp.setMargins(0, dpInt(dp, 13), 0, dpInt(dp, 10));
        card.addView(tabs, tabLp);

        // 3. Scrollable content stage
        final ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        );
        scroll.setLayoutParams(scrollLp);

        final FrameLayout contentHolder = new FrameLayout(activity);
        final View pageSteps = buildStepsPage(activity, dp, diag, actions, dialog, tabs, scroll);
        final View pageGestures = buildGesturesPage(activity, dp, actions, dialog);
        final View pageScript = buildScriptPage(activity, dp);
        final View pageFaq = buildFaqPage(activity, dp);

        final View[] pages = new View[]{pageSteps, pageGestures, pageScript, pageFaq};
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == startTab ? View.VISIBLE : View.GONE);
            contentHolder.addView(pages[i]);
        }
        scroll.addView(contentHolder);
        card.addView(scroll);

        tabs.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.performHaptic(activity);
                for (int i = 0; i < pages.length; i++) {
                    pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
                }
                scroll.scrollTo(0, 0);
            }
        });

        // 4. Bottom close pill
        TextView btnDone = createActionPill(activity, dp, "Понятно, закрыть", false);
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        doneLp.setMargins(0, dpInt(dp, 10), 0, 0);
        btnDone.setLayoutParams(doneLp);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        card.addView(btnDone);

        int maxCardHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.84f);
        outer.addView(card, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxCardHeight));
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.show();
    }

    private static View buildStepsPage(final Activity activity, final float dp, final DiagnosticSummary d,
                                       final HostActions actions, final Dialog dialog,
                                       final EliteUiComponents.SegmentedChoiceView tabs, final ScrollView scroll) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));

        // Intro summary box
        col.addView(createInfoCallout(
                activity, dp,
                "Два способа настройки — выберите удобный:",
                "• Без ПК (за 1 мин): через приложение Shizuku + «Авто-настройка в 1 клик».\n"
                        + "• Через ПК (за 10 сек): скачайте 1 файл Setup_Gemini_OriginOS.bat на вкладке «Скрипт».\n"
                        + "Root НЕ требуется — гарантия, банки и обновления OriginOS сохраняются."
        ));

        // STEP 1: Google & Gemini
        LinearLayout s1Btns = createBtnRow(activity, dp);
        s1Btns.addView(createSmallPill(activity, dp, d.googleInstalled ? "Открыть Google" : "Скачать Google", !d.googleInstalled, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAppOrPlayStore(activity, "com.google.android.googlequicksearchbox");
            }
        }));
        s1Btns.addView(createBtnSpacer(activity, dp));
        s1Btns.addView(createSmallPill(activity, dp, d.geminiInstalled ? "Открыть Gemini" : "Скачать Gemini", !d.geminiInstalled, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAppOrPlayStore(activity, "com.google.android.apps.bard");
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "1",
                "Установите Google и Gemini",
                d.googleInstalled ? (d.geminiInstalled ? "Установлены" : "Google есть") : "Не найдено",
                d.googleInstalled ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER,
                "Установите из Google Play приложения Google и Google Gemini. Запустите Gemini хотя бы один раз и войдите в аккаунт Google (в настройках Google → «Цифровые помощники» выберите Gemini).",
                s1Btns
        ));

        // STEP 2: System permissions & assistant
        LinearLayout s2Btns = createBtnRow(activity, dp);
        if (d.shizukuRunning && d.shizukuPerm) {
            s2Btns.addView(createSmallPill(activity, dp, "Авто-настройка Shizuku", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (actions != null) actions.triggerShizukuAutoConfig();
                }
            }));
        } else {
            s2Btns.addView(createSmallPill(activity, dp, "Настроить через Shizuku", !d.hasWriteSecure, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (actions != null) actions.openOrDownloadShizuku();
                }
            }));
        }
        s2Btns.addView(createBtnSpacer(activity, dp));
        s2Btns.addView(createSmallPill(activity, dp, "Скрипт для ПК →", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tabs.setSelectedIndex(TAB_SCRIPT, true);
                View parent = (View) scroll.getChildAt(0);
                if (parent instanceof FrameLayout) {
                    FrameLayout fh = (FrameLayout) parent;
                    for (int i = 0; i < fh.getChildCount(); i++) {
                        fh.getChildAt(i).setVisibility(i == TAB_SCRIPT ? View.VISIBLE : View.GONE);
                    }
                    scroll.scrollTo(0, 0);
                }
            }
        }));
        boolean step2Ok = d.hasWriteSecure && d.googleIsAssistant;
        col.addView(createStepCard(
                activity, dp,
                "2",
                "Системные права и ассистент Google",
                step2Ok ? "Выдано" : (d.hasWriteSecure ? "Проверьте Google" : "Нужен Shizuku / ПК"),
                step2Ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER,
                "OriginOS блокирует замену китайского Jovi на Google. Выдайте разрешение WRITE_SECURE_SETTINGS один раз через Shizuku (на смартфоне по Wi-Fi отладке) или ПК-скриптом — после этого Google автоматически закрепится ассистентом по умолчанию.",
                s2Btns
        ));

        // STEP 3: Accessibility service + restricted settings
        LinearLayout s3Btns = createBtnRow(activity, dp);
        s3Btns.addView(createSmallPill(activity, dp, "Снять ограничение (⋮)", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Toast.makeText(activity, "Нажмите ⋮ в правом верхнем углу → «Разрешить ограниченные настройки»", Toast.LENGTH_LONG).show();
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + activity.getPackageName()));
                    activity.startActivity(i);
                } catch (Throwable ignored) {
                }
            }
        }));
        s3Btns.addView(createBtnSpacer(activity, dp));
        s3Btns.addView(createSmallPill(activity, dp, "Включить службу", !d.a11yRunning, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.openAccessibilitySettings();
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "3",
                "Включите службу перехвата",
                d.a11yRunning ? "Активна" : "Выключена",
                d.a11yRunning ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED,
                "Откройте «Специальные возможности» → «Скачанные приложения» → включите «Gemini & Circle to Search by kaiser». Если тумблер серый — сначала нажмите «Снять ограничение (⋮)» и в правом верхнем углу разрешите ограниченные настройки.",
                s3Btns
        ));

        // STEP 4: OriginOS Lockscreen & Autostart
        LinearLayout s4Btns = createBtnRow(activity, dp);
        s4Btns.addView(createSmallPill(activity, dp, "Права Google", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.openOriginPermissions("com.google.android.googlequicksearchbox");
            }
        }));
        s4Btns.addView(createBtnSpacer(activity, dp));
        s4Btns.addView(createSmallPill(activity, dp, "Права Gemini by kaiser", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (actions != null) actions.openOriginPermissions(activity.getPackageName());
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "4",
                "Экран блокировки и автозапуск OriginOS",
                "Важно для фона",
                EliteUiComponents.COL_GOLD,
                "Откройте права для обоих приложений и включите 3 пункта:\n"
                        + "✓ Автозапуск (Autostart)\n"
                        + "✓ Всплывающие окна из фона (Background pop-ups)\n"
                        + "✓ Отображение на экране блокировки (Lock screen)\n"
                        + "Для стабильной работы в фоне поставьте режим батареи «Высокое фоновое энергопотребление».",
                s4Btns
        ));

        // STEP 5: Hardware button mapping secret
        LinearLayout s5Btns = createBtnRow(activity, dp);
        s5Btns.addView(createSmallPill(activity, dp, "Настройки Vivo", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Throwable ignored) {
                }
            }
        }));
        s5Btns.addView(createBtnSpacer(activity, dp));
        s5Btns.addView(createSmallPill(activity, dp, "Двойной клик питания", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent();
                    i.setComponent(new ComponentName("com.vivo.wallet", "com.vivo.pay.swing.activity.ShortCutSettingActivity"));
                    activity.startActivity(i);
                } catch (Throwable t) {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                    } catch (Throwable ignored) {
                    }
                }
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "5",
                "Привязка кнопки питания в OriginOS",
                "Ключевой шаг",
                EliteUiComponents.COL_GOLD,
                "В «Настройки → Ярлыки и спецвозможности → Нажатие и удержание кнопки питания» ОБЯЗАТЕЛЬНО оставьте «Пробуждение Jovi / BlueLM»! Наше приложение мгновенно перехватывает Jovi за 0 мс и запускает Google Gemini.\n"
                        + "А для Circle to Search по двойному клику питания — включите быстрый запуск Vivo Wallet (приложение само закроет кошелёк и откроет поиск по экрану).",
                s5Btns
        ));

        return col;
    }

    private static View buildGesturesPage(final Activity activity, final float dp,
                                          final HostActions actions, final Dialog dialog) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));

        col.addView(createGuideNoteCard(
                activity, dp,
                "Удержание питания 0,5 с  →  Google Gemini",
                "Открывает нативный голосовой оверлей Google Gemini поверх любых приложений, игр и экрана блокировки. Микрофон включается автоматически, а ответы читаются вслух (Auto-TTS)."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Повторное удержание питания  →  Меню выключения",
                "Если зажать кнопку питания второй раз подряд (в течение 3–5 секунд, пока открыт Gemini), откроется стандартное системное меню «Выключение / Перезагрузка»."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Circle to Search — 3 способа на выбор",
                "Включайте один удобный способ или все сразу на вкладке «Жесты»:\n\n"
                        + "1. Двойной клик питания — перехватывает Vivo Wallet, дожидается полного исчезновения окна кошелька и чисто захватывает ваш экран.\n\n"
                        + "2. Двойной тап по задней крышке — акселерометр + гироскоп с защитой от тряски при ходьбе, 3 уровня чувствительности и полное отключение сенсоров при выключенном экране.\n\n"
                        + "3. Удержание нижней планки — невидимая зона поверх навигационной полоски. Держите ~380 мс для поиска; обычные свайпы вверх Домой и Недавние продолжают работать."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Дополнительные быстрые способы",
                "• Голосовая фраза «Hi, Jovi» → перехватывается и запускает Google Gemini.\n"
                        + "• Плитки в шторке уведомлений («Gemini Оверлей» и «Circle to Search»).\n"
                        + "• Выделите любой текст → «Спросить у Gemini».\n"
                        + "• Кнопка «Поделиться» (фото или текст) → «Отправить в Gemini»."
        ));

        TextView btnOpenGestures = createActionPill(activity, dp, "Перейти к настройке жестов", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, dpInt(dp, 6), 0, 0);
        btnOpenGestures.setLayoutParams(lp);
        btnOpenGestures.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                dialog.dismiss();
                if (actions != null) {
                    actions.switchToGesturesTab();
                }
            }
        });
        col.addView(btnOpenGestures);

        return col;
    }

    private static View buildScriptPage(final Activity activity, final float dp) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));

        col.addView(createInfoCallout(
                activity, dp,
                "Самый простой способ на ПК (Windows · 10 секунд)",
                "1. На телефоне: Настройки → О телефоне → Информация о ПО → нажмите 7 раз на «Версия ПО».\n"
                        + "2. Зайдите в «Управление системой → Для разработчиков» и включите «Отладка по USB».\n"
                        + "3. Подключите телефон к ПК кабелем и нажмите «Разрешить» на экране смартфона.\n"
                        + "4. Запустите один файл Setup_Gemini_OriginOS.bat — он сам скачает ADB, проверит свежий APK по SHA-256, выдаст все права и включит службу."
        ));

        // Primary download CTA for universal PC script
        TextView btnDownloadBat = createActionPill(activity, dp, "Скачать Setup_Gemini_OriginOS.bat", true);
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dlLp.setMargins(0, dpInt(dp, 2), 0, dpInt(dp, 10));
        btnDownloadBat.setLayoutParams(dlLp);
        btnDownloadBat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(activity);
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SCRIPT_DOWNLOAD_URL)));
                } catch (Throwable ignored) {
                }
            }
        });
        col.addView(btnDownloadBat);

        // Copyable script preview block
        TextView lblCode = new TextView(activity);
        lblCode.setText("РУЧНЫЕ КОМАНДЫ (ADB / SHELL / SHIZUKU)");
        lblCode.setTextSize(10f);
        lblCode.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        lblCode.setLetterSpacing(0.14f);
        lblCode.setTextColor(EliteUiComponents.COL_TERTIARY);
        lblCode.setPadding(dpInt(dp, 2), dpInt(dp, 2), 0, dpInt(dp, 6));
        col.addView(lblCode);

        TextView tvCode = new TextView(activity);
        tvCode.setText(
                "adb shell pm grant com.kaiserdev.geminitrigger \\\n"
                        + "  android.permission.WRITE_SECURE_SETTINGS\n"
                        + "adb shell cmd appops set com.kaiserdev.geminitrigger \\\n"
                        + "  ACCESS_RESTRICTED_SETTINGS allow\n"
                        + "adb shell settings put secure assistant \\\n"
                        + "  com.google.android.googlequicksearchbox/...GsaVoiceInteractionService\n"
                        + "adb shell settings put secure long_press_power_key 1\n"
                        + "# + whitelist батареи и активация GeminiPowerService\n"
                        + "# (полный блок из 20 команд копируется кнопками ниже)"
        );
        tvCode.setTextSize(10.8f);
        tvCode.setTypeface(Typeface.MONOSPACE);
        tvCode.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvCode.setLineSpacing(dpInt(dp, 2), 1f);
        tvCode.setPadding(dpInt(dp, 12), dpInt(dp, 10), dpInt(dp, 12), dpInt(dp, 10));
        tvCode.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, 0xE0090B0F, 0xE0090B0F, 0x26FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cLp.setMargins(0, 0, 0, dpInt(dp, 10));
        tvCode.setLayoutParams(cLp);
        col.addView(tvCode);

        LinearLayout copyRow = createBtnRow(activity, dp);
        copyRow.addView(createSmallPill(activity, dp, "Копировать ADB (ПК)", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(activity, "Gemini OriginOS ADB Script", buildAdbCommands(),
                        "Полный ADB-скрипт (20 команд) скопирован!");
            }
        }));
        copyRow.addView(createBtnSpacer(activity, dp));
        copyRow.addView(createSmallPill(activity, dp, "Копировать Shell (sh)", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(activity, "Gemini OriginOS Shell Script", buildShellScript(),
                        "Shell-скрипт (для Shizuku / adb shell) скопирован!");
            }
        }));
        col.addView(copyRow);

        TextView btnDocs = createActionPill(activity, dp, "Открыть полный текстовый гайд на GitHub", false);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gLp.setMargins(0, dpInt(dp, 10), 0, 0);
        btnDocs.setLayoutParams(gLp);
        btnDocs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE_GITHUB_URL)));
                } catch (Throwable ignored) {
                }
            }
        });
        col.addView(btnDocs);

        return col;
    }

    private static View buildFaqPage(final Activity activity, final float dp) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));

        col.addView(createGuideNoteCard(
                activity, dp,
                "Тумблер «Спец. возможностей» серый и не включается",
                "Это стандартная защита Android 13–17 для APK вне Google Play. Откройте «О приложении» (кнопка «Снять ограничение (⋮)» на вкладке «Система»), нажмите 3 точки в правом верхнем углу → «Разрешить ограниченные настройки», затем вернитесь и включите тумблер."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Нужен ли Root? Слетит ли гарантия, банки или OTA?",
                "Нет. Приложение работает исключительно через стандартные Android API и ADB/Shizuku. Загрузчик остаётся закрытым, банковские приложения (Сбер, Т-Банк, Mir Pay) и обновления прошивки OriginOS работают без ограничений."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Gemini не открывается или не включает микрофон",
                "1) Проверьте, что в системе ассистентом по умолчанию стоит Google (нажмите «Авто-настройка» в Shizuku или прогоните ПК-скрипт).\n"
                        + "2) В самом приложении Google откройте Настройки → Google Ассистент → Цифровые помощники от Google → выберите Gemini.\n"
                        + "3) Убедитесь, что у вас есть сетевой доступ к сервисам Gemini."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Служба перестаёт работать спустя несколько часов",
                "OriginOS агрессивно усыпляет фоновые процессы. Откройте в «Системе» пункт «Фоновый режим Gemini by kaiser» и включите Автозапуск + «Высокое фоновое энергопотребление», а также повесьте замочек на приложение в списке «Недавние»."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Почему в настройках кнопки питания нужно оставить Jovi?",
                "Китайская OriginOS не даёт напрямую привязать Google к аппаратной кнопке питания. Наш перехватчик ловит момент запуска Jovi за 0 мс, закрывает его и мгновенно поднимает нативный голосовой оверлей Google Gemini."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Безопасно ли чистить китайский мусор OriginOS?",
                "Да: встроенный модуль на вкладке «Система» (и ПК-скрипт) защищает 75 критических служб (камера Zeiss, звонилка, пуши, перехват Gemini), отключает только изолированный балласт через обратимый pm disable-user и поддерживает полный откат в 1 клик."
        ));

        return col;
    }

    private static LinearLayout createStepCard(Activity activity, float dp, String num, String title,
                                               String statusText, int statusColor, String body, View actionsRow) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 13), dpInt(dp, 12), dpInt(dp, 13), dpInt(dp, 12));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 16f, EliteUiComponents.COL_WELL, 0xCC11141B,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(dp, 9));
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(activity);
        badge.setText(num);
        badge.setTextSize(11.5f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setTextColor(0xFF0A0B0E);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(statusColor == EliteUiComponents.COL_LED_GREEN ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_GOLD);
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dpInt(dp, 22), dpInt(dp, 22));
        bLp.setMargins(0, 0, dpInt(dp, 9), 0);
        badge.setLayoutParams(bLp);
        top.addView(badge);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(tvT);

        TextView tvSt = new TextView(activity);
        tvSt.setText(statusText);
        tvSt.setTextSize(10.5f);
        tvSt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvSt.setTextColor(statusColor);
        tvSt.setPadding(dpInt(dp, 6), 0, 0, 0);
        top.addView(tvSt);
        card.addView(top);

        TextView tvBody = new TextView(activity);
        tvBody.setText(body);
        tvBody.setTextSize(11.8f);
        tvBody.setLineSpacing(dpInt(dp, 2), 1f);
        tvBody.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvBody.setPadding(0, dpInt(dp, 7), 0, dpInt(dp, 9));
        card.addView(tvBody);

        if (actionsRow != null) {
            card.addView(actionsRow);
        }
        return card;
    }

    private static LinearLayout createGuideNoteCard(Activity activity, float dp, String title, String body) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 13), dpInt(dp, 11), dpInt(dp, 13), dpInt(dp, 11));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 15f, EliteUiComponents.COL_WELL, 0xCC11141B,
                0x24FFFFFF, 0x0EFFFFFF, 0x06FFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(dp, 8));
        card.setLayoutParams(lp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.2f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_GOLD);
        card.addView(tvT);

        TextView tvB = new TextView(activity);
        tvB.setText(body);
        tvB.setTextSize(11.8f);
        tvB.setLineSpacing(dpInt(dp, 2), 1f);
        tvB.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvB.setPadding(0, dpInt(dp, 5), 0, 0);
        card.addView(tvB);
        return card;
    }

    private static LinearLayout createInfoCallout(Activity activity, float dp, String title, String body) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(dp, 13), dpInt(dp, 11), dpInt(dp, 13), dpInt(dp, 11));
        box.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 15f, 0x26D6B370, 0x12D6B370,
                0x52D6B370, 0x24D6B370, 0x10D6B370
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(dp, 10));
        box.setLayoutParams(lp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(12.8f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_GOLD);
        box.addView(tvT);

        TextView tvB = new TextView(activity);
        tvB.setText(body);
        tvB.setTextSize(11.5f);
        tvB.setLineSpacing(dpInt(dp, 2), 1f);
        tvB.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvB.setPadding(0, dpInt(dp, 4), 0, 0);
        box.addView(tvB);
        return box;
    }

    private static LinearLayout createBtnRow(Activity activity, float dp) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static View createBtnSpacer(Activity activity, float dp) {
        View v = new View(activity);
        v.setLayoutParams(new LinearLayout.LayoutParams(dpInt(dp, 8), 1));
        return v;
    }

    private static TextView createSmallPill(final Activity activity, float dp, String label,
                                            boolean goldAccent, View.OnClickListener onClick) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(11.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", goldAccent ? Typeface.BOLD : Typeface.NORMAL));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dpInt(dp, 10), dpInt(dp, 8), dpInt(dp, 10), dpInt(dp, 8));
        btn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (goldAccent) {
            btn.setTextColor(0xFF0A0B0E);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dpInt(dp, 10));
            gd.setColor(EliteUiComponents.COL_GOLD);
            btn.setBackground(gd);
        } else {
            btn.setTextColor(EliteUiComponents.COL_PLATINUM);
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 10f, 0xCC1B1F29, 0xCC141720,
                    0x2CFFFFFF, 0x12FFFFFF, 0x08FFFFFF
            ));
        }
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.96f);
        btn.setOnClickListener(onClick);
        return btn;
    }

    private static TextView createActionPill(Activity activity, float dp, String label, boolean goldAccent) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(13f);
        btn.setTypeface(Typeface.create("sans-serif-medium", goldAccent ? Typeface.BOLD : Typeface.NORMAL));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dpInt(dp, 14), dpInt(dp, 11), dpInt(dp, 14), dpInt(dp, 11));
        if (goldAccent) {
            btn.setTextColor(0xFF0A0B0E);
            GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFFE3C485, 0xFFC8A25A}
            );
            gd.setCornerRadius(dpInt(dp, 13));
            btn.setBackground(gd);
        } else {
            btn.setTextColor(EliteUiComponents.COL_PLATINUM);
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 13f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x28FFFFFF, 0x12FFFFFF, 0x08FFFFFF
            ));
        }
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.97f);
        return btn;
    }

    private static void copyToClipboard(Context context, String label, String text, String toastMsg) {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
                GeminiPowerService.performHaptic(context);
                Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void openAppOrPlayStore(Activity activity, String pkg) {
        try {
            Intent launch = activity.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                activity.startActivity(launch);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)));
        } catch (Throwable ignored) {
        }
    }

    private static int dpInt(float dp, int v) {
        return (int) (v * dp + 0.5f);
    }
}
