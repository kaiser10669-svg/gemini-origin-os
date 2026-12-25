package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Clean, consumer-friendly Icon Badges manager for OriginOS & ColorOS:
 *  - Shows crisp numeric unread counters (1, 5, 99+) on Telegram, WhatsApp, VK, Mail & any chosen app.
 *  - Lets you disable annoying stock counters on SMS (com.android.mms) or globally via Android badging.
 *  - 0.00% idle battery: purely event-driven NotificationListenerService + Launcher-only overlay.
 */
public final class IconBadgesActivity extends Activity {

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
    private static final int COL_CORAL = 0xFFFF3B30;

    private static final class AppRowData {
        final String pkg;
        final String label;
        final Drawable icon;
        final boolean isRecommended;

        AppRowData(String pkg, String label, Drawable icon, boolean isRecommended) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
            this.isRecommended = isRecommended;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<AppRowData> allApps = new ArrayList<AppRowData>();
    private boolean showAllTab = false; // false = Active/Enabled, true = All apps
    private String searchQuery = "";
    private boolean styleExpanded = false;
    private boolean suppressCallbacks = false;

    private TextView statusBadge;
    private Switch masterSwitch;
    private TextView masterSubText;
    private TextView grantAccessBtn;
    private Switch smsMuteSwitch;
    private TextView smsSubText;
    private Switch systemBadgesSwitch;
    private TextView tabActiveBtn;
    private TextView tabAllBtn;
    private LinearLayout appsListContainer;
    private TextView styleHeaderBtn;
    private LinearLayout stylePanel;
    private LinearLayout styleChipsRow;
    private View showZeroRow;
    private View dotColorRow;
    private LinearLayout dotPreview;
    private String previewKey = "";

    private final IconBadgeEngine.CountChangeListener countListener = new IconBadgeEngine.CountChangeListener() {
        @Override
        public void onBadgeCountsChanged() {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    refreshHeaderAndSwitches();
                    renderAppsList();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        try {
            Window w = getWindow();
            w.setStatusBarColor(COL_BG);
            w.setNavigationBarColor(COL_BG);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                w.setDecorFitsSystemWindows(true);
            }
        } catch (Throwable ignored) {
        }

        IconBadgeEngine.ensureDefaultsSeeded(this);
        buildUi();
        refreshHeaderAndSwitches();
        loadInstalledAppsAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IconBadgeEngine.setUiListener(countListener);
        KaiNotificationListenerService.requestResync(this);
        refreshHeaderAndSwitches();
        renderAppsList();
    }

