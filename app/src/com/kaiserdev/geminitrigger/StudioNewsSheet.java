package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.kaiserdev.geminitrigger.EliteUiComponents.*;

final class StudioNewsSheet {
    private static final int WHITE = 0xfff3f6ff, MUTED = 0xffa4b5cf, BLUE = 0xffa5cbff;
    private static final int BASE = 0xff0c1220, PANEL = 0xff141e32, EDGE = 0xff283651;

    /** Keep the full brand hit area, but don't hijack titles on other tabs. */
    static final class Entry {
        private final Activity host;
        private final LinearLayout brand, line;
        private final NewsArtwork mark;
        private final TextView label;
        private final Consumer<StudioNews.Action> navigate;
        private StudioNews issue;
        private Dialog dialog;

        Entry(Activity activity, LinearLayout brand, Consumer<StudioNews.Action> navigate) {
            this.host = activity;
            this.brand = brand;
            this.navigate = navigate;
            float dp = activity.getResources().getDisplayMetrics().density;
            brand.setMinimumHeight(Math.round(48 * dp));
            line = new LinearLayout(host);
            line.setGravity(Gravity.CENTER_VERTICAL);
            mark = new NewsArtwork(host, true);
            int size = Math.round(14 * dp);
            line.addView(mark, new LinearLayout.LayoutParams(size, size));
            label = new TextView(host);
            label.setSingleLine(true);
            label.setHorizontallyScrolling(false);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setTypeface(AppTypography.semiBold(host));
            label.setTextSize(11.5f);
            label.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            label.setPadding(Math.round(dp * 4), 0, 0, 0);
            label.setText(L10n.isEnglish() ? "News  ›" : "Новости  ›");
            line.addView(label);
            brand.addView(line);
            brand.setOnClickListener(v -> {
                if (line.getVisibility() != View.VISIBLE || host.isFinishing() || host.isDestroyed()
                        || (dialog != null && dialog.isShowing())) return;
                if (issue == null) issue = StudioNews.load(host, L10n.isEnglish());
                if (issue == null) {
                    InfoModalsHelper.showWhatsNewDialog(host);
                    return;
                }
                HapticEngine.playClick(host, v);
                dialog = new StudioNewsSheet(host, navigate).show(issue);
                dialog.setOnDismissListener(d -> dialog = null);
                issue.markRead(host);
                updateLabel();
            });
            updateLabel();
        }

        void setHome(boolean home) {
            line.setVisibility(home ? View.VISIBLE : View.GONE);
            brand.setClickable(home);
            brand.setFocusable(home);
            updateLabel();
        }

