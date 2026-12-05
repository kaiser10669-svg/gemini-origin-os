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

    // Cinematic Video Backdrop & Header Controls
    private CinematicVideoBgView videoBgView;
    private EliteUiComponents.MonochromeIconWell btnVideoToggle;

    // Header & Stage Views
    private static final String EXTRA_INITIAL_TAB = "extra_initial_tab";
    public static final String EXTRA_OPEN_UPDATE_DIALOG = "extra_open_update_dialog";
    private static final int REQ_LOCATION_AGPS = 4091;
    private static final int REQ_POST_NOTIFICATIONS = 4092;
    private boolean openUpdateDialogOnResult = false;
    private LinearLayout topBar;
    private FrameLayout stageContainer;
    private View tabCockpitView;
    private View tabGesturesView;
    private View tabLabView;
    private View tabSystemView;
    private EliteUiComponents.SegmentedDockView bottomDock;

    // Master 1-Click Switch UI (Top of Cockpit, synced with MasterToggleTileService)
    private View masterStatusDot;
    private TextView tvMasterTitle;
    private TextView tvMasterSub;
    private EliteUiComponents.PrecisionSwitchView masterSwitch;

    // Lab Mini-Dashboard Live Telemetry & Blacklist Subtitle
    private TextView tvLabBatVal;
    private TextView tvLabRamVal;
    private TextView tvLabHzVal;
    private TextView tvBlacklistSub;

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
    private TextView tvCockpitGuideTitle;
    private TextView tvCockpitGuideSub;
    private TextView tvSystemGuideSub;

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

        int savedGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        EliteUiComponents.applyGlassPreset(savedGlass);

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(EliteUiComponents.COL_BG);

        // 0. Cinematic Space Video Backdrop (hardware decoded, 3D gyro parallax, 2 bespoke themes)
        videoBgView = new CinematicVideoBgView(this);
        int bgTheme = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_BG_THEME, CinematicVideoBgView.THEME_SILK);
        videoBgView.setBackgroundTheme(bgTheme);
        boolean gyroOn = GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_GYRO_PARALLAX, true);
        videoBgView.setGyroParallaxEnabled(gyroOn);
        boolean masterOnInit = GeminiPowerService.isMasterEnabled(this);
        boolean liveBgEnabled = masterOnInit && GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_LIVE_VIDEO_BG, true);
        videoBgView.setLiveVideoEnabled(liveBgEnabled);
        shell.addView(videoBgView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        shell.addView(mainColumn, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // 1. Fixed Architectural Top Header Bar
        topBar = buildTopHeaderBar();
        mainColumn.addView(topBar);

        // 2. Central Viewport Stage (4 clean screens: Cockpit / Gestures / Pro Lab / System)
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
        tabLabView = buildLabTab();
        tabSystemView = buildSystemTab();

        tabGesturesView.setVisibility(View.GONE);
        tabLabView.setVisibility(View.GONE);
        tabSystemView.setVisibility(View.GONE);

        stageContainer.addView(tabCockpitView);
        stageContainer.addView(tabGesturesView);
        stageContainer.addView(tabLabView);
        stageContainer.addView(tabSystemView);

        // 3. Bottom Scrim + Floating Smoked-Glass 4-Segment Dock
        View bottomScrim = new View(this);
        bottomScrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xCC040508, 0x58040508, 0x00040508}
        ));
        bottomScrim.setClickable(false);
        final FrameLayout.LayoutParams bScrimLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(108),
                Gravity.BOTTOM
        );
        shell.addView(bottomScrim, bScrimLp);

        bottomDock = new EliteUiComponents.SegmentedDockView(this);
        final FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(58),
                Gravity.BOTTOM
        );
        dockLp.setMargins(dpInt(14), 0, dpInt(14), dpInt(20));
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
                    topBar.setPadding(dpInt(16), topInset + dpInt(12), dpInt(16), dpInt(12));
                    dockLp.setMargins(dpInt(14), 0, dpInt(14), botInset + dpInt(14));
                    bottomDock.setLayoutParams(dockLp);
                    bScrimLp.height = botInset + dpInt(96);
                    return insets;
                }
            });
        }

        setContentView(shell);

        int initialTab = getIntent() != null ? getIntent().getIntExtra(EXTRA_INITIAL_TAB, 0) : 0;
        if (initialTab > 0 && initialTab <= 3) {
            bottomDock.selectTab(initialTab, false);
            switchStageTab(initialTab);
        }

        updateStatusIndicators();
        refreshLabMiniDashboard();
        UpdateNotificationHelper.ensureChannel(this);
        UpdateNotificationHelper.schedulePeriodicAlarm(this);
        if (Build.VERSION.SDK_INT >= 33 && !UpdateNotificationHelper.hasNotificationPermission(this)) {
            try {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
            } catch (Throwable ignored) {
            }
        }
        openUpdateDialogOnResult = getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false);
        checkUpdatesAndApplyUi(openUpdateDialogOnResult);

        // First-launch KAI Studio welcome OR "What's New in v3.8.0" card (with credit to tester Hongmi)
        if (GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WELCOME_SHOWN_CODE, 0) < 19) {
            shell.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        showKaiStudioWelcomeDialog(false);
                    }
                }
            }, 260L);
        } else if (GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, 0) < 25) {
            shell.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        showWhatsNewDialog();
                    }
                }
            }, 300L);
        }
    }

    private void switchStageTab(int nextIndex) {
        if (nextIndex == currentTab) {
            return;
        }
        int dir = nextIndex > currentTab ? 1 : -1;
        currentTab = nextIndex;

        View[] views = new View[]{tabCockpitView, tabGesturesView, tabLabView, tabSystemView};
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
        if (nextIndex == 2) {
            refreshLabMiniDashboard();
        }
    }

    private LinearLayout buildTopHeaderBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(16), dpInt(42), dpInt(16), dpInt(12));
        GradientDrawable headerFade = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xC804060C, 0x7004060C, 0x0004060C}
        );
        bar.setBackground(headerFade);

        bar.addView(new EliteUiComponents.KaiMonogramView(this, 24));

        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.HORIZONTAL);
        brandCol.setGravity(Gravity.CENTER_VERTICAL);
        brandCol.setPadding(dpInt(8), 0, dpInt(6), 0);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBrand = new TextView(this);
        tvBrand.setText("GEMINI");
        tvBrand.setTextSize(14.5f);
        tvBrand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvBrand.setLetterSpacing(0.10f);
        tvBrand.setTextColor(EliteUiComponents.COL_INK);
        tvBrand.setShadowLayer(4f, 0f, 1.5f, 0xCC000000);
        tvBrand.setSingleLine(true);
        brandCol.addView(tvBrand);

        TextView tvSeries = new TextView(this);
        tvSeries.setText("ORIGIN");
        tvSeries.setTextSize(14.5f);
        tvSeries.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tvSeries.setLetterSpacing(0.10f);
        tvSeries.setTextColor(EliteUiComponents.COL_GOLD);
        tvSeries.setShadowLayer(4f, 0f, 1.5f, 0xAA000000);
        tvSeries.setPadding(dpInt(5), 0, 0, 0);
        tvSeries.setSingleLine(true);
        brandCol.addView(tvSeries);

        bar.addView(brandCol);

        // Live Video Background Play/Pause Toggle Button
        boolean liveBg = GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_LIVE_VIDEO_BG, true);
        btnVideoToggle = new EliteUiComponents.MonochromeIconWell(
                this,
                liveBg ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                32,
                liveBg
        );
        btnVideoToggle.setContentDescription("Живой фон");
        btnVideoToggle.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnVideoToggle, 0.92f);
        LinearLayout.LayoutParams vidLp = new LinearLayout.LayoutParams(dpInt(32), dpInt(32));
        vidLp.setMargins(0, 0, dpInt(7), 0);
        btnVideoToggle.setLayoutParams(vidLp);
        btnVideoToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !GeminiPowerService.isPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_LIVE_VIDEO_BG, true);
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_LIVE_VIDEO_BG, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setLiveVideoEnabled(next);
                }
                btnVideoToggle.setIconState(
                        next ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                        next
                );
                Toast.makeText(
                        InfoActivity.this,
                        next ? "Живой 3D-фон включён (удерживайте для смены стиля)" : "Живой 3D-фон остановлен",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });
        btnVideoToggle.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                int cur = GeminiPowerService.getPrefInt(InfoActivity.this, GeminiPowerService.PREF_BG_THEME, CinematicVideoBgView.THEME_SILK);
                int next = (cur == CinematicVideoBgView.THEME_SILK)
                        ? CinematicVideoBgView.THEME_ASTROLABE
                        : CinematicVideoBgView.THEME_SILK;
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_BG_THEME, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setBackgroundTheme(next);
                }
                Toast.makeText(
                        InfoActivity.this,
                        next == CinematicVideoBgView.THEME_ASTROLABE
                                ? "Стиль фона: Аврора Gemini"
                                : "Стиль фона: Гаргантюа IMAX",
                        Toast.LENGTH_SHORT
                ).show();
                return true;
            }
        });
        bar.addView(btnVideoToggle);

        // KAI Studio Presentation ("О студии") Button
        EliteUiComponents.MonochromeIconWell btnStudioInfo = new EliteUiComponents.MonochromeIconWell(
                this,
                EliteUiComponents.ICON_INFO_STUDIO,
                32,
                false
        );
        btnStudioInfo.setContentDescription("О студии KAI Studio");
        btnStudioInfo.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnStudioInfo, 0.92f);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(dpInt(32), dpInt(32));
        infoLp.setMargins(0, 0, dpInt(7), 0);
        btnStudioInfo.setLayoutParams(infoLp);
        btnStudioInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                showKaiStudioWelcomeDialog(true);
            }
        });
        bar.addView(btnStudioInfo);

        // Minimalist Machined Status Pill
        LinearLayout statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dpInt(10), dpInt(6), dpInt(11), dpInt(6));
        statusPill.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 999f, false));
        statusPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusPill, 0.96f);
        statusPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (GeminiPowerService.instance == null) {
                    openAccessibilitySettings();
                } else {
                    bottomDock.selectTab(3, true);
                    switchStageTab(3);
                }
            }
        });

        headerStatusDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dpInt(6), dpInt(6));
        dotLp.setMargins(0, 0, dpInt(6), 0);
        headerStatusDot.setLayoutParams(dotLp);
        statusPill.addView(headerStatusDot);

        headerStatusText = new TextView(this);
        headerStatusText.setTextSize(11f);
        headerStatusText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headerStatusText.setLetterSpacing(0.03f);
        headerStatusText.setTextColor(EliteUiComponents.COL_PLATINUM);
        headerStatusText.setSingleLine(true);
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

        // 1-Click Master Switch Card (Pauses/resumes all interceptions, overlays, sensors & live video)
        LinearLayout masterCard = new LinearLayout(this);
        masterCard.setOrientation(LinearLayout.HORIZONTAL);
        masterCard.setGravity(Gravity.CENTER_VERTICAL);
        masterCard.setPadding(dpInt(14), dpInt(13), dpInt(14), dpInt(13));
        masterCard.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 20f, true));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        mcLp.setMargins(0, dpInt(2), 0, dpInt(10));
        masterCard.setLayoutParams(mcLp);

        masterStatusDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams mdLp = new LinearLayout.LayoutParams(dpInt(9), dpInt(9));
        mdLp.setMargins(0, 0, dpInt(11), 0);
        masterStatusDot.setLayoutParams(mdLp);
        masterCard.addView(masterStatusDot);

        LinearLayout mCol = new LinearLayout(this);
        mCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mColLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mColLp.setMargins(0, 0, dpInt(8), 0);
        mCol.setLayoutParams(mColLp);

        tvMasterTitle = new TextView(this);
        tvMasterTitle.setText("Приложение активно");
        tvMasterTitle.setTextSize(14f);
        tvMasterTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvMasterTitle.setTextColor(EliteUiComponents.COL_INK);
        tvMasterTitle.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        mCol.addView(tvMasterTitle);

        tvMasterSub = new TextView(this);
        tvMasterSub.setText("Вкл / Пауза всего в 1 клик (для оффлайн-ИИ и камеры)");
        tvMasterSub.setTextSize(11f);
        tvMasterSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvMasterSub.setPadding(0, dpInt(2), 0, 0);
        mCol.addView(tvMasterSub);
        masterCard.addView(mCol);

        TextView btnTilePin = new TextView(this);
        btnTilePin.setText("Плитка");
        btnTilePin.setTextSize(10.5f);
        btnTilePin.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnTilePin.setTextColor(EliteUiComponents.COL_GOLD);
        btnTilePin.setPadding(dpInt(9), dpInt(5), dpInt(9), dpInt(5));
        btnTilePin.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x52F3D48E, 0x1EFFFFFF, 0x08FFFFFF
        ));
        LinearLayout.LayoutParams tpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tpLp.setMargins(0, 0, dpInt(8), 0);
        btnTilePin.setLayoutParams(tpLp);
        btnTilePin.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnTilePin, 0.94f);
        btnTilePin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                requestAddTile(MasterToggleTileService.class, "Gemini · Пауза");
            }
        });
        masterCard.addView(btnTilePin);

        masterSwitch = new EliteUiComponents.PrecisionSwitchView(this, GeminiPowerService.isMasterEnabled(this));
        masterSwitch.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                applyMasterSwitchFromUi(checked);
            }
        });
        masterCard.addView(masterSwitch);
        masterCard.setClickable(true);
        masterCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !masterSwitch.isChecked();
                masterSwitch.setChecked(next, true);
                applyMasterSwitchFromUi(next);
            }
        });
        page.addView(masterCard);

        // Focal Instrument Card (Ultra-Clear Floating Crystal Showcase over Live 3D Backdrop)
        LinearLayout heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setGravity(Gravity.CENTER_HORIZONTAL);
        heroCard.setPadding(dpInt(18), dpInt(20), dpInt(18), dpInt(16));
        heroCard.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_HERO_TOP, EliteUiComponents.COL_HERO_BOT,
                0x9EF5D892, 0x3EE5C47E, 0x16FFFFFF
        ));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        heroLp.setMargins(0, dpInt(4), 0, dpInt(12));
        heroCard.setLayoutParams(heroLp);

        TextView microTag = new TextView(this);
        microTag.setText("ГОЛОСОВОЙ ПРИВОД  ·  ORIGIN");
        microTag.setTextSize(10f);
        microTag.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        microTag.setLetterSpacing(0.18f);
        microTag.setTextColor(EliteUiComponents.COL_GOLD);
        microTag.setShadowLayer(4f, 0f, 1.5f, 0xDD000000);
        microTag.setGravity(Gravity.CENTER);
        heroCard.addView(microTag);

        triggerDial = new EliteUiComponents.TactileTriggerDialView(this);
        LinearLayout.LayoutParams dialLp = new LinearLayout.LayoutParams(dpInt(212), dpInt(206));
        dialLp.setMargins(0, dpInt(4), 0, dpInt(2));
        triggerDial.setLayoutParams(dialLp);
        triggerDial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (videoBgView != null) {
                    videoBgView.triggerShockwave(0.5f, 0.34f);
                }
                TriggerActivity.launchGeminiOverlay(InfoActivity.this);
            }
        });
        heroCard.addView(triggerDial);

        tvCockpitHeadline = new TextView(this);
        tvCockpitHeadline.setTextSize(17.5f);
        tvCockpitHeadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvCockpitHeadline.setTextColor(EliteUiComponents.COL_INK);
        tvCockpitHeadline.setShadowLayer(5f, 0f, 1.5f, 0xEE000000);
        tvCockpitHeadline.setGravity(Gravity.CENTER);
        heroCard.addView(tvCockpitHeadline);

        tvCockpitSubline = new TextView(this);
        tvCockpitSubline.setTextSize(12.5f);
        tvCockpitSubline.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvCockpitSubline.setShadowLayer(3.5f, 0f, 1f, 0xCC000000);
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

        // Built-in Interactive Setup Guide & PC Script entry card
        LinearLayout guideCard = new LinearLayout(this);
        guideCard.setOrientation(LinearLayout.HORIZONTAL);
        guideCard.setGravity(Gravity.CENTER_VERTICAL);
        guideCard.setPadding(dpInt(14), dpInt(13), dpInt(14), dpInt(13));
        guideCard.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 18f, true));
        LinearLayout.LayoutParams gcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gcLp.setMargins(0, dpInt(12), 0, 0);
        guideCard.setLayoutParams(gcLp);
        guideCard.setClickable(true);
        EliteUiComponents.attachPressPhysics(guideCard, 0.97f);
        guideCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                openSetupGuide(SetupGuideDialog.TAB_STEPS);
            }
        });

        guideCard.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BOOK_GUIDE, 36, true));

        LinearLayout gcTxt = new LinearLayout(this);
        gcTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gctLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        gctLp.setMargins(dpInt(12), 0, dpInt(8), 0);
        gcTxt.setLayoutParams(gctLp);

        tvCockpitGuideTitle = new TextView(this);
        tvCockpitGuideTitle.setText("Гайд по настройке и ПК-скрипт");
        tvCockpitGuideTitle.setTextSize(14f);
        tvCockpitGuideTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvCockpitGuideTitle.setTextColor(EliteUiComponents.COL_INK);
        gcTxt.addView(tvCockpitGuideTitle);

        tvCockpitGuideSub = new TextView(this);
        tvCockpitGuideSub.setText("Пошаговый мастер OriginOS, 3 способа CTS, скрипт и FAQ");
        tvCockpitGuideSub.setTextSize(11.5f);
        tvCockpitGuideSub.setTextColor(EliteUiComponents.COL_GOLD);
        tvCockpitGuideSub.setPadding(0, dpInt(2), 0, 0);
        gcTxt.addView(tvCockpitGuideSub);
        guideCard.addView(gcTxt);

        TextView gcChev = new TextView(this);
        gcChev.setText("›");
        gcChev.setTextSize(20f);
        gcChev.setTextColor(EliteUiComponents.COL_GOLD);
        guideCard.addView(gcChev);
        page.addView(guideCard);

        sv.addView(page);
        return sv;
    }

    /**
     * TAB 2: 3 Switchable Circle to Search Triggers, Hardware Gestures, Audio & QS Tiles
     */
    private View buildGesturesTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // === SECTION 1: 3 INDEPENDENT & COMBINABLE CIRCLE TO SEARCH TRIGGERS ===
        page.addView(createSectionCaption("CIRCLE TO SEARCH · 3 СПОСОБА ВЫЗОВА"));

        LinearLayout ctsSheet = createMachinedSheet();

        // Trigger 1: Power Button Double-Click (existing)
        ctsSheet.addView(createSwitchRow(
                EliteUiComponents.ICON_DOUBLE_PRESS,
                "1. Двойной клик питания",
                "Перехват Vivo Wallet / QuickPay → Circle to Search",
                GeminiPowerService.PREF_WALLET_CTS,
                true,
                true
        ));

        // Trigger 2: Rear-Shell Double-Tap (Back Tap with Sensitivity selector directly underneath)
        ctsSheet.addView(createBackTapTriggerSection());
        ctsSheet.addView(createRowDivider(dpInt(16)));

        // Trigger 3: Bottom Pill Long-Press (Overlay + VoiceInteractionService)
        ctsSheet.addView(createBottomPillTriggerSection());
        page.addView(ctsSheet);

        // === SECTION 2: ASSISTANT, AUDIO & SYSTEM SHORTCUTS ===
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
                "Глобальный поиск вместо китайского (режим «Сканирование» в камере защищён)",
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
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(CircleTileService.class, "Circle to Search");
                    }
                }
        ));
        sheetTiles.addView(createTileAdderRow(
                "Пауза / Вкл всего (1 клик)",
                "Мгновенная остановка перехватов, сенсоров и оверлеев из шторки",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(MasterToggleTileService.class, "Gemini · Пауза");
                    }
                }
        ));
        page.addView(sheetTiles);

        sv.addView(page);
        return sv;
    }

    private LinearLayout createBackTapTriggerSection() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        final boolean initialEnabled = GeminiPowerService.isPrefEnabled(
                this, GeminiPowerService.PREF_BACK_TAP_CTS, false);
        final LinearLayout subPanel = new LinearLayout(this);
        subPanel.setOrientation(LinearLayout.VERTICAL);
        subPanel.setPadding(dpInt(15), dpInt(2), dpInt(15), dpInt(14));
        subPanel.setAlpha(initialEnabled ? 1.0f : 0.48f);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(10));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BACK_TAP, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("2. Двойной тап по крышке");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Акселерометр + гироскоп · автопауза при выключении экрана");
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, initialEnabled);
        final Runnable onStateChanged = new Runnable() {
            @Override
            public void run() {
                boolean checked = sw.isChecked();
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_BACK_TAP_CTS, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                subPanel.animate().alpha(checked ? 1.0f : 0.48f).setDuration(180L).start();
                GeminiPowerService.reloadTriggerConfigs();
                if (checked && GeminiPowerService.instance == null) {
                    Toast.makeText(InfoActivity.this, "Включите службу в «Система» для работы Back Tap", Toast.LENGTH_SHORT).show();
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

        // Sensitivity selector directly under the toggle
        LinearLayout sensHead = new LinearLayout(this);
        sensHead.setOrientation(LinearLayout.HORIZONTAL);
        sensHead.setGravity(Gravity.CENTER_VERTICAL);
        sensHead.setPadding(0, 0, 0, dpInt(7));

        TextView tvSensLabel = new TextView(this);
        tvSensLabel.setText("Чувствительность постукивания");
        tvSensLabel.setTextSize(11.5f);
        tvSensLabel.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSensLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sensHead.addView(tvSensLabel);

        final String[] sensNames = new String[]{"Низкая", "Средняя", "Высокая"};
        int savedSens = GeminiPowerService.getPrefInt(
                this, GeminiPowerService.PREF_BACK_TAP_SENSITIVITY, BackTapDetector.SENSITIVITY_MEDIUM);
        savedSens = Math.max(0, Math.min(2, savedSens));

        final TextView tvSensVal = new TextView(this);
        tvSensVal.setText(sensNames[savedSens]);
        tvSensVal.setTextSize(11.5f);
        tvSensVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvSensVal.setTextColor(EliteUiComponents.COL_GOLD);
        sensHead.addView(tvSensVal);
        subPanel.addView(sensHead);

        EliteUiComponents.SegmentedChoiceView sensBar = new EliteUiComponents.SegmentedChoiceView(this, sensNames, savedSens);
        sensBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_BACK_TAP_SENSITIVITY, index);
                GeminiPowerService.performHaptic(InfoActivity.this);
                tvSensVal.setText(sensNames[index]);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
        subPanel.addView(sensBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36)
        ));

        // Configurable action picker for Back Tap (CTS, Gemini, Translate, Flashlight, Screenshot, Lock)
        subPanel.addView(createTriggerActionPickerRow(
                "Действие при двойном тапе",
                GeminiPowerService.PREF_BACK_TAP_ACTION
        ));

        block.addView(subPanel);
        return block;
    }

    private LinearLayout createBottomPillTriggerSection() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        final boolean initialEnabled = GeminiPowerService.isPrefEnabled(
                this, GeminiPowerService.PREF_BOTTOM_PILL_CTS, false);
        final LinearLayout configPanel = new LinearLayout(this);
        configPanel.setOrientation(LinearLayout.VERTICAL);
        configPanel.setPadding(dpInt(15), dpInt(2), dpInt(15), dpInt(12));
        configPanel.setAlpha(initialEnabled ? 1.0f : 0.48f);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(10));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BOTTOM_PILL, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("3. Удержание нижней планки");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Сенсорная зона поверх навигации · свайпы домой сохраняются");
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, initialEnabled);
        final Runnable onStateChanged = new Runnable() {
            @Override
            public void run() {
                boolean checked = sw.isChecked();
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_BOTTOM_PILL_CTS, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                configPanel.animate().alpha(checked ? 1.0f : 0.48f).setDuration(180L).start();
                GeminiPowerService.reloadTriggerConfigs();
                if (checked && GeminiPowerService.instance == null) {
                    Toast.makeText(InfoActivity.this, "Включите службу в «Система» для работы оверлея планки", Toast.LENGTH_SHORT).show();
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

        // Hold delay slider (300 - 500 ms)
        configPanel.addView(createTriggerActionPickerRow(
                "Действие при удержании планки",
                GeminiPowerService.PREF_BOTTOM_PILL_ACTION
        ));
        int curHold = GeminiPowerService.getPrefInt(
                this, GeminiPowerService.PREF_BOTTOM_PILL_HOLD_MS, BottomPillOverlayController.DEFAULT_HOLD_MS);
        configPanel.addView(createSliderControlRow(
                "Задержка удержания",
                " мс",
                BottomPillOverlayController.MIN_HOLD_MS,
                BottomPillOverlayController.MAX_HOLD_MS,
                10,
                curHold,
                GeminiPowerService.PREF_BOTTOM_PILL_HOLD_MS
        ));

        // Zone width slider (64 - 220 dp)
        int curW = GeminiPowerService.getPrefInt(
                this, GeminiPowerService.PREF_BOTTOM_PILL_WIDTH_DP, BottomPillOverlayController.DEFAULT_WIDTH_DP);
        configPanel.addView(createSliderControlRow(
                "Ширина зоны",
                " dp",
                BottomPillOverlayController.MIN_WIDTH_DP,
                BottomPillOverlayController.MAX_WIDTH_DP,
                4,
                curW,
                GeminiPowerService.PREF_BOTTOM_PILL_WIDTH_DP
        ));

        // Zone height slider (18 - 52 dp)
        int curH = GeminiPowerService.getPrefInt(
                this, GeminiPowerService.PREF_BOTTOM_PILL_HEIGHT_DP, BottomPillOverlayController.DEFAULT_HEIGHT_DP);
        configPanel.addView(createSliderControlRow(
                "Высота зоны",
                " dp",
                BottomPillOverlayController.MIN_HEIGHT_DP,
                BottomPillOverlayController.MAX_HEIGHT_DP,
                2,
                curH,
                GeminiPowerService.PREF_BOTTOM_PILL_HEIGHT_DP
        ));

        // Visual highlight preview toggle while calibrating
        LinearLayout hiRow = new LinearLayout(this);
        hiRow.setOrientation(LinearLayout.HORIZONTAL);
        hiRow.setGravity(Gravity.CENTER_VERTICAL);
        hiRow.setPadding(0, dpInt(6), 0, dpInt(4));

        LinearLayout hiCol = new LinearLayout(this);
        hiCol.setOrientation(LinearLayout.VERTICAL);
        hiCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView hiTitle = new TextView(this);
        hiTitle.setText("Подсветить зону на время настройки");
        hiTitle.setTextSize(12.5f);
        hiTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hiTitle.setTextColor(EliteUiComponents.COL_PLATINUM);
        hiCol.addView(hiTitle);

        TextView hiSub = new TextView(this);
        hiSub.setText("Показывает золотую рамку внизу экрана поверх планки");
        hiSub.setTextSize(11f);
        hiSub.setTextColor(EliteUiComponents.COL_SECONDARY);
        hiCol.addView(hiSub);
        hiRow.addView(hiCol);

        boolean curHi = GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_BOTTOM_PILL_HIGHLIGHT, false);
        final EliteUiComponents.PrecisionSwitchView swHi = new EliteUiComponents.PrecisionSwitchView(this, curHi);
        swHi.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_BOTTOM_PILL_HIGHLIGHT, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
        hiRow.addView(swHi);
        hiRow.setClickable(true);
        hiRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !swHi.isChecked();
                swHi.setChecked(next, true);
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_BOTTOM_PILL_HIGHLIGHT, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
        configPanel.addView(hiRow);

        // Optional System VoiceInteractionService assistant link
        LinearLayout sysRow = new LinearLayout(this);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.setGravity(Gravity.CENTER_VERTICAL);
        sysRow.setPadding(dpInt(11), dpInt(9), dpInt(11), dpInt(9));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        srLp.setMargins(0, dpInt(6), 0, 0);
        sysRow.setLayoutParams(srLp);
        sysRow.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x22FFFFFF, 0x0EFFFFFF, 0x06FFFFFF
        ));
        sysRow.setClickable(true);
        sysRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
                } catch (Throwable t) {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                    } catch (Throwable ignored) {
                    }
                }
            }
        });

        LinearLayout sysTxt = new LinearLayout(this);
        sysTxt.setOrientation(LinearLayout.VERTICAL);
        sysTxt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvSysT = new TextView(this);
        tvSysT.setText("Системный ассистент (VoiceInteraction)");
        tvSysT.setTextSize(12f);
        tvSysT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvSysT.setTextColor(EliteUiComponents.COL_PLATINUM);
        sysTxt.addView(tvSysT);

        TextView tvSysS = new TextView(this);
        tvSysS.setText("Для AOSP-прошивок · на OriginOS лучше оставить Google + оверлей выше");
        tvSysS.setTextSize(10.5f);
        tvSysS.setTextColor(EliteUiComponents.COL_SECONDARY);
        sysTxt.addView(tvSysS);
        sysRow.addView(sysTxt);

        TextView sysChev = new TextView(this);
        sysChev.setText("›");
        sysChev.setTextSize(18f);
        sysChev.setTextColor(EliteUiComponents.COL_GOLD);
        sysChev.setPadding(dpInt(8), 0, 0, 0);
        sysRow.addView(sysChev);
        configPanel.addView(sysRow);

        block.addView(configPanel);
        return block;
    }

    private LinearLayout createSliderControlRow(String label, final String suffix,
                                                int minVal, int maxVal, int step,
                                                int initialVal, final String prefKey) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dpInt(2), 0, dpInt(4));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(tvLbl);

        final TextView tvVal = new TextView(this);
        tvVal.setText(initialVal + suffix);
        tvVal.setTextSize(11.5f);
        tvVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVal.setFontFeatureSettings("tnum");
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        head.addView(tvVal);
        wrap.addView(head);

        EliteUiComponents.PrecisionSliderView slider = new EliteUiComponents.PrecisionSliderView(
                this, minVal, maxVal, step, initialVal
        );
        slider.setOnValueChangeListener(new EliteUiComponents.PrecisionSliderView.OnValueChangeListener() {
            @Override
            public void onValueChanged(int value, boolean fromUser) {
                tvVal.setText(value + suffix);
                GeminiPowerService.setPrefInt(InfoActivity.this, prefKey, value);
                GeminiPowerService.reloadTriggerConfigs();
            }
        });
        wrap.addView(slider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(32)
        ));
        return wrap;
    }

    /**
     * TAB 3: Dedicated OriginOS Pro Lab — compact categorized hub for all Vivo / OriginOS power tools.
     */
    private View buildLabTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // Compact Live Hardware Telemetry Bar (1 tap opens live Wattmeter & Hardware Monitor)
        LinearLayout liveStrip = createMachinedSheet();
        liveStrip.setBackground(new EliteUiComponents.MachinedGlassDrawable(dp, 20f, true));
        liveStrip.setClickable(true);
        EliteUiComponents.attachPressPhysics(liveStrip, 0.975f);
        liveStrip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
            }
        });

        LinearLayout stripRow = new LinearLayout(this);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setPadding(dpInt(12), dpInt(13), dpInt(12), dpInt(13));

        tvLabBatVal = new TextView(this);
        tvLabBatVal.setFontFeatureSettings("tnum");
        stripRow.addView(createTelemetryCell("БАТАРЕЯ", tvLabBatVal, null));
        stripRow.addView(createVerticalHairline());

        tvLabRamVal = new TextView(this);
        tvLabRamVal.setFontFeatureSettings("tnum");
        stripRow.addView(createTelemetryCell("СВОБОДНО ОЗУ", tvLabRamVal, null));
        stripRow.addView(createVerticalHairline());

        tvLabHzVal = new TextView(this);
        tvLabHzVal.setFontFeatureSettings("tnum");
        stripRow.addView(createTelemetryCell("ЭКРАН / DNS", tvLabHzVal, null));
        liveStrip.addView(stripRow);
        page.addView(liveStrip);

        // SECTION 1: Network, Push Notifications & Hidden Engineering Menus
        page.addView(createSectionCaption("СВЯЗЬ, ПУШИ И ИНЖЕНЕРИЯ VIVO"));

        LinearLayout netSheet = createMachinedSheet();
        netSheet.addView(createPushBoosterRow());
        netSheet.addView(createRowDivider(dpInt(16)));
        netSheet.addView(createPrivateDnsRow());
        netSheet.addView(createRowDivider(dpInt(62)));
        netSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_GPS_SAT,
                "Улучшение GPS и A-GPS (XTRA + SUPL)",
                "Обновление альманахов без Shizuku, живой монитор спутников и смена SUPL",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openAgpsDialogWithPermission();
                    }
                }
        ));
        netSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_CLOUD_DIAG,
                "Диагностика ИИ-облака и региона",
                "Аудит DNS / DoH / TLS / HTTP 403/451/429 и проверка маршрута Gemini",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAiCloudDiagnosticsDialog(InfoActivity.this);
                    }
                }
        ));
        netSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_PING_RADAR,
                "Радар сети и DNS-пинга",
                "Проверка задержки до kaistudio.ru, 1.1.1.1, 8.8.8.8 и AdGuard",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showNetworkRadarDialog(InfoActivity.this);
                    }
                }
        ));
        netSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_RADIO_5G,
                "Скрытые меню 4G/5G и Vivo CIT",
                "Выбор сетей NR/LTE Only, тесты железа и менеджер фонового питания",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHiddenMenusDialog(InfoActivity.this);
                    }
                }
        ));
        page.addView(netSheet);

        // SECTION 2: Display, Battery, Performance & Debloat Toolkit
        page.addView(createSectionCaption("ЭКРАН, ЖЕЛЕЗО И УСКОРЕНИЕ"));

        LinearLayout hwSheet = createMachinedSheet();
        tvBlacklistSub = new TextView(this);
        hwSheet.addView(createBlacklistNavRow());
        hwSheet.addView(createRowDivider(dpInt(62)));
        hwSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_SPEED_120,
                "Тюнер экрана, 120 Гц, DPI и таймаута",
                "Анимации 0.5x/0.75x, 120 Гц, масштаб DPI и «Не гасить на зарядке»",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showDisplayTunerDialog(InfoActivity.this);
                    }
                }
        ));
        hwSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_BATTERY_BOLT,
                "Живой монитор зарядки (USB-C и АКБ)",
                "Вход USB-C (Shizuku/sysfs), клеммы АКБ, калибровка под тестер, циклы и ОЗУ",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
                    }
                }
        ));
        hwSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_DISPLAY_AMOLED,
                "AMOLED-тестер дисплея",
                "Проверка 5% серого тинта, выгорания, битых пикселей и 10-bit градиента",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAmoledTesterDialog(InfoActivity.this);
                    }
                }
        ));
        hwSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_BROOM_TURBO,
                "Очистка кэша, ART-ускорение и буфер",
                "Глубокий Trim Caches (Shizuku), bg-dexopt-job и удаление буфера обмена",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showTurboCleanupDialog(InfoActivity.this);
                    }
                }
        ));
        hwSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_HAPTIC,
                "Студия вибромотора X-Axis",
                "Тест 6 профилей линейного виброотклика флагманов Vivo",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHapticsStudioDialog(InfoActivity.this);
                    }
                }
        ));
        tvDebloatSub = new TextView(this);
        hwSheet.addView(createDebloatNavRow());
        page.addView(hwSheet);

        // SECTION 3: Visual Studio (3D Theme, Smoked Glass Density & Gyroscope)
        page.addView(createSectionCaption("ОФОРМЛЕНИЕ И СТЕКЛО"));

        LinearLayout styleSheet = createMachinedSheet();
        styleSheet.addView(createThemeSelectorRow());
        styleSheet.addView(createRowDivider(dpInt(16)));
        styleSheet.addView(createGlassStudioRow());
        page.addView(styleSheet);

        sv.addView(page);
        return sv;
    }

    private void refreshLabMiniDashboard() {
        if (tvLabBatVal == null || tvLabRamVal == null || tvLabHzVal == null) {
            return;
        }
        try {
            OriginOsTweaksEngine.HardwareSnapshot s = OriginOsTweaksEngine.readHardwareSnapshot(this);
            tvLabBatVal.setText(String.format(Locale.US, "%d%% · %.1f°", s.batteryLevel, s.batteryTempC));
            tvLabRamVal.setText(String.format(Locale.US, "%.1f ГБ", s.ramFreeGb));
            int dnsPreset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(this);
            String dnsTag = (dnsPreset == OriginOsTweaksEngine.DNS_ADGUARD) ? "AdG"
                    : (dnsPreset == OriginOsTweaksEngine.DNS_COMSS ? "Comss"
                    : (dnsPreset == OriginOsTweaksEngine.DNS_CLOUDFLARE ? "1.1" : "Авто"));
            tvLabHzVal.setText(s.refreshRateHz + " Гц · " + dnsTag);
        } catch (Throwable ignored) {
        }
    }

    /**
     * TAB 4: Clean System Privileges, Shizuku, Guide, OTA & OriginOS Lockscreen
     */
    private View buildSystemTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        page.addView(createSectionCaption("ГАЙД И СКРИПТ НАСТРОЙКИ"));

        LinearLayout guideSheet = createMachinedSheet();
        tvSystemGuideSub = new TextView(this);
        guideSheet.addView(createGuideSheetRow());
        guideSheet.addView(createRowDivider(dpInt(62)));
        guideSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_TERMINAL_BOLT,
                "Скрипт настройки для ПК / ADB",
                "Скачать Setup_Gemini_OriginOS.bat или скопировать команды",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openSetupGuide(SetupGuideDialog.TAB_SCRIPT);
                    }
                }
        ));
        page.addView(guideSheet);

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

        page.addView(createSectionCaption("ОБНОВЛЕНИЯ KAI STUDIO"));

        LinearLayout updateSheet = createMachinedSheet();
        tvUpdateTitle = new TextView(this);
        tvUpdateSub = new TextView(this);
        updateSheet.addView(createUpdateCheckRow());
        updateSheet.addView(createRowDivider(dpInt(62)));
        updateSheet.addView(createAutoUpdateToggleRow());
        updateSheet.addView(createRowDivider(dpInt(62)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_INFO_STUDIO,
                "Что нового в v3.8.0",
                "Полный список изменений и благодарности релиза",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        showWhatsNewDialog();
                    }
                }
        ));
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
        colophon.setPadding(dpInt(16), dpInt(12), dpInt(16), dpInt(12));
        colophon.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 16f, 0xB8070A12, 0xCC04060B, 0x36FFFFFF, 0x16FFFFFF, 0x0AFFFFFF
        ));
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        colLp.setMargins(0, dpInt(4), 0, dpInt(8));
        colophon.setLayoutParams(colLp);

        String appVerShort = "3.6.2";
        try {
            String rawV = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (rawV != null && !rawV.isEmpty()) {
                appVerShort = rawV.split("-")[0];
            }
        } catch (Throwable ignored) {
        }

        TextView tvCol = new TextView(this);
        tvCol.setText("KAI STUDIO  ·  СБОРКА " + appVerShort);
        tvCol.setTextSize(10.5f);
        tvCol.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvCol.setLetterSpacing(0.16f);
        tvCol.setTextColor(EliteUiComponents.COL_PLATINUM);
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
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setLetterSpacing(0.15f);
        tv.setTextColor(EliteUiComponents.COL_PLATINUM);
        tv.setShadowLayer(4f, 0f, 1f, 0xEE000000);
        tv.setPadding(dpInt(11), dpInt(5), dpInt(11), dpInt(5));
        tv.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f,
                0xBE070A12, 0xCC04060B,
                0x3CFFFFFF, 0x18FFFFFF, 0x0CFFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(dpInt(2), dpInt(6), 0, dpInt(8));
        tv.setLayoutParams(lp);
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
        tvLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvLbl.setLetterSpacing(0.12f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setShadowLayer(3f, 0f, 1f, 0xCC000000);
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
        arrow.setTextColor(EliteUiComponents.COL_GOLD);
        top.addView(arrow);
        tile.addView(top);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setShadowLayer(3f, 0f, 1f, 0xCC000000);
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
        if (videoBgView != null) {
            videoBgView.onHostResume();
        }
        GeminiPowerService.statusListener = serviceStateCallback;
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        updateStatusIndicators();
        refreshLabMiniDashboard();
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
    protected void onPause() {
        if (videoBgView != null) {
            videoBgView.onHostPause();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (videoBgView != null) {
            videoBgView.onHostStop();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (videoBgView != null) {
            videoBgView.onHostDestroy();
        }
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

    private void applyMasterSwitchFromUi(boolean enabled) {
        if (enabled) {
            GeminiPowerService.performHaptic(this);
        }
        GeminiPowerService.setMasterEnabled(this, enabled);
        if (videoBgView != null) {
            boolean wantVideo = enabled && GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_LIVE_VIDEO_BG, true);
            videoBgView.setLiveVideoEnabled(wantVideo);
            if (btnVideoToggle != null) {
                btnVideoToggle.setIconState(
                        wantVideo ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                        wantVideo
                );
            }
        }
        if (!enabled) {
            // Hint GC when pausing so RAM is freed immediately for heavy offline AI models
            Runtime.getRuntime().gc();
        }
        updateStatusIndicators();
        Toast.makeText(
                this,
                enabled ? "Приложение активно — все функции восстановлены" : "Пауза: перехваты, оверлеи, сенсоры и видео остановлены",
                Toast.LENGTH_SHORT
        ).show();
    }

    private LinearLayout createBlacklistNavRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                OriginOsLabDialogs.showAppBlacklistDialog(InfoActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        updateStatusIndicators();
                    }
                });
            }
        });

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_APP_SHIELD, 34, true));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Исключения приложений (Оффлайн-ИИ)");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        int count = GeminiPowerService.getExcludedPackages(this).size();
        tvBlacklistSub.setText("Авто-пауза перехватов и сенсоров (" + count + " в списке)");
        tvBlacklistSub.setTextSize(11.5f);
        tvBlacklistSub.setTextColor(EliteUiComponents.COL_GOLD);
        tvBlacklistSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvBlacklistSub);
        row.addView(col);

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(20f);
        chev.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(chev);
        return row;
    }

    private void openAgpsDialogWithPermission() {
        OriginOsLabDialogs.showAgpsDialog(this, new Runnable() {
            @Override
            public void run() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    requestPermissions(new String[]{
                            "android.permission.ACCESS_FINE_LOCATION",
                            "android.permission.ACCESS_COARSE_LOCATION"
                    }, REQ_LOCATION_AGPS);
                }
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false)) {
            openUpdateDialogOnResult = true;
            if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                openUpdateDialog(latestUpdateInfo);
                openUpdateDialogOnResult = false;
            } else {
                checkUpdatesAndApplyUi(true);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION_AGPS) {
            boolean granted = grantResults != null && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                openAgpsDialogWithPermission();
            } else {
                Toast.makeText(this, "Без доступа к геолокации монитор спутников и XTRA недоступны", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void updateStatusIndicators() {
        if (headerStatusText == null) {
            return;
        }
        boolean masterOn = GeminiPowerService.isMasterEnabled(this);
        boolean a11yActive = GeminiPowerService.instance != null;
        boolean effectiveActive = masterOn && a11yActive;
        boolean shizukuInstalled = ShizukuHelper.isShizukuInstalled(this);
        boolean shizukuRunning = GeminiPowerService.isShizukuRunning(this);
        boolean shizukuPerm = ShizukuHelper.hasPermission();
        boolean hasWriteSecure = checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        int triggers = GeminiPowerService.getTriggerCount();

        // Sync 1-Click Master Switch Card & Video Background with QS Tile / Prefs
        if (masterSwitch != null && masterSwitch.isChecked() != masterOn) {
            masterSwitch.setChecked(masterOn, false);
        }
        if (masterStatusDot != null) {
            setLedColor(masterStatusDot, masterOn ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        }
        if (tvMasterTitle != null) {
            tvMasterTitle.setText(masterOn ? "Приложение активно" : "На паузе · 0% нагрузки");
            tvMasterTitle.setTextColor(masterOn ? EliteUiComponents.COL_INK : EliteUiComponents.COL_GOLD);
        }
        if (tvMasterSub != null) {
            tvMasterSub.setText(masterOn
                    ? "Вкл / Пауза всего в 1 клик (для оффлайн-ИИ и камеры)"
                    : "Перехваты, сенсоры, оверлеи и видео-фон остановлены");
        }
        if (videoBgView != null) {
            boolean wantVideo = masterOn && GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_LIVE_VIDEO_BG, true);
            if (videoBgView.isLiveVideoEnabled() != wantVideo) {
                videoBgView.setLiveVideoEnabled(wantVideo);
            }
            if (btnVideoToggle != null) {
                btnVideoToggle.setIconState(
                        wantVideo ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                        wantVideo
                );
            }
        }
        if (tvBlacklistSub != null) {
            int blkCount = GeminiPowerService.getExcludedPackages(this).size();
            tvBlacklistSub.setText("Авто-пауза перехватов и сенсоров (" + blkCount + " в списке)");
        }

        // Top Bar Status Pill
        setLedColor(headerStatusDot, effectiveActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        headerStatusText.setText(!masterOn ? "На паузе" : (a11yActive ? "Активен" : "Ожидание"));
        headerStatusText.setTextColor(effectiveActive ? EliteUiComponents.COL_PLATINUM : EliteUiComponents.COL_GOLD);

        // Cockpit Dial & Readout
        if (triggerDial != null) {
            triggerDial.setServiceActive(effectiveActive);
        }
        if (tvCockpitHeadline != null) {
            tvCockpitHeadline.setText(!masterOn
                    ? "Режим полной паузы"
                    : (a11yActive ? "Голосовой мост готов" : "Служба перехвата выключена"));
        }
        if (tvCockpitSubline != null) {
            tvCockpitSubline.setText(!masterOn
                    ? "Включите главный тумблер сверху или плитку в шторке"
                    : (a11yActive
                            ? "Удержание питания 0,5 с  ·  Нажмите диск для проверки"
                            : "Откройте вкладку «Система» для включения перехвата"));
        }

        // Cockpit Telemetry Bar
        setLedColor(metricBridgeDot, a11yActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED);
        if (tvMetricBridge != null) {
            tvMetricBridge.setText(a11yActive ? "Активен" : "Выключен");
        }
        if (tvMetricSessions != null) {
            tvMetricSessions.setText(String.format(Locale.US, "%02d", triggers));
        }

        // Live Setup Guide progress telemetry
        SetupGuideDialog.DiagnosticSummary guideDiag = SetupGuideDialog.inspect(this);
        int readySteps = guideDiag.getReadyCount();
        if (tvCockpitGuideSub != null) {
            if (readySteps == SetupGuideDialog.TOTAL_AUTO_CHECKS) {
                tvCockpitGuideSub.setText("Все 4 проверки пройдены · Жесты, скрипт и FAQ");
                tvCockpitGuideSub.setTextColor(EliteUiComponents.COL_SECONDARY);
            } else {
                tvCockpitGuideSub.setText("Пройдено " + readySteps + " из " + SetupGuideDialog.TOTAL_AUTO_CHECKS + " · Нажмите для пошаговой настройки");
                tvCockpitGuideSub.setTextColor(EliteUiComponents.COL_GOLD);
            }
        }
        if (tvSystemGuideSub != null) {
            if (readySteps == SetupGuideDialog.TOTAL_AUTO_CHECKS) {
                tvSystemGuideSub.setText("Готово (4/4) · Справка по жестам, CTS и FAQ");
                tvSystemGuideSub.setTextColor(EliteUiComponents.COL_LED_GREEN);
            } else {
                tvSystemGuideSub.setText("Пройдено " + readySteps + " из " + SetupGuideDialog.TOTAL_AUTO_CHECKS + " · Живой чек-лист OriginOS");
                tvSystemGuideSub.setTextColor(EliteUiComponents.COL_GOLD);
            }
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
                    int tileIconRes = CircleTileService.class.equals(tileServiceClass)
                            ? R.drawable.ic_qs_circle
                            : (MasterToggleTileService.class.equals(tileServiceClass)
                                    ? R.drawable.ic_qs_power
                                    : R.drawable.ic_qs_gemini);
                    sbm.requestAddTileService(
                            comp,
                            tileLabel,
                            Icon.createWithResource(this, tileIconRes),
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
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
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
        tvS.setText("Агрессивные push-уведомления в шторке и автопоказ при выходе новой версии");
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
                } else {
                    UpdateNotificationHelper.cancelUpdateNotification(InfoActivity.this);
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
                } else {
                    UpdateNotificationHelper.cancelUpdateNotification(InfoActivity.this);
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
                tvUpdateSub.setText("Текущая " + curVer + " → Новая " + verLabel + " (" + formatByteSize(info.apkSizeBytes) + ") · Установить");
            }
            UpdateNotificationHelper.showUpdateNotification(this, info, false);
            boolean shouldPop = openDialogIfAvailable
                    || openUpdateDialogOnResult
                    || UpdateNotificationHelper.shouldAutoOpenInAppPopup(this, info.remoteVersionCode);
            openUpdateDialogOnResult = false;
            if (shouldPop) {
                UpdateNotificationHelper.markInAppPopupShown(this, info.remoteVersionCode);
                openUpdateDialog(info);
            }
        } else {
            openUpdateDialogOnResult = false;
            UpdateNotificationHelper.cancelUpdateNotification(this);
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
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x48D6B370, 0x1AFFFFFF, 0x0AFFFFFF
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

        TextView tvMeta = new TextView(this);
        tvMeta.setText(formatByteSize(info.apkSizeBytes) + "  ·  SHA-256  ·  kaistudio.ru");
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

    /**
     * Cinematic KAI Studio Welcome Modal shown once on first launch of a new version
     * and re-openable anytime from the "О студии" button in the top header bar.
     */
    private void showKaiStudioWelcomeDialog(boolean manualOpen) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.74f);
        }

        final int verCodeToSave = (int) Math.max(19L, AppUpdateManager.getCurrentVersionCode(this));
        final Runnable markShown = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_WELCOME_SHOWN_CODE, verCodeToSave);
            }
        };

        dialog.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(android.content.DialogInterface d) {
                markShown.run();
            }
        });

        ScrollView scrollOuter = new ScrollView(this);
        scrollOuter.setVerticalScrollBarEnabled(false);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(18), dpInt(16), dpInt(18));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(20), dpInt(20), dpInt(20), dpInt(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 26f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x60D6B370, 0x24D6B370, 0x0CFFFFFF
        ));

        // Top studio crest row
        LinearLayout crestRow = new LinearLayout(this);
        crestRow.setOrientation(LinearLayout.HORIZONTAL);
        crestRow.setGravity(Gravity.CENTER_VERTICAL);
        crestRow.addView(new EliteUiComponents.KaiMonogramView(this, 30));

        TextView tvBadge = new TextView(this);
        tvBadge.setText("KAI STUDIO  ·  V" + AppUpdateManager.getShortCurrentVersion(this));
        tvBadge.setTextSize(10.5f);
        tvBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvBadge.setLetterSpacing(0.18f);
        tvBadge.setTextColor(EliteUiComponents.COL_GOLD);
        tvBadge.setPadding(dpInt(10), 0, 0, 0);
        crestRow.addView(tvBadge);
        card.addView(crestRow);

        // Main Headline
        TextView tvHeadline = new TextView(this);
        tvHeadline.setText("KAI Studio — технологии без компромиссов");
        tvHeadline.setTextSize(19.5f);
        tvHeadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvHeadline.setTextColor(EliteUiComponents.COL_INK);
        tvHeadline.setLineSpacing(dpInt(3), 1f);
        tvHeadline.setPadding(0, dpInt(14), 0, dpInt(4));
        card.addView(tvHeadline);

        TextView tvLead = new TextView(this);
        tvLead.setText("Инженерные инструменты, созданные для скорости, эстетики и полного контроля над устройством.");
        tvLead.setTextSize(12.5f);
        tvLead.setLineSpacing(dpInt(2), 1f);
        tvLead.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLead.setPadding(0, 0, 0, dpInt(14));
        card.addView(tvLead);

        View topDiv = createRowDivider(0);
        LinearLayout.LayoutParams tdLp = (LinearLayout.LayoutParams) topDiv.getLayoutParams();
        tdLp.setMargins(0, 0, 0, dpInt(12));
        card.addView(topDiv);

        // 4 Core Pillars
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_ENGINEERING,
                "Инженерный подход",
                "Решаем реальные боли современных смартфонов и прошивок там, где пасуют штатные решения."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_PURE_SOFTWARE,
                "Чистый софт",
                "Никакой навязчивой рекламы, трекеров и лишнего балласта — только скорость и стабильность."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_DESIGN_CRAFT,
                "Дизайн и эстетика",
                "Кинематографичный интерфейс и внимание к каждой детали."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_OTA_LIVE,
                "Живая поддержка",
                "Регулярные OTA-обновления и развитие на основе запросов комьюнити."
        ));

        // Primary Gold CTA: kaistudio.ru
        TextView btnSite = new TextView(this);
        btnSite.setText("Перейти на kaistudio.ru");
        btnSite.setTextSize(14f);
        btnSite.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnSite.setTextColor(0xFF0A0B0E);
        btnSite.setGravity(Gravity.CENTER);
        btnSite.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        GradientDrawable goldBtnBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFE3C485, 0xFFC8A25A}
        );
        goldBtnBg.setCornerRadius(dpInt(14));
        btnSite.setBackground(goldBtnBg);
        btnSite.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnSite, 0.97f);
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ctaLp.setMargins(0, dpInt(14), 0, dpInt(8));
        btnSite.setLayoutParams(ctaLp);
        btnSite.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                markShown.run();
                dialog.dismiss();
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://kaistudio.ru")));
                } catch (Throwable ignored) {
                }
            }
        });
        card.addView(btnSite);

        // Secondary CTA: Продолжить
        TextView btnContinue = new TextView(this);
        btnContinue.setText(manualOpen ? "Закрыть" : "Продолжить");
        btnContinue.setTextSize(13.5f);
        btnContinue.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnContinue.setTextColor(EliteUiComponents.COL_PLATINUM);
        btnContinue.setGravity(Gravity.CENTER);
        btnContinue.setPadding(dpInt(16), dpInt(12), dpInt(16), dpInt(12));
        btnContinue.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 14f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x28FFFFFF, 0x12FFFFFF, 0x08FFFFFF
        ));
        btnContinue.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnContinue, 0.97f);
        btnContinue.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        btnContinue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                markShown.run();
                dialog.dismiss();
            }
        });
        card.addView(btnContinue);

        TextView tvHongmi = new TextView(this);
        tvHongmi.setText("Особая благодарность тестировщику Hongmi за поиск багов и вклад в этот релиз.");
        tvHongmi.setTextSize(11.3f);
        tvHongmi.setLineSpacing(dpInt(2), 1f);
        tvHongmi.setGravity(Gravity.CENTER);
        tvHongmi.setTextColor(EliteUiComponents.COL_GOLD);
        tvHongmi.setPadding(dpInt(4), dpInt(13), dpInt(4), dpInt(2));
        card.addView(tvHongmi);

        outer.addView(card);
        scrollOuter.addView(outer);
        dialog.setContentView(scrollOuter);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.show();
    }

    /**
     * "What's New" changelog modal displayed once after upgrading to v3.8.0
     * and reopenable anytime from System -> Updates. Includes special thanks to Hongmi.
     */
    private void showWhatsNewDialog() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.76f);
        }

        final int codeToSave = (int) Math.max(25L, AppUpdateManager.getCurrentVersionCode(this));
        final Runnable markShown = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, codeToSave);
            }
        };
        dialog.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(android.content.DialogInterface d) {
                markShown.run();
            }
        });

        ScrollView scrollOuter = new ScrollView(this);
        scrollOuter.setVerticalScrollBarEnabled(false);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(18), dpInt(16), dpInt(18));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(20), dpInt(20), dpInt(20), dpInt(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x66F3D48E, 0x24FFFFFF, 0x0CFFFFFF
        ));

        TextView tvEyebrow = new TextView(this);
        tvEyebrow.setText("ЧТО НОВОГО  ·  V" + AppUpdateManager.getShortCurrentVersion(this));
        tvEyebrow.setTextSize(10.5f);
        tvEyebrow.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvEyebrow.setLetterSpacing(0.16f);
        tvEyebrow.setTextColor(EliteUiComponents.COL_GOLD);
        card.addView(tvEyebrow);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Пакет исправлений и инженерных модулей");
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        tvTitle.setPadding(0, dpInt(8), 0, dpInt(12));
        card.addView(tvTitle);

        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_POWER,
                "Master Switch + плитка в шторке (1 клик)",
                "Мгновенная пауза всех перехватов, сенсоров, оверлеев и видео-фона без отзыва прав — и такое же быстрое восстановление."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_CAMERA_APERTURE,
                "Фикс Vivo VTouch в камере",
                "Режим «Сканирование» (QR / документы) в стоковой камере Vivo больше не выбрасывает обратно в «Фото»."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_APP_SHIELD,
                "Стабильная работа оффлайн-моделей ИИ",
                "Убран лишний поток событий Accessibility, снижена нагрузка на CPU/RAM и добавлены исключения приложений (PocketPal, MLC, Termux, BlueLM)."
        ));
        card.addView(createWelcomePillarRow(
                EliteUiComponents.ICON_GPS_SAT,
                "Модуль A-GPS и диагностика ИИ-облака",
                "Обновление альманахов XTRA + живой монитор спутников (без Shizuku), смена SUPL/NTP с TCP-проверкой и аудит DNS/TLS/региона Gemini."
        ));

        TextView tvThanks = new TextView(this);
        tvThanks.setText("Особая благодарность тестировщику Hongmi за поиск багов и вклад в этот релиз.");
        tvThanks.setTextSize(11.8f);
        tvThanks.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvThanks.setLineSpacing(dpInt(2), 1f);
        tvThanks.setGravity(Gravity.CENTER);
        tvThanks.setTextColor(EliteUiComponents.COL_GOLD);
        tvThanks.setPadding(dpInt(10), dpInt(10), dpInt(10), dpInt(10));
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        thLp.setMargins(0, dpInt(6), 0, dpInt(12));
        tvThanks.setLayoutParams(thLp);
        tvThanks.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, 0xD40A0D16,
                0x4AF3D48E, 0x18FFFFFF, 0x08FFFFFF
        ));
        card.addView(tvThanks);

        TextView btnOk = createDialogPillButton("Отлично", true);
        btnOk.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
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

    private LinearLayout createWelcomePillarRow(int iconType, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dpInt(6), 0, dpInt(8));

        EliteUiComponents.MonochromeIconWell icon = new EliteUiComponents.MonochromeIconWell(this, iconType, 34, true);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dpInt(34), dpInt(34));
        iLp.setMargins(0, dpInt(2), dpInt(12), 0);
        icon.setLayoutParams(iLp);
        row.addView(icon);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvD = new TextView(this);
        tvD.setText(desc);
        tvD.setTextSize(11.8f);
        tvD.setLineSpacing(dpInt(2), 1f);
        tvD.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvD.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvD);

        row.addView(col);
        return row;
    }

    private LinearLayout createTriggerActionPickerRow(final String label, final String prefKey) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(11), dpInt(9), dpInt(11), dpInt(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, dpInt(8), 0, dpInt(4));
        row.setLayoutParams(lp);
        row.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF
        ));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(11.5f);
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvLbl);

        int saved = GeminiPowerService.getPrefInt(this, prefKey, GeminiPowerService.ACTION_CTS);
        final TextView tvVal = new TextView(this);
        tvVal.setText(GeminiPowerService.getTriggerActionLabel(saved) + "  ›");
        tvVal.setTextSize(12f);
        tvVal.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvVal.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(tvVal);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                openTriggerActionPickerDialog(label, prefKey, tvVal);
            }
        });
        return row;
    }

    private void openTriggerActionPickerDialog(String title, final String prefKey, final TextView targetLabel) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.74f);
        }

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(16), dpInt(16), dpInt(16));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(14));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x52E5C47E, 0x1EFFFFFF, 0x0AFFFFFF
        ));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(15.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setPadding(0, 0, 0, dpInt(10));
        card.addView(tvT);

        ScrollView optScroll = new ScrollView(this);
        optScroll.setVerticalScrollBarEnabled(false);
        optScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout optList = new LinearLayout(this);
        optList.setOrientation(LinearLayout.VERTICAL);

        int current = GeminiPowerService.getPrefInt(this, prefKey, GeminiPowerService.ACTION_CTS);
        String[] labels = GeminiPowerService.TRIGGER_ACTION_LABELS;
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (i == current);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dpInt(12), dpInt(11), dpInt(12), dpInt(11));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            iLp.setMargins(0, 0, 0, dpInt(6));
            item.setLayoutParams(iLp);
            item.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 12f,
                    selected ? 0x2CE5C47E : EliteUiComponents.COL_WELL,
                    selected ? 0x18E5C47E : EliteUiComponents.COL_WELL,
                    selected ? 0x70E5C47E : 0x1EFFFFFF,
                    0x10FFFFFF, 0x06FFFFFF
            ));
            TextView tvOpt = new TextView(this);
            tvOpt.setText(labels[i]);
            tvOpt.setTextSize(13.5f);
            tvOpt.setTypeface(Typeface.create("sans-serif-medium", selected ? Typeface.BOLD : Typeface.NORMAL));
            tvOpt.setTextColor(selected ? EliteUiComponents.COL_GOLD : EliteUiComponents.COL_PLATINUM);
            tvOpt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.addView(tvOpt);

            if (selected) {
                TextView chk = new TextView(this);
                chk.setText("✓");
                chk.setTextSize(14f);
                chk.setTextColor(EliteUiComponents.COL_GOLD);
                item.addView(chk);
            }
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.setPrefInt(InfoActivity.this, prefKey, idx);
                    GeminiPowerService.performHaptic(InfoActivity.this);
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

    private LinearLayout createThemeSelectorRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        TextView tvT = new TextView(this);
        tvT.setText("Стиль живого 3D-фона");
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        box.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Авторские 3D-сцены + 3D-параллакс гироскопа (долгий тап по кнопке фона в шапке тоже меняет стиль)");
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, dpInt(9));
        box.addView(tvS);

        int savedTheme = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_BG_THEME, CinematicVideoBgView.THEME_SILK);
        EliteUiComponents.SegmentedChoiceView picker = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{"Гаргантюа IMAX", "Аврора Gemini"},
                savedTheme
        );
        picker.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_BG_THEME, index);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setBackgroundTheme(index);
                }
            }
        });
        box.addView(picker, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36)));
        return box;
    }

    private LinearLayout createPushBoosterRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                OriginOsLabDialogs.showPushBoosterDialog(InfoActivity.this);
            }
        });

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BELL_BOOST, 34, true));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Фикс уведомлений и пушей Vivo");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        int found = OriginOsTweaksEngine.scanInstalledPushApps(this).size();
        TextView tvS = new TextView(this);
        tvS.setText("Снять усыпление Vivo PEM для Telegram, банков и почты (" + found + " найд.)");
        tvS.setTextSize(11.5f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(20f);
        chev.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(chev);
        return row;
    }

    private LinearLayout createGlassStudioRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_PALETTE_GLASS, 32, false));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(11), 0, 0, 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(this);
        tvT.setText("Плотность дымчатого стекла");
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        txt.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Баланс между яркостью 3D-фона и максимальной читаемостью текста");
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        txt.addView(tvS);
        head.addView(txt);
        box.addView(head);

        int savedGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        EliteUiComponents.SegmentedChoiceView glassBar = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{"Лёгкое", "Баланс", "Контраст"},
                savedGlass
        );
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36));
        gLp.setMargins(0, dpInt(9), 0, dpInt(12));
        glassBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_GLASS_PRESET, index);
                GeminiPowerService.performHaptic(InfoActivity.this);
                EliteUiComponents.applyGlassPreset(index);
                Intent restart = new Intent(InfoActivity.this, InfoActivity.class);
                restart.putExtra(EXTRA_INITIAL_TAB, currentTab);
                restart.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(restart);
                overridePendingTransition(0, 0);
                finish();
                overridePendingTransition(0, 0);
            }
        });
        box.addView(glassBar, gLp);

        // 3D Gyroscope Parallax Toggle
        LinearLayout gyroRow = new LinearLayout(this);
        gyroRow.setOrientation(LinearLayout.HORIZONTAL);
        gyroRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout gyroCol = new LinearLayout(this);
        gyroCol.setOrientation(LinearLayout.VERTICAL);
        gyroCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvGT = new TextView(this);
        tvGT.setText("3D-параллакс фона по гироскопу");
        tvGT.setTextSize(12.5f);
        tvGT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvGT.setTextColor(EliteUiComponents.COL_PLATINUM);
        gyroCol.addView(tvGT);

        TextView tvGS = new TextView(this);
        tvGS.setText("Плавный сдвиг 3D-сцены и звёздной пыли при наклоне телефона");
        tvGS.setTextSize(10.8f);
        tvGS.setTextColor(EliteUiComponents.COL_SECONDARY);
        gyroCol.addView(tvGS);
        gyroRow.addView(gyroCol);

        final EliteUiComponents.PrecisionSwitchView swGyro = new EliteUiComponents.PrecisionSwitchView(
                this, GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_GYRO_PARALLAX, true)
        );
        swGyro.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_GYRO_PARALLAX, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setGyroParallaxEnabled(checked);
                }
            }
        });
        gyroRow.addView(swGyro);
        gyroRow.setClickable(true);
        gyroRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !swGyro.isChecked();
                swGyro.setChecked(next, true);
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_GYRO_PARALLAX, next);
                GeminiPowerService.performHaptic(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setGyroParallaxEnabled(next);
                }
            }
        });
        box.addView(gyroRow);
        return box;
    }

    private LinearLayout createPrivateDnsRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DNS_SHIELD, 32, false));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(11), 0, 0, 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(this);
        tvT.setText("Частный DNS без рекламы (без VPN)");
        tvT.setTextSize(13.5f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        txt.addView(tvT);

        final TextView tvCur = new TextView(this);
        tvCur.setText("Текущий: " + OriginOsTweaksEngine.getCurrentPrivateDnsLabel(this));
        tvCur.setTextSize(11f);
        tvCur.setTextColor(EliteUiComponents.COL_GOLD);
        txt.addView(tvCur);
        head.addView(txt);
        box.addView(head);

        int curPreset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(this);
        EliteUiComponents.SegmentedChoiceView dnsBar = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{"Авто", "AdGuard", "Comss", "1.1.1.1"},
                curPreset
        );
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36));
        dLp.setMargins(0, dpInt(9), 0, 0);
        dnsBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                boolean ok = OriginOsTweaksEngine.applyPrivateDnsPreset(InfoActivity.this, index);
                if (ok) {
                    tvCur.setText("Текущий: " + OriginOsTweaksEngine.getCurrentPrivateDnsLabel(InfoActivity.this));
                    refreshLabMiniDashboard();
                } else {
                    Toast.makeText(InfoActivity.this, "Нужно право WRITE_SECURE_SETTINGS или активный Shizuku", Toast.LENGTH_LONG).show();
                }
            }
        });
        box.addView(dnsBar, dLp);
        return box;
    }

    private LinearLayout createGuideSheetRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                openSetupGuide(SetupGuideDialog.TAB_STEPS);
            }
        });

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BOOK_GUIDE, 34, true));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Пошаговый гайд OriginOS");
        tvT.setTextSize(14f);
        tvT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        tvSystemGuideSub.setText("Живая проверка прав, 3 способа CTS и FAQ");
        tvSystemGuideSub.setTextSize(11.5f);
        tvSystemGuideSub.setTextColor(EliteUiComponents.COL_GOLD);
        tvSystemGuideSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvSystemGuideSub);
        row.addView(col);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20f);
        chevron.setTextColor(EliteUiComponents.COL_GOLD);
        row.addView(chevron);
        return row;
    }

    private void openSetupGuide(int initialTab) {
        SetupGuideDialog.show(this, new SetupGuideDialog.HostActions() {
            @Override
            public void openAccessibilitySettings() {
                InfoActivity.this.openAccessibilitySettings();
            }

            @Override
            public void openOriginPermissions(String packageName) {
                InfoActivity.this.openOriginPermissions(packageName);
            }

            @Override
            public void openOrDownloadShizuku() {
                InfoActivity.this.openOrDownloadShizuku();
            }

            @Override
            public void triggerShizukuAutoConfig() {
                InfoActivity.this.handleShizukuAutoConfig();
            }

            @Override
            public void switchToGesturesTab() {
                if (bottomDock != null) {
                    bottomDock.selectTab(1, true);
                }
                switchStageTab(1);
            }
        }, initialTab);
    }

    private String formatByteSize(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.2f МБ", bytes / (1024.0 * 1024.0));
        }
        long kb = Math.max(1L, bytes / 1024L);
        return kb + " КБ";
    }

    private int dpInt(int v) {
        return (int) (v * dp + 0.5f);
    }
}
