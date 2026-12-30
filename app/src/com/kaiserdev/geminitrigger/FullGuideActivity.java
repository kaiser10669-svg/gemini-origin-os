package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.text.method.LinkMovementMethod;
import android.text.style.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

import static android.view.ViewGroup.LayoutParams.*;
import static com.kaiserdev.geminitrigger.EliteUiComponents.*;
import static com.kaiserdev.geminitrigger.GuideIndex.*;

/** Offline handbook. Only the open article is inflated in full. */
public final class FullGuideActivity extends Activity {
    static final String EXTRA_TAB = "guide_tab";
    static final String EXTRA_ARTICLE = "guide_article";
    static final String ONLINE_GUIDE_URL = "https://kaistudio.ru/guide/kaiassist/";
    static final int REQUEST_GUIDE = 4093;
    private static final int BG = 0xff080c16, CARD = 0xff111928, LINE = 0xff253147;
    private static final int WHITE = 0xfff4f7ff, BODY = 0xffcad5e9, MUTED = 0xff9aaac3;
    private static final int GOLD = 0xffffd596, BLUE = 0xff9bc3ff;
    private static final Pattern TOKENS = Pattern.compile("\\*\\*([^*]+)\\*\\*|\\[([^]]+)\\]\\((https://[^)]+)\\)");
    private final String[] labels = {"Старт", "Функции", "Помощь"};
    private final List<Article> articles = new ArrayList<>();
    private final Map<String, Article> byId = new LinkedHashMap<>();
    private LinearLayout root, content, nav, searchBox;
    private ScrollView scroll;
    private EditText search;
    private TextView clear, title;
    private final TextView[] tabs = new TextView[3];
    private int tab, listPosition;
    private Article opened;
    private String[] words = {};
    private String query = "";
    private boolean en;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        L10n.init(this);
        AppTypography.warmUp(this);
        en = L10n.isEnglish();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        try (InputStreamReader reader = new InputStreamReader(getAssets().open("docs/GUIDE_RU.md"), StandardCharsets.UTF_8)) {
            articles.addAll(GuideIndex.read(reader));
            for (Article a : articles) byId.put(a.id, a);
        } catch (java.io.IOException e) {
            android.util.Log.w("Guide", "Cannot read handbook", e);
        }
        tab = getIntent().getIntExtra(EXTRA_TAB, START);
        opened = byId.get(getIntent().getStringExtra(EXTRA_ARTICLE));
        if (opened != null) tab = opened.tab;
        if (state != null) {
            tab = state.getInt("tab");
            query = state.getString("query", "");
            listPosition = state.getInt("list");
            opened = byId.get(state.getString("article", ""));
        }
        if (tab < 0 || tab >= labels.length) tab = START;
        words = terms(query);
        buildUi();
        render();
        if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("scroll")));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("tab", tab);
        out.putString("query", query);
        out.putInt("list", listPosition);
        out.putInt("scroll", scroll.getScrollY());
        if (opened != null) out.putString("article", opened.id);
        super.onSaveInstanceState(out);
    }

    private int dp(float d) { return Math.round(d * getResources().getDisplayMetrics().density); }
    private LinearLayout box(boolean row) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (row) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private LinearLayout.LayoutParams fill() { return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1); }
    private LinearLayout.LayoutParams margins(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        p.setMargins(0, dp(top), 0, dp(bottom));
        return p;
    }
    private GradientDrawable panel(int color, int border, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(Math.max(1, dp(.6f)), border);
        return d;
    }
    private TextView label(CharSequence text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(bold ? AppTypography.semiBold(this) : AppTypography.regular(this));
        t.setLineSpacing(dp(2), 1f);
        t.setIncludeFontPadding(false);
        return t;
    }
    private void tap(View v, Runnable action) {
        v.setMinimumHeight(dp(48));
        v.setOnClickListener(clicked -> {
            HapticEngine.playClick(this, clicked);
            action.run();
        });
        android.util.TypedValue attr = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, attr, true)) {
            v.setForeground(getDrawable(attr.resourceId));
            v.setClipToOutline(true);
        }
    }
    private TextView button(String text, int color, Runnable action) {
        TextView b = label(L10n.tr(text), 14, color, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(9), dp(10), dp(9), dp(10));
        tap(b, action);
        return b;
    }
    private void buildUi() {
        root = box(false);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        LinearLayout header = box(true);
        header.setPadding(dp(4), dp(5), dp(10), dp(5));
        TextView back = button("‹", WHITE, this::onBackPressed);
        back.setTextSize(30);
        back.setContentDescription(L10n.tr("Назад"));
        back.setPadding(0, 0, 0, 0);
        header.addView(back, dp(48), dp(48));
        title = label("", 19, WHITE, true);
        header.addView(title, fill());
        header.addView(button("Сайт ↗", BLUE, () -> openUrl(ONLINE_GUIDE_URL)));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout filters = box(false);
        filters.setPadding(dp(16), 0, dp(16), 0);
        searchBox = box(true);
        searchBox.setBackground(panel(CARD, LINE, 16));
        searchBox.setPadding(dp(14), 0, 0, 0);
        searchBox.addView(new PureGlyphView(this, ICON_SEARCH_LENS, 19, MUTED));
        search = new EditText(this);
        search.setBackground(null);
        search.setTextColor(WHITE);
        search.setTypeface(AppTypography.regular(this));
        search.setHintTextColor(MUTED);
        search.setTextSize(15);
        search.setHint(en ? "Search the guide" : "Поиск по гайду");
        search.setSingleLine(true);
        search.setPadding(dp(10), dp(10), dp(6), dp(10));
        search.setMinHeight(dp(48));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setText(query);
        search.setSelection(query.length());
        search.setOnEditorActionListener((v, action, event) -> { hideKeyboard(); return true; });
        searchBox.addView(search, fill());
        clear = button("×", BODY, () -> search.setText(""));
        clear.setTextSize(20);
        clear.setContentDescription(en ? "Clear search" : "Очистить поиск");
        searchBox.addView(clear, dp(48), dp(48));
        filters.addView(searchBox, margins(0, 6));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                query = s.toString();
                words = terms(query);
                render();
            }
        });
        nav = box(true);
        String[] english = {"Start", "Features", "Help"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            TextView t = button(en ? english[i] : labels[i], MUTED, () -> changeTab(index));
            t.setPadding(dp(2), dp(8), dp(2), dp(8));
            tabs[i] = t;
            nav.addView(t, fill());
        }
        filters.addView(nav, margins(0, 8));
        root.addView(filters);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = box(false);
        content.setPadding(dp(16), 0, dp(16), dp(32));
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        setContentView(root);
        root.requestApplyInsets();
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }
    private void changeTab(int index) {
        hideKeyboard();
        tab = index;
        opened = null;
        if (query.isEmpty()) render(); else search.setText("");
    }
    @Override public void onBackPressed() {
        if (opened != null) {
            opened = null;
            render();
            scroll.post(() -> scroll.scrollTo(0, listPosition));
        } else if (!query.isEmpty()) {
            hideKeyboard();
            search.setText("");
        } else finish();
    }
    private void read(Article a) {
        hideKeyboard();
        listPosition = scroll.getScrollY();
        opened = a;
        render();
    }
    private void render() {
        boolean filtering = words.length > 0;
        title.setText(opened == null ? (en ? "KaiAssist Guide" : "Гайд KaiAssist")
                : (en ? "KaiAssist Guide" : labels[opened.tab]));
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        searchBox.setVisibility(opened == null ? View.VISIBLE : View.GONE);
        nav.setVisibility(opened == null && !filtering ? View.VISIBLE : View.GONE);
        content.removeAllViews();
        scroll.scrollTo(0, 0);
        if (opened != null) {
            article(opened);
            return;
        }
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(i == tab);
            tabs[i].setTextColor(i == tab ? WHITE : MUTED);
            tabs[i].setBackground(i == tab ? panel(0xff203450, 0xff385377, 16) : null);
        }
        if (en && !filtering && byId.containsKey("english")) {
            topic(byId.get("english"), -1);
        }
        if (tab == START && !filtering && byId.containsKey("first")) hero();
        TextView heading = label("", 12, MUTED, true);
        heading.setLetterSpacing(.08f);
        content.addView(heading, margins(12, 12));
        int count = 0;
        for (Article a : articles) {
            if (!filtering && (a.tab != tab || (tab == START && a.id.equals("first"))
                    || (en && a.id.equals("english")))) continue;
            int match = filtering ? a.match(words) : -1;
            if (filtering && match < 0) continue;
            topic(a, match);
            count++;
        }
        String[] sub = en ? new String[]{"SETUP", "EXPLORE", "COMMON QUESTIONS"}
                : new String[]{"НАСТРОЙКА", "ВОЗМОЖНОСТИ", "ЧАСТЫЕ ВОПРОСЫ"};
        heading.setText(filtering ? (en ? "RESULTS  ·  " : "НАЙДЕНО  ·  ") + count : sub[tab]);
        if (count == 0) {
            content.addView(label(en ? "Try a shorter query" : "Попробуйте «Jovi», «счётчики» или «Shizuku»", 16, BODY, false));
            content.addView(button(en ? "Open help" : "Открыть помощь", BLUE, () -> changeTab(HELP)));
        }
    }
    private void hero() {
        LinearLayout banner = box(true);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff223a60, 0xff172844, 0xff111a30});
        gradient.setCornerRadius(dp(22));
        gradient.setStroke(dp(.7f), 0xff395377);
        banner.setBackground(gradient);
        banner.setPadding(dp(18), dp(18), dp(12), dp(18));
        LinearLayout copy = box(false);
        TextView tag = label((en ? "OFFLINE" : "ОФЛАЙН") + "   /   " + AppUpdateManager.getShortCurrentVersion(this), 11, GOLD, true);
        tag.setLetterSpacing(.12f);
        copy.addView(tag);
        copy.addView(label(en ? "First launch" : "Первый запуск", 22, WHITE, true), margins(8, 4));
        copy.addView(label(en ? "Gemini in four steps" : "Gemini за четыре шага", 14, BODY, false));
        copy.addView(label(en ? "Start   →" : "Начать   →", 15, GOLD, true), margins(14, 0));
        banner.addView(copy, fill());
        ImageView emblem = new ImageView(this);
        emblem.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        emblem.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int size = dp(getResources().getConfiguration().screenWidthDp < 360 ? 68 : 88);
        banner.addView(emblem, size, size);
        tap(banner, () -> read(byId.get("first")));
        content.addView(banner, margins(2, 8));
    }

    private int icon(String id) {
        switch (id) {
            case "voice": case "wake": case "jovi": return ICON_VOICE_WAVE;
            case "permissions": case "privacy": return ICON_LOCK_SHIELD;
            case "shizuku": case "connection": return ICON_TERMINAL_BOLT;
            case "windows": case "scripts": return ICON_DOWNLOAD_UPDATE;
            case "push": case "late": return ICON_BELL_BOOST;
            case "badges": case "missing-badges": return ICON_TILE;
            case "updates": case "ota": return ICON_OTA_LIVE;
            case "access": case "manual": return ICON_SLIDERS;
            case "style": return ICON_PALETTE_GLASS;
            case "power": return ICON_POWER;
            case "screen": return ICON_SEARCH_LENS;
            case "gestures": case "home-gestures": return ICON_TAB_GESTURES;
            case "tools": return ICON_GEAR;
            case "photo": return ICON_CAMERA_APERTURE;
            case "versions": return ICON_LAYERS;
            default: return ICON_BOOK_GUIDE;
        }
    }

    private void topic(Article a, int match) {
        LinearLayout row = box(true);
        row.setBackground(panel(CARD, LINE, 17));
        row.setPadding(dp(14), dp(15), dp(14), dp(15));
        row.addView(new PureGlyphView(this, icon(a.id), 22, a.tab == HELP ? GOLD : BLUE));
        LinearLayout text = box(false);
        text.setPadding(dp(13), 0, dp(10), 0);
        text.addView(label(highlight(a.title), 15, WHITE, true));
        if (match >= 0) {
            TextView preview = label(highlight(a.snippet(match, words)), 13, BODY, false);
            preview.setMaxLines(3);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(preview, margins(6, 0));
        }
        row.addView(text, fill());
        row.addView(label("›", 21, MUTED, false));
        tap(row, () -> read(a));
        content.addView(row, margins(0, 7));
    }

    private CharSequence highlight(CharSequence input) {
        if (words.length == 0) return input;
        SpannableStringBuilder s = new SpannableStringBuilder(input);
        String folded = fold(input.toString());
        for (String word : words) {
            for (int i = folded.indexOf(word); i >= 0; i = folded.indexOf(word, i + word.length())) {
                if (i + word.length() <= s.length()) {
                    s.setSpan(new BackgroundColorSpan(0xff563e20), i, i + word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return s;
    }

    private void article(Article a) {
        TextView h = label(highlight(a.title), 25, WHITE, true);
        h.setAccessibilityHeading(true);
        content.addView(h, margins(8, 14));
        addActions(a.id);
        int target = words.length > 0 ? a.match(words) : -1;
        View selected = null;
        for (int i = 0; i < a.lines.size(); i++) {
            String line = a.lines.get(i);
            boolean section = line.startsWith("### "), note = line.startsWith("> ");
            boolean bullet = line.startsWith("- "), numbered = line.matches("^\\d+\\. .*");
            LinearLayout row = box(true);
            row.setGravity(Gravity.TOP);
            if (numbered || bullet) {
                String prefix = numbered ? line.substring(0, line.indexOf('.')) : "•";
                TextView n = label(prefix, numbered ? 14 : 18, numbered ? GOLD : BLUE, true);
                n.setGravity(Gravity.CENTER);
                if (numbered) n.setBackground(panel(0xff2e2830, 0xff514031, 12));
                row.addView(n, dp(26), dp(26));
                line = line.substring(line.indexOf(' ') + 1);
            } else if (section || note) {
                line = line.substring(section ? 4 : 2);
            }
            TextView body = label(highlight(inline(line)), section ? 18 : 15.5f, section ? WHITE : BODY, section);
            body.setLineSpacing(dp(4), 1f);
            body.setPadding(numbered || bullet ? dp(10) : 0, dp(2), 0, dp(2));
            if (section) body.setAccessibilityHeading(true);
            if (line.contains("](https://")) body.setMovementMethod(LinkMovementMethod.getInstance());
            if (note) {
                row.setBackground(panel(0xff13243a, 0xff283f60, 16));
                row.setPadding(dp(13), dp(10), dp(13), dp(10));
            }
            row.addView(body, fill());
            content.addView(row, margins(section ? 12 : 0, 13));
            if (i == target) selected = row;
        }
        if (selected != null && target > 0) {
            final View focus = selected;
            scroll.post(() -> {
                if (opened == a) scroll.scrollTo(0, Math.max(0, focus.getTop() - dp(32)));
            });
        }
    }

    private void action(String name, Runnable callback) {
        TextView b = button(name, BLUE, callback);
        b.setBackground(panel(0xff192e4a, 0xff304e75, 15));
        content.addView(b, margins(0, 15));
    }
    private void addActions(String id) {
        switch (id) {
            case "first": case "manual": case "shizuku": case "access": case "connection":
                if (getCallingActivity() != null) {
                    action("Мастер настройки", () -> { setResult(RESULT_OK); finish(); });
                }
                break;
            case "voice": case "wake": case "jovi":
                action("Голосовой запуск", () -> startActivity(new Intent(this, WakeWordActivity.class)));
                if (!id.equals("jovi")) break;
                // The lock-screen troubleshooting article also offers the exact system permission.
            case "permissions":
                action("Плавающие окна", () -> OverlayPermission.openSettings(this));
                break;
            case "badges": case "missing-badges":
                action("Счётчики на иконках", () -> startActivity(new Intent(this, IconBadgesActivity.class)));
                break;
            case "push": case "late":
                action("Пуши и права", () -> startActivity(new Intent(this, PushPermissionsActivity.class)));
                break;
            case "multiaudio":
                action("Открыть «Мультизвук»", () -> startActivity(new Intent(this, MultiAudioActivity.class)));
                break;
            case "style":
                if (!BuildFlavor.IS_LITE) action("Студия стиля", () -> startActivity(new Intent(this, PersonalizationActivity.class)));
                break;
            case "tools":
                action("Проверить и исправить", () -> GeminiDoctorDialog.show(this, null));
                break;
            case "scripts": case "windows":
                action("Инструкция на GitHub ↗", () -> openUrl(SetupGuideDialog.GUIDE_GITHUB_URL));
                break;
        }
    }
    private CharSequence inline(String line) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        Matcher matcher = TOKENS.matcher(line);
        int last = 0;
        while (matcher.find()) {
            s.append(line, last, matcher.start());
            int start = s.length();
            boolean link = matcher.group(3) != null;
            s.append(matcher.group(link ? 2 : 1));
            if (link) {
                final String url = matcher.group(3);
                s.setSpan(new URLSpan(url) {
                    @Override public void onClick(View view) { openUrl(url); }
                }, start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                s.setSpan(new StyleSpan(Typeface.BOLD), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            s.setSpan(new ForegroundColorSpan(link ? BLUE : WHITE), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = matcher.end();
        }
        return s.append(line, last, line.length());
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException missingBrowser) {
            Toast.makeText(this, en ? "No browser found" : "Установите браузер для открытия ссылки", Toast.LENGTH_SHORT).show();
        }
    }
}
