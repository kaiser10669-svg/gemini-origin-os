package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

final class HomeLoopSection {
    static View build(Activity host, EdgeVolumeSection.ExpandControl expand) {
        float d = host.getResources().getDisplayMetrics().density;
        LinearLayout root = column(host);
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int inset = Math.round(16*d);
        row.setPadding(inset, Math.round(14*d), inset, Math.round(10*d));
        if (EliteUiComponents.isModernShellActive()) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(host,
                    EliteUiComponents.ICON_HOME_LOOP, 38, EliteUiComponents.PAL_EMERALD));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(host, EliteUiComponents.ICON_HOME_LOOP, 34, false));
        }
        LinearLayout titles = column(host);
        titles.setPadding(Math.round(14*d), 0, Math.round(10*d), 0);
        row.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        String title = L10n.tr("Бесконечные столы");
        AppTypography.applyRowTitle(text(titles, title));
        TextView summary = text(titles, "");
        summary.setPadding(0, Math.round(3*d), 0, 0);
        boolean enabled = GeminiPowerService.isPrefEnabled(host, HomeLoopController.ENABLED, false);
        boolean keep = GeminiPowerService.isPrefEnabled(host, HomeLoopController.KEEP_FEED, false);
        boolean smooth = GeminiPowerService.isPrefEnabled(host, HomeLoopController.SMOOTH, true);
        EliteUiComponents.PrecisionSwitchView toggle = new EliteUiComponents.PrecisionSwitchView(host, enabled);
        toggle.setContentDescription(title);
        row.addView(toggle);
        root.addView(row);

        LinearLayout panel = column(host);
        panel.setPadding(inset, 0, inset, Math.round(18*d));
        View bar = expand.make(L10n.tr("Настроить перелистывание"), panel, false);
        root.addView(bar);
        root.addView(panel);
        Preview preview = new Preview(host);
        panel.addView(preview, -1, Math.round(80*d));
        text(panel, L10n.tr("Свайп вправо на первом столе")).setPadding(0, Math.round(8*d), 0, Math.round(8*d));
        EliteUiComponents.SegmentedChoiceView choice = new EliteUiComponents.SegmentedChoiceView(
                host, new String[]{L10n.tr("К последнему"), L10n.tr("Лента vivo")}, keep ? 1 : 0);
        panel.addView(choice, -1, Math.round(40*d));
        text(panel, L10n.tr("Анимация перехода")).setPadding(0, Math.round(12*d), 0, Math.round(8*d));
        EliteUiComponents.SegmentedChoiceView styleChoice = new EliteUiComponents.SegmentedChoiceView(
                host, new String[]{L10n.tr("Плавная (120 Гц)"), L10n.tr("Системная")}, smooth ? 0 : 1);
        panel.addView(styleChoice, -1, Math.round(40*d));
        TextView hint = text(panel, "");
        hint.setPadding(0, Math.round(10*d), 0, 0);
        bind(keep, preview, summary, hint);
        text(panel, L10n.tr("Плавный режим сдвигает крайние столы в сторону свайпа без перемотки назад (док и верхняя панель остаются на месте). Для мгновенного свайпа с первого стола отключите «Ленту vivo» в настройках рабочего стола OriginOS.")).setPadding(0, Math.round(8*d), 0, 0);
        boolean hiboardOn = false;
        try {
            hiboardOn = Settings.System.getInt(host.getContentResolver(), "hiboard_enabled", 0) == 1;
        } catch (Throwable ignored) {}
        if (hiboardOn) {
            TextView openHomeSettings = text(panel, L10n.tr("Открыть настройки рабочего стола Vivo →"));
            openHomeSettings.setTextColor(EliteUiComponents.COL_CYAN_ICE);
            openHomeSettings.setTypeface(AppTypography.medium());
            openHomeSettings.setPadding(0, Math.round(10*d), 0, Math.round(4*d));
            openHomeSettings.setOnClickListener(v -> {
                try {
                    host.startActivity(new Intent("com.bbk.launcher2.action.LAUNCHER_OTHER_SETTINGS_ACTIVITY"));
                } catch (Throwable ignored) {
                    L10n.makeToast(host, "Откройте настройки рабочего стола на главном экране", Toast.LENGTH_SHORT).show();
                }
            });
        }
        choice.setOnChoiceSelectedListener(index -> {
            boolean preserve = index == 1;
            GeminiPowerService.setPrefEnabled(host, HomeLoopController.KEEP_FEED, preserve);
            bind(preserve, preview, summary, hint);
            GeminiPowerService.refreshHomeLoop();
        });
        styleChoice.setOnChoiceSelectedListener(index -> {
            boolean smoothOn = index == 0;
            GeminiPowerService.setPrefEnabled(host, HomeLoopController.SMOOTH, smoothOn);
            GeminiPowerService.refreshHomeLoop();
        });
        toggle.setOnToggleListener(on -> {
            GeminiPowerService.setPrefEnabled(host, HomeLoopController.ENABLED, on);
            GeminiPowerService.refreshHomeLoop();
            GeminiPowerService.performHaptic(host);
            if (on && panel.getVisibility() != View.VISIBLE) {
                bar.performClick();
                panel.post(() -> panel.requestRectangleOnScreen(
                        new Rect(0, -Math.round(115*d), panel.getWidth(), panel.getHeight()+Math.round(94*d)), false));
            }
            if (on && (!GeminiPowerService.isMasterEnabled(host) || GeminiPowerService.instance == null)) {
                L10n.makeToast(host, "Включите KaiAssist и службу жестов в разделе «Система»", Toast.LENGTH_LONG).show();
            }
        });
        row.setOnClickListener(v -> toggle.performClick());
        return root;
    }

    private static void bind(boolean keep, Preview preview, TextView summary, TextView hint) {
        preview.both = !keep;
        preview.invalidate();
        summary.setText(L10n.tr(keep ? "С последнего на первый" : "С последнего на первый и обратно"));
        hint.setText(L10n.tr(keep
                ? "Смахните влево на последнем столе, чтобы вернуться на первый. Лента vivo открывается как обычно."
                : "Смахните влево на последнем столе или вправо на первом. Если включена лента vivo, она может на миг появиться перед переходом."));
    }

    private static LinearLayout column(Activity host) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private static TextView text(LinearLayout parent, String value) {
        TextView tv = new TextView(parent.getContext());
        AppTypography.applyBody(tv);
        tv.setText(value);
        parent.addView(tv);
        return tv;
    }

    /** The last and first screens side by side, in the order reached by swiping left. */
    private static final class Preview extends View {
        boolean both;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final float dp;
        Preview(Activity host) {
            super(host);
            dp = getResources().getDisplayMetrics().density;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(AppTypography.medium());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c) {
            float mid = getWidth()/2f, span = Math.min(mid * .56f, 85*dp);
            p.setStyle(Paint.Style.FILL);
            p.setColor(EliteUiComponents.COL_WELL);
            rect.set(0, 2*dp, getWidth(), getHeight()-2*dp);
            c.drawRoundRect(rect, 15*dp, 15*dp, p);
            page(c, mid - span, L10n.tr("Последний"), EliteUiComponents.COL_CYAN_ICE);
            page(c, mid + span, L10n.tr("Первый"), EliteUiComponents.COL_PLATINUM);
            float len = Math.min(20*dp, span*.36f);
            arrow(c, mid, (both ? 24 : 30)*dp, len);
            if (both) arrow(c, mid, 36*dp, -len);
        }
        private void page(Canvas c, float x, String title, int color) {
            p.setColor(color);
            p.setStrokeWidth(1.4f*dp);
            p.setStyle(Paint.Style.STROKE);
            rect.set(x-13*dp, 12*dp, x+13*dp, 48*dp);
            c.drawRoundRect(rect, 6*dp, 6*dp, p);
            p.setStyle(Paint.Style.FILL);
            for (int i=0; i<4; i++) c.drawCircle(x+((i%2)*8-4)*dp, (21+8*(i/2))*dp, 2.3f*dp, p);
            c.drawLine(x-4*dp, 42*dp, x+4*dp, 42*dp, p);
            p.setTextSize(11*dp);
            c.drawText(title, x, 66*dp, p);
        }
        private void arrow(Canvas c, float x, float y, float len) {
            p.setColor(EliteUiComponents.COL_CYAN_ICE);
            p.setStrokeWidth(1.7f*dp);
            float end=x+len, head=end-Math.signum(len)*4.5f*dp;
            c.drawLine(x-len,y,end,y,p);
            c.drawLine(head,y-4*dp,end,y,p);
            c.drawLine(head,y+4*dp,end,y,p);
        }
    }
}
