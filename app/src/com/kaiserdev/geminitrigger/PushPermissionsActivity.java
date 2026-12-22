package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Full-screen interactive Push & Permissions Unlocker for Chinese Android ROMs
 * (OriginOS, ColorOS, HyperOS). Lets the user choose any installed apps and toggle
 * granular unlock modules (Notifications, Anti-Sleep/Doze, 24/7 Background Net,
 * Overlay/Special ops, Google FCM channel), execute them via Shizuku, revert cleanly,
 * or export/share a ready-to-run PC ADB script.
 */
public final class PushPermissionsActivity extends Activity {

    private static final int FILTER_ACTIVE = 0;
    private static final int FILTER_INACTIVE = 1;

    private static final int COL_BG = 0xFF070A12;
    private static final int COL_CARD = 0xFF111726;
    private static final int COL_CARD_ACTIVE = 0xFF182540;
    private static final int COL_WELL = 0xFF0C111E;
    private static final int COL_BORDER = 0x22FFFFFF;
    private static final int COL_BORDER_ON = 0x995B95FF;
    private static final int COL_INK = 0xFFF4F7FF;
    private static final int COL_SUB = 0xFFB0BDD6;
    private static final int COL_MUTED = 0xFF7F8FA9;
    private static final int COL_ACCENT = 0xFF5B95FF;
    private static final int COL_GREEN = 0xFF32D583;
    private static final int COL_AMBER = 0xFFF5A524;
    private static final int COL_CORAL = 0xFFFF6B7B;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService iconExec = Executors.newFixedThreadPool(2);
    private final LruCache<String, Drawable> iconCache = new LruCache<>(160);

    private final List<PushPermissionsEngine.AppEntry> allApps = new ArrayList<>();
    private final List<PushPermissionsEngine.AppEntry> visibleApps = new ArrayList<>();

    private int activeFlags = PushPermissionsEngine.DEFAULT_FLAGS;
    private int filterMode = FILTER_INACTIVE;
    private boolean modulesExpanded = false;
    private boolean shizukuReady = false;
    private boolean fcmExempt = false;
    private boolean busy = false;
    private String searchQuery = "";

    private LinearLayout rootLayout;
    private TextView tvHeaderSub;
    private TextView tvShizukuPill;
    private TextView tvModulesToggle;
    private LinearLayout modulesBody;
    private LinearLayout chipNotifs, chipBg, chipNet, chipOverlay, chipFcm, chipAutostart;
    private TextView tvFcmBadge, tvAutostartBadge;
    private EditText etSearch;
    private TextView btnClearSearch;
    private final TextView[] filterTabs = new TextView[2];
    private ListView listView;
    private TextView tvEmpty;
    private TextView tvStatusBanner;
    private TextView btnApply;
    private TextView btnAdb;
    private TextView btnReset;
    private AppListAdapter adapter;

