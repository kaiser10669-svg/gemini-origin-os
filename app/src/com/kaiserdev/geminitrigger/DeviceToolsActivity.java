package com.kaiserdev.geminitrigger;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

public final class DeviceToolsActivity extends ToolPage {
    private static final String STORE = "ru.vk.store";
    private final TextView[] slots = new TextView[3];

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Инструменты");
        ShizukuHelper.requestBinderAsync(this);
        action("Установить APK", () -> startActivity(new Intent(this, ApkInstallActivity.class)));
        note("Выберите скачанный файл здесь или отправьте его из файлового менеджера в KaiAssist. Для установки через Shizuku потребуется его разрешение. Vivo может показать свою проверку.");

        section("Суперкарман Vivo");
        note("На разблокированном экране KaiAssist добавляет кнопку поверх выбранной карточки. Включите жесты и службу специальных возможностей KaiAssist. Камера остаётся штатной.");
        for (int i = 0; i < slots.length; i++) {
            int index = i;
            slots[i] = action("", () -> choose(index));
        }
        action("Настройки Суперкармана", () -> {
            if (!open(new Intent("com.vivo.card.action.OPEN_CARD_SETTINGS").setPackage("com.vivo.card")))
                toast("Настройки Суперкармана на этой прошивке не найдены");
        });

        section("Голос и записи");
        action("Микрофон при вызовах", this::callMic);
        if (!BuildFlavor.IS_LITE) {
            action("Записать голос или расшифровать аудио", () -> full("AudioNotesActivity"));
            note("Настройте усиление и шумоподавление для новой записи или откройте файл из диктофона и журнала вызовов.");
        }

        section("Фото без VPN");
        if (!BuildFlavor.IS_LITE) {
            action("Улучшить детализацию · ×3", () -> full("PhotoDetailActivity"));
            action("Офлайн-ластик KaiAssist", () -> full("AiEraserActivity"));
            note("Локальная обработка в KaiAssist. Для ластика потребуется загрузка модели. Фото остаются на устройстве.");
        }
        action("Офлайн-модели галереи Vivo · PRO", () -> VivoNativeAiHelper.openVivoOfflineModelsScreen(this));
        note("Функции облака Vivo зависят от доступности серверов и региона.");

        section("Обновления RuStore");
        action("Открыть RuStore с защитой загрузки", this::store);
        note("С разрешением Shizuku запрашивает до 5 минут без ограничений Doze для RuStore. Не меняет настройки мобильного трафика. Если скачивание уже завершилось, проверьте разрешение на установку.");
        action("Разрешение на установку из RuStore", () -> {
            if (!open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+STORE))))
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+STORE)));
        });
    }

    private void full(String name) {
        if (!open(new Intent().setClassName(this, getPackageName()+"."+name))) toast("Функция недоступна");
    }

    private void callMic() {
        if (!open(new Intent("bbk.media.action.DISPLAY_MIC_MODE_CONTROL_PANEL").setPackage("com.vivo.audiofx"))) {
            new AlertDialog.Builder(this).setTitle("Микрофон при вызовах")
                    .setMessage("Панель доступна из системных настроек Vivo. Найдите «Изоляция голоса» в разделе звука или откройте её во время разговора. Режимы зависят от приложения и прошивки.")
                    .setPositiveButton("Настройки звука", (d,w) -> open(new Intent(Settings.ACTION_SOUND_SETTINGS)))
                    .setNegativeButton("Закрыть",null).show();
        }
    }

    private void store() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(STORE);
        if (launch == null) { toast("RuStore не установлен"); return; }
        if (!ShizukuHelper.isBinderAlive() || !ShizukuHelper.hasPermission()) {
            toast("Без доступа к Shizuku открываю RuStore в обычном режиме.");
            open(launch);
            return;
        }
        new Thread(() -> {
            ShizukuHelper.ExecResult result = ShizukuHelper.exec(getApplicationContext(),
                    "cmd deviceidle tempwhitelist -d 300000 ru.vk.store");
            runOnUiThread(() -> {
                if (!alive()) return;
                toast(result != null && result.isSuccess() ? "Запрошено исключение Doze для RuStore до 5 минут"
                        : "Прошивка отклонила исключение Doze");
                open(launch);
            });
        },"RuStoreDownload").start();
    }

    @Override protected void onResume() {
        super.onResume();
        updateSlots();
    }

    private void updateSlots() {
        for (int i = 0; i < slots.length; i++) {
            String pkg = PocketShortcuts.prefs(this).getString(PocketShortcuts.KEYS[i], "");
            String name = "Штатная";
            if (!pkg.isEmpty()) {
                try { name = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
                catch (Exception e) { name = "Нет приложения"; }
            }
            slots[i].setText(PocketShortcuts.NAMES[i] + "   ·   " + name);
        }
    }

    private void choose(int index) {
        TextView view = slots[index];
        view.setEnabled(false);
        view.setText("Загружаю приложения…");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<String> packages = new ArrayList<>(), labels = new ArrayList<>();
            packages.add("");
            labels.add("Оставить штатную карточку");
            if (index == 0) {
                packages.add(PocketShortcuts.MIR);
                labels.add(pm.getLaunchIntentForPackage(PocketShortcuts.MIR) == null
                        ? "Mir Pay · открыть в RuStore" : "Mir Pay");
            }
            List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER), 0);
            apps.sort(new ResolveInfo.DisplayNameComparator(pm));
            for (ResolveInfo app : apps) {
                String pkg = app.activityInfo.packageName;
                if (packages.contains(pkg) || !app.activityInfo.exported) continue;
                packages.add(pkg);
                labels.add(app.loadLabel(pm).toString());
            }
            runOnUiThread(() -> {
                if (!alive()) return;
                view.setEnabled(true);
                updateSlots();
                new AlertDialog.Builder(this).setTitle(PocketShortcuts.NAMES[index])
                        .setItems(labels.toArray(new String[0]), (d,i) -> {
                            String pkg = packages.get(i);
                            if (PocketShortcuts.MIR.equals(pkg) && pm.getLaunchIntentForPackage(pkg) == null) {
                                if (!open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.rustore.ru/catalog/app/"+pkg))))
                                    toast("Откройте Mir Pay в RuStore");
                                return;
                            }
                            PocketShortcuts.prefs(this).edit().putString(PocketShortcuts.KEYS[index],pkg).apply();
                            updateSlots();
                        }).show();
            });
        },"PocketApps").start();
    }
}
