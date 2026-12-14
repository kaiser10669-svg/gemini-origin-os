package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Full offline in-app Handbook & README reader for KaiAssist.
 * Loads bundled assets/docs/GUIDE_RU.md and assets/docs/README.md directly on device,
 * parses sections into clean collapsible Obsidian Glass cards with live search and
 * instant 1-tap shortcuts to app screens.
 */
public final class FullGuideActivity extends Activity {

    static final String EXTRA_TAB = "guide_tab";
    static final int TAB_SETUP = 0;
    static final int TAB_FEATURES = 1;
    static final int TAB_TROUBLESHOOT_README = 2;

    static final String ONLINE_GUIDE_URL = "https://kaistudio.ru/guide/kaiassist/";

    private static final int COL_BG = 0xFF070A12;
    private static final int COL_CARD = 0xFF111726;
    private static final int COL_WELL = 0xFF0C111E;
    private static final int COL_BORDER = 0x22FFFFFF;
    private static final int COL_INK = 0xFFF4F7FF;
    private static final int COL_SUB = 0xFFB0BDD6;
    private static final int COL_MUTED = 0xFF7F8FA9;
    private static final int COL_ACCENT = 0xFF5B95FF;
    private static final int COL_CYAN = 0xFF67E8F9;

    private static final Pattern INLINE_TOKEN = Pattern.compile(
            "(\\*\\*([^*]+)\\*\\*)|(`([^`]+)`)|(\\[([^\\]]+)\\]\\(([^)]+)\\))|(\\*([^*\n]+)\\*)"
    );

    private static final class Section {
        final String title;
        final int category; // 0 = setup, 1 = features, 2 = trouble/readme
        final List<String> lines = new ArrayList<>();
        final String searchBlob;

        Section(String title, int category, List<String> rawLines) {
            this.title = cleanHeading(title);
            this.category = category;
            this.lines.addAll(rawLines);
            StringBuilder sb = new StringBuilder(this.title).append(' ');
            for (String l : rawLines) sb.append(l).append(' ');
            this.searchBlob = sb.toString().toLowerCase(Locale.ROOT);
        }
    }

    private final List<Section> sections = new ArrayList<>();
    private final TextView[] tabs = new TextView[3];
    private int activeTab = TAB_SETUP;
    private String searchQuery = "";

