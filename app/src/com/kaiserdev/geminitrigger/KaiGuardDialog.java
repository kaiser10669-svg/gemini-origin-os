package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import static com.kaiserdev.geminitrigger.EliteUiComponents.*;

final class KaiGuardDialog {
    private final Activity host;
    private final float scale;
    private final Dialog dialog;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::refresh;
    private TextView state, hint, history, alerts, notifyButton, version, previous, originHint;
    private TextView voiceState, testVoice, voiceSettings;
    private LinearLayout voiceBox;
    private boolean updating;
    private String centerVersion = "";
    private String centerDate = "";
    private String centerBefore = "";

    static void show(Activity host) {
        if (!host.isFinishing() && !host.isDestroyed()) new KaiGuardDialog(host).open();
    }

    private KaiGuardDialog(Activity activity) {
        host = activity;
        scale = activity.getResources().getDisplayMetrics().density;
        dialog = new Dialog(activity) {
            @Override public void onWindowFocusChanged(boolean focused) {
                super.onWindowFocusChanged(focused);
                ui.removeCallbacks(tick);
                if (focused && state != null) refresh();
            }
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    private int dp(int value) { return Math.round(value * scale); }
    private static String tr(String text) { return L10n.tr(text); }

    private LinearLayout group(LinearLayout parent) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        if (parent != null) {
            box.setPadding(dp(14), dp(12), dp(14), dp(12));
            box.setBackground(new MachinedGlassDrawable(scale, 16f, COL_WELL, COL_WELL,
                    0x22FFFFFF, 0x12FFFFFF, 0x06FFFFFF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(10);
            parent.addView(box, lp);
        }
        return box;
    }

    private TextView text(LinearLayout box, String content, float size, int color, boolean bold) {
        TextView view = new TextView(host);
        view.setText(tr(content));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(bold ? AppTypography.semiBold(host) : AppTypography.regular(host));
        view.setPadding(0, dp(2), 0, dp(3));
        view.setSaveEnabled(false);
        box.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private TextView button(LinearLayout box, String label, boolean primary, Runnable click) {
        TextView view = GeminiDoctorDialog.makePill(host, scale, tr(label), primary);
        view.setMinHeight(dp(46));
        view.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        box.addView(view, lp);
        return view;
    }

    private void open() {
        Window w = dialog.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.70f);
        LinearLayout wrap = group(null);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout card = group(null);
        card.setBackground(new MachinedGlassDrawable(scale, 24f, COL_SOLID_SURFACE_TOP,
                COL_SOLID_SURFACE_BOT, COL_RIM_ACCENT, 0x22FFFFFF, 0x0CFFFFFF));
        card.setPadding(dp(16), dp(14), dp(16), dp(12));
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -1));
        text(card, "KaiGuard", 22, COL_INK, true).setAccessibilityHeading(true);
        text(card, "Служба жестов  ·  Только на телефоне", 12, COL_CYAN_ICE, false)
                .setPadding(0, 0, 0, dp(14));
        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = group(null);
        scroll.addView(body);
        card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout top = group(body);
        state = text(top, "", 16, COL_INK, true);
        hint = text(top, "", 13, COL_SECONDARY, false);
        hint.setMinLines(2);
        button(top, "Доступ KaiAssist", true, this::accessibility);
        button(top, "Проверить службу", false, () -> LocalServiceDialog.show(host));

        LinearLayout monitor = group(body);
        Switch toggle = new Switch(host);
        toggle.setText(tr("Следить за отключением"));
        toggle.setTypeface(AppTypography.medium(host));
        toggle.setTextSize(15);
        toggle.setTextColor(COL_INK);
        toggle.setSwitchPadding(dp(8));
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setMinHeight(dp(44));
        toggle.setChecked(KaiGuard.wanted(host));
        monitor.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        alerts = text(monitor, "", 13, COL_SECONDARY, false);
        notifyButton = button(monitor, "Настройки уведомлений", false, () -> {
            try {
                host.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName()));
            } catch (RuntimeException e) { unavailable(); }
        });
        toggle.setOnCheckedChangeListener((v, on) -> {
            if (updating) return;
            KaiGuard.enable(host, on);
            if (on && !KaiGuard.observing()) {
                updating = true;
                toggle.setChecked(false);
                updating = false;
                toast("Android не разрешил наблюдение. Проверьте службу вручную.");
            }
            refresh();
        });

