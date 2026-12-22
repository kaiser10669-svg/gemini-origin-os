package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.LinkedHashMap;

import static com.kaiserdev.geminitrigger.AssistantTiming.Field;
import static com.kaiserdev.geminitrigger.AssistantTiming.Preset;
import static com.kaiserdev.geminitrigger.EliteUiComponents.*;
import static com.kaiserdev.geminitrigger.L10n.tr;

/** All changes are local. Only a physical gesture produces a measurement. */
final class AssistantTimingDialog {
    private final Activity host;
    private final float density;
    private final Dialog dialog;
    private final Runnable changed;
    // Keep insertion order without EnumMap's reflective lookup of values() in minified builds.
    private final LinkedHashMap<Field,Control> fields = new LinkedHashMap<>();
    private final LinkedHashMap<Preset,TextView> presets = new LinkedHashMap<>();
    private EffectiveDriverConfig cfg;
    private AssistantTiming timing;
    private TextView mode, tip, live, sampleText;
    private Switch retry;
    private boolean binding;

    static void show(Activity host, Runnable changed) {
        if (!host.isFinishing() && !host.isDestroyed()) new AssistantTimingDialog(host, changed).open();
    }

    private AssistantTimingDialog(Activity host, Runnable changed) {
        this.host = host;
        this.changed = changed;
        density = host.getResources().getDisplayMetrics().density;
        dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        cfg = OemDriverRegistry.getActiveConfig(host);
        timing = AssistantTiming.read(host, cfg);
    }

    private void open() {
        Window w = dialog.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.70f);
        LinearLayout card = box(true);
        card.setBackground(new MachinedGlassDrawable(density,24f,COL_SOLID_SURFACE_TOP,COL_SOLID_SURFACE_BOT,
                COL_RIM_ACCENT,0x24FFFFFF,0x0CFFFFFF));
        card.setPadding(dp(18), dp(18), dp(18), dp(14));
        TextView title = label(card, "Настройка перехвата", 20, COL_INK, true);
        title.setAccessibilityHeading(true);
        mode = label(card, "", 13, COL_CYAN_ICE, true);
        mode.setPadding(0,dp(3),0,dp(12));

        ScrollView scroll = new ScrollView(host);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = box(true);
        scroll.addView(body);
        card.addView(scroll, new LinearLayout.LayoutParams(-1,0,1f));
        label(body, "Задайте паузу после закрытия штатного помощника. Длительность удержания кнопки задаёт Android.",
                13,COL_SECONDARY,false).setPadding(0,dp(2),0,dp(10));
        LinearLayout choices = box(false);
        body.addView(choices);
        preset(choices, Preset.AUTO, "Авто");
        preset(choices, Preset.QUICK, "Быстро");
        if (timing.origin) preset(choices, Preset.CLASSIC, "6.9.8");
        preset(choices, Preset.STABLE, "С запасом");
        tip = label(body,"",12,COL_SECONDARY,false);
        tip.setPadding(0,dp(9),0,dp(12));

        LinearLayout primary = group(body);
        add(primary, Field.OPEN, "Экран разблокирован");
        add(primary, Field.LOCKED, "Экран заблокирован");
        if (timing.origin) add(primary, Field.JOVI, "Фраза Hi Jovi");
        label(body, "Нажмите на число для точного ввода. Если помощник не появляется, увеличивайте паузу по 20–30 мс.",
                12,COL_SECONDARY,false).setPadding(0,dp(9),0,dp(14));

