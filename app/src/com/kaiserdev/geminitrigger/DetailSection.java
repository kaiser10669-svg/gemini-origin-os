package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Collapsible group for a secondary panel. Child state is preserved while the group is closed. */
final class DetailSection extends LinearLayout {
    private final LinearLayout header;
    private final TextView marker;
    private final LinearLayout content;
    private final float density;

    DetailSection(Activity activity, String title) {
        this(activity, title, null, 0, false);
    }

    DetailSection(Activity activity, String title, String value, int color, boolean expanded) {
        super(activity);
        density = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x660D1320);
        bg.setCornerRadius(dp(16));
        bg.setStroke(Math.max(1, dp(1)), 0x16FFFFFF);
        setBackground(bg);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        setLayoutParams(lp);

        header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(12), dp(14), dp(12));
        header.setMinimumHeight(dp(52));
        TextView label = new TextView(activity);
        label.setText(title);
        AppTypography.applyRowTitle(label);
        header.addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView status = new TextView(activity);
            status.setText(value);
            AppTypography.applyBody(status);
            status.setTextColor(color);
            status.setPadding(dp(6), 0, 0, 0);
            status.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * .28f));
            header.addView(status);
        }
        marker = new TextView(activity);
        marker.setTextSize(20f);
        marker.setTextColor(EliteUiComponents.COL_SECONDARY);
        marker.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        marker.setPadding(dp(12), 0, 0, 0);
        header.addView(marker);
        addView(header);

        content = new LinearLayout(activity);
        content.setOrientation(VERTICAL);
        content.setPadding(dp(12), 0, dp(12), dp(12));
        addView(content);
        setExpanded(expanded);
        header.setOnClickListener(v -> {
            HapticEngine.playDockTick(activity, v);
            setExpanded(!isExpanded());
            if (isExpanded()) {
                post(() -> {
                    if (isShown() && isExpanded()) {
                        requestRectangleOnScreen(new Rect(0, 0, getWidth(), Math.min(getHeight(), dp(300))));
                    }
                });
            }
        });
    }

    private int dp(int value) { return Math.round(density * value); }

    boolean isExpanded() { return content.getVisibility() == VISIBLE; }

    void setExpanded(boolean expanded) {
        content.setVisibility(expanded ? VISIBLE : GONE);
        marker.setText(expanded ? "−" : "+");
        header.setStateDescription(expanded ? "Развёрнуто" : "Свёрнуто");
    }

    void addDetail(View view) { content.addView(view); }

    void addText(String text) {
        TextView body = new TextView(getContext());
        body.setText(text);
        AppTypography.applyBody(body);
        body.setTextColor(EliteUiComponents.COL_PLATINUM);
        body.setTextSize(13.5f);
        body.setLineSpacing(dp(2), 1f);
        body.setPadding(dp(2), 0, dp(2), dp(8));
        addDetail(body);
    }
}
