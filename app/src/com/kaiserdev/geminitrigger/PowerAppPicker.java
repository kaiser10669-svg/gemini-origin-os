package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/** Only launcher entries of the current Android user are eligible, including aliases. */
final class PowerAppPicker {
    private static Intent launcher() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    }

    static String targetKey(boolean hold) {
        return hold ? GeminiPowerService.PREF_HOLD_APP : GeminiPowerService.PREF_POWER_APP;
    }

    private static ComponentName selected(Context c, boolean hold) {
        return ComponentName.unflattenFromString(GeminiPowerService.getPrefString(c, targetKey(hold), ""));
    }

    static ComponentName panelTarget(Context c) {
        ComponentName name = selected(c, true);
        return name != null && GoogleAssistPanel.official(name.getPackageName()) ? name : null;
    }

    private static boolean eligible(Context c, ActivityInfo a) {
        return a != null && a.exported && a.enabled && a.applicationInfo.enabled
                && (a.permission == null || c.checkSelfPermission(a.permission) == PackageManager.PERMISSION_GRANTED);
    }

    private static ResolveInfo resolve(Context c, ComponentName component) {
        if (component == null) return null;
        for (ResolveInfo ri : c.getPackageManager().queryIntentActivities(
                launcher().setPackage(component.getPackageName()), 0)) {
            ActivityInfo a = ri.activityInfo;
            if (eligible(c, a) && component.equals(new ComponentName(a.packageName, a.name))) return ri;
        }
        return null;
    }

    static String label(Context c) { return label(c, false); }

    static String label(Context c, boolean hold) {
        return label(c, targetKey(hold));
    }

    static String label(Context c, String key) {
        try {
            ResolveInfo ri = resolve(c, ComponentName.unflattenFromString(GeminiPowerService.getPrefString(c, key, "")));
            if (ri != null) return ri.loadLabel(c.getPackageManager()).toString();
        } catch (RuntimeException ignored) {}
        return L10n.tr("Выберите приложение заново");
    }

    // Explicit alternative to the VIS route. A dispatch is not proof of a Gemini window.
    static void launchGoogleVoice(Context c) {
        if (!PowerUnlockActivity.ready(c)) return;
        Intent request = new Intent(Intent.ACTION_VOICE_COMMAND)
                .setPackage(GoogleVoiceSessionHelper.GSA_PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(request);
            GeminiPowerService.performHaptic(c);
        } catch (RuntimeException unavailable) {
            Toast.makeText(c, L10n.tr("Google не принимает голосовую команду. Выберите «Открыть приложение» в настройках удержания питания."),
                    Toast.LENGTH_LONG).show();
        }
    }

    static ComponentName launch(Context c, boolean hold, boolean mic) {
        return launch(c, targetKey(hold), hold, mic);
    }

    static void launchEdge(Context c, String key) {
        launch(c, key, false, false);
    }

    private static ComponentName launch(Context c, String key, boolean hold, boolean mic) {
        try {
            ComponentName name = ComponentName.unflattenFromString(GeminiPowerService.getPrefString(c, key, ""));
            ResolveInfo ri = resolve(c, name);
            if (ri != null && (!mic || (hold && !GoogleAssistPanel.official(name.getPackageName())
                    && new Entry(ri, c.getPackageManager()).supportsMic()))
                    && PowerUnlockActivity.ready(c)) {
                c.startActivity(Intent.makeMainActivity(name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
                GeminiPowerService.performHaptic(c);
                return name;
            }
        } catch (RuntimeException ignored) {}
        Toast.makeText(c, L10n.tr("Приложение недоступно. Выберите другое в разделе «Жесты»."),
                Toast.LENGTH_LONG).show();
        return null;
    }

    private static final class Entry {
        final String label;
        final ComponentName component;
        boolean supportsMic() {
            return AppMicPolicy.eligible(component.getPackageName(), label);
        }
        Entry(ResolveInfo ri, PackageManager pm) {
            component = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
            CharSequence name = ri.loadLabel(pm);
            label = name == null ? component.getPackageName() : name.toString().trim();
        }
    }

    static void show(Activity a, boolean hold, boolean mic, Runnable saved) {
        if (mic && !hold) return;
        show(a, targetKey(hold), hold ? GeminiPowerService.PREF_POWER_HOLD_ACTION
                : GeminiPowerService.PREF_WALLET_ACTION, mic, saved);
    }

    static void show(Activity a, String target, String actionPref, boolean mic, Runnable saved) {
        Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        int unit = Math.round(a.getResources().getDisplayMetrics().density * 4f);
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(5*unit, 4*unit, 5*unit, 2*unit);
        panel.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                a.getResources().getDisplayMetrics().density, 20f, EliteUiComponents.COL_SOLID_SURFACE_TOP,
                EliteUiComponents.COL_SOLID_SURFACE_BOT, EliteUiComponents.COL_RIM_ACCENT, 0x22FFFFFF, 0x0EFFFFFF));
        TextView title = new TextView(a);
        title.setText(L10n.tr(mic ? "Gemini с микрофоном" : "Открыть приложение"));
        title.setTextSize(18);
        title.setTypeface(AppTypography.semiBold(a));
        title.setTextColor(EliteUiComponents.COL_INK);
        panel.addView(title);
        TextView hint = new TextView(a);
        hint.setText(mic
                ? L10n.tr("Выберите Gemini от Google для голосовой панели. Нужен помощник Google по умолчанию. При подключённом Shizuku используется системная кнопка ассистента.")
                : L10n.tr("Если телефон заблокирован, сначала понадобится разблокировка."));
        hint.setTextColor(EliteUiComponents.COL_SECONDARY);
        hint.setPadding(0, 2*unit, 0, 2*unit);
        panel.addView(hint);
        EditText search = new EditText(a);
        search.setSingleLine();
        search.setHint(L10n.tr("Поиск по названию или пакету"));
        search.setHintTextColor(EliteUiComponents.COL_SECONDARY);
        search.setTextColor(EliteUiComponents.COL_INK);
        search.setTextSize(15);
        panel.addView(search);
        ListView list = new ListView(a);
        panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView status = new TextView(a);
        status.setText(L10n.tr("Загрузка приложений…"));
        status.setGravity(Gravity.CENTER);
        status.setTextColor(EliteUiComponents.COL_SECONDARY);
        panel.addView(status, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setEmptyView(status);
        ComponentName current = ComponentName.unflattenFromString(GeminiPowerService.getPrefString(a, target, ""));
        ArrayList<Entry> entries = new ArrayList<>();
        ArrayList<Entry> visible = new ArrayList<>();
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public Entry getItem(int position) { return visible.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                Entry e = getItem(position);
                TextView row = recycled == null ? new TextView(a) : (TextView) recycled;
                row.setPadding(unit, 3*unit, unit, 3*unit);
                row.setTextSize(16);
                row.setTypeface(AppTypography.medium(a));
                boolean active = e.component.equals(current);
                row.setTextColor(active ? EliteUiComponents.COL_CYAN_ICE : EliteUiComponents.COL_INK);
                String name = (active ? "✓  " : "") + e.label;
                if (mic) name += " · " + L10n.tr(GoogleAssistPanel.official(e.component.getPackageName())
                        ? "Системная панель" : "Микрофон в чате");
                android.text.SpannableString text = new android.text.SpannableString(name + "\n" + e.component.getPackageName());
                text.setSpan(new android.text.style.RelativeSizeSpan(0.78f), name.length()+1, text.length(), 0);
                text.setSpan(new android.text.style.ForegroundColorSpan(EliteUiComponents.COL_SECONDARY),
                        name.length()+1, text.length(), 0);
                row.setText(text);
                return row;
            }
        };
        list.setAdapter(adapter);
        Runnable filter = () -> {
            String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            visible.clear();
            for (Entry e : entries) if (e.label.toLowerCase(Locale.ROOT).contains(q)
                    || e.component.getPackageName().toLowerCase(Locale.ROOT).contains(q)) visible.add(e);
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { filter.run(); }
        });
        list.setOnItemClickListener((parent, view, pos, id) -> {
            ComponentName choice = visible.get(pos).component;
            if (resolve(a, choice) == null) {
                Toast.makeText(a, L10n.tr("Выберите приложение заново"), Toast.LENGTH_SHORT).show();
                return;
            }
            GeminiPowerService.getPrefs(a).edit()
                    .putString(target, choice.flattenToString())
                    .putInt(actionPref,
                            mic ? GeminiPowerService.ACTION_GEMINI_MIC : GeminiPowerService.ACTION_OPEN_APP).apply();
            dialog.dismiss();
            saved.run();
        });
        dialog.setContentView(panel);
        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        window.setLayout((int)(a.getResources().getDisplayMetrics().widthPixels * .91f),
                (int)(a.getResources().getDisplayMetrics().heightPixels * .76f));
        new Thread(() -> {
            ArrayList<Entry> loaded = new ArrayList<>();
            HashSet<ComponentName> seen = new HashSet<>();
            PackageManager pm = a.getPackageManager();
            for (ResolveInfo ri : pm.queryIntentActivities(launcher(), 0)) {
                if (!eligible(a, ri.activityInfo)) continue;
                try {
                    Entry entry = new Entry(ri, pm);
                    if ((!mic || entry.supportsMic()) && seen.add(entry.component)) loaded.add(entry);
                } catch (RuntimeException removed) { /* Package changed during enumeration. */ }
            }
            Collator order = Collator.getInstance();
            loaded.sort((x, y) -> order.compare(x.label, y.label));
            a.runOnUiThread(() -> {
                if (!dialog.isShowing() || a.isFinishing() || a.isDestroyed()) return;
                entries.addAll(loaded);
                status.setText(L10n.tr(mic && entries.isEmpty()
                        ? "Не найден значок Gemini. Проверьте, установлен ли Gemini." : "Ничего не найдено"));
                filter.run();
            });
        }, "PowerAppList").start();
    }
}
