package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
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
import java.lang.ref.WeakReference;

/**
 * Interactive built-in Setup Guide & Script Center for Gemini by kaiser (OriginOS).
 * Step #1 is flagship 1-Click Shizuku Auto-Setup with finite-state live status,
 * reactive live refresh on binder/permission changes, and cascading completion checks
 * for dependent steps (WRITE_SECURE_SETTINGS, AccessibilityService, Google Assistant).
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
        void triggerShizukuAction();
        void triggerShizukuAutoConfig();
        void switchToGesturesTab();
    }

    public static final class DiagnosticSummary {
        public boolean googleInstalled;
        public boolean geminiInstalled;
        public boolean hasWriteSecure;
        public boolean a11yRunning;
        public boolean a11yListed;
        public boolean googleIsAssistant;
        public boolean shizukuInstalled;
        public boolean shizukuRunning;
        public boolean shizukuPerm;
        public boolean autoConfigPrefDone;

        public boolean isAccessibilityConfigured() {
            return a11yRunning || a11yListed;
        }

        public boolean isShizukuStepDone() {
            return hasWriteSecure && isAccessibilityConfigured() && (googleIsAssistant || autoConfigPrefDone);
        }

        public int getReadyCount() {
            int c = 0;
            if (googleInstalled) c++;
            if (hasWriteSecure) c++;
            if (isAccessibilityConfigured()) c++;
            if (googleIsAssistant) c++;
            return c;
        }
    }

    private static WeakReference<ActiveGuideSession> activeSessionRef = null;

    private static final class ActiveGuideSession {
        final WeakReference<Activity> activityRef;
        final WeakReference<Dialog> dialogRef;
        final WeakReference<TextView> tvSubRef;
        final WeakReference<FrameLayout> contentHolderRef;
        final WeakReference<EliteUiComponents.SegmentedChoiceView> tabsRef;
        final WeakReference<ScrollView> scrollRef;
        final HostActions actions;
        int currentTab;

        ActiveGuideSession(Activity a, Dialog d, TextView sub, FrameLayout holder,
                           EliteUiComponents.SegmentedChoiceView tabs, ScrollView scroll,
                           HostActions actions, int initialTab) {
            this.activityRef = new WeakReference<>(a);
            this.dialogRef = new WeakReference<>(d);
            this.tvSubRef = new WeakReference<>(sub);
            this.contentHolderRef = new WeakReference<>(holder);
            this.tabsRef = new WeakReference<>(tabs);
            this.scrollRef = new WeakReference<>(scroll);
            this.actions = actions;
            this.currentTab = initialTab;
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
        s.a11yListed = ShizukuHelper.isAccessibilityServiceListed(context);
        s.shizukuInstalled = ShizukuHelper.isShizukuInstalled(context);
        s.shizukuRunning = ShizukuHelper.isBinderAlive();
        s.shizukuPerm = ShizukuHelper.hasPermission();
        s.autoConfigPrefDone = GeminiPowerService.isPrefEnabled(
                context, ShizukuHelper.PREF_SHIZUKU_AUTOCONFIG_DONE, false);
        try {
            String vis = Settings.Secure.getString(context.getContentResolver(), "voice_interaction_service");
            s.googleIsAssistant = vis != null && vis.contains("com.google.android.googlequicksearchbox");
        } catch (Throwable ignored) {
            s.googleIsAssistant = false;
        }
        return s;
    }

    public static void refreshIfShowing() {
        ActiveGuideSession session = activeSessionRef != null ? activeSessionRef.get() : null;
        if (session == null) {
            return;
        }
        Activity activity = session.activityRef.get();
        Dialog dialog = session.dialogRef.get();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || dialog == null || !dialog.isShowing()) {
            activeSessionRef = null;
            return;
        }
        final float dp = activity.getResources().getDisplayMetrics().density;
        DiagnosticSummary diag = inspect(activity);

        TextView tvSub = session.tvSubRef.get();
        if (tvSub != null) {
            int ready = diag.getReadyCount();
            tvSub.setText(ready == TOTAL_AUTO_CHECKS
                    ? "Все 4 системные проверки пройдены · Готово к работе"
                    : "Пройдено проверок: " + ready + " из " + TOTAL_AUTO_CHECKS + " · Следуйте шагам ниже");
            tvSub.setTextColor(ready == TOTAL_AUTO_CHECKS ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
        }

        FrameLayout holder = session.contentHolderRef.get();
        EliteUiComponents.SegmentedChoiceView tabs = session.tabsRef.get();
        ScrollView scroll = session.scrollRef.get();
        if (holder != null && tabs != null && scroll != null && holder.getChildCount() > 0) {
            int prevScrollY = scroll.getScrollY();
            View rebuiltSteps = buildStepsPage(activity, dp, diag, session.actions, dialog, tabs, scroll);
            rebuiltSteps.setVisibility(session.currentTab == TAB_STEPS ? View.VISIBLE : View.GONE);
            holder.removeViewAt(0);
            holder.addView(rebuiltSteps, 0);
            if (session.currentTab == TAB_STEPS) {
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.scrollTo(0, prevScrollY);
                    }
                });
            }
        }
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
            dialog.getWindow().setDimAmount(0.76f);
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
                0x2A8AB4F8, 0x18FFFFFF, 0x18FFFFFF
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
        tvTitle.setTypeface(AppTypography.semiBold(activity));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hTxt.addView(tvTitle);

        int ready = diag.getReadyCount();
        TextView tvSub = new TextView(activity);
        tvSub.setText(ready == TOTAL_AUTO_CHECKS
                ? "Все 4 системные проверки пройдены · Готово к работе"
                : "Пройдено проверок: " + ready + " из " + TOTAL_AUTO_CHECKS + " · Следуйте шагам ниже");
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(ready == TOTAL_AUTO_CHECKS ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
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
                HapticEngine.playClick(activity);
                dialog.dismiss();
            }
        });
        header.addView(btnClose);
        card.addView(header);

        // 2. 4-segment tab switcher
        final String[] tabNames = new String[]{"Шаги", "Жесты", "Скрипт", "FAQ"};
        int startTab = Math.max(0, Math.min(tabNames.length - 1, initialTab));
        final EliteUiComponents.SegmentedChoiceView tabs = new EliteUiComponents.SegmentedChoiceView(activity, tabNames, startTab);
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

        final ActiveGuideSession session = new ActiveGuideSession(
                activity, dialog, tvSub, contentHolder, tabs, scroll, actions, startTab);
        activeSessionRef = new WeakReference<>(session);

        tabs.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                HapticEngine.playDockTick(activity);
                session.currentTab = index;
                int childCount = contentHolder.getChildCount();
                for (int i = 0; i < childCount; i++) {
                    contentHolder.getChildAt(i).setVisibility(i == index ? View.VISIBLE : View.GONE);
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
                HapticEngine.playClick(activity);
                dialog.dismiss();
            }
        });
        card.addView(btnDone);

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                ActiveGuideSession cur = activeSessionRef != null ? activeSessionRef.get() : null;
                if (cur != null && cur.dialogRef.get() == d) {
                    activeSessionRef = null;
                }
            }
        });

        int maxCardHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.85f);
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
                "Два способа настройки — без Root и разблокировки",
                "• В 1 клик на телефоне: установите Shizuku (пункт №1 ниже) — приложение само выдаст права и включит службы.\n"
                        + "• Через ПК (Windows · 10 сек): вкладка «Скрипт» → Setup_Gemini_OriginOS.bat.\n"
                        + "Гарантия, банковские приложения и OTA OriginOS полностью сохраняются."
        ));

        // ============================================================
        // STEP #1 (FLAGSHIP): АВТОНАСТРОЙКА ЧЕРЕЗ SHIZUKU
        // ============================================================
        col.addView(buildShizukuHeroStepCard(activity, dp, d, actions, tabs, scroll));

        // ============================================================
        // STEP #2: GOOGLE & GEMINI
        // ============================================================
        LinearLayout s2Btns = createBtnRow(activity, dp);
        s2Btns.addView(createSmallPill(activity, dp, d.googleInstalled ? "Открыть Google" : "Скачать Google", !d.googleInstalled, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                openAppOrPlayStore(activity, "com.google.android.googlequicksearchbox");
            }
        }));
        s2Btns.addView(createBtnSpacer(activity, dp));
        s2Btns.addView(createSmallPill(activity, dp, d.geminiInstalled ? "Открыть Gemini" : "Скачать Gemini", !d.geminiInstalled, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                openAppOrPlayStore(activity, "com.google.android.apps.bard");
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "2",
                "Установите Google и Gemini",
                d.googleInstalled ? (d.geminiInstalled ? "Установлены" : "Google есть") : "Не найдено",
                d.googleInstalled ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER,
                "Установите из Google Play приложения Google и Google Gemini. Запустите Gemini хотя бы один раз и войдите в аккаунт Google (в настройках Google → «Цифровые помощники» выберите Gemini).",
                s2Btns
        ));

        // ============================================================
        // STEP #3: WRITE_SECURE_SETTINGS & ASSISTANT (AUTO-MARKED BY STEP #1)
        // ============================================================
        LinearLayout s3Btns = createBtnRow(activity, dp);
        s3Btns.addView(createSmallPill(activity, dp, d.hasWriteSecure ? "Переприменить Shizuku" : "Запустить шаг №1", !d.hasWriteSecure, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) {
                    actions.triggerShizukuAction();
                }
            }
        }));
        s3Btns.addView(createBtnSpacer(activity, dp));
        s3Btns.addView(createSmallPill(activity, dp, "Скрипт для ПК →", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                switchGuideTab(tabs, scroll, TAB_SCRIPT);
            }
        }));
        boolean step3Ok = d.hasWriteSecure && d.googleIsAssistant;
        String romTitle = RomProfile.getOsShortLabel(activity);
        String assistName = RomProfile.getVoiceAssistantName(activity);
        col.addView(createStepCard(
                activity, dp,
                "3",
                "Права WRITE_SECURE_SETTINGS и ассистент Google",
                step3Ok ? "Выдано" : (d.hasWriteSecure ? "Право есть · проверьте Google" : "Выполняется в шаге №1"),
                step3Ok ? EliteUiComponents.COL_LED_GREEN : (d.hasWriteSecure ? EliteUiComponents.COL_ACCENT : EliteUiComponents.COL_LED_AMBER),
                romTitle + " блокирует замену китайского " + assistName + " на Google. Автонастройка в пункте №1 выдаёт WRITE_SECURE_SETTINGS и назначает Google ассистентом автоматически (или запустите ПК-скрипт на вкладке «Скрипт»).",
                s3Btns
        ));

        // ============================================================
        // STEP #4: ACCESSIBILITY SERVICE (AUTO-MARKED BY STEP #1)
        // ============================================================
        boolean a11yOk = d.isAccessibilityConfigured();
        LinearLayout s4Btns = createBtnRow(activity, dp);
        s4Btns.addView(createSmallPill(activity, dp, "Снять ограничение (⋮)", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                try {
                    Toast.makeText(activity, "Нажмите ⋮ в правом верхнем углу → «Разрешить ограниченные настройки»", Toast.LENGTH_LONG).show();
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + activity.getPackageName()));
                    activity.startActivity(i);
                } catch (Throwable ignored) {
                }
            }
        }));
        s4Btns.addView(createBtnSpacer(activity, dp));
        s4Btns.addView(createSmallPill(activity, dp, a11yOk ? "Открыть настройки" : "Включить службу", !a11yOk, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) actions.openAccessibilitySettings();
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "4",
                "Служба перехвата Спец. возможностей",
                d.a11yRunning ? "Активна" : (d.a11yListed ? "Включена" : "Выключена"),
                a11yOk ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED,
                "Активируется автоматически при автонастройке через Shizuku (№1) или вручную в «Специальные возможности → Скачанные приложения → KaiAssist». Если тумблер серый — сначала нажмите «Снять ограничение (⋮)».",
                s4Btns
        ));

        // ============================================================
        // STEP #5: ORIGINOS LOCKSCREEN & AUTOSTART
        // ============================================================
        LinearLayout s5Btns = createBtnRow(activity, dp);
        s5Btns.addView(createSmallPill(activity, dp, "Права Google", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) actions.openOriginPermissions("com.google.android.googlequicksearchbox");
            }
        }));
        s5Btns.addView(createBtnSpacer(activity, dp));
        s5Btns.addView(createSmallPill(activity, dp, "Права KaiAssist", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) actions.openOriginPermissions(activity.getPackageName());
            }
        }));
        col.addView(createStepCard(
                activity, dp,
                "5",
                "Экран блокировки и автозапуск " + romTitle,
                "Важно для фона",
                EliteUiComponents.COL_ACCENT,
                "Откройте права для обоих приложений и включите 3 пункта:\n"
                        + "✓ Автозапуск (Autostart)\n"
                        + "✓ Всплывающие окна из фона (Background pop-ups)\n"
                        + "✓ Отображение на экране блокировки (Lock screen)\n"
                        + "Для стабильной работы поставьте режим батареи «Высокое фоновое энергопотребление» / «Разрешить фоновую активность».",
                s5Btns
        ));

        // ============================================================
        // STEP #6: HARDWARE BUTTON MAPPING IN ORIGINOS / COLOROS
        // ============================================================
        LinearLayout s6Btns = createBtnRow(activity, dp);
        s6Btns.addView(createSmallPill(activity, dp, "Настройки " + romTitle, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                try {
                    activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Throwable ignored) {
                }
            }
        }));
        s6Btns.addView(createBtnSpacer(activity, dp));
        s6Btns.addView(createSmallPill(activity, dp, "Кнопка питания", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                RomProfile.openPowerKeySettings(activity);
            }
        }));
        String step6Body = RomProfile.isColorOs(activity)
                ? "На OPPO / OnePlus / Realme (ColorOS) включите вызов «Breeno / Голосовой помощник» на удержание кнопки питания 0,5 с — приложение перехватит Breeno и сразу поднимет голосовой Google Gemini.\nДля Circle to Search по двойному клику питания выберите в настройках кнопки питания «Кошелёк / FinShell / Системный кошелёк (NFC)» — KaiAssist перехватит com.heytap.tas и FinShell Wallet."
                : "В «Настройки → Ярлыки и спецвозможности → Нажатие и удержание кнопки питания» ОБЯЗАТЕЛЬНО оставьте «Пробуждение Jovi / BlueLM»! Приложение мгновенно перехватывает Jovi за 0 мс и запускает Google Gemini.\nА для Circle to Search по двойному клику питания — включите быстрый запуск Vivo Wallet.";
        col.addView(createStepCard(
                activity, dp,
                "6",
                "Привязка кнопки питания в " + romTitle,
                "Финальный штрих",
                EliteUiComponents.COL_ACCENT,
                step6Body,
                s6Btns
        ));

        return col;
    }

    private static void switchGuideTab(EliteUiComponents.SegmentedChoiceView tabs, ScrollView scroll, int targetTab) {
        tabs.setSelectedIndex(targetTab, true);
        View parent = scroll.getChildAt(0);
        if (parent instanceof FrameLayout) {
            FrameLayout fh = (FrameLayout) parent;
            for (int i = 0; i < fh.getChildCount(); i++) {
                fh.getChildAt(i).setVisibility(i == targetTab ? View.VISIBLE : View.GONE);
            }
            scroll.scrollTo(0, 0);
        }
    }

    /**
     * Flagship Step #1 card: live reactive Shizuku finite-state machine with explicit Russian statuses:
     * - Shizuku не установлен
     * - Shizuku не запущен — нажмите, чтобы открыть и запустить
     * - Shizuku подключён — нажмите для автонастройки в 1 клик
     * - Автонастройка выполнена
     */
    private static LinearLayout buildShizukuHeroStepCard(final Activity activity, final float dp,
                                                         final DiagnosticSummary d, final HostActions actions,
                                                         final EliteUiComponents.SegmentedChoiceView tabs,
                                                         final ScrollView scroll) {
        final boolean done = d.isShizukuStepDone();
        final String liveStatusText;
        final String badgeLabel;
        final int statusColor;
        final String ctaLabel;
        final String descText;
        final boolean primaryCta;

        if (done) {
            liveStatusText = "Автонастройка выполнена";
            badgeLabel = "Готово";
            statusColor = EliteUiComponents.COL_LED_GREEN;
            ctaLabel = "Обновить через Shizuku";
            primaryCta = false;
            descText = "Системное право WRITE_SECURE_SETTINGS, служба перехвата, защита от усыпления Doze и привязка кнопки питания настроены и подтверждены.";
        } else if (!d.shizukuInstalled) {
            liveStatusText = "Shizuku не установлен";
            badgeLabel = "Не найден";
            statusColor = EliteUiComponents.COL_LED_AMBER;
            ctaLabel = "Установить Shizuku";
            primaryCta = true;
            descText = "Установите официальный Shizuku (shizuku.rikka.app) — это позволит выдать системные права и активировать все службы на телефоне без подключения к ПК.";
        } else if (!d.shizukuRunning) {
            liveStatusText = "Shizuku не запущен — нажмите, чтобы открыть и запустить";
            badgeLabel = "Остановлен";
            statusColor = EliteUiComponents.COL_LED_AMBER;
            ctaLabel = "Открыть и запустить Shizuku";
            primaryCta = true;
            descText = "Нажмите кнопку ниже, запустите службу внутри Shizuku (по беспроводной отладке) и вернитесь назад — окно автоматически обновится и продолжит настройку.";
        } else if (!d.shizukuPerm) {
            liveStatusText = "Shizuku подключён — нажмите для автонастройки в 1 клик";
            badgeLabel = "Подключён";
            statusColor = EliteUiComponents.COL_ACCENT;
            ctaLabel = "Выдать доступ и настроить";
            primaryCta = true;
            descText = "Сервер Shizuku уже активен. Одно нажатие запросит системное разрешение и сразу применит права, Doze и службу перехвата через UserService.";
        } else {
            liveStatusText = "Shizuku подключён — нажмите для автонастройки в 1 клик";
            badgeLabel = "Готов к старту";
            statusColor = EliteUiComponents.COL_ACCENT;
            ctaLabel = "Автонастройка через Shizuku";
            primaryCta = true;
            descText = "Доступ получен. Нажмите, чтобы через Shizuku UserService автоматически выдать WRITE_SECURE_SETTINGS, включить спец. возможности и настроить кнопку OriginOS.";
        }

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(dp, 14), dpInt(dp, 13), dpInt(dp, 14), dpInt(dp, 13));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 18f,
                done ? 0xE0111B18 : 0xEB141B29,
                done ? 0xEB0E1513 : 0xEB101520,
                done ? 0x4C32D583 : 0x525B95FF,
                0x22FFFFFF,
                0x14FFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(dp, 10));
        card.setLayoutParams(lp);

        // Header Row: Number badge + Title + Short status tag
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = new TextView(activity);
        badge.setText(done ? "✓" : "1");
        badge.setTextSize(11.5f);
        badge.setTypeface(AppTypography.bold(activity));
        badge.setTextColor(0xFF0A0B0E);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(statusColor);
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dpInt(dp, 24), dpInt(dp, 24));
        bLp.setMargins(0, 0, dpInt(dp, 10), 0);
        badge.setLayoutParams(bLp);
        top.addView(badge);

        TextView tvT = new TextView(activity);
        tvT.setText("Автонастройка через Shizuku");
        tvT.setTextSize(14f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(tvT);

        TextView tvBadge = new TextView(activity);
        tvBadge.setText(badgeLabel);
        tvBadge.setTextSize(10.5f);
        tvBadge.setTypeface(AppTypography.semiBold(activity));
        tvBadge.setTextColor(statusColor);
        top.addView(tvBadge);
        card.addView(top);

        // Explicit Live State Pill Line
        LinearLayout livePill = new LinearLayout(activity);
        livePill.setOrientation(LinearLayout.HORIZONTAL);
        livePill.setGravity(Gravity.CENTER_VERTICAL);
        livePill.setPadding(dpInt(dp, 10), dpInt(dp, 7), dpInt(dp, 10), dpInt(dp, 7));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pLp.setMargins(0, dpInt(dp, 9), 0, dpInt(dp, 8));
        livePill.setLayoutParams(pLp);
        livePill.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 10f, 0xCC0B0E14, 0xCC0B0E14,
                statusColor == EliteUiComponents.COL_LED_GREEN ? 0x3832D583 : 0x348AB4F8,
                0x14FFFFFF, 0x10FFFFFF
        ));

        View led = new View(activity);
        GradientDrawable ledBg = new GradientDrawable();
        ledBg.setShape(GradientDrawable.OVAL);
        ledBg.setColor(statusColor);
        led.setBackground(ledBg);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dpInt(dp, 7), dpInt(dp, 7));
        lLp.setMargins(0, 0, dpInt(dp, 8), 0);
        led.setLayoutParams(lLp);
        livePill.addView(led);

        TextView tvLive = new TextView(activity);
        tvLive.setText(liveStatusText);
        tvLive.setTextSize(11.8f);
        tvLive.setTypeface(AppTypography.medium(activity));
        tvLive.setTextColor(statusColor == EliteUiComponents.COL_LED_GREEN
                ? EliteUiComponents.COL_LED_GREEN
                : EliteUiComponents.COL_PLATINUM);
        livePill.addView(tvLive);
        card.addView(livePill);

        // Concise explanation
        TextView tvBody = new TextView(activity);
        tvBody.setText(descText);
        tvBody.setTextSize(11.8f);
        tvBody.setLineSpacing(dpInt(dp, 2), 1f);
        tvBody.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvBody.setPadding(0, 0, 0, dpInt(dp, 10));
        card.addView(tvBody);

        // Action row: Flagship Shizuku finite-state button + quick fallback to PC script
        LinearLayout btnRow = createBtnRow(activity, dp);
        btnRow.addView(createSmallPill(activity, dp, ctaLabel, primaryCta, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) {
                    actions.triggerShizukuAction();
                }
            }
        }));
        if (!done) {
            btnRow.addView(createBtnSpacer(activity, dp));
            btnRow.addView(createSmallPill(activity, dp, "Без Shizuku (ПК)", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(activity);
                    switchGuideTab(tabs, scroll, TAB_SCRIPT);
                }
            }));
        }
        card.addView(btnRow);
        return card;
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
                "Поиск по экрану — 3 способа на выбор",
                "Включайте один удобный способ или все сразу на вкладке «Жесты»:\n\n"
                        + "1. Двойной клик питания — перехватывает Vivo Wallet, дожидается полного исчезновения окна кошелька и чисто захватывает ваш экран.\n\n"
                        + "2. Двойной тап по задней крышке — акселерометр + гироскоп с живой шкалой силы удара (калибровка Live), защита от тряски при ходьбе, 3 уровня чувствительности и автоотключение сенсоров при выключенном экране.\n\n"
                        + "3. Удержание нижней планки — невидимая зона поверх навигационной полоски с автоскрытием при клавиатуре, в играх и горизонтальном видео, сдвигом X/Y, 3 пресетами, своим списком исключений и выбором из 15 действий (включая ChatGPT, Perplexity и Алису). Обычные свайпы вверх Домой и Недавние сохраняются."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Дополнительные быстрые способы",
                "• Голосовой вызов Jovi (OriginOS) / Breeno (OPPO ColorOS) → запускает выбранный ассистент (Gemini, ChatGPT, Perplexity, Алиса).\n"
                        + "• 6 плиток в шторке («Голосовой ИИ», «Поиск по экрану», «Спросить экран», «Частный DNS», «Кофеин» и «KaiAssist · Пауза»).\n"
                        + "• На «Пульте»: «Спросить про экран» (скрин в ассистент), «Быстрый промпт», фонарик и звук.\n"
                        + "• Выделите любой текст → «Спросить у ИИ» или нажмите «Поделиться» → «Отправить в ИИ»."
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
                HapticEngine.playClick(activity);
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
                "Способ через ПК (Windows · 10 секунд)",
                "1. На телефоне: Настройки → О телефоне → Информация о ПО → нажмите 7 раз на «Версия ПО».\n"
                        + "2. Зайдите в «Управление системой → Для разработчиков» и включите «Отладка по USB».\n"
                        + "3. Подключите телефон к ПК кабелем и нажмите «Разрешить» на экране смартфона.\n"
                        + "4. Запустите один файл Setup_Gemini_OriginOS.bat — он сам скачает ADB, проверит APK по SHA-256, выдаст все права и включит службу."
        ));

        TextView btnDownloadBat = createActionPill(activity, dp, "Скачать Setup_Gemini_OriginOS.bat", true);
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dlLp.setMargins(0, dpInt(dp, 2), 0, dpInt(dp, 10));
        btnDownloadBat.setLayoutParams(dlLp);
        btnDownloadBat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SCRIPT_DOWNLOAD_URL)));
                } catch (Throwable ignored) {
                }
            }
        });
        col.addView(btnDownloadBat);

        TextView lblCode = new TextView(activity);
        lblCode.setText("РУЧНЫЕ КОМАНДЫ (ADB / SHELL / SHIZUKU)");
        lblCode.setTextSize(10f);
        lblCode.setTypeface(AppTypography.medium(activity));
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
        tvCode.setTypeface(AppTypography.monoMedium(activity));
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
                HapticEngine.playClick(activity);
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
                "На OriginOS Shizuku не выдаёт WRITE_SECURE_SETTINGS",
                "Откройте «Настройки → Управление системой → Для разработчиков» и включите тумблер «Отключение мониторинга разрешений» (Disable permission monitoring). Без него китайская OriginOS может блокировать pm grant из-под Shizuku."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Тумблер «Спец. возможностей» серый и не включается",
                "Это стандартная защита Android 13–17 для APK вне Google Play. Запустите «Автонастройку через Shizuku» (№1) или откройте «О приложении → ⋮ → Разрешить ограниченные настройки»."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Нужен ли Root? Слетит ли гарантия, банки или OTA?",
                "Нет. Приложение работает исключительно через стандартные Android API и ADB/Shizuku. Загрузчик остаётся закрытым, банковские приложения (Сбер, Т-Банк, Mir Pay) и обновления OriginOS работают без ограничений."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Gemini не открывается или не включает микрофон",
                "1) Проверьте, что в системе ассистентом по умолчанию стоит Google (нажмите «Автонастройка через Shizuku» в пункте №1).\n"
                        + "2) В самом приложении Google откройте Настройки → Google Ассистент → Цифровые помощники от Google → выберите Gemini.\n"
                        + "3) Убедитесь, что у вас есть стабильное интернет-соединение и доступ к сервисам Google Gemini (проверить соединение можно во вкладке «Лаб → Диагностика сети и ИИ»)."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Служба перестаёт работать спустя несколько часов",
                "OriginOS агрессивно усыпляет фоновые процессы. Откройте в «Системе» пункт «Фон KaiAssist» и включите Автозапуск + «Высокое фоновое энергопотребление», а также повесьте замочек в «Недавних»."
        ));
        col.addView(createGuideNoteCard(
                activity, dp,
                "Почему в настройках кнопки питания нужно оставить Jovi?",
                "Китайская OriginOS не даёт напрямую привязать Google к аппаратной кнопке питания. Наш перехватчик ловит момент запуска Jovi за 0 мс, закрывает его и мгновенно поднимает нативный голосовой оверлей Google Gemini."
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

        boolean isGreen = statusColor == EliteUiComponents.COL_LED_GREEN;
        TextView badge = new TextView(activity);
        badge.setText(isGreen ? "✓" : num);
        badge.setTextSize(11.5f);
        badge.setTypeface(AppTypography.semiBold(activity));
        badge.setTextColor(0xFF0A0B0E);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(isGreen ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dpInt(dp, 22), dpInt(dp, 22));
        bLp.setMargins(0, 0, dpInt(dp, 9), 0);
        badge.setLayoutParams(bLp);
        top.addView(badge);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(tvT);

        TextView tvSt = new TextView(activity);
        tvSt.setText(statusText);
        tvSt.setTextSize(10.5f);
        tvSt.setTypeface(AppTypography.medium(activity));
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
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setTextColor(EliteUiComponents.COL_ACCENT);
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
                dp, 15f, EliteUiComponents.COL_ACCENT_SOFT, EliteUiComponents.COL_ACCENT_SOFT,
                0x3C5B95FF, 0x3C5B95FF, 0x3C5B95FF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(dp, 10));
        box.setLayoutParams(lp);

        TextView tvT = new TextView(activity);
        tvT.setText(title);
        tvT.setTextSize(12.8f);
        tvT.setTypeface(AppTypography.semiBold(activity));
        tvT.setTextColor(EliteUiComponents.COL_ACCENT);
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
                                            boolean primaryCta, View.OnClickListener onClick) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(12f);
        btn.setTypeface(primaryCta ? AppTypography.semiBold(activity) : AppTypography.medium(activity));
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(android.text.TextUtils.TruncateAt.END);
        btn.setPadding(dpInt(dp, 12), dpInt(dp, 9), dpInt(dp, 12), dpInt(dp, 9));
        btn.setMinHeight(dpInt(dp, 38));
        btn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (primaryCta) {
            btn.setTextColor(EliteUiComponents.COL_CTA_INK);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dpInt(dp, 12));
            gd.setColor(EliteUiComponents.COL_CTA_BG);
            btn.setBackground(gd);
        } else {
            btn.setTextColor(EliteUiComponents.COL_PLATINUM);
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x1EFFFFFF, 0x1EFFFFFF, 0x1EFFFFFF
            ));
        }
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.96f);
        btn.setOnClickListener(onClick);
        return btn;
    }

    private static TextView createActionPill(Activity activity, float dp, String label, boolean primaryCta) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(13.5f);
        btn.setTypeface(primaryCta ? AppTypography.semiBold(activity) : AppTypography.medium(activity));
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(android.text.TextUtils.TruncateAt.END);
        btn.setPadding(dpInt(dp, 16), dpInt(dp, 12), dpInt(dp, 16), dpInt(dp, 12));
        if (primaryCta) {
            btn.setTextColor(EliteUiComponents.COL_CTA_INK);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dpInt(dp, 999));
            gd.setColor(EliteUiComponents.COL_CTA_BG);
            btn.setBackground(gd);
        } else {
            btn.setTextColor(EliteUiComponents.COL_PLATINUM);
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 999f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x1EFFFFFF, 0x1EFFFFFF, 0x1EFFFFFF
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
                HapticEngine.playClick(context);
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
