package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import java.util.function.Consumer;
import rikka.shizuku.Shizuku;

public class InfoActivity extends Activity {

    private float dp;

    // Header & Stage Views
    private LinearLayout topBar;
    private FrameLayout stageContainer;
    private View tabCockpitView;
    private View tabGesturesView;
    private View tabSystemView;
    private EliteUiComponents.SegmentedDockView bottomDock;

    // Live Telemetry Controls
    private View headerStatusDot;
    private TextView headerStatusText;
    private EliteUiComponents.TactileTriggerDialView triggerDial;
    private TextView tvCockpitHeadline;
    private TextView tvCockpitSubline;
    private View metricBridgeDot;
    private TextView tvMetricBridge;
    private TextView tvMetricSessions;

    private View shizukuDot;
    private TextView tvShizukuState;
    private View secureDot;
    private TextView tvSecureState;
    private LinearLayout shizukuActionSlot;
    private TextView tvDebloatSub;

    // Auto-Update UI Controls
    private View cockpitUpdateBanner;
    private TextView tvCockpitUpdateText;
    private TextView tvUpdateTitle;
    private TextView tvUpdateSub;
    private AppUpdateManager.UpdateInfo latestUpdateInfo;
    private boolean pendingInstallAfterPermission = false;

    private int currentTab = 0;

