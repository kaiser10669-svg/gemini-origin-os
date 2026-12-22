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

    public static final int TOTAL_AUTO_CHECKS = 5;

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
        boolean a11yChecking;
        String a11yCode;
        public boolean voiceServiceConfigured;
        public boolean overlayGranted;
        public boolean shizukuInstalled;
        public boolean shizukuRunning;
        public boolean shizukuPerm;
        public boolean autoConfigPrefDone;

        public boolean isAccessibilityConfigured() {
            return a11yRunning && a11yListed && !a11yChecking;
        }

        public boolean isShizukuStepDone() {
            return hasWriteSecure && isAccessibilityConfigured() && (voiceServiceConfigured || autoConfigPrefDone);
        }

        public int getReadyCount() {
            int c = 0;
            if (googleInstalled) c++;
            if (hasWriteSecure) c++;
            if (isAccessibilityConfigured()) c++;
            if (voiceServiceConfigured) c++;
            if (overlayGranted) c++;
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
        s.overlayGranted = OverlayPermission.granted(context);
        s.googleInstalled = isPackageInstalled(context, "com.google.android.googlequicksearchbox");
        s.geminiInstalled = isPackageInstalled(context, "com.google.android.apps.bard");
        s.hasWriteSecure = context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        GestureSetupCheck.State a11y = GestureSetupCheck.read(context);
        s.a11yRunning = a11y.ready();
        s.a11yListed = a11y.listed;
        s.a11yChecking = GestureSetupCheck.checking();
        s.a11yCode = GestureSetupCheck.result(a11y);
        s.shizukuInstalled = ShizukuHelper.isShizukuInstalled(context);
        s.shizukuRunning = ShizukuHelper.isBinderAlive();
        s.shizukuPerm = ShizukuHelper.hasPermission();
        s.autoConfigPrefDone = GeminiPowerService.isPrefEnabled(
                context, ShizukuHelper.PREF_SHIZUKU_AUTOCONFIG_DONE, false);
        try {
            String vis = Settings.Secure.getString(context.getContentResolver(), "voice_interaction_service");
            s.voiceServiceConfigured = VoiceAssistInvoker.isGoogleVoiceInteractionValue(vis, null)
                    || VoiceAssistInvoker.isChatGptVoiceInteractionValue(vis);
        } catch (Throwable ignored) {
            s.voiceServiceConfigured = false;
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
            tvSub.setText(guideProgress(ready));
            tvSub.setTextColor(ready == TOTAL_AUTO_CHECKS ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
        }

        FrameLayout holder = session.contentHolderRef.get();
        EliteUiComponents.SegmentedChoiceView tabs = session.tabsRef.get();
        ScrollView scroll = session.scrollRef.get();
        if (holder != null && tabs != null && scroll != null && holder.getChildCount() > 0) {
            int prevScrollY = scroll.getScrollY();
            View rebuiltSteps = buildStepsPage(activity, dp, diag, session.actions, dialog, tabs, scroll);
            LinearLayout previous = (LinearLayout) holder.getChildAt(0);
            LinearLayout updated = (LinearLayout) rebuiltSteps;
            for (int i = 0; i < Math.min(previous.getChildCount(), updated.getChildCount()); i++) {
                View oldStep = previous.getChildAt(i);
                View newStep = updated.getChildAt(i);
                if (oldStep instanceof DetailSection && newStep instanceof DetailSection) {
                    ((DetailSection) newStep).setExpanded(((DetailSection) oldStep).isExpanded());
                }
            }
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
        tvTitle.setText("Мастер настройки");
        tvTitle.setTextSize(16.5f);
        tvTitle.setTypeface(AppTypography.semiBold(activity));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hTxt.addView(tvTitle);

        int ready = diag.getReadyCount();
        TextView tvSub = new TextView(activity);
        tvSub.setText(guideProgress(ready));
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
        btnClose.setMinWidth(dpInt(dp, 46));
        btnClose.setMinHeight(dpInt(dp, 46));
        btnClose.setContentDescription("Закрыть мастер настройки");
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
        final String[] tabNames = {"Шаги", "Жесты", "ПК", "Вопросы"};
        int startTab = Math.max(0, Math.min(tabNames.length - 1, initialTab));
        final EliteUiComponents.SegmentedChoiceView tabs = new EliteUiComponents.SegmentedChoiceView(activity, tabNames, startTab);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(dp, 42)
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
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                ActiveGuideSession cur = activeSessionRef != null ? activeSessionRef.get() : null;
                if (cur != null && cur.dialogRef.get() == d) {
                    activeSessionRef = null;
                }
            }
        });

        int maxCardHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.79f);
        outer.addView(card, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxCardHeight));
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);
    }

    private static View buildStepsPage(final Activity activity, final float dp, final DiagnosticSummary d,
                                       final HostActions actions, final Dialog dialog,
                                       final EliteUiComponents.SegmentedChoiceView tabs, final ScrollView scroll) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));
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
                "Google и Gemini",
                d.googleInstalled ? (d.geminiInstalled ? "Установлены" : "Есть Google") : "Нет Google",
                d.googleInstalled ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER,
                "Google нужен для поиска по экрану. Если хотите использовать Gemini, откройте его и войдите в аккаунт Google.",
                s2Btns
        ));

        // ============================================================
        // STEP #3: WRITE_SECURE_SETTINGS & ASSISTANT (AUTO-MARKED BY STEP #1)
        // ============================================================
        LinearLayout s3Btns = createBtnRow(activity, dp);
        s3Btns.addView(createSmallPill(activity, dp, "Через Shizuku", !d.hasWriteSecure, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (actions != null) {
                    actions.triggerShizukuAction();
                }
            }
        }));
        s3Btns.addView(createBtnSpacer(activity, dp));
        s3Btns.addView(createSmallPill(activity, dp, "Через ПК", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                switchGuideTab(tabs, scroll, TAB_SCRIPT);
            }
        }));
        boolean step3Ok = d.hasWriteSecure && d.voiceServiceConfigured;
        String romTitle = RomProfile.getOsShortLabel(activity);
        String assistName = RomProfile.getVoiceAssistantName(activity);
        col.addView(createStepCard(
                activity, dp,
                "3",
                "Системные права",
                step3Ok ? "Настроено" : (d.hasWriteSecure ? "Проверьте Google" : "Нет доступа"),
                step3Ok ? EliteUiComponents.COL_LED_GREEN : (d.hasWriteSecure ? EliteUiComponents.COL_ACCENT : EliteUiComponents.COL_LED_AMBER),
                "Автонастройка выдаёт право WRITE_SECURE_SETTINGS и сохраняет выбранную службу ChatGPT. Действие кнопки питания выбирается отдельно в KaiAssist.",
                s3Btns
        ));

        // ============================================================
        // STEP #4: ACCESSIBILITY SERVICE (AUTO-MARKED BY STEP #1)
        // ============================================================
        boolean a11yOk = d.isAccessibilityConfigured();
        LinearLayout s4Btns = createBtnRow(activity, dp);
        s4Btns.addView(createSmallPill(activity, dp, a11yOk ? "Проверить службу" : "О приложении", a11yOk, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(activity);
                if (a11yOk) {
                    LocalServiceDialog.show(activity);
                    return;
                }
                try {
                    L10n.makeToast(activity, "Нажмите ⋮ в правом верхнем углу → «Разрешить ограниченные настройки»", Toast.LENGTH_LONG).show();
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
                "Служба жестов",
                d.a11yChecking ? "Проверка" : a11yOk ? "Активна"
                        : "unknown".equals(d.a11yCode) ? "Нет данных"
                        : d.a11yListed ? "Нет связи" : "Выключена",
                a11yOk ? EliteUiComponents.COL_LED_GREEN : d.a11yChecking
                        ? EliteUiComponents.COL_LED_AMBER : EliteUiComponents.COL_LED_RED,
                d.a11yChecking ? "Проверяем, остаётся ли служба включённой в течение 8 секунд…"
                        : GestureSetupCheck.hint(d.a11yCode),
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
                "Фоновая работа",
                "Вручную",
                EliteUiComponents.COL_SECONDARY,
                "Если жесты перестают работать, проверьте автозапуск, фоновую активность и показ окон на экране блокировки у KaiAssist и Google.",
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
        String step6Body = "В настройках " + romTitle + " для удержания на 0,5 с оставьте вызов "
                + assistName + ". KaiAssist запустит выбранное действие. Для двойного нажатия укажите "
                + RomProfile.getWalletName(activity) + ".";
        col.addView(createStepCard(
                activity, dp,
                "6",
                "Кнопка питания",
                "Вручную",
                EliteUiComponents.COL_SECONDARY,
                step6Body,
                s6Btns
        ));

        LinearLayout overlayButtons = createBtnRow(activity, dp);
        overlayButtons.addView(createSmallPill(activity, dp,
                d.overlayGranted ? "Открыть настройки" : OverlayPermission.GRANT, !d.overlayGranted,
                v -> OverlayPermission.openSettings(activity)));
        col.addView(createStepCard(activity, dp, "7", OverlayPermission.TITLE,
                d.overlayGranted ? "Разрешено" : "Нет доступа",
                d.overlayGranted ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER,
                d.overlayGranted ? "KaiAssist может показывать окна поверх других приложений."
                        : OverlayPermission.guidance(RomProfile.isOriginOs(activity)), overlayButtons));

        return col;
    }

    private static void switchGuideTab(EliteUiComponents.SegmentedChoiceView tabs, ScrollView scroll, int targetTab) {
        ActiveGuideSession session = activeSessionRef == null ? null : activeSessionRef.get();
        if (session != null && session.tabsRef.get() == tabs) session.currentTab = targetTab;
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

    private static String guideProgress(int ready) {
        return ready == TOTAL_AUTO_CHECKS ? "Все проверки пройдены" : "Пройдено " + ready + " из " + TOTAL_AUTO_CHECKS + " проверок";
    }
    private static LinearLayout buildShizukuHeroStepCard(final Activity activity, final float dp,
                                                         final DiagnosticSummary d, final HostActions actions,
                                                         final EliteUiComponents.SegmentedChoiceView tabs,
                                                         final ScrollView scroll) {
        final boolean done = d.isShizukuStepDone();
        String status;
        String ctaLabel;
        String detail;
        if (d.a11yChecking) {
            status = "Проверка";
            ctaLabel = "Проверка";
            detail = "Проверяем, остаётся ли служба включённой в течение 8 секунд…";
        } else if (done) {
            status = "Готово";
            ctaLabel = "Настроить повторно";
            detail = "Права получены, служба жестов включена. Повторите настройку, если система сбросила разрешения.";
        } else if (!d.shizukuInstalled) {
            status = "Не установлен";
            ctaLabel = "Установить";
            detail = "Shizuku помогает настроить KaiAssist с телефона. Можно также использовать компьютер с Windows.";
        } else if (!d.shizukuRunning) {
            status = "Остановлен";
            ctaLabel = "Открыть Shizuku";
            detail = "Запустите Shizuku через беспроводную отладку и вернитесь в KaiAssist.";
        } else if (!d.shizukuPerm) {
            status = "Нужен доступ";
            ctaLabel = "Дать доступ";
            detail = "Разрешите KaiAssist использовать Shizuku для настройки прав и службы жестов.";
        } else {
            status = "Есть доступ";
            ctaLabel = "Настроить";
            detail = "KaiAssist включит службу жестов, настроит системные права и вызов ассистента.";
        }
        boolean primaryCta = !done;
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
            btnRow.addView(createSmallPill(activity, dp, "Через ПК", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playClick(activity);
                    switchGuideTab(tabs, scroll, TAB_SCRIPT);
                }
            }));
        }
        return createStepCard(activity, dp, "1", "Автонастройка Shizuku", status,
                done ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER, detail, btnRow);
    }

    private static View buildGesturesPage(final Activity activity, final float dp,
                                          final HostActions actions, final Dialog dialog) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dpInt(dp, 2), 0, dpInt(dp, 8));

        int hold = GeminiPowerService.getPrefInt(activity, GeminiPowerService.PREF_POWER_HOLD_ACTION,
                GeminiPowerService.ACTION_GEMINI);
        col.addView(createInfoCallout(activity, dp, "Удержание питания · 0,5 с",
                InfoModalsHelper.powerLabel(activity, hold) + ". Чтобы изменить действие, нажмите на его название на главной."));
        addGestureNote(activity, col, "Двойное нажатие питания",
                GeminiPowerService.PREF_WALLET_CTS, true, GeminiPowerService.PREF_WALLET_ACTION,
                "Дважды нажмите кнопку питания. В настройках телефона для двойного нажатия выберите "
                        + RomProfile.getWalletName(activity) + ". Поиск по экрану и выбранное приложение откроются после разблокировки.");
        addGestureNote(activity, col, "Касание крышки",
                GeminiPowerService.PREF_BACK_TAP_CTS, false, GeminiPowerService.PREF_BACK_TAP_ACTION,
                "Дважды постучите по задней крышке. Чувствительность можно изменить в настройках жеста.");
        addGestureNote(activity, col, "Нижняя планка",
                GeminiPowerService.PREF_BOTTOM_PILL_CTS, false, GeminiPowerService.PREF_BOTTOM_PILL_ACTION,
                "Удерживайте область над нижним краем экрана. Задержку, размер и положение можно изменить отдельно.");
        col.addView(createGuideNoteCard(activity, dp, "Повторное удержание питания",
                GeminiPowerService.isPrefEnabled(activity, GeminiPowerService.PREF_DOUBLE_POWER_MENU, true)
                        ? "Для вызова меню выключения повторно удерживайте кнопку питания вскоре после вызова помощника."
                        : "Меню выключения при повторном удержании отключено. Измените это в дополнительных настройках жестов."));
        col.addView(createGuideNoteCard(activity, dp, "Другие способы запуска",
                "Добавьте плитку в шторку на вкладке «Жесты» или виджет на рабочий стол. Текст можно передать помощнику через меню «Поделиться»."));
        TextView btnOpenGestures = createActionPill(activity, dp, "Настроить жесты", true);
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
                "Настройка через Windows (15 сек)",
                "1. В сведениях о телефоне нажмите 7 раз на «Версия ПО».\n"
                        + "2. В параметрах разработчика включите «Отладка по USB» (на ColorOS также «Отключение мониторинга разрешений»).\n"
                        + "3. Подключите разблокированный телефон к ПК и подтвердите отладку.\n"
                        + "4. Запустите Setup_Gemini_OriginOS.bat (для полной настройки ИИ и кнопок) или Fix_Push_Notifications.bat (для разблокировки пушей и фона любых приложений)."
        ));

        TextView btnDownloadBat = createActionPill(activity, dp, "Скачать скрипт для Windows", true);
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

        DetailSection manual = new DetailSection(activity, "Команды ADB и Shell");
        TextView tvCode = new TextView(activity);
        tvCode.setText(buildAdbCommands());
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
        cLp.setMargins(0, dpInt(dp, 10), 0, 0);
        tvCode.setLayoutParams(cLp);

        LinearLayout copyRow = createBtnRow(activity, dp);
        copyRow.addView(createSmallPill(activity, dp, "Копировать ADB", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(activity, "Gemini OriginOS ADB Script", buildAdbCommands(),
                        "Команды ADB скопированы");
            }
        }));
        copyRow.addView(createBtnSpacer(activity, dp));
        copyRow.addView(createSmallPill(activity, dp, "Копировать Shell", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyToClipboard(activity, "Gemini OriginOS Shell Script", buildShellScript(),
                        "Shell-скрипт (для Shizuku / adb shell) скопирован!");
            }
        }));
        manual.addDetail(copyRow);
        manual.addDetail(tvCode);
        col.addView(manual);

        TextView btnDocs = createActionPill(activity, dp, "Гайд KaiAssist", false);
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
                    activity.startActivity(new Intent(activity, FullGuideActivity.class));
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

        col.addView(createGuideNoteCard(activity, dp, "Не приходят уведомления мессенджеров и банков",
                "Откройте «Пуши и права» на Главной, отметьте нужные приложения и нажмите «Разблокировать» (через Shizuku или кнопкой «ADB» / скриптом Fix_Push_Notifications.bat на ПК). Дополнительно включите фирменный тумблер по кнопке «Автозапуск» внутри экрана."));
        col.addView(createGuideNoteCard(activity, dp, "Как поставить аниме-значки на весь рабочий стол и KaiКлавиатуру?",
                "На Главной откройте «Студия стиля». Во вкладке «Значки → Аниме» установите встроенный офлайн-набор и выберите его в «Значках OriginOS → Стиль». Во вкладке «Клава» включите и выберите системную KaiКлавиатуру в два нажатия."));
        col.addView(createGuideNoteCard(activity, dp, "Как переключить язык приложения на английский?",
                "Откройте вкладку «Система» → «Язык и о приложении» → «Language / Язык» и выберите Русский (по умолчанию) или English."));
        col.addView(createGuideNoteCard(activity, dp, "Как вызвать ChatGPT вместо Gemini?",
                "Нажмите на имя ассистента на главной. Выберите панель для коротких вопросов или голосовой чат для разговора в приложении. Разрешите ChatGPT доступ к микрофону."));
        col.addView(createGuideNoteCard(activity, dp, "Как говорить с ChatGPT без разблокировки?",
                "Назначьте ChatGPT на удержание питания. Снова нажмите на имя ассистента → «Без разблокировки» и выберите ChatGPT в Android. Подключите гарнитуру и удерживайте кнопку питания. Для поиска по экрану верните Google в настройках Android."));
        col.addView(createGuideNoteCard(activity, dp, "Как прикрепить файл в панели ChatGPT?",
                "Нажмите «+», выберите «Файлы» или «Фото». Отметьте вложение и подтвердите выбор. На Vivo для файла нажмите на квадрат рядом с именем, затем «Готово»."));
        col.addView(createGuideNoteCard(activity, dp, "Как продолжить разговор в фоне?",
                "В ChatGPT откройте «Настройки» → «Голос» и включите фоновые разговоры. В KaiAssist выберите «ChatGPT · голосовой чат». Начните беседу, затем переключитесь в другое приложение."));
        col.addView(createGuideNoteCard(activity, dp, "Как поставить таймер или позвонить?",
                "На главной нажмите «Команды телефона» и скажите команду Gemini. Для быстрого доступа можно назначить Gemini на двойное нажатие во вкладке «Жесты». ChatGPT останется на удержании."));
        col.addView(createGuideNoteCard(activity, dp, "Зачем нужен системный ассистент?",
                "На этой прошивке KaiAssist распознаёт системный вызов при удержании кнопки питания и запускает назначенное действие."));
        col.addView(createGuideNoteCard(activity, dp, "Shizuku не выдаёт права",
                "Проверьте, запущен ли Shizuku и дан ли доступ KaiAssist. В разделе «Шаги» повторите автонастройку или воспользуйтесь вкладкой «ПК»."));
        col.addView(createGuideNoteCard(activity, dp, "Служба жестов недоступна",
                "В разделе «Шаги» откройте «Служба жестов» и проверьте ограничения приложения и специальные возможности."));
        col.addView(createGuideNoteCard(activity, dp, "Нужен ли root?",
                "Нет. Для настройки достаточно Shizuku или компьютера с ADB. Разблокировка загрузчика не требуется."));
        col.addView(createGuideNoteCard(activity, dp, "Gemini не запускается",
                "В настройках Google проверьте выбор Gemini и доступ к микрофону. Для проверки подключения откройте «Диагностику сети»."));
        col.addView(createGuideNoteCard(activity, dp, "Жесты перестают работать",
                "В разделе «Система» проверьте автозапуск и фоновую работу KaiAssist. Убедитесь, что приложение не стоит на паузе."));

        return col;
    }

    private static LinearLayout createStepCard(Activity activity, float dp, String num, String title,
                                               String statusText, int statusColor, String body, View actionsRow) {
        DetailSection card = new DetailSection(activity, title, statusText, statusColor,
                "1".equals(num) && statusColor != EliteUiComponents.COL_LED_GREEN);
        card.addText(body);
        if (actionsRow != null) card.addDetail(actionsRow);
        return card;
    }

    private static void addGestureNote(Activity activity, LinearLayout page, String title,
                                       String enabledKey, boolean defaultEnabled, String actionKey, String body) {
        boolean enabled = GeminiPowerService.isPrefEnabled(activity, enabledKey, defaultEnabled);
        int action = GeminiPowerService.getPrefInt(activity, actionKey, GeminiPowerService.ACTION_CTS);
        DetailSection note = new DetailSection(activity, title, enabled ? "Включено" : "Выключено",
                enabled ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_SECONDARY, false);
        note.addText("Действие — " + InfoModalsHelper.gestureLabel(activity, action) + ". " + body);
        page.addView(note);
    }

    private static LinearLayout createGuideNoteCard(Activity activity, float dp, String title, String body) {
        DetailSection card = new DetailSection(activity, title);
        card.addText(body);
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
        tvB.setTextSize(13.5f);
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
        btn.setPadding(dpInt(dp, 8), dpInt(dp, 9), dpInt(dp, 8), dpInt(dp, 9));
        btn.setMinHeight(dpInt(dp, 44));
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
                L10n.makeToast(context, toastMsg, Toast.LENGTH_LONG).show();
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