    private final Shizuku.OnRequestPermissionResultListener shizukuPermListener =
            new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (requestCode == ShizukuHelper.SHIZUKU_REQ_CODE) {
                        mainHandler.post(() -> {
                            updateShizukuPill();
                            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                                L10n.makeToast(PushPermissionsActivity.this,
                                        "Доступ Shizuku получен", Toast.LENGTH_SHORT).show();
                                scanApps(true);
                            }
                        });
                    }
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppTypography.warmUp(this);

        if (savedInstanceState != null) {
            activeFlags = savedInstanceState.getInt("flags", PushPermissionsEngine.DEFAULT_FLAGS);
            int savedFilter = savedInstanceState.getInt("filter", FILTER_INACTIVE);
            filterMode = (savedFilter == FILTER_ACTIVE) ? FILTER_ACTIVE : FILTER_INACTIVE;
            modulesExpanded = savedInstanceState.getBoolean("expanded", false);
            searchQuery = savedInstanceState.getString("query", "");
        }

        Window w = getWindow();
        if (w != null) {
            w.setStatusBarColor(COL_BG);
            w.setNavigationBarColor(COL_BG);
        }

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermListener);
        } catch (Throwable ignored) {}

        buildUi();
        setContentView(rootLayout);
        L10n.attach(rootLayout);
        applyWindowInsets();
        refreshModulesUi();
        updateShizukuPill();
        scanApps(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateShizukuPill();
        refreshModulesUi();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("flags", activeFlags);
        outState.putInt("filter", filterMode);
        outState.putBoolean("expanded", modulesExpanded);
        outState.putString("query", searchQuery);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermListener);
        } catch (Throwable ignored) {}
        iconExec.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable roundRect(int fill, int stroke, int strokeDp, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0 && strokeDp > 0) {
            d.setStroke(dp(strokeDp), stroke);
        }
        return d;
    }

    private void applyWindowInsets() {
        if (Build.VERSION.SDK_INT >= 30) {
            rootLayout.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()
                );
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(COL_BG);

        // 1. Header Bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(10), dp(10), dp(14), dp(8));

        TextView btnBack = new TextView(this);
        btnBack.setText("‹");
        btnBack.setTextSize(28f);
        btnBack.setTextColor(COL_ACCENT);
        btnBack.setGravity(Gravity.CENTER);
        btnBack.setContentDescription("Назад");
        btnBack.setBackground(roundRect(0x16FFFFFF, COL_BORDER, 1, 14));
        btnBack.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            finish();
        });
        header.addView(btnBack, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        titleLp.setMargins(dp(10), 0, dp(8), 0);
        titleCol.setLayoutParams(titleLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Пуши и права");
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(AppTypography.bold(this));
        tvTitle.setTextColor(COL_INK);
        titleCol.addView(tvTitle);

        tvHeaderSub = new TextView(this);
        tvHeaderSub.setText("Сканирование приложений…");
        tvHeaderSub.setTextSize(11.5f);
        tvHeaderSub.setTypeface(AppTypography.medium(this));
        tvHeaderSub.setTextColor(COL_SUB);
        tvHeaderSub.setSingleLine(true);
        tvHeaderSub.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(tvHeaderSub);
        header.addView(titleCol);

        tvShizukuPill = new TextView(this);
        tvShizukuPill.setTextSize(11.5f);
        tvShizukuPill.setTypeface(AppTypography.semiBold(this));
        tvShizukuPill.setPadding(dp(11), dp(7), dp(11), dp(7));
        tvShizukuPill.setSingleLine(true);
        tvShizukuPill.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            handleShizukuPillTap();
        });
        header.addView(tvShizukuPill);
        rootLayout.addView(header);

        // 1b. Quick shortcut to Icon Notification Badges (Telegram counters + SMS badge disable)
        LinearLayout badgeBar = new LinearLayout(this);
        badgeBar.setOrientation(LinearLayout.HORIZONTAL);
        badgeBar.setGravity(Gravity.CENTER_VERTICAL);
        badgeBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        badgeBar.setBackground(roundRect(0x1C5B95FF, 0x555B95FF, 1, 13));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        bbLp.setMargins(dp(12), 0, dp(12), dp(7));
        badgeBar.setLayoutParams(bbLp);
        TextView bbTxt = new TextView(this);
        bbTxt.setText("Счётчики на иконках (Telegram · убрать СМС)");
        bbTxt.setTextSize(12.5f);
        bbTxt.setTypeface(AppTypography.semiBold(this));
        bbTxt.setTextColor(COL_INK);
        badgeBar.addView(bbTxt, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        TextView bbArr = new TextView(this);
        bbArr.setText("Открыть ›");
        bbArr.setTextSize(12f);
        bbArr.setTypeface(AppTypography.bold(this));
        bbArr.setTextColor(COL_ACCENT);
        badgeBar.addView(bbArr);
        badgeBar.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            startActivity(new Intent(this, IconBadgesActivity.class));
        });
        rootLayout.addView(badgeBar);

        // 2. Search Box + Filter Pills (clean primary navigation)
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(12), dp(2), dp(8), dp(2));
        searchRow.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 14));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(40));
        srLp.setMargins(dp(12), dp(2), dp(12), dp(7));
        searchRow.setLayoutParams(srLp);

        etSearch = new EditText(this);
        etSearch.setHint("Поиск приложения…");
        etSearch.setHintTextColor(COL_MUTED);
        etSearch.setTextColor(COL_INK);
        etSearch.setTextSize(13.5f);
        etSearch.setTypeface(AppTypography.regular(this));
        etSearch.setBackground(null);
        etSearch.setSingleLine(true);
        if (!searchQuery.isEmpty()) etSearch.setText(searchQuery);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                applyFilters();
            }
        });
        searchRow.addView(etSearch, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1f));

        btnClearSearch = new TextView(this);
        btnClearSearch.setText("✕");
        btnClearSearch.setTextSize(14f);
        btnClearSearch.setTextColor(COL_SUB);
        btnClearSearch.setGravity(Gravity.CENTER);
        btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        searchRow.addView(btnClearSearch, new LinearLayout.LayoutParams(dp(34), dp(34)));
        rootLayout.addView(searchRow);

        // Filter Tabs
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        trLp.setMargins(dp(12), 0, dp(12), dp(7));
        tabsRow.setLayoutParams(trLp);

        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView tab = new TextView(this);
            tab.setTextSize(12.5f);
            tab.setTypeface(AppTypography.semiBold(this));
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(10), dp(9), dp(10), dp(9));
            tab.setSingleLine(true);
            tab.setEllipsize(TextUtils.TruncateAt.END);
            tab.setOnClickListener(v -> {
                GeminiPowerService.performHaptic(this);
                filterMode = idx;
                applyFilters();
            });
            filterTabs[i] = tab;
            if (i > 0) tabsRow.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
            tabsRow.addView(tab, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        }
        rootLayout.addView(tabsRow);

        // 3. Collapsible Settings & Tools Drawer (collapsed by default to keep screen calm)
        LinearLayout modCard = new LinearLayout(this);
        modCard.setOrientation(LinearLayout.VERTICAL);
        modCard.setPadding(dp(13), dp(10), dp(13), dp(10));
        modCard.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 16));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        mcLp.setMargins(dp(12), 0, dp(12), dp(7));
        modCard.setLayoutParams(mcLp);

        LinearLayout modHeader = new LinearLayout(this);
        modHeader.setOrientation(LinearLayout.HORIZONTAL);
        modHeader.setGravity(Gravity.CENTER_VERTICAL);
        modHeader.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            modulesExpanded = !modulesExpanded;
            refreshModulesUi();
        });

        TextView tvModTitle = new TextView(this);
        tvModTitle.setText("Параметры и инструменты");
        tvModTitle.setTextSize(12.5f);
        tvModTitle.setTypeface(AppTypography.semiBold(this));
        tvModTitle.setTextColor(COL_INK);
        modHeader.addView(tvModTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        tvModulesToggle = new TextView(this);
        tvModulesToggle.setTextSize(11.5f);
        tvModulesToggle.setTypeface(AppTypography.medium(this));
        tvModulesToggle.setTextColor(COL_ACCENT);
        modHeader.addView(tvModulesToggle);
        modCard.addView(modHeader);

        modulesBody = new LinearLayout(this);
        modulesBody.setOrientation(LinearLayout.VERTICAL);
        modulesBody.setPadding(0, dp(10), 0, 0);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        chipNotifs = createModuleChip("Уведомления", "Пуши, звонки, будильник", PushPermissionsEngine.FLAG_NOTIFS);
        chipBg = createModuleChip("Анти-сон", "Doze, фон, Active Bucket", PushPermissionsEngine.FLAG_BACKGROUND);
        row1.addView(chipNotifs, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        row1.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));
        row1.addView(chipBg, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        modulesBody.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        r2Lp.topMargin = dp(7);
        row2.setLayoutParams(r2Lp);
        chipNet = createModuleChip("Сеть 24/7", "Фоновый трафик без сна", PushPermissionsEngine.FLAG_NETWORK);
        chipOverlay = createModuleChip("Поверх окон", "Оверлей, PiP и спецправа", PushPermissionsEngine.FLAG_OVERLAY);
        row2.addView(chipNet, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        row2.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));
        row2.addView(chipOverlay, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        modulesBody.addView(row2);

        // Google FCM Channel Bar
        chipFcm = new LinearLayout(this);
        chipFcm.setOrientation(LinearLayout.HORIZONTAL);
        chipFcm.setGravity(Gravity.CENTER_VERTICAL);
        chipFcm.setPadding(dp(11), dp(8), dp(11), dp(8));
        LinearLayout.LayoutParams fcmLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        fcmLp.topMargin = dp(7);
        chipFcm.setLayoutParams(fcmLp);
        chipFcm.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            activeFlags ^= PushPermissionsEngine.FLAG_FIX_FCM;
            refreshModulesUi();
        });

        TextView tvFcmTitle = new TextView(this);
        tvFcmTitle.setText("Канал Google FCM (GMS / GSF)");
        tvFcmTitle.setTextSize(12f);
        tvFcmTitle.setTypeface(AppTypography.semiBold(this));
        tvFcmTitle.setTextColor(COL_INK);
        chipFcm.addView(tvFcmTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        tvFcmBadge = new TextView(this);
        tvFcmBadge.setTextSize(11f);
        tvFcmBadge.setTypeface(AppTypography.semiBold(this));
        chipFcm.addView(tvFcmBadge);
        modulesBody.addView(chipFcm);

        // 1-Click ROM Autostart Bar (via active KaiAssist AccessibilityService)
        chipAutostart = new LinearLayout(this);
        chipAutostart.setOrientation(LinearLayout.HORIZONTAL);
        chipAutostart.setGravity(Gravity.CENTER_VERTICAL);
        chipAutostart.setPadding(dp(11), dp(8), dp(11), dp(8));
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        asLp.topMargin = dp(7);
        chipAutostart.setLayoutParams(asLp);
        chipAutostart.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            activeFlags ^= PushPermissionsEngine.FLAG_AUTOSTART;
            refreshModulesUi();
        });

        TextView tvAsTitle = new TextView(this);
        tvAsTitle.setText("Автозапуск + Связанный (" + RomProfile.getOsShortLabel(this) + ")");
        tvAsTitle.setTextSize(12f);
        tvAsTitle.setTypeface(AppTypography.semiBold(this));
        tvAsTitle.setTextColor(COL_INK);
        chipAutostart.addView(tvAsTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        tvAutostartBadge = new TextView(this);
        tvAutostartBadge.setTextSize(11f);
        tvAutostartBadge.setTypeface(AppTypography.semiBold(this));
        chipAutostart.addView(tvAutostartBadge);
        modulesBody.addView(chipAutostart);

        // Batch Selection, OEM Autostart & Background Power inside the drawer
        LinearLayout quickRow1 = new LinearLayout(this);
        quickRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qr1Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        qr1Lp.topMargin = dp(8);
        quickRow1.setLayoutParams(qr1Lp);

        TextView btnSelectPrio = createSmallActionPill("Важные ★", COL_GREEN);
        btnSelectPrio.setGravity(Gravity.CENTER);
        btnSelectPrio.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            for (PushPermissionsEngine.AppEntry e : visibleApps) {
                if (e.priority) e.selected = true;
            }
            if (adapter != null) adapter.notifyDataSetChanged();
            updateBottomButtons();
        });
        quickRow1.addView(btnSelectPrio, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        quickRow1.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));

        TextView btnSelectVisible = createSmallActionPill("Выбрать все", COL_ACCENT);
        btnSelectVisible.setGravity(Gravity.CENTER);
        btnSelectVisible.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            for (PushPermissionsEngine.AppEntry e : visibleApps) e.selected = true;
            if (adapter != null) adapter.notifyDataSetChanged();
            updateBottomButtons();
        });
        quickRow1.addView(btnSelectVisible, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        quickRow1.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));

        TextView btnClearSel = createSmallActionPill("Снять все", COL_SUB);
        btnClearSel.setGravity(Gravity.CENTER);
        btnClearSel.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            for (PushPermissionsEngine.AppEntry e : visibleApps) e.selected = false;
            if (adapter != null) adapter.notifyDataSetChanged();
            updateBottomButtons();
        });
        quickRow1.addView(btnClearSel, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        modulesBody.addView(quickRow1);

        LinearLayout quickRow2 = new LinearLayout(this);
        quickRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qr2Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        qr2Lp.topMargin = dp(7);
        quickRow2.setLayoutParams(qr2Lp);

        String osLabel = RomProfile.getOsShortLabel(this);
        TextView btnAutostart = createSmallActionPill("Автозапуск " + osLabel + " ↗", COL_AMBER);
        btnAutostart.setGravity(Gravity.CENTER);
        btnAutostart.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            try {
                RomProfile.openBackgroundPermissions(this, getPackageName());
            } catch (Throwable ignored) {
                openAppSystemSettings(getPackageName());
            }
        });
        quickRow2.addView(btnAutostart, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        quickRow2.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));

        TextView btnBgPower = createSmallActionPill("Питание в фоне ↗", COL_ACCENT);
        btnBgPower.setGravity(Gravity.CENTER);
        btnBgPower.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            openOemBackgroundPowerManager();
        });
        quickRow2.addView(btnBgPower, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        modulesBody.addView(quickRow2);

        LinearLayout quickRow3 = new LinearLayout(this);
        quickRow3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams qr3Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        qr3Lp.topMargin = dp(7);
        quickRow3.setLayoutParams(qr3Lp);

        btnReset = createSmallActionPill("↺ Сбросить выбранные", COL_SUB);
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            onResetClicked();
        });
        quickRow3.addView(btnReset, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        modulesBody.addView(quickRow3);

        modCard.addView(modulesBody);
        rootLayout.addView(modCard);

        // 4. App List Area
        FrameLayout listHost = new FrameLayout(this);
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(7));
        listView.setPadding(dp(12), dp(2), dp(12), dp(12));
        listView.setClipToPadding(false);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new AppListAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visibleApps.size()) return;
            GeminiPowerService.performHaptic(this);
            PushPermissionsEngine.AppEntry e = visibleApps.get(position);
            e.selected = !e.selected;
            adapter.notifyDataSetChanged();
            updateBottomButtons();
        });
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visibleApps.size()) return false;
            GeminiPowerService.performHaptic(this);
            showAppInspectorDialog(visibleApps.get(position));
            return true;
        });
        listHost.addView(listView, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

        tvEmpty = new TextView(this);
        tvEmpty.setText("Загрузка списка приложений…");
        tvEmpty.setTextSize(13.5f);
        tvEmpty.setTypeface(AppTypography.medium(this));
        tvEmpty.setTextColor(COL_SUB);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(dp(24), dp(24), dp(24), dp(24));
        listHost.addView(tvEmpty, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        rootLayout.addView(listHost, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // 5. Progress / Status Banner (hidden when idle)
        tvStatusBanner = new TextView(this);
        tvStatusBanner.setTextSize(12f);
        tvStatusBanner.setTypeface(AppTypography.medium(this));
        tvStatusBanner.setTextColor(COL_INK);
        tvStatusBanner.setPadding(dp(14), dp(9), dp(14), dp(9));
        tvStatusBanner.setBackground(roundRect(0xFF152036, 0x445B95FF, 1, 12));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        sbLp.setMargins(dp(12), dp(4), dp(12), dp(4));
        tvStatusBanner.setLayoutParams(sbLp);
        tvStatusBanner.setVisibility(View.GONE);
        rootLayout.addView(tvStatusBanner);

        // 6. Pinned Bottom Action Bar
        View divider = new View(this);
        divider.setBackgroundColor(COL_BORDER);
        rootLayout.addView(divider, new LinearLayout.LayoutParams(MATCH_PARENT, dp(1)));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(0xFF0A0F1B);
        bottomBar.setPadding(dp(12), dp(10), dp(12), dp(10));

        btnApply = new TextView(this);
        btnApply.setText("Разблокировать (0)");
        btnApply.setTextSize(14f);
        btnApply.setTypeface(AppTypography.bold(this));
        btnApply.setTextColor(0xFF080B12);
        btnApply.setGravity(Gravity.CENTER);
        btnApply.setPadding(dp(14), dp(12), dp(14), dp(12));
        btnApply.setBackground(roundRect(0xFFF4F7FF, 0, 0, 14));
        btnApply.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            if (filterMode == FILTER_ACTIVE) {
                onResetClicked();
            } else {
                onApplyClicked();
            }
        });
        bottomBar.addView(btnApply, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        bottomBar.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));

        btnAdb = new TextView(this);
        btnAdb.setText("ADB");
        btnAdb.setTextSize(13f);
        btnAdb.setTypeface(AppTypography.semiBold(this));
        btnAdb.setTextColor(COL_ACCENT);
        btnAdb.setGravity(Gravity.CENTER);
        btnAdb.setPadding(dp(16), dp(12), dp(16), dp(12));
        btnAdb.setBackground(roundRect(COL_CARD, COL_BORDER_ON, 1, 14));
        btnAdb.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            showAdbScriptDialog();
        });
        bottomBar.addView(btnAdb);

        rootLayout.addView(bottomBar);
    }

    private LinearLayout createModuleChip(String title, String sub, final int flag) {
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setPadding(dp(10), dp(8), dp(10), dp(8));
        chip.setTag(flag);
        chip.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            activeFlags ^= flag;
            refreshModulesUi();
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(12.2f);
        tvT.setTypeface(AppTypography.semiBold(this));
        tvT.setTextColor(COL_INK);
        tvT.setSingleLine(true);
        top.addView(tvT, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView tvCheck = new TextView(this);
        tvCheck.setTextSize(11.5f);
        tvCheck.setTypeface(AppTypography.bold(this));
        tvCheck.setTag("check");
        top.addView(tvCheck);
        chip.addView(top);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextSize(10.5f);
        tvS.setTypeface(AppTypography.regular(this));
        tvS.setTextColor(COL_SUB);
        tvS.setSingleLine(true);
        tvS.setEllipsize(TextUtils.TruncateAt.END);
        tvS.setPadding(0, dp(2), 0, 0);
        chip.addView(tvS);
        return chip;
    }

    private TextView createSmallActionPill(String label, int textColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11.5f);
        tv.setTypeface(AppTypography.semiBold(this));
        tv.setTextColor(textColor);
        tv.setPadding(dp(10), dp(6), dp(10), dp(6));
        tv.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 10));
        return tv;
    }

    private void styleModuleChip(LinearLayout chip, boolean enabled) {
        chip.setBackground(roundRect(
                enabled ? COL_CARD_ACTIVE : COL_WELL,
                enabled ? COL_BORDER_ON : COL_BORDER,
                1, 13
        ));
        View chk = chip.findViewWithTag("check");
        if (chk instanceof TextView) {
            TextView tv = (TextView) chk;
            tv.setText(enabled ? "✓" : "○");
            tv.setTextColor(enabled ? COL_ACCENT : COL_MUTED);
        }
    }

    private void refreshModulesUi() {
        modulesBody.setVisibility(modulesExpanded ? View.VISIBLE : View.GONE);
        int enabledCount = 0;
        if ((activeFlags & PushPermissionsEngine.FLAG_NOTIFS) != 0) enabledCount++;
        if ((activeFlags & PushPermissionsEngine.FLAG_BACKGROUND) != 0) enabledCount++;
        if ((activeFlags & PushPermissionsEngine.FLAG_NETWORK) != 0) enabledCount++;
        if ((activeFlags & PushPermissionsEngine.FLAG_OVERLAY) != 0) enabledCount++;
        if ((activeFlags & PushPermissionsEngine.FLAG_FIX_FCM) != 0) enabledCount++;
        if ((activeFlags & PushPermissionsEngine.FLAG_AUTOSTART) != 0) enabledCount++;
        tvModulesToggle.setText(modulesExpanded ? "Свернуть ▴" : ("Активно: " + enabledCount + " ▾"));

        styleModuleChip(chipNotifs, (activeFlags & PushPermissionsEngine.FLAG_NOTIFS) != 0);
        styleModuleChip(chipBg, (activeFlags & PushPermissionsEngine.FLAG_BACKGROUND) != 0);
        styleModuleChip(chipNet, (activeFlags & PushPermissionsEngine.FLAG_NETWORK) != 0);
        styleModuleChip(chipOverlay, (activeFlags & PushPermissionsEngine.FLAG_OVERLAY) != 0);

        boolean fcmOn = (activeFlags & PushPermissionsEngine.FLAG_FIX_FCM) != 0;
        chipFcm.setBackground(roundRect(
                fcmOn ? COL_CARD_ACTIVE : COL_WELL,
                fcmOn ? COL_BORDER_ON : COL_BORDER,
                1, 12
        ));
        if (fcmOn) {
            tvFcmBadge.setText(fcmExempt ? "✓ Включён (OK)" : "✓ Включён · усилить");
            tvFcmBadge.setTextColor(fcmExempt ? COL_GREEN : COL_AMBER);
        } else {
            tvFcmBadge.setText("Пропустить");
            tvFcmBadge.setTextColor(COL_MUTED);
        }

        boolean asOn = (activeFlags & PushPermissionsEngine.FLAG_AUTOSTART) != 0;
        boolean a11yReady = AutoStartAutomationEngine.canRun(this);
        chipAutostart.setBackground(roundRect(
                asOn ? COL_CARD_ACTIVE : COL_WELL,
                asOn ? COL_BORDER_ON : COL_BORDER,
                1, 12
        ));
        if (asOn) {
            tvAutostartBadge.setText(a11yReady ? "✓ Авто-тумблер" : "Нужна служба");
            tvAutostartBadge.setTextColor(a11yReady ? COL_GREEN : COL_AMBER);
        } else {
            tvAutostartBadge.setText("Пропустить");
            tvAutostartBadge.setTextColor(COL_MUTED);
        }
        L10n.translateTree(modulesBody);
    }

    private void updateShizukuPill() {
        ShizukuHelper.State st = ShizukuHelper.getState(this);
        shizukuReady = (st == ShizukuHelper.State.READY);
        if (st == ShizukuHelper.State.READY) {
            tvShizukuPill.setText("● Shizuku");
            tvShizukuPill.setTextColor(COL_GREEN);
            tvShizukuPill.setBackground(roundRect(0x1E32D583, 0x6632D583, 1, 999));
        } else if (st == ShizukuHelper.State.NO_PERMISSION) {
            tvShizukuPill.setText("● Дать доступ");
            tvShizukuPill.setTextColor(COL_AMBER);
            tvShizukuPill.setBackground(roundRect(0x22F5A524, 0x66F5A524, 1, 999));
        } else {
            tvShizukuPill.setText("○ Shizuku");
            tvShizukuPill.setTextColor(COL_CORAL);
            tvShizukuPill.setBackground(roundRect(0x22FF6B7B, 0x66FF6B7B, 1, 999));
        }
        L10n.translateTree(tvShizukuPill);
    }

    private void handleShizukuPillTap() {
        ShizukuHelper.State st = ShizukuHelper.getState(this);
        if (st == ShizukuHelper.State.READY) {
            L10n.makeToast(this, "Shizuku активен — обновляем статус приложений…", Toast.LENGTH_SHORT).show();
            scanApps(true);
        } else if (st == ShizukuHelper.State.NO_PERMISSION) {
            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
        } else if (st == ShizukuHelper.State.NOT_RUNNING) {
            launchShizukuApp();
        } else {
            showNoShizukuModal();
        }
    }

    private void launchShizukuApp() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (intent != null) {
                startActivity(intent);
                return;
            }
        } catch (Throwable ignored) {}
        showNoShizukuModal();
    }

    private void scanApps(final boolean keepManualSelection) {
        final Set<String> prevSelected = new HashSet<>();
        if (keepManualSelection) {
            for (PushPermissionsEngine.AppEntry e : allApps) {
                if (e.selected) prevSelected.add(e.pkg);
            }
        }
        tvHeaderSub.setText("Аудит уведомлений и энергосбережения…");
        PushPermissionsEngine.scanAllAppsAsync(this, (apps, sReady, fcmOk) -> {
            if (isFinishing() || isDestroyed()) return;
            shizukuReady = sReady;
            fcmExempt = fcmOk;
            allApps.clear();
            if (apps != null) {
                for (PushPermissionsEngine.AppEntry e : apps) {
                    if (keepManualSelection) {
                        e.selected = prevSelected.contains(e.pkg);
                    }
                    allApps.add(e);
                }
            }
            updateShizukuPill();
            refreshModulesUi();
            applyFilters();
        });
    }

    private void applyFilters() {
        int activeCount = 0;
        int inactiveCount = 0;
        for (PushPermissionsEngine.AppEntry e : allApps) {
            if (e.isFullyUnlocked()) activeCount++;
            else inactiveCount++;
        }

        tvHeaderSub.setText("Активные: " + activeCount + " · Неактивные: " + inactiveCount + " (всего " + allApps.size() + ")");

        String[] labels = {
                "Активные (" + activeCount + ")",
                "Неактивные (" + inactiveCount + ")"
        };
        for (int i = 0; i < 2; i++) {
            boolean active = (i == filterMode);
            filterTabs[i].setText(labels[i]);
            filterTabs[i].setTextColor(active ? 0xFF080B12 : COL_SUB);
            filterTabs[i].setBackground(roundRect(
                    active ? (i == FILTER_ACTIVE ? COL_GREEN : 0xFFF4F7FF) : COL_CARD,
                    active ? 0 : COL_BORDER,
                    1, 12
            ));
        }

        String q = searchQuery.toLowerCase(Locale.ROOT);
        visibleApps.clear();
        for (PushPermissionsEngine.AppEntry e : allApps) {
            boolean isActive = e.isFullyUnlocked();
            if (filterMode == FILTER_ACTIVE && !isActive) continue;
            if (filterMode == FILTER_INACTIVE && isActive) continue;
            if (!q.isEmpty()) {
                boolean matchLabel = e.label != null && e.label.toLowerCase(Locale.ROOT).contains(q);
                boolean matchPkg = e.pkg != null && e.pkg.toLowerCase(Locale.ROOT).contains(q);
                if (!matchLabel && !matchPkg) continue;
            }
            visibleApps.add(e);
        }

        final java.text.Collator collator = java.text.Collator.getInstance(Locale.getDefault());
        java.util.Collections.sort(visibleApps, (a, b) -> {
            if (a.priority != b.priority) return a.priority ? -1 : 1;
            if (filterMode == FILTER_INACTIVE && a.isPartiallyUnlocked() != b.isPartiallyUnlocked()) {
                return a.isPartiallyUnlocked() ? -1 : 1;
            }
            return collator.compare(a.label, b.label);
        });

        adapter.notifyDataSetChanged();
        if (visibleApps.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (allApps.isEmpty()) {
                tvEmpty.setText("Приложения не найдены");
            } else if (!q.isEmpty()) {
                tvEmpty.setText(filterMode == FILTER_ACTIVE
                        ? "В «Активных» ничего не найдено — проверьте «Неактивные»"
                        : "В «Неактивных» ничего не найдено — проверьте «Активные»");
            } else {
                tvEmpty.setText(filterMode == FILTER_INACTIVE
                        ? "Все приложения активны и защищены!"
                        : "Пока нет полностью защищённых приложений — откройте «Неактивные»");
            }
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
        updateBottomButtons();
        L10n.translateTree(rootLayout);
    }

    private List<PushPermissionsEngine.AppEntry> getSelectedApps() {
        List<PushPermissionsEngine.AppEntry> out = new ArrayList<>();
        for (PushPermissionsEngine.AppEntry e : visibleApps) {
            if (e.selected) out.add(e);
        }
        return out;
    }

    private void updateBottomButtons() {
        int sel = 0;
        for (PushPermissionsEngine.AppEntry e : visibleApps) {
            if (e.selected) sel++;
        }
        boolean onActiveTab = (filterMode == FILTER_ACTIVE);
        if (onActiveTab) {
            btnApply.setText(busy ? "Сброс защиты…" : ("Снять защиту (" + sel + ")"));
            btnApply.setTextColor(0xFFFFFFFF);
            btnApply.setBackground(roundRect(COL_CORAL, 0, 0, 14));
        } else {
            btnApply.setText(busy ? "Применение…" : ("Разблокировать (" + sel + ")"));
            btnApply.setTextColor(0xFF080B12);
            btnApply.setBackground(roundRect(0xFFF4F7FF, 0, 0, 14));
        }
        btnApply.setAlpha((busy || sel == 0) ? 0.55f : 1f);
        btnApply.setEnabled(!busy);
        btnAdb.setEnabled(!busy);
        btnReset.setEnabled(!busy && sel > 0);
        btnReset.setAlpha((!busy && sel > 0) ? 1f : 0.45f);
        L10n.translateTree(btnApply);
    }

    private void onApplyClicked() {
        if (busy) return;
        final List<PushPermissionsEngine.AppEntry> targets = getSelectedApps();
        if (targets.isEmpty()) {
            L10n.makeToast(this, "Отметьте хотя бы одно приложение в списке", Toast.LENGTH_SHORT).show();
            return;
        }
        if ((activeFlags & (PushPermissionsEngine.FLAG_NOTIFS
                | PushPermissionsEngine.FLAG_BACKGROUND
                | PushPermissionsEngine.FLAG_NETWORK
                | PushPermissionsEngine.FLAG_OVERLAY
                | PushPermissionsEngine.FLAG_AUTOSTART)) == 0) {
            L10n.makeToast(this, "Включите хотя бы один модуль разблокировки", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean onlyAutostart = (activeFlags & (PushPermissionsEngine.FLAG_NOTIFS
                | PushPermissionsEngine.FLAG_BACKGROUND
                | PushPermissionsEngine.FLAG_NETWORK
                | PushPermissionsEngine.FLAG_OVERLAY)) == 0;
        if (onlyAutostart) {
            if (!AutoStartAutomationEngine.canRun(this)) {
                L10n.makeToast(this, "Включите службу жестов KaiAssist для авто-включения Автозапуска", Toast.LENGTH_LONG).show();
                return;
            }
            runAutostartOnlyBatch(targets, "", true);
            return;
        }

        ShizukuHelper.State st = ShizukuHelper.getState(this);
        if (st == ShizukuHelper.State.NO_PERMISSION) {
            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
            return;
        }
        if (st != ShizukuHelper.State.READY) {
            showNoShizukuModal(false);
            return;
        }

        runUnlockJob(targets, PushPermissionsEngine.REVERT_NONE);
    }

    private void onResetClicked() {
        if (busy) return;
        final List<PushPermissionsEngine.AppEntry> targets = getSelectedApps();
        if (targets.isEmpty()) {
            L10n.makeToast(this, "Отметьте приложения для сброса", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean onlyAutostart = (activeFlags & (PushPermissionsEngine.FLAG_NOTIFS
                | PushPermissionsEngine.FLAG_BACKGROUND
                | PushPermissionsEngine.FLAG_NETWORK
                | PushPermissionsEngine.FLAG_OVERLAY)) == 0
                && (activeFlags & PushPermissionsEngine.FLAG_AUTOSTART) != 0;
        if (onlyAutostart) {
            if (!AutoStartAutomationEngine.canRun(this)) {
                L10n.makeToast(this, "Включите службу жестов KaiAssist для снятия Автозапуска и Связанного запуска", Toast.LENGTH_LONG).show();
                return;
            }
            boolean isOriginOs = RomProfile.isOriginOs(this);
            List<PushPermissionsEngine.AppEntry> needOff =
                    PushPermissionsEngine.resolveAutostartTargets(targets, isOriginOs, false);
            if (needOff.isEmpty()) {
                L10n.makeToast(this, "Автозапуск уже выключен для выбранных приложений", Toast.LENGTH_SHORT).show();
                return;
            }
            runAutostartOnlyBatch(needOff, "", false);
            return;
        }
        showResetChoiceModal(targets);
    }

    private void showResetChoiceModal(final List<PushPermissionsEngine.AppEntry> targets) {
        final boolean shizukuOk = ShizukuHelper.getState(this) == ShizukuHelper.State.READY;
        final boolean a11yOk = AutoStartAutomationEngine.canRun(this);
        if (!shizukuOk && !a11yOk) {
            showNoShizukuModal(true);
            return;
        }

        final Dialog d = createModalDialog();
        String chinaHint = PushPermissionsEngine.isChinaOriginOs(this)
                ? " (если в Vivo было «Высокое энергопотребление», переключите его Выкл→Вкл)"
                : "";
        String msg = shizukuOk
                ? ("Выберите режим сброса для выбранных приложений (" + targets.size() + "):\n\n"
                        + "• «Вернуть стандарт» — снимает исключения Doze и Сети 24/7, СОХРАНЯЯ ваши уведомления и Автозапуск"
                        + chinaHint + ".\n"
                        + (a11yOk ? "• «Снять Автозапуск и Связанный» — выключает оба флажка автозапуска, не трогая уведомления.\n" : "")
                        + "• «Отключить всё (увед. + автозапуск)» — полностью глушит уведомления"
                        + (a11yOk ? " и выключает Автозапуск и Связанный запуск." : "."))
                : ("Shizuku не запущен — доступно снятие Автозапуска и Связанного запуска прошивки для выбранных приложений (" + targets.size() + "). Для возврата Doze/Сети запустите Shizuku.");
        LinearLayout card = createModalCard("Снять защиту (" + targets.size() + ")?", msg);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(12), 0, 0);

        if (shizukuOk) {
            TextView bSafe = createModalBtn("Вернуть стандарт (увед. сохранятся)", true);
            bSafe.setOnClickListener(v -> {
                d.dismiss();
                runUnlockJob(targets, PushPermissionsEngine.REVERT_SAFE_ONLY);
            });
            col.addView(bSafe, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

            if (a11yOk) {
                TextView bAutoOnlyOff = createModalBtn("Снять Автозапуск и Связанный (увед. сохранятся)", false);
                bAutoOnlyOff.setTextColor(COL_AMBER);
                bAutoOnlyOff.setOnClickListener(v -> {
                    d.dismiss();
                    boolean isOriginOs = RomProfile.isOriginOs(PushPermissionsActivity.this);
                    List<PushPermissionsEngine.AppEntry> needOff =
                            PushPermissionsEngine.resolveAutostartTargets(targets, isOriginOs, false);
                    runAutostartOnlyBatch(needOff.isEmpty() ? targets : needOff, "", false);
                });
                col.addView(bAutoOnlyOff, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
            }

            TextView bMute = createModalBtn("Отключить всё (увед. + автозапуск)", false);
            bMute.setTextColor(COL_CORAL);
            bMute.setOnClickListener(v -> {
                d.dismiss();
                runUnlockJob(targets, PushPermissionsEngine.REVERT_FULL_MUTE);
            });
            col.addView(bMute, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
        } else {
            TextView bAutoOff = createModalBtn("Снять Автозапуск и Связанный (" + targets.size() + ")", true);
            bAutoOff.setOnClickListener(v -> {
                d.dismiss();
                runAutostartOnlyBatch(targets, "", false);
            });
            col.addView(bAutoOff, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
        }

        TextView bCancel = createModalBtn("Отмена", false);
        bCancel.setOnClickListener(v -> d.dismiss());
        col.addView(bCancel, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        card.addView(col);
        showModalDialog(d, card);
    }

    private void runUnlockJob(final List<PushPermissionsEngine.AppEntry> targets, final int revertMode) {
        final boolean revert = (revertMode != PushPermissionsEngine.REVERT_NONE);
        busy = true;
        updateBottomButtons();
        tvStatusBanner.setVisibility(View.VISIBLE);
        tvStatusBanner.setTextColor(COL_AMBER);
        tvStatusBanner.setText(revert
                ? (revertMode == PushPermissionsEngine.REVERT_FULL_MUTE ? "Отключение защиты и уведомлений…" : "Возврат стандартных политик…")
                : "Запуск пакетной разблокировки…");

        PushPermissionsEngine.applyAsync(this, targets, activeFlags, revertMode, new PushPermissionsEngine.ActionCallback() {
            @Override
            public void onProgress(String status) {
                if (isFinishing() || isDestroyed()) return;
                tvStatusBanner.setVisibility(View.VISIBLE);
                tvStatusBanner.setTextColor(COL_AMBER);
                tvStatusBanner.setText(status);
                L10n.translateTree(tvStatusBanner);
            }

            @Override
            public void onComplete(boolean ok, int processedCount, String summary) {
                if (isFinishing() || isDestroyed()) return;
                boolean isOriginOs = RomProfile.isOriginOs(PushPermissionsActivity.this);
                boolean isChinaOrigin = PushPermissionsEngine.isChinaOriginOs(PushPermissionsActivity.this);
                boolean autoStartSelected = !revert
                        && ok
                        && (activeFlags & PushPermissionsEngine.FLAG_AUTOSTART) != 0;
                boolean a11yReady = AutoStartAutomationEngine.canRun(PushPermissionsActivity.this);
                if (autoStartSelected && a11yReady) {
                    List<PushPermissionsEngine.AppEntry> needAs =
                            PushPermissionsEngine.resolveAutostartTargets(targets, isOriginOs, true);
                    if (!needAs.isEmpty()) {
                        runAutostartOnlyBatch(needAs, summary, true);
                        return;
                    }
                }
                // Safe rollback (REVERT_SAFE_ONLY) preserves Autostart; ONLY explicit REVERT_FULL_MUTE turns it OFF!
                boolean wantAutoStartDisable = (revertMode == PushPermissionsEngine.REVERT_FULL_MUTE)
                        && ok
                        && a11yReady;
                if (wantAutoStartDisable) {
                    List<PushPermissionsEngine.AppEntry> needOff =
                            PushPermissionsEngine.resolveAutostartTargets(targets, isOriginOs, false);
                    if (!needOff.isEmpty()) {
                        runAutostartOnlyBatch(needOff, summary, false);
                        return;
                    }
                }
                busy = false;
                String finalSummary = summary;
                int bannerColor = ok ? COL_GREEN : COL_CORAL;
                if (autoStartSelected && !a11yReady) {
                    finalSummary += " · ⚠ Включите службу жестов KaiAssist (Автозапуск и Связанный запуск не проверены)";
                    bannerColor = COL_AMBER;
                } else if (!revert && ok && isChinaOrigin) {
                    finalSummary += " · Для обхода заморозки Vivo проверьте «Питание в фоне ↗» (Высокое)";
                }
                tvStatusBanner.setVisibility(View.VISIBLE);
                tvStatusBanner.setTextColor(bannerColor);
                tvStatusBanner.setText(finalSummary);
                L10n.translateTree(tvStatusBanner);
                updateBottomButtons();
                if (ok) {
                    scanApps(false);
                }
            }
        });
    }

    private void runAutostartOnlyBatch(final List<PushPermissionsEngine.AppEntry> targets,
                                       final String shizukuSummary, final boolean enableAutostart) {
        List<AutoStartAutomationEngine.Target> autoTargets = new ArrayList<>();
        for (PushPermissionsEngine.AppEntry e : targets) {
            autoTargets.add(new AutoStartAutomationEngine.Target(e.pkg, e.label));
        }
        busy = true;
        updateBottomButtons();
        tvStatusBanner.setVisibility(View.VISIBLE);
        tvStatusBanner.setTextColor(COL_AMBER);
        tvStatusBanner.setText((enableAutostart ? "Включение Автозапуска и Связанного (" : "Снятие Автозапуска и Связанного (")
                + autoTargets.size() + ")… Не нажимайте Назад");

        AutoStartAutomationEngine.startBatch(this, autoTargets, enableAutostart, new AutoStartAutomationEngine.BatchCallback() {
            @Override
            public void onProgress(int index, int total, String appLabel) {
                if (isFinishing() || isDestroyed()) return;
                tvStatusBanner.setVisibility(View.VISIBLE);
                tvStatusBanner.setTextColor(COL_AMBER);
                tvStatusBanner.setText((enableAutostart ? "Автозапуск/Связанный ВКЛ (" : "Автозапуск/Связанный ВЫКЛ (")
                        + index + "/" + total + "): " + appLabel + "…");
                L10n.translateTree(tvStatusBanner);
            }

            @Override
            public void onComplete(int toggled, int alreadyOn, int skipped, boolean cancelled) {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                int totalOk = toggled + alreadyOn;
                String verb = enableAutostart ? "Автозапуск и Связанный" : "Автозапуск и Связанный сняты";
                String asPart = cancelled
                        ? (verb + " прерваны (" + totalOk + "/" + autoTargets.size() + ")")
                        : (verb + ": " + totalOk + "/" + autoTargets.size()
                                + (toggled > 0 ? (enableAutostart ? " (+" + toggled + ")" : " (-" + toggled + ")") : "")
                                + (skipped > 0 ? (", пропущено: " + skipped) : ""));
                String full = (shizukuSummary != null && !shizukuSummary.isEmpty())
                        ? (shizukuSummary + " · " + asPart)
                        : asPart;
                if (enableAutostart && !cancelled && PushPermissionsEngine.isChinaOriginOs(PushPermissionsActivity.this)) {
                    full += " · Для обхода заморозки Vivo проверьте «Питание в фоне ↗» (Высокое)";
                }
                tvStatusBanner.setVisibility(View.VISIBLE);
                tvStatusBanner.setTextColor((cancelled || skipped > 0) ? COL_AMBER : COL_GREEN);
                tvStatusBanner.setText(full);
                L10n.translateTree(tvStatusBanner);
                updateBottomButtons();
                scanApps(false);
                // Vivo PermissionManager can flush bg_start_up_apps asynchronously; perform one quiet follow-up audit.
                mainHandler.postDelayed(() -> {
                    if (!busy && !isFinishing() && !isDestroyed()) {
                        scanApps(false);
                    }
                }, 1100L);
            }
        });
    }

    private void showNoShizukuModal() {
        showNoShizukuModal(false);
    }

    private void showNoShizukuModal(final boolean forRevert) {
        final ShizukuHelper.State st = ShizukuHelper.getState(this);
        final Dialog d = createModalDialog();
        String msg = st == ShizukuHelper.State.NOT_RUNNING
                ? "Shizuku установлен, но служба сейчас не запущена. Запустите Shizuku (через беспроводную отладку) или скопируйте готовый ADB-скрипт для запуска с ПК."
                : "Для прямой разблокировки на телефоне нужен Shizuku. Также вы можете в 1 клик скопировать или отправить себе готовый ADB-скрипт и выполнить его с компьютера.";
        LinearLayout card = createModalCard("Нужен Shizuku или ПК (ADB)", msg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(12), 0, 0);

        final List<PushPermissionsEngine.AppEntry> selForAs = getSelectedApps();
        if (AutoStartAutomationEngine.canRun(this) && !selForAs.isEmpty()) {
            TextView bAutoOnly = createModalBtn(
                    (forRevert ? "Отключить Автозапуск (" : "Включить Автозапуск (") + selForAs.size() + ") без Shizuku",
                    true
            );
            bAutoOnly.setOnClickListener(v -> {
                d.dismiss();
                runAutostartOnlyBatch(selForAs, "", !forRevert);
            });
            col.addView(bAutoOnly, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
        }

        if (st == ShizukuHelper.State.NOT_RUNNING) {
            TextView bOpen = createModalBtn("Открыть Shizuku", true);
            bOpen.setOnClickListener(v -> {
                d.dismiss();
                launchShizukuApp();
            });
            col.addView(bOpen, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
        }

        TextView bScript = createModalBtn("Получить ADB-скрипт для ПК", st != ShizukuHelper.State.NOT_RUNNING);
        bScript.setOnClickListener(v -> {
            d.dismiss();
            showAdbScriptDialog();
        });
        col.addView(bScript, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

        TextView bClose = createModalBtn("Закрыть", false);
        bClose.setOnClickListener(v -> d.dismiss());
        col.addView(bClose, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        card.addView(col);
        showModalDialog(d, card);
    }

    private void showAdbScriptDialog() {
        List<PushPermissionsEngine.AppEntry> targets = getSelectedApps();
        if (targets.isEmpty()) {
            targets = new ArrayList<>(visibleApps);
        }
        if (targets.isEmpty()) {
            L10n.makeToast(this, "Нет приложений для генерации скрипта", Toast.LENGTH_SHORT).show();
            return;
        }
        final String script = PushPermissionsEngine.buildPcAdbScript(this, targets, activeFlags);
        final Dialog d = createModalDialog();
        LinearLayout card = createModalCard(
                "ADB-скрипт для ПК (" + targets.size() + " прил.)",
                "Подключите телефон к ПК по USB (Отладка по USB) и вставьте команды в PowerShell или командную строку — Shizuku не нужен."
        );

        ScrollView sv = new ScrollView(this);
        sv.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 12));
        TextView tvCode = new TextView(this);
        tvCode.setText(script);
        tvCode.setTextSize(10.5f);
        tvCode.setTypeface(AppTypography.monoMedium(this));
        tvCode.setTextColor(0xFFD7E6FF);
        tvCode.setPadding(dp(11), dp(10), dp(11), dp(10));
        tvCode.setTextIsSelectable(true);
        L10n.skip(tvCode);
        sv.addView(tvCode);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(230));
        svLp.topMargin = dp(8);
        card.addView(sv, svLp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        btns.setPadding(0, dp(12), 0, 0);

        TextView bShare = createModalBtn("Отправить", false);
        bShare.setOnClickListener(v -> {
            try {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_SUBJECT, "KaiAssist Push Fix ADB Script");
                share.putExtra(Intent.EXTRA_TEXT, script);
                startActivity(Intent.createChooser(share, "Отправить ADB-скрипт"));
            } catch (Throwable ignored) {}
        });
        btns.addView(bShare);
        btns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));

        TextView bCopy = createModalBtn("Копировать", true);
        bCopy.setOnClickListener(v -> {
            copyToClipboard("KaiAssist ADB Script", script);
            L10n.makeToast(this, "ADB-скрипт скопирован в буфер обмена", Toast.LENGTH_SHORT).show();
            d.dismiss();
        });
        btns.addView(bCopy);
        card.addView(btns);
        showModalDialog(d, card);
    }

    private void showAppInspectorDialog(final PushPermissionsEngine.AppEntry entry) {
        final Dialog d = createModalDialog();
        StringBuilder info = new StringBuilder();
        info.append("Пакет: ").append(entry.pkg).append("  ·  UID: ").append(entry.uid).append("\n");
        info.append("Doze-исключение: ").append(entry.dozeExempt ? "✓ Да" : "✗ Нет (спит)").append("\n");
        info.append("Право уведомлений: ").append(entry.notifGranted ? "✓ Да" : "✗ Нет").append("\n");
        if (entry.shizukuAudited) {
            info.append("Фоновая сеть 24/7: ").append(entry.netWhitelisted ? "✓ В белом списке" : "✗ Ограничена");
        }
        if (entry.autostartAudited) {
            info.append("\nАвтозапуск прошивки: ").append(entry.autostartAllowed ? "✓ Включён" : "✗ Выключен");
        }
        if (PushPermissionsEngine.isChinaOriginOs(this)) {
            info.append("\nOriginOS CN: для обхода заморозки нужны Автозапуск + Связанный запуск + Высокое энергопотребление.");
        }

        LinearLayout card = createModalCard(entry.label, info.toString());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(10), 0, 0);

        TextView bUnlockOne = createModalBtn(
                entry.isFullyUnlocked() ? "Снять защиту (выбор режима)" : "Разблокировать только это приложение",
                true
        );
        bUnlockOne.setOnClickListener(v -> {
            d.dismiss();
            List<PushPermissionsEngine.AppEntry> single = new ArrayList<>();
            single.add(entry);
            boolean revertOne = entry.isFullyUnlocked();
            if (revertOne) {
                showResetChoiceModal(single);
            } else if (ShizukuHelper.getState(this) == ShizukuHelper.State.READY) {
                runUnlockJob(single, PushPermissionsEngine.REVERT_NONE);
            } else if (AutoStartAutomationEngine.canRun(this)) {
                runAutostartOnlyBatch(single, "", true);
            } else {
                showNoShizukuModal(false);
            }
        });
        col.addView(bUnlockOne, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

        if (entry.isFullyUnlocked()) {
            TextView bRepairOne = createModalBtn("Починить пуши (Автозапуск + Связанный)", false);
            bRepairOne.setTextColor(COL_GREEN);
            bRepairOne.setOnClickListener(v -> {
                d.dismiss();
                activeFlags |= PushPermissionsEngine.FLAG_AUTOSTART;
                refreshModulesUi();
                List<PushPermissionsEngine.AppEntry> single = new ArrayList<>();
                single.add(entry);
                if (ShizukuHelper.getState(this) == ShizukuHelper.State.READY) {
                    runUnlockJob(single, PushPermissionsEngine.REVERT_NONE);
                } else if (AutoStartAutomationEngine.canRun(this)) {
                    runAutostartOnlyBatch(single, "", true);
                } else {
                    showNoShizukuModal(false);
                }
            });
            col.addView(bRepairOne, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));
        }

        TextView bBgPow = createModalBtn("Питание в фоне (Высокое) ↗", false);
        bBgPow.setOnClickListener(v -> {
            d.dismiss();
            openOemBackgroundPowerManager();
        });
        col.addView(bBgPow, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

        TextView bAuto = createModalBtn("Автозапуск / Батарея (" + RomProfile.getOsShortLabel(this) + ") ↗", false);
        bAuto.setOnClickListener(v -> {
            d.dismiss();
            try {
                RomProfile.openBackgroundPermissions(this, entry.pkg);
            } catch (Throwable ignored) {
                openAppSystemSettings(entry.pkg);
            }
        });
        col.addView(bAuto, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

        TextView bSys = createModalBtn("О приложении в системе", false);
        bSys.setOnClickListener(v -> {
            d.dismiss();
            openAppSystemSettings(entry.pkg);
        });
        col.addView(bSys, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        col.addView(new View(this), new LinearLayout.LayoutParams(1, dp(8)));

        TextView bCopy = createModalBtn("Скопировать ADB-команду", false);
        bCopy.setOnClickListener(v -> {
            List<PushPermissionsEngine.AppEntry> single = new ArrayList<>();
            single.add(entry);
            copyToClipboard(entry.pkg, PushPermissionsEngine.buildPcAdbScript(this, single, activeFlags));
            L10n.makeToast(this, "Команда для " + entry.label + " скопирована", Toast.LENGTH_SHORT).show();
            d.dismiss();
        });
        col.addView(bCopy, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        card.addView(col);
        showModalDialog(d, card);
    }

    private void openOemBackgroundPowerManager() {
        try {
            Intent i = new Intent();
            i.setClassName("com.iqoo.powersaving", "com.iqoo.powersaving.BackgroundHighUsageActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {}
        try {
            Intent i = new Intent("com.vivo.abe.highpower.search.powermanageractivity");
            i.setClassName("com.iqoo.powersaving", "com.iqoo.powersaving.activity.ExcessivePowerManagerActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {}
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) {}
        openAppSystemSettings(getPackageName());
    }

    private void openAppSystemSettings(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void copyToClipboard(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
            }
        } catch (Throwable ignored) {}
    }

    private Dialog createModalDialog() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setDimAmount(0.78f);
        }
        return d;
    }

    private LinearLayout createModalCard(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setBackground(roundRect(0xF6111726, 0x3A8AB4F8, 1, 22));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextSize(16.5f);
        tvT.setTypeface(AppTypography.bold(this));
        tvT.setTextColor(COL_INK);
        card.addView(tvT);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvS = new TextView(this);
            tvS.setText(subtitle);
            tvS.setTextSize(12.5f);
            tvS.setTypeface(AppTypography.regular(this));
            tvS.setTextColor(COL_SUB);
            tvS.setLineSpacing(dp(2), 1f);
            tvS.setPadding(0, dp(6), 0, 0);
            card.addView(tvS);
        }
        return card;
    }

    private TextView createModalBtn(String label, boolean primary) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTypeface(AppTypography.semiBold(this));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), dp(11), dp(16), dp(11));
        tv.setTextColor(primary ? 0xFF080B12 : COL_INK);
        tv.setBackground(roundRect(primary ? 0xFFF4F7FF : COL_WELL, primary ? 0 : COL_BORDER, 1, 13));
        return tv;
    }

    private void showModalDialog(Dialog d, View card) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(16), dp(16), dp(16));
        wrap.addView(card, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        d.setContentView(wrap);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(MATCH_PARENT, WRAP_CONTENT);
        }
        L10n.show(d);
    }

    private String buildStatusLine(PushPermissionsEngine.AppEntry e) {
        if (e.isFullyUnlocked()) {
            if (e.autostartAudited) return "✓ Полная защита · Doze · Сеть · Автозапуск";
            return e.shizukuAudited ? "✓ Полная защита · Doze · Сеть 24/7" : "✓ Полная защита · Doze · Увед.";
        }
        List<String> missing = new ArrayList<>();
        if (!e.dozeExempt) missing.add("Doze");
        if (!e.notifGranted) missing.add("Увед.");
        if (e.shizukuAudited && !e.netWhitelisted && e.uid >= 10000) missing.add("Сеть 24/7");
        if (e.autostartAudited && !e.autostartAllowed) missing.add("Автозапуск");
        String prefix = e.isPartiallyUnlocked() ? "⚡ Частично · нет: " : "⚠ Спит в фоне · нет: ";
        return prefix + TextUtils.join(", ", missing);
    }

    private static final class RowHolder {
        LinearLayout card;
        ImageView icon;
        TextView title;
        TextView status;
        TextView check;
        String boundPkg;
    }

    private final class AppListAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleApps.size(); }
        @Override public Object getItem(int position) { return visibleApps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder h;
            if (convertView == null) {
                h = new RowHolder();
                LinearLayout row = new LinearLayout(PushPermissionsActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                row.setLayoutParams(new AbsListView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

                h.icon = new ImageView(PushPermissionsActivity.this);
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(38), dp(38));
                icLp.setMargins(0, 0, dp(11), 0);
                row.addView(h.icon, icLp);

                LinearLayout col = new LinearLayout(PushPermissionsActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
                colLp.setMargins(0, 0, dp(10), 0);
                col.setLayoutParams(colLp);

                h.title = new TextView(PushPermissionsActivity.this);
                h.title.setTextSize(14.2f);
                h.title.setTypeface(AppTypography.semiBold(PushPermissionsActivity.this));
                h.title.setTextColor(COL_INK);
                h.title.setSingleLine(true);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                L10n.skip(h.title);
                col.addView(h.title);

                h.status = new TextView(PushPermissionsActivity.this);
                h.status.setTextSize(11.4f);
                h.status.setTypeface(AppTypography.medium(PushPermissionsActivity.this));
                h.status.setSingleLine(true);
                h.status.setEllipsize(TextUtils.TruncateAt.END);
                h.status.setPadding(0, dp(2), 0, 0);
                col.addView(h.status);

                row.addView(col);

                h.check = new TextView(PushPermissionsActivity.this);
                h.check.setGravity(Gravity.CENTER);
                h.check.setTextSize(13f);
                h.check.setTypeface(AppTypography.bold(PushPermissionsActivity.this));
                row.addView(h.check, new LinearLayout.LayoutParams(dp(24), dp(24)));

                h.card = row;
                row.setTag(h);
                convertView = row;
            } else {
                h = (RowHolder) convertView.getTag();
            }

            final PushPermissionsEngine.AppEntry e = visibleApps.get(position);
            h.boundPkg = e.pkg;
            h.title.setText(e.priority ? ("★ " + e.label) : e.label);

            String statusTxt = buildStatusLine(e);
            h.status.setText(L10n.isEnglish() ? L10n.tr(statusTxt) : statusTxt);
            h.status.setTextColor(e.isFullyUnlocked() ? COL_GREEN
                    : (e.isPartiallyUnlocked() ? COL_AMBER : COL_CORAL));

            h.card.setBackground(roundRect(
                    e.selected ? COL_CARD_ACTIVE : COL_CARD,
                    e.selected ? COL_BORDER_ON : COL_BORDER,
                    1, 15
            ));

            if (e.selected) {
                h.check.setText("✓");
                h.check.setTextColor(0xFF080B12);
                h.check.setBackground(roundRect(COL_ACCENT, 0, 0, 8));
            } else {
                h.check.setText("");
                h.check.setBackground(roundRect(0x14FFFFFF, 0x44FFFFFF, 1, 8));
            }

            Drawable cached = iconCache.get(e.pkg);
            if (cached != null) {
                h.icon.setImageDrawable(cached);
            } else {
                h.icon.setImageDrawable(null);
                final RowHolder holderRef = h;
                final String targetPkg = e.pkg;
                iconExec.execute(() -> {
                    try {
                        Drawable d = getPackageManager().getApplicationIcon(targetPkg);
                        if (d != null) {
                            iconCache.put(targetPkg, d);
                            mainHandler.post(() -> {
                                if (targetPkg.equals(holderRef.boundPkg)) {
                                    holderRef.icon.setImageDrawable(d);
                                }
                            });
                        }
                    } catch (Throwable ignored) {}
                });
            }
            return convertView;
        }
    }
}