    @Override
    protected void onPause() {
        IconBadgeEngine.setUiListener(null);
        super.onPause();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedBox(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COL_BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                    v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
                    return insets;
                }
            });
        }

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(10));

        TextView backBtn = new TextView(this);
        backBtn.setText("‹");
        backBtn.setTextSize(24f);
        backBtn.setTextColor(COL_INK);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setBackground(roundedBox(COL_CARD, COL_BORDER, 20));
        backBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        header.addView(backBtn);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        tLp.leftMargin = dp(12);
        titleBox.setLayoutParams(tLp);

        TextView title = new TextView(this);
        title.setText("Счётчики на иконках");
        title.setTextColor(COL_INK);
        title.setTextSize(19.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(title);

        TextView sub = new TextView(this);
        sub.setText("По уведомлениям в шторке");
        sub.setTextColor(COL_SUB);
        sub.setTextSize(12.5f);
        titleBox.addView(sub);
        header.addView(titleBox);

        statusBadge = new TextView(this);
        statusBadge.setText("Выкл");
        statusBadge.setTextSize(11.5f);
        statusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        statusBadge.setTextColor(COL_MUTED);
        statusBadge.setPadding(dp(11), dp(5), dp(11), dp(5));
        statusBadge.setBackground(roundedBox(COL_WELL, COL_BORDER, 14));
        header.addView(statusBadge);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(6), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // ==================== CARD 1: MASTER ENABLE + LIVE PREVIEW ====================
        LinearLayout card1 = makeCard();
        content.addView(card1);

        LinearLayout mRow = new LinearLayout(this);
        mRow.setOrientation(LinearLayout.HORIZONTAL);
        mRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout mTexts = new LinearLayout(this);
        mTexts.setOrientation(LinearLayout.VERTICAL);
        mTexts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView mTitle = new TextView(this);
        mTitle.setText("Показывать счётчики");
        mTitle.setTextColor(COL_INK);
        mTitle.setTextSize(16.5f);
        mTitle.setTypeface(Typeface.DEFAULT_BOLD);
        mTexts.addView(mTitle);

        masterSubText = new TextView(this);
        masterSubText.setText("Показывает цифры или точки на иконках рабочего стола");
        masterSubText.setTextColor(COL_SUB);
        masterSubText.setTextSize(12.5f);
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        msLp.topMargin = dp(2);
        masterSubText.setLayoutParams(msLp);
        mTexts.addView(masterSubText);
        mRow.addView(mTexts);

        masterSwitch = new Switch(this);
        masterSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (suppressCallbacks) return;
                onMasterToggled(isChecked);
            }
        });
        mRow.addView(masterSwitch);
        card1.addView(mRow);

        grantAccessBtn = makeCompactButton("Разрешить доступ к уведомлениям", COL_AMBER, 0);
        grantAccessBtn.setTextColor(0xFF140D02);
        LinearLayout.LayoutParams gaLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        gaLp.topMargin = dp(12);
        grantAccessBtn.setLayoutParams(gaLp);
        grantAccessBtn.setVisibility(View.GONE);
        grantAccessBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!IconBadgeEngine.isNotificationListenerGranted(IconBadgesActivity.this)) {
                    requestNotificationAccess();
                } else if (GeminiPowerService.instance == null) {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (RuntimeException ignored) {}
                } else {
                    KaiNotificationListenerService.requestResync(IconBadgesActivity.this);
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (RuntimeException ignored) {}
                }
            }
        });
        card1.addView(grantAccessBtn);

        TextView previewBtn = makeCompactButton("Проверить на рабочем столе · 12 с", COL_CARD_ACTIVE, COL_BORDER_ON);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        pvLp.topMargin = dp(12);
        previewBtn.setLayoutParams(pvLp);
        previewBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!IconBadgeEngine.isEnabled(IconBadgesActivity.this)) {
                    IconBadgeEngine.setEnabled(IconBadgesActivity.this, true);
                }
                IconBadgeEngine.triggerPreviewBadges(IconBadgesActivity.this);
                L10n.makeToast(IconBadgesActivity.this,
                        IconBadgeEngine.getBadgeStyle(IconBadgesActivity.this) == IconBadgeEngine.STYLE_DOT
                                ? "Тестовые точки исчезнут через 12 секунд"
                                : "На иконках без уведомлений появится тестовая «3» на 12 секунд",
                        Toast.LENGTH_SHORT).show();
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(home); } catch (Throwable ignored) {}
            }
        });
        card1.addView(previewBtn);

        // ==================== CARD 2: DISABLE ANNOYING SMS & STOCK BADGES ====================
        LinearLayout card2 = makeCard();
        LinearLayout.LayoutParams c2Lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        c2Lp.topMargin = dp(12);
        card2.setLayoutParams(c2Lp);
        content.addView(card2);

        TextView c2Head = new TextView(this);
        c2Head.setText("Отключение лишних счётчиков");
        c2Head.setTextColor(COL_INK);
        c2Head.setTextSize(15.5f);
        c2Head.setTypeface(Typeface.DEFAULT_BOLD);
        card2.addView(c2Head);

        // SMS mute toggle
        LinearLayout smsRow = makeSwitchRow(
                "Убрать счётчик на СМС",
                "Обнуляет и скрывает надоедливый бейдж на «Сообщениях»",
                new SwitchCreator() {
                    @Override
                    public void bind(Switch sw) {
                        smsMuteSwitch = sw;
                        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                            @Override
                            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                                if (suppressCallbacks) return;
                                IconBadgeEngine.setSmsBadgeMuted(IconBadgesActivity.this, checked);
                                if (checked) {
                                    Toast.makeText(IconBadgesActivity.this,
                                            "Счётчик СМС сброшен · если точка осталась, выключите «Системные счётчики» ниже",
                                            Toast.LENGTH_LONG).show();
                                }
                                refreshHeaderAndSwitches();
                            }
                        });
                    }
                });
        if (smsRow.getChildAt(0) instanceof LinearLayout) {
            LinearLayout smsTexts = (LinearLayout) smsRow.getChildAt(0);
            if (smsTexts.getChildCount() > 1 && smsTexts.getChildAt(1) instanceof TextView) {
                smsSubText = (TextView) smsTexts.getChildAt(1);
            }
        }
        card2.addView(smsRow);

        // System global notification_badging toggle
        LinearLayout sysRow = makeSwitchRow(
                "Системные счётчики Android",
                "Выключите, чтобы убрать все стандартные бейджи (СМС, Телефон, система) и оставить только выбранные ниже",
                new SwitchCreator() {
                    @Override
                    public void bind(Switch sw) {
                        systemBadgesSwitch = sw;
                        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                            @Override
                            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                                if (suppressCallbacks) return;
                                boolean ok = IconBadgeEngine.setSystemNotificationBadging(IconBadgesActivity.this, checked);
                                if (!ok) {
                                    Toast.makeText(IconBadgesActivity.this,
                                            "Нужны системные права (Shizuku / ПК-скрипт) — открываю настройки",
                                            Toast.LENGTH_LONG).show();
                                    try {
                                        startActivity(new Intent("android.settings.NOTIFICATION_SETTINGS")
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                    } catch (Throwable ignored) {
                                        try {
                                            startActivity(new Intent(Settings.ACTION_SETTINGS)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                        } catch (Throwable ignored2) {}
                                    }
                                } else {
                                    Toast.makeText(IconBadgesActivity.this,
                                            checked ? "Системные счётчики включены" : "Системные счётчики отключены (СМС и система чистые!)",
                                            Toast.LENGTH_SHORT).show();
                                }
                                refreshHeaderAndSwitches();
                            }
                        });
                    }
                });
        card2.addView(sysRow);

        TextView openSmsSettingsBtn = makeCompactButton("Отключить метку СМС в системе ↗", COL_WELL, COL_BORDER);
        LinearLayout.LayoutParams osLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        osLp.topMargin = dp(10);
        openSmsSettingsBtn.setLayoutParams(osLp);
        openSmsSettingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String smsPkg = IconBadgeEngine.findInstalledSmsPackage(IconBadgesActivity.this);
                IconBadgeEngine.setSmsBadgeMuted(IconBadgesActivity.this, true);
                Toast.makeText(IconBadgesActivity.this,
                        "Отключите «Значок приложения / Метка на иконке» для СМС", Toast.LENGTH_LONG).show();
                IconBadgeEngine.openAppNotificationSettings(IconBadgesActivity.this, smsPkg);
            }
        });
        card2.addView(openSmsSettingsBtn);

        // ==================== CARD 3: STYLE (COLLAPSED BY DEFAULT) ====================
        LinearLayout styleCard = makeCard();
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        scLp.topMargin = dp(12);
        styleCard.setLayoutParams(scLp);
        content.addView(styleCard);

        styleHeaderBtn = new TextView(this);
        styleHeaderBtn.setText("Вид счётчиков  ▾");
        styleHeaderBtn.setTextColor(COL_SUB);
        styleHeaderBtn.setTextSize(14f);
        styleHeaderBtn.setTypeface(Typeface.DEFAULT_BOLD);
        styleHeaderBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                styleExpanded = !styleExpanded;
                stylePanel.setVisibility(styleExpanded ? View.VISIBLE : View.GONE);
                refreshDotPreview();
                styleHeaderBtn.setText(styleExpanded ? "Вид счётчиков  ▴" : "Вид счётчиков  ▾");
            }
        });
        styleCard.addView(styleHeaderBtn);

        stylePanel = new LinearLayout(this);
        stylePanel.setOrientation(LinearLayout.VERTICAL);
        stylePanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        spLp.topMargin = dp(10);
        stylePanel.setLayoutParams(spLp);
        styleChipsRow = new LinearLayout(this);
        styleChipsRow.setOrientation(LinearLayout.HORIZONTAL);
        stylePanel.addView(styleChipsRow);
        showZeroRow = makeSwitchRow("Показывать «0» без уведомлений",
                "Когда уведомлений нет, на иконке останется серый ноль.",
                sw -> {
                    sw.setChecked(IconBadgeEngine.showZero(this));
                    sw.setOnCheckedChangeListener((button, checked) -> IconBadgeEngine.setShowZero(this, checked));
                });
        stylePanel.addView(showZeroRow);
        dotColorRow = makeSwitchRow("В цвет иконки",
                "Подбираем мягкий оттенок для каждого приложения. Выключите, чтобы вернуть красную точку.",
                sw -> {
                    sw.setChecked(IconBadgeEngine.useIconColor(this));
                    sw.setOnCheckedChangeListener((button, checked) -> IconBadgeEngine.setUseIconColor(this, checked));
                });
        stylePanel.addView(dotColorRow);
        dotPreview = new LinearLayout(this);
        dotPreview.setOrientation(LinearLayout.HORIZONTAL);
        dotPreview.setGravity(Gravity.CENTER);
        dotPreview.setPadding(0, dp(9), 0, 0);
        dotPreview.setContentDescription(L10n.tr("Пример точек на иконках"));
        stylePanel.addView(dotPreview);
        styleCard.addView(stylePanel);

        // ==================== CARD 4: PER-APP PICKER (2 CLEAN TABS) ====================
        LinearLayout appsCard = makeCard();
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        acLp.topMargin = dp(12);
        appsCard.setLayoutParams(acLp);
        content.addView(appsCard);

        TextView appsHead = new TextView(this);
        appsHead.setText("Приложения со счётчиками");
        appsHead.setTextColor(COL_INK);
        appsHead.setTextSize(15.5f);
        appsHead.setTypeface(Typeface.DEFAULT_BOLD);
        appsCard.addView(appsHead);

        TextView appsHint = new TextView(this);
        appsHint.setText("Нажмите на название для настроек основного приложения. Удерживайте его, чтобы проверить счётчик клона и указать подпись иконки.");
        appsHint.setTextColor(COL_MUTED);
        appsHint.setTextSize(11.5f);
        LinearLayout.LayoutParams ahLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        ahLp.topMargin = dp(3);
        appsHint.setLayoutParams(ahLp);
        appsCard.addView(appsHint);

        // Search box
        EditText searchEt = new EditText(this);
        searchEt.setHint("Поиск приложения (Telegram, СМС…)");
        searchEt.setTextColor(COL_INK);
        searchEt.setHintTextColor(COL_MUTED);
        searchEt.setTextSize(13.5f);
        searchEt.setSingleLine(true);
        searchEt.setPadding(dp(12), dp(9), dp(12), dp(9));
        searchEt.setBackground(roundedBox(COL_WELL, COL_BORDER, 11));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        sLp.topMargin = dp(10);
        searchEt.setLayoutParams(sLp);
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                renderAppsList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        appsCard.addView(searchEt);

        // 2 Tabs: Active | All
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        trLp.topMargin = dp(10);
        tabsRow.setLayoutParams(trLp);

        tabActiveBtn = makeCompactButton("Включены", COL_CARD_ACTIVE, COL_BORDER_ON);
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        t1Lp.rightMargin = dp(6);
        tabActiveBtn.setLayoutParams(t1Lp);
        tabActiveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAllTab = false;
                updateTabStyles();
                renderAppsList();
            }
        });
        tabsRow.addView(tabActiveBtn);

        tabAllBtn = makeCompactButton("Все приложения", COL_WELL, COL_BORDER);
        tabAllBtn.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        tabAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAllTab = true;
                updateTabStyles();
                renderAppsList();
            }
        });
        tabsRow.addView(tabAllBtn);
        appsCard.addView(tabsRow);

        appsListContainer = new LinearLayout(this);
        appsListContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        alLp.topMargin = dp(10);
        appsListContainer.setLayoutParams(alLp);
        appsCard.addView(appsListContainer);

        L10n.attach(root);
        setContentView(root);
    }

    private interface SwitchCreator {
        void bind(Switch sw);
    }

    private LinearLayout makeSwitchRow(String title, String subtitle, SwitchCreator creator) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundedBox(COL_WELL, COL_BORDER, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(COL_INK);
        t.setTextSize(14f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(COL_MUTED);
        s.setTextSize(11.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        slp.topMargin = dp(2);
        s.setLayoutParams(slp);
        texts.addView(s);
        row.addView(texts);

        Switch sw = new Switch(this);
        creator.bind(sw);
        row.addView(sw);
        return row;
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(15));
        c.setBackground(roundedBox(COL_CARD, COL_BORDER, 18));
        return c;
    }

    private TextView makeCompactButton(String text, int bgColor, int strokeColor) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextColor(COL_INK);
        btn.setTextSize(13f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(12), dp(10), dp(12), dp(10));
        btn.setBackground(roundedBox(bgColor, strokeColor, 11));
        return btn;
    }

    private void onMasterToggled(boolean enable) {
        if (!enable) {
            IconBadgeEngine.setEnabled(this, false);
            refreshHeaderAndSwitches();
            return;
        }
        IconBadgeEngine.setEnabled(this, true);
        if (!IconBadgeEngine.isNotificationListenerGranted(this)) {
            if (IconBadgeEngine.grantNotificationListenerViaShizuku(this)) {
                Toast.makeText(this, "Запрос отправлен. Проверяем доступ к уведомлениям…", Toast.LENGTH_SHORT).show();
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        refreshHeaderAndSwitches();
                    }
                }, 800L);
            } else {
                requestNotificationAccess();
            }
        }
        refreshHeaderAndSwitches();
    }

    private void requestNotificationAccess() {
        if (IconBadgeEngine.grantNotificationListenerViaShizuku(this)) {
            Toast.makeText(this, "Запрос отправлен. Проверяем доступ к уведомлениям…", Toast.LENGTH_SHORT).show();
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refreshHeaderAndSwitches();
                }
            }, 800L);
            return;
        }
        Toast.makeText(this, "Включите «Счётчики на иконках (KaiAssist)»", Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) {
        }
    }

    private void refreshHeaderAndSwitches() {
        suppressCallbacks = true;
        try {
            boolean enabled = IconBadgeEngine.isEnabled(this);
            boolean listenerOk = IconBadgeEngine.isNotificationListenerGranted(this);
            boolean a11yOk = GeminiPowerService.instance != null;
            boolean smsMuted = IconBadgeEngine.isSmsBadgeMuted(this);
            boolean sysBadgesOn = IconBadgeEngine.isSystemNotificationBadgingEnabled(this);

            if (masterSwitch != null) masterSwitch.setChecked(enabled);
            if (smsMuteSwitch != null) smsMuteSwitch.setChecked(smsMuted);
            if (smsSubText != null) {
                if (smsMuted && sysBadgesOn) {
                    smsSubText.setText("На OriginOS 7 родная точка СМС полностью исчезнет после выключения «Системные счётчики Android» ниже или в настройках СМС ↗");
                    smsSubText.setTextColor(COL_AMBER);
                } else if (smsMuted) {
                    smsSubText.setText("Скрыто: системные бейджи выключены, работают только выбранные ниже");
                    smsSubText.setTextColor(COL_GREEN);
                } else {
                    smsSubText.setText("Обнуляет и скрывает надоедливый бейдж на «Сообщениях»");
                    smsSubText.setTextColor(COL_MUTED);
                }
            }
            if (systemBadgesSwitch != null) {
                systemBadgesSwitch.setChecked(sysBadgesOn);
            }
            if (grantAccessBtn != null) {
                grantAccessBtn.setText(L10n.tr(!listenerOk ? "Разрешить доступ к уведомлениям"
                        : !a11yOk ? "Спецвозможности" : "Проверить доступ к уведомлениям"));
                grantAccessBtn.setVisibility(enabled && (!listenerOk || !a11yOk
                        || !KaiNotificationListenerService.isConnected()) ? View.VISIBLE : View.GONE);
            }
            if (statusBadge != null) {
                if (enabled && listenerOk && a11yOk && !KaiNotificationListenerService.isConnected()) {
                    statusBadge.setText("Нет связи");
                    statusBadge.setTextColor(COL_AMBER);
                } else if (enabled && listenerOk && a11yOk) {
                    statusBadge.setText("● Вкл");
                    statusBadge.setTextColor(COL_GREEN);
                } else if (enabled && !listenerOk) {
                    statusBadge.setText("Нет увед.");
                    statusBadge.setTextColor(COL_AMBER);
                } else if (enabled) {
                    statusBadge.setText("Нет жестов");
                    statusBadge.setTextColor(COL_AMBER);
                } else {
                    statusBadge.setText("Выкл");
                    statusBadge.setTextColor(COL_MUTED);
                }
            }
            if (masterSubText != null) {
                if (enabled && listenerOk && a11yOk) {
                    java.util.Map<String, Integer> live = IconBadgeEngine.getSelectedLiveCounts(this);
                    if (!KaiNotificationListenerService.isConnected()) {
                        masterSubText.setText("Ожидание подключения к уведомлениям");
                        masterSubText.setTextColor(COL_AMBER);
                    } else if (live.isEmpty()) {
                        masterSubText.setText("Нет активных уведомлений у выбранных приложений");
                        masterSubText.setTextColor(COL_SUB);
                    } else {
                        int total = 0;
                        for (Integer v : live.values()) {
                            if (v != null) total += v.intValue();
                        }
                        masterSubText.setText(L10n.tr("Непрочитанных в шторке") + " · " + total
                                + " (" + live.size() + " " + L10n.tr("прил.") + ")");
                        masterSubText.setTextColor(COL_GREEN);
                    }
                } else if (enabled && !listenerOk) {
                    masterSubText.setText("Выдайте доступ к уведомлениям, чтобы считать сообщения");
                    masterSubText.setTextColor(COL_AMBER);
                } else if (enabled) {
                    masterSubText.setText("Включите службу жестов KaiAssist для отображения на рабочем столе");
                    masterSubText.setTextColor(COL_AMBER);
                } else {
                    masterSubText.setText("Показывает цифры или точки на иконках рабочего стола");
                    masterSubText.setTextColor(COL_SUB);
                }
            }
            renderStyleChips();
            updateTabStyles();
        } finally {
            suppressCallbacks = false;
        }
    }

    private void renderStyleChips() {
        if (styleChipsRow == null) return;
        styleChipsRow.removeAllViews();
        int cur = IconBadgeEngine.getBadgeStyle(this);
        showZeroRow.setVisibility(cur == IconBadgeEngine.STYLE_NUMBER ? View.VISIBLE : View.GONE);
        dotColorRow.setVisibility(cur == IconBadgeEngine.STYLE_DOT ? View.VISIBLE : View.GONE);
        refreshDotPreview();
        String[] labels = new String[]{"Цифры (1, 5, 99+)", "Точка"};
        for (int i = 0; i < labels.length; i++) {
            final int styleVal = i;
            boolean sel = (cur == styleVal);
            TextView chip = makeCompactButton(labels[i],
                    sel ? COL_CARD_ACTIVE : COL_WELL,
                    sel ? COL_BORDER_ON : COL_BORDER);
            chip.setTextColor(sel ? COL_INK : COL_SUB);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
            if (i == 1) lp.leftMargin = dp(8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    IconBadgeEngine.setBadgeStyle(IconBadgesActivity.this, styleVal);
                    renderStyleChips();
                }
            });
            styleChipsRow.addView(chip);
        }
    }

    private void refreshDotPreview() {
        if (dotPreview == null || !styleExpanded) return;
        if (IconBadgeEngine.getBadgeStyle(this) != IconBadgeEngine.STYLE_DOT) {
            dotPreview.setVisibility(View.GONE);
            return;
        }
        boolean colored = IconBadgeEngine.useIconColor(this);
        Set<String> selected = IconBadgeEngine.getEnabledPackages(this);
        List<AppRowData> examples = new ArrayList<>();
        StringBuilder key = new StringBuilder(colored ? "icon" : "red");
        for (int pass = 0; pass <= 1 && examples.size() < 4; pass++) {
            for (AppRowData app : allApps) {
                if (app.icon == null || app.icon.getConstantState() == null
                        || selected.contains(app.pkg) != (pass == 0)) continue;
                examples.add(app);
                key.append('|').append(app.pkg);
                if (examples.size() == 4) break;
            }
        }
        dotPreview.setVisibility(examples.isEmpty() ? View.GONE : View.VISIBLE);
        if (key.toString().equals(previewKey)) return;
        previewKey = key.toString();
        dotPreview.removeAllViews();
        for (AppRowData app : examples) {
            ImageView image = new ImageView(this) {
                final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                final BadgeDotColors.Tint tint = colored ? BadgeDotColors.request(this, app.pkg) : null;
                @Override protected void onDraw(android.graphics.Canvas canvas) {
                    super.onDraw(canvas);
                    float side = getWidth() - getPaddingLeft() - getPaddingRight();
                    float inset = side * BadgeDotPalette.INSET;
                    paint.setColor(tint == null ? COL_CORAL : tint.color);
                    canvas.drawCircle(getWidth() - getPaddingRight() - inset, getPaddingTop() + inset,
                            side * (colored ? BadgeDotPalette.RADIUS : .11f), paint);
                }
            };
            image.setImageDrawable(app.icon.getConstantState().newDrawable(getResources()).mutate());
            image.setPadding(dp(7), dp(7), dp(7), dp(7));
            image.setContentDescription(app.label);
            dotPreview.addView(image, new LinearLayout.LayoutParams(dp(54), dp(54)));
        }
    }

    private void updateTabStyles() {
        Set<String> enabled = IconBadgeEngine.getEnabledPackages(this);
        if (tabActiveBtn != null) {
            tabActiveBtn.setText("Включены (" + enabled.size() + ")");
            tabActiveBtn.setBackground(roundedBox(!showAllTab ? COL_CARD_ACTIVE : COL_WELL,
                    !showAllTab ? COL_BORDER_ON : COL_BORDER, 11));
            tabActiveBtn.setTextColor(!showAllTab ? COL_INK : COL_SUB);
        }
        if (tabAllBtn != null) {
            tabAllBtn.setBackground(roundedBox(showAllTab ? COL_CARD_ACTIVE : COL_WELL,
                    showAllTab ? COL_BORDER_ON : COL_BORDER, 11));
            tabAllBtn.setTextColor(showAllTab ? COL_INK : COL_SUB);
        }
    }

    private void loadInstalledAppsAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                PackageManager pm = getPackageManager();
                Intent q = new Intent(Intent.ACTION_MAIN);
                q.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> ris = pm.queryIntentActivities(q, 0);
                Set<String> seen = new HashSet<String>();
                Set<String> recSet = new HashSet<String>(IconBadgeEngine.DEFAULT_MESSENGER_PKGS);
                final List<AppRowData> loaded = new ArrayList<AppRowData>();
                if (ris != null) {
                    for (ResolveInfo ri : ris) {
                        if (ri == null || ri.activityInfo == null) continue;
                        String pkg = ri.activityInfo.packageName;
                        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                        CharSequence lblCs = ri.loadLabel(pm);
                        String lbl = lblCs != null ? lblCs.toString().trim() : pkg;
                        Drawable icon = null;
                        try { icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                        loaded.add(new AppRowData(pkg, lbl, icon, recSet.contains(pkg)));
                    }
                }
                Collections.sort(loaded, new Comparator<AppRowData>() {
                    @Override
                    public int compare(AppRowData a, AppRowData b) {
                        if (a.isRecommended != b.isRecommended) return a.isRecommended ? -1 : 1;
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        allApps.clear();
                        allApps.addAll(loaded);
                        refreshDotPreview();
                        renderAppsList();
                    }
                });
            }
        }, "KaiLoadBadgeApps").start();
    }

    private void renderAppsList() {
        if (appsListContainer == null) return;
        appsListContainer.removeAllViews();
        Set<String> enabled = IconBadgeEngine.getEnabledPackages(this);
        Set<String> muted = IconBadgeEngine.getMutedPackages(this);
        updateTabStyles();

        int shown = 0;
        for (int i = 0; i < allApps.size(); i++) {
            final AppRowData app = allApps.get(i);
            boolean isEn = enabled.contains(app.pkg);
            boolean isMuted = muted.contains(app.pkg);

            if (!searchQuery.isEmpty()) {
                if (!app.label.toLowerCase(Locale.ROOT).contains(searchQuery)
                        && !app.pkg.toLowerCase(Locale.ROOT).contains(searchQuery)) {
                    continue;
                }
            } else if (!showAllTab && !isEn) {
                continue;
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(roundedBox(COL_WELL, COL_BORDER, 12));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            if (shown > 0) rLp.topMargin = dp(6);
            row.setLayoutParams(rLp);

            ImageView iv = new ImageView(this);
            if (app.icon != null) iv.setImageDrawable(app.icon);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(34), dp(34));
            ivLp.rightMargin = dp(10);
            iv.setLayoutParams(ivLp);
            row.addView(iv);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
            texts.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    IconBadgeEngine.openAppNotificationSettings(IconBadgesActivity.this, app.pkg);
                }
            });

            TextView tvName = new TextView(this);
            texts.setOnLongClickListener(v -> {
                EditText label = new EditText(this);
                label.setSingleLine(true);
                label.setText(IconBadgeEngine.cloneLabel(this,app.pkg));
                label.setHint(app.label + " 2");
                int cloneUnread = IconBadgeEngine.getLiveCloneCount(app.pkg);
                String state = !KaiNotificationListenerService.isConnected()
                        ? L10n.tr("Нет подключения к уведомлениям.")
                        : cloneUnread > 0 ? L10n.tr("Счётчик клона") + " · " + cloneUnread
                        : L10n.tr("KaiAssist сейчас не видит активных уведомлений клона. Проверьте, есть ли они в шторке до открытия приложения.");
                new android.app.AlertDialog.Builder(this).setTitle(L10n.tr("Клон") + " · " + app.label)
                        .setMessage(state + "\n\n" + L10n.tr("Если на иконке нет цифры, укажите её точную подпись на рабочем столе. Подпись клона должна отличаться от основной. Для автоматического распознавания оставьте поле пустым."))
                        .setView(label).setNegativeButton("Отмена",null)
                        .setPositiveButton("Сохранить",(dialog,which) -> {
                            String name = IconBadgeEngine.normalizeIconLabel(label.getText());
                            if (name.equals(IconBadgeEngine.normalizeIconLabel(app.label))) {
                                Toast.makeText(this,"Подписи оригинала и клона должны отличаться",Toast.LENGTH_LONG).show();
                                return;
                            }
                            IconBadgeEngine.setCloneLabel(this,app.pkg,name);
                        }).show();
                return true;
            });
            tvName.setText(app.label);
            tvName.setTextColor(COL_INK);
            tvName.setTextSize(14f);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            texts.addView(tvName);

            int liveCnt = KaiNotificationListenerService.isConnected() ? IconBadgeEngine.getLiveCount(app.pkg) : 0;
            int cloneCnt = IconBadgeEngine.getLiveCloneCount(app.pkg);
            TextView tvSub = new TextView(this);
            if (isMuted) {
                tvSub.setText("Счётчик скрыт");
                tvSub.setTextColor(COL_AMBER);
            } else if (cloneCnt > 0) {
                tvSub.setText(L10n.tr("Основное") + " · " + liveCnt + "     " + L10n.tr("Клон") + " · " + cloneCnt);
                tvSub.setTextColor(COL_GREEN);
            } else if (liveCnt > 0) {
                tvSub.setText("Непрочитанных сейчас: " + liveCnt);
                tvSub.setTextColor(COL_GREEN);
            } else {
                tvSub.setText(KaiNotificationListenerService.isConnected()
                        ? "Нет активных уведомлений" : "Нет данных об уведомлениях");
                tvSub.setTextColor(COL_MUTED);
            }
            tvSub.setTextSize(11.5f);
            texts.addView(tvSub);
            row.addView(texts);

            if (liveCnt > 0 && isEn) {
                TextView pill = new TextView(this);
                pill.setText(IconBadgeEngine.formatBadgeText(liveCnt, IconBadgeEngine.STYLE_NUMBER));
                pill.setTextColor(Color.WHITE);
                pill.setTextSize(11f);
                pill.setTypeface(Typeface.DEFAULT_BOLD);
                pill.setGravity(Gravity.CENTER);
                pill.setPadding(dp(7), dp(2), dp(7), dp(2));
                pill.setBackground(roundedBox(COL_CORAL, 0, 10));
                LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
                pLp.rightMargin = dp(8);
                pill.setLayoutParams(pLp);
                row.addView(pill);
            }

            Switch sw = new Switch(this);
            sw.setChecked(isEn);
            sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                    IconBadgeEngine.setPackageEnabled(IconBadgesActivity.this, app.pkg, isChecked);
                    updateTabStyles();
                }
            });
            row.addView(sw);

            appsListContainer.addView(row);
            shown++;
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(showAllTab
                    ? "Приложения не найдены"
                    : "Пока нет выбранных приложений — откройте «Все приложения»");
            empty.setTextColor(COL_MUTED);
            empty.setTextSize(13f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(18), dp(12), dp(18));
            appsListContainer.addView(empty);
        }
    }
}