        LinearLayout extra = group(body);
        add(extra, Field.DEBOUNCE,"Защита от повторов");
        label(extra,"Увеличьте, если одно удержание срабатывает дважды.",12,COL_SECONDARY,false)
                .setPadding(dp(3),0,dp(3),dp(10));
        add(extra, Field.MIC, "Ожидание микрофона");
        label(extra,"Пауза перед нажатием микрофона, если панель Google ещё не слушает.",12,COL_SECONDARY,false)
                .setPadding(dp(3),0,dp(3),dp(10));
        if (timing.origin) {
            retry = new Switch(host);
            retry.setText(tr("Повторить вызов Gemini"));
            retry.setTextColor(COL_INK);
            retry.setTextSize(14);
            retry.setTypeface(AppTypography.semiBold(host));
            retry.setSwitchPadding(dp(10));
            retry.setMinHeight(dp(48));
            retry.setPadding(dp(3),0,dp(3),0);
            retry.setOnCheckedChangeListener((v,checked) -> {
                if (!binding) apply(timing.withRetry(checked));
            });
            extra.addView(retry);
            label(extra,"Один повтор, если при обычном вызове Gemini окно Google не появилось. На системную кнопку через Shizuku не влияет.",
                    12,COL_SECONDARY,false).setPadding(dp(3),0,dp(3),dp(8));
            add(extra, Field.RETRY, "До повтора");
        }
        label(body,"Изменения действуют со следующего жеста. Профиль телефона не перезапишет ручные значения.",
                12,COL_SECONDARY,false).setPadding(0,dp(10),0,dp(14));