    private LinearLayout rootLayout;
    private LinearLayout sectionsContainer;
    private ScrollView scrollView;
    private EditText etSearch;
    private TextView btnClear;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppTypography.warmUp(this);

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt("tab", TAB_SETUP);
            searchQuery = savedInstanceState.getString("q", "");
        } else if (getIntent() != null) {
            activeTab = getIntent().getIntExtra(EXTRA_TAB, TAB_SETUP);
        }

        Window w = getWindow();
        if (w != null) {
            w.setStatusBarColor(COL_BG);
            w.setNavigationBarColor(COL_BG);
        }

        loadBundledDocs();
        buildUi();
        setContentView(rootLayout);
        L10n.attach(rootLayout);
        applyInsets();
        renderSections();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("tab", activeTab);
        outState.putString("q", searchQuery);
        super.onSaveInstanceState(outState);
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

    private void applyInsets() {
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

    private static String cleanHeading(String raw) {
        if (raw == null) return "";
        String s = raw.replace("`", "").replace("**", "").trim();
        int i = 0;
        int len = s.length();
        while (i < len) {
            int cp = s.codePointAt(i);
            int type = Character.getType(cp);
            boolean skip = Character.isWhitespace(cp)
                    || cp == 0xFE0F
                    || cp == 0x200D
                    || type == Character.OTHER_SYMBOL
                    || cp >= 0x1F000
                    || (cp >= 0x2600 && cp <= 0x27BF);
            if (!skip) break;
            i += Character.charCount(cp);
        }
        return s.substring(i).trim();
    }

    private void loadBundledDocs() {
        sections.clear();
        parseMarkdownAsset("docs/GUIDE_RU.md", false);
        parseMarkdownAsset("docs/README.md", true);
    }

    private void parseMarkdownAsset(String assetPath, boolean isReadme) {
        try (InputStream is = getAssets().open(assetPath);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            int currentPart = isReadme ? TAB_TROUBLESHOOT_README : TAB_SETUP;
            String curTitle = null;
            List<String> curLines = new ArrayList<>();
            boolean skipToc = false;

            String line;
            while ((line = br.readLine()) != null) {
                String trimmed = line.trim();
                // Skip HTML wrapper tags in README header
                if (trimmed.startsWith("<div") || trimmed.startsWith("</div>")
                        || trimmed.startsWith("![") || trimmed.startsWith("[![")) {
                    continue;
                }
                if (trimmed.startsWith("# ")) {
                    flushSection(curTitle, currentPart, curLines);
                    curTitle = null;
                    curLines.clear();
                    skipToc = false;
                    if (!isReadme) {
                        String low = trimmed.toLowerCase(Locale.ROOT);
                        if (low.contains("часть 1")) {
                            currentPart = TAB_SETUP;
                        } else if (low.contains("часть 2")) {
                            currentPart = TAB_FEATURES;
                        } else if (low.contains("часть 3") || low.contains("часть 4")) {
                            currentPart = TAB_TROUBLESHOOT_README;
                            curTitle = trimmed.substring(2).trim();
                        }
                    }
                    continue;
                }
                if (trimmed.startsWith("## ")) {
                    flushSection(curTitle, currentPart, curLines);
                    curLines.clear();
                    String heading = trimmed.substring(3).trim();
                    if (heading.equalsIgnoreCase("Оглавление")) {
                        curTitle = null;
                        skipToc = true;
                        continue;
                    }
                    skipToc = false;
                    if (isReadme) {
                        curTitle = "README · " + cleanHeading(heading);
                    } else {
                        curTitle = heading;
                    }
                    continue;
                }
                if (skipToc || curTitle == null) continue;
                if (trimmed.equals("---")) continue;
                curLines.add(line);
            }
            flushSection(curTitle, currentPart, curLines);
        } catch (Throwable t) {
            android.util.Log.w("FullGuide", "Failed to load asset " + assetPath, t);
        }
    }

    private void flushSection(String title, int category, List<String> lines) {
        if (title == null || title.trim().isEmpty()) return;
        boolean hasText = false;
        for (String l : lines) {
            if (l != null && !l.trim().isEmpty()) {
                hasText = true;
                break;
            }
        }
        if (hasText) {
            sections.add(new Section(title, category, lines));
        }
    }

    private void buildUi() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(COL_BG);

        // Header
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
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f);
        tLp.setMargins(dp(10), 0, dp(8), 0);
        titleCol.setLayoutParams(tLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Полный гайд и README");
        tvTitle.setTextSize(17.5f);
        tvTitle.setTypeface(AppTypography.bold(this));
        tvTitle.setTextColor(COL_INK);
        tvTitle.setSingleLine(true);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Офлайн внутри приложения · v" + AppUpdateManager.getShortCurrentVersion(this));
        tvSub.setTextSize(11.3f);
        tvSub.setTypeface(AppTypography.medium(this));
        tvSub.setTextColor(COL_SUB);
        tvSub.setSingleLine(true);
        titleCol.addView(tvSub);
        header.addView(titleCol);

        TextView btnWeb = new TextView(this);
        btnWeb.setText("Сайт ↗");
        btnWeb.setTextSize(11.5f);
        btnWeb.setTypeface(AppTypography.semiBold(this));
        btnWeb.setTextColor(COL_CYAN);
        btnWeb.setPadding(dp(11), dp(7), dp(11), dp(7));
        btnWeb.setBackground(roundRect(0x1E67E8F9, 0x5567E8F9, 1, 999));
        btnWeb.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            openUrl(ONLINE_GUIDE_URL);
        });
        header.addView(btnWeb);
        rootLayout.addView(header);

        // Search
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(12), dp(2), dp(8), dp(2));
        searchRow.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 14));
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(MATCH_PARENT, dp(40));
        srLp.setMargins(dp(12), dp(2), dp(12), dp(7));
        searchRow.setLayoutParams(srLp);

        etSearch = new EditText(this);
        etSearch.setHint("Поиск по гайду (Shizuku, пуши, клава…)");
        etSearch.setHintTextColor(COL_MUTED);
        etSearch.setTextColor(COL_INK);
        etSearch.setTextSize(13.2f);
        etSearch.setTypeface(AppTypography.regular(this));
        etSearch.setBackground(null);
        etSearch.setSingleLine(true);
        if (!searchQuery.isEmpty()) etSearch.setText(searchQuery);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim() : "";
                btnClear.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                renderSections();
            }
        });
        searchRow.addView(etSearch, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1f));

        btnClear = new TextView(this);
        btnClear.setText("✕");
        btnClear.setTextSize(14f);
        btnClear.setTextColor(COL_SUB);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        btnClear.setOnClickListener(v -> etSearch.setText(""));
        searchRow.addView(btnClear, new LinearLayout.LayoutParams(dp(34), dp(34)));
        rootLayout.addView(searchRow);

        // 3 Clean Filter Tabs
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        trLp.setMargins(dp(12), 0, dp(12), dp(8));
        tabRow.setLayoutParams(trLp);

        String[] tabLabels = {"С нуля (0→100)", "Все функции", "FAQ и README"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(tabLabels[i]);
            t.setTextSize(12f);
            t.setTypeface(AppTypography.semiBold(this));
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(8), dp(6), dp(8));
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setOnClickListener(v -> {
                GeminiPowerService.performHaptic(this);
                activeTab = idx;
                renderSections();
                if (scrollView != null) scrollView.scrollTo(0, 0);
            });
            tabs[i] = t;
            if (i > 0) tabRow.addView(new View(this), new LinearLayout.LayoutParams(dp(6), 1));
            tabRow.addView(t, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        }
        rootLayout.addView(tabRow);

        // Scrollable Chapters Area
        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sectionsContainer = new LinearLayout(this);
        sectionsContainer.setOrientation(LinearLayout.VERTICAL);
        sectionsContainer.setPadding(dp(12), dp(2), dp(12), dp(16));
        scrollView.addView(sectionsContainer);
        rootLayout.addView(scrollView, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f));

        // Compact Pinned Quick-Jump Footer
        View div = new View(this);
        div.setBackgroundColor(COL_BORDER);
        rootLayout.addView(div, new LinearLayout.LayoutParams(MATCH_PARENT, dp(1)));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setBackgroundColor(0xFF0A0F1B);
        footer.setPadding(dp(12), dp(9), dp(12), dp(9));

        footer.addView(createFooterChip("Пуши и права", true, () ->
                startActivity(new Intent(this, PushPermissionsActivity.class))),
                new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        if (!BuildFlavor.IS_LITE) {
            footer.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));
            footer.addView(createFooterChip("Студия стиля", false, () ->
                    startActivity(new Intent(this, PersonalizationActivity.class))),
                    new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        }
        footer.addView(new View(this), new LinearLayout.LayoutParams(dp(7), 1));
        footer.addView(createFooterChip("Скачать .bat ↗", false, () ->
                openUrl(SetupGuideDialog.SCRIPT_DOWNLOAD_URL)),
                new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        rootLayout.addView(footer);
    }

    private TextView createFooterChip(String label, boolean primary, final Runnable onTap) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setTypeface(AppTypography.semiBold(this));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(8), dp(10), dp(8), dp(10));
        tv.setTextColor(primary ? 0xFF080B12 : COL_INK);
        tv.setBackground(roundRect(primary ? 0xFFF4F7FF : COL_CARD, primary ? 0 : COL_BORDER, 1, 12));
        tv.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            onTap.run();
        });
        return tv;
    }

    private void renderSections() {
        for (int i = 0; i < 3; i++) {
            boolean active = (i == activeTab) && searchQuery.isEmpty();
            tabs[i].setTextColor(active ? 0xFF080B12 : COL_SUB);
            tabs[i].setBackground(roundRect(active ? 0xFFF4F7FF : COL_CARD, active ? 0 : COL_BORDER, 1, 12));
        }

        sectionsContainer.removeAllViews();
        String q = searchQuery.toLowerCase(Locale.ROOT);
        int shown = 0;
        for (Section sec : sections) {
            if (!q.isEmpty()) {
                if (!sec.searchBlob.contains(q)) continue;
            } else if (sec.category != activeTab) {
                continue;
            }
            boolean startOpen = !q.isEmpty() || (shown == 0);
            sectionsContainer.addView(buildSectionCard(sec, startOpen));
            shown++;
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("По запросу ничего не найдено");
            empty.setTextSize(13.5f);
            empty.setTextColor(COL_SUB);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(40), dp(20), dp(40));
            sectionsContainer.addView(empty);
        }
        L10n.translateTree(rootLayout);
    }

    private LinearLayout buildSectionCard(Section sec, boolean startExpanded) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(COL_CARD, COL_BORDER, 1, 17));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        cLp.bottomMargin = dp(9);
        card.setLayoutParams(cLp);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dp(15), dp(13), dp(15), dp(13));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(sec.title);
        tvTitle.setTextSize(14.5f);
        tvTitle.setTypeface(AppTypography.semiBold(this));
        tvTitle.setTextColor(COL_INK);
        hdr.addView(tvTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        final TextView tvArrow = new TextView(this);
        tvArrow.setText(startExpanded ? "−" : "+");
        tvArrow.setTextSize(19f);
        tvArrow.setTextColor(COL_ACCENT);
        tvArrow.setPadding(dp(10), 0, dp(2), 0);
        hdr.addView(tvArrow);
        card.addView(hdr);

        final View div = new View(this);
        div.setBackgroundColor(COL_BORDER);
        div.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        card.addView(div, new LinearLayout.LayoutParams(MATCH_PARENT, dp(1)));

        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(15), dp(11), dp(15), dp(13));
        body.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        populateMarkdownBody(body, sec.lines);
        card.addView(body);

        hdr.setOnClickListener(v -> {
            GeminiPowerService.performHaptic(this);
            boolean open = body.getVisibility() != View.VISIBLE;
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            div.setVisibility(open ? View.VISIBLE : View.GONE);
            tvArrow.setText(open ? "−" : "+");
        });
        return card;
    }

    private void populateMarkdownBody(LinearLayout container, List<String> lines) {
        List<String[]> tableRows = new ArrayList<>();
        String[] tableHeaders = null;
        boolean inCode = false;
        StringBuilder codeBuf = new StringBuilder();

        for (int idx = 0; idx < lines.size(); idx++) {
            String raw = lines.get(idx);
            String trimmed = raw != null ? raw.trim() : "";

            if (trimmed.startsWith("```")) {
                if (!inCode) {
                    inCode = true;
                    codeBuf.setLength(0);
                } else {
                    inCode = false;
                    addCodeBlock(container, codeBuf.toString().trim());
                    codeBuf.setLength(0);
                }
                continue;
            }
            if (inCode) {
                if (codeBuf.length() > 0) codeBuf.append('\n');
                codeBuf.append(raw != null ? raw : "");
                continue;
            }

            if (trimmed.startsWith("|")) {
                String[] cells = splitTableRow(trimmed);
                if (isTableSeparator(cells)) continue;
                if (tableHeaders == null) tableHeaders = cells;
                else tableRows.add(cells);
                continue;
            }
            if (tableHeaders != null) {
                addTableCards(container, tableHeaders, tableRows);
                tableHeaders = null;
                tableRows.clear();
            }

            if (trimmed.isEmpty()) continue;

            if (trimmed.startsWith("### ")) {
                TextView h3 = new TextView(this);
                h3.setText(formatInline(trimmed.substring(4).trim()));
                h3.setTextSize(13.8f);
                h3.setTypeface(AppTypography.bold(this));
                h3.setTextColor(COL_CYAN);
                h3.setPadding(0, dp(9), 0, dp(4));
                container.addView(h3);
            } else if (trimmed.startsWith("> ")) {
                TextView quote = new TextView(this);
                quote.setText(formatInline(trimmed.substring(2).trim()));
                quote.setTextSize(12.5f);
                quote.setTypeface(AppTypography.regular(this));
                quote.setTextColor(0xFFD6E6FF);
                quote.setLineSpacing(dp(2), 1f);
                quote.setPadding(dp(11), dp(9), dp(11), dp(9));
                quote.setBackground(roundRect(0x1C5B95FF, 0x445B95FF, 1, 11));
                quote.setMovementMethod(LinkMovementMethod.getInstance());
                LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
                qLp.topMargin = dp(5);
                qLp.bottomMargin = dp(6);
                container.addView(quote, qLp);
            } else if (trimmed.startsWith("- ") || trimmed.matches("^\\d+\\.\\s+.*")) {
                boolean indented = raw.startsWith("  ");
                String prefix = trimmed.startsWith("- ") ? "•  " : "";
                String content = trimmed.startsWith("- ") ? trimmed.substring(2).trim() : trimmed;
                TextView li = new TextView(this);
                li.setText(formatInline(prefix + content));
                li.setTextSize(12.8f);
                li.setTypeface(AppTypography.regular(this));
                li.setTextColor(COL_SUB);
                li.setLineSpacing(dp(2.5f), 1f);
                li.setPadding(dp(indented ? 16 : 4), dp(3), 0, dp(3));
                li.setMovementMethod(LinkMovementMethod.getInstance());
                container.addView(li);
            } else {
                TextView p = new TextView(this);
                p.setText(formatInline(trimmed));
                p.setTextSize(13f);
                p.setTypeface(AppTypography.regular(this));
                p.setTextColor(COL_SUB);
                p.setLineSpacing(dp(2.5f), 1f);
                p.setPadding(0, dp(3), 0, dp(5));
                p.setMovementMethod(LinkMovementMethod.getInstance());
                container.addView(p);
            }
        }
        if (inCode && codeBuf.length() > 0) {
            addCodeBlock(container, codeBuf.toString().trim());
        }
        if (tableHeaders != null) {
            addTableCards(container, tableHeaders, tableRows);
        }
    }

    private void addCodeBlock(LinearLayout container, String code) {
        if (code == null || code.isEmpty()) return;
        TextView tv = new TextView(this);
        tv.setText(code);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(0xFFDCEAFF);
        tv.setLineSpacing(dp(2), 1f);
        tv.setPadding(dp(11), dp(9), dp(11), dp(9));
        tv.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 11));
        tv.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(5);
        lp.bottomMargin = dp(6);
        container.addView(tv, lp);
    }

    private void addTableCards(LinearLayout container, String[] headers, List<String[]> rows) {
        for (String[] row : rows) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(11), dp(9), dp(11), dp(9));
            box.setBackground(roundRect(COL_WELL, COL_BORDER, 1, 12));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            bLp.topMargin = dp(5);
            bLp.bottomMargin = dp(4);
            box.setLayoutParams(bLp);

            for (int c = 0; c < row.length; c++) {
                String cell = row[c].trim();
                if (cell.isEmpty()) continue;
                TextView tv = new TextView(this);
                if (c == 0) {
                    tv.setText(formatInline(cell));
                    tv.setTextSize(13f);
                    tv.setTypeface(AppTypography.semiBold(this));
                    tv.setTextColor(COL_INK);
                } else {
                    String hdr = (c < headers.length && !headers[c].trim().isEmpty())
                            ? ("**" + headers[c].trim() + ":** ") : "";
                    tv.setText(formatInline(hdr + cell));
                    tv.setTextSize(12.2f);
                    tv.setTypeface(AppTypography.regular(this));
                    tv.setTextColor(COL_SUB);
                    tv.setPadding(0, dp(4), 0, 0);
                }
                tv.setLineSpacing(dp(2), 1f);
                tv.setMovementMethod(LinkMovementMethod.getInstance());
                box.addView(tv);
            }
            container.addView(box);
        }
    }

    private static String[] splitTableRow(String line) {
        String s = line.trim();
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        return s.split("\\|");
    }

    private static boolean isTableSeparator(String[] cells) {
        if (cells.length == 0) return false;
        for (String c : cells) {
            if (!c.trim().matches("^:?-{2,}:?$")) return false;
        }
        return true;
    }

    private CharSequence formatInline(String input) {
        String text = L10n.isEnglish() ? L10n.tr(input) : input;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        Matcher m = INLINE_TOKEN.matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) {
                sb.append(text.substring(last, m.start()));
            }
            int start = sb.length();
            if (m.group(1) != null) {
                sb.append(m.group(2));
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(COL_INK), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {
                sb.append(" ").append(m.group(4)).append(" ");
                sb.setSpan(new TypefaceSpan("monospace"), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new BackgroundColorSpan(0x22FFFFFF), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(0xFFDCEAFF), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(5) != null) {
                String label = m.group(6);
                String url = m.group(7);
                sb.append(label);
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    sb.setSpan(new URLSpan(url), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new ForegroundColorSpan(COL_CYAN), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    sb.setSpan(new ForegroundColorSpan(COL_CYAN), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            } else if (m.group(8) != null) {
                sb.append(m.group(9));
                sb.setSpan(new StyleSpan(Typeface.ITALIC), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        if (last < text.length()) {
            sb.append(text.substring(last));
        }
        return sb;
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            android.util.Log.w("FullGuide", "Failed to open URL " + url, t);
        }
    }
}
