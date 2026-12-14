package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Optional author thank-you, strictly independent of licensing and device identifiers. */
final class AuthorSupport {
    private AuthorSupport() {}

    private static void openVerifiedUrl(Activity activity, String url) {
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        Intent selector = new Intent(Intent.ACTION_MAIN);
        selector.addCategory(Intent.CATEGORY_APP_BROWSER);
        browser.setSelector(selector);
        try {
            activity.startActivity(browser);
        } catch (ActivityNotFoundException | SecurityException e) {
            L10n.makeToast(activity, R.string.author_support_browser_missing, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Subtle circular glass heart icon for the top header bar next to the status pill.
     * Always visible enough that grateful users notice it, yet text-free and understated
     * so it takes zero vertical space and never feels pushy.
     */
    static View createHeaderHeartButton(final Activity activity, float dp, boolean modern) {
        final String url = AuthorSupportLink.verifiedFormat(activity.getString(R.string.author_support_url));
        if (url.isEmpty()) return null;

        if (!modern) {
            EliteUiComponents.MonochromeIconWell btn = new EliteUiComponents.MonochromeIconWell(
                    activity, EliteUiComponents.ICON_HEART, 32, false);
            btn.setContentDescription(activity.getString(R.string.author_support_title));
            btn.setClickable(true);
            btn.setFocusable(true);
            EliteUiComponents.attachPressPhysics(btn, 0.90f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(dp, 32), px(dp, 32));
            lp.setMargins(0, 0, px(dp, 6), 0);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> {
                HapticEngine.playClick(activity, v);
                showDialog(activity);
            });
            return btn;
        }

        LinearLayout circle = new LinearLayout(activity);
        circle.setOrientation(LinearLayout.HORIZONTAL);
        circle.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(px(dp, 999));
        bg.setColor(0x730E1528);
        bg.setStroke(Math.max(1, (int) (0.65f * dp + 0.5f)), 0x30C9E0FF);
        circle.setBackground(bg);
        circle.setContentDescription(activity.getString(R.string.author_support_title));
        circle.setClickable(true);
        circle.setFocusable(true);
        EliteUiComponents.attachPressPhysics(circle, 0.92f);

        View glyph = new EliteUiComponents.PureGlyphView(
                activity, EliteUiComponents.ICON_HEART, 16, 0xCCEAB6C6);
        circle.addView(glyph, new LinearLayout.LayoutParams(px(dp, 16), px(dp, 16)));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(dp, 36), px(dp, 36));
        lp.setMarginEnd(px(dp, 8));
        circle.setLayoutParams(lp);
        circle.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            showDialog(activity);
        });
        return circle;
    }

    /** Calm smoked-glass modal explaining that the app is 100% free with optional thank-you link. */
    static void showDialog(final Activity activity) {
        final String url = AuthorSupportLink.verifiedFormat(activity.getString(R.string.author_support_url));
        if (url.isEmpty() || activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.76f);
        }

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(px(dp, 16), px(dp, 16), px(dp, 16), px(dp, 16));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(dp, 20), px(dp, 18), px(dp, 20), px(dp, 16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x368AB4F8, 0x1EFFFFFF, 0x16FFFFFF
        ));

        TextView title = new TextView(activity);
        title.setText(R.string.author_support_modal_title);
        AppTypography.applyModalTitle(title);
        card.addView(title);

        TextView body = new TextView(activity);
        AppTypography.applyBody(body);
        body.setTextColor(EliteUiComponents.COL_INK);
        body.setLineSpacing(px(dp, 2), 1f);
        body.setText(R.string.author_support_body);
        body.setPadding(0, px(dp, 10), 0, 0);
        card.addView(body);

        TextView terms = new TextView(activity);
        AppTypography.applyBody(terms);
        terms.setLineSpacing(px(dp, 2), 1f);
        terms.setText(R.string.author_support_terms);
        terms.setPadding(0, px(dp, 8), 0, px(dp, 16));
        card.addView(terms);

        TextView open = new TextView(activity);
        AppTypography.applyButtonLabel(open, 13f);
        open.setText(R.string.author_support_open);
        open.setGravity(Gravity.CENTER);
        open.setTextColor(EliteUiComponents.COL_CTA_INK);
        open.setPadding(px(dp, 16), px(dp, 12), px(dp, 16), px(dp, 12));
        open.setMinHeight(px(dp, 46));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(EliteUiComponents.COL_CTA_BG);
        bg.setCornerRadius(px(dp, 28));
        open.setBackground(bg);
        open.setClickable(true);
        EliteUiComponents.attachPressPhysics(open, 0.97f);
        open.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            dialog.dismiss();
            openVerifiedUrl(activity, url);
        });
        card.addView(open, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView tg = new TextView(activity);
        AppTypography.applyButtonLabel(tg, 12.8f);
        tg.setText(R.string.author_support_telegram);
        tg.setGravity(Gravity.CENTER);
        tg.setTextColor(EliteUiComponents.COL_PLATINUM);
        tg.setPadding(px(dp, 16), px(dp, 11), px(dp, 16), px(dp, 11));
        tg.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 28f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x24FFFFFF, 0x1AFFFFFF, 0x14FFFFFF
        ));
        tg.setClickable(true);
        EliteUiComponents.attachPressPhysics(tg, 0.97f);
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tgLp.topMargin = px(dp, 8);
        tg.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            dialog.dismiss();
            InfoModalsHelper.openTelegramChannel(activity);
        });
        card.addView(tg, tgLp);

        TextView methods = new TextView(activity);
        AppTypography.applyCaption(methods);
        methods.setText(R.string.author_support_methods);
        methods.setGravity(Gravity.CENTER);
        methods.setPadding(0, px(dp, 10), 0, px(dp, 4));
        card.addView(methods);

        TextView close = new TextView(activity);
        close.setText("Закрыть");
        close.setTextSize(12.5f);
        close.setTypeface(AppTypography.medium(activity));
        close.setTextColor(EliteUiComponents.COL_SECONDARY);
        close.setGravity(Gravity.CENTER);
        close.setPadding(px(dp, 12), px(dp, 8), px(dp, 12), px(dp, 4));
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        card.addView(close);

        ScrollView sv = new ScrollView(activity);
        sv.setVerticalScrollBarEnabled(false);
        outer.addView(card);
        sv.addView(outer);
        dialog.setContentView(sv);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        L10n.show(dialog);
    }

    static View createCard(Activity activity, float dp, boolean modern) {
        final String url = AuthorSupportLink.verifiedFormat(activity.getString(R.string.author_support_url));
        if (url.isEmpty()) return null;

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(dp, 16), px(dp, 14), px(dp, 16), px(dp, 16));

        TextView body = new TextView(activity);
        AppTypography.applyBody(body);
        body.setTextColor(EliteUiComponents.COL_INK);
        body.setText(R.string.author_support_body);
        content.addView(body);

        TextView terms = new TextView(activity);
        AppTypography.applyBody(terms);
        terms.setText(R.string.author_support_terms);
        terms.setPadding(0, px(dp, 10), 0, px(dp, 14));
        content.addView(terms);

        TextView open = new TextView(activity);
        AppTypography.applyButtonLabel(open, 13f);
        open.setText(R.string.author_support_open);
        open.setGravity(Gravity.CENTER);
        open.setTextColor(EliteUiComponents.COL_CTA_INK);
        open.setPadding(px(dp, 16), px(dp, 12), px(dp, 16), px(dp, 12));
        open.setMinHeight(px(dp, 48));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(EliteUiComponents.COL_CTA_BG);
        bg.setCornerRadius(px(dp, 28));
        open.setBackground(bg);
        open.setFocusable(true);
        open.setClickable(true);
        EliteUiComponents.attachPressPhysics(open, 0.97f);
        open.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            openVerifiedUrl(activity, url);
        });
        content.addView(open, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView methods = new TextView(activity);
        AppTypography.applyCaption(methods);
        methods.setText(R.string.author_support_methods);
        methods.setGravity(Gravity.CENTER);
        methods.setPadding(0, px(dp, 10), 0, 0);
        content.addView(methods);

        if (modern) {
            return ModernShellRenderer.createChromaticCollapsibleSheet(activity, dp,
                    EliteUiComponents.ICON_HEART, EliteUiComponents.PAL_ROSE,
                    activity.getString(R.string.author_support_title),
                    activity.getString(R.string.author_support_summary), false, content);
        }

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        EliteUiComponents.MachinedGlassDrawable.attachSpatial(card, dp, EliteUiComponents.COL_CARD_RADIUS_DP, false);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(0, 0, 0, px(dp, 10));
        card.setLayoutParams(cardLp);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(px(dp, 16), px(dp, 13), px(dp, 16), px(dp, 13));
        header.addView(new EliteUiComponents.MonochromeIconWell(activity, EliteUiComponents.ICON_HEART, 34, false));
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        labelsLp.setMargins(px(dp, 14), 0, px(dp, 8), 0);
        header.addView(labels, labelsLp);
        TextView title = new TextView(activity);
        AppTypography.applyRowTitle(title);
        title.setText(R.string.author_support_title);
        labels.addView(title);
        TextView summary = new TextView(activity);
        AppTypography.applyBody(summary);
        summary.setText(R.string.author_support_summary);
        labels.addView(summary);
        TextView arrow = new TextView(activity);
        AppTypography.applyRowTitle(arrow);
        arrow.setText("+");
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(arrow);

        content.setVisibility(View.GONE);
        header.setFocusable(true);
        header.setClickable(true);
        header.setStateDescription("Свёрнуто");
        header.setOnClickListener(v -> {
            HapticEngine.playDockTick(activity, v);
            boolean expanded = content.getVisibility() != View.VISIBLE;
            content.setVisibility(expanded ? View.VISIBLE : View.GONE);
            arrow.setText(expanded ? "−" : "+");
            header.setStateDescription(expanded ? "Развёрнуто" : "Свёрнуто");
        });
        card.addView(header);
        card.addView(content);
        return card;
    }

    private static int px(float dp, int value) {
        return Math.round(dp * value);
    }
}
