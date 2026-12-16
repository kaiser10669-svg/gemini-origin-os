package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.List;

/** Shared, scrollable dark-themed tools page with proper edge-to-edge WindowInsets. */
abstract class ToolPage extends Activity {
    static final int BG_PAGE = 0xff0a1220;
    static final int BG_CARD = 0xff111d30;
    static final int BG_BTN = 0xff192a41;
    static final int STROKE_CARD = 0xff253b59;
    static final int STROKE_BTN = 0xff2c4566;
    static final int COL_ACCENT = 0xff8ad9ff;
    static final int COL_MUTED = 0xffb3c2d6;
    static final int COL_GREEN = 0xff5ce0a0;
    static final int COL_AMBER = 0xffffc46b;
    static final int COL_CORAL = 0xffff7c7c;

    LinearLayout body;

    int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    void page(String title) {
        getWindow().setStatusBarColor(BG_PAGE);
        getWindow().setNavigationBarColor(BG_PAGE);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG_PAGE);
        scroll.setFillViewport(true);
        body = new LinearLayout(this);
        body.setPadding(dp(20), dp(12), dp(20), dp(36));
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                body.setPadding(dp(20) + bars.left, dp(12) + bars.top,
                        dp(20) + bars.right, dp(36) + bars.bottom);
            } else {
                body.setPadding(dp(20), dp(12) + insets.getSystemWindowInsetTop(),
                        dp(20), dp(36) + insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        setContentView(scroll);
        scroll.requestApplyInsets();

        TextView back = label("‹   KaiAssist", 16, COL_ACCENT);
        back.setOnClickListener(v -> finish());
        back.setMinHeight(dp(44));
        back.setGravity(Gravity.CENTER_VERTICAL);
        label(title, 26, Color.WHITE).setTypeface(AppTypography.bold(this));
    }

    TextView label(String text, int size, int color) {
        TextView v = makeLabel(text, size, color);
        body.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    TextView makeLabel(String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        v.setTypeface(AppTypography.medium(this));
        v.setLineSpacing(dp(2), 1f);
        v.setPadding(0, dp(6), 0, dp(6));
        return v;
    }

    void section(String text) {
        TextView v = label(text, 18, 0xff91d5ff);
        v.setPadding(0, dp(22), 0, dp(5));
        v.setTypeface(AppTypography.bold(this));
    }

    TextView note(String text) {
        return label(text, 14, COL_MUTED);
    }

    LinearLayout card() {
        return cardIn(body);
    }

    LinearLayout cardIn(LinearLayout parent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_CARD);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), STROKE_CARD);
        box.setBackground(bg);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(box, lp);
        return box;
    }

    TextView action(String text, Runnable click) {
        return actionIn(body, text, click);
    }

    TextView actionIn(LinearLayout parent, String text, Runnable click) {
        TextView v = makeLabel(text, 16, Color.WHITE);
        styleButton(v, BG_BTN, STROKE_BTN, Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        parent.addView(v, lp);
        v.setOnClickListener(view -> click.run());
        return v;
    }

    TextView primaryActionIn(LinearLayout parent, String text, Runnable click) {
        TextView v = makeLabel(text, 16, 0xff08121f);
        v.setTypeface(AppTypography.bold(this));
        styleButton(v, COL_ACCENT, 0xffb8e9ff, 0xff08121f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        parent.addView(v, lp);
        v.setOnClickListener(view -> click.run());
        return v;
    }

    void styleButton(TextView v, int fillColor, int strokeColor, int textColor) {
        v.setTextColor(textColor);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillColor);
        bg.setCornerRadius(dp(15));
        bg.setStroke(dp(1), strokeColor);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4470bcff), bg, null));
        v.setMinHeight(dp(52));
        v.setPadding(dp(16), dp(12), dp(16), dp(12));
        v.setGravity(Gravity.CENTER_VERTICAL);
    }

    Dialog createDarkDialog(String title, String message, View customContent,
                            String positiveText, Runnable onPositive, String negativeText) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff101c2e);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0xff2b4365);
        root.setBackground(bg);
        root.setPadding(dp(20), dp(18), dp(20), dp(18));

        TextView tvTitle = makeLabel(title, 19, Color.WHITE);
        tvTitle.setTypeface(AppTypography.bold(this));
        tvTitle.setPadding(0, 0, 0, dp(6));
        root.addView(tvTitle, new LinearLayout.LayoutParams(-1, -2));

        if (message != null && !message.isEmpty()) {
            TextView tvMsg = makeLabel(message, 14, COL_MUTED);
            tvMsg.setPadding(0, 0, 0, dp(10));
            root.addView(tvMsg, new LinearLayout.LayoutParams(-1, -2));
        }

        if (customContent != null) {
            root.addView(customContent, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout btnCol = new LinearLayout(this);
        btnCol.setOrientation(LinearLayout.VERTICAL);
        btnCol.setPadding(0, dp(10), 0, 0);

        if (positiveText != null && !positiveText.isEmpty()) {
            TextView pos = primaryActionIn(btnCol, positiveText, () -> {
                d.dismiss();
                if (onPositive != null) onPositive.run();
            });
            pos.setGravity(Gravity.CENTER);
            pos.setFilterTouchesWhenObscured(true);
        }
        if (negativeText != null && !negativeText.isEmpty()) {
            TextView neg = actionIn(btnCol, negativeText, d::dismiss);
            neg.setGravity(Gravity.CENTER);
        }
        root.addView(btnCol, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        sv.addView(root, new ScrollView.LayoutParams(-1, -2));
        d.setContentView(sv);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int dialogW = Math.min(dp(420), getResources().getDisplayMetrics().widthPixels - dp(32));
            w.setLayout(dialogW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    void showDarkPicker(String title, List<String> labels, java.util.function.IntConsumer onPick) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff101c2e);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0xff2b4365);
        root.setBackground(bg);
        root.setPadding(dp(18), dp(16), dp(18), dp(14));

        TextView tvTitle = makeLabel(title, 19, Color.WHITE);
        tvTitle.setTypeface(AppTypography.bold(this));
        tvTitle.setPadding(dp(2), 0, dp(2), dp(8));
        root.addView(tvTitle, new LinearLayout.LayoutParams(-1, -2));

        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(0x28ffffff));
        list.setDividerHeight(dp(1));
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(position == 0 ? COL_ACCENT : Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tv.setTypeface(position == 0 ? AppTypography.bold(ToolPage.this) : AppTypography.medium(ToolPage.this));
                tv.setPadding(dp(10), dp(13), dp(10), dp(13));
                return tv;
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            d.dismiss();
            onPick.accept(position);
        });
        int maxListH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f);
        root.addView(list, new LinearLayout.LayoutParams(-1, maxListH));

        TextView close = actionIn(root, "Отмена", d::dismiss);
        close.setGravity(Gravity.CENTER);

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int dialogW = Math.min(dp(420), getResources().getDisplayMetrics().widthPixels - dp(32));
            w.setLayout(dialogW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    boolean open(Intent i) {
        try {
            if (i != null) { startActivity(i); return true; }
        } catch (RuntimeException ignored) {}
        return false;
    }

    void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    boolean alive() { return !isFinishing() && !isDestroyed(); }
}