        void refresh(Executor worker) {
            Context app = host.getApplicationContext();
            boolean en = L10n.isEnglish();
            worker.execute(() -> {
                StudioNews latest = StudioNews.load(app, en);
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    issue = StudioNews.newer(issue, latest);
                    updateLabel();
                });
            });
        }

        private void updateLabel() {
            boolean fresh = issue != null && issue.unread(host);
            mark.setActivated(fresh);
            label.setTextColor(fresh ? 0xffffd499 : BLUE);
            String name = L10n.isEnglish()
                    ? (fresh ? "KAI Studio news, new posts" : "KAI Studio news")
                    : (fresh ? "Новости KAI Studio, есть новые записи" : "Новости KAI Studio");
            brand.setContentDescription(line.getVisibility() == View.VISIBLE ? name : null);
        }

        void dismiss() {
            if (dialog != null) dialog.dismiss();
        }
    }

    private final Activity host;
    private final Consumer<StudioNews.Action> navigate;
    private final Dialog dialog;
    private final boolean en = L10n.isEnglish();
    private final float dp;
    private final DateTimeFormatter date = DateTimeFormatter.ofPattern(
            en ? "MMM d" : "d MMMM", en ? Locale.ENGLISH : Locale.forLanguageTag("ru"));

    private StudioNewsSheet(Activity host, Consumer<StudioNews.Action> navigate) {
        this.host = host;
        this.navigate = navigate;
        dp = host.getResources().getDisplayMetrics().density;
        dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    private int px(float n) { return Math.round(n * dp); }

    private GradientDrawable shape(int color, int edge, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(radius));
        if (edge != 0) bg.setStroke(Math.max(1, px(.65f)), edge);
        return bg;
    }

    private TextView text(String copy, float size, int color, Typeface face) {
        TextView t = new TextView(host);
        t.setText(copy);
        t.setTypeface(face);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private LinearLayout group(boolean vertical) {
        LinearLayout l = new LinearLayout(host);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = px(top);
        parent.addView(child, lp);
    }

    private void button(View view, Runnable onClick) {
        view.setFocusable(true);
        view.setOnClickListener(v -> {
            HapticEngine.playClick(host, v);
            onClick.run();
        });
        attachPressPhysics(view, .976f);
    }

    private Dialog show(StudioNews issue) {
        LinearLayout panel = group(true);
        panel.setBackground(shape(BASE, EDGE, 26));
        panel.setPadding(px(15), px(14), px(15), px(12));
        LinearLayout header = group(false);
        header.setPadding(px(4), 0, 0, 0);
        LinearLayout title = group(true);
        TextView brand = text("KAI STUDIO", 10.5f, BLUE, AppTypography.bold(host));
        brand.setLetterSpacing(.15f);
        title.addView(brand);
        TextView main = text(en ? "News" : "Новости", 25, WHITE, AppTypography.bold(host));
        main.setLetterSpacing(-.035f);
        main.setAccessibilityHeading(true);
        add(title, main, 2);
        header.addView(title, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        FrameLayout close = new FrameLayout(host);
        TextView cross = text("×", 23, WHITE, Typeface.DEFAULT);
        cross.setGravity(Gravity.CENTER);
        cross.setBackground(shape(0xff1a2539, EDGE, 18));
        close.addView(cross, new FrameLayout.LayoutParams(px(34), px(34), Gravity.CENTER));
        close.setContentDescription(en ? "Close" : "Закрыть");
        button(close, dialog::dismiss);
        header.addView(close, new LinearLayout.LayoutParams(px(48), px(48)));
        add(panel, header, 0);

        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout feed = group(true);
        add(feed, lead(issue.stories.get(0)), 0);
        if (issue.stories.size() > 1) {
            TextView more = text(en ? "More from the studio" : "Ещё от студии", 16, WHITE, AppTypography.bold(host));
            more.setPadding(px(4), 0, 0, px(2));
            more.setAccessibilityHeading(true);
            add(feed, more, 19);
            for (int i = 1; i < issue.stories.size(); i++) add(feed, row(issue.stories.get(i)), 9);
        }
        TextView channel = text(en ? "KAI Studio on Telegram  ↗" : "KAI Studio в Telegram  ↗",
                13, BLUE, AppTypography.semiBold(host));
        channel.setMinHeight(px(48));
        channel.setGravity(Gravity.CENTER);
        button(channel, () -> open(StudioNews.Action.telegram));
        add(feed, channel, 6);
        scroll.addView(feed);
        LinearLayout.LayoutParams body = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1);
        body.topMargin = px(15);
        panel.addView(scroll, body);
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.70f);
        window.setGravity(Gravity.CENTER);
        int width = host.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        window.setLayout(Math.min(px(462), width - px(20)), WRAP_CONTENT);
        dialog.show();
        return dialog;
    }

    private View lead(StudioNews.Story story) {
        LinearLayout card = group(true);
        card.setBackground(shape(PANEL, EDGE, 20));
        card.setClipToOutline(true);
        FrameLayout hero = new NewsArtwork(host, false);
        hero.setMinimumHeight(px(126));
        LinearLayout copy = group(true);
        copy.setPadding(px(16), px(18), 0, px(18));
        TextView meta = text(date.format(story.date).toUpperCase(en ? Locale.ENGLISH : Locale.ROOT),
                10.5f, 0xffc7d9ff, AppTypography.bold(host));
        meta.setLetterSpacing(.10f);
        copy.addView(meta);
        TextView headline = text(story.title, 20, WHITE, AppTypography.bold(host));
        headline.setLetterSpacing(-.03f);
        headline.setAccessibilityHeading(true);
        add(copy, headline, 9);
        // Keep the text clear of the planet at all screen widths.
        int max = Math.min(px(462), host.getWindowManager().getCurrentWindowMetrics().getBounds().width() - px(20));
        hero.addView(copy, new FrameLayout.LayoutParams(Math.round((max - px(30)) * .64f),
                WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        add(card, hero, 0);
        add(card, details(story, true), 0);
        return card;
    }

    private View row(StudioNews.Story story) {
        LinearLayout card = group(true);
        card.setBackground(shape(PANEL, EDGE, 17));
        LinearLayout summary = group(false);
        summary.setPadding(px(12), px(13), px(13), px(13));
        boolean badges = story.action == StudioNews.Action.badges;
        boolean gestures = story.action == StudioNews.Action.gestures;
        int accent = badges ? 0xffffb9a2 : gestures ? 0xffbdb8ff : BLUE;
        int icon = badges ? ICON_BELL_BOOST : gestures ? ICON_DOUBLE_PRESS
                : story.action == StudioNews.Action.guide ? ICON_BOOK_GUIDE : ICON_PROMPT_SPARK;
        FrameLayout square = new FrameLayout(host);
        square.setBackground(shape((accent & 0x00ffffff) | 0x1f000000, 0, 12));
        square.addView(new PureGlyphView(host, icon, 21, accent),
                new FrameLayout.LayoutParams(px(21), px(21), Gravity.CENTER));
        summary.addView(square, new LinearLayout.LayoutParams(px(38), px(38)));
        LinearLayout captions = group(true);
        captions.setPadding(px(12), 0, px(7), 0);
        captions.addView(text(date.format(story.date), 11.5f, MUTED, AppTypography.medium(host)));
        add(captions, text(story.title, 14.5f, WHITE, AppTypography.semiBold(host)), 3);
        summary.addView(captions, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView arrow = text("›", 24, MUTED, Typeface.DEFAULT);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setRotation(90);
        summary.addView(arrow);
        add(card, summary, 0);
        View body = details(story, false);
        body.setVisibility(View.GONE);
        add(card, body, 0);
        summary.setStateDescription(en ? "Collapsed" : "Свёрнуто");
        button(summary, () -> {
            boolean expand = body.getVisibility() != View.VISIBLE;
            body.setVisibility(expand ? View.VISIBLE : View.GONE);
            arrow.animate().rotation(expand ? -90 : 90).setDuration(160).start();
            summary.setStateDescription(expand ? (en ? "Expanded" : "Развёрнуто") : (en ? "Collapsed" : "Свёрнуто"));
            if (expand) body.post(() -> body.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, body.getWidth(), body.getHeight()), false));
        });
        return card;
    }

    private View details(StudioNews.Story story, boolean lead) {
        LinearLayout view = group(true);
        view.setPadding(px(16), lead ? px(14) : 0, px(16), px(14));
        TextView message = text(story.body, 14, 0xffd0dbf0, AppTypography.regular(host));
        message.setLineSpacing(px(3), 1f);
        view.addView(message);
        if (story.action != StudioNews.Action.none) {
            TextView link = text(actionTitle(story.action), 13.5f, 0xffc7ddff, AppTypography.semiBold(host));
            link.setGravity(Gravity.CENTER);
            link.setPadding(px(10), px(8), px(10), px(8));
            link.setMinHeight(px(46));
            link.setBackground(shape(0xff20355a, 0xff385582, 14));
            button(link, () -> open(story.action));
            add(view, link, 14);
        }
        return view;
    }

    private String actionTitle(StudioNews.Action action) {
        switch (action) {
            case accessibility: return en ? "Check accessibility  ↗" : "Проверить службу  ↗";
            case gestures: return en ? "Open gestures  →" : "Перейти к жестам  →";
            case badges: return en ? "Customize badges  →" : "Настроить счётчики  →";
            case guide: return en ? "Open the guide  →" : "Открыть гайд  →";
            case telegram: return en ? "Open Telegram  ↗" : "Открыть Telegram  ↗";
            default: return "";
        }
    }

    private void open(StudioNews.Action action) {
        dialog.dismiss();
        navigate.accept(action);
    }
}
