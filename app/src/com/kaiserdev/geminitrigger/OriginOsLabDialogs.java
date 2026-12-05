package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Focused smoked-glass modal sheets for OriginOS Pro Lab.
 * Keeps the main Lab screen sleek and uncluttered while giving 1-tap access
 * to deep Vivo / OriginOS hardware diagnostics, display tuners & system tools.
 */
public final class OriginOsLabDialogs {

    private OriginOsLabDialogs() {
    }

    private static int dp(Activity a, float v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static float density(Activity a) {
        return a.getResources().getDisplayMetrics().density;
    }

    private static Dialog createBaseDialog(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.78f);
        }
        return dialog;
    }

    private static void finalizeDialog(Dialog dialog, View content) {
        dialog.setContentView(content);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.show();
    }

    private static LinearLayout createModalCard(Activity a, String title, String subtitle) {
        float d = density(a);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                d, 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x64F3D48E, 0x24FFFFFF, 0x0EFFFFFF
        ));

        TextView tvT = new TextView(a);
        tvT.setText(title);
        tvT.setTextSize(17f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        card.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(a);
            tvS.setText(subtitle);
            tvS.setTextSize(11.8f);
            tvS.setLineSpacing(dp(a, 2), 1f);
            tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
            tvS.setPadding(0, dp(a, 5), 0, dp(a, 12));
            card.addView(tvS);
        }
        return card;
    }

    private static LinearLayout wrapOuter(Activity a, View card) {
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(a, 14), dp(a, 14), dp(a, 14), dp(a, 14));
        outer.addView(card);
        sv.addView(outer);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        return root;
    }

    private static TextView createPillBtn(Activity a, String label, boolean goldAccent) {
        float d = density(a);
        TextView btn = new TextView(a);
        btn.setText(label);
        btn.setTextSize(12.2f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setTextColor(goldAccent ? 0xFF0A0C12 : EliteUiComponents.COL_PLATINUM);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        if (goldAccent) {
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    d, 999f, 0xFFF3D48E, 0xFFD9B262,
                    0xAAFFFFFF, 0x44FFFFFF, 0x18FFFFFF
            ));
        } else {
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    d, 999f, EliteUiComponents.COL_WELL, 0xD80A0D16,
                    0x38FFFFFF, 0x18FFFFFF, 0x0AFFFFFF
            ));
        }
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, 0.96f);
        return btn;
    }

    private static LinearLayout createMetricRow(Activity a, String k, final TextView tvVal) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));

        TextView tvK = new TextView(a);
        tvK.setText(k);
        tvK.setTextSize(12f);
        tvK.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvK.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvK);

        tvVal.setTextSize(12.5f);
        tvVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvVal.setTextColor(EliteUiComponents.COL_INK);
        tvVal.setFontFeatureSettings("tnum");
        row.addView(tvVal);
        return row;
    }

    private static View createThinDivider(Activity a) {
        View v = new View(a);
        v.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(dp(a, 10), 0, dp(a, 10), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private static LinearLayout createWellBox(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 14f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x2CFFFFFF, 0x12FFFFFF, 0x08FFFFFF
        ));
        return box;
    }

    // ==================== 1. LIVE BATTERY & HARDWARE MONITOR ====================

    public static void showBatteryHardwareDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Живой монитор батареи и железа",
                "Обновляется каждые 1,5 сек · ваттметр зарядки, термодатчик, циклы и память"
        );

        // Hero Wattmeter Strip
        LinearLayout heroStrip = createWellBox(a);
        heroStrip.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        final TextView tvBigPower = new TextView(a);
        tvBigPower.setTextSize(22f);
        tvBigPower.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvBigPower.setFontFeatureSettings("tnum");
        tvBigPower.setTextColor(EliteUiComponents.COL_GOLD);
        tvBigPower.setGravity(Gravity.CENTER);
        heroStrip.addView(tvBigPower);

        final TextView tvBigSub = new TextView(a);
        tvBigSub.setTextSize(11.5f);
        tvBigSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvBigSub.setGravity(Gravity.CENTER);
        tvBigSub.setPadding(0, dp(a, 3), 0, 0);
        heroStrip.addView(tvBigSub);
        card.addView(heroStrip);

        LinearLayout box = createWellBox(a);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bLp.setMargins(0, dp(a, 10), 0, 0);
        box.setLayoutParams(bLp);

        final TextView tvTemp = new TextView(a);
        final TextView tvVolt = new TextView(a);
        final TextView tvCycles = new TextView(a);
        final TextView tvHealth = new TextView(a);
        final TextView tvRam = new TextView(a);
        final TextView tvStorage = new TextView(a);
        final TextView tvDisp = new TextView(a);
        final TextView tvOs = new TextView(a);

        box.addView(createMetricRow(a, "Температура АКБ", tvTemp));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Напряжение / Заряд", tvVolt));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Циклы / Здоровье", tvCycles));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Счётчик ёмкости", tvHealth));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "ОЗУ (свободно / всего)", tvRam));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Память (свободно / всего)", tvStorage));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Экран / DPI", tvDisp));
        box.addView(createThinDivider(a));
        box.addView(createMetricRow(a, "Устройство / ПО", tvOs));
        card.addView(box);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Закрыть", true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        final Handler h = new Handler(Looper.getMainLooper());
        final Runnable updater = new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                OriginOsTweaksEngine.HardwareSnapshot s = OriginOsTweaksEngine.readHardwareSnapshot(a);
                String sign = s.charging ? "+" : "-";
                tvBigPower.setText(String.format(Locale.US, "%s%.1f Вт  ·  %.0f мА", sign, s.batteryPowerW, s.batteryCurrentMa));
                tvBigPower.setTextColor(s.charging ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_GOLD);
                tvBigSub.setText(s.batteryLevel + "%  ·  " + s.pluggedLabel);

                tvTemp.setText(String.format(Locale.US, "%.1f °C", s.batteryTempC));
                if (s.batteryTempC >= 41.5f) tvTemp.setTextColor(EliteUiComponents.COL_LED_RED);
                else if (s.batteryTempC >= 37.0f) tvTemp.setTextColor(EliteUiComponents.COL_LED_AMBER);
                else tvTemp.setTextColor(EliteUiComponents.COL_LED_GREEN);

                tvVolt.setText(s.batteryVoltageMv + " мВ  ·  " + s.batteryLevel + "%");
                String cycStr = s.cycleCount >= 0 ? (s.cycleCount + " циклов") : "н/д";
                tvCycles.setText(cycStr + "  ·  " + s.healthLabel);
                tvHealth.setText(s.chargeCounterMah > 0 ? (s.chargeCounterMah + " мАч") : "Скрыто ядром");
                tvRam.setText(String.format(Locale.US, "%.1f / %.1f ГБ", s.ramFreeGb, s.ramTotalGb));
                tvStorage.setText(String.format(Locale.US, "%.1f / %.0f ГБ", s.storageFreeGb, s.storageTotalGb));
                tvDisp.setText(s.refreshRateHz + " Гц  ·  " + s.densityDpi + " dpi (" + s.smallestWidthDp + "dp)");
                tvOs.setText(s.deviceModel + " · " + s.socName);

                h.postDelayed(this, 1500L);
            }
        };

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                h.removeCallbacks(updater);
            }
        });

        finalizeDialog(dialog, wrapOuter(a, card));
        h.post(updater);
    }

    // ==================== 2. LIVE NETWORK & DNS RADAR ====================

    public static void showNetworkRadarDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Радар сети и DNS",
                "Проверка реальной задержки (TCP RTT) до ключевых узлов и активного Private DNS"
        );

        final TextView tvDns = new TextView(a);
        tvDns.setText("Активный DNS: " + OriginOsTweaksEngine.getCurrentPrivateDnsLabel(a));
        tvDns.setTextSize(12f);
        tvDns.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvDns.setTextColor(EliteUiComponents.COL_GOLD);
        tvDns.setPadding(0, 0, 0, dp(a, 8));
        card.addView(tvDns);

        final LinearLayout listBox = createWellBox(a);
        final TextView tvWait = new TextView(a);
        tvWait.setText("Измеряем отклик серверов...");
        tvWait.setTextSize(12f);
        tvWait.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvWait.setPadding(dp(a, 12), dp(a, 14), dp(a, 12), dp(a, 14));
        listBox.addView(tvWait);
        card.addView(listBox);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);

        final TextView btnRetry = createPillBtn(a, "Повторить", false);
        TextView btnClose = createPillBtn(a, "Закрыть", true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cLp.setMargins(dp(a, 8), 0, 0, 0);
        btnClose.setLayoutParams(cLp);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnRetry);
        btnBar.addView(btnClose);
        card.addView(btnBar);

        final Runnable runTest = new Runnable() {
            @Override
            public void run() {
                btnRetry.setEnabled(false);
                listBox.removeAllViews();
                TextView wait = new TextView(a);
                wait.setText("Измеряем отклик узлов (TCP 443)...");
                wait.setTextSize(12f);
                wait.setTextColor(EliteUiComponents.COL_SECONDARY);
                wait.setPadding(dp(a, 12), dp(a, 14), dp(a, 12), dp(a, 14));
                listBox.addView(wait);

                OriginOsTweaksEngine.runNetworkPingTest(a, new OriginOsTweaksEngine.PingCallback() {
                    @Override
                    public void onResult(List<OriginOsTweaksEngine.PingNodeResult> results, String activeDnsLabel) {
                        if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                        btnRetry.setEnabled(true);
                        tvDns.setText("Активный DNS: " + activeDnsLabel);
                        listBox.removeAllViews();
                        for (int i = 0; i < results.size(); i++) {
                            if (i > 0) listBox.addView(createThinDivider(a));
                            OriginOsTweaksEngine.PingNodeResult r = results.get(i);
                            TextView val = new TextView(a);
                            if (r.rttMs < 0) {
                                val.setText("Нет ответа");
                                val.setTextColor(EliteUiComponents.COL_LED_RED);
                            } else {
                                val.setText(r.rttMs + " мс");
                                if (r.rttMs <= 70) val.setTextColor(EliteUiComponents.COL_LED_GREEN);
                                else if (r.rttMs <= 160) val.setTextColor(EliteUiComponents.COL_GOLD);
                                else val.setTextColor(EliteUiComponents.COL_LED_AMBER);
                            }
                            listBox.addView(createMetricRow(a, r.label + " (" + r.host + ")", val));
                        }
                    }
                });
            }
        };

        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                runTest.run();
            }
        });

        finalizeDialog(dialog, wrapOuter(a, card));
        runTest.run();
    }

    // ==================== 3. HIDDEN VIVO / ORIGINOS MENUS ====================

    public static void showHiddenMenusDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Скрытые инженерные меню Vivo",
                "Прямой доступ к секретным экранам OriginOS и Android (с авто-поддержкой Shizuku)"
        );

        LinearLayout box = createWellBox(a);
        addMenuItem(a, box, "Выбор сетей 4G / 5G (RadioInfo)",
                "Принудительно LTE Only, NR Only, VoLTE и статистика модема",
                OriginOsTweaksEngine.MENU_RADIO_5G, dialog);
        box.addView(createThinDivider(a));
        addMenuItem(a, box, "Инженерное меню Vivo (CIT)",
                "Заводские тесты дисплея, камер, датчиков и звука",
                OriginOsTweaksEngine.MENU_VIVO_ENGINEER, dialog);
        box.addView(createThinDivider(a));
        addMenuItem(a, box, "Менеджер фонового питания Vivo",
                "Автозапуск, фоновый режим и ограничения энергосбережения",
                OriginOsTweaksEngine.MENU_VIVO_BG_POWER, dialog);
        box.addView(createThinDivider(a));
        addMenuItem(a, box, "Для разработчиков Android",
                "Беспроводная отладка (Wi-Fi ADB), USB-отладка и частота экрана",
                OriginOsTweaksEngine.MENU_DEV_OPTIONS, dialog);
        box.addView(createThinDivider(a));
        addMenuItem(a, box, "Приложения по умолчанию",
                "Ассистент, браузер, звонилка и обработчики ссылок",
                OriginOsTweaksEngine.MENU_DEFAULT_APPS, dialog);
        card.addView(box);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Закрыть", true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }

    private static void addMenuItem(final Activity a, LinearLayout parent, String title, String sub,
                                    final int menuId, final Dialog dialog) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 13), dp(a, 11), dp(a, 13), dp(a, 11));
        row.setClickable(true);
        EliteUiComponents.attachPressPhysics(row, 0.98f);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                dialog.dismiss();
                OriginOsTweaksEngine.launchHiddenMenu(a, menuId);
            }
        });

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(a);
        tvT.setText(title);
        tvT.setTextSize(13.2f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(a);
        tvS.setText(sub);
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dp(a, 2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView ch = new TextView(a);
        ch.setText("›");
        ch.setTextSize(20f);
        ch.setTextColor(EliteUiComponents.COL_GOLD);
        ch.setPadding(dp(a, 8), 0, 0, 0);
        row.addView(ch);
        parent.addView(row);
    }

    // ==================== 4. DISPLAY, 120HZ, DPI & TIMEOUT TUNER ====================

    public static void showDisplayTunerDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Тюнер экрана, 120 Гц и DPI",
                "Скорость анимаций OriginOS, герцовка, таймаут экрана и плотность интерфейса"
        );

        // 1) Animation speed
        TextView lblAnim = new TextView(a);
        lblAnim.setText("СКОРОСТЬ АНИМАЦИЙ ORIGINOS");
        lblAnim.setTextSize(10f);
        lblAnim.setLetterSpacing(0.14f);
        lblAnim.setTextColor(EliteUiComponents.COL_GOLD);
        card.addView(lblAnim);

        EliteUiComponents.SegmentedChoiceView animBar = new EliteUiComponents.SegmentedChoiceView(
                a,
                new String[]{"0.5x Молния", "0.75x Флагман", "1.0x Штатно"},
                OriginOsTweaksEngine.getCurrentAnimationPreset(a)
        );
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 36));
        barLp.setMargins(0, dp(a, 6), 0, dp(a, 12));
        animBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.performHaptic(a);
                if (!OriginOsTweaksEngine.applyAnimationPreset(a, index)) {
                    Toast.makeText(a, "Нужно право WRITE_SECURE_SETTINGS или Shizuku", Toast.LENGTH_LONG).show();
                }
            }
        });
        card.addView(animBar, barLp);

        // 2) 120Hz & Stay Awake switches inside well
        LinearLayout swBox = createWellBox(a);
        swBox.addView(createSwitchItem(
                a,
                "Приоритет 120 Гц во всех приложениях",
                "min_refresh_rate = 120 Гц (выкл = штатный LTPO)",
                OriginOsTweaksEngine.isForced120HzEnabled(a),
                new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        GeminiPowerService.performHaptic(a);
                        if (!OriginOsTweaksEngine.setForced120Hz(a, checked)) {
                            Toast.makeText(a, "Разрешите «Изменение системных настроек» или запустите Shizuku", Toast.LENGTH_LONG).show();
                        }
                    }
                }
        ));
        swBox.addView(createThinDivider(a));
        swBox.addView(createSwitchItem(
                a,
                "Не гасить экран на зарядке",
                "Stay Awake по USB / AC / беспроводной (удобно в авто)",
                OriginOsTweaksEngine.isStayAwakeEnabled(a),
                new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
                    @Override
                    public void onToggle(boolean checked) {
                        GeminiPowerService.performHaptic(a);
                        if (!OriginOsTweaksEngine.setStayAwake(a, checked)) {
                            Toast.makeText(a, "Нужно право WRITE_SECURE_SETTINGS или Shizuku", Toast.LENGTH_LONG).show();
                        }
                    }
                }
        ));
        card.addView(swBox);

        // 3) Screen timeout selector
        TextView lblTo = new TextView(a);
        lblTo.setText("ТАЙМАУТ ПОГАСАНИЯ ЭКРАНА");
        lblTo.setTextSize(10f);
        lblTo.setLetterSpacing(0.14f);
        lblTo.setTextColor(EliteUiComponents.COL_GOLD);
        lblTo.setPadding(0, dp(a, 14), 0, 0);
        card.addView(lblTo);

        final int[] timeoutVals = new int[]{30000, 60000, 120000, 300000, 1800000};
        int curTo = OriginOsTweaksEngine.getScreenTimeoutMs(a);
        int curToIdx = 1;
        for (int i = 0; i < timeoutVals.length; i++) {
            if (Math.abs(curTo - timeoutVals[i]) <= 15000) {
                curToIdx = i;
                break;
            }
        }
        EliteUiComponents.SegmentedChoiceView toBar = new EliteUiComponents.SegmentedChoiceView(
                a,
                new String[]{"30 с", "1 мин", "2 мин", "5 мин", "30 мин"},
                curToIdx
        );
        LinearLayout.LayoutParams toLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 36));
        toLp.setMargins(0, dp(a, 6), 0, dp(a, 12));
        toBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.performHaptic(a);
                if (!OriginOsTweaksEngine.setScreenTimeoutMs(a, timeoutVals[index])) {
                    Toast.makeText(a, "Разрешите «Изменение системных настроек» или Shizuku", Toast.LENGTH_LONG).show();
                }
            }
        });
        card.addView(toBar, toLp);

        // 4) DPI Scaler (via Shizuku wm density)
        final int curDpi = a.getResources().getDisplayMetrics().densityDpi;
        final int curSw = a.getResources().getConfiguration().smallestScreenWidthDp;
        TextView lblDpi = new TextView(a);
        lblDpi.setText("МАСШТАБ DPI (СЕЙЧАС: " + curDpi + " DPI · " + curSw + "dp · SHIZUKU)");
        lblDpi.setTextSize(10f);
        lblDpi.setLetterSpacing(0.10f);
        lblDpi.setTextColor(EliteUiComponents.COL_GOLD);
        lblDpi.setPadding(0, dp(a, 4), 0, dp(a, 6));
        card.addView(lblDpi);

        final TextView tvDpiStatus = new TextView(a);
        tvDpiStatus.setText("Уменьшение DPI делает интерфейс OriginOS компактнее и вмещает больше контента. Сброс всегда возвращает заводской масштаб.");
        tvDpiStatus.setTextSize(11f);
        tvDpiStatus.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvDpiStatus.setPadding(0, 0, 0, dp(a, 8));
        card.addView(tvDpiStatus);

        LinearLayout dpiRow = new LinearLayout(a);
        dpiRow.setOrientation(LinearLayout.HORIZONTAL);
        int compactDpi = Math.max(320, Math.round(curDpi * 0.90f));
        int ultraDpi = Math.max(300, Math.round(curDpi * 0.82f));

        addDpiChip(a, dpiRow, "Сброс", 0, tvDpiStatus, 0);
        addDpiChip(a, dpiRow, "Компакт (" + compactDpi + ")", compactDpi, tvDpiStatus, dp(a, 6));
        addDpiChip(a, dpiRow, "Ультра (" + ultraDpi + ")", ultraDpi, tvDpiStatus, dp(a, 6));
        card.addView(dpiRow);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Готово", true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }

    private static void addDpiChip(final Activity a, LinearLayout row, String label,
                                   final int targetDpi, final TextView tvStatus, int leftMargin) {
        TextView chip = createPillBtn(a, label, false);
        chip.setTextSize(11f);
        chip.setPadding(dp(a, 8), dp(a, 9), dp(a, 8), dp(a, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(leftMargin, 0, 0, 0);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                OriginOsTweaksEngine.applyDpiPreset(targetDpi, new OriginOsTweaksEngine.OpCallback() {
                    @Override
                    public void onProgress(String msg) {
                    }

                    @Override
                    public void onComplete(boolean ok, String summary) {
                        tvStatus.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvStatus.setText(summary);
                    }
                });
            }
        });
        row.addView(chip);
    }

    private static LinearLayout createSwitchItem(final Activity a, String title, String sub,
                                                 boolean initial,
                                                 final EliteUiComponents.PrecisionSwitchView.OnToggleListener listener) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cLp.setMargins(0, 0, dp(a, 10), 0);
        col.setLayoutParams(cLp);

        TextView tvT = new TextView(a);
        tvT.setText(title);
        tvT.setTextSize(12.8f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(a);
        tvS.setText(sub);
        tvS.setTextSize(10.8f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dp(a, 2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(a, initial);
        sw.setOnToggleListener(listener);
        row.addView(sw);
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                if (listener != null) listener.onToggle(next);
            }
        });
        return row;
    }

    // ==================== 5. FULLSCREEN AMOLED DISPLAY TESTER ====================

    public static void showAmoledTesterDialog(final Activity a) {
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final int[] step = new int[]{0};
        final String[] names = new String[]{
                "1/7 · OLED Чёрный (#000000)",
                "2/7 · 5% Серый (#0D0D0D — тест зелёного тинта OLED)",
                "3/7 · Чистый Белый (#FFFFFF — выгорание и битые пиксели)",
                "4/7 · Красный субпиксель (#FF0000)",
                "5/7 · Зелёный субпиксель (#00FF00)",
                "6/7 · Синий субпиксель (#0000FF)",
                "7/7 · 10-bit Градиент серого (проверка бандинга)"
        };
        final int[] colors = new int[]{
                0xFF000000, 0xFF0D0D0D, 0xFFFFFFFF, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFF000000
        };

        FrameLayout root = new FrameLayout(a);
        final View canvasView = new View(a) {
            private final Paint p = new Paint();

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                int idx = step[0];
                if (idx == 6) {
                    p.setShader(new LinearGradient(0f, 0f, 0f, getHeight(),
                            0xFF000000, 0xFFFFFFFF, Shader.TileMode.CLAMP));
                    canvas.drawRect(0f, 0f, getWidth(), getHeight(), p);
                } else {
                    p.setShader(null);
                    canvas.drawColor(colors[idx]);
                }
            }
        };
        root.addView(canvasView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ));

        final TextView hintPill = new TextView(a);
        hintPill.setText(names[0] + "\nТап — следующий цвет · Удержание — выход");
        hintPill.setTextSize(12f);
        hintPill.setGravity(Gravity.CENTER);
        hintPill.setTextColor(0xFFFFFFFF);
        hintPill.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 10));
        hintPill.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 16f, 0xCC06080E, 0xDC040508, 0x44FFFFFF, 0x18FFFFFF, 0x0AFFFFFF
        ));
        FrameLayout.LayoutParams hLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        hLp.setMargins(dp(a, 16), 0, dp(a, 16), dp(a, 42));
        root.addView(hintPill, hLp);

        final Handler hideHandler = new Handler(Looper.getMainLooper());
        final Runnable hideHint = new Runnable() {
            @Override
            public void run() {
                hintPill.animate().alpha(0f).setDuration(350L).start();
            }
        };

        canvasView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step[0] = (step[0] + 1) % names.length;
                canvasView.invalidate();
                hintPill.animate().cancel();
                hintPill.setAlpha(1f);
                hintPill.setText(names[step[0]] + "\nТап — далее · Удержание — выход");
                hideHandler.removeCallbacks(hideHint);
                hideHandler.postDelayed(hideHint, 1800L);
            }
        });
        canvasView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                GeminiPowerService.performHaptic(a);
                dialog.dismiss();
                return true;
            }
        });

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                hideHandler.removeCallbacks(hideHint);
            }
        });

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams wlp = w.getAttributes();
                wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(wlp);
            }
        }
        dialog.show();
        if (w != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                ctrl.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                ctrl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        hideHandler.postDelayed(hideHint, 2400L);
    }

    // ==================== 6. TURBO CACHE TRIM, ART DEXOPT & PRIVACY ====================

    public static void showTurboCleanupDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Очистка кэша, ART и Приватность",
                "Безопасное обслуживание OriginOS без удаления данных, фото и логинов"
        );

        final TextView tvLog = new TextView(a);
        tvLog.setText("Выберите операцию ниже. Очистка кэша и ART-оптимизация работают через Shizuku; очистка буфера обмена работает мгновенно без прав.");
        tvLog.setTextSize(11.6f);
        tvLog.setLineSpacing(dp(a, 2), 1f);
        tvLog.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvLog.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        tvLog.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));
        card.addView(tvLog);

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(0, dp(a, 12), 0, 0);

        final TextView btnTrim = createPillBtn(a, "Очистить кэш всех приложений (Trim Caches)", true);
        final TextView btnDex = createPillBtn(a, "Ускорить приложения (ART bg-dexopt-job)", false);
        final TextView btnClip = createPillBtn(a, "Очистить буфер обмена (пароли / коды)", false);

        LinearLayout.LayoutParams mTop = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        mTop.setMargins(0, dp(a, 8), 0, 0);

        btnTrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                btnTrim.setEnabled(false);
                btnDex.setEnabled(false);
                OriginOsTweaksEngine.runSystemOptimization(OriginOsTweaksEngine.OPT_TRIM_CACHE, new OriginOsTweaksEngine.OpCallback() {
                    @Override
                    public void onProgress(String msg) {
                        tvLog.setTextColor(EliteUiComponents.COL_GOLD);
                        tvLog.setText(msg);
                    }

                    @Override
                    public void onComplete(boolean ok, String summary) {
                        btnTrim.setEnabled(true);
                        btnDex.setEnabled(true);
                        tvLog.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvLog.setText(summary);
                    }
                });
            }
        });

        btnDex.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                btnTrim.setEnabled(false);
                btnDex.setEnabled(false);
                OriginOsTweaksEngine.runSystemOptimization(OriginOsTweaksEngine.OPT_DEXOPT, new OriginOsTweaksEngine.OpCallback() {
                    @Override
                    public void onProgress(String msg) {
                        tvLog.setTextColor(EliteUiComponents.COL_GOLD);
                        tvLog.setText(msg);
                    }

                    @Override
                    public void onComplete(boolean ok, String summary) {
                        btnTrim.setEnabled(true);
                        btnDex.setEnabled(true);
                        tvLog.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvLog.setText(summary);
                    }
                });
            }
        });

        btnClip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                boolean ok = OriginOsTweaksEngine.clearClipboard(a);
                tvLog.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                tvLog.setText(ok ? "Буфер обмена полностью очищен." : "Не удалось очистить буфер обмена.");
            }
        });

        actions.addView(btnTrim, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        actions.addView(btnDex, mTop);
        actions.addView(btnClip, mTop);
        card.addView(actions);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Закрыть", false);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }

    // ==================== 7. X-AXIS HAPTICS STUDIO ====================

    public static void showHapticsStudioDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Студия вибромотора X-Axis",
                "Нажмите на любой профиль, чтобы протестировать чёткость линейного вибромотора Vivo"
        );

        String[] names = new String[]{
                "Тик часов", "Чёткий клик",
                "Тяжёлый удар", "Двойной клик",
                "Затвор камеры", "Пульс сердца"
        };
        int[] ids = new int[]{
                OriginOsTweaksEngine.HAPTIC_TICK, OriginOsTweaksEngine.HAPTIC_CLICK,
                OriginOsTweaksEngine.HAPTIC_HEAVY, OriginOsTweaksEngine.HAPTIC_DOUBLE,
                OriginOsTweaksEngine.HAPTIC_SHUTTER, OriginOsTweaksEngine.HAPTIC_HEARTBEAT
        };

        for (int rowIdx = 0; rowIdx < 3; rowIdx++) {
            LinearLayout r = new LinearLayout(a);
            r.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            if (rowIdx > 0) rLp.setMargins(0, dp(a, 8), 0, 0);
            r.setLayoutParams(rLp);

            for (int colIdx = 0; colIdx < 2; colIdx++) {
                final int idx = rowIdx * 2 + colIdx;
                final int pat = ids[idx];
                TextView btn = createPillBtn(a, names[idx], false);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (colIdx == 1) bLp.setMargins(dp(a, 8), 0, 0, 0);
                btn.setLayoutParams(bLp);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        OriginOsTweaksEngine.playHapticPattern(a, pat);
                    }
                });
                r.addView(btn);
            }
            card.addView(r);
        }

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Закрыть", true);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }

    // ==================== 8. PUSH BOOSTER DIALOG ====================

    public static void showPushBoosterDialog(final Activity a) {
        final List<OriginOsTweaksEngine.InstalledPushApp> apps = OriginOsTweaksEngine.scanInstalledPushApps(a);
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Ускоритель пушей OriginOS",
                "Добавляет установленные мессенджеры, почту и банки в Doze Whitelist, разрешает RUN_IN_BACKGROUND и переводит в Active Bucket (Shizuku)."
        );

        StringBuilder names = new StringBuilder();
        for (int i = 0; i < apps.size(); i++) {
            if (i > 0) names.append("  ·  ");
            names.append(apps.get(i).label);
        }

        final TextView tvBox = new TextView(a);
        tvBox.setText(apps.isEmpty()
                ? "Поддерживаемые мессенджеры/банки не обнаружены."
                : ("Найдено для ускорения (" + apps.size() + "):\n" + names));
        tvBox.setTextSize(11.8f);
        tvBox.setLineSpacing(dp(a, 3), 1f);
        tvBox.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvBox.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        tvBox.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));
        card.addView(tvBox);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);

        TextView btnClose = createPillBtn(a, "Закрыть", false);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);

        final TextView btnBoost = createPillBtn(a, "Ускорить пуши", true);
        LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        upLp.setMargins(dp(a, 8), 0, 0, 0);
        btnBoost.setLayoutParams(upLp);
        btnBoost.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnBoost.setEnabled(false);
                OriginOsTweaksEngine.boostPushNotifications(apps, new OriginOsTweaksEngine.PushBoostCallback() {
                    @Override
                    public void onProgress(String msg) {
                        if (!a.isFinishing() && !a.isDestroyed()) {
                            tvBox.setTextColor(EliteUiComponents.COL_GOLD);
                            tvBox.setText(msg);
                        }
                    }

                    @Override
                    public void onComplete(boolean ok, int boostedCount, String summary) {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        btnBoost.setEnabled(true);
                        tvBox.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvBox.setText(summary);
                    }
                });
            }
        });
        btnBar.addView(btnBoost);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }

    // ==================== 9. A-GPS PRECISION MODULE (BASIC + ADVANCED SUPL/NTP) ====================

    public static void showAgpsDialog(final Activity a, final Runnable onRequestLocationPerm) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Улучшение GPS и A-GPS",
                "Обновление альманахов XTRA, живой монитор спутников и настройка SUPL / NTP для китайских прошивок"
        );

        // --- TIER 1: BASIC MODE (NO SHIZUKU, NO ROOT) ---
        TextView lblBasic = new TextView(a);
        lblBasic.setText("БАЗОВЫЙ РЕЖИМ · БЕЗ SHIZUKU И ROOT");
        lblBasic.setTextSize(10f);
        lblBasic.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        lblBasic.setLetterSpacing(0.14f);
        lblBasic.setTextColor(EliteUiComponents.COL_LED_GREEN);
        lblBasic.setPadding(0, 0, 0, dp(a, 6));
        card.addView(lblBasic);

        LinearLayout gnssBox = createWellBox(a);
        final TextView tvSats = new TextView(a);
        tvSats.setText("Ожидание GPS...");
        final TextView tvConst = new TextView(a);
        tvConst.setText("GPS 0 · ГЛОН 0 · GAL 0 · BDS 0");
        final TextView tvSignal = new TextView(a);
        tvSignal.setText("— дБ-Гц");
        final TextView tvAcc = new TextView(a);
        tvAcc.setText("Ожидание фикса");

        gnssBox.addView(createMetricRow(a, "Спутники (в фиксе / видимых)", tvSats));
        gnssBox.addView(createThinDivider(a));
        gnssBox.addView(createMetricRow(a, "Группировки", tvConst));
        gnssBox.addView(createThinDivider(a));
        gnssBox.addView(createMetricRow(a, "Средний сигнал CN0", tvSignal));
        gnssBox.addView(createThinDivider(a));
        gnssBox.addView(createMetricRow(a, "Точность фикса", tvAcc));
        card.addView(gnssBox);

        final boolean hasLocPerm = AgpsManager.hasFineLocationPermission(a);
        final AgpsManager.GnssMonitorSession gnssSession = new AgpsManager.GnssMonitorSession(a, new AgpsManager.GnssUpdateListener() {
            @Override
            public void onGnssUpdated(AgpsManager.GnssLiveStats s) {
                if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                if (!s.providerEnabled) {
                    tvSats.setText("GPS выключен");
                    tvSats.setTextColor(EliteUiComponents.COL_LED_AMBER);
                    tvAcc.setText("Включите Геолокацию в шторке");
                    tvAcc.setTextColor(EliteUiComponents.COL_LED_AMBER);
                    return;
                }
                tvSats.setText(s.usedSatellites + " / " + s.totalSatellites);
                tvSats.setTextColor(s.usedSatellites >= 4 ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_GOLD);
                tvConst.setText(String.format(Locale.US, "GPS %d · ГЛОН %d · GAL %d · BDS %d",
                        s.gpsTotal, s.glonassTotal, s.galileoTotal, s.beidouTotal));
                tvConst.setTextColor(EliteUiComponents.COL_PLATINUM);
                tvSignal.setText(s.avgCn0DbHz > 0f ? String.format(Locale.US, "%.1f дБ-Гц", s.avgCn0DbHz) : "—");
                tvSignal.setTextColor(s.avgCn0DbHz >= 28f ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_GOLD);
                if (s.hasFix) {
                    tvAcc.setText(String.format(Locale.US, "±%.1f м (Фикс!)", s.accuracyMeters));
                    tvAcc.setTextColor(EliteUiComponents.COL_LED_GREEN);
                } else {
                    tvAcc.setText("Поиск спутников...");
                    tvAcc.setTextColor(EliteUiComponents.COL_SECONDARY);
                }
            }
        });

        final TextView tvBasicLog = new TextView(a);
        tvBasicLog.setTextSize(11.3f);
        tvBasicLog.setLineSpacing(dp(a, 2), 1f);
        tvBasicLog.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvBasicLog.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        tvBasicLog.setVisibility(View.GONE);
        LinearLayout.LayoutParams blLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        blLp.setMargins(0, dp(a, 8), 0, 0);
        tvBasicLog.setLayoutParams(blLp);
        tvBasicLog.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x24FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));

        if (!hasLocPerm) {
            tvSats.setText("Нужно разрешение");
            tvSats.setTextColor(EliteUiComponents.COL_LED_AMBER);
            tvAcc.setText("ACCESS_FINE_LOCATION");

            TextView btnPerm = createPillBtn(a, "Разрешить геолокацию для монитора и XTRA", true);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            pLp.setMargins(0, dp(a, 10), 0, 0);
            btnPerm.setLayoutParams(pLp);
            btnPerm.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.performHaptic(a);
                    dialog.dismiss();
                    if (onRequestLocationPerm != null) {
                        onRequestLocationPerm.run();
                    }
                }
            });
            card.addView(btnPerm);
        } else {
            final boolean[] clearOld = new boolean[]{true};
            LinearLayout clearBox = createWellBox(a);
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            cbLp.setMargins(0, dp(a, 8), 0, 0);
            clearBox.setLayoutParams(cbLp);
            clearBox.addView(createSwitchItem(
                    a,
                    "Сбросить устаревшие данные (delete_aiding_data)",
                    "Очищает битые/старые альманахи перед загрузкой свежих XTRA",
                    true,
                    new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
                        @Override
                        public void onToggle(boolean checked) {
                            clearOld[0] = checked;
                        }
                    }
            ));
            card.addView(clearBox);

            TextView btnRefreshBasic = createPillBtn(a, "Обновить альманахи и A-GPS (XTRA + время)", true);
            LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rbLp.setMargins(0, dp(a, 9), 0, 0);
            btnRefreshBasic.setLayoutParams(rbLp);
            btnRefreshBasic.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.performHaptic(a);
                    AgpsManager.BasicRefreshResult r = AgpsManager.refreshAgpsBasic(a, clearOld[0]);
                    tvBasicLog.setVisibility(View.VISIBLE);
                    tvBasicLog.setTextColor((r.timeInjected || r.xtraInjected)
                            ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                    tvBasicLog.setText(r.message);
                }
            });
            card.addView(btnRefreshBasic);
            card.addView(tvBasicLog);
        }

        // --- TIER 2: ADVANCED SUPL / NTP (SHIZUKU OR ADB, ALWAYS VISIBLE!) ---
        final AgpsManager.AgpsSystemConfig sysCfg = AgpsManager.readSystemConfig(a);

        LinearLayout advHead = new LinearLayout(a);
        advHead.setOrientation(LinearLayout.HORIZONTAL);
        advHead.setGravity(Gravity.CENTER_VERTICAL);
        advHead.setPadding(0, dp(a, 16), 0, dp(a, 6));

        TextView lblAdv = new TextView(a);
        lblAdv.setText("РАСШИРЕННЫЙ РЕЖИМ · SUPL И NTP");
        lblAdv.setTextSize(10f);
        lblAdv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        lblAdv.setLetterSpacing(0.12f);
        lblAdv.setTextColor(EliteUiComponents.COL_GOLD);
        lblAdv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        advHead.addView(lblAdv);

        TextView tvPrivBadge = new TextView(a);
        tvPrivBadge.setText(sysCfg.canWriteAdvanced ? "Готово" : "Нужен Shizuku / ADB");
        tvPrivBadge.setTextSize(9.8f);
        tvPrivBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvPrivBadge.setTextColor(sysCfg.canWriteAdvanced ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        tvPrivBadge.setPadding(dp(a, 8), dp(a, 3), dp(a, 8), dp(a, 3));
        tvPrivBadge.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 999f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                sysCfg.canWriteAdvanced ? 0x552ECC71 : 0x66F0B442, 0x14FFFFFF, 0x06FFFFFF
        ));
        advHead.addView(tvPrivBadge);
        card.addView(advHead);

        LinearLayout curCfgBox = createWellBox(a);
        final TextView tvCurSupl = new TextView(a);
        tvCurSupl.setText(sysCfg.suplHost + ":" + sysCfg.suplPort);
        final TextView tvCurNtp = new TextView(a);
        tvCurNtp.setText(sysCfg.ntpServer);
        final TextView tvCurAgps = new TextView(a);
        tvCurAgps.setText(sysCfg.assistedGpsEnabled ? "Вкл (1)" : "Выкл (0)");
        curCfgBox.addView(createMetricRow(a, "A-GPS (assisted_gps_enabled)", tvCurAgps));
        curCfgBox.addView(createThinDivider(a));
        curCfgBox.addView(createMetricRow(a, "SUPL-сервер", tvCurSupl));
        curCfgBox.addView(createThinDivider(a));
        curCfgBox.addView(createMetricRow(a, "NTP-сервер времени", tvCurNtp));
        card.addView(curCfgBox);

        final TextView tvAdvLog = new TextView(a);
        tvAdvLog.setTextSize(11.3f);
        tvAdvLog.setLineSpacing(dp(a, 2), 1f);
        tvAdvLog.setTextColor(sysCfg.canWriteAdvanced ? EliteUiComponents.COL_SECONDARY : EliteUiComponents.COL_LED_AMBER);
        tvAdvLog.setText(sysCfg.canWriteAdvanced
                ? ("Источник прав: " + sysCfg.privilegeSource + ". Перед записью проверяется TCP-доступность хоста.")
                : "Требуется Shizuku или ADB (WRITE_SECURE_SETTINGS). Базовое обновление XTRA и монитор спутников выше работают и без них.");
        tvAdvLog.setPadding(0, dp(a, 8), 0, dp(a, 8));
        card.addView(tvAdvLog);

        // Custom / Selected SUPL input + Preset quick-fill buttons
        final EditText etSupl = new EditText(a);
        etSupl.setHint("supl.vodafone.com:7275");
        etSupl.setHintTextColor(0xFF7D8699);
        etSupl.setText("supl.vodafone.com:7275");
        etSupl.setTextSize(12.5f);
        etSupl.setTextColor(EliteUiComponents.COL_INK);
        etSupl.setSingleLine(true);
        etSupl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        etSupl.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        etSupl.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x36FFFFFF, 0x14FFFFFF, 0x08FFFFFF
        ));
        card.addView(etSupl);

        // 3 SUPL Preset chips
        LinearLayout suplChipRow = new LinearLayout(a);
        suplChipRow.setOrientation(LinearLayout.HORIZONTAL);
        suplChipRow.setPadding(0, dp(a, 7), 0, dp(a, 8));
        String[] shortPresetLabels = new String[]{"Vodafone EU", "Google", "Яндекс РФ"};
        for (int i = 0; i < AgpsManager.SUPL_PRESETS.length; i++) {
            final String hp = AgpsManager.SUPL_PRESETS[i][1] + ":" + AgpsManager.SUPL_PRESETS[i][2];
            TextView chip = createPillBtn(a, shortPresetLabels[i], false);
            chip.setTextSize(10.8f);
            chip.setPadding(dp(a, 6), dp(a, 7), dp(a, 6), dp(a, 7));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) cLp.setMargins(dp(a, 6), 0, 0, 0);
            chip.setLayoutParams(cLp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.performHaptic(a);
                    etSupl.setText(hp);
                }
            });
            suplChipRow.addView(chip);
        }
        card.addView(suplChipRow);

        // NTP selector
        final int[] selectedNtp = new int[]{0};
        EliteUiComponents.SegmentedChoiceView ntpBar = new EliteUiComponents.SegmentedChoiceView(
                a,
                new String[]{"NTP MSK-IX", "NTP Pool", "Google Time"},
                0
        );
        ntpBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                selectedNtp[0] = index;
                GeminiPowerService.performHaptic(a);
            }
        });
        card.addView(ntpBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 34)));

        LinearLayout advBtns = new LinearLayout(a);
        advBtns.setOrientation(LinearLayout.HORIZONTAL);
        advBtns.setPadding(0, dp(a, 10), 0, 0);

        final TextView btnApplySupl = createPillBtn(a, "Проверить TCP и применить", sysCfg.canWriteAdvanced);
        final TextView btnResetSupl = createPillBtn(a, "Заводской сброс", false);
        LinearLayout.LayoutParams aLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f);
        LinearLayout.LayoutParams aLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        aLp2.setMargins(dp(a, 7), 0, 0, 0);
        btnApplySupl.setLayoutParams(aLp1);
        btnResetSupl.setLayoutParams(aLp2);
        btnApplySupl.setTextSize(11.3f);
        btnResetSupl.setTextSize(11.3f);

        btnApplySupl.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                String raw = etSupl.getText() != null ? etSupl.getText().toString().trim() : "";
                String host = raw;
                int port = 7275;
                int colon = raw.lastIndexOf(':');
                if (colon > 0) {
                    host = raw.substring(0, colon).trim();
                    try {
                        port = Integer.parseInt(raw.substring(colon + 1).trim());
                    } catch (Throwable ignored) {
                        port = -1;
                    }
                }
                String ntp = AgpsManager.NTP_PRESETS[Math.max(0, Math.min(AgpsManager.NTP_PRESETS.length - 1, selectedNtp[0]))][1];
                btnApplySupl.setEnabled(false);
                btnResetSupl.setEnabled(false);
                AgpsManager.testAndApplySuplAsync(a, host, port, ntp, new AgpsManager.ApplyCallback() {
                    @Override
                    public void onProgress(String status) {
                        if (!dialog.isShowing()) return;
                        tvAdvLog.setTextColor(EliteUiComponents.COL_GOLD);
                        tvAdvLog.setText(status);
                    }

                    @Override
                    public void onComplete(boolean ok, String summary) {
                        if (!dialog.isShowing()) return;
                        btnApplySupl.setEnabled(true);
                        btnResetSupl.setEnabled(true);
                        tvAdvLog.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvAdvLog.setText(summary);
                        AgpsManager.AgpsSystemConfig updated = AgpsManager.readSystemConfig(a);
                        tvCurSupl.setText(updated.suplHost + ":" + updated.suplPort);
                        tvCurNtp.setText(updated.ntpServer);
                        tvCurAgps.setText(updated.assistedGpsEnabled ? "Вкл (1)" : "Выкл (0)");
                    }
                });
            }
        });

        btnResetSupl.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                btnApplySupl.setEnabled(false);
                btnResetSupl.setEnabled(false);
                AgpsManager.resetAgpsToStockAsync(a, new AgpsManager.ApplyCallback() {
                    @Override
                    public void onProgress(String status) {
                        if (!dialog.isShowing()) return;
                        tvAdvLog.setTextColor(EliteUiComponents.COL_GOLD);
                        tvAdvLog.setText(status);
                    }

                    @Override
                    public void onComplete(boolean ok, String summary) {
                        if (!dialog.isShowing()) return;
                        btnApplySupl.setEnabled(true);
                        btnResetSupl.setEnabled(true);
                        tvAdvLog.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                        tvAdvLog.setText(summary);
                        AgpsManager.AgpsSystemConfig updated = AgpsManager.readSystemConfig(a);
                        tvCurSupl.setText(updated.suplHost + ":" + updated.suplPort);
                        tvCurNtp.setText(updated.ntpServer);
                    }
                });
            }
        });

        advBtns.addView(btnApplySupl);
        advBtns.addView(btnResetSupl);
        card.addView(advBtns);

        LinearLayout foot = new LinearLayout(a);
        foot.setGravity(Gravity.END);
        foot.setPadding(0, dp(a, 14), 0, 0);
        TextView btnClose = createPillBtn(a, "Закрыть", false);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        foot.addView(btnClose);
        card.addView(foot);

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                gnssSession.stop();
            }
        });

        finalizeDialog(dialog, wrapOuter(a, card));
        if (hasLocPerm) {
            gnssSession.start();
        }
    }

    // ==================== 10. AI CLOUD REGIONAL & ROUTING DIAGNOSTICS ====================

    public static void showAiCloudDiagnosticsDialog(final Activity a) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Диагностика ИИ-облака и региона",
                "Проверка влияния локальных настроек, DNS, DoH, TLS-хендшейка и региональных ограничений серверов ИИ"
        );

        final TextView tvVerdictTitle = new TextView(a);
        tvVerdictTitle.setText("Запуск диагностики...");
        tvVerdictTitle.setTextSize(13.8f);
        tvVerdictTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvVerdictTitle.setTextColor(EliteUiComponents.COL_GOLD);

        final TextView tvVerdictBody = new TextView(a);
        tvVerdictBody.setText("Проверяем DNS, TLS, DoH и доступность серверов Gemini...");
        tvVerdictBody.setTextSize(11.5f);
        tvVerdictBody.setLineSpacing(dp(a, 2), 1f);
        tvVerdictBody.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvVerdictBody.setPadding(0, dp(a, 4), 0, 0);

        LinearLayout verdictBox = createWellBox(a);
        verdictBox.setPadding(dp(a, 13), dp(a, 11), dp(a, 13), dp(a, 11));
        verdictBox.addView(tvVerdictTitle);
        verdictBox.addView(tvVerdictBody);
        card.addView(verdictBox);

        final LinearLayout detailsBox = createWellBox(a);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dLp.setMargins(0, dp(a, 10), 0, 0);
        detailsBox.setLayoutParams(dLp);
        card.addView(detailsBox);

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);

        final TextView btnDnsAuto = createPillBtn(a, "DNS → Авто", false);
        final TextView btnRetry = createPillBtn(a, "Повторить", false);
        TextView btnClose = createPillBtn(a, "Закрыть", true);

        LinearLayout.LayoutParams m8 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        m8.setMargins(dp(a, 6), 0, 0, 0);
        btnRetry.setLayoutParams(m8);
        LinearLayout.LayoutParams m8b = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        m8b.setMargins(dp(a, 6), 0, 0, 0);
        btnClose.setLayoutParams(m8b);

        btnDnsAuto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                boolean ok = OriginOsTweaksEngine.applyPrivateDnsPreset(a, OriginOsTweaksEngine.DNS_AUTO);
                Toast.makeText(a, ok ? "Частный DNS переведён в «Авто»" : "Нужен Shizuku или WRITE_SECURE_SETTINGS", Toast.LENGTH_SHORT).show();
            }
        });
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnDnsAuto);
        btnBar.addView(btnRetry);
        btnBar.addView(btnClose);
        card.addView(btnBar);

        final Runnable runDiag = new Runnable() {
            @Override
            public void run() {
                btnRetry.setEnabled(false);
                tvVerdictTitle.setText("Диагностика сети и ИИ-облака...");
                tvVerdictTitle.setTextColor(EliteUiComponents.COL_GOLD);
                detailsBox.removeAllViews();

                AiCloudDiagnosticsEngine.runFullDiagnostics(a, new AiCloudDiagnosticsEngine.Callback() {
                    @Override
                    public void onProgress(String step) {
                        if (!dialog.isShowing()) return;
                        tvVerdictBody.setText(step);
                    }

                    @Override
                    public void onComplete(AiCloudDiagnosticsEngine.DiagnosticsReport r) {
                        if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                        btnRetry.setEnabled(true);
                        tvVerdictTitle.setText(r.verdictTitle);
                        if (r.verdictTone == 0) tvVerdictTitle.setTextColor(EliteUiComponents.COL_LED_GREEN);
                        else if (r.verdictTone == 1) tvVerdictTitle.setTextColor(EliteUiComponents.COL_LED_AMBER);
                        else tvVerdictTitle.setTextColor(EliteUiComponents.COL_LED_RED);
                        tvVerdictBody.setText(r.verdictBody);

                        detailsBox.removeAllViews();
                        for (int i = 0; i < r.probes.size(); i++) {
                            if (i > 0) detailsBox.addView(createThinDivider(a));
                            AiCloudDiagnosticsEngine.EndpointProbe p = r.probes.get(i);
                            TextView val = new TextView(a);
                            val.setText(p.detail);
                            if ("ok".equals(p.errorKind)) val.setTextColor(EliteUiComponents.COL_LED_GREEN);
                            else if ("rate_limit".equals(p.errorKind) || "dns_fail".equals(p.errorKind)) val.setTextColor(EliteUiComponents.COL_LED_AMBER);
                            else val.setTextColor(EliteUiComponents.COL_LED_RED);
                            detailsBox.addView(createMetricRow(a, p.label, val));
                        }
                        detailsBox.addView(createThinDivider(a));
                        TextView tvDns = new TextView(a);
                        tvDns.setText(r.privateDnsMode + " · " + r.privateDnsHost);
                        tvDns.setTextColor(EliteUiComponents.COL_PLATINUM);
                        detailsBox.addView(createMetricRow(a, "Частный DNS", tvDns));

                        detailsBox.addView(createThinDivider(a));
                        TextView tvVpn = new TextView(a);
                        tvVpn.setText((r.vpnActive ? "VPN активен" : "Без VPN") + " · Прокси: " + r.systemProxy);
                        tvVpn.setTextColor(r.vpnActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_SECONDARY);
                        detailsBox.addView(createMetricRow(a, "Маршрут", tvVpn));

                        detailsBox.addView(createThinDivider(a));
                        TextView tvTz = new TextView(a);
                        tvTz.setText(r.timezoneId + " · " + r.localeTag);
                        tvTz.setTextColor(EliteUiComponents.COL_SECONDARY);
                        detailsBox.addView(createMetricRow(a, "Пояс / Локаль", tvTz));

                        detailsBox.addView(createThinDivider(a));
                        TextView tvDoh = new TextView(a);
                        tvDoh.setText(r.dohSummary);
                        tvDoh.setTextSize(11f);
                        tvDoh.setTextColor(r.dnsMismatchSuspected ? EliteUiComponents.COL_LED_AMBER : EliteUiComponents.COL_SECONDARY);
                        tvDoh.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
                        detailsBox.addView(tvDoh);

                        detailsBox.addView(createThinDivider(a));
                        TextView tvLocal = new TextView(a);
                        tvLocal.setText("Локальный аудит: " + r.localAuditNote);
                        tvLocal.setTextSize(11f);
                        tvLocal.setTextColor(r.localAppConflict ? EliteUiComponents.COL_LED_AMBER : EliteUiComponents.COL_LED_GREEN);
                        tvLocal.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
                        detailsBox.addView(tvLocal);
                    }
                });
            }
        };

        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                runDiag.run();
            }
        });

        finalizeDialog(dialog, wrapOuter(a, card));
        runDiag.run();
    }

    // ==================== 11. APP EXCLUSION BLACKLIST (OFFLINE AI / CAMERA AUTO-PAUSE) ====================

    public static void showAppBlacklistDialog(final Activity a, final Runnable onUpdated) {
        final Dialog dialog = createBaseDialog(a);
        LinearLayout card = createModalCard(
                a,
                "Исключения приложений (Авто-пауза)",
                "Внутри выбранных программ автоматически ставятся на паузу все перехваты, сенсоры Back Tap и нижний оверлей — ноль помех для оффлайн-моделей и игр"
        );

        final Set<String> selected = GeminiPowerService.getExcludedPackages(a);

        // Build unified list: known offline AI presets + all installed launcher apps
        final LinkedHashMap<String, String> allApps = new LinkedHashMap<String, String>();
        allApps.put("com.pocketpalai", "PocketPal AI (оффлайн LLM)");
        allApps.put("ai.mlc.mlcchat", "MLC Chat (оффлайн LLM)");
        allApps.put("com.termux", "Termux (Llama / CLI)");
        allApps.put("com.layla", "Layla AI (оффлайн LLM)");
        allApps.put("com.chatterui", "ChatterUI (оффлайн LLM)");
        allApps.put("com.danemadsen.maid", "Maid (оффлайн LLM)");
        allApps.put("com.ollamachat", "Ollama Client");
        allApps.put("com.vivo.aiengine", "Vivo AI Engine (BlueLM)");
        allApps.put("com.vivo.bluelm", "Vivo BlueLM Оффлайн");

        try {
            PackageManager pm = a.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        String pkg = ri.activityInfo.packageName;
                        if (a.getPackageName().equals(pkg)) continue;
                        if (!allApps.containsKey(pkg)) {
                            CharSequence lbl = ri.loadLabel(pm);
                            allApps.put(pkg, lbl != null ? lbl.toString() : pkg);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // Also ensure any user-added custom packages appear
        for (String s : selected) {
            if (!allApps.containsKey(s)) {
                allApps.put(s, s);
            }
        }

        // Manual package add row
        LinearLayout addRow = new LinearLayout(a);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setPadding(0, 0, 0, dp(a, 10));

        final EditText etPkg = new EditText(a);
        etPkg.setHint("Добавить пакет (напр. com.example.llm)");
        etPkg.setHintTextColor(0xFF7D8699);
        etPkg.setTextSize(12f);
        etPkg.setTextColor(EliteUiComponents.COL_INK);
        etPkg.setSingleLine(true);
        etPkg.setPadding(dp(a, 11), dp(a, 8), dp(a, 11), dp(a, 8));
        etPkg.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density(a), 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x30FFFFFF, 0x12FFFFFF, 0x06FFFFFF
        ));
        etPkg.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        addRow.addView(etPkg);

        TextView btnAdd = createPillBtn(a, "+", true);
        btnAdd.setPadding(dp(a, 14), dp(a, 8), dp(a, 14), dp(a, 8));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        addLp.setMargins(dp(a, 7), 0, 0, 0);
        btnAdd.setLayoutParams(addLp);
        addRow.addView(btnAdd);
        card.addView(addRow);

        ScrollView listScroll = new ScrollView(a);
        listScroll.setVerticalScrollBarEnabled(false);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 300)
        );
        listScroll.setLayoutParams(lsLp);

        final LinearLayout listBox = createWellBox(a);
        listScroll.addView(listBox);
        card.addView(listScroll);

        final Runnable[] renderListRef = new Runnable[1];
        renderListRef[0] = new Runnable() {
            @Override
            public void run() {
                listBox.removeAllViews();
                List<Map.Entry<String, String>> entries = new ArrayList<Map.Entry<String, String>>(allApps.entrySet());
                Collections.sort(entries, new Comparator<Map.Entry<String, String>>() {
                    @Override
                    public int compare(Map.Entry<String, String> o1, Map.Entry<String, String> o2) {
                        boolean s1 = selected.contains(o1.getKey());
                        boolean s2 = selected.contains(o2.getKey());
                        if (s1 != s2) return s1 ? -1 : 1;
                        return o1.getValue().compareToIgnoreCase(o2.getValue());
                    }
                });
                for (int i = 0; i < entries.size(); i++) {
                    if (i > 0) listBox.addView(createThinDivider(a));
                    final String pkg = entries.get(i).getKey();
                    String title = entries.get(i).getValue();
                    boolean isChecked = selected.contains(pkg);
                    listBox.addView(createSwitchItem(
                            a,
                            title,
                            pkg,
                            isChecked,
                            new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
                                @Override
                                public void onToggle(boolean checked) {
                                    GeminiPowerService.performHaptic(a);
                                    if (checked) selected.add(pkg);
                                    else selected.remove(pkg);
                                    GeminiPowerService.setExcludedPackages(a, selected);
                                    if (onUpdated != null) onUpdated.run();
                                }
                            }
                    ));
                }
            }
        };

        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p = etPkg.getText() != null ? etPkg.getText().toString().trim() : "";
                if (p.length() < 3 || !p.contains(".")) {
                    Toast.makeText(a, "Введите имя пакета вида com.app.name", Toast.LENGTH_SHORT).show();
                    return;
                }
                GeminiPowerService.performHaptic(a);
                allApps.put(p, p);
                selected.add(p);
                GeminiPowerService.setExcludedPackages(a, selected);
                etPkg.setText("");
                renderListRef[0].run();
                if (onUpdated != null) onUpdated.run();
            }
        });

        renderListRef[0].run();

        LinearLayout btnBar = new LinearLayout(a);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(a, 14), 0, 0);

        TextView btnDefaults = createPillBtn(a, "По умолчанию", false);
        btnDefaults.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(a);
                selected.clear();
                selected.addAll(GeminiPowerService.DEFAULT_EXCLUDED_PACKAGES);
                GeminiPowerService.setExcludedPackages(a, selected);
                renderListRef[0].run();
                if (onUpdated != null) onUpdated.run();
            }
        });
        btnBar.addView(btnDefaults);

        TextView btnClose = createPillBtn(a, "Готово", true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cLp.setMargins(dp(a, 8), 0, 0, 0);
        btnClose.setLayoutParams(cLp);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);
        card.addView(btnBar);

        finalizeDialog(dialog, wrapOuter(a, card));
    }
}
