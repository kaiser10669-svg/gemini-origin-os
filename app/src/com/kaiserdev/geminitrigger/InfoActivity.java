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
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import com.kaiserdev.geminitrigger.drivers.profile.RemoteProfileManager;
import java.util.List;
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
    private static final String EXTRA_LAB_SCROLL_Y = "extra_lab_scroll_y";
    private static final String EXTRA_LAB_STYLE_OPEN = "extra_lab_style_open";
    private static final String EXTRA_SYS_SCROLL_Y = "extra_sys_scroll_y";
    private ScrollView labScrollView;
    private View labStyleContent;
    private ScrollView systemScrollView;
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
    private TextView tvSysRomDriver;
    private TextView tvProfileRowSub;
    private final OemDriverRegistry.ConfigUpdateListener uiProfileListener =
            new OemDriverRegistry.ConfigUpdateListener() {
                @Override
                public void onProfileConfigUpdated(final EffectiveDriverConfig newConfig) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            refreshDriverProfileBadges();
                        }
                    });
                }
            };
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
    private TextView tvPrivateDnsCur;
    private EliteUiComponents.SegmentedChoiceView dnsPresetBar;
    private EliteUiComponents.PrecisionSwitchView swTelemetryConsent;
    private TextView tvTelemetryConsentSub;
    private TextView tvBatteryOptSub;
    private TextView tvKeepAliveShieldSub;
    private EliteUiComponents.PrecisionSwitchView swKeepAliveShield;

    // Live Back Tap Calibrator UI
    private View backTapPulseFill;
    private TextView tvBackTapPulseStatus;
    private TextView tvPowerCtsDiagStatus;
    private final BackTapDetector.TapPulseListener backTapPulseListener = new BackTapDetector.TapPulseListener() {
        @Override
        public void onTapPulse(final float strengthRatio, final String statusText, final boolean accepted) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (backTapPulseFill != null && backTapPulseFill.getParent() instanceof View) {
                        View parent = (View) backTapPulseFill.getParent();
                        int maxW = Math.max(1, parent.getWidth());
                        int targetW = Math.max(dpInt(4), Math.round(maxW * Math.max(0f, Math.min(1f, strengthRatio))));
                        ViewGroup.LayoutParams lp = backTapPulseFill.getLayoutParams();
                        lp.width = targetW;
                        backTapPulseFill.setLayoutParams(lp);
                        GradientDrawable gd = new GradientDrawable();
                        gd.setCornerRadius(dpInt(99));
                        gd.setColor(accepted ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
                        backTapPulseFill.setBackground(gd);
                    }
                    if (tvBackTapPulseStatus != null && statusText != null) {
                        tvBackTapPulseStatus.setText(statusText);
                        tvBackTapPulseStatus.setTextColor(accepted
                                ? EliteUiComponents.COL_LED_GREEN
                                : EliteUiComponents.COL_PLATINUM);
                    }
                }
            });
        }
    };

    // Live Telemetry Controls
    private View headerStatusDot;
    private TextView headerStatusText;
    private TextView headerTitle;
    private static final String[] MODERN_TITLES = BuildFlavor.IS_LITE
            ? new String[]{"KaiAssist Lite", "Жесты", "Утилиты", "Система"}
            : new String[]{"KaiAssist", "Жесты", "Инструменты", "Система"};
    private ModernShellRenderer.HomeRefs home;
    private TextView powerActionSub;
    private final java.util.Map<String, TextView> gestureActions = new java.util.HashMap<>();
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

    // AI Eraser Pro Studio Card UI & Modern Bento Refs
    private boolean modernShellActive = true;
    private TextView tvEraserBadge;
    private TextView tvEraserStatusSub;
    private TextView btnEraserKey;
    private TextView tvStyleSheetSub;

    // Auto-Update UI Controls & Readiness / Top Obsidian Banner
    private LinearLayout obsidianBanner;
    private View obsidianBannerDot;
    private TextView obsidianBannerText;
    private Runnable obsidianHideRunnable;
    private TextView tvHeroReadinessPill;
    private View heroReadinessDot;
    private View cockpitUpdateBanner;
    private TextView tvCockpitUpdateText;
    private View colorOsA11yBanner;
    private TextView tvColorOsA11yHint;
    private TextView btnColorOsRestoreA11y;
    private static final java.util.concurrent.ExecutorService UI_BG_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile boolean cachedWalletDisabled = false;
    private volatile boolean walletCheckInFlight = false;
    private volatile boolean labSnapshotInFlight = false;
    private TextView tvUpdateTitle;
    private TextView tvUpdateSub;
    private LinearLayout headerOnlineBadge;
    private View headerOnlineDot;
    private TextView headerOnlineText;
    private TextView tvSysColophon;
    private TextView tvNotifStateSub;
    private AppUpdateManager.UpdateInfo latestUpdateInfo;
    private Dialog activeUpdateDialog;
    private boolean awaitingShizukuReturn = false;
    private boolean pendingAutoConfigAfterGrant = false;
    private final Handler binderRetryHandler = new Handler(Looper.getMainLooper());

    private int currentTab = 0;

    private final Runnable serviceStateCallback = new Runnable() {
        @Override
        public void run() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                        SetupGuideDialog.refreshIfShowing();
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
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    updateStatusIndicators();
                    SetupGuideDialog.refreshIfShowing();
                    handleBinderReadyIfAwaiting();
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
                    if (!isFinishing() && !isDestroyed()) {
                        updateStatusIndicators();
                        SetupGuideDialog.refreshIfShowing();
                    }
                }
            });
        }
    };

    private final Shizuku.OnRequestPermissionResultListener requestPermissionResultListener = new Shizuku.OnRequestPermissionResultListener() {
        @Override
        public void onRequestPermissionResult(final int requestCode, final int grantResult) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    awaitingShizukuReturn = false;
                    updateStatusIndicators();
                    SetupGuideDialog.refreshIfShowing();
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        boolean shouldAutoRun = pendingAutoConfigAfterGrant
                                || requestCode == ShizukuHelper.SHIZUKU_REQ_CODE;
                        pendingAutoConfigAfterGrant = false;
                        L10n.makeToast(InfoActivity.this,
                                shouldAutoRun ? "Доступ Shizuku получен — запуск автонастройки..." : "Доступ Shizuku предоставлен",
                                Toast.LENGTH_SHORT).show();
                        if (shouldAutoRun) {
                            handleShizukuAutoConfig();
                        }
                    } else {
                        pendingAutoConfigAfterGrant = false;
                        L10n.makeToast(InfoActivity.this, "Доступ Shizuku отклонён пользователем", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    };

    private void handleBinderReadyIfAwaiting() {
        if (!awaitingShizukuReturn || !ShizukuHelper.isBinderAlive()) {
            return;
        }
        awaitingShizukuReturn = false;
        if (!ShizukuHelper.hasPermission()) {
            pendingAutoConfigAfterGrant = true;
            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
        } else {
            handleShizukuAutoConfig();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureEdgeToEdgeWindow();
        OemDriverRegistry.ensureInitialized(this);
        OemDriverRegistry.addConfigUpdateListener(uiProfileListener);
        TriggerActivity.ensureSystemSettingsIfPermitted(this);

        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(requestPermissionResultListener);
            ShizukuHelper.requestBinderAsync(this);
        } catch (Throwable ignored) {
        }

        L10n.init(this);
        dp = getResources().getDisplayMetrics().density;
        AppTypography.warmUp(this);

        int savedGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        int resolvedStyle = UiShellTheme.resolveEffectiveStyle(this);
        modernShellActive = (resolvedStyle != UiShellTheme.RESOLVED_CLASSIC);
        EliteUiComponents.applyShellTheme(resolvedStyle, savedGlass);

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(EliteUiComponents.COL_BG);

        // 0. Spatial Titanium & Optical Obsidian Live Backdrop (AGSL Liquid Titanium default; matte saver toggled from header/Lab)
        videoBgView = new CinematicVideoBgView(this);
        int bgTheme = getSavedBgTheme();
        videoBgView.setBackgroundTheme(bgTheme);
        boolean gyroOn = GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_GYRO_PARALLAX_V391, true);
        videoBgView.setGyroParallaxEnabled(gyroOn);
        boolean masterOnInit = GeminiPowerService.isMasterEnabled(this);
        boolean liveBgEnabled = masterOnInit && bgTheme != CinematicVideoBgView.THEME_STUDIO_MATTE;
        videoBgView.setLiveVideoEnabled(liveBgEnabled);
        videoBgView.setActiveEnergy(masterOnInit);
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

        int initialTab = getIntent() != null ? getIntent().getIntExtra(EXTRA_INITIAL_TAB, 0) : 0;
        if (initialTab < 0 || initialTab > 3) initialTab = 0;
        currentTab = initialTab;
        ensureTabBuilt(initialTab);
        if (headerTitle != null) headerTitle.setText(MODERN_TITLES[initialTab]);

        // 3. Smooth Bottom Gradient Floor Scrim + Weightless Floating Glass 4-Segment Dock
        View bottomScrim = new View(this);
        int bgRgb = EliteUiComponents.COL_BG & 0x00FFFFFF;
        GradientDrawable bScrimGd = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                modernShellActive
                        ? new int[]{0xF4000000 | bgRgb, 0xCC000000 | bgRgb, 0x56000000 | bgRgb, 0x00000000 | bgRgb}
                        : new int[]{0xF2080A0F, 0xD8080A0F, 0x70080A0F, 0x00080A0F}
        );
        bottomScrim.setBackground(bScrimGd);
        bottomScrim.setClickable(false);
        final FrameLayout.LayoutParams bScrimLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(modernShellActive ? 128 : 114),
                Gravity.BOTTOM
        );
        shell.addView(bottomScrim, bScrimLp);

        bottomDock = new EliteUiComponents.SegmentedDockView(this);
        bottomDock.setContentDescription("dock_navigation");
        final FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dpInt(modernShellActive ? 58 : 60),
                Gravity.BOTTOM
        );
        dockLp.setMargins(dpInt(modernShellActive ? 20 : 14), 0, dpInt(modernShellActive ? 20 : 14), dpInt(modernShellActive ? 28 : 20));
        bottomDock.setLayoutParams(dockLp);
        bottomDock.setOnTabSelectedListener(new EliteUiComponents.SegmentedDockView.OnTabSelectedListener() {
            @Override
            public void onTabSelected(int index) {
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
                    int sidePad = dpInt(modernShellActive ? 18 : 18);
                    int dockSide = dpInt(modernShellActive ? 20 : 14);
                    topBar.setPadding(sidePad, topInset + dpInt(12), sidePad, dpInt(10));
                    // Guaranteed clean floating air above Android gesture pill (never touches bottom bar!)
                    int dockBottomClearance = modernShellActive
                            ? (Math.max(botInset, dpInt(18)) + dpInt(12))
                            : (botInset + dpInt(14));
                    dockLp.setMargins(dockSide, 0, dockSide, dockBottomClearance);
                    bottomDock.setLayoutParams(dockLp);
                    bScrimLp.height = dockBottomClearance + dpInt(modernShellActive ? 92 : 94);
                    bottomScrim.setLayoutParams(bScrimLp);
                    if (obsidianBanner != null && obsidianBanner.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams obLp = (FrameLayout.LayoutParams) obsidianBanner.getLayoutParams();
                        obLp.topMargin = topInset + dpInt(62);
                        obsidianBanner.setLayoutParams(obLp);
                    }
                    return insets;
                }
            });
        }

        // Top Floating Obsidian Feedback Capsule (replaces bulky bottom Android Toasts over dock)
        obsidianBanner = new LinearLayout(this);
        obsidianBanner.setOrientation(LinearLayout.HORIZONTAL);
        obsidianBanner.setGravity(Gravity.CENTER_VERTICAL);
        obsidianBanner.setPadding(dpInt(14), dpInt(10), dpInt(14), dpInt(10));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(obsidianBanner, dp, 999f, true);
        obsidianBanner.setElevation(dpInt(10));
        obsidianBanner.setVisibility(View.GONE);

        obsidianBannerDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams obdLp = new LinearLayout.LayoutParams(dpInt(7), dpInt(7));
        obdLp.setMargins(0, 0, dpInt(9), 0);
        obsidianBannerDot.setLayoutParams(obdLp);
        obsidianBanner.addView(obsidianBannerDot);

        obsidianBannerText = new TextView(this);
        obsidianBannerText.setTextSize(12.2f);
        obsidianBannerText.setTypeface(AppTypography.medium(this));
        obsidianBannerText.setTextColor(EliteUiComponents.COL_INK);
        obsidianBanner.addView(obsidianBannerText);

        FrameLayout.LayoutParams obFrameLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        obFrameLp.setMargins(dpInt(18), dpInt(88), dpInt(18), 0);
        shell.addView(obsidianBanner, obFrameLp);

        setContentView(shell);
        L10n.attach(shell);

        if (initialTab > 0) {
            bottomDock.selectTab(initialTab, false);
        }

        OnlineLogManager.installCrashHandler(this);
        openUpdateDialogOnResult = getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false);

        // Defer non-visual startup work until after Frame 1 so cold start after reboot/force-stop is instant
        shell.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            final Context appCtx = getApplicationContext();
            UI_BG_EXEC.execute(() -> {
                try {
                    UpdateNotificationHelper.ensureChannel(appCtx);
                    UpdateNotificationHelper.schedulePeriodicAlarm(appCtx);
                    TelemetryHelper.ensureInitialized(appCtx);
                } catch (Throwable ignored) {}
            });
            if (TelemetryHelper.isLegalAccepted(InfoActivity.this)) {
                OnlineLogManager.flushIfDueAsync(InfoActivity.this, false);
                if (Build.VERSION.SDK_INT >= 33 && !UpdateNotificationHelper.hasRuntimeNotificationPermission(InfoActivity.this)) {
                    try {
                        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
                    } catch (Throwable ignored) {
                    }
                }
                AppUpdateManager.UpdateInfo cached = AppUpdateManager.getCachedUpdate(InfoActivity.this);
                if (cached != null) {
                    latestUpdateInfo = cached;
                    applyUpdateUi(cached, false, false);
                }
                checkUpdatesAndApplyUi(openUpdateDialogOnResult);
            }
        });

        // Staggered spatial entrance choreography for initial viewport
        View activePage = getTabPageColumn(initialTab);
        if (activePage instanceof ViewGroup) {
            EliteUiComponents.animateStaggeredEntrance((ViewGroup) activePage, dp);
        }

        // Mandatory one-time User Agreement, Telemetry Consent & Liability Disclaimer (for both old and new users)
        if (!TelemetryHelper.isLegalAccepted(this)) {
            shell.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        showLegalConsentDialog(false);
                    }
                }
            }, 220L);
        } else {
            showPostConsentIntroIfNeeded(shell);
        }
    }

    private void showPostConsentIntroIfNeeded(View anchor) {
        long curCode = AppUpdateManager.getCurrentVersionCode(this);
        int welcomeCode = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WELCOME_SHOWN_CODE, 0);
        int whatsNewCode = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, 0);
        if (curCode > 0 && whatsNewCode < (int) curCode && (welcomeCode >= 79 || whatsNewCode > 0)) {
            anchor.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        InfoModalsHelper.showWhatsNewDialog(InfoActivity.this);
                    }
                }
            }, 260L);
        } else if (welcomeCode < 79) {
            anchor.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        showKaiStudioWelcomeDialog(false);
                    }
                }
            }, 220L);
        } else if (ProLicenseManager.shouldShowProCelebration(this)) {
            anchor.postDelayed(new Runnable() {
                @Override
                public void run() {
                    ProCelebrationDialog.showIfNeeded(InfoActivity.this);
                }
            }, 420L);
        }
    }

    private View getTabPageColumn(int tabIndex) {
        View[] views = new View[]{tabCockpitView, tabGesturesView, tabLabView, tabSystemView};
        if (tabIndex < 0 || tabIndex >= views.length) {
            return null;
        }
        View v = views[tabIndex];
        if (v instanceof ScrollView && ((ScrollView) v).getChildCount() > 0) {
            return ((ScrollView) v).getChildAt(0);
        }
        return v;
    }

    private boolean ensureTabBuilt(int index) {
        View created = null;
        if (index == 0 && tabCockpitView == null) {
            tabCockpitView = buildCockpitTab();
            created = tabCockpitView;
        } else if (index == 1 && tabGesturesView == null) {
            tabGesturesView = buildGesturesTab();
            created = tabGesturesView;
        } else if (index == 2 && tabLabView == null) {
            tabLabView = buildLabTab();
            created = tabLabView;
        } else if (index == 3 && tabSystemView == null) {
            tabSystemView = buildSystemTab();
            created = tabSystemView;
        }
        if (created != null && stageContainer != null) {
            created.setVisibility(index == currentTab ? View.VISIBLE : View.GONE);
            stageContainer.addView(created);
            L10n.translateTree(created);
            return true;
        }
        return false;
    }

    private void switchStageTab(int nextIndex) {
        if (nextIndex == currentTab) {
            return;
        }
        int dir = nextIndex > currentTab ? 1 : -1;
        currentTab = nextIndex;
        boolean newlyBuilt = ensureTabBuilt(nextIndex);
        if (headerTitle != null) headerTitle.setText(MODERN_TITLES[nextIndex]);
        if (!BuildFlavor.IS_LITE) updateCommunityPulseUi(CommunityPulseClient.getCached());

        View[] views = new View[]{tabCockpitView, tabGesturesView, tabLabView, tabSystemView};
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (v == null) continue;
            if (i == nextIndex) {
                v.setVisibility(View.VISIBLE);
                v.setAlpha(0f);
                v.setTranslationX(dir * dpInt(10));
                v.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(200L)
                        .setInterpolator(new DecelerateInterpolator(1.6f))
                        .start();
                View col = getTabPageColumn(i);
                if (col instanceof ViewGroup) {
                    EliteUiComponents.animateStaggeredEntrance((ViewGroup) col, dp);
                }
            } else {
                v.setVisibility(View.GONE);
            }
        }
        if (newlyBuilt) {
            updateStatusIndicators();
            if (latestUpdateInfo != null) {
                applyUpdateUi(latestUpdateInfo, false, false);
            }
            if (!BuildFlavor.IS_LITE) updateCommunityPulseUi(CommunityPulseClient.getCached());
        }
        if (nextIndex == 2) {
            refreshLabMiniDashboard();
        }
    }

    private LinearLayout buildTopHeaderBar() {
        if (modernShellActive) {
            ModernShellRenderer.HeaderRefs hRefs = ModernShellRenderer.buildModernTopHeader(
                    this,
                    dp,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            HapticEngine.playClick(InfoActivity.this, v);
                            if (GeminiPowerService.instance == null) {
                                openAccessibilitySettings();
                            } else {
                                bottomDock.selectTab(3, true);
                                switchStageTab(3);
                            }
                        }
                    }
            );
            headerTitle = hRefs.title;
            headerStatusDot = hRefs.statusDot;
            headerStatusText = hRefs.statusText;
            headerOnlineBadge = hRefs.onlineBadge;
            headerOnlineDot = hRefs.onlineDot;
            headerOnlineText = hRefs.onlineText;
            btnVideoToggle = null;
            return hRefs.bar;
        }

        // === CLASSIC v5.7.0 TOP HEADER BAR (preserved + compact non-clipped Style button) ===
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(18), dpInt(42), dpInt(18), dpInt(10));
        bar.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.HORIZONTAL);
        brandCol.setGravity(Gravity.CENTER_VERTICAL);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBrand = new TextView(this);
        tvBrand.setText("KaiAssist");
        AppTypography.applyDisplayTitle(tvBrand);
        tvBrand.setTextSize(22f);
        tvBrand.setSingleLine(true);
        brandCol.addView(tvBrand);

        boolean colorAccent = OemDriverRegistry.getActiveDriver(this)
                .getCapabilities(OemDriverRegistry.getActiveConfig(this))
                .supportsColorOsFastWalletDismiss;
        TextView tvStyleBtn = new TextView(this);
        tvStyleBtn.setText("Стиль ▾");
        tvStyleBtn.setTextSize(10.5f);
        tvStyleBtn.setTypeface(AppTypography.semiBold(this));
        tvStyleBtn.setTextColor(colorAccent ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_CYAN_ICE);
        tvStyleBtn.setPadding(dpInt(8), dpInt(4), dpInt(8), dpInt(4));
        tvStyleBtn.setSingleLine(true);
        tvStyleBtn.setClickable(true);
        tvStyleBtn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f,
                colorAccent ? 0x2432D583 : 0x245B95FF,
                colorAccent ? 0x1632D583 : 0x143B82F6,
                colorAccent ? 0x4832D583 : 0x4867E8F9,
                0x14FFFFFF, 0x06FFFFFF
        ));
        EliteUiComponents.attachPressPhysics(tvStyleBtn, 0.94f);
        tvStyleBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                openShellStylePickerDialog();
            }
        });
        LinearLayout.LayoutParams serLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        serLp.setMargins(dpInt(7), dpInt(1), 0, 0);
        tvStyleBtn.setLayoutParams(serLp);
        brandCol.addView(tvStyleBtn);

        bar.addView(brandCol);

        // Quick 1-Tap Spatial Backdrop Toggle (Live Titanium/Cosmic <-> Low-Power Studio Matte)
        int initTheme = getSavedBgTheme();
        boolean isLiveNow = initTheme != CinematicVideoBgView.THEME_STUDIO_MATTE;
        btnVideoToggle = new EliteUiComponents.MonochromeIconWell(
                this,
                isLiveNow ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                32,
                isLiveNow
        );
        btnVideoToggle.setContentDescription("Переключить живой фон");
        btnVideoToggle.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnVideoToggle, 0.90f);
        LinearLayout.LayoutParams vidLp = new LinearLayout.LayoutParams(dpInt(32), dpInt(32));
        vidLp.setMargins(0, 0, dpInt(6), 0);
        btnVideoToggle.setLayoutParams(vidLp);
        btnVideoToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                toggleHeaderBackdropMode();
            }
        });
        bar.addView(btnVideoToggle);

        // Clean borderless About Studio Icon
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
        infoLp.setMargins(0, 0, dpInt(6), 0);
        btnStudioInfo.setLayoutParams(infoLp);
        btnStudioInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                showKaiStudioWelcomeDialog(true);
            }
        });
        bar.addView(btnStudioInfo);

        View classicHeart = AuthorSupport.createHeaderHeartButton(this, dp, false);
        if (classicHeart != null) bar.addView(classicHeart);

        // Spatial Glass Status Pill
        LinearLayout statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setPadding(dpInt(10), dpInt(7), dpInt(11), dpInt(7));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(statusPill, dp, 999f, false);
        statusPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(statusPill, 0.96f);
        statusPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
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
        headerStatusText.setTextSize(11.3f);
        headerStatusText.setTypeface(AppTypography.semiBold(this));
        headerStatusText.setTextColor(EliteUiComponents.COL_PLATINUM);
        headerStatusText.setSingleLine(true);
        statusPill.addView(headerStatusText);

        bar.addView(statusPill);
        return bar;
    }

    private void openShellStylePickerDialog() {
        ModernShellRenderer.showShellPickerDialog(this, dp, new ModernShellRenderer.OnShellModeSelectedListener() {
            @Override
            public void onShellModeSelected(String mode) {
                applyUiShellModeAndReload(mode);
            }
        });
    }

    private void applyUiShellModeAndReload(String targetMode) {
        String prevMode = UiShellTheme.getSavedMode(this);
        int prevResolved = UiShellTheme.resolveStyleForMode(this, prevMode);
        int nextResolved = UiShellTheme.resolveStyleForMode(this, targetMode);
        UiShellTheme.setSavedMode(this, targetMode);
        if (prevMode.equals(targetMode) && prevResolved == nextResolved) {
            return;
        }
        // When entering OriginOS 7 / ColorOS 17, ensure legacy space/astrolabe video doesn't cover the new AGSL backdrop
        if (nextResolved != UiShellTheme.RESOLVED_CLASSIC) {
            int curBg = getSavedBgTheme();
            if (curBg == CinematicVideoBgView.THEME_ASTROLABE || curBg == CinematicVideoBgView.THEME_SILK) {
                saveBgTheme(CinematicVideoBgView.THEME_TITANIUM);
            }
        }
        int savedGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        EliteUiComponents.applyShellTheme(nextResolved, savedGlass);
        reloadActivityCleanly(true);
    }

    private void reloadActivityCleanly(boolean crossFade) {
        EliteUiComponents.attachBreathingPulse(masterStatusDot, false);
        EliteUiComponents.attachBreathingPulse(headerOnlineDot, false);
        EliteUiComponents.TiltLightController.stop();
        if (videoBgView != null) {
            videoBgView.onHostDestroy();
        }
        Intent restart = new Intent(this, InfoActivity.class);
        restart.putExtra(EXTRA_INITIAL_TAB, currentTab);
        if (currentTab == 2 && labScrollView != null) {
            restart.putExtra(EXTRA_LAB_SCROLL_Y, labScrollView.getScrollY());
            restart.putExtra(EXTRA_LAB_STYLE_OPEN,
                    labStyleContent != null && labStyleContent.getVisibility() == View.VISIBLE);
        } else if (currentTab == 3 && systemScrollView != null) {
            restart.putExtra(EXTRA_SYS_SCROLL_Y, systemScrollView.getScrollY());
        }
        restart.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        startActivity(restart);
        if (crossFade) {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } else {
            overridePendingTransition(0, 0);
        }
        finish();
        if (!crossFade) {
            overridePendingTransition(0, 0);
        }
    }

    private int getSavedBgTheme() {
        android.content.SharedPreferences sp = GeminiPowerService.getPrefs(this);
        if (sp.contains(GeminiPowerService.PREF_BG_STYLE_V57)) {
            return sp.getInt(GeminiPowerService.PREF_BG_STYLE_V57, CinematicVideoBgView.THEME_TITANIUM);
        }
        // Migrate prior matte preference cleanly; otherwise elevate to flagship AGSL Liquid Titanium
        int prev = sp.getInt(GeminiPowerService.PREF_BG_STYLE_V391, CinematicVideoBgView.THEME_TITANIUM);
        int migrated = (prev == CinematicVideoBgView.THEME_STUDIO_MATTE)
                ? CinematicVideoBgView.THEME_STUDIO_MATTE
                : CinematicVideoBgView.THEME_TITANIUM;
        sp.edit().putInt(GeminiPowerService.PREF_BG_STYLE_V57, migrated).apply();
        return migrated;
    }

    private void saveBgTheme(int theme) {
        GeminiPowerService.setPrefInt(this, GeminiPowerService.PREF_BG_STYLE_V57, theme);
        GeminiPowerService.setPrefInt(this, GeminiPowerService.PREF_BG_STYLE_V391, theme);
        if (theme != CinematicVideoBgView.THEME_STUDIO_MATTE) {
            GeminiPowerService.setPrefInt(this, GeminiPowerService.PREF_LAST_LIVE_BG_THEME, theme);
        }
    }

    private void toggleHeaderBackdropMode() {
        int cur = getSavedBgTheme();
        int next;
        if (cur == CinematicVideoBgView.THEME_STUDIO_MATTE) {
            int lastLive = GeminiPowerService.getPrefInt(
                    this, GeminiPowerService.PREF_LAST_LIVE_BG_THEME, CinematicVideoBgView.THEME_TITANIUM);
            next = (lastLive == CinematicVideoBgView.THEME_STUDIO_MATTE)
                    ? CinematicVideoBgView.THEME_TITANIUM
                    : lastLive;
        } else {
            GeminiPowerService.setPrefInt(this, GeminiPowerService.PREF_LAST_LIVE_BG_THEME, cur);
            next = CinematicVideoBgView.THEME_STUDIO_MATTE;
        }
        saveBgTheme(next);
        boolean masterOn = GeminiPowerService.isMasterEnabled(this);
        if (videoBgView != null) {
            videoBgView.setBackgroundTheme(next);
            videoBgView.setLiveVideoEnabled(masterOn && next != CinematicVideoBgView.THEME_STUDIO_MATTE);
            videoBgView.setActiveEnergy(masterOn);
        }
        updateVideoToggleIcon();
        showObsidianBanner(
                next == CinematicVideoBgView.THEME_STUDIO_MATTE
                        ? "Режим экономии: матовый графит"
                        : ("Живой фон: " + getBgThemeDisplayName(next)),
                next != CinematicVideoBgView.THEME_STUDIO_MATTE
        );
    }

    private static String getBgThemeDisplayName(int theme) {
        if (theme == CinematicVideoBgView.THEME_SILK) return "Гаргантюа";
        if (theme == CinematicVideoBgView.THEME_ASTROLABE) return "Аврора";
        if (theme == CinematicVideoBgView.THEME_STUDIO_MATTE) return "Матовый";
        int style = EliteUiComponents.getActiveResolvedStyle();
        if (style == UiShellTheme.RESOLVED_ORIGIN7) return "OriginOS 7 AGSL";
        if (style == UiShellTheme.RESOLVED_COLOR17) return "ColorOS 17 AGSL";
        return "Жидкий титан";
    }

    private void showObsidianBanner(String text, boolean positive) {
        text = L10n.tr(text);
        if (obsidianBanner == null || obsidianBannerText == null) {
            L10n.makeToast(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        if (obsidianHideRunnable != null) {
            obsidianBanner.removeCallbacks(obsidianHideRunnable);
        }
        setLedColor(obsidianBannerDot, positive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        obsidianBannerText.setText(text);
        obsidianBanner.setVisibility(View.VISIBLE);
        obsidianBanner.setAlpha(0f);
        obsidianBanner.setTranslationY(-dpInt(14));
        obsidianBanner.animate().cancel();
        obsidianBanner.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210L)
                .setInterpolator(new DecelerateInterpolator(1.7f))
                .start();
        obsidianHideRunnable = new Runnable() {
            @Override
            public void run() {
                if (obsidianBanner != null && !isFinishing() && !isDestroyed()) {
                    obsidianBanner.animate()
                            .alpha(0f)
                            .translationY(-dpInt(10))
                            .setDuration(180L)
                            .withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    if (obsidianBanner != null) {
                                        obsidianBanner.setVisibility(View.GONE);
                                    }
                                }
                            })
                            .start();
                }
            }
        };
        obsidianBanner.postDelayed(obsidianHideRunnable, 2400L);
    }

    private void updateVideoToggleIcon() {
        if (btnVideoToggle == null) {
            return;
        }
        int cur = getSavedBgTheme();
        boolean active = GeminiPowerService.isMasterEnabled(this)
                && cur != CinematicVideoBgView.THEME_STUDIO_MATTE
                && (videoBgView == null || !videoBgView.isBatterySaverPausingLive());
        btnVideoToggle.setIconState(
                active ? EliteUiComponents.ICON_PAUSE : EliteUiComponents.ICON_PLAY,
                active
        );
    }

    /**
     * TAB 1: Calm Studio Obsidian Cockpit (Zero AI-Slop, Clear Single Hierarchy)
     */
    private View buildCockpitTab() {
        if (modernShellActive) {
            return buildModernHomeTab();
        }
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // Subtle Optical Update Banner (hidden unless a newer release exists on kaistudio.ru)
        LinearLayout updBanner = new LinearLayout(this);
        updBanner.setOrientation(LinearLayout.HORIZONTAL);
        updBanner.setGravity(Gravity.CENTER_VERTICAL);
        updBanner.setPadding(dpInt(14), dpInt(12), dpInt(14), dpInt(12));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(updBanner, dp, 18f, true);
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ubLp.setMargins(0, 0, 0, dpInt(10));
        updBanner.setLayoutParams(ubLp);
        updBanner.setClickable(true);
        EliteUiComponents.attachPressPhysics(updBanner, 0.97f);
        updBanner.setVisibility(View.GONE);
        updBanner.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 32, true));

        tvCockpitUpdateText = new TextView(this);
        tvCockpitUpdateText.setText("Доступно обновление");
        tvCockpitUpdateText.setTextSize(13.5f);
        tvCockpitUpdateText.setTypeface(AppTypography.semiBold(this));
        tvCockpitUpdateText.setTextColor(EliteUiComponents.COL_INK);
        LinearLayout.LayoutParams uTxtLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        uTxtLp.setMargins(dpInt(12), 0, dpInt(8), 0);
        tvCockpitUpdateText.setLayoutParams(uTxtLp);
        updBanner.addView(tvCockpitUpdateText);

        TextView uArrow = new TextView(this);
        uArrow.setText("›");
        uArrow.setTextSize(19f);
        uArrow.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        updBanner.addView(uArrow);

        updBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                    openUpdateDialog(latestUpdateInfo);
                }
            }
        });
        cockpitUpdateBanner = updBanner;
        page.addView(updBanner);
        page.addView(buildColorOsA11yAlertBanner());

        // 1-Click Master Switch Card (Optical Obsidian, synced with QS Tile)
        LinearLayout masterCard = new LinearLayout(this);
        masterCard.setOrientation(LinearLayout.HORIZONTAL);
        masterCard.setGravity(Gravity.CENTER_VERTICAL);
        masterCard.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(masterCard, dp, 20f, false);
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        mcLp.setMargins(0, 0, 0, dpInt(12));
        masterCard.setLayoutParams(mcLp);

        masterStatusDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams mdLp = new LinearLayout.LayoutParams(dpInt(8), dpInt(8));
        mdLp.setMargins(0, 0, dpInt(12), 0);
        masterStatusDot.setLayoutParams(mdLp);
        masterCard.addView(masterStatusDot);

        LinearLayout mCol = new LinearLayout(this);
        mCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mColLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mColLp.setMargins(0, 0, dpInt(12), 0);
        mCol.setLayoutParams(mColLp);

        tvMasterTitle = new TextView(this);
        tvMasterTitle.setText("Приложение активно");
        AppTypography.applyCardTitle(tvMasterTitle);
        mCol.addView(tvMasterTitle);

        tvMasterSub = new TextView(this);
        tvMasterSub.setText("Пауза в 1 клик для оффлайн-ИИ и камеры");
        AppTypography.applyBody(tvMasterSub);
        tvMasterSub.setPadding(0, dpInt(2), 0, 0);
        mCol.addView(tvMasterSub);
        masterCard.addView(mCol);

        masterSwitch = new EliteUiComponents.PrecisionSwitchView(this, GeminiPowerService.isMasterEnabled(this));
        masterSwitch.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                applyMasterSwitchFromUi(checked);
            }
        });
        masterCard.addView(masterSwitch);
        masterCard.setClickable(true);
        EliteUiComponents.attachPressPhysics(masterCard, 0.985f);
        masterCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !masterSwitch.isChecked();
                masterSwitch.setChecked(next, true);
                applyMasterSwitchFromUi(next);
            }
        });
        page.addView(masterCard);

        // Primary Focal Spatial Titanium Reactor Surface
        LinearLayout heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setGravity(Gravity.CENTER_HORIZONTAL);
        heroCard.setPadding(dpInt(18), dpInt(14), dpInt(18), dpInt(14));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(heroCard, dp, 24f, true);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        heroLp.setMargins(0, 0, 0, dpInt(6));
        heroCard.setLayoutParams(heroLp);

        LinearLayout readyPill = new LinearLayout(this);
        readyPill.setOrientation(LinearLayout.HORIZONTAL);
        readyPill.setGravity(Gravity.CENTER_VERTICAL);
        readyPill.setPadding(dpInt(11), dpInt(5), dpInt(11), dpInt(5));
        readyPill.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f, 0x22FFFFFF, 0x14FFFFFF, 0x2EFFFFFF, 0x12FFFFFF, 0x06FFFFFF
        ));
        readyPill.setClickable(true);
        EliteUiComponents.attachPressPhysics(readyPill, 0.96f);
        readyPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                OriginOsLabDialogs.showReadinessSheetDialog(
                        InfoActivity.this,
                        new Runnable() {
                            @Override
                            public void run() {
                                openSetupGuide(SetupGuideDialog.TAB_STEPS);
                            }
                        },
                        new Runnable() {
                            @Override
                            public void run() {
                                if (bottomDock != null) bottomDock.selectTab(3, true);
                                switchStageTab(3);
                            }
                        }
                );
            }
        });
        heroReadinessDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        LinearLayout.LayoutParams hrdLp = new LinearLayout.LayoutParams(dpInt(6), dpInt(6));
        hrdLp.setMargins(0, 0, dpInt(7), 0);
        heroReadinessDot.setLayoutParams(hrdLp);
        readyPill.addView(heroReadinessDot);

        tvHeroReadinessPill = new TextView(this);
        tvHeroReadinessPill.setText("Проверка готовности...");
        tvHeroReadinessPill.setTextSize(10.8f);
        tvHeroReadinessPill.setTypeface(AppTypography.semiBold(this));
        tvHeroReadinessPill.setTextColor(EliteUiComponents.COL_PLATINUM);
        readyPill.addView(tvHeroReadinessPill);

        LinearLayout.LayoutParams rpWrapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rpWrapLp.setMargins(0, 0, 0, dpInt(8));
        readyPill.setLayoutParams(rpWrapLp);
        heroCard.addView(readyPill);

        triggerDial = new EliteUiComponents.TactileTriggerDialView(this);
        LinearLayout.LayoutParams dialLp = new LinearLayout.LayoutParams(dpInt(122), dpInt(122));
        dialLp.setMargins(0, 0, 0, dpInt(6));
        triggerDial.setLayoutParams(dialLp);
        triggerDial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playReactorIgnite(InfoActivity.this, true);
                if (videoBgView != null) {
                    videoBgView.triggerShockwave(0.5f, 0.30f);
                }
                GeminiPowerService.launchVoiceShortcut(InfoActivity.this, "home_voice");
            }
        });
        heroCard.addView(triggerDial);

        tvCockpitHeadline = new TextView(this);
        tvCockpitHeadline.setTextSize(19f);
        tvCockpitHeadline.setTypeface(AppTypography.bold(this));
        tvCockpitHeadline.setLetterSpacing(-0.025f);
        tvCockpitHeadline.setTextColor(EliteUiComponents.COL_INK);
        tvCockpitHeadline.setGravity(Gravity.CENTER);
        heroCard.addView(tvCockpitHeadline);

        tvCockpitSubline = new TextView(this);
        AppTypography.applyBody(tvCockpitSubline);
        tvCockpitSubline.setGravity(Gravity.CENTER);
        tvCockpitSubline.setPadding(dpInt(8), dpInt(4), dpInt(8), dpInt(15));
        heroCard.addView(tvCockpitSubline);

        // Primary + Secondary Optical Glass CTA Capsules (single-line, exact equal height, localized glyph glow)
        LinearLayout ctaRow = new LinearLayout(this);
        ctaRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ctaRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(48)
        );
        ctaRowLp.setMargins(0, 0, 0, dpInt(16));
        ctaRow.setLayoutParams(ctaRowLp);

        EliteUiComponents.OpticalCtaButton btnLaunchGemini = new EliteUiComponents.OpticalCtaButton(
                this, "Голосовой ИИ", EliteUiComponents.ICON_VOICE_WAVE, true);
        btnLaunchGemini.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                GeminiPowerService.launchVoiceShortcut(InfoActivity.this, "home_voice");
            }
        });
        LinearLayout.LayoutParams pBtnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        pBtnLp.setMargins(0, 0, dpInt(5), 0);
        btnLaunchGemini.setLayoutParams(pBtnLp);
        ctaRow.addView(btnLaunchGemini);

        EliteUiComponents.OpticalCtaButton btnLaunchCts = new EliteUiComponents.OpticalCtaButton(
                this, "Поиск экрана", EliteUiComponents.ICON_SEARCH_LENS, false);
        btnLaunchCts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                finish();
                overridePendingTransition(0, 0);
                startActivity(new Intent(InfoActivity.this, ScreenSearchActivity.class));
            }
        });
        LinearLayout.LayoutParams sBtnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        sBtnLp.setMargins(dpInt(5), 0, 0, 0);
        btnLaunchCts.setLayoutParams(sBtnLp);
        ctaRow.addView(btnLaunchCts);
        heroCard.addView(ctaRow);

        // Clean Inset Hairline Divider
        View hLine = new View(this);
        hLine.setBackgroundColor(EliteUiComponents.COL_DIVIDER);
        hLine.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        heroCard.addView(hLine);

        // 3-Column Tabular Telemetry Strip (JetBrains Mono)
        LinearLayout telemetryRow = new LinearLayout(this);
        telemetryRow.setOrientation(LinearLayout.HORIZONTAL);
        telemetryRow.setPadding(0, dpInt(14), 0, dpInt(2));
        telemetryRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        metricBridgeDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        tvMetricBridge = new TextView(this);
        telemetryRow.addView(createTelemetryCell("Служба", tvMetricBridge, metricBridgeDot));
        telemetryRow.addView(createVerticalHairline());

        TextView tvMetricIpc = new TextView(this);
        tvMetricIpc.setText("Direct IPC");
        telemetryRow.addView(createTelemetryCell("Режим", tvMetricIpc, null));
        telemetryRow.addView(createVerticalHairline());

        tvMetricSessions = new TextView(this);
        telemetryRow.addView(createTelemetryCell("Вызовов", tvMetricSessions, null));

        heroCard.addView(telemetryRow);
        page.addView(heroCard);

        // AI-Ластик Pro (100% On-Device Offline Studio — collapsed to keep Home uncluttered)
        LinearLayout classicStudioWrap = new LinearLayout(this);
        classicStudioWrap.setOrientation(LinearLayout.VERTICAL);
        classicStudioWrap.setPadding(dpInt(10), dpInt(8), dpInt(10), dpInt(8));
        classicStudioWrap.addView(buildAiEraserStudioCard());
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_PROMPT_SPARK,
                "Фотостудия AI",
                "Ластик, прохожие, блюр и замена фона",
                false,
                classicStudioWrap
        ));

        // Quick Actions & Utilities 2x3 Spatial Grid ("приколы" & instant screen actions)
        page.addView(createSectionCaption("Быстрые действия и утилиты"));

        View tileAskScreen = createCompactTileCard(
                EliteUiComponents.ICON_SCREEN_ASK,
                "Спросить про экран",
                "Скриншот → сразу Gemini",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (GeminiPowerService.instance == null) {
                            showObsidianBanner("Сначала включите службу в разделе «Система»", false);
                            return;
                        }
                        GeminiPowerService.triggerGeminiScreenAsk(InfoActivity.this);
                    }
                }
        );
        View tileQuickPrompt = createCompactTileCard(
                EliteUiComponents.ICON_PROMPT_SPARK,
                "Быстрый промпт",
                "Шаблоны и ввод в Gemini",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        OriginOsLabDialogs.showQuickPromptDialog(InfoActivity.this);
                    }
                }
        );
        View tileLens = createCompactTileCard(
                EliteUiComponents.ICON_CAMERA_APERTURE,
                "Google Объектив",
                "Поиск и перевод с экрана",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (GeminiPowerService.instance == null) {
                            showObsidianBanner("Сначала включите службу в разделе «Система»", false);
                            return;
                        }
                        GeminiPowerService.triggerLensScreenSearch(InfoActivity.this);
                    }
                }
        );
        final View tileTorch = createCompactTileCard(
                EliteUiComponents.ICON_BATTERY_BOLT,
                "Фонарик",
                "Вкл / Выкл вспышку",
                false,
                null
        );
        tileTorch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                boolean ok = OriginOsTweaksEngine.toggleFlashlight(InfoActivity.this);
                Object tag = tileTorch.getTag();
                if (tag instanceof TextView) {
                    ((TextView) tag).setText(ok ? "Вспышка переключена" : "Камера занята");
                }
                showObsidianBanner(ok ? "Фонарик переключён" : "Камера занята другим приложением", ok);
            }
        });
        View tilePower = createCompactTileCard(
                EliteUiComponents.ICON_POWER,
                "Меню питания",
                "Выключение и перезагрузка",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (!GeminiPowerService.showSystemPowerDialog()) {
                            showObsidianBanner("Сначала включите службу в разделе «Система»", false);
                        }
                    }
                }
        );
        final View tileRinger = createCompactTileCard(
                EliteUiComponents.ICON_SPEAKER,
                "Звук / Вибро",
                "Быстрый профиль звонка",
                false,
                null
        );
        tileRinger.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                String msg = OriginOsTweaksEngine.toggleRingerMode(InfoActivity.this);
                Object tag = tileRinger.getTag();
                if (tag instanceof TextView) {
                    ((TextView) tag).setText(msg);
                }
                showObsidianBanner(msg, true);
            }
        });
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_TILE,
                "Быстрые действия",
                "Экран, камера, фонарик, питание и звук",
                false,
                toolContent(createCompactGrid2Col(
                        tileAskScreen, tileQuickPrompt,
                        tileLens, tileTorch,
                        tilePower, tileRinger
                ))
        ));

        // Guide + OEM Voice Assistant (Jovi / Breeno) compact collapsible sheet
        LinearLayout actionsSheet = new LinearLayout(this);
        actionsSheet.setOrientation(LinearLayout.VERTICAL);
        actionsSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_BELL_BOOST,
                "Пуши и права (Анти-сон)",
                "Уведомления, фон и сеть для любых приложений",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        startActivity(new Intent(InfoActivity.this, PushPermissionsActivity.class));
                    }
                }
        ));
        actionsSheet.addView(createSheetNavRow(EliteUiComponents.ICON_VOICE_WAVE,
                "Инструменты", "Суперкарман · APK · RuStore · микрофон · фото", true,
                v -> startActivity(new Intent(this, DeviceToolsActivity.class))));
        actionsSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_BELL_BOOST,
                "Счётчики на иконках",
                "Уведомления приложений и клонов",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        startActivity(new Intent(InfoActivity.this, IconBadgesActivity.class));
                    }
                }
        ));
        actionsSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_VOICE_WAVE,
                "Голос " + RomProfile.getVoiceAssistantName(this),
                "Настройка пробуждения и клавиши " + RomProfile.getOsShortLabel(this),
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (!RomProfile.openVoiceWakeupSettings(InfoActivity.this)) {
                            showObsidianBanner("Откройте настройки ассистента вручную", false);
                        }
                    }
                }
        ));
        if (RomProfile.isOriginOs(this)) {
            actionsSheet.addView(createSheetNavRow(
                    EliteUiComponents.ICON_POWER,
                    "BlueLM · Кнопка питания (X300 Pro / X500 Pro Max)",
                    "Авто-включение «Using the power button» (кнопка слева)",
                    true,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            HapticEngine.playClick(InfoActivity.this, v);
                            BlueLmPowerWakeupEngine.startAutoEnable(InfoActivity.this, null);
                        }
                    }
            ));
        }

        // Interactive Setup Guide row integrated cleanly into the same sheet
        LinearLayout guideRow = new LinearLayout(this);
        guideRow.setOrientation(LinearLayout.HORIZONTAL);
        guideRow.setGravity(Gravity.CENTER_VERTICAL);
        guideRow.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        guideRow.setClickable(true);
        guideRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                openSetupGuide(SetupGuideDialog.TAB_STEPS);
            }
        });
        guideRow.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BOOK_GUIDE, 34, true));

        LinearLayout gcTxt = new LinearLayout(this);
        gcTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gctLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        gctLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        gcTxt.setLayoutParams(gctLp);

        tvCockpitGuideTitle = new TextView(this);
        tvCockpitGuideTitle.setText("Гайд по настройке и ПК-скрипт");
        AppTypography.applyRowTitle(tvCockpitGuideTitle);
        gcTxt.addView(tvCockpitGuideTitle);

        tvCockpitGuideSub = new TextView(this);
        tvCockpitGuideSub.setText("Мастер OriginOS, 3 способа CTS и FAQ");
        AppTypography.applyBody(tvCockpitGuideSub);
        tvCockpitGuideSub.setTextColor(EliteUiComponents.COL_ACCENT);
        tvCockpitGuideSub.setPadding(0, dpInt(2), 0, 0);
        gcTxt.addView(tvCockpitGuideSub);
        guideRow.addView(gcTxt);

        TextView gcChev = new TextView(this);
        gcChev.setText("›");
        gcChev.setTextSize(20f);
        gcChev.setTextColor(EliteUiComponents.COL_TERTIARY);
        guideRow.addView(gcChev);
        actionsSheet.addView(guideRow);

        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_BOOK_GUIDE,
                "Пуши, голос и настройка",
                "Анти-сон, " + RomProfile.getVoiceAssistantName(this) + " и мастер",
                false,
                actionsSheet
        ));

        sv.addView(page);
        return sv;
    }

    private View buildModernHomeTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // Subtle Optical Update Banner (hidden unless a newer release exists on kaistudio.ru)
        LinearLayout updBanner = new LinearLayout(this);
        updBanner.setOrientation(LinearLayout.HORIZONTAL);
        updBanner.setGravity(Gravity.CENTER_VERTICAL);
        updBanner.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(updBanner, dp, EliteUiComponents.COL_CARD_RADIUS_DP, true);
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ubLp.setMargins(0, 0, 0, dpInt(12));
        updBanner.setLayoutParams(ubLp);
        updBanner.setClickable(true);
        EliteUiComponents.attachPressPhysics(updBanner, 0.97f);
        updBanner.setVisibility(View.GONE);
        updBanner.addView(new EliteUiComponents.ChromaticSquircleIconView(
                this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 32, EliteUiComponents.PAL_INDIGO));

        tvCockpitUpdateText = new TextView(this);
        tvCockpitUpdateText.setText("Доступно обновление");
        tvCockpitUpdateText.setTextSize(13.5f);
        tvCockpitUpdateText.setTypeface(AppTypography.semiBold(this));
        tvCockpitUpdateText.setTextColor(EliteUiComponents.COL_INK);
        LinearLayout.LayoutParams uTxtLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        uTxtLp.setMargins(dpInt(12), 0, dpInt(8), 0);
        tvCockpitUpdateText.setLayoutParams(uTxtLp);
        updBanner.addView(tvCockpitUpdateText);

        TextView uArrow = new TextView(this);
        uArrow.setText("›");
        uArrow.setTextSize(19f);
        uArrow.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        updBanner.addView(uArrow);

        updBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                    openUpdateDialog(latestUpdateInfo);
                }
            }
        });
        cockpitUpdateBanner = updBanner;
        page.addView(updBanner);
        page.addView(buildColorOsA11yAlertBanner());

        home = ModernShellRenderer.buildAssistantCard(this, dp, this::pickPowerAction, v -> {
            HapticEngine.playReactorIgnite(this, true);
            if (videoBgView != null) videoBgView.triggerShockwave(0.28f, 0.54f);
            GeminiPowerService.launchVoiceShortcut(this, "home_voice");
        }, v -> {
            HapticEngine.playClick(this, v);
            finish();
            overridePendingTransition(0, 0);
            startActivity(new Intent(this, ScreenSearchActivity.class));
        });
        page.addView(home.card);

        LinearLayout actions = createMachinedSheet();
        masterSwitch = new EliteUiComponents.PrecisionSwitchView(this, GeminiPowerService.isMasterEnabled(this));
        masterSwitch.setOnToggleListener(this::applyMasterSwitchFromUi);
        actions.addView(ModernShellRenderer.switchRow(this, dp, EliteUiComponents.ICON_POWER,
                EliteUiComponents.PAL_SAPPHIRE, "Жесты KaiAssist", "Кнопки, касания и нижняя планка", masterSwitch, true));
        actions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_BELL_BOOST, EliteUiComponents.PAL_AMBER,
                "Пуши и права (Анти-сон)", "Уведомления, фон и сеть для любых приложений", true, v -> {
                    HapticEngine.playClick(this, v);
                    startActivity(new Intent(this, PushPermissionsActivity.class));
                }));
        actions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.PAL_SAPPHIRE,
                "Инструменты", "Суперкарман · APK · RuStore · микрофон · фото", true,
                v -> startActivity(new Intent(this, DeviceToolsActivity.class))));
        actions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_BELL_BOOST, EliteUiComponents.PAL_AMETHYST,
                "Счётчики на иконках", "Уведомления приложений и клонов", true, v -> {
                    HapticEngine.playClick(this, v);
                    startActivity(new Intent(this, IconBadgesActivity.class));
                }));
        actions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.PAL_EMERALD,
                "Голосовой запуск", BuildFlavor.IS_LITE
                        ? "Запуск голосом через Hi Jovi"
                        : "Скажите «Привет Кай» для запуска", false, v -> {
                    HapticEngine.playClick(this, v);
                    startActivity(new Intent(this, WakeWordActivity.class));
                }));
        page.addView(actions);

        LinearLayout moreActions = new LinearLayout(this);
        moreActions.setOrientation(LinearLayout.VERTICAL);
        home.phoneCommands = ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.PAL_AMETHYST,
                "Команды телефона", "Gemini · таймеры и звонки", true, v ->
                        GeminiPowerService.executeConfiguredTriggerAction(this,
                                GeminiPowerService.ACTION_GEMINI, "phone_commands"));
        moreActions.addView(home.phoneCommands);
        LinearLayout guide = ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_BOOK_GUIDE, EliteUiComponents.PAL_CYAN,
                "Мастер настройки", "Пошаговая инструкция", true, v -> {
                    HapticEngine.playClick(this, v);
                    openSetupGuide(SetupGuideDialog.TAB_STEPS);
                });
        tvCockpitGuideSub = findSubtitleTextView(guide);
        moreActions.addView(guide);
        moreActions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_INFO_STUDIO, EliteUiComponents.PAL_SAPPHIRE,
                "Полный гайд и README", "Установка с нуля и все функции офлайн", true, v -> {
                    HapticEngine.playClick(this, v);
                    startActivity(new Intent(this, FullGuideActivity.class));
                }));
        moreActions.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_READINESS_SHIELD, EliteUiComponents.PAL_EMERALD,
                "Проверка работы", "Разрешения и состояние служб", false, v -> {
                    HapticEngine.playClick(this, v);
                    OriginOsLabDialogs.showReadinessSheetDialog(this,
                            () -> openSetupGuide(SetupGuideDialog.TAB_STEPS), () -> {
                                bottomDock.selectTab(3, true);
                                switchStageTab(3);
                            });
                }));
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_READINESS_SHIELD, EliteUiComponents.PAL_CYAN,
                "Настройка и проверка", "Гайд, команды, мастер и готовность служб", false, moreActions));

        sv.addView(page);
        return sv;
    }

    private void pickPowerAction(View view) {
        HapticEngine.playClick(this, view);
        InfoModalsHelper.openTriggerActionPickerDialog(this, "Удержание питания · 0,5 с",
                GeminiPowerService.PREF_POWER_HOLD_ACTION, GeminiPowerService.ACTION_GEMINI, null);
    }

    void registerGestureAction(String key, TextView label) {
        gestureActions.put(key, label);
    }

    void refreshActionLabels() {
        if (home == null) return;
        int hold = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_POWER_HOLD_ACTION,
                GeminiPowerService.ACTION_GEMINI);
        boolean chat = hold == GeminiPowerService.ACTION_CHATGPT;
        int voice = GeminiPowerService.voiceShortcutAction(hold);
        String action = L10n.tr(InfoModalsHelper.shortActionName(hold));
        String mode = L10n.tr(InfoModalsHelper.powerLabel(this, hold));
        String launch = L10n.tr(chat ? (GeminiPowerService.chatGptVoiceInApp(this) ? "Начать разговор" : "Открыть панель")
                : voice == hold ? "Вызвать" : "Вызвать Gemini");
        if (!action.contentEquals(home.action.getText()) || !launch.contentEquals(home.voice.getText())) {
            home.action.setText(action);
            home.action.setContentDescription(mode + L10n.tr(". Изменить действие"));
            home.voice.setText(launch);
            home.voice.setContentDescription(chat ? launch + " ChatGPT"
                    : L10n.tr("Вызвать ") + L10n.tr(InfoModalsHelper.shortActionName(voice)));
        }
        home.phoneCommands.setVisibility(chat ? View.VISIBLE : View.GONE);
        if (powerActionSub != null) powerActionSub.setText(mode);
        for (java.util.Map.Entry<String, TextView> row : gestureActions.entrySet()) {
            int value = GeminiPowerService.getPrefInt(this, row.getKey(), GeminiPowerService.ACTION_CTS);
            row.getValue().setText(L10n.tr(InfoModalsHelper.shortActionName(value)));
        }
    }
    /**
     * TAB 2: 3 Switchable Circle to Search Triggers, Hardware Gestures, Audio & QS Tiles
     */
    private View buildGesturesTab() {
        if (modernShellActive) {
            return buildModernGesturesTab();
        }
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // === SECTION 1: 3 INDEPENDENT & COMBINABLE SCREEN SEARCH TRIGGERS ===
        page.addView(createSectionCaption("Триггеры и поиск · 3 способа"));

        LinearLayout ctsSheet = createMachinedSheet();

        // Trigger 1: Power Button Double-Click (Upgraded deterministic FLAG_SECURE engine + Speed Tuner + 15 Actions)
        ctsSheet.addView(createPowerDoubleClickTriggerSection());
        ctsSheet.addView(createRowDivider(dpInt(16)));

        // Trigger 2: Rear-Shell Double-Tap (Back Tap with Sensitivity selector directly underneath)
        ctsSheet.addView(createBackTapTriggerSection());
        ctsSheet.addView(createRowDivider(dpInt(16)));

        // Trigger 3: Bottom Pill Long-Press (Modular BottomPillUiSection)
        ctsSheet.addView(BottomPillUiSection.build(this, new BottomPillUiSection.HostCallbacks() {
            @Override
            public View createCollapsibleSubToggle(String title, LinearLayout panel, boolean initiallyExpanded) {
                return InfoActivity.this.createCollapsibleSubToggle(title, panel, initiallyExpanded);
            }

            @Override
            public View createRowDivider(int leftMarginPx) {
                return InfoActivity.this.createRowDivider(leftMarginPx);
            }
        }));
        page.addView(ctsSheet);

        // === SECTION 2: ASSISTANT, AUDIO & SYSTEM SHORTCUTS ===
        LinearLayout sheetSwitches = new LinearLayout(this);
        sheetSwitches.setOrientation(LinearLayout.VERTICAL);
        LinearLayout powerHoldWrap = new LinearLayout(this);
        powerHoldWrap.setOrientation(LinearLayout.VERTICAL);
        powerHoldWrap.setPadding(dpInt(16), dpInt(6), dpInt(16), dpInt(6));
        powerHoldWrap.addView(InfoModalsHelper.createTriggerActionPickerRow(
                this,
                "Удержание питания (0,5 с)",
                GeminiPowerService.PREF_POWER_HOLD_ACTION,
                GeminiPowerService.ACTION_GEMINI
        ));
        sheetSwitches.addView(powerHoldWrap);
        sheetSwitches.addView(createRowDivider(dpInt(16)));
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
                "Автоматическое чтение ответов ассистента вслух",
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
                "Перехват " + RomProfile.getTouchAssistantName(this),
                "Глобальный поиск вместо китайского (камера и QR защищены)",
                GeminiPowerService.PREF_VTOUCH_CTS,
                true,
                true
        ));
        sheetSwitches.addView(createSheetNavRow(
                EliteUiComponents.ICON_DOUBLE_PRESS,
                "Кнопка питания " + RomProfile.getOsShortLabel(this),
                "Системный параметр клавиши питания и жестов",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        RomProfile.openPowerKeySettings(InfoActivity.this);
                    }
                }
        ));
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_SLIDERS,
                "Клавиши и голосовой ответ",
                "Вибрация, озвучка и кнопка питания",
                false,
                sheetSwitches
        ));

        View tileQsGemini = createCompactTileCard(
                EliteUiComponents.ICON_TILE,
                "Голосовой ИИ",
                "Голосовой вызов в шторке",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(GeminiTileService.class, "Голосовой ИИ");
                    }
                }
        );
        View tileQsCts = createCompactTileCard(
                EliteUiComponents.ICON_SEARCH_LENS,
                "Поиск по экрану",
                "Поиск по экрану из шторки",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(CircleTileService.class, "Поиск по экрану");
                    }
                }
        );
        View tileQsAskScreen = createCompactTileCard(
                EliteUiComponents.ICON_SCREEN_ASK,
                "Спросить экран",
                "Скриншот сразу в ассистент",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(AskScreenTileService.class, "Спросить экран");
                    }
                }
        );
        View tileQsDns = createCompactTileCard(
                EliteUiComponents.ICON_DNS_SHIELD,
                "Частный DNS",
                "Авто ↔ Яндекс / Свой DoT",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(DnsToggleTileService.class, "Частный DNS");
                    }
                }
        );
        View tileQsCaffeine = createCompactTileCard(
                EliteUiComponents.ICON_DISPLAY_AMOLED,
                "Кофеин (30 мин)",
                "Не гасить экран из шторки",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(CaffeineTileService.class, "Кофеин");
                    }
                }
        );
        View tileQsMaster = createCompactTileCard(
                EliteUiComponents.ICON_POWER,
                "Пауза / Вкл",
                "Стоп всех сенсоров в 1 клик",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(MasterToggleTileService.class, "KaiAssist · Пауза");
                    }
                }
        );
        View tileQsMobileNet = createCompactTileCard(
                EliteUiComponents.ICON_RADIO_5G,
                "Сеть 3G / 4G",
                "Переключалка сети в шторке",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAddTile(MobileNetworkTileService.class, "Сеть 3G / 4G");
                    }
                }
        );
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_TILE,
                "Плитки шторки",
                BuildFlavor.IS_LITE ? "Добавить быстрые действия (5)" : "Добавить быстрые действия (7)",
                false,
                toolContent(BuildFlavor.IS_LITE
                        ? createCompactGrid2Col(tileQsGemini, tileQsCts, tileQsAskScreen, tileQsMaster, tileQsMobileNet)
                        : createCompactGrid2Col(
                                tileQsGemini, tileQsCts,
                                tileQsAskScreen, tileQsDns,
                                tileQsCaffeine, tileQsMaster,
                                tileQsMobileNet
                        ))
        ));

        sv.addView(page);
        return sv;
    }

    private LinearLayout createPowerDoubleClickTriggerSection() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        final boolean initialEnabled = GeminiPowerService.isPrefEnabled(
                this, GeminiPowerService.PREF_WALLET_CTS, true);
        final LinearLayout subPanel = new LinearLayout(this);
        subPanel.setOrientation(LinearLayout.VERTICAL);
        subPanel.setPadding(dpInt(16), dpInt(2), dpInt(16), dpInt(14));
        subPanel.setAlpha(initialEnabled ? 1.0f : 0.80f);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(10));

        if (modernShellActive) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_DOUBLE_PRESS, 38, EliteUiComponents.PAL_SAPPHIRE));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DOUBLE_PRESS, 34, true));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(modernShellActive ? "Двойное нажатие кнопки питания" : "1. Двойной клик питания");
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        if (modernShellActive) registerGestureAction(GeminiPowerService.PREF_WALLET_ACTION, tvS);
        else tvS.setText("Перехват " + RomProfile.getWalletName(this) + " · авто-повтор и защита настроек");
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, initialEnabled);
        final Runnable onStateChanged = new Runnable() {
            @Override
            public void run() {
                boolean checked = sw.isChecked();
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_WALLET_CTS, checked);
                GeminiPowerService.performHaptic(InfoActivity.this);
                subPanel.animate().alpha(checked ? 1.0f : 0.80f).setDuration(180L).start();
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

        subPanel.addView(InfoModalsHelper.createTriggerActionPickerRow(
                this,
                "Действие",
                GeminiPowerService.PREF_WALLET_ACTION,
                GeminiPowerService.ACTION_CTS
        ));
        LinearLayout diagWell = new LinearLayout(this);
        diagWell.setOrientation(LinearLayout.VERTICAL);
        diagWell.setPadding(dpInt(11), dpInt(9), dpInt(11), dpInt(9));
        LinearLayout.LayoutParams dwLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        dwLp.setMargins(0, 0, 0, dpInt(10));
        diagWell.setLayoutParams(dwLp);
        diagWell.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x22FFFFFF, 0x0EFFFFFF, 0x06FFFFFF
        ));

        tvPowerCtsDiagStatus = new TextView(this);
        boolean walletDisabled = cachedWalletDisabled;
        tvPowerCtsDiagStatus.setText(walletDisabled
                ? "Внимание: Wallet/QuickPay отключён — нажмите «Починить Wallet»"
                : GeminiPowerService.getLastCtsDiagnosticSummary());
        refreshWalletDisabledAsync();
        tvPowerCtsDiagStatus.setTextSize(11.5f);
        tvPowerCtsDiagStatus.setTypeface(AppTypography.monoMedium(this));
        tvPowerCtsDiagStatus.setTextColor(walletDisabled ? EliteUiComponents.COL_LED_AMBER : EliteUiComponents.COL_PLATINUM);
        tvPowerCtsDiagStatus.setPadding(0, dpInt(3), 0, 0);
        diagWell.addView(tvPowerCtsDiagStatus);

        // FLAG_SECURE Wallet Exit Settle Speed Selector
        LinearLayout spdHead = new LinearLayout(this);
        spdHead.setOrientation(LinearLayout.HORIZONTAL);
        spdHead.setGravity(Gravity.CENTER_VERTICAL);
        spdHead.setPadding(0, dpInt(8), 0, dpInt(7));

        TextView tvSpdLbl = new TextView(this);
        tvSpdLbl.setText("Задержка после нажатия");
        tvSpdLbl.setTextSize(11.5f);
        tvSpdLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSpdLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        spdHead.addView(tvSpdLbl);

        final String[] speedNames = new String[]{"Быстро", "Надёжно", "Макс"};
        int savedSpeed = GeminiPowerService.getPrefInt(
                this, GeminiPowerService.PREF_WALLET_CTS_SPEED, GeminiPowerService.WALLET_SPEED_RELIABLE);
        savedSpeed = Math.max(0, Math.min(2, savedSpeed));

        final TextView tvSpdVal = new TextView(this);
        tvSpdVal.setText(GeminiPowerService.getWalletSpeedLabel(savedSpeed));
        tvSpdVal.setTextSize(11.2f);
        tvSpdVal.setTypeface(AppTypography.medium(this));
        tvSpdVal.setTextColor(EliteUiComponents.COL_GOLD);
        spdHead.addView(tvSpdVal);
        subPanel.addView(spdHead);

        EliteUiComponents.SegmentedChoiceView spdBar = new EliteUiComponents.SegmentedChoiceView(this, speedNames, savedSpeed);
        spdBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_WALLET_CTS_SPEED, index);
                GeminiPowerService.performHaptic(InfoActivity.this);
                tvSpdVal.setText(GeminiPowerService.getWalletSpeedLabel(index));
            }
        });
        subPanel.addView(spdBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36)
        ));

        // Quick 1-tap Diagnostic & Repair actions row
        LinearLayout utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams urLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        urLp.setMargins(0, 0, 0, 0);
        utilRow.setLayoutParams(urLp);

        TextView btnTestCts = createCompactSubActionChip("Тест поиска", true);
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMargins(0, 0, dpInt(5), 0);
        btnTestCts.setLayoutParams(b1Lp);
        btnTestCts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                finish();
                overridePendingTransition(0, 0);
                startActivity(new Intent(InfoActivity.this, ScreenSearchActivity.class));
            }
        });
        utilRow.addView(btnTestCts);

        TextView btnRepairWallet = createCompactSubActionChip("Починить Wallet", false);
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2Lp.setMargins(dpInt(5), 0, 0, 0);
        btnRepairWallet.setLayoutParams(b2Lp);
        btnRepairWallet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
                    showObsidianBanner("Восстанавливаем пакеты Wallet / QuickPay...", true);
                    OriginOsTweaksEngine.repairPowerWalletPackages(InfoActivity.this, new OriginOsTweaksEngine.OpCallback() {
                        @Override
                        public void onProgress(String msg) {
                        }

                        @Override
                        public void onComplete(boolean ok, String summary) {
                            showObsidianBanner(summary, ok);
                            updateStatusIndicators();
                        }
                    });
                } else {
                    showObsidianBanner("Откроем настройки кнопки питания (для авто-ремонта нужен Shizuku)", true);
                    RomProfile.openPowerKeySettings(InfoActivity.this);
                }
            }
        });
        utilRow.addView(btnRepairWallet);
        DetailSection walletTest = new DetailSection(this, "Диагностика кнопки",
                null, 0, walletDisabled);
        ((LinearLayout.LayoutParams) walletTest.getLayoutParams()).topMargin = dpInt(12);
        walletTest.addDetail(diagWell);
        walletTest.addDetail(utilRow);
        subPanel.addView(walletTest);

        block.addView(createCollapsibleSubToggle(
                modernShellActive ? "Скорость и действие" : "Тюнер скорости, диагностика и действие",
                subPanel,
                !modernShellActive && walletDisabled
        ));
        block.addView(subPanel);
        return block;
    }

    private TextView createCompactSubActionChip(String label, boolean accent) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(11.6f);
        tv.setTypeface(AppTypography.semiBold(this));
        tv.setTextColor(accent ? EliteUiComponents.COL_INK : EliteUiComponents.COL_PLATINUM);
        tv.setPadding(dpInt(10), dpInt(9), dpInt(10), dpInt(9));
        tv.setClickable(true);
        tv.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f,
                accent ? 0x3A5B95FF : EliteUiComponents.COL_WELL,
                accent ? 0x243B82F6 : 0xCC0D111C,
                accent ? 0x608AB4F8 : 0x26FFFFFF,
                0x14FFFFFF, 0x06FFFFFF
        ));
        EliteUiComponents.attachPressPhysics(tv, 0.96f);
        return tv;
    }

    private LinearLayout createBackTapTriggerSection() {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        final boolean initialEnabled = GeminiPowerService.isPrefEnabled(
                this, GeminiPowerService.PREF_BACK_TAP_CTS, false);
        final LinearLayout subPanel = new LinearLayout(this);
        subPanel.setOrientation(LinearLayout.VERTICAL);
        subPanel.setPadding(dpInt(16), dpInt(2), dpInt(16), dpInt(14));
        subPanel.setAlpha(initialEnabled ? 1.0f : 0.80f);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(10));

        if (modernShellActive) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_BACK_TAP, 38, EliteUiComponents.PAL_AMETHYST));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BACK_TAP, 34, false));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(modernShellActive ? "Двойное касание крышки" : "2. Двойной тап по крышке");
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        if (modernShellActive) registerGestureAction(GeminiPowerService.PREF_BACK_TAP_ACTION, tvS);
        else tvS.setText("Акселерометр + гироскоп · автопауза при выкл. экрана");
        AppTypography.applyBody(tvS);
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
                subPanel.animate().alpha(checked ? 1.0f : 0.80f).setDuration(180L).start();
                if (checked) {
                    subPanel.setVisibility(View.VISIBLE);
                }
                GeminiPowerService.reloadTriggerConfigs();
                if (checked && GeminiPowerService.instance == null) {
                    L10n.makeToast(InfoActivity.this, "Включите службу в «Система» для работы Back Tap", Toast.LENGTH_SHORT).show();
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

        subPanel.addView(InfoModalsHelper.createTriggerActionPickerRow(
                this,
                "Действие",
                GeminiPowerService.PREF_BACK_TAP_ACTION,
                GeminiPowerService.ACTION_CTS
        ));
        LinearLayout pulseWell = new LinearLayout(this);
        pulseWell.setOrientation(LinearLayout.VERTICAL);
        pulseWell.setPadding(dpInt(11), dpInt(9), dpInt(11), dpInt(10));
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pwLp.setMargins(0, 0, 0, dpInt(10));
        pulseWell.setLayoutParams(pwLp);
        pulseWell.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x22FFFFFF, 0x0EFFFFFF, 0x06FFFFFF
        ));

        LinearLayout pulseHead = new LinearLayout(this);
        pulseHead.setOrientation(LinearLayout.HORIZONTAL);
        pulseHead.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvCalLbl = new TextView(this);
        tvCalLbl.setText("Сигнал");
        tvCalLbl.setTextSize(11f);
        tvCalLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvCalLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        pulseHead.addView(tvCalLbl);

        tvBackTapPulseStatus = new TextView(this);
        tvBackTapPulseStatus.setText(initialEnabled ? "Дважды коснитесь крышки" : "Включите жест для теста");
        tvBackTapPulseStatus.setTextSize(10.5f);
        tvBackTapPulseStatus.setTypeface(AppTypography.monoMedium(this));
        tvBackTapPulseStatus.setTextColor(EliteUiComponents.COL_SECONDARY);
        pulseHead.addView(tvBackTapPulseStatus);
        pulseWell.addView(pulseHead);

        FrameLayout track = new FrameLayout(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dpInt(99));
        trackBg.setColor(0x32FFFFFF);
        track.setBackground(trackBg);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(6)
        );
        trLp.setMargins(0, dpInt(7), 0, 0);
        track.setLayoutParams(trLp);

        backTapPulseFill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dpInt(99));
        fillBg.setColor(EliteUiComponents.COL_ACCENT);
        backTapPulseFill.setBackground(fillBg);
        track.addView(backTapPulseFill, new FrameLayout.LayoutParams(dpInt(6), FrameLayout.LayoutParams.MATCH_PARENT));
        pulseWell.addView(track);

        // Sensitivity selector directly under the live meter
        LinearLayout sensHead = new LinearLayout(this);
        sensHead.setOrientation(LinearLayout.HORIZONTAL);
        sensHead.setGravity(Gravity.CENTER_VERTICAL);
        sensHead.setPadding(0, dpInt(8), 0, dpInt(7));

        TextView tvSensLabel = new TextView(this);
        tvSensLabel.setText("Чувствительность");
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
        tvSensVal.setTypeface(AppTypography.medium());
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

        DetailSection sensorTest = new DetailSection(this, "Проверить датчик");
        ((LinearLayout.LayoutParams) sensorTest.getLayoutParams()).topMargin = dpInt(12);
        sensorTest.addDetail(pulseWell);
        subPanel.addView(sensorTest);
        block.addView(createCollapsibleSubToggle(
                modernShellActive ? "Калибровка и действие" : "Калибровка и действие жеста",
                subPanel,
                !modernShellActive && initialEnabled
        ));
        block.addView(subPanel);
        return block;
    }

    private View buildModernGesturesTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        LinearLayout gestures = createMachinedSheet();
        LinearLayout power = ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_POWER, EliteUiComponents.PAL_SAPPHIRE,
                "Удержание питания · 0,5 с", "", true, this::pickPowerAction);
        powerActionSub = findSubtitleTextView(power);
        gestures.addView(power);
        gestures.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.PAL_EMERALD,
                "Голосовой запуск", BuildFlavor.IS_LITE
                        ? "Запуск голосом через Hi Jovi"
                        : "Скажите «Привет Кай» или Hi Jovi", true, v -> {
                    HapticEngine.playClick(this, v);
                    startActivity(new Intent(this, WakeWordActivity.class));
                }));
        gestures.addView(createPowerDoubleClickTriggerSection());
        gestures.addView(createRowDivider(dpInt(68)));
        gestures.addView(createBackTapTriggerSection());
        gestures.addView(createRowDivider(dpInt(68)));
        gestures.addView(BottomPillUiSection.build(this, new BottomPillUiSection.HostCallbacks() {
            @Override
            public View createCollapsibleSubToggle(String title, LinearLayout panel, boolean initiallyExpanded) {
                return InfoActivity.this.createCollapsibleSubToggle(title, panel, initiallyExpanded);
            }

            @Override
            public View createRowDivider(int leftMarginPx) {
                return InfoActivity.this.createRowDivider(leftMarginPx);
            }
        }));
        page.addView(gestures);

        LinearLayout sheetSwitches = new LinearLayout(this);
        sheetSwitches.setOrientation(LinearLayout.VERTICAL);
        sheetSwitches.addView(ModernShellRenderer.createChromaticSwitchRow(
                this, dp, EliteUiComponents.ICON_HAPTIC, EliteUiComponents.PAL_CORAL,
                "Вибрация", "При срабатывании жеста",
                GeminiPowerService.PREF_HAPTIC, true, true));
        sheetSwitches.addView(ModernShellRenderer.createChromaticSwitchRow(
                this, dp, EliteUiComponents.ICON_SPEAKER, EliteUiComponents.PAL_AMBER,
                "Озвучивать ответы", "Читать ответы вслух",
                GeminiPowerService.PREF_AUTO_TTS, true, true));
        sheetSwitches.addView(ModernShellRenderer.createChromaticSwitchRow(
                this, dp, EliteUiComponents.ICON_POWER, EliteUiComponents.PAL_ROSE,
                "Меню питания", "Повторное удержание для выключения",
                GeminiPowerService.PREF_DOUBLE_POWER_MENU, true, true));
        sheetSwitches.addView(ModernShellRenderer.createChromaticSwitchRow(
                this, dp, EliteUiComponents.ICON_VIEWFINDER, EliteUiComponents.PAL_AMETHYST,
                "Перехват " + RomProfile.getTouchAssistantName(this),
                "Глобальный поиск вместо системного",
                GeminiPowerService.PREF_VTOUCH_CTS, true, true));
        sheetSwitches.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_DOUBLE_PRESS, EliteUiComponents.PAL_INDIGO,
                "Клавиша питания " + RomProfile.getOsShortLabel(this),
                "Системные параметры кнопки",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        RomProfile.openPowerKeySettings(InfoActivity.this);
                    }
                }
        ));
        sheetSwitches.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_VOICE_WAVE,
                EliteUiComponents.PAL_INDIGO,
                "Голос " + RomProfile.getVoiceAssistantName(this),
                "Клавиша и пробуждение " + RomProfile.getOsShortLabel(this),
                RomProfile.isOriginOs(this),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (!RomProfile.openVoiceWakeupSettings(InfoActivity.this)) {
                            showObsidianBanner("Откройте настройки ассистента вручную", false);
                        }
                    }
                }
        ));
        if (RomProfile.isOriginOs(this)) {
            sheetSwitches.addView(ModernShellRenderer.createChromaticSheetNavRow(
                    this, dp,
                    EliteUiComponents.ICON_POWER,
                    EliteUiComponents.PAL_EMERALD,
                    "BlueLM · Кнопка питания (X300 Pro / X500 Pro Max)",
                    "Авто-включение «Using the power button» (кнопка слева)",
                    false,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            HapticEngine.playClick(InfoActivity.this, v);
                            BlueLmPowerWakeupEngine.startAutoEnable(InfoActivity.this, null);
                        }
                    }
            ));
        }
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_SLIDERS, EliteUiComponents.PAL_SAPPHIRE,
                "Дополнительно", "Вибрация, озвучка и системные кнопки", false, sheetSwitches));
        View tileQsGemini = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_TILE, EliteUiComponents.PAL_EMERALD,
                "Голосовой ИИ", "Вызов голосом из шторки", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(GeminiTileService.class, "Голосовой ИИ"); }
                });
        View tileQsCts = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_SEARCH_LENS, EliteUiComponents.PAL_SAPPHIRE,
                "Поиск экрана", "Circle to Search в шторке", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(CircleTileService.class, "Поиск по экрану"); }
                });
        View tileQsAskScreen = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_SCREEN_ASK, EliteUiComponents.PAL_AMETHYST,
                "Спросить экран", "Скриншот сразу в ИИ", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(AskScreenTileService.class, "Спросить экран"); }
                });
        View tileQsDns = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_DNS_SHIELD, EliteUiComponents.PAL_CYAN,
                "Частный DNS", "Авто ↔ Яндекс / Свой DoT", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(DnsToggleTileService.class, "Частный DNS"); }
                });
        View tileQsCaffeine = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_DISPLAY_AMOLED, EliteUiComponents.PAL_AMBER,
                "Кофеин 30 мин", "Не гасить экран из шторки", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(CaffeineTileService.class, "Кофеин"); }
                });
        View tileQsMaster = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_POWER, EliteUiComponents.PAL_CORAL,
                "Пауза / Вкл", "Стоп сенсоров в 1 клик", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(MasterToggleTileService.class, "KaiAssist · Пауза"); }
                });
        View tileQsMobileNet = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_RADIO_5G, EliteUiComponents.PAL_INDIGO,
                "Сеть 3G / 4G", "Переключалка сети в шторке", new View.OnClickListener() {
                    @Override public void onClick(View v) { requestAddTile(MobileNetworkTileService.class, "Сеть 3G / 4G"); }
                });
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_TILE, EliteUiComponents.PAL_SAPPHIRE,
                "Плитки шторки", "Добавить быстрые действия", false,
                toolContent(BuildFlavor.IS_LITE
                        ? createCompactGrid2Col(tileQsGemini, tileQsCts, tileQsAskScreen, tileQsMaster, tileQsMobileNet)
                        : createCompactGrid2Col(tileQsGemini, tileQsCts, tileQsAskScreen,
                                tileQsDns, tileQsCaffeine, tileQsMaster, tileQsMobileNet))));

        sv.addView(page);
        return sv;
    }

    /**
     * TAB 3: Dedicated OriginOS Pro Lab — compact categorized hub for all Vivo / OriginOS power tools.
     */
    private View buildLabTab() {
        if (BuildFlavor.IS_LITE) {
            return buildLiteToolsTab();
        }
        if (modernShellActive) {
            return buildModernLabTab();
        }
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        page.addView(ModernShellRenderer.buildStyleStudioShowcaseCard(this, dp, true, REQUEST_PERSONALIZATION));
        // Compact Live Hardware Telemetry Bar (1 tap opens live Charging & Hardware Monitor)
        LinearLayout liveStrip = createMachinedSheet();
        liveStrip.setClickable(true);
        EliteUiComponents.attachPressPhysics(liveStrip, 0.98f);
        liveStrip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
            }
        });

        LinearLayout stripRow = new LinearLayout(this);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setPadding(dpInt(12), dpInt(14), dpInt(12), dpInt(14));

        tvLabBatVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Батарея", tvLabBatVal, null));
        stripRow.addView(createVerticalHairline());

        tvLabRamVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Свободно ОЗУ", tvLabRamVal, null));
        stripRow.addView(createVerticalHairline());

        tvLabHzVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Экран / DNS", tvLabHzVal, null));
        liveStrip.addView(stripRow);
        page.addView(liveStrip);

        // SECTION 1: Network, DNS & Push (collapsible)
        LinearLayout netClassicBox = new LinearLayout(this);
        netClassicBox.setOrientation(LinearLayout.VERTICAL);
        netClassicBox.addView(createPrivateDnsRow());

        View tileCloudDiag = createCompactTileCard(
                EliteUiComponents.ICON_CLOUD_DIAG,
                "Диагностика сети",
                "DNS / TLS / HTTPS аудит",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAiCloudDiagnosticsDialog(InfoActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                refreshLabMiniDashboard();
                            }
                        });
                    }
                }
        );
        View tileRadar = createCompactTileCard(
                EliteUiComponents.ICON_PING_RADAR,
                "Радар 443 + DoT",
                "TCP & порт 853 пинг",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showNetworkRadarDialog(InfoActivity.this);
                    }
                }
        );
        View tileAgps = createCompactTileCard(
                EliteUiComponents.ICON_GPS_SAT,
                "A-GPS и XTRA",
                "Спутники без Shizuku",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openAgpsDialogWithPermission();
                    }
                }
        );
        View tilePush = createCompactTileCard(
                EliteUiComponents.ICON_BELL_BOOST,
                "Пуши и права",
                "Любые прил. · фон и сеть",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showPushBoosterDialog(InfoActivity.this);
                    }
                }
        );
        netClassicBox.addView(toolContent(createCompactGrid2Col(
                tileCloudDiag, tileRadar,
                tileAgps, tilePush
        )));
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_DNS_SHIELD,
                "Сеть и уведомления",
                "Частный DNS, пуши, диагностика и GPS",
                false,
                netClassicBox
        ));

        // SECTION 2: Hardware, Display & OriginOS Tweak Grid (collapsible)

        View tileBattery = createCompactTileCard(
                EliteUiComponents.ICON_BATTERY_BOLT,
                "Зарядка + График",
                "USB-C Вт, пики, циклы",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
                    }
                }
        );
        View tileDisplay = createCompactTileCard(
                EliteUiComponents.ICON_SPEED_120,
                "120 Гц и DPI",
                "Анимации 0.5x, таймаут",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showDisplayTunerDialog(InfoActivity.this);
                    }
                }
        );
        View tileAmoled = createCompactTileCard(
                EliteUiComponents.ICON_DISPLAY_AMOLED,
                "AMOLED-тестер",
                "5% серый, ШИМ, битые px",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAmoledTesterDialog(InfoActivity.this);
                    }
                }
        );
        View tileTurbo = createCompactTileCard(
                EliteUiComponents.ICON_BROOM_TURBO,
                "Турбо-кэш и ART",
                "Trim Caches и dexopt",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showTurboCleanupDialog(InfoActivity.this);
                    }
                }
        );
        View tileHaptics = createCompactTileCard(
                EliteUiComponents.ICON_HAPTIC,
                "Студия X-Axis",
                "6 профилей вибромотора",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHapticsStudioDialog(InfoActivity.this);
                    }
                }
        );
        View tileMenus = createCompactTileCard(
                EliteUiComponents.ICON_RADIO_5G,
                "Скрытые меню 5G",
                "CIT, LTE/NR, питание",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHiddenMenusDialog(InfoActivity.this);
                    }
                }
        );
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_DISPLAY_AMOLED,
                "Железо, экран и тюнинг",
                "Зарядка, 120 Гц, AMOLED, кэш и прошивка",
                false,
                toolContent(FirmwareGuide.entry(this), createCompactGrid2Col(
                        tileBattery, tileDisplay,
                        tileAmoled, tileTurbo,
                        tileHaptics, tileMenus
                ))
        ));

        // SECTION 3: OriginOS Optimization & Anti-Brick Protection (collapsible)
        LinearLayout optSheet = new LinearLayout(this);
        optSheet.setOrientation(LinearLayout.VERTICAL);
        tvDebloatSub = new TextView(this);
        if (RomProfile.isOriginOs(this)) {
            optSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(this,dp,
                    EliteUiComponents.ICON_LAYERS,EliteUiComponents.PAL_SAPPHIRE,
                    "Региональные приложения","Удаление и отключение по одному",true,
                    v -> startActivity(new Intent(this,GlobalReviewActivity.class))));
            optSheet.addView(createRowDivider(dpInt(64)));
        }
        optSheet.addView(createDebloatNavRow());
        optSheet.addView(createRowDivider(dpInt(64)));
        tvBlacklistSub = new TextView(this);
        optSheet.addView(createBlacklistNavRow());
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_LOCK_SHIELD,
                "Приложения и очистка",
                "Региональные пакеты и исключения",
                false,
                optSheet
        ));

        // SECTION 4: 3D Atmosphere, Shell Skin & Glass Materials (collapsible)
        LinearLayout classicSwatchWrap = ModernShellRenderer.buildShellSwatchGrid(
                this, dp, new ModernShellRenderer.OnShellModeSelectedListener() {
                    @Override
                    public void onShellModeSelected(String mode) {
                        applyUiShellModeAndReload(mode);
                    }
                });
        LinearLayout.LayoutParams cswLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cswLp.setMargins(dpInt(10), dpInt(10), dpInt(10), dpInt(6));
        classicSwatchWrap.setLayoutParams(cswLp);

        LinearLayout styleContent = new LinearLayout(this);
        styleContent.setOrientation(LinearLayout.VERTICAL);
        styleContent.addView(classicSwatchWrap);
        styleContent.addView(createPersonalizationRow());
        styleContent.addView(createRowDivider(dpInt(16)));
        styleContent.addView(createThemeSelectorRow());
        styleContent.addView(createRowDivider(dpInt(16)));
        styleContent.addView(createGlassStudioRow());

        int curBg = getSavedBgTheme();
        int curGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        String themeLbl = getBgThemeDisplayName(curBg);
        String glassLbl = (curGlass == EliteUiComponents.GLASS_LIGHT) ? "Лёгкое"
                : (curGlass == EliteUiComponents.GLASS_CONTRAST ? "Контраст" : "Баланс");
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_PALETTE_GLASS,
                "Оформление",
                "Студия стиля · " + themeLbl + " · " + glassLbl,
                getIntent() != null && getIntent().getBooleanExtra(EXTRA_LAB_STYLE_OPEN, false),
                styleContent
        ));
        labStyleContent = styleContent;

        sv.addView(page);
        labScrollView = sv;
        attachScrollRestore(sv, getIntent() != null ? getIntent().getIntExtra(EXTRA_LAB_SCROLL_Y, 0) : 0);
        return sv;
    }

    private void attachScrollRestore(final ScrollView sv, final int restoreY) {
        if (restoreY <= 0 || sv == null) return;
        sv.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            private int tries = 0;
            @Override public void onGlobalLayout() {
                View child = sv.getChildAt(0);
                if (child != null && child.getHeight() > 0 && sv.getHeight() > 0) {
                    sv.scrollTo(0, restoreY);
                    if (sv.getScrollY() >= restoreY - 2 || ++tries > 6) {
                        sv.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    }
                }
            }
        });
    }

    private LinearLayout toolContent(View... children) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dpInt(10), dpInt(10), dpInt(10), dpInt(10));
        for (View child : children) content.addView(child);
        return content;
    }

    private View buildLiteToolsTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        // 1. Push & Permissions (Anti-Sleep)
        LinearLayout pushCard = createMachinedSheet();
        pushCard.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_BELL_BOOST, EliteUiComponents.PAL_AMBER,
                "Пуши и права (Анти-сон)",
                "Активные / Неактивные · Автозапуск и откат",
                true,
                v -> {
                    HapticEngine.playClick(InfoActivity.this, v);
                    OriginOsLabDialogs.showPushBoosterDialog(InfoActivity.this);
                }
        ));
        pushCard.addView(ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_VOICE_WAVE, EliteUiComponents.PAL_SAPPHIRE,
                "Инструменты", "Суперкарман · APK · RuStore · микрофон · фото", true,
                v -> startActivity(new Intent(this, DeviceToolsActivity.class))));
        pushCard.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_BELL_BOOST, EliteUiComponents.PAL_AMETHYST,
                "Счётчики на иконках",
                "Уведомления приложений и клонов",
                false,
                v -> {
                    HapticEngine.playClick(InfoActivity.this, v);
                    startActivity(new Intent(InfoActivity.this, IconBadgesActivity.class));
                }
        ));
        page.addView(pushCard);

        // 2. Debloat / Junk cleanup
        LinearLayout optSheet = new LinearLayout(this);
        optSheet.setOrientation(LinearLayout.VERTICAL);
        tvDebloatSub = new TextView(this);
        if (RomProfile.isOriginOs(this)) {
            optSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                    this, dp,
                    EliteUiComponents.ICON_LAYERS, EliteUiComponents.PAL_SAPPHIRE,
                    "Региональные приложения",
                    "Удаление и отключение по одному",
                    true,
                    v -> startActivity(new Intent(this, GlobalReviewActivity.class))
            ));
            optSheet.addView(createRowDivider(dpInt(64)));
        }
        optSheet.addView(createDebloatNavRow());
        optSheet.addView(createRowDivider(dpInt(64)));
        tvBlacklistSub = new TextView(this);
        optSheet.addView(createBlacklistNavRow());
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(
                this, dp,
                EliteUiComponents.ICON_BROOM_TURBO, EliteUiComponents.PAL_LIME,
                "Чистка от мусора",
                "Деблоат прошивки и исключения",
                true,
                optSheet,
                this::refreshAppAudit
        ));

        // 3. Compact system helpers (3G/4G, clock_seconds, Vivo offline AI models & BlueLM power button)
        LinearLayout quickSheet = createMachinedSheet();
        quickSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_RADIO_5G, EliteUiComponents.PAL_INDIGO,
                "Переключалка 3G / 4G",
                "Мобильная сеть и выбор режима (MobileNetworkActivity)",
                true,
                v -> {
                    HapticEngine.playClick(InfoActivity.this, v);
                    OriginOsTweaksEngine.launchHiddenMenu(InfoActivity.this, OriginOsTweaksEngine.MENU_MOBILE_NETWORK_3G_4G);
                }
        ));
        EliteUiComponents.PrecisionSwitchView swClockSec = new EliteUiComponents.PrecisionSwitchView(
                this, OriginOsTweaksEngine.isClockSecondsEnabled(this)
        );
        swClockSec.setOnToggleListener(checked -> {
            GeminiPowerService.performHaptic(InfoActivity.this);
            if (!OriginOsTweaksEngine.setClockSecondsEnabled(InfoActivity.this, checked)) {
                L10n.makeToast(InfoActivity.this, "Нужно право WRITE_SECURE_SETTINGS или Shizuku", Toast.LENGTH_LONG).show();
            }
        });
        quickSheet.addView(ModernShellRenderer.switchRow(
                this, dp,
                EliteUiComponents.ICON_DISPLAY_AMOLED, EliteUiComponents.PAL_CYAN,
                "Секунды в шторке",
                "Часы ЧЧ:ММ:СС (clock_seconds)",
                swClockSec,
                RomProfile.isOriginOs(this)
        ));
        if (RomProfile.isOriginOs(this)) {
            quickSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                    this, dp,
                    EliteUiComponents.ICON_POWER, EliteUiComponents.PAL_EMERALD,
                    "BlueLM · Кнопка питания (X300 Pro / X500 Pro Max)",
                    "Авто-включение «Using the power button»",
                    false,
                    v -> {
                        HapticEngine.playClick(InfoActivity.this, v);
                        BlueLmPowerWakeupEngine.startAutoEnable(InfoActivity.this, null);
                    }
            ));
        }
        page.addView(quickSheet);

        if (RomProfile.isOriginOs(this)) {
            LinearLayout vivoUnbanSheet = createMachinedSheet();
            addVivoUnbanRows(vivoUnbanSheet);
            page.addView(vivoUnbanSheet);
        }

        LinearLayout liteProSheet = createMachinedSheet();
        final LinearLayout liteProRow = ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_LOCK_SHIELD, EliteUiComponents.PAL_AMBER,
                "KaiAssist PRO · Доступ",
                ProLicenseManager.isProActive(this)
                        ? "PRO активен · безлимитный разбан и своя фраза"
                        : "Разбан ластика Vivo (без VPN) и своя фраза активации",
                false,
                v -> HapticEngine.playClick(InfoActivity.this, v)
        );
        View proClickRow = liteProRow.getChildAt(0);
        final TextView proSubTv = findSheetNavSubtitleTextView(liteProRow);
        if (proClickRow != null) {
            proClickRow.setOnClickListener(v -> {
                HapticEngine.playClick(InfoActivity.this, v);
                ProLicenseDialogs.showProLicenseDialog(InfoActivity.this, () -> {
                    if (proSubTv != null) {
                        proSubTv.setText(L10n.tr(ProLicenseManager.isProActive(InfoActivity.this)
                                ? "PRO активен · безлимитный разбан и своя фраза"
                                : "Разбан ластика Vivo (без VPN) и своя фраза активации"));
                    }
                });
            });
        }
        liteProSheet.addView(liteProRow);
        page.addView(liteProSheet);

        sv.addView(page);
        labScrollView = sv;
        return sv;
    }

    private View buildModernLabTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        ModernShellRenderer.StudioHeroRefs studio =
                ModernShellRenderer.buildModernAiStudioHeroCard(this, dp, this::refreshAiEraserUi);
        tvEraserBadge = studio.tvBadge;
        tvEraserStatusSub = studio.tvStatusSub;
        btnEraserKey = studio.btnKey;
        LinearLayout photoContent = new LinearLayout(this);
        photoContent.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        phLp.setMargins(dpInt(10), dpInt(10), dpInt(10), dpInt(10));
        studio.card.setLayoutParams(phLp);
        photoContent.addView(studio.card);
        if (RomProfile.isOriginOs(this)) {
            LinearLayout vivoUnbanSheet = createMachinedSheet();
            addVivoUnbanRows(vivoUnbanSheet);
            LinearLayout.LayoutParams vuLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            vuLp.setMargins(dpInt(10), 0, dpInt(10), dpInt(10));
            vivoUnbanSheet.setLayoutParams(vuLp);
            photoContent.addView(vivoUnbanSheet);
        }
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(
                this, dp, EliteUiComponents.ICON_PROMPT_SPARK, EliteUiComponents.PAL_ROSE,
                "Фотостудия AI", "Ластик, прохожие, блюр и замена фона", false, photoContent));

        LinearLayout swatchGrid = ModernShellRenderer.buildShellSwatchGrid(
                this, dp, new ModernShellRenderer.OnShellModeSelectedListener() {
                    @Override
                    public void onShellModeSelected(String mode) {
                        applyUiShellModeAndReload(mode);
                    }
                });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.setMargins(dpInt(10), dpInt(10), dpInt(10), dpInt(8));
        swatchGrid.setLayoutParams(swLp);

        LinearLayout styleContent = new LinearLayout(this);
        styleContent.setOrientation(LinearLayout.VERTICAL);
        LinearLayout studioCardInner = ModernShellRenderer.buildStyleStudioShowcaseCard(this, dp, false, REQUEST_PERSONALIZATION);
        LinearLayout.LayoutParams scInLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scInLp.setMargins(dpInt(10), dpInt(10), dpInt(10), dpInt(4));
        studioCardInner.setLayoutParams(scInLp);
        styleContent.addView(studioCardInner);
        styleContent.addView(swatchGrid);
        styleContent.addView(createThemeSelectorRow());
        styleContent.addView(createRowDivider(dpInt(16)));
        styleContent.addView(createGlassStudioRow());

        int curBg = getSavedBgTheme();
        int curGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        String themeLbl = getBgThemeDisplayName(curBg);
        String glassLbl = (curGlass == EliteUiComponents.GLASS_LIGHT) ? "Лёгкое"
                : (curGlass == EliteUiComponents.GLASS_CONTRAST ? "Контраст" : "Баланс");
        LinearLayout styleCollapsible = ModernShellRenderer.createChromaticCollapsibleSheet(
                this, dp, EliteUiComponents.ICON_PALETTE_GLASS, EliteUiComponents.PAL_AMETHYST,
                "Оформление",
                "Студия стиля · " + themeLbl + " · " + glassLbl,
                getIntent() != null && getIntent().getBooleanExtra(EXTRA_LAB_STYLE_OPEN, false), styleContent);
        labStyleContent = styleContent;
        if (styleCollapsible.getTag() instanceof TextView) {
            tvStyleSheetSub = (TextView) styleCollapsible.getTag();
        }
        page.addView(styleCollapsible);

        // SECTION 2: Interactive Live Hardware Telemetry HUD (1 tap opens live Charging & Hardware Monitor)
        LinearLayout liveStrip = new LinearLayout(this);
        liveStrip.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                liveStrip, dp, EliteUiComponents.COL_CARD_RADIUS_DP,
                EliteUiComponents.PAL_CYAN[2], 0.50f, 0.0f, 0.22f);
        liveStrip.setClickable(true);
        EliteUiComponents.attachPressPhysics(liveStrip, 0.97f);
        liveStrip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
            }
        });
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lsLp.setMargins(0, dpInt(2), 0, dpInt(4));
        liveStrip.setLayoutParams(lsLp);

        LinearLayout stripRow = new LinearLayout(this);
        stripRow.setOrientation(LinearLayout.HORIZONTAL);
        stripRow.setPadding(dpInt(12), dpInt(14), dpInt(12), dpInt(14));
        tvLabBatVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Батарея", tvLabBatVal, null));
        stripRow.addView(createVerticalHairline());
        tvLabRamVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Свободно ОЗУ", tvLabRamVal, null));
        stripRow.addView(createVerticalHairline());
        tvLabHzVal = new TextView(this);
        stripRow.addView(createTelemetryCell("Экран / DNS", tvLabHzVal, null));
        liveStrip.addView(stripRow);

        View tileCloudDiag = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_CLOUD_DIAG, EliteUiComponents.PAL_SAPPHIRE,
                "Диагностика сети", "DNS, TLS и HTTPS", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAiCloudDiagnosticsDialog(InfoActivity.this, new Runnable() {
                            @Override public void run() { refreshLabMiniDashboard(); }
                        });
                    }
                });
        View tileRadar = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_PING_RADAR, EliteUiComponents.PAL_CYAN,
                "Проверка портов", "HTTPS и DNS over TLS", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showNetworkRadarDialog(InfoActivity.this);
                    }
                });
        View tileAgps = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_GPS_SAT, EliteUiComponents.PAL_EMERALD,
                "A-GPS и XTRA", "Спутники без Shizuku", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openAgpsDialogWithPermission();
                    }
                });
        View tilePush = ModernShellRenderer.createChromaticTileCard(
                this, dp, EliteUiComponents.ICON_BELL_BOOST, EliteUiComponents.PAL_AMBER,
                "Пуши и права",
                "Любые прил. · фон и сеть",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showPushBoosterDialog(InfoActivity.this);
                    }
                });
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_DNS_SHIELD, EliteUiComponents.PAL_SAPPHIRE,
                "Сеть и уведомления", "Частный DNS, диагностика и GPS", false,
                toolContent(createPrivateDnsRow(), createCompactGrid2Col(tileCloudDiag, tileRadar, tileAgps, tilePush))));
        View tileBattery = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_BATTERY_BOLT, EliteUiComponents.PAL_AMBER,
                "Зарядка и батарея", "Мощность и график", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showBatteryHardwareDialog(InfoActivity.this);
                    }
                });
        View tileDisplay = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_SPEED_120, EliteUiComponents.PAL_SAPPHIRE,
                "Экран и анимации", "Частота и масштаб", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showDisplayTunerDialog(InfoActivity.this);
                    }
                });
        View tileAmoled = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_DISPLAY_AMOLED, EliteUiComponents.PAL_ROSE,
                "AMOLED-тестер", "5% серый, ШИМ, битые px", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showAmoledTesterDialog(InfoActivity.this);
                    }
                });
        View tileTurbo = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_BROOM_TURBO, EliteUiComponents.PAL_LIME,
                "Турбо-кэш и ART", "Trim Caches и dexopt", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showTurboCleanupDialog(InfoActivity.this);
                    }
                });
        View tileHaptics = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_HAPTIC, EliteUiComponents.PAL_CORAL,
                "Вибрация", "Проверка отклика", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHapticsStudioDialog(InfoActivity.this);
                    }
                });
        View tileMenus = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_RADIO_5G, EliteUiComponents.PAL_INDIGO,
                "Скрытые меню 5G", "CIT, LTE/NR, питание", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showHiddenMenusDialog(InfoActivity.this);
                    }
                });
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_DISPLAY_AMOLED, EliteUiComponents.PAL_SAPPHIRE,
                "Устройство", "Экран, батарея, прошивка и вибрация", false,
                toolContent(liveStrip, FirmwareGuide.entry(this),
                        createCompactGrid2Col(tileBattery, tileDisplay, tileAmoled, tileTurbo, tileHaptics, tileMenus))));

        LinearLayout optSheet = new LinearLayout(this);
        optSheet.setOrientation(LinearLayout.VERTICAL);
        tvDebloatSub = new TextView(this);
        if (RomProfile.isOriginOs(this)) {
            optSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(this,dp,
                    EliteUiComponents.ICON_LAYERS,EliteUiComponents.PAL_SAPPHIRE,
                    "Региональные приложения","Удаление и отключение по одному",true,
                    v -> startActivity(new Intent(this,GlobalReviewActivity.class))));
            optSheet.addView(createRowDivider(dpInt(64)));
        }
        optSheet.addView(createDebloatNavRow());
        optSheet.addView(createRowDivider(dpInt(68)));
        tvBlacklistSub = new TextView(this);
        optSheet.addView(createBlacklistNavRow());
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_LOCK_SHIELD, EliteUiComponents.PAL_SAPPHIRE,
                "Приложения", "Отключение приложений и исключения", false, optSheet, this::refreshAppAudit));

        sv.addView(page);
        labScrollView = sv;
        final int restoreY = getIntent() != null ? getIntent().getIntExtra(EXTRA_LAB_SCROLL_Y, 0) : 0;
        if (restoreY > 0) {
            sv.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                private int tries = 0;
                @Override public void onGlobalLayout() {
                    View child = labScrollView.getChildAt(0);
                    if (child != null && child.getHeight() > 0 && labScrollView.getHeight() > 0) {
                        labScrollView.scrollTo(0, restoreY);
                        if (labScrollView.getScrollY() >= restoreY - 2 || ++tries > 6) {
                            labScrollView.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        }
                    }
                }
            });
        }
        return sv;
    }

    private View buildColorOsA11yAlertBanner() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(14), dpInt(12), dpInt(14), dpInt(12));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 16f, 0xCC1E1610, 0xCC140F0B,
                0x66FBBF24, 0x26FFFFFF, 0x16FFFFFF
        ));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(12));
        card.setLayoutParams(lp);
        card.setVisibility(View.GONE);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Служба жестов остановлена ColorOS");
        tvTitle.setTextSize(13.2f);
        tvTitle.setTypeface(AppTypography.semiBold(this));
        tvTitle.setTextColor(EliteUiComponents.COL_LED_AMBER);
        card.addView(tvTitle);

        tvColorOsA11yHint = new TextView(this);
        tvColorOsA11yHint.setText("Чек-лист: 1) Блокировка в недавних (замок) · 2) Батарея → Без ограничений (разрешить фон).");
        tvColorOsA11yHint.setTextSize(11.6f);
        tvColorOsA11yHint.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvColorOsA11yHint.setPadding(0, dpInt(4), 0, dpInt(9));
        card.addView(tvColorOsA11yHint);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        btnColorOsRestoreA11y = new TextView(this);
        btnColorOsRestoreA11y.setText("Восстановить службу");
        btnColorOsRestoreA11y.setTextSize(12f);
        btnColorOsRestoreA11y.setTypeface(AppTypography.semiBold(this));
        btnColorOsRestoreA11y.setTextColor(0xFF0A0D14);
        btnColorOsRestoreA11y.setPadding(dpInt(13), dpInt(7), dpInt(13), dpInt(7));
        GradientDrawable primBg = new GradientDrawable();
        primBg.setColor(EliteUiComponents.COL_LED_AMBER);
        primBg.setCornerRadius(dpInt(10));
        btnColorOsRestoreA11y.setBackground(primBg);
        btnColorOsRestoreA11y.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                boolean hasWsec = checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                        == PackageManager.PERMISSION_GRANTED;
                if (hasWsec) {
                    TriggerActivity.healAccessibilityIfDeadAsync(InfoActivity.this, true);
                    showObsidianBanner("Восстанавливаю службу жестов...", true);
                    binderRetryHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                updateStatusIndicators();
                            }
                        }
                    }, 750L);
                } else {
                    openAccessibilitySettings();
                }
            }
        });
        btnRow.addView(btnColorOsRestoreA11y);

        TextView btnBat = new TextView(this);
        btnBat.setText("Батарея ↗");
        btnBat.setTextSize(11.6f);
        btnBat.setTypeface(AppTypography.medium());
        btnBat.setTextColor(EliteUiComponents.COL_INK);
        btnBat.setPadding(dpInt(12), dpInt(7), dpInt(12), dpInt(7));
        GradientDrawable secBg = new GradientDrawable();
        secBg.setColor(0x22FFFFFF);
        secBg.setCornerRadius(dpInt(10));
        btnBat.setBackground(secBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bLp.setMargins(dpInt(8), 0, 0, 0);
        btnBat.setLayoutParams(bLp);
        btnBat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                try {
                    Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(details);
                } catch (Throwable ignored) {
                    openAccessibilitySettings();
                }
            }
        });
        btnRow.addView(btnBat);

        card.addView(btnRow);
        colorOsA11yBanner = card;
        return card;
    }

    private void refreshWalletDisabledAsync() {
        if (walletCheckInFlight) {
            return;
        }
        walletCheckInFlight = true;
        final Context appCtx = getApplicationContext();
        UI_BG_EXEC.execute(new Runnable() {
            @Override
            public void run() {
                final boolean disabled;
                try {
                    disabled = OriginOsTweaksEngine.isAnyPowerWalletPackageDisabled(appCtx);
                } catch (Throwable ignored) {
                    walletCheckInFlight = false;
                    return;
                }
                cachedWalletDisabled = disabled;
                walletCheckInFlight = false;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed() || tvPowerCtsDiagStatus == null) {
                            return;
                        }
                        tvPowerCtsDiagStatus.setText(disabled
                                ? "Внимание: Wallet/QuickPay отключён — нажмите «Починить Wallet»"
                                : GeminiPowerService.getLastCtsDiagnosticSummary());
                        tvPowerCtsDiagStatus.setTextColor(disabled
                                ? EliteUiComponents.COL_LED_AMBER
                                : EliteUiComponents.COL_PLATINUM);
                    }
                });
            }
        });
    }

    private void refreshLabMiniDashboard() {
        if (modernShellActive && currentTab != 2) return;
        if (tvLabBatVal == null || tvLabRamVal == null || tvLabHzVal == null || labSnapshotInFlight) {
            return;
        }
        labSnapshotInFlight = true;
        final Context appCtx = getApplicationContext();
        UI_BG_EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final OriginOsTweaksEngine.HardwareSnapshot s = OriginOsTweaksEngine.readHardwareSnapshot(appCtx);
                    final int dnsPreset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(appCtx);
                    final String dnsLabel = OriginOsTweaksEngine.getCurrentPrivateDnsLabel(appCtx);
                    final String dnsTag = (dnsPreset == OriginOsTweaksEngine.DNS_OFF) ? "Выкл"
                            : (dnsPreset == OriginOsTweaksEngine.DNS_YANDEX ? "Яндекс"
                            : (dnsPreset == OriginOsTweaksEngine.DNS_YANDEX_SAFE ? "Яндекс+"
                            : (dnsPreset == OriginOsTweaksEngine.DNS_CUSTOM ? "Свой" : "Авто")));
                    final int barTarget = (dnsPreset == OriginOsTweaksEngine.DNS_CUSTOM) ? -1 : dnsPreset;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            try {
                                if (tvLabBatVal != null) {
                                    tvLabBatVal.setText(String.format(Locale.US, "%d%% · %.1f°", s.batteryLevel, s.batteryTempC));
                                }
                                if (tvLabRamVal != null) {
                                    tvLabRamVal.setText(L10n.tr(String.format(Locale.US, "%.1f ГБ", s.ramFreeGb)));
                                }
                                if (tvLabHzVal != null) {
                                    tvLabHzVal.setText(L10n.tr(s.refreshRateHz + " Гц · " + dnsTag));
                                }
                                if (tvPrivateDnsCur != null) {
                                    tvPrivateDnsCur.setText(L10n.tr("Текущий: " + dnsLabel));
                                }
                                if (dnsPresetBar != null && dnsPresetBar.getSelectedIndex() != barTarget) {
                                    dnsPresetBar.setSelectedIndex(barTarget, true);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                } catch (Throwable ignored) {
                } finally {
                    labSnapshotInFlight = false;
                }
            }
        });
    }

    /**
     * TAB 4: Compact System Privileges, Shizuku, Backup/Diagnostics, OTA & OriginOS Keys
     */
    private View buildSystemTab() {
        if (modernShellActive) {
            return buildModernSystemTab();
        }
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        page.addView(createSectionCaption("Shizuku и быстрый старт"));

        LinearLayout shizukuSheet = createMachinedSheet();
        LinearLayout privHeader = new LinearLayout(this);
        privHeader.setOrientation(LinearLayout.HORIZONTAL);
        privHeader.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        secureDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        tvSecureState = new TextView(this);
        privHeader.addView(createTelemetryCell("Системная запись", tvSecureState, secureDot));
        privHeader.addView(createVerticalHairline());

        shizukuDot = createLedDot(EliteUiComponents.COL_SECONDARY);
        tvShizukuState = new TextView(this);
        privHeader.addView(createTelemetryCell("Сервер Shizuku", tvShizukuState, shizukuDot));
        shizukuSheet.addView(privHeader);

        shizukuActionSlot = new LinearLayout(this);
        shizukuActionSlot.setOrientation(LinearLayout.VERTICAL);
        shizukuSheet.addView(shizukuActionSlot);
        page.addView(shizukuSheet);

        tvSystemGuideSub = new TextView(this);
        View tileGuide = createCompactTileCard(
                EliteUiComponents.ICON_BOOK_GUIDE,
                "Мастер " + RomProfile.getOsShortLabel(this),
                "Проверка прав и 3 способа CTS",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openSetupGuide(SetupGuideDialog.TAB_STEPS);
                    }
                }
        );
        View tileScript = createCompactTileCard(
                EliteUiComponents.ICON_TERMINAL_BOLT,
                "ПК / ADB-скрипт",
                "Setup_Gemini_OriginOS.bat",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openSetupGuide(SetupGuideDialog.TAB_SCRIPT);
                    }
                }
        );
        page.addView(createCompactGrid2Col(tileGuide, tileScript));

        // Anti-Sleep & Background Resilience Sheet (collapsible)
        String osNameSys = RomProfile.getOsShortLabel(this);
        LinearLayout antiSleepSheet = new LinearLayout(this);
        antiSleepSheet.setOrientation(LinearLayout.VERTICAL);

        LinearLayout shieldRow = new LinearLayout(this);
        shieldRow.setOrientation(LinearLayout.HORIZONTAL);
        shieldRow.setGravity(Gravity.CENTER_VERTICAL);
        shieldRow.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        shieldRow.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_LOCK_SHIELD, 34, true));

        LinearLayout shieldCol = new LinearLayout(this);
        shieldCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        shLp.setMargins(dpInt(14), 0, dpInt(10), 0);
        shieldCol.setLayoutParams(shLp);

        TextView tvShieldTitle = new TextView(this);
        tvShieldTitle.setText("Щит от выгрузки (" + RomProfile.getOsShortLabel(this) + " " + getShortKillerLabel() + ")");
        AppTypography.applyRowTitle(tvShieldTitle);
        shieldCol.addView(tvShieldTitle);

        tvKeepAliveShieldSub = new TextView(this);
        tvKeepAliveShieldSub.setText(GeminiPowerService.isKeepAliveShieldEnabled(this)
                ? "Включён · удерживает службу от сна (уведомление тихое, канал можно скрыть)"
                : "Выключен · включите, если система усыпляет жесты или кнопку питания");
        AppTypography.applyBody(tvKeepAliveShieldSub);
        tvKeepAliveShieldSub.setPadding(0, dpInt(2), 0, 0);
        shieldCol.addView(tvKeepAliveShieldSub);
        shieldRow.addView(shieldCol);

        swKeepAliveShield = new EliteUiComponents.PrecisionSwitchView(
                this, GeminiPowerService.isKeepAliveShieldEnabled(this)
        );
        swKeepAliveShield.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                HapticEngine.playClick(InfoActivity.this);
                GeminiPowerService.setKeepAliveShieldEnabled(InfoActivity.this, checked);
                updateStatusIndicators();
                showObsidianBanner(
                        checked ? "Щит от сна активирован" : "Щит от сна отключён",
                        checked
                );
            }
        });
        shieldRow.addView(swKeepAliveShield);
        shieldRow.setClickable(true);
        shieldRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !swKeepAliveShield.isChecked();
                swKeepAliveShield.setChecked(next, true);
                HapticEngine.playClick(InfoActivity.this, v);
                GeminiPowerService.setKeepAliveShieldEnabled(InfoActivity.this, next);
                updateStatusIndicators();
                showObsidianBanner(
                        next ? "Щит от сна активирован" : "Щит от сна отключён",
                        next
                );
            }
        });
        antiSleepSheet.addView(shieldRow);
        antiSleepSheet.addView(createRowDivider(dpInt(64)));

        LinearLayout batRow = new LinearLayout(this);
        batRow.setOrientation(LinearLayout.HORIZONTAL);
        batRow.setGravity(Gravity.CENTER_VERTICAL);
        batRow.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        batRow.setClickable(true);
        batRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                RomProfile.requestIgnoreBatteryOptimizations(InfoActivity.this);
            }
        });
        batRow.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BATTERY_BOLT, 34, false));

        LinearLayout batCol = new LinearLayout(this);
        batCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        batLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        batCol.setLayoutParams(batLp);

        TextView tvBatTitle = new TextView(this);
        tvBatTitle.setText("Батарея без ограничений и автозапуск");
        AppTypography.applyRowTitle(tvBatTitle);
        batCol.addView(tvBatTitle);

        tvBatteryOptSub = new TextView(this);
        tvBatteryOptSub.setText(RomProfile.isIgnoringBatteryOptimizations(this)
                ? "Doze отключён ✓ · тапните для проверки автозапуска " + osNameSys
                : "Ограничено системой — нажмите, чтобы разрешить фоновую работу");
        AppTypography.applyBody(tvBatteryOptSub);
        tvBatteryOptSub.setPadding(0, dpInt(2), 0, 0);
        batCol.addView(tvBatteryOptSub);
        batRow.addView(batCol);

        TextView batChev = new TextView(this);
        batChev.setText("›");
        batChev.setTextSize(20f);
        batChev.setTextColor(EliteUiComponents.COL_TERTIARY);
        batRow.addView(batChev);
        antiSleepSheet.addView(batRow);
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_BATTERY_BOLT,
                "Анти-сон и защита службы",
                "Щит от выгрузки и батарея " + osNameSys,
                false,
                antiSleepSheet
        ));

        String shortCurVer = AppUpdateManager.getShortCurrentVersion(this);
        final String supportCode = TelemetryHelper.getSupportCode(this);
        LinearLayout updateSheet = new LinearLayout(this);
        updateSheet.setOrientation(LinearLayout.VERTICAL);
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_INFO_STUDIO,
                "ID поддержки: " + supportCode,
                "Нажмите, чтобы скопировать ID и отправить разработчику при баге",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        SettingsBackupHelper.copyToClipboard(InfoActivity.this, "Support ID", supportCode);
                        L10n.makeToast(
                                InfoActivity.this,
                                "ID поддержки " + supportCode + " скопирован — назовите его разработчику",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }
        ));
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_READINESS_SHIELD,
                "Доктор Gemini и журнал",
                "6 проверок в реальном времени, авто-ремонт и лог триггеров",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        GeminiDoctorDialog.show(InfoActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                updateStatusIndicators();
                                refreshLabMiniDashboard();
                            }
                        });
                    }
                }
        ));
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_EXPORT,
                "Отчёт 4PDA и профиль JSON",
                "Копировать диагностику (с Support ID) или бэкап настроек",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showBackupRestoreDialog(InfoActivity.this, new Runnable() {
                            @Override
                            public void run() {
                                updateStatusIndicators();
                                refreshLabMiniDashboard();
                            }
                        });
                    }
                }
        ));
        tvUpdateTitle = new TextView(this);
        tvUpdateSub = new TextView(this);
        updateSheet.addView(createUpdateCheckRow());
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createLanguageRow());
        updateSheet.addView(createRowDivider(dpInt(16)));
        updateSheet.addView(createAutoUpdateToggleRow());
        updateSheet.addView(createRowDivider(dpInt(64)));
        if (!BuildFlavor.IS_LITE) updateSheet.addView(createTelemetryConsentToggleRow());
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createUpdateNotifCheckRow());
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_OTA_LIVE,
                "Telegram-канал KAI Studio",
                "t.me/kaiStudi · Обновления, советы OPPO/Vivo и поддержка — вступить ↗",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        InfoModalsHelper.openTelegramChannel(InfoActivity.this);
                    }
                }
        ));
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_INFO_STUDIO,
                "Что нового в v" + shortCurVer,
                "Список изменений релиза",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        InfoModalsHelper.showWhatsNewDialog(InfoActivity.this);
                    }
                }
        ));
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_LOCK_SHIELD,
                "Соглашение и согласие ПДн (152-ФЗ)",
                "Условия (AS IS), отдельное согласие на телеметрию и Support ID",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        showLegalConsentDialog(true);
                    }
                }
        ));
        updateSheet.addView(createRowDivider(dpInt(64)));
        updateSheet.addView(createSheetNavRow(
                EliteUiComponents.ICON_BOOK_GUIDE,
                "Лицензии ПО и товарные знаки",
                "Apache 2.0, MIT, CreativeML OpenRAIL-M и правообладатели",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        LegalDialogs.showOpenSourceLicensesDialog(InfoActivity.this);
                    }
                }
        ));
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_INFO_STUDIO,
                "Диагностика, язык и OTA",
                "Версия " + shortCurVer + " · Доктор Gemini и бэкап",
                false,
                updateSheet
        ));

        View permGoogle = createCompactTileCard(
                EliteUiComponents.ICON_LOCK_SHIELD,
                "Google на локскрине",
                "Оверлей поверх пароля",
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions("com.google.android.googlequicksearchbox");
                    }
                }
        );
        View permApp = createCompactTileCard(
                EliteUiComponents.ICON_LAYERS,
                "Фон KaiAssist",
                "Автозапуск и окна из фона",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOriginPermissions(getPackageName());
                    }
                }
        );
        View permA11y = createCompactTileCard(
                EliteUiComponents.ICON_SLIDERS,
                "Спец. возможности",
                "Служба перехвата питания",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAccessibilitySettings();
                    }
                }
        );
        View permUnblock = createCompactTileCard(
                EliteUiComponents.ICON_TERMINAL_BOLT,
                "Снять блок (⋮)",
                "Разрешить спец. настройки APK",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            showObsidianBanner("Нажмите ⋮ сверху → «Разрешить ограниченные настройки»", true);
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Throwable ignored) {
                        }
                    }
                }
        );
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_SLIDERS,
                "Системные разрешения",
                "Спецвозможности, Google и снятие блока (4)",
                false,
                toolContent(createCompactGrid2Col(
                        permGoogle, permApp,
                        permA11y, permUnblock
                ))
        ));

        String osShort = RomProfile.getOsShortLabel(this);
        String voiceAssist = RomProfile.getVoiceAssistantName(this);

        LinearLayout specContent = new LinearLayout(this);
        specContent.setOrientation(LinearLayout.VERTICAL);
        specContent.addView(createSpecKeyValRow("Удержание питания 0,5 с", voiceAssist, true));
        specContent.addView(createSpecKeyValRow("Двойной тап по крышке", "KaiAssist", true));
        specContent.addView(createSheetNavRow(
                EliteUiComponents.ICON_GEAR,
                "Открыть настройки системы",
                "Кнопки, жесты и спец. возможности",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        RomProfile.openPowerKeySettings(InfoActivity.this);
                    }
                }
        ));
        page.addView(createCollapsibleSheet(
                EliteUiComponents.ICON_GEAR,
                "Клавиши " + osShort + " и настройки",
                voiceAssist + " (0,5 с) · Тап крышки",
                false,
                specContent
        ));

        View authorSupport = AuthorSupport.createCard(this, dp, false);
        if (authorSupport != null) page.addView(authorSupport);

        // Clean borderless colophon on canvas
        LinearLayout colophon = new LinearLayout(this);
        colophon.setOrientation(LinearLayout.VERTICAL);
        colophon.setGravity(Gravity.CENTER_HORIZONTAL);
        colophon.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(8));
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        colLp.setMargins(0, dpInt(6), 0, dpInt(6));
        colophon.setLayoutParams(colLp);

        String appVerShort = AppUpdateManager.getShortCurrentVersion(this);
        TextView tvCol = new TextView(this);
        tvCol.setText("KAI Studio · Версия " + appVerShort + "\nНезависимая утилита · Не аффилировано с Google LLC и Vivo");
        AppTypography.applyCaption(tvCol);
        tvCol.setTextSize(11f);
        tvCol.setLineSpacing(dpInt(2), 1f);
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
        systemScrollView = sv;
        attachScrollRestore(sv, getIntent() != null ? getIntent().getIntExtra(EXTRA_SYS_SCROLL_Y, 0) : 0);
        return sv;
    }

    private View buildModernSystemTab() {
        ScrollView sv = createCleanScrollView();
        LinearLayout page = createStageColumn();

        String shortCurVer = AppUpdateManager.getShortCurrentVersion(this);
        final String supportCode = TelemetryHelper.getSupportCode(this);
        String osNameSys = RomProfile.getOsShortLabel(this);

        // 1. LUXURY DEVICE PASSPORT HERO CARD (KaiAssist + Titanium Version Badge + Support ID + Status Row)
        LinearLayout heroSys = new LinearLayout(this);
        heroSys.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.BentoAtmosphereDrawable.attach(
                heroSys, dp, EliteUiComponents.COL_HERO_RADIUS_DP,
                EliteUiComponents.PAL_EMERALD[2], 0.88f, 0.14f, 0.18f);
        LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hsLp.setMargins(0, dpInt(4), 0, dpInt(14));
        heroSys.setLayoutParams(hsLp);

        LinearLayout idBanner = new LinearLayout(this);
        idBanner.setOrientation(LinearLayout.HORIZONTAL);
        idBanner.setGravity(Gravity.CENTER_VERTICAL);
        idBanner.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(15));

        LinearLayout verCol = new LinearLayout(this);
        verCol.setOrientation(LinearLayout.VERTICAL);
        verCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvSysTitle = new TextView(this);
        tvSysTitle.setText("KaiAssist");
        tvSysTitle.setTextSize(21f);
        tvSysTitle.setTypeface(AppTypography.bold(this));
        tvSysTitle.setLetterSpacing(-0.025f);
        tvSysTitle.setTextColor(EliteUiComponents.COL_INK);
        tvSysTitle.setSingleLine(true);
        titleRow.addView(tvSysTitle);

        TextView tvVerBadge = new TextView(this);
        tvVerBadge.setText(shortCurVer);
        tvVerBadge.setTextSize(10.5f);
        tvVerBadge.setTypeface(AppTypography.monoSemiBold(this));
        tvVerBadge.setTextColor(0xE8D8E0F0);
        tvVerBadge.setPadding(dpInt(7), dpInt(2), dpInt(7), dpInt(2));
        GradientDrawable vbBg = new GradientDrawable();
        vbBg.setCornerRadius(dpInt(99));
        vbBg.setColor(0x1CFFFFFF);
        vbBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x26FFFFFF);
        tvVerBadge.setBackground(vbBg);
        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vbLp.setMargins(dpInt(8), 0, 0, 0);
        tvVerBadge.setLayoutParams(vbLp);
        titleRow.addView(tvVerBadge);
        verCol.addView(titleRow);

        tvSysRomDriver = new TextView(this);
        tvSysRomDriver.setText(formatSystemDriverPassportLine());
        tvSysRomDriver.setTextSize(11.4f);
        tvSysRomDriver.setTypeface(AppTypography.regular(this));
        tvSysRomDriver.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvSysRomDriver.setSingleLine(true);
        tvSysRomDriver.setEllipsize(TextUtils.TruncateAt.END);
        tvSysRomDriver.setPadding(0, dpInt(3), 0, 0);
        verCol.addView(tvSysRomDriver);
        idBanner.addView(verCol);

        idBanner.addView(ModernShellRenderer.createSupportIdCopyPill(this, dp, supportCode, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                SettingsBackupHelper.copyToClipboard(InfoActivity.this, "Support ID", supportCode);
                showObsidianBanner("ID " + supportCode + " скопирован", true);
            }
        }));
        heroSys.addView(idBanner);
        heroSys.addView(createRowDivider(dpInt(18)));

        LinearLayout privHeader = new LinearLayout(this);
        privHeader.setOrientation(LinearLayout.HORIZONTAL);
        privHeader.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        secureDot = createLedDot(EliteUiComponents.COL_LED_GREEN);
        tvSecureState = new TextView(this);
        privHeader.addView(createTelemetryCell("Системные права", tvSecureState, secureDot));
        privHeader.addView(createVerticalHairline());
        shizukuDot = createLedDot(EliteUiComponents.COL_SECONDARY);
        tvShizukuState = new TextView(this);
        privHeader.addView(createTelemetryCell("Shizuku", tvShizukuState, shizukuDot));
        heroSys.addView(privHeader);

        shizukuActionSlot = new LinearLayout(this);
        shizukuActionSlot.setOrientation(LinearLayout.VERTICAL);
        heroSys.addView(shizukuActionSlot);
        page.addView(heroSys);


        LinearLayout maintenanceSheet = createMachinedSheet();
        LinearLayout otaRow = ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_DOWNLOAD_UPDATE, EliteUiComponents.PAL_INDIGO,
                "Обновления OTA", "Версия " + shortCurVer, true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        if (latestUpdateInfo != null && latestUpdateInfo.updateAvailable) {
                            openUpdateDialog(latestUpdateInfo);
                        } else {
                            checkUpdatesAndApplyUi(true);
                        }
                    }
                });
        tvUpdateTitle = findTitleTextView(otaRow);
        tvUpdateSub = findSubtitleTextView(otaRow);
        maintenanceSheet.addView(otaRow);
        maintenanceSheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_EXPORT, EliteUiComponents.PAL_LIME,
                "Резервная копия", "Сохранить и восстановить", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        OriginOsLabDialogs.showBackupRestoreDialog(InfoActivity.this, new Runnable() {
                            @Override public void run() {
                                updateStatusIndicators();
                                refreshLabMiniDashboard();
                            }
                        });
                    }
                }));
        page.addView(maintenanceSheet);
        LinearLayout antiSleepSheet = new LinearLayout(this);
        antiSleepSheet.setOrientation(LinearLayout.VERTICAL);

        LinearLayout shieldRow = new LinearLayout(this);
        shieldRow.setOrientation(LinearLayout.HORIZONTAL);
        shieldRow.setGravity(Gravity.CENTER_VERTICAL);
        shieldRow.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        shieldRow.addView(new EliteUiComponents.ChromaticSquircleIconView(
                this, EliteUiComponents.ICON_LOCK_SHIELD, 36, EliteUiComponents.PAL_ROSE));

        LinearLayout shieldCol = new LinearLayout(this);
        shieldCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        shLp.setMargins(dpInt(14), 0, dpInt(10), 0);
        shieldCol.setLayoutParams(shLp);

        TextView tvShieldTitle = new TextView(this);
        tvShieldTitle.setText("Защита от выгрузки");
        AppTypography.applyRowTitle(tvShieldTitle);
        shieldCol.addView(tvShieldTitle);

        tvKeepAliveShieldSub = new TextView(this);
        tvKeepAliveShieldSub.setText(GeminiPowerService.isKeepAliveShieldEnabled(this)
                ? "Включён · удерживает службу от сна"
                : "Выключен · включите при усыплении жестов");
        AppTypography.applyBody(tvKeepAliveShieldSub);
        tvKeepAliveShieldSub.setPadding(0, dpInt(2), 0, 0);
        shieldCol.addView(tvKeepAliveShieldSub);
        shieldRow.addView(shieldCol);

        swKeepAliveShield = new EliteUiComponents.PrecisionSwitchView(
                this, GeminiPowerService.isKeepAliveShieldEnabled(this));
        swKeepAliveShield.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                HapticEngine.playClick(InfoActivity.this);
                GeminiPowerService.setKeepAliveShieldEnabled(InfoActivity.this, checked);
                updateStatusIndicators();
                showObsidianBanner(checked ? "Щит от сна активирован" : "Щит от сна отключён", checked);
            }
        });
        shieldRow.addView(swKeepAliveShield);
        shieldRow.setClickable(true);
        shieldRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !swKeepAliveShield.isChecked();
                swKeepAliveShield.setChecked(next, true);
                HapticEngine.playClick(InfoActivity.this, v);
                GeminiPowerService.setKeepAliveShieldEnabled(InfoActivity.this, next);
                updateStatusIndicators();
                showObsidianBanner(next ? "Щит от сна активирован" : "Щит от сна отключён", next);
            }
        });
        antiSleepSheet.addView(shieldRow);
        antiSleepSheet.addView(createRowDivider(dpInt(68)));

        LinearLayout batRow = new LinearLayout(this);
        batRow.setOrientation(LinearLayout.HORIZONTAL);
        batRow.setGravity(Gravity.CENTER_VERTICAL);
        batRow.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        batRow.setClickable(true);
        batRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                RomProfile.requestIgnoreBatteryOptimizations(InfoActivity.this);
            }
        });
        batRow.addView(new EliteUiComponents.ChromaticSquircleIconView(
                this, EliteUiComponents.ICON_BATTERY_BOLT, 36, EliteUiComponents.PAL_AMBER));

        LinearLayout batCol = new LinearLayout(this);
        batCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        batLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        batCol.setLayoutParams(batLp);

        TextView tvBatTitle = new TextView(this);
        tvBatTitle.setText("Автозапуск, фон и батарея");
        AppTypography.applyRowTitle(tvBatTitle);
        batCol.addView(tvBatTitle);

        tvBatteryOptSub = new TextView(this);
        tvBatteryOptSub.setText(RomProfile.isIgnoringBatteryOptimizations(this)
                ? "Doze отключён ✓ · тап для автозапуска " + osNameSys
                : "Ограничено системой — разрешите фоновую работу");
        AppTypography.applyBody(tvBatteryOptSub);
        tvBatteryOptSub.setPadding(0, dpInt(2), 0, 0);
        batCol.addView(tvBatteryOptSub);
        batRow.addView(batCol);

        TextView batChev = new TextView(this);
        batChev.setText("›");
        batChev.setTextSize(20f);
        batChev.setTextColor(EliteUiComponents.COL_TERTIARY);
        batRow.addView(batChev);
        antiSleepSheet.addView(batRow);
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_BATTERY_BOLT, EliteUiComponents.PAL_SAPPHIRE,
                "Работа в фоне", "Автозапуск и расход батареи", false, antiSleepSheet));
        View permA11y = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_SLIDERS, EliteUiComponents.PAL_EMERALD,
                "Спецвозможности", "Служба перехвата", new View.OnClickListener() {
                    @Override public void onClick(View v) { openAccessibilitySettings(); }
                });
        View permGoogle = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_LOCK_SHIELD, EliteUiComponents.PAL_SAPPHIRE,
                "Доступ Google", "Экран блокировки", new View.OnClickListener() {
                    @Override public void onClick(View v) { openOriginPermissions("com.google.android.googlequicksearchbox"); }
                });
        View permUnblock = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_TERMINAL_BOLT, EliteUiComponents.PAL_CORAL,
                "Снять блок", "Ограниченные настройки", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            showObsidianBanner("Нажмите ⋮ сверху → «Разрешить ограниченные настройки»", true);
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Throwable ignored) {
                        }
                    }
                });
        View tileScript = ModernShellRenderer.createChromaticTileCard(this, dp, EliteUiComponents.ICON_COPY, EliteUiComponents.PAL_CYAN,
                "ПК-скрипт ADB", "Автонастройка с ПК", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        openSetupGuide(SetupGuideDialog.TAB_SCRIPT);
                    }
                });
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_SLIDERS, EliteUiComponents.PAL_SAPPHIRE,
                "Разрешения", "Служба жестов, Google и настройка с ПК", false,
                toolContent(createCompactGrid2Col(permA11y, permGoogle, permUnblock, tileScript))));

        LinearLayout diagnostics = new LinearLayout(this);
        diagnostics.setOrientation(LinearLayout.VERTICAL);
        diagnostics.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_READINESS_SHIELD, EliteUiComponents.PAL_EMERALD,
                "Проверить и исправить", "Диагностика Gemini и журнал жестов", true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        GeminiDoctorDialog.show(InfoActivity.this, new Runnable() {
                            @Override public void run() {
                                updateStatusIndicators();
                                refreshLabMiniDashboard();
                            }
                        });
                    }
                }));
        LinearLayout profileRow = ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_CLOUD_DIAG, EliteUiComponents.PAL_CYAN,
                "Облачный профиль перехвата", formatProfileRowSubtitle(), false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        HapticEngine.playClick(InfoActivity.this, v);
                        showRemoteProfileDialog();
                    }
                });
        tvProfileRowSub = findSubtitleTextView(profileRow);
        diagnostics.addView(profileRow);
        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_GEAR, EliteUiComponents.PAL_SAPPHIRE,
                "Диагностика", "Журнал жестов и профиль устройства", false, diagnostics));
        LinearLayout extraSysContent = new LinearLayout(this);
        extraSysContent.setOrientation(LinearLayout.VERTICAL);
        extraSysContent.addView(createLanguageRow());
        extraSysContent.addView(createRowDivider(dpInt(16)));
        extraSysContent.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_BOOK_GUIDE, EliteUiComponents.PAL_SAPPHIRE,
                "Полный гайд и README", "Установка с 0, все функции и FAQ офлайн", true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        startActivity(new Intent(InfoActivity.this, FullGuideActivity.class));
                    }
                }));
        extraSysContent.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_INFO_STUDIO, EliteUiComponents.PAL_CYAN,
                "Что нового в " + shortCurVer, "Список изменений релиза", true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        InfoModalsHelper.showWhatsNewDialog(InfoActivity.this);
                    }
                }));
        extraSysContent.addView(createAutoUpdateToggleRow());
        extraSysContent.addView(createRowDivider(dpInt(64)));
        extraSysContent.addView(createUpdateNotifCheckRow());
        extraSysContent.addView(createRowDivider(dpInt(64)));
        if (!BuildFlavor.IS_LITE) extraSysContent.addView(createTelemetryConsentToggleRow());
        extraSysContent.addView(createRowDivider(dpInt(64)));
        extraSysContent.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_LOCK_SHIELD, EliteUiComponents.PAL_AMBER,
                "Соглашение и личные данные", "Условия использования и телеметрия", true, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        showLegalConsentDialog(true);
                    }
                }));
        extraSysContent.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp, EliteUiComponents.ICON_BOOK_GUIDE, EliteUiComponents.PAL_INDIGO,
                "Лицензии и правообладатели", "Apache 2.0, MIT, OpenRAIL-M", false, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GeminiPowerService.performHaptic(InfoActivity.this);
                        LegalDialogs.showOpenSourceLicensesDialog(InfoActivity.this);
                    }
                }));

        page.addView(ModernShellRenderer.createChromaticCollapsibleSheet(this, dp,
                EliteUiComponents.ICON_INFO_STUDIO, EliteUiComponents.PAL_SAPPHIRE,
                "Язык и о приложении", "Язык, что нового, уведомления и приватность", false, extraSysContent));

        View authorSupport = AuthorSupport.createCard(this, dp, true);
        if (authorSupport != null) page.addView(authorSupport);

        LinearLayout colophon = new LinearLayout(this);
        colophon.setOrientation(LinearLayout.VERTICAL);
        colophon.setGravity(Gravity.CENTER_HORIZONTAL);
        colophon.setPadding(dpInt(16), dpInt(10), dpInt(16), dpInt(8));
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        colLp.setMargins(0, dpInt(4), 0, dpInt(6));
        colophon.setLayoutParams(colLp);

        TextView tvCol = new TextView(this);
        tvCol.setText("Независимое приложение KAI Studio");
        AppTypography.applyCaption(tvCol);
        tvCol.setTextSize(11f);
        tvCol.setLineSpacing(dpInt(2), 1f);
        tvCol.setGravity(Gravity.CENTER);
        if (!BuildFlavor.IS_LITE) {
            tvCol.setClickable(true);
            tvCol.setOnClickListener(v -> {
                CommunityPulseClient.Snapshot snap = CommunityPulseClient.getCached();
                if (snap != null) {
                    HapticEngine.playClick(InfoActivity.this, v);
                    CommunityPulseClient.showModal(InfoActivity.this, snap);
                }
            });
        }
        tvSysColophon = tvCol;
        colophon.addView(tvCol);

        LinearLayout linkBar = new LinearLayout(this);
        linkBar.setOrientation(LinearLayout.HORIZONTAL);
        linkBar.setGravity(Gravity.CENTER);
        linkBar.setPadding(0, dpInt(8), 0, 0);
        linkBar.addView(createMinimalLink("Telegram", InfoModalsHelper.TELEGRAM_CHANNEL_URL));
        linkBar.addView(createDotSeparator());
        linkBar.addView(createMinimalLink("kaistudio.ru", "https://kaistudio.ru/projects#gemini-originos"));
        linkBar.addView(createDotSeparator());
        linkBar.addView(createMinimalLink("GitHub", "https://github.com/kaiser10669-svg/gemini-origin-os"));
        linkBar.addView(createDotSeparator());
        linkBar.addView(createMinimalLink("YouTube", "https://youtube.com/@KaiserReichDragon"));
        colophon.addView(linkBar);

        page.addView(colophon);
        sv.addView(page);
        systemScrollView = sv;
        attachScrollRestore(sv, getIntent() != null ? getIntent().getIntExtra(EXTRA_SYS_SCROLL_Y, 0) : 0);
        return sv;
    }

    private View createUpdateNotifCheckRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        row.setClickable(true);

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_BELL_BOOST, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Пуш-уведомления об обновлениях");
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        tvNotifStateSub = new TextView(this);
        boolean ok = UpdateNotificationHelper.hasNotificationPermission(this);
        tvNotifStateSub.setText(ok
                ? "Разрешены · фоновая проверка каждые 25–30 мин (тап — тест)"
                : "Заблокированы системой · нажмите, чтобы включить");
        AppTypography.applyBody(tvNotifStateSub);
        tvNotifStateSub.setTextColor(ok ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        tvNotifStateSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvNotifStateSub);
        row.addView(col);

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(20f);
        chev.setTextColor(EliteUiComponents.COL_TERTIARY);
        row.addView(chev);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                if (!UpdateNotificationHelper.hasRuntimeNotificationPermission(InfoActivity.this)
                        && Build.VERSION.SDK_INT >= 33) {
                    try {
                        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
                    } catch (Throwable ignored) {
                    }
                    showObsidianBanner("Разрешите уведомления в системном окне (или откроем настройки)", true);
                    return;
                }
                if (!UpdateNotificationHelper.hasNotificationPermission(InfoActivity.this)) {
                    showObsidianBanner("Включите уведомления и баннеры для KaiAssist", false);
                    UpdateNotificationHelper.openNotificationSettings(InfoActivity.this);
                    return;
                }
                boolean sent = UpdateNotificationHelper.sendTestNotification(InfoActivity.this);
                showObsidianBanner(
                        sent ? "Тестовое уведомление отправлено в шторку!" : "Не удалось отправить — проверьте настройки уведомлений",
                        sent
                );
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                UpdateNotificationHelper.openNotificationSettings(InfoActivity.this);
                return true;
            }
        });
        return row;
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
        col.setClipToPadding(false);
        col.setClipChildren(false);
        int side = dpInt(modernShellActive ? 16 : 18);
        col.setPadding(side, dpInt(6), side, dpInt(modernShellActive ? 124 : 114));
        return col;
    }

    private TextView createSectionCaption(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        if (modernShellActive) {
            tv.setTypeface(AppTypography.medium(this));
            tv.setTextSize(13.5f);
            tv.setTextColor(EliteUiComponents.COL_SECONDARY);
        } else {
            AppTypography.applySectionLabel(tv);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        int side = dpInt(modernShellActive ? 6 : 4);
        lp.setMargins(side, dpInt(modernShellActive ? 18 : 16), side, dpInt(modernShellActive ? 7 : 8));
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout createMachinedSheet() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(card, dp, EliteUiComponents.COL_CARD_RADIUS_DP, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpInt(modernShellActive ? 12 : 10));
        card.setLayoutParams(lp);
        return card;
    }

    /** Packs compact tiles into a crisp 2-column grid (12dp in Modern Bento, 8dp in Classic). */
    private LinearLayout createCompactGrid2Col(View... cards) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gLp.setMargins(0, 0, 0, dpInt(modernShellActive ? 0 : 2));
        grid.setLayoutParams(gLp);

        int halfGap = dpInt(modernShellActive ? 6 : 4);
        int rowGap = dpInt(modernShellActive ? 12 : 8);
        for (int i = 0; i < cards.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipToPadding(false);
            row.setClipChildren(false);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rLp.setMargins(0, 0, 0, rowGap);
            row.setLayoutParams(rLp);

            LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            leftLp.setMargins(0, 0, halfGap, 0);
            cards[i].setLayoutParams(leftLp);
            row.addView(cards[i]);

            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            rightLp.setMargins(halfGap, 0, 0, 0);
            if (i + 1 < cards.length) {
                cards[i + 1].setLayoutParams(rightLp);
                row.addView(cards[i + 1]);
            } else {
                View spacer = new View(this);
                spacer.setLayoutParams(rightLp);
                row.addView(spacer);
            }
            grid.addView(row);
        }
        return grid;
    }

    /** Builds a compact optical obsidian 2-column action/tool cell. */
    private LinearLayout createCompactTileCard(int iconType, String title, String subtitle,
                                               boolean accentGlow, View.OnClickListener onClick) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dpInt(13), dpInt(12), dpInt(13), dpInt(12));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(tile, dp, 18f, accentGlow);
        tile.setClickable(true);
        EliteUiComponents.attachPressPhysics(tile, 0.97f);
        if (onClick != null) {
            tile.setOnClickListener(onClick);
        }

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 30, accentGlow));

        View flex = new View(this);
        flex.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(flex);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(16f);
        chevron.setTextColor(accentGlow ? EliteUiComponents.COL_ACCENT : EliteUiComponents.COL_TERTIARY);
        top.addView(chevron);
        tile.addView(top);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(13f);
        tvT.setTypeface(AppTypography.semiBold(this));
        tvT.setTextColor(EliteUiComponents.COL_INK);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        tvT.setPadding(0, dpInt(9), 0, dpInt(2));
        tile.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subtitle);
        tvS.setTextSize(11f);
        tvS.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvS.setMaxLines(1);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(tvS);
        tile.setTag(tvS);
        return tile;
    }

    /** Wraps inner views in a machined sheet that collapses/expands with 1 tap. */
    private LinearLayout createCollapsibleSheet(int iconType, String title, String summary,
                                                boolean startExpanded, final View innerContent) {
        LinearLayout sheet = createMachinedSheet();

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        hdr.setClickable(true);
        hdr.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 32, false));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(12), 0, dpInt(8), 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        txt.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(summary);
        AppTypography.applyBody(tvS);
        tvS.setTextColor(EliteUiComponents.COL_ACCENT);
        txt.addView(tvS);
        hdr.addView(txt);

        final TextView tvArrow = new TextView(this);
        tvArrow.setText(startExpanded ? "▾" : "›");
        tvArrow.setTextSize(18f);
        tvArrow.setTextColor(EliteUiComponents.COL_SECONDARY);
        hdr.addView(tvArrow);

        final View div = createRowDivider(dpInt(16));
        innerContent.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        div.setVisibility(startExpanded ? View.VISIBLE : View.GONE);

        hdr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(InfoActivity.this, v);
                boolean open = innerContent.getVisibility() != View.VISIBLE;
                innerContent.setVisibility(open ? View.VISIBLE : View.GONE);
                div.setVisibility(open ? View.VISIBLE : View.GONE);
                tvArrow.setText(open ? "▾" : "›");
            }
        });

        sheet.addView(hdr);
        sheet.addView(div);
        sheet.addView(innerContent);
        return sheet;
    }

    /** Compact inline toggle bar inside trigger rows to reveal/hide sliders & live meters. */
    private LinearLayout createCollapsibleSubToggle(String label, final LinearLayout contentPanel, boolean startExpanded) {
        contentPanel.setVisibility(startExpanded ? View.VISIBLE : View.GONE);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dpInt(16), dpInt(2), dpInt(16), dpInt(12));
        if (modernShellActive) bar.setMinimumHeight(dpInt(42));
        bar.setClickable(true);

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(modernShellActive ? 12.5f : 11.6f);
        tvLbl.setTypeface(AppTypography.medium(this));
        tvLbl.setTextColor(modernShellActive ? EliteUiComponents.COL_SECONDARY : EliteUiComponents.COL_ACCENT);
        tvLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(tvLbl);

        final TextView tvArrow = new TextView(this);
        tvArrow.setTag("sub_toggle_arrow");
        tvArrow.setText(startExpanded ? "Свернуть ▴" : "Настроить ▾");
        tvArrow.setTextSize(modernShellActive ? 12.5f : 11f);
        tvArrow.setTypeface(AppTypography.medium(this));
        if (modernShellActive) {
            tvArrow.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            tvArrow.setPadding(dpInt(6), dpInt(3), dpInt(2), dpInt(3));
        } else {
            tvArrow.setTextColor(EliteUiComponents.COL_SECONDARY);
        }
        bar.addView(tvArrow);

        bar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playDockTick(InfoActivity.this, v);
                boolean open = contentPanel.getVisibility() != View.VISIBLE;
                contentPanel.setVisibility(open ? View.VISIBLE : View.GONE);
                tvArrow.setText(open ? "Свернуть ▴" : "Настроить ▾");
            }
        });
        return bar;
    }

    private LinearLayout createTelemetryCell(String label, TextView tvVal, View optionalLed) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextSize(modernShellActive ? 10.0f : 10.5f);
        tvLbl.setTypeface(AppTypography.medium(this));
        tvLbl.setLetterSpacing(modernShellActive ? 0.03f : 0f);
        tvLbl.setTextColor(modernShellActive ? 0x7AFFFFFF : EliteUiComponents.COL_TERTIARY);
        tvLbl.setGravity(Gravity.CENTER);
        tvLbl.setSingleLine(true);
        cell.addView(tvLbl);

        LinearLayout valRow = new LinearLayout(this);
        valRow.setOrientation(LinearLayout.HORIZONTAL);
        valRow.setGravity(Gravity.CENTER);
        valRow.setPadding(0, dpInt(modernShellActive ? 5 : 4), 0, 0);

        if (optionalLed != null) {
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dpInt(6), dpInt(6));
            dLp.setMargins(0, 0, dpInt(6), 0);
            optionalLed.setLayoutParams(dLp);
            valRow.addView(optionalLed);
        }

        AppTypography.applyMonoData(tvVal, modernShellActive ? 14.5f : 12.5f, false);
        tvVal.setTypeface(AppTypography.monoMedium(this));
        tvVal.setTextColor(EliteUiComponents.COL_INK);
        tvVal.setSingleLine(true);
        valRow.addView(tvVal);

        cell.addView(valRow);
        return cell;
    }

    private View createVerticalHairline() {
        View v = new View(this);
        v.setBackgroundColor(modernShellActive ? 0x1AFFFFFF : EliteUiComponents.COL_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(1, dpInt(26));
        lp.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout createSwitchRow(int iconType, String title, String subtitle,
                                         final String prefKey, boolean defaultValue, boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subtitle);
        AppTypography.applyBody(tvS);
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
            wrapper.addView(createRowDivider(dpInt(64)));
        }
        return wrapper;
    }

    private LinearLayout createTileAdderRow(String title, String sub, boolean showDivider, View.OnClickListener onClick) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_TILE, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(12), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView pill = new TextView(this);
        pill.setText("Добавить");
        AppTypography.applyButtonLabel(pill, 12f);
        pill.setTextColor(EliteUiComponents.COL_ACCENT);
        pill.setPadding(dpInt(12), dpInt(7), dpInt(12), dpInt(7));
        pill.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f, EliteUiComponents.COL_ACCENT_SOFT, EliteUiComponents.COL_ACCENT_SOFT,
                0x365B95FF, 0x365B95FF, 0x365B95FF
        ));
        row.addView(pill);

        wrapper.addView(row);
        if (showDivider) {
            wrapper.addView(createRowDivider(dpInt(64)));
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
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
        row.setClickable(true);
        row.setOnClickListener(onClick);

        row.addView(new EliteUiComponents.MonochromeIconWell(this, iconType, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        AppTypography.applyBody(tvS);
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
            wrapper.addView(createRowDivider(dpInt(64)));
        }
        return wrapper;
    }

    private LinearLayout createSpecKeyValRow(String key, String val, boolean showDivider) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));

        TextView tvK = new TextView(this);
        tvK.setText(key);
        AppTypography.applyBody(tvK);
        tvK.setTextSize(13.5f);
        tvK.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvK);

        TextView tvV = new TextView(this);
        tvV.setText(val);
        AppTypography.applyMonoData(tvV, 12f, false);
        tvV.setTextColor(EliteUiComponents.COL_PLATINUM);
        tvV.setPadding(dpInt(10), dpInt(5), dpInt(10), dpInt(5));
        tvV.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 8f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x18FFFFFF, 0x18FFFFFF, 0x18FFFFFF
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

    private final Runnable[] binderRetryCallbacks = new Runnable[]{
            new Runnable() {
                @Override
                public void run() {
                    runBinderRetryCheck();
                }
            },
            new Runnable() {
                @Override
                public void run() {
                    runBinderRetryCheck();
                }
            },
            new Runnable() {
                @Override
                public void run() {
                    runBinderRetryCheck();
                }
            }
    };

    private void runBinderRetryCheck() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        ShizukuHelper.requestBinderAsync(this);
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        TriggerActivity.healAccessibilityIfDeadAsync(this, false);
        KeepAliveShieldService.syncState(this);
        GeminiPowerService.reloadTriggerConfigs();
        updateStatusIndicators();
        SetupGuideDialog.refreshIfShowing();
        handleBinderReadyIfAwaiting();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (videoBgView != null) {
            videoBgView.onHostResume();
        }
        EliteUiComponents.TiltLightController.start(this);
        GeminiPowerService.statusListener = serviceStateCallback;
        GeminiPowerService.setBackTapPulseListener(backTapPulseListener);
        ShizukuHelper.requestBinderAsync(this);
        TriggerActivity.ensureSystemSettingsIfPermitted(this);
        TriggerActivity.healAccessibilityIfDeadAsync(this, false);
        GeminiPowerService.reloadTriggerConfigs();
        updateStatusIndicators();
        SetupGuideDialog.refreshIfShowing();
        refreshLabMiniDashboard();
        refreshNotificationPermissionRowUi();
        if (!BuildFlavor.IS_LITE) refreshCommunityPulse(false);
        final Context resumeAppCtx = getApplicationContext();
        UI_BG_EXEC.execute(() -> {
            try {
                KeepAliveShieldService.syncState(resumeAppCtx);
                KaiAssistWidgetProvider.requestUpdate(resumeAppCtx);
            } catch (Throwable ignored) {}
        });
        if (TelemetryHelper.isLegalAccepted(this)) {
            AppUpdateManager.UpdateInfo cachedUpd = AppUpdateManager.getCachedUpdate(this);
            if (cachedUpd != null) {
                latestUpdateInfo = cachedUpd;
                applyUpdateUi(cachedUpd, false, false);
            }
            checkUpdatesAndApplyUi(false);
        }
        ProLicenseManager.syncIfDueAsync(this, 15_000L, new ProLicenseManager.ActivateCallback() {
            @Override
            public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                if (!isFinishing() && !isDestroyed()) {
                    refreshAiEraserUi();
                    long curCode = AppUpdateManager.getCurrentVersionCode(InfoActivity.this);
                    if (status != null && status.isPro
                            && GeminiPowerService.getPrefInt(InfoActivity.this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, 0) >= (int) Math.max(52L, curCode)) {
                        ProCelebrationDialog.showIfNeeded(InfoActivity.this);
                    }
                }
            }
        });
        binderRetryHandler.removeCallbacksAndMessages(null);
        // Handle async Shizuku binder delivery delay on OriginOS (3 staggered checks: 450ms, 900ms, 1400ms)
        binderRetryHandler.postDelayed(binderRetryCallbacks[0], 450L);
        binderRetryHandler.postDelayed(binderRetryCallbacks[1], 900L);
        binderRetryHandler.postDelayed(binderRetryCallbacks[2], 1400L);
    }

    @Override
    protected void onPause() {
        GeminiPowerService.setBackTapPulseListener(null);
        binderRetryHandler.removeCallbacksAndMessages(null);
        EliteUiComponents.attachBreathingPulse(masterStatusDot, false);
        EliteUiComponents.attachBreathingPulse(headerOnlineDot, false);
        EliteUiComponents.TiltLightController.stop();
        if (videoBgView != null) {
            videoBgView.onHostPause();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        GeminiPowerService.setBackTapPulseListener(null);
        binderRetryHandler.removeCallbacksAndMessages(null);
        EliteUiComponents.attachBreathingPulse(masterStatusDot, false);
        EliteUiComponents.attachBreathingPulse(headerOnlineDot, false);
        EliteUiComponents.TiltLightController.stop();
        if (videoBgView != null) {
            videoBgView.onHostStop();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        OemDriverRegistry.removeConfigUpdateListener(uiProfileListener);
        binderRetryHandler.removeCallbacksAndMessages(null);
        EliteUiComponents.attachBreathingPulse(masterStatusDot, false);
        EliteUiComponents.attachBreathingPulse(headerOnlineDot, false);
        EliteUiComponents.TiltLightController.stop();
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
        HapticEngine.playReactorIgnite(this, enabled);
        GeminiPowerService.setMasterEnabled(this, enabled);
        if (videoBgView != null) {
            int bgStyle = getSavedBgTheme();
            boolean wantVideo = enabled && bgStyle != CinematicVideoBgView.THEME_STUDIO_MATTE;
            videoBgView.setLiveVideoEnabled(wantVideo);
            videoBgView.setActiveEnergy(enabled);
        }
        updateVideoToggleIcon();
        if (!enabled) {
            // Hint GC when pausing so RAM is freed immediately for heavy offline AI models
            Runtime.getRuntime().gc();
        }
        updateStatusIndicators();
        L10n.makeToast(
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

        if (modernShellActive) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_APP_SHIELD, 36, EliteUiComponents.PAL_CORAL));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_APP_SHIELD, 34, true));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Исключения приложений (Оффлайн-ИИ)");
        tvT.setTextSize(14f);
        tvT.setTypeface(AppTypography.medium());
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
                L10n.makeToast(this, "Без доступа к геолокации монитор спутников и XTRA недоступны", Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_POST_NOTIFICATIONS) {
            refreshNotificationPermissionRowUi();
            if (latestUpdateInfo != null) {
                applyUpdateUi(latestUpdateInfo, false, false);
                if (latestUpdateInfo.updateAvailable && UpdateNotificationHelper.hasNotificationPermission(this)) {
                    UpdateNotificationHelper.showUpdateNotification(this, latestUpdateInfo, true);
                }
            }
        }
    }

    private void refreshNotificationPermissionRowUi() {
        if (tvNotifStateSub == null) {
            return;
        }
        String blockReason = UpdateNotificationHelper.getNotificationBlockReason(this);
        if (blockReason == null) {
            tvNotifStateSub.setText("Разрешены · фоновая проверка каждые 25–30 мин (тап — тест)");
            tvNotifStateSub.setTextColor(EliteUiComponents.COL_LED_GREEN);
        } else {
            tvNotifStateSub.setText(blockReason + " · нажмите, чтобы включить");
            tvNotifStateSub.setTextColor(EliteUiComponents.COL_LED_AMBER);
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
        refreshActionLabels();
        if (masterSwitch != null && masterSwitch.isChecked() != masterOn) {
            masterSwitch.setChecked(masterOn, false);
        }
        if (masterStatusDot != null) {
            boolean dotActive = modernShellActive ? effectiveActive : masterOn;
            setLedColor(masterStatusDot, dotActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
            EliteUiComponents.attachBreathingPulse(masterStatusDot, modernShellActive && effectiveActive);
        }
        if (tvMasterTitle != null) {
            tvMasterTitle.setText(masterOn ? "Приложение активно" : "На паузе · 0% нагрузки");
            tvMasterTitle.setTextColor(masterOn ? EliteUiComponents.COL_INK : EliteUiComponents.COL_LED_AMBER);
        }
        if (tvMasterSub != null) {
            tvMasterSub.setText(masterOn
                    ? "Пауза в 1 клик для оффлайн-ИИ и камеры"
                    : "Перехваты, сенсоры и оверлеи остановлены");
        }
        if (videoBgView != null) {
            int bgStyle = getSavedBgTheme();
            boolean wantVideo = masterOn && bgStyle != CinematicVideoBgView.THEME_STUDIO_MATTE;
            if (videoBgView.isLiveVideoEnabled() != wantVideo) {
                videoBgView.setLiveVideoEnabled(wantVideo);
            }
            videoBgView.setActiveEnergy(masterOn);
        }
        updateVideoToggleIcon();
        if (tvBatteryOptSub != null) {
            boolean dozeOk = RomProfile.isIgnoringBatteryOptimizations(this);
            if (modernShellActive) {
                tvBatteryOptSub.setText(dozeOk
                        ? "Doze отключён ✓ · автозапуск " + RomProfile.getOsShortLabel(this)
                        : "Ограничено системой · разрешить фон");
            } else {
                tvBatteryOptSub.setText(dozeOk
                        ? "Doze отключён ✓ · тапните для проверки автозапуска " + RomProfile.getOsShortLabel(this)
                        : "Ограничено системой — нажмите, чтобы разрешить фоновую работу");
            }
            tvBatteryOptSub.setTextColor(dozeOk ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        }
        if (swKeepAliveShield != null) {
            boolean shieldOn = GeminiPowerService.isKeepAliveShieldEnabled(this);
            if (swKeepAliveShield.isChecked() != shieldOn) {
                swKeepAliveShield.setChecked(shieldOn, false);
            }
            if (tvKeepAliveShieldSub != null) {
                if (modernShellActive) {
                    tvKeepAliveShieldSub.setText(shieldOn
                            ? (KeepAliveShieldService.isRunning()
                                    ? "Активен ✓ · служба защищена от сна"
                                    : "Включён · активируется с Мостом ИИ")
                            : "Выключен · защита службы от сна");
                } else {
                    tvKeepAliveShieldSub.setText(shieldOn
                            ? (KeepAliveShieldService.isRunning()
                                    ? "Активен ✓ · служба защищена от сна (канал можно скрыть в шторке)"
                                    : "Включён · защита активируется при включённом Master Switch")
                            : "Выключен · включите, если система усыпляет жесты или кнопку питания");
                }
            }
        }
        if (tvBlacklistSub != null) {
            int blkCount = GeminiPowerService.getExcludedPackages(this).size();
            tvBlacklistSub.setText("Авто-пауза перехватов и сенсоров (" + blkCount + " в списке)");
        }
        if (tvNotifStateSub != null) {
            boolean notifOk = UpdateNotificationHelper.hasNotificationPermission(this);
            tvNotifStateSub.setText(notifOk
                    ? "Разрешены · фоновая проверка каждые 25–30 мин (тап — тест)"
                    : "Заблокированы системой · нажмите, чтобы включить");
            tvNotifStateSub.setTextColor(notifOk ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        }
        if (colorOsA11yBanner != null) {
            boolean isColorOs = com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver.DRIVER_COLOROS_OPLUS
                    .equals(OemDriverRegistry.getActiveDriver(this).getDriverId());
            boolean showAlert = isColorOs && masterOn && !a11yActive
                    && (hasWriteSecure || shizukuRunning || shizukuPerm);
            colorOsA11yBanner.setVisibility(showAlert ? View.VISIBLE : View.GONE);
            if (showAlert && btnColorOsRestoreA11y != null) {
                btnColorOsRestoreA11y.setText(hasWriteSecure ? "Восстановить в 1 тап" : "Открыть службу жестов");
            }
        }
        if (tvPowerCtsDiagStatus != null) {
            boolean walletDisabled = cachedWalletDisabled;
            tvPowerCtsDiagStatus.setText(walletDisabled
                    ? "Внимание: Wallet/QuickPay отключён — нажмите «Починить Wallet»"
                    : GeminiPowerService.getLastCtsDiagnosticSummary());
            tvPowerCtsDiagStatus.setTextColor(walletDisabled
                    ? EliteUiComponents.COL_LED_AMBER
                    : EliteUiComponents.COL_PLATINUM);
            refreshWalletDisabledAsync();
        }

        // Top Bar Status Pill (LED signals state; label stays clean platinum)
        setLedColor(headerStatusDot, effectiveActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        headerStatusText.setText(!masterOn ? "Пауза" : (a11yActive ? "Активен" : "Ожидание"));
        headerStatusText.setTextColor(EliteUiComponents.COL_PLATINUM);

        // Cockpit Dial / Modern Bento Readouts
        if (triggerDial != null) {
            triggerDial.setServiceActive(effectiveActive);
        }
        if (tvCockpitHeadline != null) {
            tvCockpitHeadline.setText(!masterOn
                    ? "Режим полной паузы"
                    : (a11yActive ? "Голосовой мост готов" : "Служба перехвата выключена"));
            tvCockpitHeadline.setTextColor(EliteUiComponents.COL_INK);
        }
        if (tvCockpitSubline != null) {
            tvCockpitSubline.setText(!masterOn
                    ? "Включите главный тумблер сверху или плитку в шторке"
                    : (a11yActive
                            ? "Удержание питания 0,5 с · " + (shizukuRunning && shizukuPerm ? "Shizuku готов" : "Триггеры активны")
                            : (shizukuRunning
                                    ? "Shizuku подключён — запустите автонастройку №1"
                                    : "Откройте «Гайд» (пункт №1) или вкладку «Система»")));
        }

        // Cockpit Telemetry Bar (Classic mode only; null-safe in Modern)
        if (metricBridgeDot != null) {
            setLedColor(metricBridgeDot, a11yActive ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_RED);
        }
        if (tvMetricBridge != null) {
            tvMetricBridge.setText(a11yActive ? "Активна" : "Выкл");
        }
        if (tvMetricSessions != null) {
            tvMetricSessions.setText(String.format(Locale.US, "%02d", triggers));
        }

        // Update Hero Readiness Pill (Classic) & Readiness Atomic Card (Modern)
        refreshAiEraserUi();
        if (heroReadinessDot != null || tvHeroReadinessPill != null) {
            OriginOsTweaksEngine.ReadinessAudit readiness = OriginOsTweaksEngine.evaluateReadiness(this);
            if (heroReadinessDot != null) {
                setLedColor(heroReadinessDot,
                        readiness.scorePercent >= 80 ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
            }
            if (tvHeroReadinessPill != null) {
                tvHeroReadinessPill.setText(readiness.scorePercent == 100
                        ? ("Готовность " + readiness.romLabel + ": 100%  ›")
                        : ("Готовность " + readiness.romLabel + ": " + readiness.scorePercent + "% · Настроить ›"));
            }
        }

        // Live Setup Guide progress telemetry
        SetupGuideDialog.DiagnosticSummary guideDiag = SetupGuideDialog.inspect(this);
        int readySteps = guideDiag.getReadyCount();
        if (tvCockpitGuideSub != null) {
            if (readySteps == SetupGuideDialog.TOTAL_AUTO_CHECKS) {
                tvCockpitGuideSub.setText(modernShellActive
                        ? "Инструкции и ответы на вопросы"
                        : "Все 4 проверки пройдены · Жесты, скрипт и FAQ");
                tvCockpitGuideSub.setTextColor(EliteUiComponents.COL_SECONDARY);
            } else {
                tvCockpitGuideSub.setText(modernShellActive
                        ? (readySteps + " из " + SetupGuideDialog.TOTAL_AUTO_CHECKS + " готово · Настроить")
                        : ("Пройдено " + readySteps + " из " + SetupGuideDialog.TOTAL_AUTO_CHECKS + " · Автонастройка №1 Shizuku"));
                tvCockpitGuideSub.setTextColor(modernShellActive ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_ACCENT);
            }
        }
        if (tvSystemGuideSub != null) {
            if (readySteps == SetupGuideDialog.TOTAL_AUTO_CHECKS) {
                tvSystemGuideSub.setText("Готово (4/4) · Справка по жестам, CTS и FAQ");
                tvSystemGuideSub.setTextColor(EliteUiComponents.COL_LED_GREEN);
            } else {
                tvSystemGuideSub.setText("Пройдено " + readySteps + " из " + SetupGuideDialog.TOTAL_AUTO_CHECKS + " · Живой чек-лист (№1 Shizuku)");
                tvSystemGuideSub.setTextColor(EliteUiComponents.COL_ACCENT);
            }
        }

        // System Tab Privileges (unified finite-state machine matching Step #1)
        setLedColor(secureDot, hasWriteSecure ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_LED_AMBER);
        if (tvSecureState != null) {
            tvSecureState.setText(modernShellActive ? (hasWriteSecure ? "Выданы" : "Ограничены")
                    : (hasWriteSecure ? "Выдано" : "Ограничено"));
        }

        final ShizukuHelper.State sState = ShizukuHelper.getState(this);
        final boolean configDone = ShizukuHelper.isFullyConfigured(this);
        if (tvShizukuState != null) {
            if (sState == ShizukuHelper.State.NOT_INSTALLED) {
                setLedColor(shizukuDot, EliteUiComponents.COL_TERTIARY);
                tvShizukuState.setText("Не установлен");
            } else if (sState == ShizukuHelper.State.NOT_RUNNING) {
                setLedColor(shizukuDot, configDone ? EliteUiComponents.COL_TERTIARY : EliteUiComponents.COL_LED_AMBER);
                tvShizukuState.setText("Не запущен");
            } else if (sState == ShizukuHelper.State.NO_PERMISSION) {
                setLedColor(shizukuDot, EliteUiComponents.COL_ACCENT);
                tvShizukuState.setText("Ждёт доступ");
            } else {
                setLedColor(shizukuDot, EliteUiComponents.COL_LED_GREEN);
                tvShizukuState.setText("Подключён");
            }
        }

        if (shizukuActionSlot != null) {
            shizukuActionSlot.removeAllViews();
            shizukuActionSlot.addView(createRowDivider(0));
            String actionTitle;
            String actionSub;
            if (configDone) {
                actionTitle = "Автонастройка выполнена";
                actionSub = modernShellActive
                        ? "Права выданы · Настроить повторно"
                        : "Права WRITE_SECURE_SETTINGS и служба перехвата активны · Повторить";
            } else if (sState == ShizukuHelper.State.NOT_INSTALLED) {
                actionTitle = "Установить Shizuku";
                actionSub = "Shizuku не установлен · Скачать с shizuku.rikka.app";
            } else if (sState == ShizukuHelper.State.NOT_RUNNING) {
                actionTitle = "Открыть и запустить Shizuku";
                actionSub = "Shizuku не запущен — нажмите, чтобы открыть и запустить";
            } else if (sState == ShizukuHelper.State.NO_PERMISSION) {
                actionTitle = "Автонастройка в 1 клик (запрос доступа)";
                actionSub = "Shizuku подключён — выдать доступ и сразу настроить систему";
            } else {
                actionTitle = "Автонастройка через Shizuku";
                actionSub = "Shizuku подключён — нажмите для автонастройки в 1 клик";
            }
            if (modernShellActive) {
                shizukuActionSlot.addView(ModernShellRenderer.createChromaticSheetNavRow(
                        this, dp,
                        EliteUiComponents.ICON_TERMINAL_BOLT,
                        configDone ? EliteUiComponents.PAL_EMERALD : EliteUiComponents.PAL_AMBER,
                        actionTitle,
                        actionSub,
                        false,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                HapticEngine.playClick(InfoActivity.this, v);
                                handleShizukuStepClick();
                            }
                        }
                ));
            } else {
                shizukuActionSlot.addView(createSheetNavRow(
                        EliteUiComponents.ICON_TERMINAL_BOLT,
                        actionTitle,
                        actionSub,
                        false,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                HapticEngine.playClick(InfoActivity.this, v);
                                handleShizukuStepClick();
                            }
                        }
                ));
            }
        }

        if (!modernShellActive || (tvDebloatSub != null && tvDebloatSub.isShown())) {
            refreshAppAudit();
        }
    }

    private boolean appAuditRunning;

    private void refreshAppAudit() {
        if (tvDebloatSub != null && !appAuditRunning) {
            appAuditRunning = true;
            final boolean shizukuReady = ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final OriginOsDebloatEngine.AuditReport report;
                    try {
                        report = OriginOsDebloatEngine.scanSystem(InfoActivity.this);
                    } catch (RuntimeException error) {
                        runOnUiThread(() -> {
                            appAuditRunning = false;
                            if (!isFinishing() && !isDestroyed()) tvDebloatSub.setText("Ошибка проверки приложений");
                        });
                        return;
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            appAuditRunning = false;
                            if (tvDebloatSub == null || isFinishing() || isDestroyed()) {
                                return;
                            }
                            int activeDisableCount = report.level1Active.size()
                                    + report.getLevel2EligibleCount()
                                    + report.getLevel3Count();
                            if (activeDisableCount > 0) {
                                tvDebloatSub.setText(L10n.tr(
                                        "Найдено к очистке: " + activeDisableCount
                                                + (report.bgMuteActive.isEmpty() ? "" : " · Фон: " + report.bgMuteActive.size())
                                                + (shizukuReady ? " · Готово" : " · Нужен Shizuku")
                                ));
                            } else if (report.getTotalUndoAvailable() > 0) {
                                tvDebloatSub.setText(L10n.tr("Отключено пакетов: " + report.getTotalUndoAvailable() + " · Доступен откат"));
                            } else {
                                tvDebloatSub.setText(L10n.tr("Активных пакетов из списка не найдено"));
                            }
                        }
                    });
                }
            }).start();
        }
        L10n.translateTree(topBar);
        L10n.translateTree(stageContainer);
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

    private void handleShizukuStepClick() {
        ShizukuHelper.State state = ShizukuHelper.getState(this);
        if (state == ShizukuHelper.State.NOT_INSTALLED) {
            awaitingShizukuReturn = false;
            pendingAutoConfigAfterGrant = false;
            L10n.makeToast(this, "Установите официальный Shizuku (shizuku.rikka.app)", Toast.LENGTH_LONG).show();
            openOrDownloadShizuku();
            return;
        }
        if (state == ShizukuHelper.State.NOT_RUNNING) {
            awaitingShizukuReturn = true;
            pendingAutoConfigAfterGrant = false;
            L10n.makeToast(this, "Запустите службу в Shizuku и вернитесь назад", Toast.LENGTH_LONG).show();
            openOrDownloadShizuku();
            return;
        }
        if (state == ShizukuHelper.State.NO_PERMISSION) {
            // Binder IS alive -> request permission directly, NEVER reopen Shizuku app!
            awaitingShizukuReturn = false;
            pendingAutoConfigAfterGrant = true;
            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
            return;
        }
        // READY -> execute full pipeline immediately
        awaitingShizukuReturn = false;
        pendingAutoConfigAfterGrant = false;
        handleShizukuAutoConfig();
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
        pd.setTitle("Автонастройка через Shizuku");
        pd.setMessage("Подключение UserService...");
        pd.setCancelable(false);
        L10n.show(pd);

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
                        SetupGuideDialog.refreshIfShowing();
                        if (success) {
                            HapticEngine.playReactorIgnite(InfoActivity.this, true);
                        }

                        AlertDialog.Builder builder = new AlertDialog.Builder(InfoActivity.this);
                        builder.setTitle(success ? "Автонастройка выполнена" : "Ошибка автонастройки Shizuku");
                        builder.setMessage(message != null ? message : (success
                                ? "Системные права WRITE_SECURE_SETTINGS, служба перехвата, защита Doze и кнопка питания настроены."
                                : "Не удалось выполнить настройку"));
                        builder.setPositiveButton("Понятно", null);
                        L10n.attachDialog(builder.show());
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
                                    : (DnsToggleTileService.class.equals(tileServiceClass)
                                            ? R.drawable.ic_qs_dns
                                            : R.drawable.ic_qs_gemini));
                    sbm.requestAddTileService(
                            comp,
                            tileLabel,
                            Icon.createWithResource(this, tileIconRes),
                            getMainExecutor(),
                            new Consumer<Integer>() {
                                @Override
                                public void accept(Integer result) {
                                    if (result != null && result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                        showObsidianBanner("Плитка добавлена в шторку", true);
                                    }
                                }
                            }
                    );
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        showObsidianBanner("Откройте шторку → Изменить → «" + tileLabel + "»", true);
    }

    private void openOriginPermissions(String packageName) {
        RomProfile.openBackgroundPermissions(this, packageName);
        String message = getPackageName().equals(packageName)
                ? "Включите Автозапуск, Окна из фона и Локскрин"
                : "Разрешите фоновый режим и локскрин для Google";
        showObsidianBanner(message, true);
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

        if (modernShellActive) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_CLEAN_SHIELD, 36, EliteUiComponents.PAL_AMETHYST));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_CLEAN_SHIELD, 34, true));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Системные приложения " + RomProfile.getOsShortLabel(this));
        tvT.setTextSize(14f);
        tvT.setTypeface(AppTypography.medium());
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
        tvTitle.setText("Очистка " + RomProfile.getOsShortLabel(this));
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(AppTypography.medium());
        tvTitle.setTextColor(EliteUiComponents.COL_INK);
        hdrTxt.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Групповые действия · " + RomProfile.getOsShortLabel(this));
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
        final boolean[] selLvl1 = new boolean[]{false};
        final EliteUiComponents.PrecisionSwitchView sw1 = new EliteUiComponents.PrecisionSwitchView(this, selLvl1[0]);
        card.addView(createDebloatOptionRow(
                "Ленты, виджеты и сервисы vivo",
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
        final boolean[] selLvl2 = new boolean[]{false};
        final EliteUiComponents.PrecisionSwitchView sw2 = new EliteUiComponents.PrecisionSwitchView(this, selLvl2[0]);
        sw2.setEnabled(l2Available);
        card.addView(createDebloatOptionRow(
                "Браузер Vivo, клавы и V-Appstore",
                l2Available ? ("Найдено " + l2Count + " · Замена: " + altDesc) : "Защищено или уже оптимизировано",
                sw2,
                l2Available ? selLvl2 : new boolean[]{false}
        ));

        // Toggle 3: Preloaded Chinese Media/Promo
        final boolean[] selLvl3 = new boolean[]{false};
        final EliteUiComponents.PrecisionSwitchView sw3 = new EliteUiComponents.PrecisionSwitchView(this, selLvl3[0]);
        card.addView(createDebloatOptionRow(
                "Китайские видео, читалки и промо",
                report.getLevel3Count() > 0
                        ? ("Найдено " + report.getLevel3Count() + " (Douyin, Kuaishou, Sohu, читалки)")
                        : "Не найдено или уже отключены",
                sw3,
                selLvl3
        ));

        // Selective per-package inspector (collapsible list inside scroll well)
        final List<OriginOsDebloatEngine.DebloatPackageItem> detailedItems =
                OriginOsDebloatEngine.scanDetailedPackages(this);
        final TextView tvStatusBox = new TextView(this);
        final TextView btnRestore = createDialogPillButton("Откат (" + report.getTotalUndoAvailable() + ")", false);

        if (!detailedItems.isEmpty()) {
            final LinearLayout selContainer = new LinearLayout(this);
            selContainer.setOrientation(LinearLayout.VERTICAL);
            selContainer.setVisibility(View.GONE);

            ScrollView selScroll = new ScrollView(this);
            selScroll.setVerticalScrollBarEnabled(false);
            selScroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dpInt(215)
            ));
            final LinearLayout selListBox = new LinearLayout(this);
            selListBox.setOrientation(LinearLayout.VERTICAL);
            selListBox.setPadding(dpInt(10), dpInt(6), dpInt(10), dpInt(6));
            selListBox.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 12f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x1EFFFFFF, 0x0CFFFFFF, 0x06FFFFFF
            ));
            selScroll.addView(selListBox);
            selContainer.addView(selScroll);

            final Runnable[] renderSelRef = new Runnable[1];
            renderSelRef[0] = new Runnable() {
                @Override
                public void run() {
                    selListBox.removeAllViews();
                    List<OriginOsDebloatEngine.DebloatPackageItem> fresh =
                            OriginOsDebloatEngine.scanDetailedPackages(InfoActivity.this);
                    for (int i = 0; i < fresh.size(); i++) {
                        final OriginOsDebloatEngine.DebloatPackageItem item = fresh.get(i);
                        if (i > 0) {
                            View d = createRowDivider(0);
                            selListBox.addView(d);
                        }
                        LinearLayout pRow = new LinearLayout(InfoActivity.this);
                        pRow.setOrientation(LinearLayout.HORIZONTAL);
                        pRow.setGravity(Gravity.CENTER_VERTICAL);
                        pRow.setPadding(dpInt(2), dpInt(7), dpInt(2), dpInt(7));

                        LinearLayout pCol = new LinearLayout(InfoActivity.this);
                        pCol.setOrientation(LinearLayout.VERTICAL);
                        pCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                        TextView tvName = new TextView(InfoActivity.this);
                        tvName.setText(item.label);
                        tvName.setTextSize(12.2f);
                        tvName.setTypeface(AppTypography.medium(InfoActivity.this));
                        tvName.setTextColor(EliteUiComponents.COL_INK);
                        pCol.addView(tvName);

                        boolean disabledOrMuted = !item.enabled || (item.bgMuteOnly && item.mutedInPrefs);
                        String st = !item.enabled ? "Отключён"
                                : (item.bgMuteOnly && item.mutedInPrefs ? "Заморожен (фон)" : "Активен");
                        TextView tvMeta = new TextView(InfoActivity.this);
                        tvMeta.setText("Ур." + item.level + (item.bgMuteOnly ? " · Фон" : "") + " · " + st);
                        tvMeta.setTextSize(10f);
                        tvMeta.setTextColor(disabledOrMuted ? EliteUiComponents.COL_LED_AMBER : EliteUiComponents.COL_SECONDARY);
                        pCol.addView(tvMeta);
                        pRow.addView(pCol);

                        final TextView actBtn = new TextView(InfoActivity.this);
                        actBtn.setText(disabledOrMuted ? "Включить" : (item.bgMuteOnly ? "В сон" : "Откл."));
                        actBtn.setTextSize(11f);
                        actBtn.setTypeface(AppTypography.semiBold(InfoActivity.this));
                        actBtn.setTextColor(disabledOrMuted ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_ACCENT);
                        actBtn.setPadding(dpInt(10), dpInt(5), dpInt(10), dpInt(5));
                        actBtn.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                                dp, 999f, 0x22FFFFFF, 0x16FFFFFF, 0x28FFFFFF, 0x12FFFFFF, 0x06FFFFFF
                        ));
                        final boolean restoreTarget = disabledOrMuted;
                        actBtn.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                GeminiPowerService.performHaptic(InfoActivity.this);
                                actBtn.setEnabled(false);
                                OriginOsDebloatEngine.toggleSinglePackage(
                                        InfoActivity.this,
                                        item.pkg,
                                        restoreTarget,
                                        new OriginOsDebloatEngine.DebloatCallback() {
                                            @Override
                                            public void onProgress(String statusText) {
                                                tvStatusBox.setText(statusText);
                                            }

                                            @Override
                                            public void onComplete(boolean success, String summaryMessage) {
                                                tvStatusBox.setText(summaryMessage);
                                                OriginOsDebloatEngine.AuditReport after =
                                                        OriginOsDebloatEngine.scanSystem(InfoActivity.this);
                                                int u = after.getTotalUndoAvailable();
                                                if (u > 0 && shizukuReady) {
                                                    btnRestore.setText("Откат (" + u + ")");
                                                    btnRestore.setVisibility(View.VISIBLE);
                                                } else if (u == 0) {
                                                    btnRestore.setVisibility(View.GONE);
                                                }
                                                renderSelRef[0].run();
                                                updateStatusIndicators();
                                            }
                                        }
                                );
                            }
                        });
                        pRow.addView(actBtn);
                        selListBox.addView(pRow);
                    }
                }
            };

            LinearLayout selBar = new LinearLayout(this);
            selBar.setOrientation(LinearLayout.HORIZONTAL);
            selBar.setGravity(Gravity.CENTER_VERTICAL);
            selBar.setPadding(0, dpInt(6), 0, dpInt(4));
            selBar.setClickable(true);

            TextView tvSelTitle = new TextView(this);
            tvSelTitle.setText("Выборочно по пакетам (" + detailedItems.size() + ")");
            tvSelTitle.setTextSize(12f);
            tvSelTitle.setTypeface(AppTypography.semiBold(this));
            tvSelTitle.setTextColor(EliteUiComponents.COL_ACCENT);
            tvSelTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            selBar.addView(tvSelTitle);

            final TextView tvSelArrow = new TextView(this);
            tvSelArrow.setText("Список ▾");
            tvSelArrow.setTextSize(11.5f);
            tvSelArrow.setTypeface(AppTypography.semiBold(this));
            tvSelArrow.setTextColor(EliteUiComponents.COL_SECONDARY);
            selBar.addView(tvSelArrow);

            selBar.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    HapticEngine.playDockTick(InfoActivity.this, v);
                    boolean open = selContainer.getVisibility() != View.VISIBLE;
                    if (open) {
                        renderSelRef[0].run();
                    }
                    selContainer.setVisibility(open ? View.VISIBLE : View.GONE);
                    tvSelArrow.setText(open ? "Скрыть ▴" : "Список ▾");
                }
            });
            card.addView(selBar);
            card.addView(selContainer);
        }

        // Status / Live Progress Box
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
            tvStatusBox.setText("Выберите группы вручную. Откат затрагивает только действия KaiAssist. Ранее отключённые приложения можно вернуть по одному.");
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
                    L10n.makeToast(InfoActivity.this, "Выберите хотя бы один уровень очистки", Toast.LENGTH_SHORT).show();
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
        ScrollView outerScroll = new ScrollView(this);
        outerScroll.setVerticalScrollBarEnabled(false);
        outerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        outerScroll.addView(outer);
        dialog.setContentView(outerScroll);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);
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
        tvT.setTypeface(AppTypography.medium());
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

    private TextView createDialogPillButton(String label, boolean primaryCta) {
        TextView btn = new TextView(this);
        btn.setText(label);
        AppTypography.applyButtonLabel(btn, 13f);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dpInt(18), dpInt(11), dpInt(18), dpInt(11));
        if (primaryCta) {
            btn.setTextColor(EliteUiComponents.COL_CTA_INK);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setCornerRadius(999f);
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
        EliteUiComponents.attachPressPhysics(btn, 0.96f);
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
        tvUpdateTitle.setTypeface(AppTypography.medium());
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

    private LinearLayout createLanguageRow() {
        LinearLayout box = new LinearLayout(this);
        L10n.skip(box);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        TextView tvT = new TextView(this);
        tvT.setText("Language / \u042F\u0437\u044B\u043A");
        AppTypography.applyRowTitle(tvT);
        box.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("\u0420\u0443\u0441\u0441\u043A\u0438\u0439 \u00B7 English");
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(2), 0, dpInt(10));
        box.addView(tvS);

        final boolean en = L10n.isEnglish();
        EliteUiComponents.SegmentedChoiceView bar = new EliteUiComponents.SegmentedChoiceView(
                this, new String[]{"\u0420\u0443\u0441\u0441\u043A\u0438\u0439", "English"}, en ? 1 : 0);
        L10n.skip(bar);
        bar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                boolean wantEn = index == 1;
                if (wantEn == L10n.isEnglish()) return;
                L10n.setLanguage(InfoActivity.this, wantEn ? L10n.LANG_EN : L10n.LANG_RU);
                KaiAssistWidgetProvider.requestUpdate(InfoActivity.this);
                HapticEngine.playClick(InfoActivity.this);
                reloadActivityCleanly(true);
            }
        });
        box.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(38)));
        return box;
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
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Уведомление и окно при выходе новой версии");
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

    private LinearLayout createTelemetryConsentToggleRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(15), dpInt(13), dpInt(15), dpInt(13));

        row.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_LOCK_SHIELD, 34, false));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(dpInt(13), 0, dpInt(10), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Техническая телеметрия (152-ФЗ)");
        tvT.setTextSize(14f);
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        col.addView(tvT);

        tvTelemetryConsentSub = new TextView(this);
        tvTelemetryConsentSub.setTextSize(11.5f);
        tvTelemetryConsentSub.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvTelemetryConsentSub);
        row.addView(col);

        boolean granted = TelemetryHelper.isTelemetryConsentGranted(this);
        final EliteUiComponents.PrecisionSwitchView sw = new EliteUiComponents.PrecisionSwitchView(this, granted);
        swTelemetryConsent = sw;
        refreshTelemetryConsentUi();

        final Runnable applyToggle = new Runnable() {
            @Override
            public void run() {
                boolean next = sw.isChecked();
                TelemetryHelper.setTelemetryConsentGranted(InfoActivity.this, next);
                if (next) {
                    OnlineLogManager.recordInfo(InfoActivity.this, "log", "consent_on");
                    OnlineLogManager.flushIfDueAsync(InfoActivity.this, true, true);
                } else {
                    OnlineLogManager.onConsentRevoked(InfoActivity.this);
                }
                GeminiPowerService.performHaptic(InfoActivity.this);
                refreshTelemetryConsentUi();
                L10n.makeToast(
                        InfoActivity.this,
                        next ? "Согласие на тех. телеметрию включено" : "Согласие на телеметрию отозвано (анонимный режим)",
                        Toast.LENGTH_SHORT
                ).show();
            }
        };

        sw.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                applyToggle.run();
            }
        });
        row.addView(sw);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                applyToggle.run();
            }
        });
        return row;
    }

    private void refreshTelemetryConsentUi() {
        boolean granted = TelemetryHelper.isTelemetryConsentGranted(this);
        if (swTelemetryConsent != null && swTelemetryConsent.isChecked() != granted) {
            swTelemetryConsent.setChecked(granted, false);
        }
        if (tvTelemetryConsentSub != null) {
            tvTelemetryConsentSub.setText(granted
                    ? "Согласие активно · отправка Support ID, диагностики и тех. логов на kaistudio.ru (РФ)"
                    : "Отключено · обновления проверяются анонимно без передачи ID");
            tvTelemetryConsentSub.setTextColor(granted ? EliteUiComponents.COL_LED_GREEN : EliteUiComponents.COL_SECONDARY);
        }
    }

    private String getShortKillerLabel() {
        String raw = OemDriverRegistry.getActiveDriver(this).getBatteryAndAntiSleepSpec().killerName;
        if (raw == null || raw.isEmpty()) return "Doze";
        int slash = raw.indexOf('/');
        return slash > 0 ? raw.substring(0, slash).trim() : raw;
    }

    private String formatSystemDriverPassportLine() {
        OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(this);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(this);
        return res.driver.getCompactDriverBadge(res.fingerprint) + " · Профиль v" + cfg.profileVersion;
    }

    private String formatProfileRowSubtitle() {
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(this);
        String srcLabel = "cloud".equals(cfg.source) ? "Облако" : "Встроенный";
        return "v" + cfg.profileVersion + " · " + srcLabel + " · обновить или сбросить";
    }

    private void refreshDriverProfileBadges() {
        if (tvSysRomDriver != null) {
            tvSysRomDriver.setText(formatSystemDriverPassportLine());
        }
        if (tvProfileRowSub != null) {
            tvProfileRowSub.setText(formatProfileRowSubtitle());
        }
    }

    private static TextView findTitleTextView(View root) {
        try {
            ViewGroup wrap = (ViewGroup) root;
            ViewGroup row = (ViewGroup) wrap.getChildAt(0);
            ViewGroup col = (ViewGroup) row.getChildAt(1);
            View title = col.getChildAt(0);
            if (title instanceof TextView) {
                return (TextView) title;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static TextView findSubtitleTextView(View root) {
        try {
            ViewGroup wrap = (ViewGroup) root;
            ViewGroup row = (ViewGroup) wrap.getChildAt(0);
            ViewGroup col = (ViewGroup) row.getChildAt(1);
            View sub = col.getChildAt(1);
            if (sub instanceof TextView) {
                return (TextView) sub;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void showRemoteProfileDialog() {
        OemDriverRegistry.ResolutionResult res = OemDriverRegistry.ensureInitialized(this);
        EffectiveDriverConfig cfg = OemDriverRegistry.getActiveConfig(this);
        String srcLabel = "cloud".equals(cfg.source) ? "Облачный кэш (kaistudio.ru)" : "Встроенный эталон APK";
        String msg = "Драйвер: " + res.driver.getCompactDriverBadge(res.fingerprint)
                + " (" + res.driver.getClass().getSimpleName() + ")\n"
                + "Профиль: v" + cfg.profileVersion + " · " + srcLabel + "\n"
                + "Патчи модели: " + cfg.formatOverridesSummary() + "\n"
                + "Тайминги: mic=" + cfg.micWaitMs + " мс · settle=" + cfg.assistantSettleMs
                + " мс · lock=" + cfg.lockscreenTimeoutMs + " мс";
        L10n.attachDialog(new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Профиль перехвата OEM")
                .setMessage(msg)
                .setPositiveButton("Обновить", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        RemoteProfileManager.syncIfDueAsync(InfoActivity.this, true, new RemoteProfileManager.SyncCallback() {
                            @Override
                            public void onComplete(boolean updated, EffectiveDriverConfig activeConfig, String statusNote) {
                                if (isFinishing() || isDestroyed()) return;
                                refreshDriverProfileBadges();
                                showObsidianBanner(statusNote, updated);
                            }
                        });
                        OnlineLogManager.flushIfDueAsync(InfoActivity.this, true, true);
                    }
                })
                .setNeutralButton("Сбросить кэш", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        RemoteProfileManager.resetToBundledDefaultsAsync(InfoActivity.this, new RemoteProfileManager.SyncCallback() {
                            @Override
                            public void onComplete(boolean updated, EffectiveDriverConfig activeConfig, String statusNote) {
                                if (isFinishing() || isDestroyed()) return;
                                refreshDriverProfileBadges();
                                showObsidianBanner(statusNote, true);
                            }
                        });
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show());
    }

    private void checkUpdatesAndApplyUi(final boolean forceManual) {
        if (forceManual && tvUpdateSub != null) {
            tvUpdateSub.setText("Связь с kaistudio.ru...");
        }
        RemoteProfileManager.syncIfDueAsync(this, forceManual, new RemoteProfileManager.SyncCallback() {
            @Override
            public void onComplete(boolean updated, EffectiveDriverConfig activeConfig, String statusNote) {
                if (isFinishing() || isDestroyed()) return;
                refreshDriverProfileBadges();
            }
        });
        OnlineLogManager.flushIfDueAsync(this, forceManual, forceManual);
        AppUpdateManager.checkForUpdates(this, forceManual, forceManual ? "man" : "ui", new AppUpdateManager.CheckCallback() {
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
                        L10n.makeToast(InfoActivity.this,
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
        applyUpdateUi(info, openDialogIfAvailable, true);
    }

    private void applyUpdateUi(AppUpdateManager.UpdateInfo info, boolean openDialogIfAvailable, boolean allowAutoPopup) {
        String curVer = AppUpdateManager.getShortCurrentVersion(this);
        if (info != null && info.updateAvailable) {
            String verLabel = TextUtils.isEmpty(info.shortVersion) ? info.remoteVersionName : info.shortVersion;
            if (bottomDock != null) {
                bottomDock.setTabBadge(3, true);
            }
            if (cockpitUpdateBanner != null) {
                cockpitUpdateBanner.setVisibility(View.VISIBLE);
            }
            if (tvCockpitUpdateText != null) {
                tvCockpitUpdateText.setText("Доступно обновление v" + verLabel + " · " + formatByteSize(info.apkSizeBytes));
            }
            if (tvUpdateTitle != null) {
                tvUpdateTitle.setText("Доступна v" + verLabel);
                tvUpdateTitle.setTextColor(modernShellActive ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_GOLD);
            }
            if (tvUpdateSub != null) {
                tvUpdateSub.setText(modernShellActive
                        ? ("Установить · " + formatByteSize(info.apkSizeBytes))
                        : ("Текущая " + curVer + " → Новая " + verLabel + " (" + formatByteSize(info.apkSizeBytes) + ") · Установить"));
                tvUpdateSub.setTextColor(EliteUiComponents.COL_SECONDARY);
            }
            UpdateNotificationHelper.showUpdateNotification(this, info, false);
            long curCode = AppUpdateManager.getCurrentVersionCode(this);
            boolean introPending = !TelemetryHelper.isLegalAccepted(this)
                    || GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WELCOME_SHOWN_CODE, 0) < 19
                    || (curCode > 0 && GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, 0) < (int) curCode);
            boolean shouldPop = openDialogIfAvailable
                    || openUpdateDialogOnResult
                    || (allowAutoPopup && !introPending && UpdateNotificationHelper.shouldAutoOpenInAppPopup(this, info.remoteVersionCode));
            openUpdateDialogOnResult = false;
            if (shouldPop && (activeUpdateDialog == null || !activeUpdateDialog.isShowing())) {
                if (openUpdateDialog(info)) {
                    UpdateNotificationHelper.markInAppPopupShown(this, info.remoteVersionCode);
                }
            }
        } else {
            openUpdateDialogOnResult = false;
            UpdateNotificationHelper.cancelUpdateNotification(this);
            if (bottomDock != null) {
                bottomDock.setTabBadge(3, false);
            }
            if (cockpitUpdateBanner != null) {
                cockpitUpdateBanner.setVisibility(View.GONE);
            }
            if (tvUpdateTitle != null) {
                tvUpdateTitle.setText(modernShellActive ? "Обновления OTA" : "Проверить обновления");
                tvUpdateTitle.setTextColor(EliteUiComponents.COL_INK);
            }
            if (tvUpdateSub != null) {
                String notifWarn = AppUpdateManager.isAutoCheckEnabled(this)
                        ? UpdateNotificationHelper.getNotificationBlockReason(this)
                        : null;
                if (notifWarn != null) {
                    tvUpdateSub.setText(modernShellActive
                            ? ("Пуши отключены · v" + curVer)
                            : ("v" + curVer + " · " + notifWarn));
                    tvUpdateSub.setTextColor(EliteUiComponents.COL_LED_AMBER);
                } else {
                    tvUpdateSub.setText(modernShellActive
                            ? ("Актуальна · v" + curVer)
                            : ("Установлена актуальная сборка " + curVer + " · kaistudio.ru"));
                    tvUpdateSub.setTextColor(EliteUiComponents.COL_SECONDARY);
                }
            }
            if (openDialogIfAvailable) {
                L10n.makeToast(this, "Установлена актуальная версия " + curVer, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private boolean openUpdateDialog(final AppUpdateManager.UpdateInfo info) {
        if (info == null || isFinishing() || isDestroyed()) {
            return false;
        }
        if (activeUpdateDialog != null && activeUpdateDialog.isShowing()) {
            return false;
        }
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.70f);
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    dialog.getWindow().getAttributes().setBlurBehindRadius(36);
                } catch (Throwable ignored) {
                }
            }
        }

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dpInt(16), dpInt(16), dpInt(16), dpInt(16));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(18), dpInt(18), dpInt(18), dpInt(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, modernShellActive ? EliteUiComponents.COL_HERO_RADIUS_DP : 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                modernShellActive ? EliteUiComponents.COL_RIM_ACCENT : 0x48D6B370, 0x1AFFFFFF, 0x0AFFFFFF
        ));

        // Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        if (modernShellActive) {
            hdr.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 38, EliteUiComponents.PAL_INDIGO));
        } else {
            hdr.addView(new EliteUiComponents.MonochromeIconWell(
                    this, EliteUiComponents.ICON_DOWNLOAD_UPDATE, 38, true));
        }

        LinearLayout hdrTxt = new LinearLayout(this);
        hdrTxt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hdrLp.setMargins(dpInt(12), 0, 0, 0);
        hdrTxt.setLayoutParams(hdrLp);

        String verLabel = TextUtils.isEmpty(info.shortVersion) ? info.remoteVersionName : info.shortVersion;
        TextView tvTitle = new TextView(this);
        tvTitle.setText("Обновление v" + verLabel);
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(AppTypography.medium());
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
        tvNotes.setLinkTextColor(0xFF38BDF8);
        try {
            android.text.util.Linkify.addLinks(tvNotes, android.text.util.Linkify.WEB_URLS);
            tvNotes.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        } catch (Throwable ignored) {
        }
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

        final TextView btnSkip = createDialogPillButton("Пропустить", false);
        btnSkip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppUpdateManager.setSkippedVersionCode(InfoActivity.this, info.remoteVersionCode);
                dialog.dismiss();
            }
        });
        btnBar.addView(btnSkip);

        final TextView btnLater = createDialogPillButton("Позже", false);
        LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        ltLp.setMargins(dpInt(6), 0, 0, 0);
        btnLater.setLayoutParams(ltLp);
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
                btnSkip.setEnabled(false);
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
                            btnSkip.setEnabled(true);
                            return;
                        }
                        dialog.dismiss();
                        if (!AppUpdateManager.launchPackageInstaller(InfoActivity.this)) {
                            L10n.makeToast(InfoActivity.this, "Не удалось открыть установщик KaiAssist", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });

        card.addView(btnBar);
        outer.addView(card);
        ScrollView outerScroll = new ScrollView(this);
        outerScroll.setVerticalScrollBarEnabled(false);
        outerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        outerScroll.addView(outer);
        dialog.setContentView(outerScroll);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                if (activeUpdateDialog == dialog) {
                    activeUpdateDialog = null;
                }
            }
        });
        activeUpdateDialog = dialog;
        L10n.show(dialog);
        return true;
    }

    /**
     * RF 152-FZ / 156-FZ compliant Legal & Separate Consent Dialog.
     * - Document 1 (Required): User Agreement & AS-IS Disclaimer (unchecked by default).
     * - Document 2 (Optional, strictly separate per Federal Law No. 156-FZ): Consent to technical
     *   telemetry & diagnostics on Russian hosting kaistudio.ru (unchecked by default, revocable anytime).
     * Zero network telemetry or hardware hashes are sent prior to user confirmation.
     */
    private void showLegalConsentDialog(final boolean readOnlyView) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(readOnlyView);
        dialog.setCanceledOnTouchOutside(readOnlyView);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.82f);
        }

        final String supportCode = TelemetryHelper.getSupportCode(this);
        final boolean[] termsChecked = new boolean[]{ readOnlyView && TelemetryHelper.isLegalAccepted(this) };
        final boolean[] telemetryChecked = new boolean[]{ readOnlyView && TelemetryHelper.isTelemetryConsentGranted(this) };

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
                0x488AB4F8, 0x22FFFFFF, 0x18FFFFFF
        ));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Условия и приватность");
        AppTypography.applyModalTitle(tvTitle);
        tvTitle.setTextSize(18f);
        tvTitle.setLineSpacing(dpInt(3), 1f);
        card.addView(tvTitle);

        tvTitle.setPadding(0, 0, 0, dpInt(8));
        addDisclosure(card, "Пользовательское соглашение",
                "Приложение и скрипты для ПК предоставляются «как есть» (AS IS), без гарантий. KAI Studio не отвечает за сбои ОС и прошивки, выдачу системных прав (ADB, Shizuku, Accessibility, WRITE_SECURE), очистку пакетов, изменения DNS и A-GPS или работу сторонних сервисов. KaiAssist не связан с Google LLC и Vivo.");
        if (!BuildFlavor.IS_LITE) addDisclosure(card, "Телеметрия по отдельному согласию",
                "Код поддержки создаётся на телефоне. С вашего согласия на сервер kaistudio.ru в России отправляются код поддержки, модель, процессор, версии ОС, прошивки, приложения, драйвера и Google, статус прав и модулей, обезличенный журнал событий, коды сбоев KaiAssist и число запусков. Голос, экран, список приложений, ФИО и открытый IP не передаются.\n\n"
                        + "При отказе все функции остаются доступны. Проверка обновлений анонимна. Отозвать согласие можно в разделе «Система».");
        TextView idBox = new TextView(this);
        idBox.setText("Код поддержки  " + supportCode + "   ·   Копировать");
        idBox.setTextSize(12.5f);
        idBox.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        idBox.setMinHeight(dpInt(42));
        idBox.setGravity(Gravity.CENTER);
        idBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                boolean ok = SettingsBackupHelper.copyToClipboard(InfoActivity.this, "Support ID", supportCode);
                L10n.makeToast(InfoActivity.this, ok ? "Код скопирован" : "Не удалось скопировать код", Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(idBox);
        LinearLayout linksRow = new LinearLayout(this);
        linksRow.setOrientation(LinearLayout.HORIZONTAL);
        linksRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lrLp.setMargins(0, dpInt(4), 0, dpInt(10));
        linksRow.setLayoutParams(lrLp);

        linksRow.addView(createLegalLinkText("Соглашение ↗", TelemetryHelper.TERMS_URL));
        linksRow.addView(createLegalLinkText("Политика ПДн ↗", TelemetryHelper.PRIVACY_URL));
        linksRow.addView(createLegalLinkText("Согласие ↗", TelemetryHelper.CONSENT_URL));
        card.addView(linksRow);

        // Primary CTA declared early so checkboxes can update its visual readiness
        final TextView btnAccept = new TextView(this);
        btnAccept.setText(readOnlyView ? "Сохранить и закрыть" : "Продолжить");
        AppTypography.applyButtonLabel(btnAccept, 14f);
        btnAccept.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnAccept.setGravity(Gravity.CENTER);
        btnAccept.setSingleLine(true);
        btnAccept.setPadding(dpInt(16), dpInt(13), dpInt(16), dpInt(13));
        btnAccept.setBackground(new EliteUiComponents.ShimmerCtaDrawable(dp, true, true));
        btnAccept.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnAccept, 0.965f);

        final Runnable updateAcceptBtnState = new Runnable() {
            @Override
            public void run() {
                boolean ready = readOnlyView || termsChecked[0];
                btnAccept.setAlpha(ready ? 1f : 0.42f);
            }
        };

        // CHECKBOX 1 (Required): User Agreement (AS IS)
        card.addView(createLegalCheckboxRow(
                "Принимаю соглашение и отказ от ответственности (обязательно)",
                termsChecked,
                readOnlyView,
                updateAcceptBtnState
        ));

        if (!BuildFlavor.IS_LITE) {
            // CHECKBOX 2 (Optional, separate per 156-FZ): Technical Telemetry Consent
            card.addView(createLegalCheckboxRow(
                    "Даю отдельное согласие на обработку телеметрии на kaistudio.ru (РФ) по 152-ФЗ (необязательно)",
                    telemetryChecked,
                    false,
                    null
            ));
        }
        updateAcceptBtnState.run();

        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        acLp.setMargins(0, dpInt(6), 0, readOnlyView ? 0 : dpInt(8));
        btnAccept.setLayoutParams(acLp);
        btnAccept.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                if (!readOnlyView && !termsChecked[0]) {
                    L10n.makeToast(
                            InfoActivity.this,
                            "Чтобы продолжить, отметьте принятие Пользовательского соглашения",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }
                if (!readOnlyView) {
                    TelemetryHelper.markLegalAccepted(InfoActivity.this);
                    TelemetryHelper.setTelemetryConsentGranted(InfoActivity.this, telemetryChecked[0]);
                    if (telemetryChecked[0]) {
                        OnlineLogManager.recordInfo(InfoActivity.this, "log", "consent_on");
                        OnlineLogManager.flushIfDueAsync(InfoActivity.this, true, true);
                    } else {
                        OnlineLogManager.onConsentRevoked(InfoActivity.this);
                    }
                    refreshTelemetryConsentUi();
                    AppUpdateManager.onPackageReplaced(InfoActivity.this);
                    if (Build.VERSION.SDK_INT >= 33 && !UpdateNotificationHelper.hasRuntimeNotificationPermission(InfoActivity.this)) {
                        try {
                            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIFICATIONS);
                        } catch (Throwable ignored) {
                        }
                    }
                    checkUpdatesAndApplyUi(false);
                    if (ProLicenseManager.shouldAllowAutoSync(InfoActivity.this)) {
                        ProLicenseManager.syncIfDueAsync(InfoActivity.this, 0L, new ProLicenseManager.ActivateCallback() {
                            @Override
                            public void onResult(boolean ok, String message, ProLicenseManager.LicenseStatus status) {
                                if (!isFinishing() && !isDestroyed()) {
                                    refreshAiEraserUi();
                                }
                            }
                        });
                    }
                } else {
                    boolean prev = TelemetryHelper.isTelemetryConsentGranted(InfoActivity.this);
                    TelemetryHelper.setTelemetryConsentGranted(InfoActivity.this, telemetryChecked[0]);
                    if (telemetryChecked[0]) {
                        OnlineLogManager.recordInfo(InfoActivity.this, "log", "consent_on");
                        OnlineLogManager.flushIfDueAsync(InfoActivity.this, true, true);
                    } else {
                        OnlineLogManager.onConsentRevoked(InfoActivity.this);
                    }
                    refreshTelemetryConsentUi();
                    if (prev != telemetryChecked[0]) {
                        L10n.makeToast(
                                InfoActivity.this,
                                telemetryChecked[0]
                                        ? "Согласие на тех. телеметрию включено"
                                        : "Согласие на телеметрию отозвано (анонимный режим)",
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                }
                dialog.dismiss();
                if (!readOnlyView && getWindow() != null && getWindow().getDecorView() != null) {
                    showPostConsentIntroIfNeeded(getWindow().getDecorView());
                }
            }
        });
        card.addView(btnAccept);

        if (!readOnlyView) {
            TextView btnDecline = new TextView(this);
            btnDecline.setText("Не согласен — выйти");
            btnDecline.setTextSize(13f);
            btnDecline.setTypeface(AppTypography.medium(this));
            btnDecline.setTextColor(EliteUiComponents.COL_SECONDARY);
            btnDecline.setGravity(Gravity.CENTER);
            btnDecline.setPadding(dpInt(14), dpInt(11), dpInt(14), dpInt(11));
            btnDecline.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 999f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x24FFFFFF, 0x1AFFFFFF, 0x14FFFFFF
            ));
            btnDecline.setClickable(true);
            btnDecline.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            btnDecline.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    finish();
                }
            });
            card.addView(btnDecline);
        }

        outer.addView(card);
        scrollOuter.addView(outer);
        dialog.setContentView(scrollOuter);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);
    }

    private void addDisclosure(LinearLayout card, String title, String detail) {
        TextView heading = new TextView(this);
        AppTypography.applyRowTitle(heading);
        heading.setText(title);
        heading.setPadding(0, dpInt(8), 0, dpInt(4));
        card.addView(heading);
        TextView body = new TextView(this);
        AppTypography.applyBody(body);
        body.setTextColor(EliteUiComponents.COL_PLATINUM);
        body.setLineSpacing(dpInt(2), 1f);
        body.setText(detail);
        card.addView(body);
    }

    private TextView createLegalLinkText(String label, final String url) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11.5f);
        tv.setTypeface(AppTypography.medium(this));
        tv.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        tv.setPadding(dpInt(7), dpInt(6), dpInt(7), dpInt(6));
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

    private LinearLayout createLegalCheckboxRow(String text, final boolean[] stateHolder, final boolean locked, final Runnable onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(12), dpInt(10), dpInt(12), dpInt(10));
        row.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 14f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x2AFFFFFF, 0x14FFFFFF, 0x0CFFFFFF
        ));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rLp.setMargins(0, 0, 0, dpInt(8));
        row.setLayoutParams(rLp);

        final TextView box = new TextView(this);
        box.setGravity(Gravity.CENTER);
        box.setTextSize(13f);
        box.setTypeface(AppTypography.bold(this));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dpInt(22), dpInt(22));
        bLp.setMargins(0, 0, dpInt(11), 0);
        box.setLayoutParams(bLp);

        TextView lbl = new TextView(this);
        lbl.setText(text);
        lbl.setTextSize(11.8f);
        lbl.setTypeface(AppTypography.medium(this));
        lbl.setLineSpacing(dpInt(2), 1f);
        lbl.setTextColor(locked ? EliteUiComponents.COL_SECONDARY : EliteUiComponents.COL_INK);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable render = new Runnable() {
            @Override
            public void run() {
                boolean checked = stateHolder[0];
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dpInt(6));
                if (checked) {
                    bg.setColor(locked ? 0x665B95FF : 0xFF5B95FF);
                    box.setText("✓");
                    box.setTextColor(Color.WHITE);
                } else {
                    bg.setColor(0xFF0A0D14);
                    bg.setStroke(dpInt(1), 0x66FFFFFF);
                    box.setText("");
                }
                box.setBackground(bg);
            }
        };
        render.run();

        row.addView(box);
        row.addView(lbl);
        if (!locked) {
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    GeminiPowerService.performHaptic(InfoActivity.this);
                    stateHolder[0] = !stateHolder[0];
                    render.run();
                    if (onChange != null) {
                        onChange.run();
                    }
                }
            });
        }
        return row;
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

        final int verCodeToSave = (int) Math.max(52L, AppUpdateManager.getCurrentVersionCode(this));
        final Runnable markShown = new Runnable() {
            @Override
            public void run() {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_WELCOME_SHOWN_CODE, verCodeToSave);
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_WHATS_NEW_SHOWN_CODE, verCodeToSave);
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
                0x488AB4F8, 0x22FFFFFF, 0x18FFFFFF
        ));
        EliteUiComponents.TiltLightController.registerView(card);

        // Top studio brand header with volumetric halo behind KAI Studio monogram
        LinearLayout crestRow = new LinearLayout(this);
        crestRow.setOrientation(LinearLayout.HORIZONTAL);
        crestRow.setGravity(Gravity.CENTER_VERTICAL);
        crestRow.addView(new EliteUiComponents.KaiMonogramView(this, 36, true));

        TextView tvBadge = new TextView(this);
        tvBadge.setText("KAI Studio");
        AppTypography.applyCardTitle(tvBadge);
        tvBadge.setTextSize(16f);
        tvBadge.setPadding(dpInt(10), 0, 0, 0);
        tvBadge.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        crestRow.addView(tvBadge);

        TextView tvVerTag = new TextView(this);
        tvVerTag.setText("v" + AppUpdateManager.getShortCurrentVersion(this));
        AppTypography.applyMonoData(tvVerTag, 11.5f, false);
        tvVerTag.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        crestRow.addView(tvVerTag);
        card.addView(crestRow);

        // Main Headline
        TextView tvHeadline = new TextView(this);
        tvHeadline.setText("Быстрый старт KaiAssist");
        AppTypography.applyModalTitle(tvHeadline);
        tvHeadline.setLineSpacing(dpInt(3), 1f);
        tvHeadline.setPadding(0, dpInt(12), 0, dpInt(4));
        card.addView(tvHeadline);

        TextView tvLead = new TextView(this);
        tvLead.setText("Бесплатная утилита без Root для OriginOS и ColorOS. Как быстро всё настроить с нуля:");
        AppTypography.applyBody(tvLead);
        tvLead.setLineSpacing(dpInt(2), 1f);
        tvLead.setPadding(0, 0, 0, dpInt(12));
        card.addView(tvLead);

        View topDiv = createRowDivider(0);
        LinearLayout.LayoutParams tdLp = (LinearLayout.LayoutParams) topDiv.getLayoutParams();
        tdLp.setMargins(0, 0, 0, dpInt(10));
        card.addView(topDiv);

        card.addView(createWelcomePillarRow(EliteUiComponents.ICON_TERMINAL_BOLT,
                "1. Права за 15 сек (ПК или Shizuku)",
                "Запустите Setup_Gemini_OriginOS.bat на ПК или «Автонастройку» через Shizuku во вкладке «Система»."));
        card.addView(createWelcomePillarRow(EliteUiComponents.ICON_POWER,
                "2. Кнопка питания и фон прошивки",
                "На удержание питания оставьте " + RomProfile.getVoiceAssistantName(this)
                        + " (KaiAssist перехватит его сам), а для Google и KaiAssist включите Автозапуск и Экран блокировки."));
        card.addView(createWelcomePillarRow(EliteUiComponents.ICON_BELL_BOOST,
                "3. Пуши 24/7, Студия стиля и Клава",
                "Разблокируйте спящие уведомления в «Пуши и права» на Главной и настройте аниме-значки или KaiКлавиатуру в «Студии стиля»."));

        // Primary CTA: Interactive Step-by-Step Setup Wizard
        TextView btnWizard = new TextView(this);
        btnWizard.setText("Открыть мастер настройки");
        AppTypography.applyButtonLabel(btnWizard, 13.5f);
        btnWizard.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnWizard.setGravity(Gravity.CENTER);
        btnWizard.setSingleLine(true);
        btnWizard.setPadding(dpInt(16), dpInt(12), dpInt(16), dpInt(12));
        btnWizard.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f, EliteUiComponents.COL_CTA_BG, EliteUiComponents.COL_CTA_BG,
                0x00000000, 0x00000000, 0x00000000
        ));
        btnWizard.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnWizard, 0.97f);
        LinearLayout.LayoutParams bwLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bwLp.topMargin = dpInt(10);
        btnWizard.setLayoutParams(bwLp);
        btnWizard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                markShown.run();
                dialog.dismiss();
                openSetupGuide(SetupGuideDialog.TAB_STEPS);
            }
        });
        card.addView(btnWizard);

        // Secondary CTA: Full Offline Guide & README
        TextView btnFullGuide = new TextView(this);
        btnFullGuide.setText("Полный гайд от А до Я (офлайн)");
        btnFullGuide.setTextSize(13f);
        btnFullGuide.setTypeface(AppTypography.semiBold(this));
        btnFullGuide.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        btnFullGuide.setGravity(Gravity.CENTER);
        btnFullGuide.setSingleLine(true);
        btnFullGuide.setPadding(dpInt(16), dpInt(11), dpInt(16), dpInt(11));
        btnFullGuide.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 999f, 0x225B95FF, 0x1A5B95FF,
                0x5267E8F9, 0x22FFFFFF, 0x18FFFFFF
        ));
        btnFullGuide.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnFullGuide, 0.97f);
        LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bgLp.topMargin = dpInt(8);
        btnFullGuide.setLayoutParams(bgLp);
        btnFullGuide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                markShown.run();
                dialog.dismiss();
                startActivity(new Intent(InfoActivity.this, FullGuideActivity.class));
            }
        });
        card.addView(btnFullGuide);

        // Quiet Dismiss Link
        TextView btnContinue = new TextView(this);
        btnContinue.setText(manualOpen ? "Закрыть" : "Продолжить к приложению");
        btnContinue.setTextSize(12.8f);
        btnContinue.setTypeface(AppTypography.medium(this));
        btnContinue.setTextColor(EliteUiComponents.COL_SECONDARY);
        btnContinue.setGravity(Gravity.CENTER);
        btnContinue.setSingleLine(true);
        btnContinue.setPadding(dpInt(16), dpInt(12), dpInt(16), dpInt(4));
        btnContinue.setClickable(true);
        btnContinue.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        btnContinue.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                markShown.run();
                dialog.dismiss();
            }
        });
        card.addView(btnContinue);

        outer.addView(card);
        scrollOuter.addView(outer);
        dialog.setContentView(scrollOuter);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
        }
        L10n.show(dialog);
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
        tvT.setTypeface(AppTypography.medium());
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

    private static final int REQUEST_PERSONALIZATION = 634;

    private LinearLayout createPersonalizationRow() {
        return ModernShellRenderer.createChromaticSheetNavRow(this, dp,
                EliteUiComponents.ICON_LAYERS, EliteUiComponents.PAL_AMETHYST,
                "Студия стиля", "Обои, значки и шрифты", true, v ->
                        startActivityForResult(new Intent(this, PersonalizationActivity.class), REQUEST_PERSONALIZATION));
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PERSONALIZATION && resultCode == RESULT_OK) {
            reloadActivityCleanly(true);
        }
    }

    private LinearLayout createThemeSelectorRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        TextView tvT = new TextView(this);
        tvT.setText("Оптический фон и сцена");
        AppTypography.applyRowTitle(tvT);
        box.addView(tvT);

        int activeStyle = EliteUiComponents.getActiveResolvedStyle();
        String agslChoice = (activeStyle == UiShellTheme.RESOLVED_ORIGIN7) ? "Origin 7"
                : (activeStyle == UiShellTheme.RESOLVED_COLOR17 ? "Color 17" : "Титан");
        TextView tvS = new TextView(this);
        tvS.setText("«" + agslChoice + "» — GPU-шейдер 120 FPS с откликом на гироскоп · автопауза при экономии заряда");
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(2), 0, dpInt(10));
        box.addView(tvS);

        int savedTheme = getSavedBgTheme();
        int pickerIdx = (savedTheme == CinematicVideoBgView.THEME_ASTROLABE) ? 1
                : (savedTheme == CinematicVideoBgView.THEME_SILK ? 2
                : (savedTheme == CinematicVideoBgView.THEME_STUDIO_MATTE ? 3 : 0));
        EliteUiComponents.SegmentedChoiceView picker = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{agslChoice, "Аврора", "Гаргантюа", "Матовый"},
                pickerIdx
        );
        picker.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                int mapped = (index == 1) ? CinematicVideoBgView.THEME_ASTROLABE
                        : (index == 2 ? CinematicVideoBgView.THEME_SILK
                        : (index == 3 ? CinematicVideoBgView.THEME_STUDIO_MATTE : CinematicVideoBgView.THEME_TITANIUM));
                saveBgTheme(mapped);
                HapticEngine.playClick(InfoActivity.this);
                if (videoBgView != null) {
                    videoBgView.setBackgroundTheme(mapped);
                    boolean masterOn = GeminiPowerService.isMasterEnabled(InfoActivity.this);
                    videoBgView.setLiveVideoEnabled(masterOn && mapped != CinematicVideoBgView.THEME_STUDIO_MATTE);
                    videoBgView.setActiveEnergy(masterOn);
                }
                if (tvStyleSheetSub != null) {
                    int g = GeminiPowerService.getPrefInt(InfoActivity.this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
                    String gLbl = (g == EliteUiComponents.GLASS_LIGHT) ? "Лёгкое"
                            : (g == EliteUiComponents.GLASS_CONTRAST ? "Контраст" : "Баланс");
                    tvStyleSheetSub.setText("Студия стиля · " + getBgThemeDisplayName(mapped) + " · " + gLbl);
                }
                updateVideoToggleIcon();
            }
        });
        box.addView(picker, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(38)));
        return box;
    }

    private LinearLayout createPushBoosterRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));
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
        colLp.setMargins(dpInt(14), 0, dpInt(8), 0);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(this);
        tvT.setText("Фикс уведомлений и сна " + RomProfile.getOsShortLabel(this));
        AppTypography.applyRowTitle(tvT);
        col.addView(tvT);

        int cachedFound = OriginOsTweaksEngine.getCachedPushAppsCountAsync(this, null);
        final TextView tvS = new TextView(this);
        final String killerName = RomProfile.getOsShortLabel(this) + " " + getShortKillerLabel();
        tvS.setText(cachedFound >= 0
                ? ("Снять усыпление " + killerName + " для Telegram, банков и KaiAssist (" + cachedFound + " найд.)")
                : ("Снять усыпление " + killerName + " для Telegram, банков и KaiAssist"));
        if (cachedFound < 0) {
            OriginOsTweaksEngine.getCachedPushAppsCountAsync(this, new OriginOsTweaksEngine.IntCallback() {
                @Override
                public void onResult(int count) {
                    if (isFinishing() || isDestroyed()) return;
                    tvS.setText("Снять усыпление " + killerName + " для Telegram, банков и KaiAssist (" + count + " найд.)");
                }
            });
        }
        AppTypography.applyBody(tvS);
        tvS.setPadding(0, dpInt(2), 0, 0);
        col.addView(tvS);
        row.addView(col);

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(20f);
        chev.setTextColor(EliteUiComponents.COL_TERTIARY);
        row.addView(chev);
        return row;
    }

    private LinearLayout createGlassStudioRow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpInt(16), dpInt(14), dpInt(16), dpInt(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_PALETTE_GLASS, 34, false));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(14), 0, 0, 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(this);
        tvT.setText("Плотность поверхностей");
        AppTypography.applyRowTitle(tvT);
        txt.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText("Прозрачность карточек при включённом 3D-фоне");
        AppTypography.applyBody(tvS);
        txt.addView(tvS);
        head.addView(txt);
        box.addView(head);

        int savedGlass = GeminiPowerService.getPrefInt(this, GeminiPowerService.PREF_GLASS_PRESET, EliteUiComponents.GLASS_BALANCED);
        EliteUiComponents.SegmentedChoiceView glassBar = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{"Лёгкое", "Баланс", "Контраст"},
                savedGlass
        );
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(38));
        gLp.setMargins(0, dpInt(10), 0, dpInt(12));
        glassBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(int index) {
                GeminiPowerService.setPrefInt(InfoActivity.this, GeminiPowerService.PREF_GLASS_PRESET, index);
                GeminiPowerService.performHaptic(InfoActivity.this);
                EliteUiComponents.applyGlassPreset(index);
                reloadActivityCleanly(false);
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
        tvGT.setText("Параллакс по гироскопу");
        AppTypography.applyRowTitle(tvGT);
        tvGT.setTextSize(13.5f);
        gyroCol.addView(tvGT);

        TextView tvGS = new TextView(this);
        tvGS.setText("Мягкий сдвиг 3D-фона при наклоне телефона");
        AppTypography.applyBody(tvGS);
        tvGS.setTextSize(11.5f);
        gyroCol.addView(tvGS);
        gyroRow.addView(gyroCol);

        final EliteUiComponents.PrecisionSwitchView swGyro = new EliteUiComponents.PrecisionSwitchView(
                this, GeminiPowerService.isPrefEnabled(this, GeminiPowerService.PREF_GYRO_PARALLAX_V391, true)
        );
        swGyro.setOnToggleListener(new EliteUiComponents.PrecisionSwitchView.OnToggleListener() {
            @Override
            public void onToggle(boolean checked) {
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_GYRO_PARALLAX_V391, checked);
                HapticEngine.playClick(InfoActivity.this);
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
                GeminiPowerService.setPrefEnabled(InfoActivity.this, GeminiPowerService.PREF_GYRO_PARALLAX_V391, next);
                HapticEngine.playClick(InfoActivity.this, v);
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
        if (modernShellActive) {
            head.addView(new EliteUiComponents.ChromaticSquircleIconView(
                    this, EliteUiComponents.ICON_DNS_SHIELD, 36, EliteUiComponents.PAL_CYAN));
        } else {
            head.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DNS_SHIELD, 32, false));
        }

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(dpInt(11), 0, 0, 0);
        txt.setLayoutParams(tLp);

        TextView tvT = new TextView(this);
        tvT.setText("Частный DNS (системный DoT)");
        tvT.setTextSize(13.5f);
        tvT.setTypeface(AppTypography.medium());
        tvT.setTextColor(EliteUiComponents.COL_INK);
        txt.addView(tvT);

        final TextView tvCur = new TextView(this);
        tvPrivateDnsCur = tvCur;
        tvCur.setText("Текущий: " + OriginOsTweaksEngine.getCurrentPrivateDnsLabel(this));
        tvCur.setTextSize(11f);
        tvCur.setTextColor(EliteUiComponents.COL_GOLD);
        txt.addView(tvCur);
        head.addView(txt);

        TextView btnCustomDns = new TextView(this);
        btnCustomDns.setText("Свой DoT");
        AppTypography.applyButtonLabel(btnCustomDns, modernShellActive ? 11.2f : 11f);
        if (modernShellActive) {
            btnCustomDns.setTextColor(0xE8EEF4FF);
            btnCustomDns.setPadding(dpInt(11), dpInt(6), dpInt(11), dpInt(6));
            GradientDrawable dnsBtnBg = new GradientDrawable();
            dnsBtnBg.setCornerRadius(dpInt(999));
            dnsBtnBg.setColor(0x80121622);
            dnsBtnBg.setStroke(Math.max(1, (int) (0.75f * dp + 0.5f)), 0x24FFFFFF);
            btnCustomDns.setBackground(dnsBtnBg);
        } else {
            btnCustomDns.setTextColor(EliteUiComponents.COL_ACCENT);
            btnCustomDns.setPadding(dpInt(10), dpInt(6), dpInt(10), dpInt(6));
            btnCustomDns.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 999f, EliteUiComponents.COL_ACCENT_SOFT, EliteUiComponents.COL_ACCENT_SOFT,
                    0x365B95FF, 0x225B95FF, 0x165B95FF
            ));
        }
        btnCustomDns.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                OriginOsLabDialogs.showCustomDnsDialog(InfoActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        refreshLabMiniDashboard();
                    }
                });
            }
        });
        head.addView(btnCustomDns);
        box.addView(head);

        int curPreset = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(this);
        int barIdx = (curPreset == OriginOsTweaksEngine.DNS_CUSTOM) ? -1 : curPreset;
        EliteUiComponents.SegmentedChoiceView dnsBar = new EliteUiComponents.SegmentedChoiceView(
                this,
                new String[]{"Авто", "Выкл", "Яндекс", "Яндекс+"},
                barIdx
        );
        dnsPresetBar = dnsBar;
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(36));
        dLp.setMargins(0, dpInt(9), 0, 0);
        dnsBar.setOnChoiceSelectedListener(new EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener() {
            @Override
            public void onChoiceSelected(final int index) {
                GeminiPowerService.performHaptic(InfoActivity.this);
                boolean ok = OriginOsTweaksEngine.applyPrivateDnsPreset(InfoActivity.this, index);
                if (ok) {
                    tvCur.setText("Текущий: " + OriginOsTweaksEngine.getPrivateDnsLabelForPreset(index));
                    refreshLabMiniDashboard();
                    tvCur.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing() && !isDestroyed()) {
                                refreshLabMiniDashboard();
                            }
                        }
                    }, 400L);
                } else {
                    int actual = OriginOsTweaksEngine.getCurrentPrivateDnsPreset(InfoActivity.this);
                    if (dnsPresetBar != null) {
                        dnsPresetBar.setSelectedIndex(actual, true);
                    }
                    L10n.makeToast(InfoActivity.this, "Нужно право WRITE_SECURE_SETTINGS или активный Shizuku", Toast.LENGTH_LONG).show();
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
        tvT.setTypeface(AppTypography.medium());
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
            public void triggerShizukuAction() {
                InfoActivity.this.handleShizukuStepClick();
            }

            @Override
            public void triggerShizukuAutoConfig() {
                InfoActivity.this.handleShizukuStepClick();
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

    private LinearLayout buildAiEraserStudioCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpInt(16), dpInt(15), dpInt(16), dpInt(15));
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(card, dp, 22f, true);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardLp.setMargins(0, dpInt(12), 0, dpInt(4));
        card.setLayoutParams(cardLp);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                startActivity(new Intent(InfoActivity.this, AiEraserActivity.class));
            }
        });

        header.addView(new EliteUiComponents.MonochromeIconWell(this, EliteUiComponents.ICON_DESIGN_CRAFT, 38, true));

        LinearLayout txtCol = new LinearLayout(this);
        txtCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams txtLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        txtLp.setMargins(dpInt(13), 0, dpInt(8), 0);
        txtCol.setLayoutParams(txtLp);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("AI-Студия Pro");
        AppTypography.applyCardTitle(tvTitle);
        tvTitle.setSingleLine(true);
        titleRow.addView(tvTitle);

        tvEraserBadge = new TextView(this);
        tvEraserBadge.setText("5/5");
        tvEraserBadge.setTextSize(10.5f);
        tvEraserBadge.setTypeface(AppTypography.monoSemiBold(this));
        tvEraserBadge.setPadding(dpInt(8), dpInt(2), dpInt(8), dpInt(2));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bLp.setMargins(dpInt(8), 0, 0, 0);
        tvEraserBadge.setLayoutParams(bLp);
        titleRow.addView(tvEraserBadge);
        txtCol.addView(titleRow);

        tvEraserStatusSub = new TextView(this);
        tvEraserStatusSub.setText("Ластик · Замена фона · Замена объектов · Образы (100% офлайн)");
        AppTypography.applyBody(tvEraserStatusSub);
        tvEraserStatusSub.setPadding(0, dpInt(3), 0, 0);
        txtCol.addView(tvEraserStatusSub);
        header.addView(txtCol);

        card.addView(header);

        // Action row: Launch Studio (Primary) + Pro Key (Secondary)
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpInt(42));
        brLp.setMargins(0, dpInt(13), 0, 0);
        btnRow.setLayoutParams(brLp);

        TextView btnOpen = new TextView(this);
        btnOpen.setText("Открыть студию");
        btnOpen.setGravity(Gravity.CENTER);
        btnOpen.setSingleLine(true);
        btnOpen.setTextSize(13f);
        btnOpen.setTypeface(AppTypography.bold(this));
        btnOpen.setTextColor(EliteUiComponents.COL_CTA_INK);
        GradientDrawable openBg = new GradientDrawable();
        openBg.setCornerRadius(dpInt(999));
        openBg.setColor(EliteUiComponents.COL_CTA_BG);
        btnOpen.setBackground(openBg);
        btnOpen.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnOpen, 0.96f);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                startActivity(new Intent(InfoActivity.this, AiEraserActivity.class));
            }
        });
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f);
        openLp.setMargins(0, 0, dpInt(8), 0);
        btnOpen.setLayoutParams(openLp);
        btnRow.addView(btnOpen);

        btnEraserKey = new TextView(this);
        btnEraserKey.setText("Ключ Pro");
        btnEraserKey.setGravity(Gravity.CENTER);
        btnEraserKey.setSingleLine(true);
        btnEraserKey.setTextSize(13f);
        btnEraserKey.setTypeface(AppTypography.semiBold(this));
        btnEraserKey.setTextColor(EliteUiComponents.COL_INK);
        GradientDrawable keyBg = new GradientDrawable();
        keyBg.setCornerRadius(dpInt(999));
        keyBg.setColor(0x22FFFFFF);
        keyBg.setStroke(dpInt(1), 0x30FFFFFF);
        btnEraserKey.setBackground(keyBg);
        btnEraserKey.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnEraserKey, 0.96f);
        btnEraserKey.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HapticEngine.playClick(InfoActivity.this, v);
                ProLicenseDialogs.showProLicenseDialog(InfoActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        refreshAiEraserUi();
                    }
                });
            }
        });
        btnEraserKey.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.75f));
        btnRow.addView(btnEraserKey);

        card.addView(btnRow);
        refreshAiEraserUi();
        return card;
    }

    private void refreshAiEraserUi() {
        if (BuildFlavor.IS_LITE || tvEraserBadge == null || tvEraserStatusSub == null) {
            return;
        }
        ProLicenseManager.LicenseStatus st = ProLicenseManager.getStatus(this);
        boolean modelReady = AiModelManager.isSuiteReady(this);
        boolean ultraReady = AiModelManager.isUltraReady(this);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dpInt(99));
        if (st.isPro) {
            tvEraserBadge.setText(ultraReady ? "PRO · ULTRA" : "PRO");
            tvEraserBadge.setTextColor(modernShellActive ? 0xFF6EE7B7 : EliteUiComponents.COL_LED_GREEN);
            badgeBg.setColor(modernShellActive ? 0x460D2A24 : 0x2632D583);
            if (modernShellActive) badgeBg.setStroke(dpInt(1), 0x6634D399);
        } else if (st.trialRemaining > 0) {
            tvEraserBadge.setText(st.trialRemaining + "/" + ProLicenseManager.FREE_TRIAL_LIMIT);
            tvEraserBadge.setTextColor(modernShellActive ? 0xFFEAF2FF : EliteUiComponents.COL_CYAN_ICE);
            badgeBg.setColor(modernShellActive ? 0x46121C3A : 0x2438BDF8);
            if (modernShellActive) badgeBg.setStroke(dpInt(1), 0x55A5C4FF);
        } else if (st.needsOnlineRenew) {
            tvEraserBadge.setText("СИНК PRO");
            tvEraserBadge.setTextColor(EliteUiComponents.COL_LED_AMBER);
            badgeBg.setColor(modernShellActive ? 0x462E200C : 0x26F5A524);
            if (modernShellActive) badgeBg.setStroke(dpInt(1), 0x66FBBF24);
        } else {
            tvEraserBadge.setText("PRO");
            tvEraserBadge.setTextColor(EliteUiComponents.COL_LED_AMBER);
            badgeBg.setColor(modernShellActive ? 0x462E200C : 0x26F5A524);
            if (modernShellActive) badgeBg.setStroke(dpInt(1), 0x66FBBF24);
        }
        tvEraserBadge.setBackground(badgeBg);

        if (btnEraserKey != null) {
            btnEraserKey.setText(st.isPro ? "PRO · ID" : "Доступ PRO");
        }

        if (st.isPro) {
            tvEraserStatusSub.setText(ultraReady
                    ? "Удаление объектов и замена фона"
                    : (modelReady
                    ? "Редактор готов · Можно загрузить Ultra"
                    : "Откройте студию для загрузки модели"));
        } else if (st.needsOnlineRenew) {
            tvEraserStatusSub.setText("Истёк офлайн-запас (48 ч) · Нажмите «Доступ PRO» для проверки в сети");
        } else if (st.trialRemaining > 0) {
            tvEraserStatusSub.setText(ultraReady
                    ? "Ultra AI + Умный выбор · Пробных: " + st.trialRemaining + " из " + ProLicenseManager.FREE_TRIAL_LIMIT
                    : (modelReady
                            ? "LaMa Pro + Умный выбор · Пробных: " + st.trialRemaining + " из " + ProLicenseManager.FREE_TRIAL_LIMIT
                            : "Умный ластик + Ultra Диффузия · " + st.trialRemaining + " пробных офлайн"));
        } else {
            tvEraserStatusSub.setText("Пробные удаления завершены · Подключите PRO по вашему ID");
        }
    }

    private void refreshCommunityPulse(boolean force) {
        if (BuildFlavor.IS_LITE) return;
        CommunityPulseClient.fetchAsync(force, snap -> {
            if (isFinishing() || isDestroyed()) return;
            updateCommunityPulseUi(snap);
        });
    }

    private void updateCommunityPulseUi(CommunityPulseClient.Snapshot snap) {
        if (BuildFlavor.IS_LITE) return;
        if (headerOnlineBadge != null && headerOnlineText != null) {
            boolean show = (snap != null && snap.online > 0 && currentTab == 0);
            if (show) {
                String label = CommunityPulseClient.formatCount(snap.online)
                        + (L10n.isEnglish() ? " online" : " онлайн");
                headerOnlineText.setText(label);
                if (headerOnlineBadge.getVisibility() != View.VISIBLE) {
                    headerOnlineBadge.setAlpha(0f);
                    headerOnlineBadge.setVisibility(View.VISIBLE);
                    headerOnlineBadge.animate().alpha(1f).setDuration(260L).start();
                }
                EliteUiComponents.attachBreathingPulse(headerOnlineDot, true);
            } else {
                EliteUiComponents.attachBreathingPulse(headerOnlineDot, false);
                headerOnlineBadge.setVisibility(View.GONE);
            }
        }
        if (tvSysColophon != null) {
            if (snap != null && snap.online > 0) {
                String text = L10n.isEnglish()
                        ? ("KAI Studio · ● " + CommunityPulseClient.formatCount(snap.online)
                                + " online · " + CommunityPulseClient.formatCount(snap.totalDevices) + " devices")
                        : ("KAI Studio · ● " + CommunityPulseClient.formatCount(snap.online)
                                + " онлайн · " + CommunityPulseClient.formatCount(snap.totalDevices) + " устройств");
                tvSysColophon.setText(text);
            } else {
                tvSysColophon.setText(L10n.isEnglish()
                        ? "Independent app by KAI Studio"
                        : "Независимое приложение KAI Studio");
            }
        }
    }

    private String formatByteSize(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.2f МБ", bytes / (1024.0 * 1024.0));
        }
        long kb = Math.max(1L, bytes / 1024L);
        return kb + " КБ";
    }

    private void addVivoUnbanRows(LinearLayout sheet) {
        sheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_PROMPT_SPARK, EliteUiComponents.PAL_ROSE,
                "Большие модели ИИ Vivo (офлайн) · PRO",
                "Пауза перехвата 2 мин · загрузка офлайн-моделей OriginOS",
                true,
                v -> {
                    HapticEngine.playClick(InfoActivity.this, v);
                    VivoNativeAiHelper.openVivoOfflineModelsScreen(InfoActivity.this);
                }
        ));
        sheet.addView(ModernShellRenderer.createChromaticSheetNavRow(
                this, dp,
                EliteUiComponents.ICON_DESIGN_CRAFT, EliteUiComponents.PAL_CYAN,
                "Ластик Vivo (родной NPU · без VPN) · PRO",
                "Запуск встроенного удаления объектов с фото в один тап",
                false,
                v -> {
                    HapticEngine.playClick(InfoActivity.this, v);
                    VivoNativeAiHelper.launchVivoNativeEraser(InfoActivity.this, null);
                }
        ));
    }

    private TextView findSheetNavSubtitleTextView(LinearLayout wrap) {
        if (wrap == null || wrap.getChildCount() == 0) return null;
        View row = wrap.getChildAt(0);
        if (!(row instanceof LinearLayout)) return null;
        LinearLayout r = (LinearLayout) row;
        if (r.getChildCount() < 2) return null;
        View col = r.getChildAt(1);
        if (!(col instanceof LinearLayout)) return null;
        LinearLayout c = (LinearLayout) col;
        if (c.getChildCount() < 2) return null;
        View sub = c.getChildAt(1);
        return (sub instanceof TextView) ? (TextView) sub : null;
    }

    private int dpInt(int v) {
        return (int) (v * dp + 0.5f);
    }
}
