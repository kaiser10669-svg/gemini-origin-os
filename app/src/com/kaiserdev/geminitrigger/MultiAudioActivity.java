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
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Ceramic Obsidian full-screen Multi-Audio manager ("Мультизвук").
 * Lets users allow simultaneous audio playback across apps (and OriginOS/ColorOS clone profiles)
 * using Android's standard TAKE_AUDIO_FOCUS AppOp via Shizuku or copyable ADB commands.
 */
public final class MultiAudioActivity extends Activity {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_ACTIVE = 1;

    private static final int COL_BG = 0xFF070A12;
    private static final int COL_CARD = 0xFF111726;
    private static final int COL_CARD_ON = 0xFF16283C;
    private static final int COL_WELL = 0xFF0C111E;
    private static final int COL_BORDER = 0x22FFFFFF;
    private static final int COL_BORDER_ON = 0x8832D583;
    private static final int COL_BORDER_ADB = 0x885B95FF;
    private static final int COL_INK = 0xFFF4F7FF;
    private static final int COL_SUB = 0xFFB0BDD6;
    private static final int COL_MUTED = 0xFF7F8FA9;
    private static final int COL_ACCENT = 0xFF5B95FF;
    private static final int COL_GREEN = 0xFF32D583;
    private static final int COL_AMBER = 0xFFF5A524;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService iconExec = Executors.newFixedThreadPool(2);
    private final LruCache<String, Drawable> iconCache = new LruCache<>(160);

    private final List<MultiAudioEngine.AppEntry> allApps = new ArrayList<>();
    private final List<MultiAudioEngine.AppEntry> visibleApps = new ArrayList<>();

    private int filterMode = FILTER_ALL;
    private boolean shizukuReady = false;
    private boolean busy = false;
    private String searchQuery = "";

    private LinearLayout rootLayout;
    private TextView tvHeaderSub;
    private TextView tvShizukuPill;
    private EditText etSearch;
    private TextView btnClearSearch;
    private final TextView[] filterTabs = new TextView[2];
    private ListView listView;
    private TextView tvEmpty;
    private TextView btnAdb;
    private TextView btnReset;
    private AppAdapter adapter;

    private final Shizuku.OnRequestPermissionResultListener shizukuPermListener =
            (requestCode, grantResult) -> {
                if (requestCode == ShizukuHelper.SHIZUKU_REQ_CODE) {
                    mainHandler.post(() -> {
                        updateShizukuPill();
                        if (grantResult == PackageManager.PERMISSION_GRANTED) {
                            L10n.makeToast(MultiAudioActivity.this,
                                    "Доступ Shizuku получен", Toast.LENGTH_SHORT).show();
                            scanApps();
                        }
                    });
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppTypography.warmUp(this);

        if (savedInstanceState != null) {
            filterMode = savedInstanceState.getInt("filter", FILTER_ALL);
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
        updateShizukuPill();
        scanApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateShizukuPill();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("filter", filterMode);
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

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(COL_BG);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(12), dp(14), dp(10));

        TextView btnBack = new TextView(this);
        btnBack.setText("←");
        btnBack.setTextColor(COL_INK);
        btnBack.setTextSize(20f);
        btnBack.setTypeface(AppTypography.semiBold(this));
        btnBack.setGravity(Gravity.CENTER);
        btnBack.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 12));
        btnBack.setOnClickListener(v -> {
            HapticEngine.playClick(this, v);
            finish();
        });
        header.addView(btnBack, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        tLp.setMargins(dp(12), 0, dp(8), 0);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Мультизвук");
        tvTitle.setTextColor(COL_INK);
        tvTitle.setTextSize(19f);
        tvTitle.setTypeface(AppTypography.bold(this));
        titleCol.addView(tvTitle);

        tvHeaderSub = new TextView(this);
        tvHeaderSub.setText("Одновременный звук приложений");
        tvHeaderSub.setTextColor(COL_SUB);
        tvHeaderSub.setTextSize(12.5f);
        tvHeaderSub.setTypeface(AppTypography.regular(this));
        titleCol.addView(tvHeaderSub);
        header.addView(titleCol, tLp);

        tvShizukuPill = new TextView(this);
        tvShizukuPill.setTextSize(12f);
        tvShizukuPill.setTypeface(AppTypography.semiBold(this));
        tvShizukuPill.setPadding(dp(11), dp(7), dp(11), dp(7));
        tvShizukuPill.setClickable(true);
        tvShizukuPill.setOnClickListener(v -> {
            HapticEngine.playClick(this, v);
            handleShizukuTap();
        });
        header.addView(tvShizukuPill);
        rootLayout.addView(header, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        // Helpful concise guide well
        TextView tvTip = new TextView(this);
        tvTip.setText("Включайте на приложениях, которые перебивают музыку (игры, Telegram, браузер, навигатор) — плеер перестанет вставать на паузу. Настройка переживает перезагрузку. Если редкое приложение замолчит при включении, просто выключите его обратно.");
        tvTip.setTextColor(COL_SUB);
        tvTip.setTextSize(12.5f);
        tvTip.setLineSpacing(dp(2), 1f);
        tvTip.setPadding(dp(13), dp(10), dp(13), dp(10));
        tvTip.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 14));
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        tipLp.setMargins(dp(14), dp(2), dp(14), dp(10));
        rootLayout.addView(tvTip, tipLp);