        LinearLayout liveBox = group(card);
        liveBox.setPadding(dp(12),dp(9),dp(12),dp(10));
        live = label(liveBox,"",13,COL_CYAN_ICE,true);
        sampleText = label(liveBox,"",12,COL_SECONDARY,false);
        sampleText.setPadding(0,dp(3),0,0);
        live.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout buttons = box(false);
        buttons.setPadding(0,dp(12),0,0);
        TextView reset = GeminiDoctorDialog.makePill(host,density,tr("Сбросить"),false);
        reset.setOnClickListener(v -> choose(Preset.AUTO));
        buttons.addView(reset,weight(1f,0));
        TextView done = GeminiDoctorDialog.makePill(host,density,tr("Готово"),true);
        done.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(done,weight(1f,10));
        card.addView(buttons);
        dialog.setContentView(card);
        dialog.setOnDismissListener(d -> {
            live.removeCallbacks(refresh);
            OemDriverRegistry.removeConfigUpdateListener(listener);
        });
        bind();
        L10n.show(dialog);
        android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
        w.setLayout(Math.min(dm.widthPixels - dp(20),dp(490)), Math.min((int)(dm.heightPixels*.88f),dp(780)));
        OemDriverRegistry.addConfigUpdateListener(listener);
        refresh.run();
    }

    private final OemDriverRegistry.ConfigUpdateListener listener = ignored -> {
        if (live != null) live.post(this::reload);
    };

    private void reload() {
        if (!dialog.isShowing()) return;
        EffectiveDriverConfig next = OemDriverRegistry.getActiveConfig(host);
        if (!next.driverId.equals(cfg.driverId)) {
            dialog.dismiss();
            changed.run();
            return;
        }
        cfg = next;
        timing = AssistantTiming.read(host,cfg);
        bind();
        changed.run();
    }

    private void choose(Preset p) {
        cfg = OemDriverRegistry.getActiveConfig(host);
        if (!cfg.driverId.equals(timing.driver)) { dialog.dismiss(); changed.run(); return; }
        apply(AssistantTiming.preset(cfg,p));
    }

    private void apply(AssistantTiming next) {
        if (!next.driver.equals(OemDriverRegistry.getActiveConfig(host).driverId)) { reload(); return; }
        next.save(host);
        timing = next;
        bind();
        changed.run();
    }

    private void bind() {
        binding = true;
        Preset selected = null;
        for (Preset p : presets.keySet()) {
            if (AssistantTiming.preset(cfg,p).encode().equals(timing.encode())) selected = p;
        }
        mode.setText(tr(timing.manual ? "Вручную" : "Авто") + "  ·  "
                + tr(timing.manual ? "Сохранено на телефоне" : "Профиль устройства") + "  ·  " + cfg.profileVersion);
        tip.setText(tr(selected == Preset.CLASSIC ? "Паузы OriginOS из 6.9.8. Повторный запрос Google отключён."
                : selected == Preset.QUICK ? "Короткие паузы для быстрого переключения."
                : selected == Preset.STABLE ? "Дайте штатному помощнику больше времени на закрытие."
                : timing.manual ? "Авто вернёт значения профиля устройства."
                : timing.origin ? "При быстром пробуждении OriginOS первая проверка может пройти раньше."
                : "Измените любое значение, чтобы настроить перехват вручную."));
        for (Preset p : presets.keySet()) {
            TextView v = presets.get(p);
            boolean on = p == selected;
            v.setSelected(on);
            v.setTextColor(on ? COL_CYAN_ICE : COL_PLATINUM);
            v.setBackground(round(on ? COL_ACCENT_SOFT : COL_WELL, on ? COL_CYAN_ICE : 0x26FFFFFF,12));
        }
        for (Control c : fields.values()) c.update();
        if (retry != null) {
            retry.setChecked(timing.retry);
            fields.get(Field.RETRY).root.setVisibility(timing.retry ? View.VISIBLE : View.GONE);
        }
        binding = false;
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!dialog.isShowing() || host.isDestroyed()) return;
            AssistantTiming.Sample s = AssistantTiming.latest(timing.driver);
            GeminiPowerService svc = GeminiPowerService.instance;
            String heading, line;
            if (svc == null || !svc.isMasterEnabled()) {
                heading = tr("Проверка недоступна");
                line = tr("Включите KaiAssist и службу жестов в спецвозможностях.");
            } else if (cfg.killSwitchAssistantIntercept) {
                heading = tr("Проверка недоступна");
                line = tr("Перехват отключён в профиле устройства.");
            } else if (s == null) {
                heading = tr("Проверка на телефоне");
                line = tr("Удержите кнопку питания. Здесь появится время до вызова.");
            } else {
                heading = tr("Последний перехват") + "  ·  " + (s.voice ? "Hi Jovi" : tr(s.locked ? "Блокировка" : "Кнопка"));
                line = tr("Задано") + " " + s.requested + " " + tr("мс") + "  ·  "
                        + tr("До вызова") + " " + s.elapsed() + " " + tr("мс");
            }
            if (s != null && !s.voice && svc != null && svc.isMasterEnabled() && !cfg.killSwitchAssistantIntercept) {
                String feedback = svc.lastHoldFeedback();
                if (!feedback.isEmpty()) line += "\n" + tr(feedback);
            }
            if (!heading.contentEquals(live.getText())) live.setText(heading);
            if (!line.contentEquals(sampleText.getText())) sampleText.setText(line);
            live.postDelayed(this,500L);
        }
    };

    private final class Control {
        final Field field;
        final String title;
        final LinearLayout root;
        final TextView value, minus, plus;
        final SeekBar slider;

        Control(LinearLayout parent, Field f, String text) {
            field = f;
            title = tr(text);
            root = box(true);
            parent.addView(root);
            LinearLayout row = box(false);
            root.addView(row);
            TextView desc = label(row,title,14,COL_INK,true);
            desc.setLayoutParams(weight(1f,0));
            minus = adjust(row,"−",-field.step);
            value = label(row,"",14,COL_CYAN_ICE,true);
            value.setMinWidth(dp(68));
            value.setMinHeight(dp(44));
            value.setGravity(Gravity.CENTER);
            value.setOnClickListener(v -> edit(this));
            plus = adjust(row,"+",field.step);
            slider = new SeekBar(host);
            slider.setMin(min(f));
            slider.setMax(f.max);
            slider.setKeyProgressIncrement(f.step);
            slider.setContentDescription(title);
            slider.setProgressTintList(ColorStateList.valueOf(COL_CYAN_ICE));
            slider.setProgressBackgroundTintList(ColorStateList.valueOf(0x36FFFFFF));
            slider.setThumbTintList(ColorStateList.valueOf(COL_CYAN_ICE));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                boolean tracking;
                @Override public void onStartTrackingTouch(SeekBar s) { tracking = true; }
                @Override public void onProgressChanged(SeekBar s,int progress,boolean user) {
                    if (!user || binding) return;
                    number(progress);
                    if (!tracking) apply(timing.with(f,progress));
                }
                @Override public void onStopTrackingTouch(SeekBar s) {
                    tracking = false;
                    if (s.getProgress() != timing.get(f)) apply(timing.with(f,s.getProgress()));
                }
            });
            root.addView(slider,new LinearLayout.LayoutParams(-1,dp(36)));
        }

        TextView adjust(LinearLayout row,String symbol,int step) {
            TextView control = label(row,symbol,20,COL_PLATINUM,true);
            control.setLayoutParams(new LinearLayout.LayoutParams(dp(38),dp(44)));
            control.setGravity(Gravity.CENTER);
            control.setContentDescription(title+" "+symbol+Math.abs(step)+" "+tr("мс"));
            control.setOnClickListener(v -> apply(timing.with(field,timing.get(field)+step)));
            return control;
        }

        void number(int n) {
            String text = n + " " + tr("мс");
            value.setText(text);
            value.setContentDescription(title + " · " + text + " · " + tr("Точный ввод"));
        }

        void update() {
            int n = timing.get(field);
            number(n);
            slider.setProgress(n);
            minus.setEnabled(n > min(field));
            plus.setEnabled(n < field.max);
            minus.setAlpha(minus.isEnabled() ? 1f : .3f);
            plus.setAlpha(plus.isEnabled() ? 1f : .3f);
        }
    }

    private int min(Field field) {
        return field == Field.LOCKED && !timing.origin ? Field.OPEN.min : field.min;
    }

    private void edit(Control c) {
        Field f = c.field;
        String range = min(f) + "–" + f.max + " " + tr("мс");
        EditText input = new EditText(host);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setSingleLine(true);
        input.setText(String.valueOf(timing.get(f)));
        input.setSelectAllOnFocus(true);
        input.setHint(range);
        LinearLayout wrap = box(true);
        wrap.setPadding(dp(24),dp(6),dp(24),0);
        wrap.addView(input);
        AlertDialog form = new AlertDialog.Builder(host,android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(c.title).setMessage(range).setView(wrap)
                .setNegativeButton(tr("Отмена"),null).setPositiveButton(tr("Применить"),null).create();
        form.setOnShowListener(ignored -> {
            View save = form.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                int n;
                try { n = Integer.parseInt(input.getText().toString().trim()); }
                catch (NumberFormatException e) { n = -1; }
                if (n < min(f) || n > f.max) { input.setError(range); return; }
                if (dialog.isShowing()) apply(timing.with(f,n));
                form.dismiss();
            });
            input.setOnEditorActionListener((v,action,e) -> action==EditorInfo.IME_ACTION_DONE && save.performClick());
            input.requestFocus();
        });
        if (form.getWindow() != null) form.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        form.show();
    }

    private void add(LinearLayout parent,Field f,String name) {
        fields.put(f,new Control(parent,f,name));
    }

    private void preset(LinearLayout parent,Preset p,String title) {
        TextView tab = label(parent,title,12,COL_PLATINUM,true);
        tab.setGravity(Gravity.CENTER);
        tab.setMinHeight(dp(46));
        tab.setPadding(dp(2),dp(4),dp(2),dp(4));
        tab.setLayoutParams(weight(p == Preset.STABLE ? 1.24f : 1f,p == Preset.AUTO ? 0 : 5));
        tab.setOnClickListener(v -> choose(p));
        presets.put(p,tab);
    }

    private LinearLayout group(LinearLayout parent) {
        LinearLayout group = box(true);
        group.setPadding(dp(10),dp(5),dp(10),dp(6));
        group.setBackground(round(COL_WELL,0x24FFFFFF,16));
        parent.addView(group);
        return group;
    }

    private GradientDrawable round(int fill,int edge,int corners) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setStroke(dp(1),edge);
        bg.setCornerRadius(dp(corners));
        return bg;
    }

    private int dp(int n) { return Math.round(n*density); }

    private LinearLayout.LayoutParams weight(float w,int start) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-2,w);
        lp.setMarginStart(dp(start));
        return lp;
    }

    private LinearLayout box(boolean vertical) {
        LinearLayout v = new LinearLayout(host);
        v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private TextView label(LinearLayout parent,String text,int size,int color,boolean bold) {
        TextView tv = new TextView(host);
        tv.setText(tr(text));
        tv.setTextSize(size);
        tv.setTextColor(color);
        tv.setTypeface(bold ? AppTypography.semiBold(host) : AppTypography.medium(host));
        parent.addView(tv,new LinearLayout.LayoutParams(parent.getOrientation()==LinearLayout.VERTICAL ? -1 : -2,-2));
        return tv;
    }
}