        voiceBox = group(body);
        text(voiceBox, "Голосовая панель Gemini", 15, COL_INK, true);
        voiceState = text(voiceBox, "", 13, COL_SECONDARY, false);
        testVoice = button(voiceBox, "Проверить Gemini", false, () -> {
            if (!KaiGuard.observing() || !GoogleAssistPanel.selected(host)
                    || !KaiGuard.canCheck(GestureSetupCheck.read(host), GeminiPowerService.isMasterEnabled(host))) {
                refresh();
                return;
            }
            GeminiPowerService.launchCheckedGemini(host, "doctor");
        });
        voiceSettings = button(voiceBox, "Настройки ассистента", true, () -> {
            try { host.startActivity(KaiGuard.assistantSettings(host)); }
            catch (RuntimeException failure) { unavailable(); }
        });

        PackageInfo pc = KaiGuard.center(host);
        if (pc != null || RomProfile.isOriginOs(host)) {
            LinearLayout center = group(body);
            text(center, "Диагностика OriginOS", 14, COL_INK, true);
            originHint = text(center, "", 13, COL_SECONDARY, false);
            text(center, "Центр безопасности vivo", 13, COL_INK, true).setPadding(0, dp(9), 0, dp(2));
            version = text(center, "", 13, COL_SECONDARY, false);
            previous = text(center, "", 13, COL_CYAN_ICE, false);
            if (pc != null) {
                centerVersion = pc.versionName != null ? pc.versionName : Long.toString(pc.getLongVersionCode());
                if (KaiGuard.plausibleCenterDate(pc.lastUpdateTime, System.currentTimeMillis())) {
                    centerDate = date(pc.lastUpdateTime);
                }
                centerBefore = KaiGuard.rememberVersion(host, centerVersion);
            }
            renderVersion();
        }
        LinearLayout recent = group(body);
        text(recent, "Последнее отключение", 14, COL_INK, true);
        history = text(recent, "", 13, COL_SECONDARY, false);
        button(recent, "Скопировать сводку", false, this::copy);
        button(recent, "Очистить историю KaiGuard", false, () -> {
            KaiGuard.clearHistory(host);
            centerBefore = "";
            renderVersion();
            refresh();
        });
        button(card, "Закрыть", false, dialog::dismiss);
        dialog.setContentView(wrap);
        dialog.setOnDismissListener(d -> ui.removeCallbacks(tick));
        L10n.show(dialog);
        w.setLayout(Math.min(host.getResources().getDisplayMetrics().widthPixels, dp(510)),
                Math.min(Math.round(host.getResources().getDisplayMetrics().heightPixels * .88f), dp(785)));
        refresh();
    }

    private void accessibility() {
        GestureSetupCheck.watchSettings(host);
        Intent target = KaiGuard.accessSettings(host, true);
        try {
            host.startActivity(target);
        } catch (RuntimeException e) {
            if (Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(target.getAction())) {
                unavailable();
                return;
            }
            try { host.startActivity(KaiGuard.accessSettings(host, false)); }
            catch (RuntimeException noSettings) { unavailable(); }
        }
    }

    private void toast(String message) { Toast.makeText(host, tr(message), Toast.LENGTH_SHORT).show(); }
    private void unavailable() { toast("Не удалось открыть настройки"); }
    private static String date(long at) {
        return new SimpleDateFormat("dd.MM.yyyy  HH:mm:ss", Locale.ROOT).format(new Date(at));
    }

    private void renderVersion() {
        if (version == null) return;
        version.setText(centerVersion.isEmpty() ? tr("Версия недоступна") : centerVersion
                + (centerDate.isEmpty() ? "" : "\n" + tr("Обновлён") + "  " + centerDate));
        previous.setVisibility(centerBefore.isEmpty() ? View.GONE : View.VISIBLE);
        if (!centerBefore.isEmpty()) previous.setText(tr("Предыдущая версия") + "  " + centerBefore);
    }

    private String historyText() {
        SharedPreferences p = KaiGuard.prefs(host);
        long off = p.getLong("lost", 0), on = p.getLong("restored", 0);
        if (off <= 0) return tr("Отключений пока не зафиксировано.");
        return tr("Обнаружено") + "  " + date(off) + "\n" + tr(p.getInt("kind", 0) == KaiGuard.Watch.EMPTY
                ? "Список включённых служб опустел." : "KaiAssist исчез из списка включённых служб.")
                + (p.getBoolean("early", false) ? "\n" + tr("Доступ пропал в первые 10 секунд после включения.") : "")
                + (on > 0 ? "\n" + tr("Включено снова") + "  " + date(on) : "");
    }

    private String originText(GestureSetupCheck.State s, boolean master) {
        if (!master) return tr("Наблюдение приостановлено вместе с жестами.");
        if (!s.readable || s.global < 0) return tr(GestureSetupCheck.hint("unknown"));
        if (s.listed && !s.bound && s.global == 1) {
            return tr("Доступ сохранён. Android пока не подключил службу. Через несколько секунд нажмите «Проверить службу».");
        }
        SharedPreferences p = KaiGuard.prefs(host);
        if (p.getInt("kind", 0) == KaiGuard.Watch.EMPTY) {
            return tr("При последнем отключении исчезли сразу несколько служб. Проверьте их переключатели в спецвозможностях. Причина сброса неизвестна.");
        }
        if (p.getBoolean("early", false)) {
            return tr("Доступ быстро отключился. Если вы не меняли переключатель, скопируйте сводку для поддержки vivo.");
        }
        return tr("Если жесты перестали работать после обновления, сравните версии Центра безопасности. Совпадение по времени не устанавливает причину.");
    }

    private void copy() {
        GestureSetupCheck.State s = GestureSetupCheck.read(host);
        boolean master = GeminiPowerService.isMasterEnabled(host);
        long remaining = KaiGuard.canCheck(s, master) ? KaiGuard.remainingMs() : -1;
        String report = "KaiGuard · " + AppUpdateManager.getCurrentVersionName(host)
                + "\nAndroid " + android.os.Build.VERSION.RELEASE + " · " + android.os.Build.MODEL
                + "\nSwitch=" + s.status() + " · master=" + master
                + " · observer=" + KaiGuard.observing()
                + "\n" + KaiGuard.voiceSummary()
                + " · check10s=" + (remaining == 0 ? "stable" : remaining > 0 ? "checking" : "pending")
                + (centerVersion.isEmpty() ? "" : "\nvivo SafeCenter " + centerVersion
                        + (centerDate.isEmpty() ? "" : " · " + centerDate))
                + "\n" + historyText();
        toast(SettingsBackupHelper.copyToClipboard(host, "KaiGuard", report)
                ? "Сводка скопирована" : "Не удалось скопировать");
    }

    private void renderVoice(boolean ready) {
        voiceBox.setVisibility(ready && KaiGuard.observing() ? View.VISIBLE : View.GONE);
        if (voiceBox.getVisibility() != View.VISIBLE) return;
        boolean selected = GoogleAssistPanel.selected(host);
        GeminiRecovery.Result result = KaiGuard.voiceResult();
        boolean suggest = result == GeminiRecovery.Result.SUGGEST;
        String message;
        if (!selected) message = "В Android не подтверждён выбор Google. KaiGuard не меняет ассистента.";
        else if (suggest) message = "Два вызова без ответа. Если хотите переподключить Google, выберите «Нет» в настройках ассистента, затем снова Google.";
        else if (result == GeminiRecovery.Result.MISSED) message = "Панель не появилась. Попробуйте вызвать Gemini ещё раз.";
        else if (result == GeminiRecovery.Result.PANEL) message = KaiGuard.voiceMonitor().repeated()
                ? "Панель Gemini появилась после повтора." : "Панель Gemini открылась.";
        else if (result == GeminiRecovery.Result.AUDIO_ONLY) message = "Микрофон был активен. Появление панели не подтверждено.";
        else message = "При пропуске KaiGuard может повторить вызов один раз. После двух неудач за 5 минут он предложит переподключить Google.";
        update(voiceState, tr(message));
        voiceState.setTextColor(!selected || suggest ? COL_LED_AMBER : COL_SECONDARY);
        testVoice.setVisibility(selected ? View.VISIBLE : View.GONE);
        voiceSettings.setVisibility(!selected || suggest ? View.VISIBLE : View.GONE);
    }

    private void refresh() {
        ui.removeCallbacks(tick);
        if (!dialog.isShowing() || host.isFinishing() || host.isDestroyed()) return;
        if (dialog.getWindow() != null) {
            GestureSetupCheck.State s = GestureSetupCheck.read(host);
            boolean master = GeminiPowerService.isMasterEnabled(host);
            boolean ready = KaiGuard.canCheck(s, master);
            renderVoice(ready);
            long remaining = ready ? KaiGuard.remainingMs() : -1;
            String code = GestureSetupCheck.result(s);
            String title = !master ? "Жесты на паузе" : remaining > 0 ? "Проверяем связь со службой…"
                    : remaining == 0 ? "Связь стабильна" : ready ? "Служба подключена" : !s.readable || s.global < 0
                    ? "Статус недоступен" : s.listed ? "Нет связи со службой" : "Служба выключена";
            update(state, tr(title));
            state.setTextColor(remaining > 0 ? COL_CYAN_ICE : ready ? COL_LED_GREEN : COL_LED_AMBER);
            update(hint, !master ? tr("Включите «Жесты KaiAssist» на главной.")
                    : remaining > 0 ? String.format(Locale.ROOT, tr("До конца проверки %d с"), (remaining + 999) / 1000)
                    : remaining == 0 ? tr("За 10 секунд связь не прерывалась. Проверьте жесты на рабочем столе.")
                    : ready ? tr("Проверьте, получает ли KaiAssist события Android.")
                    : s.readable && !s.listed && s.global >= 0
                    ? tr("Если вы отключили службу сами, ничего делать не нужно. Чтобы вернуть жесты, нажмите «Доступ KaiAssist».")
                    : tr(GestureSetupCheck.hint(s.global < 0 ? "unknown" : code)));
            if (originHint != null) update(originHint, originText(s, master));
            boolean on = KaiGuard.wanted(host);
            boolean blocked = on && !KaiGuard.canNotify(host);
            update(alerts, tr(!on ? "Проверять службу жестов и запуск Gemini. При сбое KaiGuard подскажет, что делать."
                    : !KaiGuard.observing() ? "Android не разрешил наблюдение. Проверьте службу вручную."
                    : !master ? "Наблюдение приостановлено вместе с жестами."
                    : blocked ? "Уведомления отключены. События видны только здесь."
                    : "KaiGuard попытается восстановить жесты, пока служба подключена. Если доступ отключён, верните его вручную."));
            notifyButton.setVisibility(blocked ? View.VISIBLE : View.GONE);
            update(history, historyText());
        }
        if (dialog.getWindow() != null && dialog.getWindow().getDecorView().hasWindowFocus()) {
            long left = KaiGuard.remainingMs();
            ui.postDelayed(tick, left > 0 ? Math.max(100L, Math.min(1000L, left)) : 1200L);
        }
    }

    private void update(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }
}