    private final Runnable serviceStateCallback = new Runnable() {
        @Override
        public void run() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                    }
                }
            });
        }
    };

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = new Shizuku.OnBinderReceivedListener() {
        @Override
        public void onBinderReceived() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                }
            });
        }
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = new Shizuku.OnBinderDeadListener() {
        @Override
        public void onBinderDead() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                }
            });
        }
    };

    private final Shizuku.OnRequestPermissionResultListener requestPermissionResultListener = new Shizuku.OnRequestPermissionResultListener() {
        @Override
        public void onRequestPermissionResult(int requestCode, final int grantResult) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    updateStatusIndicators();
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        Toast.makeText(InfoActivity.this, "Доступ Shizuku предоставлен", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(InfoActivity.this, "Доступ Shizuku отклонён", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureEdgeToEdgeWindow();
        TriggerActivity.ensureSystemSettingsIfPermitted(this);

        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(requestPermissionResultListener);
        } catch (Throwable ignored) {
        }

        dp = getResources().getDisplayMetrics().density;

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(EliteUiComponents.COL_BG);

        LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        shell.addView(mainColumn, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // 1. Fixed Architectural Top Header Bar
        topBar = buildTopHeaderBar();
        mainColumn.addView(topBar);

        // 2. Central Viewport Stage (3 discrete screens — no endless scroll dump)
        stageContainer = new FrameLayout(this);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
        );
        stageContainer.setLayoutParams(stageLp);
        mainColumn.addView(stageContainer);

        tabCockpitView = buildCockpitTab();
        tabGesturesView = buildGesturesTab();
        tabSystemView = buildSystemTab();

        tabGesturesView.setVisibility(View.GONE);
        tabSystemView.setVisibility(View.GONE);

        stageContainer.addView(tabCockpitView);
        stageContainer.addView(tabGesturesView);
        stageContainer.addView(tabSystemView);

        // 3. Bottom Scrim + Floating Smoked-Glass Segmented Dock
        View bottomScrim = new View(this);
        bottomScrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xF207080A, 0xB807080A, 0x0007080A}
        ));
        bottomScrim.setClickable(false);
        final FrameLayout.LayoutParams bScrimLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(104),
                Gravity.BOTTOM
        );
        shell.addView(bottomScrim, bScrimLp);

        bottomDock = new EliteUiComponents.SegmentedDockView(this);
        final FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(54),
                Gravity.BOTTOM
        );
        dockLp.setMargins(dpInt(22), 0, dpInt(22), dpInt(22));
        bottomDock.setLayoutParams(dockLp);
        bottomDock.setOnTabSelectedListener(new EliteUiComponents.SegmentedDockView.OnTabSelectedListener() {
            @Override
            public void onTabSelected(int index) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                switchStageTab(index);
            }
        });
        shell.addView(bottomDock);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            shell.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int topInset = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    int botInset = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                    topBar.setPadding(dpInt(20), topInset + dpInt(12), dpInt(20), dpInt(10));
                    dockLp.setMargins(dpInt(22), 0, dpInt(22), botInset + dpInt(14));
                    bottomDock.setLayoutParams(dockLp);
                    bScrimLp.height = botInset + dpInt(92);
                    return insets;
                }
            });
        }

        setContentView(shell);
        updateStatusIndicators();
        checkUpdatesAndApplyUi(false);
    }

    private void switchStageTab(int nextIndex) {
        if (nextIndex == currentTab) {
            return;
        }
        int dir = nextIndex > currentTab ? 1 : -1;
        currentTab = nextIndex;

        View[] views = new View[]{tabCockpitView, tabGesturesView, tabSystemView};
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (i == nextIndex) {
                v.setVisibility(View.VISIBLE);
                v.setAlpha(0f);
                v.setTranslationX(dir * dpInt(10));
                v.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(190L)
                        .setInterpolator(new DecelerateInterpolator(1.6f))
                        .start();
            } else {
                v.setVisibility(View.GONE);
            }
        }
    }

    private LinearLayout buildTopHeaderBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(20), dpInt(42), dpInt(20), dpInt(10));

        bar.addView(new EliteUiComponents.KaiMonogramView(this, 26));

        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.HORIZONTAL);
        brandCol.setGravity(Gravity.CENTER_VERTICAL);
        brandCol.setPadding(dpInt(10), 0, 0, 0);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBrand = new TextView(this);
        tvBrand.setText("GEMINI");
        tvBrand.setTextSize(15.5f);
        tvBrand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvBrand.setLetterSpacing(0.12f);
        tvBrand.setTextColor(EliteUiComponents.COL_INK);
        brandCol.addView(tvBrand);

        TextView tvSeries = new TextView(this);
        tvSeries.setText("ORIGIN");
        tvSeries.setTextSize(15.5f);
        tvSeries.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tvSeries.setLetterSpacing(0.12f);
        tvSeries.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSeries.setPadding(dpInt(6), 0, 0, 0);
        brandCol.addView(tvSeries);

        bar.addView(brandCol);

        // Minimalist Machined Status Pill
        LinearLayout statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dpInt(11), dpInt(6), dpInt(12), dpInt(6));
        statusPill.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 999f, false));
        statusPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusPill, 0.96f);
        statusPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (GeminiPowerService.instance == null) {
                    openAccessibilitySettings();
                } else {
                    bottomDock.selectTab(2, true);
                    switchStageTab(2);
                }
            }
        });

        headerStatusDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(6), dpInt(6));
        dotLp.setMargins(0, 0, dpInt(7), 0);
        headerStatusDot.setLayoutParams(dotLp);
        statusPill.addView(headerStatusDot);

        headerStatusText = new TextView(this);
        headerStatusText.setTextSize(11.5f);
        headerStatusText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headerStatusText.setLetterSpacing(0.03f);
        headerStatusText.setTextColor(EliteUiComponents.COL_PLATINUM);
        statusPill.addView(headerStatusText);

        bar.addView(statusPill);
        return bar;
    }

    /**
     * TAB 1: Tactile Single-Screen Instrument Cockpit
     */
    private View buildCockpitTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // Subtle Gold Update Banner (hidden unless a newer release exists on kaistudio.ru)
        LinearLayout updBanner = new LinearLayout(this);
        updBanner.setOrientation(LinearLayout.HORIZONTAL);
        updBanner.setGravity(Gravity.CENTER_VERTICAL);
        updBanner.setPadding(dpInt(14), dpInt(10), dpInt(14), dpInt(10));
        updBanner.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 16f,
                EliteUiComponents.COL_SURFACE_TOP, EliteUiComponents.COL_SURFACE_BOT,
                0x45D6B370, 0x1AD6B370, 0x0AD6B370
        ));
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ubLp.setMargins(0, dpInt(2), 0, dpInt(10));
        updBanner.setLayoutParams(ubLp);
        updBanner.setClickable(true);
        updBanner.setVisibility(View.GONE);
        updBanner.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 30, true));

        tvCockpitUpdateText = new TextView(this);
        tvCockpitUpdateText.setText("Доступно обновление");
        tvCockpitUpdateText.setTextSize(13f);
        tvCockpitUpdateText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvCockpitUpdateText.setTextColor(EliteUiComponents.COL_GOLD);
        LinearLayout.LayoutParams uTxtLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        uTxtLp.setMargins(dpInt(11), 0, dpInt(8), 0);
        tvCockpitUpdateText.setLayoutParams(uTxtLp);
        updBanner.addView(tvCockpitUpdateText);

        TextView uArrow = new TextView(this);
        uArrow.setText("›");
        uArrow.setTextSize(19f);
        uArrow.setTextColor(EliteUiComponents.COL_GOLD);
        updBanner.addView(uArrow);

        updBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                    openUpdateDialog(latestUpdateInfo);
                }
            }
        });
        cockpitUpdateBanner = updBanner;
        page.addView(updBanner);

        // Focal Instrument Card (Centerpiece Dial + Readout + 3-Cell Telemetry Strip)
        LinearLayout heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setGravity(Gravity.CENTER_HORIZONTAL);
        heroCard.setPadding(dpInt(18), dpInt(20), dpInt(18), dpInt(16));
        heroCard.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 24f, true));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        heroLp.setMargins(0, dpInt(4), 0, dpInt(12));
        heroCard.setLayoutParams(heroLp);

        TextView microTag = new TextView(this);
        microTag.setText("ГОЛОСОВОЙ ПРИВОД  ·  V3.4");
        microTag.setTextSize(10f);
        microTag.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        microTag.setLetterSpacing(0.18f);
        microTag.setTextColor(EliteUiComponents.COL_GOLD);
        microTag.setGravity(Gravity.CENTER);
        heroCard.addView(microTag);

        triggerDial = new EliteUiComponents.TactileTriggerDialView(this);
        LinearLayout.LayoutParams dialLp = new LinearLayout.LayoutParams(dpInt(212), dpInt(206));
        dialLp.setMargins(0, dpInt(4), 0, dpInt(2));
        triggerDial.setLayoutParams(dialLp);
        triggerDial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TriggerActivity.launchGeminiOverlay(InfoActivity.this);
            }
        });
        heroCard.addView(triggerDial);

        tvCockpitHeadline = new TextView(this);
        tvCockpitHeadline.setTextSize(17f);
        tvCockpitHeadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvCockpitHeadline.setTextColor(EliteUiComponents.COL_INK);
        tvCockpitHeadline.setGravity(Gravity.CENTER);
        heroCard.addView(tvCockpitHeadline);

        tvCockpitSubline = new TextView(this);
        tvCockpitSubline.setTextSize(12.5f);
        tvCockpitSubline.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvCockpitSubline.setGravity(Gravity.CENTER);
        tvCockpitSubline.setPadding(dpInt(8), dpInt(4), dpInt(8), dpInt(16));
        heroCard.addView(tvCockpitSubline);

        // Hairline Divider
        View hLine = new View(this);
        hLine.setBackgroundColor(EliteUiComponents.COL_DIVIDER);
        hLine.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        heroCard.addView(hLine);

        // 3-Column Tabular Telemetry Strip
        LinearLayout telemetryRow = new LinearLayout(this);
        telemetryRow.setOrientation(LinearLayout.HORIZONTAL);
        telemetryRow.setPadding(0, dpInt(13), 0, dpInt(2));
        telemetryRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        metricBridgeDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        tvMetricBridge = new TextView(this);
        telemetryRow.addView(createTelemetryCell("МОСТ ПИТАНИЯ", tvMetricBridge, metricBridgeDot));
        telemetryRow.addView(createVerticalHairline());

        TextView tvMetricIpc = new TextView(this);
        tvMetricIpc.setText("Прямой IPC");
        telemetryRow.addView(createTelemetryCell("РЕЖИМ ЯДРА", tvMetricIpc, null));
        telemetryRow.addView(createVerticalHairline());

        tvMetricSessions = new TextView(this);
        tvMetricSessions.setFontFeatureSettings("tnum");
        telemetryRow.addView(createTelemetryCell("ВЫЗОВОВ", tvMetricSessions, null));

        heroCard.addView(telemetryRow);
        page.addView(heroCard);

        // 2x2 Precision Command Grid (Strict Monochrome + Titanium)
        page.addView(createSectionCaption("БЫСТРЫЕ КОМАНДЫ"));

        int gap = dpInt(10);
        LinearLayout gridRow1 = new LinearLayout(this);
        gridRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams gr1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gr1Lp.setMargins(0, 0, 0, gap);
        gridRow1.setLayoutParams(gr1Lp);

        View cmdCts = createInstrumentTile(
                EliteUiComponents.ICON_SEARCH_LENS,
                "Circle to Search",
                "Поиск по экрану",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finish();
                        overridePendingTransition(0, 0);
                        startActivity(new Intent(InfoActivity.this, ScreenSearchActivity.class));
                    }
                }
        );
        LinearLayout.LayoutParams gl1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        gl1.setMargins(0, 0, gap / 2, 0);
        cmdCts.setLayoutParams(gl1);
        gridRow1.addView(cmdCts);

        View cmdLens = createInstrumentTile(
                EliteUiComponents.ICON_CAMERA_APERTURE,
                "Google Объектив",
                "Снимок в Lens",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (GeminiPowerService.instance == null) {
                            Toast.makeText(InfoActivity.this, "Сначала включите службу в разделе «Система»", Toast.LENGTH_LONG).show();
                            return;
                        }
                        GeminiPowerService.triggerLensScreenSearch(InfoActivity.this);
                    }
                }
        );
        LinearLayout.LayoutParams gr1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        gr1.setMargins(gap / 2, 0, 0, 0);
        cmdLens.setLayoutParams(gr1);
        gridRow1.addView(cmdLens);
        page.addView(gridRow1);

        LinearLayout gridRow2 = new LinearLayout(this);
        gridRow2.setOrientation(LinearLayout.HORIZONTAL);
        gridRow2.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        View cmdJovi = createInstrumentTile(
                EliteUiComponents.ICON_VOICE_WAVE,
                "Голос Jovi",
                "Фраза пробуждения",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Intent i = new Intent();
                            i.setComponent(new ComponentName("com.vivo.voicewakeup", "com.vivo.voicewakeup.activities.WakeupSettingsActivity"));
                            startActivity(i);
                        } catch (Throwable t) {
                            Toast.makeText(InfoActivity.this, "Модуль голосового пробуждения не найден", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
        );
        LinearLayout.LayoutParams gl2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        gl2.setMargins(0, 0, gap / 2, 0);
        cmdJovi.setLayoutParams(gl2);
        gridRow2.addView(cmdJovi);

        View cmdPower = createInstrumentTile(
                EliteUiComponents.ICON_POWER,
                "Меню питания",
                "Выключение / Рестарт",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!GeminiPowerService.showSystemPowerDialog()) {
                            Toast.makeText(InfoActivity.this, "Сначала включите службу в разделе «Система»", Toast.LENGTH_LONG).show();
                        }
                    }
                }
        );
        LinearLayout.LayoutParams gr2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        gr2.setMargins(gap / 2, 0, 0, 0);
        cmdPower.setLayoutParams(gr2);
        gridRow2.addView(cmdPower);
        page.addView(gridRow2);

        sv.addView(page);
        return sv;
    }

    /**
     * TAB 2: Hardware Gestures, Audio & Quick Settings Tiles
     */
    private View buildGesturesTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        page.addView(createSectionCaption("КЛАВИШИ И ГОЛОСОВОЙ ОТВЕТ"));

        LinearLayout sheetSwitches = createMachinedSheet();
        sheetSwitches.addView(createSwitchRow(
                EliteUiComponents.ICON_HAPTIC,
                "Тактильный отклик",
                "Короткий импульс вибромотора при вызове",
                GeminiPowerService.PREF_HAPTIC,
                true,
                true
        ));
        sheetSwitches.addView(createSwitchRow(
                EliteUiComponents.ICON_DOUBLE_PRESS,
                "Двойной клик питания",
                "Circle to Search вместо кошелька Vivo Wallet",
                GeminiPowerService.PREF_WALLET_CTS,
                true,
                true
        ));
        sheetSwitches.addView(createSwitchRow(
                EliteUiComponents.ICON_SPEAKER,
                "Озвучка ответов (Auto-TTS)",
                "Автоматическое чтение ответов Gemini вслух",
                GeminiPowerService.PREF_AUTO_TTS,
                true,
                true
        ));
        sheetSwitches.addView(createSwitchRow(
                EliteUiComponents.ICON_POWER,
                "Двойное удержание питания",
                "Штатное меню выключения при повторном зажатии",
                GeminiPowerService.PREF_DOUBLE_POWER_MENU,
                true,
                true
        ));
        sheetSwitches.addView(createSwitchRow(
                EliteUiComponents.ICON_VIEWFINDER,
                "Перехват Vivo VTouch",
                "Глобальный поиск вместо китайского распознавания",
                GeminiPowerService.PREF_VTOUCH_CTS,
                true,
                true
        ));
        sheetSwitches.addView(createSheetNavRow(
                EliteUiComponents.ICON_DOUBLE_PRESS,
                "Настройка двойного нажатия Vivo",
                "Системный параметр кнопки питания",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Intent i = new Intent();
                            i.setComponent(new ComponentName("com.vivo.wallet", "com.vivo.pay.swing.activity.ShortCutSettingActivity"));
                            startActivity(i);
                        } catch (Throwable t) {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        }
                    }
                }
        ));
        page.addView(sheetSwitches);

        page.addView(createSectionCaption("ПЛИТКИ БЫСТРЫХ НАСТРОЕК"));

        LinearLayout sheetTiles = createMachinedSheet();
        sheetTiles.addView(createTileAdderRow(
                "Оверлей Gemini",
                "Вызов голосового ассистента из шторки",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(GeminiTileService.class, "Gemini Оверлей");
                    }
                }
        ));
        sheetTiles.addView(createTileAdderRow(
                "Circle to Search",
                "Мгновенный поиск по содержимому экрана",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(CircleTileService.class, "Circle to Search");
                    }
                }
        ));
        page.addView(sheetTiles);

        sv.addView(page);
        return sv;
    }

    /**
     * TAB 3: System Privileges, Shizuku, OriginOS Lockscreen & Colophon
     */
    private View buildSystemTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        page.addView(createSectionCaption("ПРИВИЛЕГИИ И КОНТУР SHIZUKU"));

        LinearLayout shizukuSheet = createMachinedSheet();
        LinearLayout privHeader = new LinearLayout(this);
        privHeader.setOrientation(LinearLayout.HORIZONTAL);
        privHeader.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        secureDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        tvSecureState = new TextView(this);
        privHeader.addView(createTelemetryCell("СИСТЕМНАЯ ЗАПИСЬ", tvSecureState, secureDot));
        privHeader.addView(createVerticalHairline());

        shizukuDot = createLedDot(EliteUiComponents.COL_SECONDARY);
        tvShizukuState = new TextView(this);
        privHeader.addView(createTelemetryCell("СЕРВЕР SHIZUKU", tvShizukuState, shizukuDot));
        shizukuSheet.addView(privHeader);

        shizukuActionSlot = new LinearLayout(this);
        shizukuActionSlot.setOrientation(LinearLayout.VERTICAL);
        shizukuSheet.addView(shizukuActionSlot);
        page.addView(shizukuSheet);

        page.addView(createSectionCaption("ОПТИМИЗАЦИЯ ORIGINOS"));

        LinearLayout debloatSheet = createMachinedSheet();
        tvDebloatSub = new TextView(this);
        debloatSheet.addView(createDebloatNavRow());
        page.addView(debloatSheet);

        page.addView(createSectionCaption("ОБНОВЛЕНИЯ KAI STUDIO"));

        LinearLayout updateSheet = createMachinedSheet();
        tvUpdateTitle = new TextView(this);
        tvUpdateSub = new TextView(this);
        updateSheet.addView(createUpdateCheckRow());
        updateSheet.addView(createRowDivider(dpInt(62)));
        updateSheet.addView(createAutoUpdateToggleRow());
        page.addView(updateSheet);

        page.addView(createSectionCaption("РАЗРЕШЕНИЯ ORIGINOS 7"));

        LinearLayout permSheet = createMachinedSheet();
        permSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_LOCK_SHIELD,
                "Google на экране блокировки",
                "Разрешить показ голосового окна поверх пароля",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions("com.google.android.googlequicksearchbox");
                    }
                }
        ));
        permSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_LAYERS,
                "Фоновый режим Gemini by kaiser",
                "Автозапуск, окна из фона и экран блокировки",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions(getPackageName());
                    }
                }
        ));
        permSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_SLIDERS,
                "Специальные возможности",
                "Управление службой перехвата кнопки питания",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAccessibilitySettings();
                    }
                }
        ));
        permSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_TERMINAL_BOLT,
                "Снять ограничение настроек (⋮)",
                "Если тумблер неактивен при ручной установке APK",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Toast.makeText(
                                    InfoActivity.this,
                                    "Нажмите ⋮ в правом верхнем углу → «Разрешить ограниченные настройки»",
                                    Toast.LENGTH_LONG
                            ).show();
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Throwable ignored) {
                        }
                    }
                }
        ));
        page.addView(permSheet);

        page.addView(createSectionCaption("ПРИВЯЗКА КЛАВИШ VIVO"));

        LinearLayout specSheet = createMachinedSheet();
        specSheet.addView(createSpecKeyValRow("Удержание питания 0,5 с", "Jovi", true));
        specSheet.addView(createSpecKeyValRow("Двойной тап по крышке", "Gemini by kaiser", true));
        specSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_GEAR,
                "Открыть настройки системы",
                "Раздел «Ярлыки и специальные возможности»",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        } catch (Throwable ignored) {
                        }
                    }
                }
        ));
        page.addView(specSheet);

        // Engraved Minimalist Colophon
        LinearLayout colophon = new LinearLayout(this);
        colophon.setOrientation(LinearLayout.VERTICAL);
        colophon.setGravity(Gravity.CENTER_HORIZONTAL);
        colophon.setPadding(0, dpInt(10), 0, dpInt(8));

        TextView tvCol = new TextView(this);
        tvCol.setText("KAI STUDIO  ·  СБОРКА 3.4.0");
        tvCol.setTextSize(10.5f);
        tvCol.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvCol.setLetterSpacing(0.16f);
        tvCol.setTextColor(EliteUiComponents.COL_TERTIARY);
        tvCol.setGravity(Gravity.CENTER);
        colophon.addView(tvCol);

        LinearLayout linkBar = new LinearLayout(this);
        linkBar.setOrientation(LinearLayout.HORIZONTAL);
        linkBar.setGravity(Gravity.CENTER);
        linkBar.setPadding(0, dpInt(8), 0, 0);
        linkBar.addView(createMinimalLink("kaistudio.ru", "https://kaistudio.ru/projects#gemini-originos"));
        linkBar.addView(createDotSeparator());
        linkBar.addView(createMinimalLink("GitHub", "https://github.com/kaiser10669-svg/gemini-origin-os"));
        linkBar.addView(createDotSeparator());
        linkBar.addView(createMinimalLink("YouTube", "https://youtube.com/@KaiserReichDragon"));
        colophon.addView(linkBar);

        page.addView(colophon);
        sv.addView(page);
        return sv;
    }

    private ScrollView createCleanScrollView() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setFillViewport(true);
        sv.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        return sv;
    }

    private LinearLayout createStageColumn() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dpInt(18), dpInt(4), dpInt(18), dpInt(106));
        return col;
    }

    private TextView createSectionCaption(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(10.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setLetterSpacing(0.15f);
        tv.setTextColor(EliteUiComponents.COL_TERTIARY);
        tv.setPadding(dpInt(4), dpInt(6), dpInt(4), dpInt(8));
        return tv;
    }

    private LinearLayout createMachinedSheet() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 20f, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(14));
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout createTelemetryCell(String label, TextView tvVal, View optionalLed) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(9.5f);
        tvLbl.setLetterSpacing(0.12f);
        tvLbl.setTextColor(EliteUiComponents.COL_TERTIARY);
        tvLbl.setGravity(Gravity.CENTER);
        tvLbl.setSingleLine(true);
        cell.addView(tvLbl);

        LinearLayout valRow = new LinearLayout(this);
        valRow.setOrientation(LinearLayout.HORIZONTAL);
        valRow.setGravity(Gravity.CENTER);
        valRow.setPadding(0, dpInt(4), 0, 0);

        if (optionalLed != null) {
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dpInt(6), dpInt(6));
            dLp.setMargins(0, 0, dpInt(6), 0);
            optionalLed.setLayoutParams(dLp);
            valRow.addView(optionalLed);
        }

        tvVal.setTextSize(13f);
        tvVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVal.setTextColor(EliteUiComponents.COL_INK);
        tvVal.setSingleLine(true);
        valRow.addView(tvVal);

        cell.addView(valRow);
        return cell;
    }

    private View createVerticalHairline() {
        View v = new View(this);
        v.setBackgroundColor(EliteUiComponents.COL_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(1, dpInt(28));
        lp.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout createInstrumentTile(int iconType, String title, String sub, View.OnClickListener onClick) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        int p = dpInt(14);
        tile.setPadding(p, p, p, p);
        tile.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 18f, false));
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.965f);
        tile.setOnClickListener(onClick);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 34, false));

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(spacer);

        TextView arrow = new TextView(this);
        arrow.setText("↗");
        arrow.setTextSize(13f);
        arrow.setTextColor(0xFF7A818E);
        top.addView(arrow);
        tile.addView(top);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setPadding(0, dpInt(12), 0, dpInt(2));
        tvT.setSingleLine(true);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setSingleLine(true);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvS);

        return tile;
    }

    private LinearLayout createSwitchRow(int iconType, String title, String subtitle,
                                         final String prefKey, boolean defaultValue, boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subtitle);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);

        row.addView(col);

        boolean cur = GeminiPowerService.isPrefEnabled(this, prefKey, defaultValue);
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, cur);
        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(InfoActivity.this, prefKey, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
            }
        });
        row.addView(sw);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                GeminiPowerService.setPrefEnabled(InfoActivity.this, prefKey, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
            }
        });

        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createRowDivider(dpInt(62)));
        }
        return wrapper;
    }

    private LinearLayout createTileAdderRow(String title, String sub, boolean showDivider, View.OnClickListener onClick) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_TILE, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView pill = new TextView(this);
        pill.setText("Добавить");
        pill.setTextSize(11.5f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.setTextColor(EliteUiComponents.COL_GOLD);
        pill.setPadding(dpInt(12), dpInt(6), dpInt(12), dpInt(6));
        pill.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 999f, true));
        row.addView(pill);

        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createRowDivider(dpInt(62)));
        }
        return wrapper;
    }

    private LinearLayout createSheetNavRow(int iconType, String title, String sub,
                                           boolean showDivider, View.OnClickListener onClick) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20f);
        chevron.setTextColor(EliteUiComponents.COL_TERTIARY);
        row.addView(chevron);

        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createRowDivider(dpInt(62)));
        }
        return wrapper;
    }

    private LinearLayout createSpecKeyValRow(String key, String val, boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(12), dpInt(16), dpInt(12));

        TextView tvK = new TextView(this);
        tvK.setText(key);
        tvK.setTextSize(13f);
        tvK.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvK.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvK);

        TextView tvV = new TextView(this);
        tvV.setText(val);
        tvV.setTextSize(12.5f);
        tvV.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvV.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvV.setPadding(dpInt(10), dpInt(4), dpInt(10), dpInt(4));
        tvV.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 8f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x1AFFFFFF, 0x10FFFFFF, 0x08FFFFFF
        ));
        row.addView(tvV);

        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createRowDivider(dpInt(16)));
        }
        return wrapper;
    }

    private View createRowDivider(int leftMarginPx) {
        View d = new View(this);
        d.setBackgroundColor(EliteUiComponents.COL_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1
        );
        lp.setMargins(leftMarginPx, 0, 0, 0);
        d.setLayoutParams(lp);
        return d;
    }

    private TextView createMinimalLink(String label, final String url) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11.5f);
        tv.setTextColor(EliteUiComponents.COL_SECONDARY);
        tv.setPadding(dpInt(8), dpInt(4), dpInt(8), dpInt(4));
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Throwable ignored) {
                }
            }
        });
        return tv;
    }

    private TextView createDotSeparator() {
        TextView tv = new TextView(this);
        tv.setText("·");
        tv.setTextSize(11.5f);
        tv.setTextColor(EliteUiComponents.COL_TERTIARY);
        return tv;
    }

    private View createLedDot(int color) {
        View dot = new View(this);
        setLedColor(dot, color);
        return dot;
    }

    private void setLedColor(View dot, int color) {
        if (dot == null) {
            return;
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        dot.setBackground(gd);
    }

    @Override
    protected void onResume() {
        super.onResume();
        GeminiPowerService.statusListener = serviceStateCallback;
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        updateStatusIndicators();
        if (pendingInstallAfterPermission && AppUpdateManager.canInstallPackages(this)) {
            pendingInstallAfterPermission = false;
            AppUpdateManager.launchPackageInstaller(this);
        }
        if (stageContainer != null) {
            stageContainer.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                    }
                }
            }, 350L);
        }
    }

    @Override
    protected void onDestroy() {
        if (GeminiPowerService.statusListener == serviceStateCallback) {
            GeminiPowerService.statusListener = null;
        }
        super.onDestroy();
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
            Shizuku.removeRequestPermissionResultListener(requestPermissionResultListener);
        } catch (Throwable ignored) {
        }
    }

    private void updateStatusIndicators() {
        if (headerStatusText == null) {
            return;
        }
        boolean a11yActive = GeminiPowerService.instance != null;
        boolean shizukuInstalled = ShizukuHelper.isShizukuInstalled(this);
        boolean shizukuRunning = GeminiPowerService.isShizukuRunning(this);
        boolean shizukuPerm = ShizukuHelper.hasPermission();
        boolean hasWriteSecure = checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        int triggers = GeminiPowerService.getTriggerCount();

        // Top Bar Status Pill
        setLedColor(headerStatusDot, a11yActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        headerStatusText.setText(a11yActive ? "Активен" : "Ожидание");
        headerStatusText.setTextColor(a11yActive ? EliteUiComponents.COL_PLATINUM : EliteUiComponents.COL_GOLD);

        // Cockpit Dial & Readout
        if (triggerDial != null) {
            triggerDial.setServiceActive(a11yActive);
        }
        if (tvCockpitHeadline != null) {
            tvCockpitHeadline.setText(a11yActive ? "Голосовой мост готов" : "Служба перехвата выключена");
        }
        if (tvCockpitSubline != null) {
            tvCockpitSubline.setText(a11yActive
                    ? "Удержание питания 0,5 с  ·  Нажмите диск для проверки"
                    : "Откройте вкладку «Система» для включения перехвата");
        }

        // Cockpit Telemetry Bar
        setLedColor(metricBridgeDot, a11yActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED);
        if (tvMetricBridge != null) {
            tvMetricBridge.setText(a11yActive ? "Активен" : "Выключен");
        }
        if (tvMetricSessions != null) {
            tvMetricSessions.setText(String.format(Locale.US, "%02d", triggers));
        }

        // System Tab Privileges
        setLedColor(secureDot, hasWriteSecure ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        if (tvSecureState != null) {
            tvSecureState.setText(hasWriteSecure ? "Выдано" : "Ограничено");
        }

        if (tvShizukuState != null) {
            if (!shizukuInstalled) {
                setLedColor(shizukuDot, EliteUiComponents.COL_TERTIARY);
                tvShizukuState.setText("Не установлен");
            } else if (shizukuRunning) {
                setLedColor(shizukuDot, shizukuPerm ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
                tvShizukuState.setText(shizukuPerm ? "Активен" : "Ждёт доступ");
            } else {
                setLedColor(shizukuDot, EliteUiComponents.COL_TERTIARY);
                tvShizukuState.setText("Остановлен");
            }
        }

        if (shizukuActionSlot != null) {
            shizukuActionSlot.removeAllViews();
            shizukuActionSlot.addView(createRowDivider(0));
            if (shizukuRunning && shizukuPerm) {
                shizukuActionSlot.addView(createSheetNavRow(
                        EliteUiComponents.ICON_TERMINAL_BOLT,
                        "Авто-настройка в одно касание",
                        "Применить системные права, Doze и привязку кнопки без ПК",
                        false,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                handleShizukuAutoConfig();
                            }
                        }
                ));
            } else if (shizukuRunning) {
                shizukuActionSlot.addView(createSheetNavRow(
                        EliteUiComponents.ICON_TERMINAL_BOLT,
                        "Предоставить доступ Shizuku",
                        "Разрешить автоматическую конфигурацию системы",
                        false,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                            }
                        }
                ));
            } else {
                shizukuActionSlot.addView(createSheetNavRow(
                        EliteUiComponents.ICON_TERMINAL_BOLT,
                        shizukuInstalled ? "Открыть приложение Shizuku" : "Загрузить Shizuku (опционально)",
                        shizukuInstalled ? "Для автономной настройки по беспроводной отладке" : "Официальный пакет shizuku.rikka.app",
                        false,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openOrDownloadShizuku();
                            }
                        }
                ));
            }
        }

        if (tvDebloatSub != null) {
            final boolean shizukuReady = shizukuRunning && shizukuPerm;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final OriginOsDebloatEngine.AuditReport report = OriginOsDebloatEngine.scanSystem(InfoActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (tvDebloatSub == null || isFinishing() || isDestroyed()) {
                                return;
                            }
                            int activeDisableCount = report.level1Active.size()
                                    + report.getLevel2EligibleCount()
                                    + report.getLevel3Count();
                            if (activeDisableCount > 0) {
                                tvDebloatSub.setText(
                                        "Найдено к очистке: " + activeDisableCount
                                                + (report.bgMuteActive.isEmpty() ? "" : " · Фон: " + report.bgMuteActive.size())
                                                + (shizukuReady ? " · Готово" : " · Нужен Shizuku")
                                );
                            } else if (report.getTotalUndoAvailable() > 0) {
                                tvDebloatSub.setText("Отключено пакетов: " + report.getTotalUndoAvailable() + " · Доступен откат");
                            } else {
                                tvDebloatSub.setText("Система чиста · 75 служб ядра защищены");
                            }
                        }
                    });
                }
            }).start();
        }
    }

    private void configureEdgeToEdgeWindow() {
        try {
            Window w = getWindow();
            if (w == null) {
                return;
            }
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController ic = w.getInsetsController();
                if (ic != null) {
                    ic.setSystemBarsAppearance(
                            0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    );
                }
            } else {
                w.getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                );
            }
        } catch (Throwable ignored) {
        }
    }

    private void openOrDownloadShizuku() {
        try {
            if (ShizukuHelper.isShizukuInstalled(this)) {
                Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (i != null) {
                    startActivity(i);
                    return;
                }
            }
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app")));
        } catch (Throwable ignored) {
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable ignored) {
        }
    }

    private void handleShizukuAutoConfig() {
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setTitle("Авто-настройка Shizuku");
        pd.setMessage("Применение системных разрешений...");
        pd.setCancelable(false);
        pd.show();

        ShizukuHelper.runAutoConfigure(this, new ShizukuHelper.AutoConfigCallback() {
            @Override
            public void onProgress(final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        try {
                            if (pd.isShowing()) {
                                pd.setMessage(message);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }

            @Override
            public void onComplete(final boolean success, final String message) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        try {
                            if (pd.isShowing()) {
                                pd.dismiss();
                            }
                        } catch (Throwable ignored) {
                        }
                        updateStatusIndicators();

                        AlertDialog.Builder builder = new AlertDialog.Builder(InfoActivity.this);
                        builder.setTitle(success ? "Настройка завершена" : "Ошибка настройки");
                        builder.setMessage(success
                                ? "Системные права WRITE_SECURE_SETTINGS, защита от выгрузки Doze и перехват кнопки питания успешно активированы."
                                : message);
                        builder.setPositiveButton("Закрыть", null);
                        builder.show();
                    }
                });
            }
        });
    }

    private void requestAddTile(Class<?> tileServiceClass, final String tileLabel) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                StatusBarManager sbm = (StatusBarManager) getSystemService(Context.STATUS_BAR_SERVICE);
                if (sbm != null) {
                    ComponentName comp = new ComponentName(this, tileServiceClass);
                    sbm.requestAddTileService(
                            comp,
                            tileLabel,
                            Icon.createWithResource(this, R.drawable.ic_launcher),
                            getMainExecutor(),
                            new Consumer<Integer>() {
                                @Override
                                public void accept(Integer result) {
                                    if (result != null && result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                        Toast.makeText(InfoActivity.this, "Плитка добавлена в шторку", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            }
                    );
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Toast.makeText(this, "Откройте шторку → Редактировать → перетащите плитку «" + tileLabel + "»", Toast.LENGTH_LONG).show();
    }

    private void openOriginPermissions(String packageName) {
        try {
            Intent intent = new Intent("permission.intent.action.softPermissionDetail");
            intent.setPackage("com.vivo.permissionmanager");
            intent.putExtra("packagename", packageName);
            intent.putExtra("packageName", packageName);
            startActivity(intent);
            String message = getPackageName().equals(packageName)
                    ? "Включите Показ на экране блокировки, Окна из фона и Автозапуск"
                    : "Включите «Показ на экране блокировки»";
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.parse("package:" + packageName));
            startActivity(intent);
        }
    }

    private LinearLayout createDebloatNavRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDebloatSheetDialog();
            }
        });

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_CLEAN_SHIELD, 34, true));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Очистка китайского балласта");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        tvDebloatSub.setText("Аудит компонентов OriginOS...");
        tvDebloatSub.setTextSize(11.5f);
        tvDebloatSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvDebloatSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvDebloatSub);
        row.addView(col);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20f);
        chevron.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(chevron);
        return row;
    }

    private void openDebloatSheetDialog() {
        final OriginOsDebloatEngine.AuditReport report = OriginOsDebloatEngine.scanSystem(this);
        final boolean shizukuRunning = GeminiPowerService.isShizukuRunning(this);
        final boolean shizukuPerm = ShizukuHelper.hasPermission();
        final boolean shizukuReady = shizukuRunning && shizukuPerm;

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(16), dpInt(16), dpInt(16));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 22f,
                EliteUiComponents.COL_SURFACE_TOP, EliteUiComponents.COL_SURFACE_BOT,
                0x35D6B370, 0x16FFFFFF, 0x0AFFFFFF
        ));

        // Dialog Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_CLEAN_SHIELD, 38, true));

        LinearLayout hdrTxt = new LinearLayout(this);
        hdrTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hdrLp.setMargins(dpInt(12), 0, 0, 0);
        hdrTxt.setLayoutParams(hdrLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Очистка OriginOS");
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hdrTxt.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Anti-Brick профиль без Root  ·  Защита 75 служб");
        tvSub.setTextSize(11.5f);
        tvSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        hdrTxt.addView(tvSub);
        hdr.addView(hdrTxt);
        card.addView(hdr);

        View div1 = createRowDivider(0);
        LinearLayout.LayoutParams divLp1 = (LinearLayout.LayoutParams) div1.getLayoutParams();
        divLp1.setMargins(0, dpInt(14), 0, dpInt(10));
        card.addView(div1);

        // Toggle 1: Level 1 + Background Mute
        final boolean[] selLvl1 = new boolean[]{report.getLevel1TotalCount() > 0};
        final EliteUiComponents.PrecisionSwitchView sw1 = new EliteUiComponents.PrecisionSwitchView(this, selLvl1[0]);
        card.addView(createDebloatOptionRow(
                "Мусор и фоновые ленты (Ур. 1)",
                "Найдено " + report.level1Active.size() + " к откл. · " + report.bgMuteActive.size() + " в фоне (HiBoard, Quick Apps, виджеты)",
                sw1,
                selLvl1
        ));

        // Toggle 2: Replaceable built-in (with alternative summary)
        int l2Count = report.getLevel2EligibleCount();
        StringBuilder altDesc = new StringBuilder();
        if (report.altBrowserLabel != null && report.browserActive) {
            altDesc.append(report.altBrowserLabel);
        }
        if (report.altImeId != null && !report.chineseImesActive.isEmpty()) {
            if (altDesc.length() > 0) altDesc.append(" · ");
            altDesc.append(report.altImeLabel);
        }
        if (report.altStoreLabel != null && report.appStoreActive) {
            if (altDesc.length() > 0) altDesc.append(" · ");
            altDesc.append(report.altStoreLabel);
        }
        final boolean l2Available = l2Count > 0;
        final boolean[] selLvl2 = new boolean[]{l2Available};
        final EliteUiComponents.PrecisionSwitchView sw2 = new EliteUiComponents.PrecisionSwitchView(this, selLvl2[0]);
        sw2.setEnabled(l2Available);
        card.addView(createDebloatOptionRow(
                "Браузер Vivo, клавы и V-Appstore",
                l2Available ? ("Найдено " + l2Count + " · Замена: " + altDesc) : "Защищено или уже оптимизировано",
                sw2,
                l2Available ? selLvl2 : new boolean[]{false}
        ));

        // Toggle 3: Preloaded Chinese Media/Promo
        final boolean[] selLvl3 = new boolean[]{report.getLevel3Count() > 0};
        final EliteUiComponents.PrecisionSwitchView sw3 = new EliteUiComponents.PrecisionSwitchView(this, selLvl3[0]);
        card.addView(createDebloatOptionRow(
                "Китайские видео, читалки и промо",
                report.getLevel3Count() > 0
                        ? ("Найдено " + report.getLevel3Count() + " (Douyin, Kuaishou, Sohu, читалки)")
                        : "Не найдено или уже отключены",
                sw3,
                selLvl3
        ));

        // Status / Live Progress Box
        final TextView tvStatusBox = new TextView(this);
        tvStatusBox.setTextSize(11.5f);
        tvStatusBox.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvStatusBox.setPadding(dpInt(12), dpInt(10), dpInt(12), dpInt(10));
        tvStatusBox.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x1AFFFFFF, 0x0CFFFFFF, 0x06FFFFFF
        ));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        stLp.setMargins(0, dpInt(10), 0, dpInt(14));
        tvStatusBox.setLayoutParams(stLp);
        if (!shizukuRunning) {
            tvStatusBox.setText("Для выполнения очистки запустите сервер Shizuku. Уже отключено в системе: " + report.alreadyDisabledCount);
        } else if (!shizukuPerm) {
            tvStatusBox.setText("Сервер Shizuku работает — предоставьте приложению доступ для очистки.");
        } else {
            tvStatusBox.setText("Используется безопасный pm disable-user (без удаления ядра и запроса пароля Vivo). Полный откат всегда доступен.");
        }
        card.addView(tvStatusBox);

        // Action Bar
        LinearLayout btnBar = new LinearLayout(this);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        final TextView btnClose = createDialogPillButton("Закрыть", false);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnClose);

        final int undoTotal = report.getTotalUndoAvailable();
        final TextView btnRestore = createDialogPillButton("Откат (" + undoTotal + ")", false);
        if (undoTotal <= 0 || !shizukuReady) {
            btnRestore.setVisibility(View.GONE);
        } else {
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rLp.setMargins(dpInt(8), 0, 0, 0);
            btnRestore.setLayoutParams(rLp);
        }
        btnBar.addView(btnRestore);

        String primaryLabel;
        if (!shizukuRunning) {
            primaryLabel = ShizukuHelper.isShizukuInstalled(this) ? "Открыть Shizuku" : "Скачать Shizuku";
        } else if (!shizukuPerm) {
            primaryLabel = "Дать доступ";
        } else {
            primaryLabel = "Очистить";
        }

        final TextView btnPrimary = createDialogPillButton(primaryLabel, true);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pLp.setMargins(dpInt(8), 0, 0, 0);
        btnPrimary.setLayoutParams(pLp);
        btnBar.addView(btnPrimary);

        btnRestore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnPrimary.setEnabled(false);
                btnRestore.setEnabled(false);
                btnClose.setEnabled(false);
                OriginOsDebloatEngine.runRestore(InfoActivity.this, new OriginOsDebloatEngine.DebloatCallback() {
                    @Override
                    public void onProgress(String statusText) {
                        tvStatusBox.setText(statusText);
                    }

                    @Override
                    public void onComplete(boolean success, String summaryMessage) {
                        tvStatusBox.setText(summaryMessage);
                        btnRestore.setVisibility(View.GONE);
                        btnPrimary.setEnabled(true);
                        btnClose.setEnabled(true);
                        updateStatusIndicators();
                    }
                });
            }
        });

        btnPrimary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!shizukuRunning) {
                    dialog.dismiss();
                    openOrDownloadShizuku();
                    return;
                }
                if (!shizukuPerm) {
                    dialog.dismiss();
                    ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                    return;
                }
                if (!selLvl1[0] && !selLvl2[0] && !selLvl3[0]) {
                    Toast.makeText(InfoActivity.this, "Выберите хотя бы один уровень очистки", Toast.LENGTH_SHORT).show();
                    return;
                }
                btnPrimary.setEnabled(false);
                btnRestore.setEnabled(false);
                btnClose.setEnabled(false);
                dialog.setCancelable(false);

                OriginOsDebloatEngine.runDebloat(
                        InfoActivity.this, selLvl1[0], selLvl2[0], selLvl3[0],
                        new OriginOsDebloatEngine.DebloatCallback() {
                            @Override
                            public void onProgress(String statusText) {
                                tvStatusBox.setText(statusText);
                            }

                            @Override
                            public void onComplete(boolean success, String summaryMessage) {
                                dialog.setCancelable(true);
                                tvStatusBox.setText(summaryMessage);
                                btnPrimary.setVisibility(View.GONE);
                                OriginOsDebloatEngine.AuditReport after = OriginOsDebloatEngine.scanSystem(InfoActivity.this);
                                if (after.getTotalUndoAvailable() > 0) {
                                    btnRestore.setText("Откат (" + after.getTotalUndoAvailable() + ")");
                                    btnRestore.setVisibility(View.VISIBLE);
                                    btnRestore.setEnabled(true);
                                }
                                btnClose.setText("Готово");
                                btnClose.setEnabled(true);
                                updateStatusIndicators();
                            }
                        }
                );
            }
        });

        card.addView(btnBar);
        outer.addView(card);
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.show();
    }

    private LinearLayout createDebloatOptionRow(String title, String subtitle,
                                                final EliteUiComponents.PrecisionSwitchView sw,
                                                final boolean[] flagHolder) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dpInt(8), 0, dpInt(8));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(0, 0, dpInt(12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subtitle);
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                flagHolder[0] = checked;
                GeminiPowerService.performHaptic(InfoActivity.this);
            }
        });
        row.addView(sw);
        if (sw.isEnabled()) {
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean next = !sw.isChecked();
                    sw.setChecked(next, true);
                    flagHolder[0] = next;
                    GeminiPowerService.performHaptic(InfoActivity.this);
                }
            });
        }
        return row;
    }

    private TextView createDialogPillButton(String label, boolean goldAccent) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(12.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setPadding(dpInt(14), dpInt(8), dpInt(14), dpInt(8));
        if (goldAccent) {
            btn.setTextColor(0xFF0A0B0E);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setCornerRadius(999f);
            gd.setColor(EliteUiComponents.COL_GOLD);
            btn.setBackground(gd);
        } else {
            btn.setTextColor(EliteUiComponents.COL_PLATINUM);
            btn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 999f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x22FFFFFF, 0x10FFFFFF, 0x06FFFFFF
            ));
        }
        btn.setClickable(true);
        return btn;
    }

    private LinearLayout createUpdateCheckRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                    openUpdateDialog(latestUpdateInfo);
                } else {
                    checkUpdatesAndApplyUi(true);
                }
            }
        });

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        tvUpdateTitle.setText("Проверить обновления");
        tvUpdateTitle.setTextSize(14f);
        tvUpdateTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvUpdateTitle.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvUpdateTitle);

        tvUpdateSub.setText("Сборка " + AppUpdateManager.getShortCurrentVersion(this) + " · Сервер kaistudio.ru");
        tvUpdateSub.setTextSize(11.5f);
        tvUpdateSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvUpdateSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvUpdateSub);
        row.addView(col);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20f);
        chevron.setTextColor(EliteUiComponents.COL_TERTIARY);
        row.addView(chevron);
        return row;
    }

    private LinearLayout createAutoUpdateToggleRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_SLIDERS, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Автопроверка обновлений");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Анонимная проверка версии на kaistudio.ru");
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        boolean enabled = AppUpdateManager.isAutoCheckEnabled(this);
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, enabled);
        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                AppUpdateManager.setAutoCheckEnabled(InfoActivity.this, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (checked) {
                    checkUpdatesAndApplyUi(false);
                }
            }
        });
        row.addView(sw);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                AppUpdateManager.setAutoCheckEnabled(InfoActivity.this, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (next) {
                    checkUpdatesAndApplyUi(false);
                }
            }
        });
        return row;
    }

    private void checkUpdatesAndApplyUi(final boolean forceManual) {
        if (forceManual && tvUpdateSub != null) {
            tvUpdateSub.setText("Связь с kaistudio.ru...");
        }
        AppUpdateManager.checkForUpdates(this, forceManual, new AppUpdateManager.CheckCallback() {
            @Override
            public void onResult(boolean ok, AppUpdateManager.UpdateInfo info, String errorMessage) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (!ok) {
                    if (forceManual) {
                        if (tvUpdateSub != null) {
                            tvUpdateSub.setText(errorMessage != null ? errorMessage : "Не удалось проверить обновления");
                        }
                        Toast.makeText(InfoActivity.this,
                                errorMessage != null ? errorMessage : "Не удалось проверить обновления",
                                Toast.LENGTH_SHORT).show();
                    }
                    return;
                }
                latestUpdateInfo = info;
                applyUpdateUi(info, forceManual);
            }
        });
    }

    private void applyUpdateUi(AppUpdateManager.UpdateInfo info, boolean openDialogIfAvailable) {
        String curVer = AppUpdateManager.getShortCurrentVersion(this);
        if (info != null && info.updateAvailable) {
            String verLabel = TextUtils.isEmpty(info.shortVersion) ? info.remoteVersionName : info.shortVersion;
            if (cockpitUpdateBanner != null) {
                cockpitUpdateBanner.setVisibility(View.VISIBLE);
            }
            if (tvCockpitUpdateText != null) {
                tvCockpitUpdateText.setText("Доступно обновление v" + verLabel);
            }
            if (tvUpdateTitle != null) {
                tvUpdateTitle.setText("Доступна версия v" + verLabel);
                tvUpdateTitle.setTextColor(EliteUiComponents.COL_GOLD);
            }
            if (tvUpdateSub != null) {
                long kb = Math.max(1L, info.apkSizeBytes / 1024L);
                tvUpdateSub.setText("Текущая " + curVer + " → Новая " + verLabel + " (" + kb + " КБ) · Установить");
            }
            if (openDialogIfAvailable) {
                openUpdateDialog(info);
            }
        } else {
            if (cockpitUpdateBanner != null) {
                cockpitUpdateBanner.setVisibility(View.GONE);
            }
            if (tvUpdateTitle != null) {
                tvUpdateTitle.setText("Проверить обновления");
                tvUpdateTitle.setTextColor(EliteUiComponents.COL_INK);
            }
            if (tvUpdateSub != null) {
                tvUpdateSub.setText("Установлена актуальная сборка " + curVer + " · kaistudio.ru");
            }
            if (openDialogIfAvailable) {
                Toast.makeText(this, "Установлена актуальная версия " + curVer, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openUpdateDialog(final AppUpdateManager.UpdateInfo info) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(16), dpInt(16), dpInt(16));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 22f,
                EliteUiComponents.COL_SURFACE_TOP, EliteUiComponents.COL_SURFACE_BOT,
                0x40D6B370, 0x16FFFFFF, 0x0AFFFFFF
        ));

        // Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 38, true));

        LinearLayout hdrTxt = new LinearLayout(this);
        hdrTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hdrLp.setMargins(dpInt(12), 0, 0, 0);
        hdrTxt.setLayoutParams(hdrLp);

        String verLabel = TextUtils.isEmpty(info.shortVersion) ? info.remoteVersionName : info.shortVersion;
        TextView tvTitle = new TextView(this);
        tvTitle.setText("Обновление v" + verLabel);
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hdrTxt.addView(tvTitle);

        long kb = Math.max(1L, info.apkSizeBytes / 1024L);
        TextView tvMeta = new TextView(this);
        tvMeta.setText(kb + " КБ  ·  SHA-256  ·  kaistudio.ru");
        tvMeta.setTextSize(11.5f);
        tvMeta.setTextColor(EliteUiComponents.COL_SECONDARY);
        hdrTxt.addView(tvMeta);
        hdr.addView(hdrTxt);
        card.addView(hdr);

        View div = createRowDivider(0);
        LinearLayout.LayoutParams divLp = (LinearLayout.LayoutParams) div.getLayoutParams();
        divLp.setMargins(0, dpInt(14), 0, dpInt(12));
        card.addView(div);

        // Changelog Box
        TextView tvNotes = new TextView(this);
        tvNotes.setText(TextUtils.isEmpty(info.changelog)
                ? "• Улучшения стабильности и совместимости с OriginOS"
                : info.changelog);
        tvNotes.setTextSize(12.5f);
        tvNotes.setLineSpacing(dpInt(3), 1f);
        tvNotes.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvNotes.setPadding(dpInt(12), dpInt(11), dpInt(12), dpInt(11));
        tvNotes.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x1AFFFFFF, 0x0CFFFFFF, 0x06FFFFFF
        ));
        card.addView(tvNotes);

        // Progress Bar + Status (initially hidden until download starts)
        final LinearLayout progWrap = new LinearLayout(this);
        progWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pwLp.setMargins(0, dpInt(12), 0, 0);
        progWrap.setLayoutParams(pwLp);
        progWrap.setVisibility(View.GONE);

        final TextView tvProg = new TextView(this);
        tvProg.setTextSize(11.5f);
        tvProg.setTextColor(EliteUiComponents.COL_GOLD);
        progWrap.addView(tvProg);

        FrameLayout track = new FrameLayout(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(999f);
        trackBg.setColor(0xFF1A1D24);
        track.setBackground(trackBg);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(5)
        );
        trLp.setMargins(0, dpInt(6), 0, 0);
        track.setLayoutParams(trLp);

        final View fill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(999f);
        fillBg.setColor(EliteUiComponents.COL_GOLD);
        fill.setBackground(fillBg);
        fill.setLayoutParams(new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        track.addView(fill);
        progWrap.addView(track);
        card.addView(progWrap);

        // Action Bar
        LinearLayout btnBar = new LinearLayout(this);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bbLp.setMargins(0, dpInt(16), 0, 0);
        btnBar.setLayoutParams(bbLp);

        final TextView btnLater = createDialogPillButton("Позже", false);
        btnLater.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        btnBar.addView(btnLater);

        final TextView btnUpdate = createDialogPillButton("Обновить", true);
        LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        upLp.setMargins(dpInt(8), 0, 0, 0);
        btnUpdate.setLayoutParams(upLp);
        btnBar.addView(btnUpdate);

        btnUpdate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnUpdate.setEnabled(false);
                btnLater.setEnabled(false);
                dialog.setCancelable(false);
                progWrap.setVisibility(View.VISIBLE);
                tvProg.setTextColor(EliteUiComponents.COL_GOLD);
                tvProg.setText("Подготовка загрузки...");

                AppUpdateManager.downloadAndVerifyApk(InfoActivity.this, info, new AppUpdateManager.DownloadCallback() {
                    @Override
                    public void onProgress(int percent, long downloadedBytes, long totalBytes, String statusText) {
                        if (isFinishing() || isDestroyed()) return;
                        tvProg.setText(statusText);
                        int trackW = track.getWidth();
                        if (trackW > 0) {
                            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) fill.getLayoutParams();
                            flp.width = Math.max(dpInt(6), (trackW * percent) / 100);
                            fill.setLayoutParams(flp);
                        }
                    }

                    @Override
                    public void onComplete(boolean ok, String errorMessage) {
                        if (isFinishing() || isDestroyed()) return;
                        dialog.setCancelable(true);
                        if (!ok) {
                            tvProg.setTextColor(EliteUiComponents.COL_LED_RED);
                            tvProg.setText(errorMessage != null ? errorMessage : "Не удалось загрузить обновление");
                            btnUpdate.setText("Повторить");
                            btnUpdate.setEnabled(true);
                            btnLater.setEnabled(true);
                            return;
                        }
                        if (!AppUpdateManager.canInstallPackages(InfoActivity.this)) {
                            pendingInstallAfterPermission = true;
                            tvProg.setText("Разрешите установку обновлений для Gemini by kaiser и вернитесь назад");
                            Toast.makeText(InfoActivity.this,
                                    "Включите «Установка неизвестных приложений» и нажмите Назад",
                                    Toast.LENGTH_LONG).show();
                            AppUpdateManager.openUnknownSourcesSettings(InfoActivity.this);
                            btnUpdate.setText("Установить");
                            btnUpdate.setEnabled(true);
                            btnLater.setEnabled(true);
                            return;
                        }
                        dialog.dismiss();
                        if (!AppUpdateManager.launchPackageInstaller(InfoActivity.this)) {
                            Toast.makeText(InfoActivity.this, "Не удалось открыть системный установщик", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });

        card.addView(btnBar);
        outer.addView(card);
        dialog.setContentView(outer);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.show();
    }

    private int dpInt(int v) {
        return (int) (v * dp + 0.5f);
    }
}
