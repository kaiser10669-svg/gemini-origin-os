package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Optional author thank-you, strictly independent of licensing and device identifiers. */
final class AuthorSupport {
    private AuthorSupport() {}

    private static Resources strings(Activity activity) {
        Configuration config = new Configuration();
        config.setLocale(L10n.isEnglish() ? java.util.Locale.ENGLISH : java.util.Locale.forLanguageTag("ru"));
        return activity.createConfigurationContext(config).getResources();
    }

    private static void openVerifiedUrl(Activity activity, String url) {
        Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        Intent selector = new Intent(Intent.ACTION_MAIN);
        selector.addCategory(Intent.CATEGORY_APP_BROWSER);
        browser.setSelector(selector);
        try {
            activity.startActivity(browser);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, strings(activity).getString(R.string.author_support_browser_missing), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Subtle circular glass heart icon for the top header bar next to the status pill.
     * Always visible enough that grateful users notice it, yet text-free and understated
     * so it takes zero vertical space and never feels pushy.
     */
    static View createHeaderHeartButton(final Activity activity, float dp, boolean modern) {
        if (!available(activity)) return null;

        if (!modern) {
            EliteUiComponents.MonochromeIconWell btn = new EliteUiComponents.MonochromeIconWell(
                    activity, EliteUiComponents.ICON_HEART, 32, false);
            btn.setContentDescription(strings(activity).getString(R.string.author_support_title));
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
        circle.setContentDescription(strings(activity).getString(R.string.author_support_title));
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

    private static String cloudUrl(Activity activity) {
        return AuthorSupportLink.verifiedFormat(activity.getString(R.string.author_support_url));
    }

    private static String donationUrl(Activity activity) {
        return AuthorSupportLink.verifiedDonationAlerts(activity.getString(R.string.author_support_donationalerts_url));
    }

    private static boolean available(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && (!cloudUrl(activity).isEmpty() || !donationUrl(activity).isEmpty());
    }

    private static void addChoices(Activity activity, LinearLayout host, float dp, Resources text) {
        TextView intro = new TextView(activity);
        AppTypography.applyBody(intro);
        intro.setTextColor(EliteUiComponents.COL_INK);
        intro.setLineSpacing(px(dp, 2), 1f);
        intro.setText(text.getString(R.string.author_support_body));
        host.addView(intro);

        TextView terms = new TextView(activity);
        AppTypography.applyBody(terms);
        terms.setLineSpacing(px(dp, 2), 1f);
        terms.setText(text.getString(R.string.author_support_terms));
        terms.setPadding(0, px(dp, 7), 0, px(dp, 5));
        host.addView(terms);

        String cloud = cloudUrl(activity);
        String donation = donationUrl(activity);
        if (!cloud.isEmpty()) {
            addMethod(activity, host, dp, "CloudTips", text.getString(R.string.author_support_cloud_methods), cloud);
        }
        if (donation.isEmpty()) return;
        addMethod(activity, host, dp, "DonationAlerts", text.getString(R.string.author_support_donationalerts_methods), donation);

        LinearLayout qrRow = new LinearLayout(activity);
        qrRow.setGravity(Gravity.CENTER_VERTICAL);
        qrRow.setPadding(0, px(dp, 12), 0, px(dp, 4));
        ImageView code = new ImageView(activity);
        code.setImageResource(R.drawable.author_support_donationalerts);
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        code.setContentDescription(text.getString(R.string.author_support_qr_description));
        int side = px(dp, 112);
        qrRow.addView(code, side, side);
        LinearLayout captions = new LinearLayout(activity);
        captions.setOrientation(LinearLayout.VERTICAL);
        captions.setPadding(px(dp, 13), 0, 0, 0);
        TextView provider = new TextView(activity);
        AppTypography.applyButtonLabel(provider, 13f);
        provider.setTextColor(EliteUiComponents.COL_INK);
        provider.setText("DonationAlerts");
        captions.addView(provider);
        TextView caption = new TextView(activity);
        AppTypography.applyCaption(caption);
        caption.setText(text.getString(R.string.author_support_scan));
        caption.setPadding(0, px(dp, 4), 0, 0);
        captions.addView(caption);
        qrRow.addView(captions, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        host.addView(qrRow);
        code.setOnClickListener(v -> {
            Dialog large = new Dialog(activity);
            large.requestWindowFeature(Window.FEATURE_NO_TITLE);
            ImageView image = new ImageView(activity);
            image.setBackgroundColor(Color.WHITE);
            image.setContentDescription(code.getContentDescription());
            image.setImageResource(R.drawable.author_support_donationalerts);
            image.setAdjustViewBounds(true);
            image.setOnClickListener(x -> large.dismiss());
            large.setContentView(image);
            large.setCanceledOnTouchOutside(true);
            large.show();
        });
    }

    private static void addMethod(Activity activity, LinearLayout host, float dp,
                                  String name, String description, String url) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(dp, 14), px(dp, 11), px(dp, 14), px(dp, 11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF18283F);
        bg.setStroke(Math.max(1, Math.round(dp * .65f)), 0xFF385375);
        bg.setCornerRadius(px(dp, 16));
        row.setBackground(bg);
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(activity);
        AppTypography.applyButtonLabel(title, 15f);
        title.setTextColor(0xFFF4F7FF);
        title.setText(name);
        labels.addView(title);
        TextView subtitle = new TextView(activity);
        AppTypography.applyCaption(subtitle);
        subtitle.setTextColor(0xFFBED1EF);
        subtitle.setText(description);
        subtitle.setPadding(0, px(dp, 2), 0, 0);
        labels.addView(subtitle);
        row.addView(labels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView arrow = new TextView(activity);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setText("↗");
        arrow.setTextColor(0xFFACCDFF);
        arrow.setTextSize(20f);
        row.addView(arrow);
        row.setFocusable(true);
        EliteUiComponents.attachPressPhysics(row, 0.97f);
        row.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            openVerifiedUrl(activity, url);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(dp, 9);
        host.addView(row, lp);
    }

    static void showDialog(final Activity activity) {
        if (!available(activity)) return;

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
        Resources text = strings(activity);
        title.setText(text.getString(R.string.author_support_modal_title));
        AppTypography.applyModalTitle(title);
        card.addView(title);

        title.setPadding(0, 0, 0, px(dp, 10));
        addChoices(activity, card, dp, text);

        TextView close = new TextView(activity);
        close.setText("Закрыть");
        close.setTextSize(12.5f);
        close.setTypeface(AppTypography.medium(activity));
        close.setTextColor(EliteUiComponents.COL_SECONDARY);
        close.setGravity(Gravity.CENTER);
        close.setPadding(px(dp, 12), px(dp, 8), px(dp, 12), px(dp, 4));
        close.setMinHeight(px(dp, 48));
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
        if (!available(activity)) return null;

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(dp, 16), px(dp, 14), px(dp, 16), px(dp, 16));

        Resources text = strings(activity);
        addChoices(activity, content, dp, text);

        if (modern) {
            return ModernShellRenderer.createChromaticCollapsibleSheet(activity, dp,
                    EliteUiComponents.ICON_HEART, EliteUiComponents.PAL_ROSE,
                    text.getString(R.string.author_support_title),
                    text.getString(R.string.author_support_summary), false, content);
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
        title.setText(text.getString(R.string.author_support_title));
        labels.addView(title);
        TextView summary = new TextView(activity);
        AppTypography.applyBody(summary);
        summary.setText(text.getString(R.string.author_support_summary));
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

    static boolean isAvailable(Activity activity) {
        return available(activity);
    }

    /**
     * Compact, tasteful "Free forever + voluntary support requisites" card embedded at the bottom
     * of the holiday/update modal. Strictly routes through verified AuthorSupportLink endpoints.
     */
    static void addHolidaySupportCard(final Activity activity, LinearLayout host, float dp) {
        if (!available(activity)) return;
        Resources text = strings(activity);
        String cloud = cloudUrl(activity);
        String donation = donationUrl(activity);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(dp, 14), px(dp, 13), px(dp, 14), px(dp, 12));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF151A2C, 0xFF111524}
        );
        bg.setCornerRadius(px(dp, 18));
        bg.setStroke(Math.max(1, Math.round(dp * 0.75f)), 0x4DF5C469);
        box.setBackground(bg);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        boxLp.setMargins(0, px(dp, 10), 0, px(dp, 14));

        LinearLayout hdr = new LinearLayout(activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        View heart = new EliteUiComponents.PureGlyphView(
                activity, EliteUiComponents.ICON_HEART, 16, 0xFFF5C469);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(px(dp, 16), px(dp, 16));
        hLp.setMarginEnd(px(dp, 8));
        hdr.addView(heart, hLp);

        TextView tvHead = new TextView(activity);
        tvHead.setText(L10n.tr("KaiAssist бесплатен навсегда"));
        tvHead.setTextColor(0xFFFFE4A3);
        tvHead.setTextSize(13.5f);
        tvHead.setTypeface(AppTypography.semiBold(activity));
        hdr.addView(tvHead);
        box.addView(hdr);

        TextView tvDesc = new TextView(activity);
        tvDesc.setText(L10n.tr("Все функции без ключей, подписок и рекламы. Если приложение помогает и вы хотите поддержать развитие, сервер и домен в 2027 году:"));
        tvDesc.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvDesc.setTextSize(12.2f);
        tvDesc.setLineSpacing(px(dp, 2), 1f);
        tvDesc.setPadding(0, px(dp, 5), 0, px(dp, 8));
        box.addView(tvDesc);

        if (!cloud.isEmpty()) {
            addCompactRequisiteRow(activity, box, dp,
                    "CloudTips · " + text.getString(R.string.author_support_cloud_methods),
                    cloud.replace("https://", ""), cloud);
        }
        if (!donation.isEmpty()) {
            addCompactRequisiteRow(activity, box, dp,
                    "DonationAlerts · " + text.getString(R.string.author_support_donationalerts_methods),
                    donation.replace("https://www.", ""), donation);
        }

        TextView qrLink = new TextView(activity);
        qrLink.setText(L10n.tr("Открыть QR-код и подробности →"));
        qrLink.setTextColor(0xFF9EC5FF);
        qrLink.setTextSize(12.5f);
        qrLink.setTypeface(AppTypography.medium(activity));
        qrLink.setGravity(Gravity.CENTER);
        qrLink.setPadding(px(dp, 8), px(dp, 8), px(dp, 8), px(dp, 2));
        qrLink.setClickable(true);
        qrLink.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            showDialog(activity);
        });
        box.addView(qrLink);

        host.addView(box, boxLp);
    }

    private static void addCompactRequisiteRow(Activity activity, LinearLayout host, float dp,
                                               String label, String displayUrl, String fullUrl) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(dp, 12), px(dp, 9), px(dp, 12), px(dp, 9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF19243B);
        bg.setStroke(Math.max(1, Math.round(dp * 0.65f)), 0x448AB4F8);
        bg.setCornerRadius(px(dp, 12));
        row.setBackground(bg);

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(activity);
        t1.setText(label);
        t1.setTextColor(0xFFF4F7FF);
        t1.setTextSize(13f);
        t1.setTypeface(AppTypography.semiBold(activity));
        col.addView(t1);

        TextView t2 = new TextView(activity);
        t2.setText(displayUrl);
        t2.setTextColor(0xFF9EC5FF);
        t2.setTextSize(11.5f);
        t2.setTypeface(AppTypography.monoMedium(activity));
        col.addView(t2);
        row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(activity);
        arrow.setText("↗");
        arrow.setTextColor(0xFFFFE4A3);
        arrow.setTextSize(17f);
        row.addView(arrow);

        row.setClickable(true);
        EliteUiComponents.attachPressPhysics(row, 0.97f);
        row.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            openVerifiedUrl(activity, fullUrl);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(dp, 6);
        host.addView(row, lp);
    }

    private static int px(float dp, int value) {
        return Math.round(dp * value);
    }
}
