package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Shared, scrollable tools page for both shell styles. */
abstract class ToolPage extends Activity {
    LinearLayout body;
    int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    void page(String title) {
        getWindow().setStatusBarColor(0xff0a1220);
        getWindow().setNavigationBarColor(0xff0a1220);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff0a1220);
        body = new LinearLayout(this);
        body.setPadding(dp(20),dp(12),dp(20),dp(36));
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        setContentView(scroll);
        TextView back = label("‹   KaiAssist", 16, 0xff8ad9ff);
        back.setOnClickListener(v -> finish());
        back.setMinHeight(dp(44));
        label(title, 26, Color.WHITE).setTypeface(AppTypography.bold(this));
    }

    TextView label(String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setTypeface(AppTypography.medium(this));
        v.setLineSpacing(dp(2), 1f);
        v.setPadding(0,dp(6),0,dp(6));
        body.addView(v, new LinearLayout.LayoutParams(-1,-2));
        return v;
    }

    void section(String text) {
        TextView v = label(text, 18, 0xff91d5ff);
        v.setPadding(0,dp(23),0,dp(5));
        v.setTypeface(AppTypography.bold(this));
    }

    TextView note(String text) { return label(text, 14, 0xffb3c2d6); }

    TextView action(String text, Runnable click) {
        TextView v = label(text, 16, Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff192a41);
        bg.setCornerRadius(dp(15));
        bg.setStroke(dp(1),0xff2a415f);
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x4470bcff), bg, null));
        v.setMinHeight(dp(52));
        v.setPadding(dp(16),dp(12),dp(16),dp(12));
        v.setGravity(Gravity.CENTER_VERTICAL);
        ((LinearLayout.LayoutParams)v.getLayoutParams()).topMargin = dp(7);
        v.setOnClickListener(view -> click.run());
        return v;
    }

    boolean open(Intent i) {
        try {
            if (i != null) { startActivity(i); return true; }
        } catch (RuntimeException ignored) {}
        return false;
    }

    void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    boolean alive() { return !isFinishing() && !isDestroyed(); }
}
