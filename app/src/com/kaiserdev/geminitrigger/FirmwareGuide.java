package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Local, user-directed shortcuts. Never changes a permission, default app or battery policy. */
final class FirmwareGuide extends Dialog {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int INK = 0xfff4f7ff, MUTED = 0xffb7c3d9, OK = 0xff73e4bc, WARN = 0xffffc67a;
    private static final String GPT = "com.openai.chatgpt";
    private static final String[] GOOGLE = {"com.google.android.gms", "com.android.vending",
            "com.google.android.gsf", "com.google.android.googlequicksearchbox"};
    private static final String[] NAMES = {"Сервисы Google Play", "Google Play Маркет",
            "Google Services Framework", "Приложение Google"};
    private final Activity host;
    private final PackageManager pm;
    private final float scale;
    private final int accent;
    private final LinearLayout body;
    private final TextView[] tabs = new TextView[3];
    private int tab;
    private String selected;
    private boolean refreshOnReturn;

    static View entry(Activity host) {
        float dp = host.getResources().getDisplayMetrics().density;
        LinearLayout row = ModernShellRenderer.createChromaticSheetNavRow(host, dp,
                EliteUiComponents.ICON_LAYERS, EliteUiComponents.PAL_CYAN,
                "Гид по " + RomProfile.getOsShortLabel(host), "Уведомления, Google и словарь 中文",
                false, v -> {
                    HapticEngine.playClick(host, v);
                    L10n.show(new FirmwareGuide(host));
                });
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                EliteUiComponents.isColorOsSkinActive() ? new int[]{0xff183c40, 0xff101e2b}
                        : new int[]{0xff20355a, 0xff111a30});
        surface.setCornerRadius(dp * 23);
        surface.setStroke(Math.max(1, Math.round(dp * .7f)), 0x426aceff);
        row.setBackground(surface);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = Math.round(12 * dp);
        row.setLayoutParams(lp);
        return row;
    }

    private FirmwareGuide(Activity activity) {
        super(activity);
        host = activity;
        scale = activity.getResources().getDisplayMetrics().density;
        pm = activity.getPackageManager();
        accent = EliteUiComponents.isColorOsSkinActive() ? 0xff88efd0 : 0xffa4caff;
        body = column();
    }

    @Override protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        selected = app(GPT) == null ? host.getPackageName() : GPT;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.72f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout sheet = column();
        sheet.setBackground(box(0xff101725, 26, 0x38547aa1));
        sheet.setPadding(dp(15), dp(12), dp(15), dp(15));
        LinearLayout head = horizontal();
        TextView title = label("Гид по " + RomProfile.getOsShortLabel(host), 18, INK, true);
        head.addView(title, weight());
        TextView close = label("×", 24, MUTED, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Закрыть");
        close.setOnClickListener(v -> dismiss());
        head.addView(close, dp(46), dp(46));
        sheet.addView(head);
        LinearLayout choices = horizontal();
        choices.setPadding(dp(3), dp(3), dp(3), dp(3));
        choices.setBackground(box(0x70040811, 16, 0x20ffffff));
        String[] names = {"Приложения", "Google", "Словарь"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            TextView t = label(names[i], 13, MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(43));
            t.setOnClickListener(v -> {
                hideKeyboard();
                if (tab != index) HapticEngine.playClick(host, v);
                switchPage(index);
            });
            tabs[i] = t;
            choices.addView(t, new LinearLayout.LayoutParams(0, WRAP, i == 0 ? 1.36f : 1f));
        }
        sheet.addView(choices);
        body.setFocusableInTouchMode(true);
        body.setPadding(0, dp(12), 0, 0);
        sheet.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1));
        setContentView(sheet);
        android.util.DisplayMetrics metrics = host.getResources().getDisplayMetrics();
        window.setLayout(Math.min(dp(520), metrics.widthPixels - dp(22)),
                Math.min(dp(750), Math.round(metrics.heightPixels * .86f)));
        switchPage(0);
    }

    private void switchPage(int value) {
        tab = value;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(i == value);
            tabs[i].setTextColor(i == value ? INK : MUTED);
            tabs[i].setBackground(i == value ? box(0xff273b58, 13, 0x444fa3ff) : null);
        }
        body.removeAllViews();
        if (value == 2) {
            dictionary();
            return;
        }
        ScrollView scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = column();
        scroll.addView(content);
        body.addView(scroll, MATCH, MATCH);
        if (value == 0) appSettings(content);
        else google(content);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && refreshOnReturn && isShowing()) {
            refreshOnReturn = false;
            if (tab != 2) switchPage(tab);
        }
    }

    private ApplicationInfo app(String pkg) {
        try {
            return pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return null;
        }
    }

    private String appName(ApplicationInfo info) {
        try {
            String name = info.loadLabel(pm).toString().replace('\n', ' ').trim();
            if (!name.isEmpty()) return name;
        } catch (RuntimeException ignored) {}
        return info.packageName;
    }

    private void appSettings(LinearLayout content) {
        ApplicationInfo info = app(selected);
        if (info == null) {
            selected = host.getPackageName();
            info = host.getApplicationInfo();
        }
        LinearLayout choice = horizontal();
        choice.setGravity(Gravity.CENTER_VERTICAL);
        choice.setPadding(dp(13), dp(13), dp(13), dp(13));
        choice.setBackground(box(0xff1a2841, 18, 0x485486ba));
        ImageView icon = new ImageView(host);
        try { icon.setImageDrawable(info.loadIcon(pm)); } catch (RuntimeException ignored) {}
        choice.addView(icon, dp(38), dp(38));
        LinearLayout about = column();
        about.setPadding(dp(11), 0, dp(6), 0);
        about.addView(label(appName(info), 16, INK, true));
        about.addView(label("Выбрать приложение", 12, accent, false));
        choice.addView(about, weight());
        choice.addView(label("▾", 19, accent, true));
        choice.setOnClickListener(v -> chooseApp(null));
        content.addView(choice);

        String pkg = selected;
        String notification = "Проверьте разрешение и категории";
        if (Build.VERSION.SDK_INT >= 33) {
            boolean allowed = pm.checkPermission("android.permission.POST_NOTIFICATIONS", pkg)
                    == PackageManager.PERMISSION_GRANTED;
            notification = allowed ? "Разрешены · проверить категории" : "Нет разрешения на уведомления";
        }
        LinearLayout group = group(content, "Если сообщения опаздывают");
        action(group, "Уведомления", notification, () -> openAppPage(
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)));
        if (RomProfile.isOriginOs(host) || RomProfile.isColorOs(host)) {
            action(group, "Автозапуск", "Найдите приложение в списке", () -> {
                refreshOnReturn = true;
                RomProfile.openBackgroundPermissions(host, pkg);
            });
        }
        PowerManager power = (PowerManager) host.getSystemService(Context.POWER_SERVICE);
        boolean exempt = power != null && power.isIgnoringBatteryOptimizations(pkg);
        action(group, "Работа в фоне", exempt ? "В исключениях Android · проверить фон"
                : "Проверьте ограничения работы в фоне", () ->
                openAppPage(packagePage("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", pkg)));
        action(group, "Фоновый интернет", "Мобильные данные и экономия трафика",
                () -> openAppPage(packagePage(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, pkg)));
        LinearLayout defaults = group(content, "Как открывается приложение");
        action(defaults, "Ссылки", "Открывать в приложении или браузере",
                () -> openAppPage(packagePage(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkg)));
        if (Build.VERSION.SDK_INT >= 33) {
            action(defaults, "Язык приложения", "Если приложение поддерживает выбор языка",
                    () -> openAppPage(packagePage(Settings.ACTION_APP_LOCALE_SETTINGS, pkg)));
        }
        action(defaults, "О приложении", pkg, () -> openAppPage(details(pkg)));
    }

    private void google(LinearLayout content) {
        ApplicationInfo[] info = new ApplicationInfo[GOOGLE.length];
        int enabled = 0;
        for (int i = 0; i < info.length; i++) {
            info[i] = app(GOOGLE[i]);
            if (info[i] != null && info[i].enabled) enabled++;
        }
        LinearLayout summary = column();
        summary.setPadding(dp(15), dp(13), dp(15), dp(13));
        summary.setBackground(box(0xff1a2841, 18, 0x385486ba));
        summary.addView(label("Включено " + enabled + " из " + GOOGLE.length,
                20, enabled == info.length ? OK : WARN, true));
        TextView detail = label("Проверка компонентов на телефоне. Доступ к сети и вход в аккаунт не проверяются.",
                12.5f, MUTED, false);
        detail.setPadding(0, dp(5), 0, 0);
        summary.addView(detail);
        content.addView(summary);
        LinearLayout components = group(content, "Компоненты Google");
        for (int i = 0; i < info.length; i++) {
            String pkg = GOOGLE[i];
            boolean present = info[i] != null;
            boolean usable = present && info[i].enabled;
            LinearLayout row = row(NAMES[i], null);
            TextView status = label(usable ? "Включено" : present ? "Отключено" : "Не найдено",
                    12, usable ? OK : WARN, false);
            row.addView(status);
            if (present) {
                row.addView(label("  ›", 18, MUTED, true));
                row.setOnClickListener(v -> open(details(pkg)));
            }
            append(components, row);
        }
        LinearLayout shortcuts = group(content, "Настройки системы");
        action(shortcuts, "Аккаунты и синхронизация", "Контакты, почта и календарь",
                () -> open(new Intent(Settings.ACTION_SYNC_SETTINGS)));
        action(shortcuts, "Приложения по умолчанию", "Браузер, телефон и другие приложения",
                () -> open(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)));
        if (enabled < info.length) {
            note(content, "На некоторых прошивках базовые сервисы Google включаются в настройках. В словаре найдите «Google» и скопируйте китайское название для поиска.");
        }
    }

    private Intent packagePage(String action, String pkg) {
        return new Intent(action, Uri.fromParts("package", pkg, null));
    }
    private Intent details(String pkg) {
        return packagePage(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
    }
    private boolean tryStart(Intent intent) {
        try {
            host.startActivity(intent);
            refreshOnReturn = true;
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException | IllegalArgumentException ignored) {
            return false;
        }
    }
    private void open(Intent intent) {
        if (!tryStart(intent)) toast("Эта страница недоступна на вашей прошивке");
    }
    private void openAppPage(Intent intent) {
        if (tryStart(intent)) return;
        if (!Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(intent.getAction()) && tryStart(details(selected))) {
            toast("Открыты общие настройки приложения");
        } else toast("Настройка недоступна на этой прошивке");
    }

    static void pickLauncherActivity(Activity owner, Consumer<android.content.ComponentName> callback) {
        new FirmwareGuide(owner).chooseApp(callback);
    }

    private void chooseApp(Consumer<android.content.ComponentName> shortcut) {
        Dialog selector = new Dialog(host);
        selector.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = selector.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.65f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout layout = column();
        layout.setBackground(box(0xff141e30, 24, 0x487391b3));
        layout.setPadding(dp(15), dp(12), dp(15), dp(12));
        LinearLayout top = horizontal();
        top.addView(label("Выберите приложение", 17, INK, true), weight());
        TextView close = label("×", 24, MUTED, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Закрыть список");
        close.setOnClickListener(v -> selector.dismiss());
        top.addView(close, dp(46), dp(46));
        layout.addView(top);
        EditText search = searchField("Название или пакет");
        layout.addView(search);
        TextView empty = note(layout, "Загружаю список…");
        ListView list = new ListView(host);
        list.setDivider(new ColorDrawable(0x20ffffff));
        list.setDividerHeight(1);
        list.setEmptyView(empty);
        List<AppItem> visible = new ArrayList<>();
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public AppItem getItem(int i) { return visible.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout item = convert == null ? row("", "") : (LinearLayout) convert;
                LinearLayout text = (LinearLayout) item.getChildAt(0);
                ((TextView) text.getChildAt(0)).setText(getItem(i).name);
                ((TextView) text.getChildAt(1)).setText(getItem(i).pkg);
                return item;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, pos, id) -> {
            AppItem item = visible.get(pos);
            selector.dismiss();
            if (shortcut != null) {
                shortcut.accept(new android.content.ComponentName(item.pkg, item.activity));
            } else {
                selected = item.pkg;
                switchPage(0);
            }
        });
        layout.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1));
        selector.setContentView(layout);
        android.util.DisplayMetrics metrics = host.getResources().getDisplayMetrics();
        window.setLayout(Math.min(dp(490), metrics.widthPixels - dp(34)),
                Math.min(dp(640), Math.round(metrics.heightPixels * .76f)));
        L10n.show(selector);
        new Thread(() -> {
            List<AppItem> entries = new ArrayList<>();
            HashSet<String> seen = new HashSet<>();
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            try {
                for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
                    if (r.activityInfo == null || r.activityInfo.applicationInfo == null) continue;
                    ApplicationInfo ai = r.activityInfo.applicationInfo;
                    if (shortcut != null) {
                        if (!r.activityInfo.exported) continue;
                        String id = ai.packageName + "/" + r.activityInfo.name;
                        if (seen.add(id)) entries.add(new AppItem(r.loadLabel(pm).toString(),
                                ai.packageName, r.activityInfo.name));
                    } else if (seen.add(ai.packageName)) {
                        entries.add(new AppItem(appName(ai), ai.packageName, null));
                    }
                }
                Collator collator = Collator.getInstance(Locale.getDefault());
                entries.sort((a,b) -> collator.compare(a.name, b.name));
            } catch (RuntimeException ignored) {
                // Some ROMs limit launcher queries. Still allow the host app to be selected.
            }
            if (shortcut == null && seen.add(host.getPackageName())) {
                entries.add(0, new AppItem("KaiAssist", host.getPackageName(), null));
            }
            host.runOnUiThread(() -> {
                if (!selector.isShowing() || host.isFinishing() || host.isDestroyed()) return;
                empty.setText("Приложение не найдено");
                filter(search, value -> {
                    String q = value.toLowerCase(Locale.ROOT);
                    visible.clear();
                    for (AppItem item : entries) if (item.key.contains(q)) visible.add(item);
                    adapter.notifyDataSetChanged();
                    list.setSelection(0);
                });
            });
        }, "FirmwareGuideApps").start();
    }

    private static final class AppItem {
        final String name, pkg, activity, key;
        AppItem(String name, String pkg, String activity) {
            this.activity = activity;
            this.name = name;
            this.pkg = pkg;
            key = (name + " " + pkg).toLowerCase(Locale.ROOT);
        }
    }

    private void dictionary() {
        EditText search = searchField("Например, автозапуск или 自启动");
        body.addView(search);
        LinearLayout tools = horizontal();
        TextView caption = label("Нажмите на строку, чтобы скопировать китайское название.", 12, MUTED, false);
        tools.addView(caption, weight());
        TextView settings = label("Настройки ↗", 13, accent, true);
        settings.setMinHeight(dp(48));
        settings.setGravity(Gravity.CENTER);
        settings.setPadding(dp(9), 0, dp(2), 0);
        settings.setOnClickListener(v -> open(new Intent(Settings.ACTION_SETTINGS)));
        tools.addView(settings);
        tools.setPadding(0, dp(4), 0, dp(4));
        body.addView(tools);
        ScrollView scroll = new ScrollView(host);
        LinearLayout results = column();
        scroll.addView(results);
        body.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        filter(search, value -> {
            caption.setText("Нажмите на строку, чтобы скопировать китайское название.");
            results.removeAllViews();
            scroll.scrollTo(0, 0);
            for (FirmwareTerms term : FirmwareTerms.search(value)) {
                LinearLayout row = row(term.ru, null);
                TextView zh = label(term.zh, 14, accent, false);
                zh.setMaxWidth(dp(124));
                zh.setTypeface(android.graphics.Typeface.DEFAULT);
                row.addView(zh);
                row.setOnClickListener(v -> {
                    ClipboardManager cb = (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cb == null) return;
                    cb.setPrimaryClip(ClipData.newPlainText("KaiAssist", term.zh));
                    HapticEngine.playClick(host, v);
                    caption.setText("Скопировано  ·  " + term.zh);
                    caption.announceForAccessibility(caption.getText());
                    hideKeyboard();
                });
                append(results, row);
            }
            if (results.getChildCount() == 0) note(results, "Совпадений нет. Попробуйте одно слово.");
        });
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(body.getWindowToken(), 0);
        body.requestFocus();
    }
    private EditText searchField(String hint) {
        EditText field = new EditText(host);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setTextSize(14);
        field.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(120) });
        field.setTypeface(AppTypography.medium(host));
        field.setSingleLine(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setBackground(box(0x66050812, 14, 0x50568bc7));
        field.setPadding(dp(12), dp(11), dp(12), dp(11));
        field.setMinHeight(dp(48));
        return field;
    }
    private void filter(EditText field, Consumer<String> callback) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { callback.accept(s.toString().trim()); }
        });
        callback.accept(field.getText().toString().trim());
    }
    private LinearLayout group(LinearLayout parent, String title) {
        TextView heading = label(title, 13, MUTED, true);
        heading.setPadding(dp(3), dp(16), 0, dp(7));
        parent.addView(heading);
        LinearLayout group = column();
        group.setBackground(box(0x80090e19, 17, 0x22b3cfff));
        parent.addView(group);
        return group;
    }
    private void action(LinearLayout group, String title, String sub, Runnable callback) {
        LinearLayout row = row(title, sub);
        row.setOnClickListener(v -> callback.run());
        row.addView(label("›", 20, MUTED, true));
        append(group, row);
    }
    private void append(LinearLayout group, LinearLayout row) {
        if (group.getChildCount() > 0) {
            View hairline = new View(host);
            hairline.setBackgroundColor(0x20d3e2ff);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, 1);
            lp.setMargins(dp(12), 0, dp(12), 0);
            group.addView(hairline, lp);
        }
        group.addView(row);
    }
    private LinearLayout row(String title, String sub) {
        LinearLayout row = horizontal();
        row.setMinimumHeight(dp(51));
        row.setPadding(dp(13), dp(11), dp(13), dp(11));
        LinearLayout text = column();
        text.setPadding(0, 0, dp(7), 0);
        text.addView(label(title, 14, INK, true));
        if (sub != null) {
            TextView subtitle = label(sub, 12, MUTED, false);
            subtitle.setPadding(0, dp(3), 0, 0);
            text.addView(subtitle);
        }
        row.addView(text, weight());
        return row;
    }
    private TextView note(LinearLayout parent, String text) {
        TextView t = label(text, 13, MUTED, false);
        t.setPadding(dp(3), dp(13), dp(3), dp(5));
        parent.addView(t);
        return t;
    }
    private TextView label(String text, float sp, int color, boolean strong) {
        TextView t = new TextView(host);
        t.setTypeface(strong ? AppTypography.semiBold(host) : AppTypography.medium(host));
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setText(text);
        return t;
    }
    private GradientDrawable box(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radius));
        d.setColor(fill);
        d.setStroke(Math.max(1, Math.round(scale * .6f)), stroke);
        return d;
    }
    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(host);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(host);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
    private int dp(int value) { return Math.round(value * scale); }
    private void toast(String message) { L10n.makeToast(host, message, Toast.LENGTH_SHORT).show(); }
}