        // Search bar
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(12), dp(4), dp(10), dp(4));
        searchRow.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 14));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        srLp.setMargins(dp(14), 0, dp(14), dp(8));

        etSearch = new EditText(this);
        etSearch.setHint("Поиск приложения или пакета…");
        etSearch.setHintTextColor(COL_MUTED);
        etSearch.setTextColor(COL_INK);
        etSearch.setTextSize(14f);
        etSearch.setSingleLine(true);
        etSearch.setBackground(null);
        etSearch.setPadding(dp(4), dp(8), dp(4), dp(8));
        etSearch.setText(searchQuery);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                rebuildVisibleList();
            }
        });
        searchRow.addView(etSearch, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        btnClearSearch = new TextView(this);
        btnClearSearch.setText("✕");
        btnClearSearch.setTextColor(COL_MUTED);
        btnClearSearch.setTextSize(15f);
        btnClearSearch.setPadding(dp(8), dp(4), dp(6), dp(4));
        btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        searchRow.addView(btnClearSearch);
        rootLayout.addView(searchRow, srLp);

        // Filter tabs
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabRowLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        tabRowLp.setMargins(dp(14), 0, dp(14), dp(8));
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView tab = new TextView(this);
            tab.setGravity(Gravity.CENTER);
            tab.setTextSize(13f);
            tab.setTypeface(AppTypography.semiBold(this));
            tab.setPadding(dp(10), dp(9), dp(10), dp(9));
            tab.setClickable(true);
            tab.setOnClickListener(v -> {
                HapticEngine.playClick(this, v);
                filterMode = idx;
                updateTabUi();
                rebuildVisibleList();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
            if (i == 1) lp.setMarginStart(dp(8));
            tabsRow.addView(tab, lp);
            filterTabs[i] = tab;
        }
        rootLayout.addView(tabsRow, tabRowLp);

        // List area
        LinearLayout listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(7));
        listView.setClipToPadding(false);
        listView.setPadding(dp(14), dp(2), dp(14), dp(10));
        adapter = new AppAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visibleApps.size()) return;
            onAppTapped(visibleApps.get(position), view);
        });
        listWrap.addView(listView, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        tvEmpty = new TextView(this);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setTextColor(COL_MUTED);
        tvEmpty.setTextSize(14f);
        tvEmpty.setPadding(dp(24), dp(36), dp(24), dp(36));
        tvEmpty.setVisibility(View.GONE);
        listWrap.addView(tvEmpty, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        rootLayout.addView(listWrap, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // Bottom bar: ADB export + Reset all
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(dp(14), dp(10), dp(14), dp(14));
        bottom.setBackgroundColor(COL_WELL);

        btnAdb = new TextView(this);
        btnAdb.setText("Команды ADB");
        btnAdb.setGravity(Gravity.CENTER);
        btnAdb.setTextColor(COL_INK);
        btnAdb.setTextSize(13.5f);
        btnAdb.setTypeface(AppTypography.semiBold(this));
        btnAdb.setPadding(dp(12), dp(12), dp(12), dp(12));
        btnAdb.setBackground(roundRect(COL_CARD, COL_BORDER_ADB, 1, 999));
        btnAdb.setClickable(true);
        btnAdb.setOnClickListener(v -> {
            HapticEngine.playClick(this, v);
            showAdbDialog();
        });
        bottom.addView(btnAdb, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        btnReset = new TextView(this);
        btnReset.setText("Сбросить всё");
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setTextColor(0xFFFF8896);
        btnReset.setTextSize(13.5f);
        btnReset.setTypeface(AppTypography.semiBold(this));
        btnReset.setPadding(dp(12), dp(12), dp(12), dp(12));
        btnReset.setBackground(roundRect(0x1AFF5A6E, 0x55FF5A6E, 1, 999));
        btnReset.setClickable(true);
        btnReset.setOnClickListener(v -> {
            HapticEngine.playClick(this, v);
            confirmResetAll();
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        rLp.setMarginStart(dp(10));
        bottom.addView(btnReset, rLp);

        rootLayout.addView(bottom, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        updateTabUi();
    }

    private void applyWindowInsets() {
        rootLayout.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bot = insets.getSystemWindowInsetBottom();
            v.setPadding(0, top, 0, bot);
            return insets;
        });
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
            tvShizukuPill.setBackground(roundRect(0x22F5A524, 0x77F5A524, 1, 999));
        } else {
            tvShizukuPill.setText("● ADB / Shizuku");
            tvShizukuPill.setTextColor(COL_SUB);
            tvShizukuPill.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 999));
        }
        updateBottomButtons();
    }

    private void handleShizukuTap() {
        ShizukuHelper.State st = ShizukuHelper.getState(this);
        if (st == ShizukuHelper.State.READY) {
            L10n.makeToast(this, "Обновляем статус приложений…", Toast.LENGTH_SHORT).show();
            scanApps();
        } else if (st == ShizukuHelper.State.NO_PERMISSION) {
            ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
        } else {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (launch != null) {
                    startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {}
            L10n.makeToast(this, "Установите и запустите Shizuku или используйте «Команды ADB»", Toast.LENGTH_LONG).show();
        }
    }

    private void scanApps() {
        tvHeaderSub.setText(L10n.tr("Сканируем приложения…"));
        MultiAudioEngine.scanAsync(this, (apps, ready, activeCount, cloneUsersFound) -> {
            if (isFinishing() || isDestroyed()) return;
            shizukuReady = ready;
            allApps.clear();
            allApps.addAll(apps);
            updateShizukuPill();
            if (ready) {
                String sub = L10n.tr("Активно") + ": " + activeCount
                        + (cloneUsersFound > 0 ? " · " + L10n.tr("с клонами") : "");
                tvHeaderSub.setText(sub);
            } else {
                tvHeaderSub.setText(L10n.tr("Отметьте приложения для ADB или включите Shizuku"));
            }
            updateTabUi();
            rebuildVisibleList();
            updateBottomButtons();
        });
    }

    private int countActive() {
        int c = 0;
        for (MultiAudioEngine.AppEntry e : allApps) if (e.allowTogether) c++;
        return c;
    }

    private int countAdbSelected() {
        int c = 0;
        for (MultiAudioEngine.AppEntry e : allApps) if (e.adbSelected) c++;
        return c;
    }

    private void updateTabUi() {
        int active = countActive();
        filterTabs[FILTER_ALL].setText(L10n.tr("Все") + " (" + allApps.size() + ")");
        filterTabs[FILTER_ACTIVE].setText(L10n.tr("Включено") + " (" + active + ")");
        for (int i = 0; i < 2; i++) {
            boolean sel = (i == filterMode);
            filterTabs[i].setTextColor(sel ? COL_INK : COL_SUB);
            filterTabs[i].setBackground(sel
                    ? roundRect(0x285B95FF, 0x885B95FF, 1, 12)
                    : roundRect(COL_CARD, COL_BORDER, 1, 12));
        }
    }

    private void updateBottomButtons() {
        int active = countActive();
        int adbSel = countAdbSelected();
        if (!shizukuReady && adbSel > 0) {
            btnAdb.setText(L10n.tr("Команды ADB") + " (" + adbSel + ")");
        } else {
            btnAdb.setText(L10n.tr("Команды ADB"));
        }
        btnReset.setAlpha(shizukuReady && active > 0 ? 1f : 0.45f);
    }

    private void rebuildVisibleList() {
        visibleApps.clear();
        String q = searchQuery.toLowerCase(Locale.ROOT);
        for (MultiAudioEngine.AppEntry e : allApps) {
            if (filterMode == FILTER_ACTIVE && !e.allowTogether) continue;
            if (!q.isEmpty()) {
                boolean match = e.label.toLowerCase(Locale.ROOT).contains(q)
                        || e.pkg.toLowerCase(Locale.ROOT).contains(q);
                if (!match) continue;
            }
            visibleApps.add(e);
        }
        adapter.notifyDataSetChanged();
        if (visibleApps.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText(filterMode == FILTER_ACTIVE
                    ? L10n.tr("Пока нет приложений с включённым мультизвуком")
                    : L10n.tr("Ничего не найдено"));
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private void onAppTapped(MultiAudioEngine.AppEntry entry, View view) {
        HapticEngine.playClick(this, view);
        if (!shizukuReady) {
            entry.adbSelected = !entry.adbSelected;
            adapter.notifyDataSetChanged();
            updateBottomButtons();
            return;
        }
        if (busy) return;
        busy = true;
        final boolean targetState = !entry.allowTogether;
        entry.allowTogether = targetState;
        adapter.notifyDataSetChanged();
        updateTabUi();
        updateBottomButtons();

        MultiAudioEngine.setAppModeAsync(this, entry.pkg, entry.userId, targetState, (ok, actual, msg) -> {
            busy = false;
            if (isFinishing() || isDestroyed()) return;
            entry.allowTogether = actual;
            adapter.notifyDataSetChanged();
            updateTabUi();
            updateBottomButtons();
            tvHeaderSub.setText(L10n.tr("Активно") + ": " + countActive());
            if (!ok) {
                L10n.makeToast(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmResetAll() {
        if (!shizukuReady) {
            L10n.makeToast(this, "Для автосброса нужен Shizuku (или используйте «Команды ADB»)", Toast.LENGTH_SHORT).show();
            return;
        }
        List<MultiAudioEngine.Target> targets = new ArrayList<>();
        for (MultiAudioEngine.AppEntry e : allApps) {
            if (e.allowTogether) targets.add(new MultiAudioEngine.Target(e.pkg, e.userId));
        }
        if (targets.isEmpty()) {
            L10n.makeToast(this, "Нет включённых приложений", Toast.LENGTH_SHORT).show();
            return;
        }
        if (busy) return;
        busy = true;
        MultiAudioEngine.resetAllAsync(this, targets, (ok, ignored, msg) -> {
            busy = false;
            if (isFinishing() || isDestroyed()) return;
            if (ok) {
                for (MultiAudioEngine.AppEntry e : allApps) e.allowTogether = false;
                updateTabUi();
                rebuildVisibleList();
                updateBottomButtons();
                tvHeaderSub.setText(L10n.tr("Активно") + ": 0");
            }
            L10n.makeToast(this, msg, Toast.LENGTH_SHORT).show();
        });
    }

    private void showAdbDialog() {
        List<MultiAudioEngine.Target> targets = new ArrayList<>();
        for (MultiAudioEngine.AppEntry e : allApps) {
            if ((!shizukuReady && e.adbSelected) || (shizukuReady && e.allowTogether)) {
                targets.add(new MultiAudioEngine.Target(e.pkg, e.userId));
            }
        }
        if (targets.isEmpty()) {
            // Provide a ready-to-use example for top installed suggested apps
            for (MultiAudioEngine.AppEntry e : allApps) {
                if (e.suggested && !e.cloneProfile) {
                    targets.add(new MultiAudioEngine.Target(e.pkg, e.userId));
                    if (targets.size() >= 3) break;
                }
            }
        }
        if (targets.isEmpty()) {
            L10n.makeToast(this, "Выберите хотя бы одно приложение в списке", Toast.LENGTH_SHORT).show();
            return;
        }
        final String enableCmds = MultiAudioEngine.buildAdbCommandsText(targets, true);
        final String resetCmds = MultiAudioEngine.buildAdbCommandsText(targets, false);

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setDimAmount(0.76f);
        }

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                getResources().getDisplayMetrics().density, 22f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x368AB4F8, 0x1EFFFFFF, 0x16FFFFFF
        ));

        TextView t = new TextView(this);
        t.setText(L10n.tr("Команды ADB (без Shizuku)"));
        AppTypography.applyModalTitle(t);
        t.setPadding(0, 0, 0, dp(8));
        card.addView(t);

        TextView lblOn = new TextView(this);
        lblOn.setText(L10n.tr("Включить одновременный звук:"));
        lblOn.setTextColor(COL_GREEN);
        lblOn.setTextSize(12.5f);
        lblOn.setTypeface(AppTypography.semiBold(this));
        card.addView(lblOn);

        TextView codeOn = new TextView(this);
        codeOn.setText(enableCmds);
        codeOn.setTextColor(COL_INK);
        codeOn.setTextSize(11.5f);
        codeOn.setTypeface(AppTypography.monoMedium(this));
        codeOn.setPadding(dp(10), dp(8), dp(10), dp(8));
        codeOn.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 10));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        cLp.setMargins(0, dp(4), 0, dp(10));
        card.addView(codeOn, cLp);

        TextView lblOff = new TextView(this);
        lblOff.setText(L10n.tr("Вернуть стандартный фокус:"));
        lblOff.setTextColor(COL_SUB);
        lblOff.setTextSize(12.5f);
        lblOff.setTypeface(AppTypography.semiBold(this));
        card.addView(lblOff);

        TextView codeOff = new TextView(this);
        codeOff.setText(resetCmds);
        codeOff.setTextColor(COL_SUB);
        codeOff.setTextSize(11.5f);
        codeOff.setTypeface(AppTypography.monoMedium(this));
        codeOff.setPadding(dp(10), dp(8), dp(10), dp(8));
        codeOff.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 10));
        card.addView(codeOff, cLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnCopy = new TextView(this);
        btnCopy.setText(L10n.tr("Копировать включение"));
        btnCopy.setGravity(Gravity.CENTER);
        btnCopy.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnCopy.setTextSize(13.5f);
        btnCopy.setTypeface(AppTypography.semiBold(this));
        btnCopy.setPadding(dp(12), dp(12), dp(12), dp(12));
        btnCopy.setBackground(roundRect(EliteUiComponents.COL_CTA_BG, 0, 0, 999));
        btnCopy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("KaiAssist MultiAudio ADB", enableCmds));
                L10n.makeToast(this, "Команды скопированы", Toast.LENGTH_SHORT).show();
            }
            d.dismiss();
        });
        actions.addView(btnCopy, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView btnClose = new TextView(this);
        btnClose.setText(L10n.tr("Закрыть"));
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setTextColor(COL_SUB);
        btnClose.setTextSize(13.5f);
        btnClose.setTypeface(AppTypography.medium(this));
        btnClose.setPadding(dp(14), dp(12), dp(14), dp(12));
        btnClose.setOnClickListener(v -> d.dismiss());
        actions.addView(btnClose);
        card.addView(actions);

        ScrollView sv = new ScrollView(this);
        outer.addView(card);
        sv.addView(outer);
        d.setContentView(sv);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(MATCH_PARENT, WRAP_CONTENT);
        }
        L10n.show(d);
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleApps.size(); }
        @Override public Object getItem(int position) { return visibleApps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(MultiAudioActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));

                h = new Holder();
                h.root = row;

                h.icon = new ImageView(MultiAudioActivity.this);
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(h.icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

                LinearLayout col = new LinearLayout(MultiAudioActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
                cLp.setMargins(dp(12), 0, dp(10), 0);

                h.title = new TextView(MultiAudioActivity.this);
                h.title.setTextColor(COL_INK);
                h.title.setTextSize(14.5f);
                h.title.setTypeface(AppTypography.semiBold(MultiAudioActivity.this));
                h.title.setMaxLines(1);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(h.title);

                h.sub = new TextView(MultiAudioActivity.this);
                h.sub.setTextSize(12f);
                h.sub.setTypeface(AppTypography.medium(MultiAudioActivity.this));
                h.sub.setMaxLines(1);
                h.sub.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(h.sub);
                row.addView(col, cLp);

                h.badge = new TextView(MultiAudioActivity.this);
                h.badge.setTextSize(12f);
                h.badge.setTypeface(AppTypography.semiBold(MultiAudioActivity.this));
                h.badge.setPadding(dp(11), dp(6), dp(11), dp(6));
                row.addView(h.badge);

                row.setTag(h);
                convertView = row;
            } else {
                h = (Holder) convertView.getTag();
            }

            MultiAudioEngine.AppEntry e = visibleApps.get(position);
            h.pkgTag = e.pkg;
            h.title.setText(e.cloneProfile ? (e.label + " · " + L10n.tr("Клон")) : e.label);

            if (shizukuReady) {
                if (e.allowTogether) {
                    h.root.setBackground(roundRect(COL_CARD_ON, COL_BORDER_ON, 1, 16));
                    h.sub.setText(L10n.tr("Играет вместе с другими"));
                    h.sub.setTextColor(COL_GREEN);
                    h.badge.setText(L10n.tr("ВКЛ"));
                    h.badge.setTextColor(0xFF061B12);
                    h.badge.setBackground(roundRect(COL_GREEN, 0, 0, 999));
                } else {
                    h.root.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 16));
                    h.sub.setText(e.pkg);
                    h.sub.setTextColor(COL_MUTED);
                    h.badge.setText(L10n.tr("ВЫКЛ"));
                    h.badge.setTextColor(COL_SUB);
                    h.badge.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 999));
                }
            } else {
                if (e.adbSelected) {
                    h.root.setBackground(roundRect(0xFF16243E, COL_BORDER_ADB, 1, 16));
                    h.sub.setText(L10n.tr("Выбрано для команд ADB"));
                    h.sub.setTextColor(COL_ACCENT);
                    h.badge.setText("✓ ADB");
                    h.badge.setTextColor(COL_INK);
                    h.badge.setBackground(roundRect(COL_ACCENT, 0, 0, 999));
                } else {
                    h.root.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 16));
                    h.sub.setText(e.pkg);
                    h.sub.setTextColor(COL_MUTED);
                    h.badge.setText("ADB");
                    h.badge.setTextColor(COL_MUTED);
                    h.badge.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 999));
                }
            }

            Drawable cached = iconCache.get(e.pkg);
            if (cached != null) {
                h.icon.setImageDrawable(cached);
            } else {
                h.icon.setImageDrawable(null);
                final String pkg = e.pkg;
                final Holder holderRef = h;
                iconExec.execute(() -> {
                    try {
                        Drawable d = getPackageManager().getApplicationIcon(pkg);
                        if (d != null) {
                            iconCache.put(pkg, d);
                            mainHandler.post(() -> {
                                if (pkg.equals(holderRef.pkgTag)) {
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

    private static final class Holder {
        LinearLayout root;
        ImageView icon;
        TextView title;
        TextView sub;
        TextView badge;
        String pkgTag;
    }

    private GradientDrawable roundRect(int fill, int stroke, int strokeDp, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0 && stroke != 0) {
            gd.setStroke(Math.max(1, dp(strokeDp)), stroke);
        }
        return gd;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
