package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

final class EdgeVolumeSection {
    interface ExpandControl {
        View make(String label, LinearLayout panel, boolean open);
    }

    private final Activity host;
    private final float density;
    private final LinearLayout root, panel;
    private final TextView subtitle, instruction;
    private boolean left, hidden;
    private final TextView[] values = new TextView[5];

    static View build(Activity host, ExpandControl expand) {
        return new EdgeVolumeSection(host, expand).root;
    }

    private EdgeVolumeSection(Activity activity, ExpandControl expand) {
        host = activity;
        density = host.getResources().getDisplayMetrics().density;
        left = GeminiPowerService.isPrefEnabled(host, EdgeVolumeOverlay.LEFT, false);
        hidden = GeminiPowerService.isPrefEnabled(host, EdgeVolumeOverlay.HIDDEN, false);
        root = column();
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), px(14), px(16), px(10));
        if (EliteUiComponents.isModernShellActive()) {
            row.addView(new EliteUiComponents.ChromaticSquircleIconView(host,
                    EliteUiComponents.ICON_SPEAKER, 38, EliteUiComponents.PAL_INDIGO));
        } else {
            row.addView(new EliteUiComponents.MonochromeIconWell(host, EliteUiComponents.ICON_SPEAKER, 34, false));
        }
        LinearLayout titles = column();
        titles.setPadding(px(14), 0, px(10), 0);
        row.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        String title = L10n.tr("Боковая кнопка");
        AppTypography.applyRowTitle(label(titles, title));
        subtitle = label(titles, "");
        subtitle.setPadding(0, px(3), 0, 0);
        boolean enabled = GeminiPowerService.isPrefEnabled(host, EdgeVolumeOverlay.ENABLED, false);
        EliteUiComponents.PrecisionSwitchView toggle = new EliteUiComponents.PrecisionSwitchView(host, enabled);
        toggle.setContentDescription(title);
        row.addView(toggle);
        root.addView(row);

        panel = column();
        panel.setPadding(px(16), 0, px(16), px(12));
        View bar = expand.make(L10n.tr("Параметры боковой полоски"), panel, false);
        root.addView(bar);
        root.addView(panel);
        toggle.setOnToggleListener(on -> {
            GeminiPowerService.setPrefEnabled(host, EdgeVolumeOverlay.ENABLED, on);
            GeminiPowerService.refreshEdgeVolume();
            GeminiPowerService.performHaptic(host);
            if (on && panel.getVisibility() != View.VISIBLE) {
                bar.performClick();
                panel.post(() -> panel.requestRectangleOnScreen(
                        new Rect(0, -px(100), panel.getWidth(), panel.getHeight() + px(90)), false));
            }
            if (on && (!GeminiPowerService.isMasterEnabled(host) || GeminiPowerService.instance == null)) {
                L10n.makeToast(host, "Включите KaiAssist и службу жестов в разделе «Система»", Toast.LENGTH_LONG).show();
            }
        });
        row.setOnClickListener(v -> toggle.performClick());

        choice("Край экрана", new String[]{"Слева", "Справа"}, left ? 0 : 1, index -> {
            left = index == 0;
            GeminiPowerService.setPrefEnabled(host, EdgeVolumeOverlay.LEFT, left);
            refresh();
        });
        LinearLayout hideRow = new LinearLayout(host);
        hideRow.setMinimumHeight(px(50));
        hideRow.setGravity(Gravity.CENTER_VERTICAL);
        String hideTitle = L10n.tr("Скрыть полоску");
        label(hideRow, hideTitle).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        EliteUiComponents.PrecisionSwitchView hide = new EliteUiComponents.PrecisionSwitchView(host, hidden);
        hide.setContentDescription(hideTitle);
        hideRow.addView(hide);
        hideRow.setOnClickListener(v -> hide.performClick());
        hide.setOnToggleListener(on -> {
            hidden = on;
            GeminiPowerService.setPrefEnabled(host, EdgeVolumeOverlay.HIDDEN, on);
            refresh();
        });
        panel.addView(hideRow);
        instruction = label(panel, "");
        instruction.setTextSize(12.5f);
        instruction.setPadding(0, 0, 0, px(8));
        LinearLayout group = column();
        group.setBackground(new EliteUiComponents.MachinedGlassDrawable(density, 16,
                EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL, 0x28FFFFFF, 0x10FFFFFF, 0x06FFFFFF));
        panel.addView(group);
        for (int kind : EdgeActions.GESTURES) addGesture(group, kind);
        describe();
        slider("Положение сверху", EdgeVolumeOverlay.CENTER, 15, 85, 1, EdgeVolumeOverlay.DEFAULT_CENTER, "%");
        slider("Длина полоски", EdgeVolumeOverlay.LENGTH, 56, 168, 8, EdgeVolumeOverlay.DEFAULT_LENGTH, " dp");
        TextView hint = label(panel, L10n.tr("Работает на разблокированном экране в книжной ориентации. Для удержания прижмите палец на 0,4 секунды."));
        hint.setPadding(0, px(6), 0, px(8));
    }

    private void refresh() {
        describe();
        GeminiPowerService.refreshEdgeVolume();
    }

    private void describe() {
        int count = 0;
        String summary = "";
        for (int kind : EdgeActions.GESTURES) {
            int action = EdgeActions.action(host, kind);
            String value = action == GeminiPowerService.ACTION_OPEN_APP
                    ? PowerAppPicker.label(host, EdgeActions.target(kind)) : EdgeActions.name(action);
            values[kind].setText(value + "  ›");
            values[kind].setTextColor(action == EdgeActions.OFF
                    ? EliteUiComponents.COL_SECONDARY : EliteUiComponents.COL_CYAN_ICE);
            if (action == EdgeActions.OFF) continue;
            if (count++ == 0) summary = value;
            else if (!summary.equals(value)) summary = L10n.tr("Жесты") + " · " + count;
        }
        subtitle.setText(L10n.tr(left ? "Слева" : "Справа") + " · "
                + (count == 0 ? L10n.tr("Не назначено") : summary)
                + (hidden ? " · " + L10n.tr("Скрыта") : ""));
        instruction.setText(L10n.tr(count == 0 ? "Выберите хотя бы одно действие, чтобы включить зону."
                : hidden ? "Полоска невидима. Жесты работают на том же месте у края экрана."
                : "Нажмите на жест, чтобы назначить действие или приложение."));
    }

    private void addGesture(LinearLayout group, int kind) {
        LinearLayout row = new LinearLayout(host);
        row.setMinimumHeight(px(49));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), px(6), px(12), px(6));
        TextView title = label(row, EdgeActions.title(kind));
        title.setTextSize(13.5f);
        title.setTextColor(EliteUiComponents.COL_INK);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, .42f));
        TextView value = values[kind] = label(row, "");
        value.setTextSize(13f);
        value.setMaxLines(2);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setGravity(Gravity.END);
        value.setLayoutParams(new LinearLayout.LayoutParams(0, -2, .58f));
        row.setOnClickListener(v -> pick(kind));
        group.addView(row);
        if (kind != EdgeVolumeGesture.DOWN) {
            View div = new View(host);
            div.setBackgroundColor(0x17ffffff);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
            lp.setMargins(px(12), 0, px(12), 0);
            group.addView(div, lp);
        }
    }

    private void pick(int kind) {
        android.app.Dialog dialog = new android.app.Dialog(host);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout sheet = column();
        sheet.setPadding(px(16), px(16), px(16), px(12));
        sheet.setBackground(new EliteUiComponents.MachinedGlassDrawable(density, 22,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                EliteUiComponents.COL_RIM_ACCENT, 0x22FFFFFF, 0x0EFFFFFF));
        TextView header = label(sheet, EdgeActions.title(kind));
        AppTypography.applyModalTitle(header);
        header.setPadding(px(8), 0, 0, px(10));
        android.widget.ScrollView scroll = new android.widget.ScrollView(host);
        LinearLayout list = column();
        scroll.addView(list);
        sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        int current = EdgeActions.action(host, kind);
        for (int id : EdgeActions.OPTIONS) {
            boolean app = id == GeminiPowerService.ACTION_OPEN_APP;
            String text = EdgeActions.name(id) + (app ? "  ›" : "");
            boolean selected = current == id;
            TextView option = label(list, (selected ? "✓  " : "") + text);
            option.setTextSize(15);
            option.setTextColor(selected ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_INK);
            option.setMinHeight(px(48));
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(px(10), px(6), px(10), px(6));
            if (selected) option.setBackground(new EliteUiComponents.MachinedGlassDrawable(density, 12,
                    EliteUiComponents.COL_ACCENT_SOFT, EliteUiComponents.COL_ACCENT_SOFT,
                    0x485B95FF, 0x10FFFFFF, 0x06FFFFFF));
            option.setOnClickListener(v -> {
                if (app) {
                    PowerAppPicker.show(host, EdgeActions.target(kind), EdgeActions.key(kind), false,
                            () -> { dialog.dismiss(); refresh(); });
                } else {
                    GeminiPowerService.setPrefInt(host, EdgeActions.key(kind), id);
                    dialog.dismiss();
                    refresh();
                }
            });
        }
        TextView close = label(sheet, L10n.tr("Отмена"));
        close.setMinHeight(px(48));
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(sheet);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        L10n.show(dialog);
        android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
        dialog.getWindow().setLayout(Math.min(px(430), (int)(dm.widthPixels*.92f)), (int)(dm.heightPixels*.75f));
    }

    private int px(int dp) { return Math.round(dp * density); }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private TextView label(LinearLayout parent, String value) {
        TextView tv = new TextView(host);
        AppTypography.applyBody(tv);
        tv.setText(value);
        parent.addView(tv);
        return tv;
    }

    private void choice(String title, String[] labels, int initial,
                        EliteUiComponents.SegmentedChoiceView.OnChoiceSelectedListener listener) {
        label(panel, L10n.tr(title)).setPadding(0, px(10), 0, px(7));
        for (int i=0; i<labels.length; i++) labels[i] = L10n.tr(labels[i]);
        EliteUiComponents.SegmentedChoiceView choice =
                new EliteUiComponents.SegmentedChoiceView(host, labels, initial);
        choice.setOnChoiceSelectedListener(listener);
        panel.addView(choice, -1, px(40));
    }

    private void slider(String title, String key, int min, int max, int step, int fallback, String suffix) {
        int initial = Math.min(max, Math.max(min, GeminiPowerService.getPrefInt(host, key, fallback)));
        LinearLayout head = new LinearLayout(host);
        head.setPadding(0, px(10), 0, 0);
        panel.addView(head);
        label(head, L10n.tr(title)).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = label(head, initial + suffix);
        value.setTextColor(EliteUiComponents.COL_CYAN_ICE);
        EliteUiComponents.PrecisionSliderView slider = new EliteUiComponents.PrecisionSliderView(
                host, min, max, step, initial);
        slider.setOnValueChangeListener((n, user) -> {
            value.setText(n + suffix);
            if (!user) return;
            GeminiPowerService.setPrefInt(host, key, n);
            GeminiPowerService.refreshEdgeVolume();
        });
        panel.addView(slider, -1, px(36));
    }
}
