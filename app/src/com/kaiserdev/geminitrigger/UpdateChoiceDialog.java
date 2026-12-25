package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Inline details are bundled with the app and require no network request. */
final class UpdateChoiceDialog {
    private final Activity host;
    private final boolean on;
    private final boolean en = L10n.isEnglish();
    private final float density;

    UpdateChoiceDialog(Activity host, boolean on) {
        this.host = host;
        this.on = on;
        density = host.getResources().getDisplayMetrics().density;
    }

    private int dp(int value) { return Math.round(density * value); }

    private TextView text(String ru, String english, float size, int color, boolean strong) {
        TextView view = new TextView(host);
        view.setText(en ? english : ru);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(strong ? AppTypography.semiBold(host) : AppTypography.regular(host));
        view.setLineSpacing(dp(2), 1f);
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView button(String ru, String english, int fill, int ink) {
        TextView btn = text(ru, english, 14f, ink, true);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(48));
        btn.setPadding(dp(6),dp(10),dp(6),dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(fill);
        btn.setBackground(bg);
        btn.setClickable(true);
        EliteUiComponents.attachPressPhysics(btn, .97f);
        return btn;
    }

    void show(Runnable confirm, Runnable decline) {
        Dialog dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.65f);
        ScrollView scroll = new ScrollView(host);
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20),dp(20),dp(20),dp(18));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                density, 24f, 0xff141d2e, 0xff0d121f, 0x508ab4f8, 0x22ffffff, 0x18ffffff));
        LinearLayout header = new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(new EliteUiComponents.MonochromeIconWell(host, EliteUiComponents.ICON_DOWNLOAD_UPDATE,36,true));
        TextView title = text(on ? "Отключить обновления?" : "Обновления KaiAssist",
                on ? "Turn off updates?" : "KaiAssist updates", 18, 0xfff5f8ff, true);
        title.setPadding(dp(11),0,0,0);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0,-2,1));
        card.addView(header);
        TextView intro = text(on
                ? "KaiAssist перестанет проверять обновления и получать новости и профили совместимости."
                : "Разрешить фоновую проверку обновлений, новостей и профилей совместимости?",
                on ? "KaiAssist will stop checking for updates and getting news and compatibility profiles."
                : "Allow KaiAssist to check for new versions, news and compatibility profiles in the background?",
                15,0xffe6ebf7,false);
        intro.setPadding(0,dp(16),0,dp(9));
        card.addView(intro);
        TextView hint = text(on
                ? "Ваши настройки сохранятся. Включить обновления снова можно в любой момент."
                : "Приложение обновляется только по вашему выбору. Локальные функции работают в любом случае.",
                on ? "Your settings will be kept. You can turn updates back on at any time."
                : "APK downloads start only when you tap Update. Local features work either way.",
                13,0xffb2bfd7,false);
        card.addView(hint);
        if (!on) {
            LinearLayout toggle = new LinearLayout(host);
            toggle.setMinimumHeight(dp(48));
            toggle.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text("Что передаётся?", "What is sent?",14,0xffa6c8ff,true);
            TextView arrow = text("+","+",20,0xffa6c8ff,false);
            toggle.addView(label, new LinearLayout.LayoutParams(0,-2,1));
            toggle.addView(arrow);
            card.addView(toggle);
            TextView details = text(
                    "При подключении KAI Studio и хостингу видны те же данные, что и при открытии сайта. Это IP-адрес, время, путь запроса и служебные заголовки. Они могут попасть в технические журналы. В запросах нет ID установки, статистики и текстов уведомлений.\n\nВаш выбор хранится на телефоне. Изменить его можно в «Система → Приватность и разрешения → Обновления и профили».",
                    "As when opening a website, KAI Studio and its host can see the IP address, time, request path and technical headers. These may appear in server logs. Requests do not include an installation ID, usage statistics or notification texts.\n\nYour choice stays on your device. Change it in System → Privacy and permissions → Updates and profiles.",
                    13,0xffc7d2e8,false);
            details.setVisibility(View.GONE);
            details.setPadding(0,0,0,dp(10));
            card.addView(details);
            toggle.setContentDescription(label.getText());
            toggle.setStateDescription(en ? "Collapsed" : "Свёрнуто");
            toggle.setOnClickListener(v -> {
                boolean expand = details.getVisibility() != View.VISIBLE;
                details.setVisibility(expand ? View.VISIBLE : View.GONE);
                arrow.setText(expand ? "−" : "+");
                toggle.setStateDescription(expand ? (en ? "Expanded" : "Развёрнуто")
                        : (en ? "Collapsed" : "Свёрнуто"));
            });
        }
        LinearLayout actions = new LinearLayout(host);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0,dp(on ? 20 : 6),0,0);
        TextView skip = button(on ? "Отмена" : "Не включать", on ? "Cancel" : "Keep off",
                0xff243048,0xffeef3ff);
        TextView yes = button(on ? "Отключить" : "Разрешить", on ? "Turn off" : "Allow",
                0xffc6dbff,0xff0c2348);
        actions.addView(skip, new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-2,1);
        lp.leftMargin = dp(10);
        actions.addView(yes,lp);
        card.addView(actions);
        scroll.addView(card);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> decline.run());
        skip.setOnClickListener(v -> { dialog.dismiss(); decline.run(); });
        yes.setOnClickListener(v -> { dialog.dismiss(); confirm.run(); });
        dialog.show();
        int width = host.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        window.setLayout(Math.min(dp(436), width - dp(32)), -2);
    }
}
