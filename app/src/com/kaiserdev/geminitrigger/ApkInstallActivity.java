package com.kaiserdev.geminitrigger;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import rikka.shizuku.Shizuku;

/** File selection is separate from the user's explicit decision to install this exact snapshot. */
public final class ApkInstallActivity extends ToolPage {
    static final String APK = "application/vnd.android.package-archive";
    private final String resultAction = "com.kaiserdev.geminitrigger.INSTALL." + UUID.randomUUID();
    private static final int PICK = 42;
    private static final int MINT = 0xff70ebce, PALE = 0xffd0ddee;
    private LinearLayout content;
    private TextView status, pick, quick, system, fallback, methodHint;
    private ProgressBar progress;
    private InstallerPackage current, permissionTarget;
    private volatile boolean closed;
    private volatile int session = -1;
    private boolean busy, registered, handedOff;
    private int method;
    private static final String[] METHODS = {"Авто", "Shizuku", "Android"};

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!alive() || !resultAction.equals(i.getAction()) || session < 0
                    || i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != session) return;
            int value = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (value == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null && open(confirm)) return;
                abandon(session);
                failed("Android не открыл окно подтверждения.");
            } else if (value == PackageInstaller.STATUS_SUCCESS) {
                success();
            } else if (value == PackageInstaller.STATUS_FAILURE_ABORTED) {
                session = -1;
                waitForWork(false, "Установка отменена.", COL_MUTED);
            } else {
                failed(ShizukuHelper.formatInstallErrorRu(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)));
            }
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permissionListener = (code, grant) -> {
        if (code != ShizukuHelper.SHIZUKU_REQ_CODE) return;
        runOnUiThread(() -> {
            InstallerPackage selected = permissionTarget;
            permissionTarget = null;
            if (selected == null || selected != current || !alive()) return;
            waitForWork(false, "", COL_MUTED);
            if (grant == PackageManager.PERMISSION_GRANTED) confirmQuick(selected);
            else message("Доступ к Shizuku не предоставлен. Доступна установка через Android.", COL_AMBER);
        });
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        method = getSharedPreferences("kai_installer", MODE_PRIVATE).getInt("method", 0);
        if (method < 0 || method >= METHODS.length) method = 0;
        page("KaiInstaller");
        body.getChildAt(0).setOnClickListener(v -> {
            if (isTaskRoot()) startActivity(new Intent(this, InfoActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        body.addView(content, new LinearLayout.LayoutParams(-1, -2));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MINT));
        progress.setVisibility(View.GONE);
        body.addView(progress, new LinearLayout.LayoutParams(-1, dp(12)));
        status = label("", 13, COL_MUTED);
        status.setVisibility(View.GONE);
        pick = action("Выбрать файл", this::openPicker);
        pick.setGravity(Gravity.CENTER);
        ShizukuHelper.requestBinderAsync(this);
        try { Shizuku.addRequestPermissionResultListener(permissionListener); } catch (RuntimeException ignored) {}
        IntentFilter filter = new IntentFilter(resultAction);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, filter);
        registered = true;
        empty();
        receive(getIntent());
    }

    private TextView text(LinearLayout parent, String value, int sp, int color, boolean bold) {
        TextView t = makeLabel(value, sp, color);
        if (bold) t.setTypeface(AppTypography.bold(this));
        t.setPadding(0, dp(3), 0, dp(3));
        parent.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private LinearLayout header() {
        LinearLayout box = cardIn(content);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff1a3159, 0xff10263b, 0xff112331});
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0xff304f70);
        box.setBackground(bg);
        box.setPadding(dp(18), dp(18), dp(18), dp(18));
        return box;
    }

    private void empty() {
        content.removeAllViews();
        quick = system = fallback = null;
        LinearLayout box = header();
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.mipmap.ic_kai_installer);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(68), dp(68));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(12);
        box.addView(mark, lp);
        text(box, "Установка приложений", 20, Color.WHITE, true).setGravity(Gravity.CENTER);
        text(box, "APK   ·   XAPK   ·   APKS", 13, MINT, true).setGravity(Gravity.CENTER);
        TextView intro = text(box, "Перед установкой вы увидите версию, размер и разрешения приложения.", 14, PALE, false);
        intro.setPadding(0, dp(10), 0, dp(12));
        intro.setGravity(Gravity.CENTER);
        TextView choose = primaryActionIn(box, "Выбрать файл", this::openPicker);
        choose.setGravity(Gravity.CENTER);
        pick.setVisibility(View.GONE);
        LinearLayout help = cardIn(content);
        text(help, "Из Telegram и «Файлов»", 16, Color.WHITE, true);
        text(help, "Нажмите «Поделиться» у файла и выберите KaiInstaller. Если его нет в списке, сохраните файл и откройте здесь.", 14, COL_MUTED, false);
        text(help, "Как это работает", 16, Color.WHITE, true).setPadding(0, dp(14), 0, dp(3));
        text(help, "В режиме «Авто» KaiInstaller подбирает способ установки. На vivo первую установку подтверждает система. Для некоторых обновлений достаточно вашего подтверждения здесь.", 14, COL_MUTED, false);
    }

    private void showPackage(InstallerPackage p) {
        current = p;
        content.removeAllViews();
        LinearLayout box = header();
        InstallerArchive a = p.archive;
        boolean update = p.installed != null;
        String kind = p.blocked != null ? "УСТАНОВКА НЕДОСТУПНА" : !update ? "УСТАНОВКА" : p.info.getLongVersionCode() == p.installed.getLongVersionCode()
                ? "ПЕРЕУСТАНОВКА" : "ОБНОВЛЕНИЕ";
        text(box, a.type + "   /   " + kind, 11, MINT, true).setLetterSpacing(.08f);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(8));
        box.addView(row);
        ImageView icon = new ImageView(this);
        if (p.icon != null) icon.setImageDrawable(p.icon); else icon.setImageResource(R.mipmap.ic_kai_installer);
        row.addView(icon, dp(52), dp(52));
        LinearLayout title = new LinearLayout(this);
        title.setOrientation(LinearLayout.VERTICAL);
        title.setPadding(dp(12), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        text(title, p.name, 19, Color.WHITE, true).setMaxLines(2);
        text(title, p.info.packageName, 12, PALE, false).setTextIsSelectable(true);
        View rule = new View(this);
        rule.setBackgroundColor(0x335ca1c9);
        box.addView(rule, -1, dp(1));
        TextView version = text(box, "Версия   " + (update ? p.previous + "  →  " : "") + p.version, 14, Color.WHITE, true);
        version.setPadding(0, dp(12), 0, dp(4));
        String size = a.bytes < 1048576L ? Math.max(1, a.bytes / 1024) + " КБ"
                : String.format(Locale.getDefault(), "%.1f МБ", a.bytes / 1048576d);
        text(box, size + "   ·   APK в комплекте: " + a.files.length + "   ·   API " + p.info.applicationInfo.minSdkVersion + "+", 13, PALE, false);
        if (a.skipped > 0) text(box, "Пропущено вариантов для других устройств: " + a.skipped, 13, COL_MUTED, false);
        if (p.blocked == null) text(box, update ? "Подпись совместима с установленной версией"
                : a.files.length > 1 ? "Подписи всех частей проверены" : "Подпись APK проверена", 13, MINT, false);
        String permissions = "Разрешения   " + p.permissions.size() + (p.added == 0 ? "" : "   ·   новых " + p.added);
        if (p.permissions.isEmpty()) text(box, "Нет запрошенных разрешений", 14, PALE, false);
        else actionIn(box, permissions + "    ›", () -> showPermissions(p));
        if (p.blocked == null) {
            LinearLayout actions = cardIn(content);
            quick = primaryActionIn(actions, !update ? "Установить" :
                    p.info.getLongVersionCode() == p.installed.getLongVersionCode() ? "Переустановить" : "Обновить",
                    () -> installSelected(p));
            system = actionIn(actions, methodTitle(), () -> showDarkPicker("Способ установки",
                    Arrays.asList("Авто · выбор по устройству", "Только через Shizuku", "Системное окно Android"), index -> {
                        if (busy || current != p || index < 0 || index >= METHODS.length) return;
                        method = index;
                        getSharedPreferences("kai_installer", MODE_PRIVATE).edit().putInt("method", index).apply();
                        system.setText(methodTitle());
                        updateMethodHint(p);
                        message("", COL_MUTED);
                    }));
            for (TextView button : new TextView[]{quick, system}) {
                button.setGravity(Gravity.CENTER);
                button.setFilterTouchesWhenObscured(true);
            }
            if (a.files.length == 1) {
                fallback = actionIn(actions, "Открыть в установщике телефона", () -> nativeFallback(p));
                fallback.setFilterTouchesWhenObscured(true);
                fallback.setVisibility(View.GONE);
            }
            methodHint = text(actions, "", 13, COL_MUTED, false);
            methodHint.setPadding(0, dp(12), 0, dp(2));
            updateMethodHint(p);
        }
        pick.setVisibility(View.VISIBLE);
        pick.setText("Выбрать другой файл");
        waitForWork(false, p.blocked, COL_CORAL);
    }

    private String methodTitle() {
        return "Способ установки   ·   " + METHODS[method] + "    ›";
    }

    private boolean directUpdate(InstallerPackage p) {
        if (method != 0 || Build.VERSION.SDK_INT < 31 || p.installed == null || p.blocked != null
                || !AppUpdateManager.canInstallPackages(this)) return false;
        try {
            InstallSourceInfo source = getPackageManager().getInstallSourceInfo(p.info.packageName);
            return InstallerPolicy.supportsDirectUpdate(Build.VERSION.SDK_INT, p.info.applicationInfo.targetSdkVersion,
                    p.installed.getLongVersionCode(), p.info.getLongVersionCode(), getPackageName(), p.info.packageName,
                    source.getInstallingPackageName(), Build.VERSION.SDK_INT >= 34 ? source.getUpdateOwnerPackageName() : null);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    private void updateMethodHint(InstallerPackage p) {
        if (directUpdate(p)) {
            methodHint.setText("Для обновления потребуется ваше подтверждение в KaiInstaller. Телефон может запросить дополнительное подтверждение.");
        } else if (method == 1) {
            methodHint.setText("На некоторых телефонах даже с Shizuku появится системное окно.");
        } else if (method == 2 || RomProfile.isOriginOs(this)) {
            methodHint.setText("Подтвердите установку в системном окне телефона. Проверьте источник приложения.");
        } else {
            methodHint.setText("При доступном Shizuku установка начнётся через него. Иначе откроется окно Android.");
        }
    }

    private void installSelected(InstallerPackage p) {
        if (busy || !hasWindowFocus() || current != p || p.blocked != null) return;
        if (directUpdate(p)) {
            String details = p.name + "\n" + p.info.packageName + "\n" + p.previous + "  →  " + p.version
                    + (p.added == 0 ? "" : "\nНовых разрешений: " + p.added)
                    + "\n\nПосле подтверждения обновление может установиться без окна Android.";
            createDarkDialog("Подтвердить обновление?", details, null, "Обновить", () -> {
                if (alive() && current == p && !busy) commitSystem(p, true);
            }, "Отмена").show();
        } else if (method == 2 || (method == 0 && RomProfile.isOriginOs(this))) {
            // OriginOS also confirms shell installs. Use one system dialog and retain installer attribution.
            commitSystem(p, false);
        } else prepareQuick(p);
    }

    private void showPermissions(InstallerPackage p) {
        TextView list = makeLabel(android.text.TextUtils.join("\n\n", p.permissions), 14, PALE);
        list.setTextIsSelectable(true);
        createDarkDialog("Запрошенные разрешения", p.added > 0 ? "Знаком «+» отмечены новые разрешения." : null,
                list, null, null, "Закрыть").show();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!busy && permissionTarget == null) { setIntent(i); receive(i); }
    }

    private void receive(Intent i) {
        if (i == null || busy || Intent.ACTION_MAIN.equals(i.getAction())) return;
        try {
            Uri uri = Intent.ACTION_SEND.equals(i.getAction()) ? i.getParcelableExtra(Intent.EXTRA_STREAM) : i.getData();
            if (uri == null) uri = i.getData();
            ClipData clip = i.getClipData();
            if (uri == null && clip != null && clip.getItemCount() > 0) uri = clip.getItemAt(0).getUri();
            if (uri != null && "content".equals(uri.getScheme())) prepare(uri);
            else if (uri != null || i.getAction() != null) message("Сохраните файл и выберите его через KaiInstaller.", COL_AMBER);
        } catch (RuntimeException badInput) { message("Не удалось прочитать ссылку на файл.", COL_CORAL); }
    }

    private void openPicker() {
        if (busy) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(picker, PICK); }
        catch (RuntimeException unavailable) {
            try { startActivityForResult(picker.setAction(Intent.ACTION_GET_CONTENT), PICK); }
            catch (RuntimeException e) { toast("Не удалось открыть список файлов."); }
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent i) {
        super.onActivityResult(request, result, i);
        if (request == PICK && result == RESULT_OK && i != null && !busy) {
            setIntent(i);
            receive(i);
        }
    }

    private void prepare(Uri uri) {
        discard();
        content.removeAllViews();
        text(header(), "Проверка пакета…", 18, Color.WHITE, true);
        pick.setVisibility(View.GONE);
        waitForWork(true, "Проверяем состав, версию и подпись.", COL_MUTED);
        new Thread(() -> {
            File dir = null;
            try {
                dir = InstallerArchive.newDir(getCacheDir());
                InstallerArchive snapshot;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IOException("Не удалось открыть файл.");
                    snapshot = InstallerArchive.stage(dir, input, Build.SUPPORTED_ABIS,
                            getResources().getDisplayMetrics().densityDpi, () -> closed);
                }
                InstallerPackage p = new InstallerPackage(getPackageManager(), snapshot);
                runOnUiThread(() -> {
                    if (!alive() || closed) InstallerArchive.clear(snapshot.dir);
                    else showPackage(p);
                });
            } catch (Exception e) {
                InstallerArchive.clear(dir);
                String reason = e instanceof IOException && !(e instanceof FileNotFoundException)
                        ? e.getMessage() : "Не удалось открыть пакет. Сохраните файл и выберите его ещё раз.";
                runOnUiThread(() -> {
                    if (!alive()) return;
                    content.removeAllViews();
                    text(header(), "Не удалось проверить файл", 18, Color.WHITE, true);
                    pick.setVisibility(View.VISIBLE);
                    pick.setText("Выбрать другой файл");
                    waitForWork(false, reason, COL_CORAL);
                });
            }
        }, "KaiInstallerCheck").start();
    }

    private void prepareQuick(InstallerPackage p) {
        if (busy || p != current) return;
        waitForWork(true, "Подготовка к установке…", COL_MUTED);
        new Thread(() -> {
            if (!ShizukuHelper.isBinderAlive()) ShizukuHelper.waitForBinderSync(getApplicationContext(), 1500L);
            ShizukuHelper.State state = ShizukuHelper.getState(getApplicationContext());
            runOnUiThread(() -> {
                if (!alive() || current != p) return;
                waitForWork(false, "", COL_MUTED);
                if (state == ShizukuHelper.State.READY) confirmQuick(p);
                else if (method == 0) commitSystem(p, false);
                else if (state == ShizukuHelper.State.NO_PERMISSION) {
                    permissionTarget = p;
                    message("Подтвердите доступ KaiAssist в Shizuku.", COL_AMBER);
                    ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                } else message("Запустите Shizuku или смените способ установки на «Авто».", COL_AMBER);
            });
        }, "KaiInstallerCheckService").start();
    }

    private void confirmQuick(InstallerPackage p) {
        String details = p.name + "\n" + p.info.packageName + "\nВерсия " + p.version
                + "\n\nKaiInstaller использует Shizuku. Телефон может запросить дополнительное подтверждение. Продолжайте, только если доверяете источнику.";
        createDarkDialog("Установить приложение?", details, null, "Установить", () -> {
            if (!alive() || current != p || busy) return;
            waitForWork(true, "Установка через Shizuku… Если телефон запросит подтверждение, проверьте название приложения.", COL_MUTED);
            new Thread(() -> {
                String error;
                try { error = ShizukuHelper.installConfirmedApks(getApplicationContext(), p.archive.files); }
                catch (Exception e) { error = "Не удалось передать файлы. Проверьте подключение к Shizuku."; }
                String result = error;
                runOnUiThread(() -> {
                    if (!alive() || current != p) return;
                    if ("".equals(result)) success(); else failed(result);
                });
            }, "KaiInstallerShizuku").start();
        }, "Отмена").show();
    }

    private void commitSystem(InstallerPackage p, boolean confirmedUpdate) {
        if (busy || current != p || p.blocked != null) return;
        if (!AppUpdateManager.canInstallPackages(this)) {
            message("Разрешите установку из KaiAssist, затем нажмите кнопку ещё раз.", COL_AMBER);
            AppUpdateManager.openUnknownSourcesSettings(this);
            return;
        }
        waitForWork(true, "Передаём пакет Android…", COL_MUTED);
        new Thread(() -> {
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            try {
                PackageInstaller.SessionParams options = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                options.setSize(p.archive.bytes);
                options.setAppPackageName(p.info.packageName);
                if (Build.VERSION.SDK_INT >= 31) options.setRequireUserAction(confirmedUpdate && directUpdate(p)
                        ? PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                        : PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                session = pi.createSession(options);
                try (PackageInstaller.Session install = pi.openSession(session)) {
                    byte[] buf = new byte[131072];
                    int part = 0;
                    for (File file : p.archive.files) {
                        try (InputStream input = new FileInputStream(file);
                                OutputStream out = install.openWrite("part" + part++ + ".apk", 0, file.length())) {
                            for (int n; (n = input.read(buf)) != -1;) {
                                if (closed) throw new InterruptedIOException();
                                out.write(buf, 0, n);
                            }
                            install.fsync(out);
                        }
                    }
                    int id = session;
                    PendingIntent callback = PendingIntent.getBroadcast(this, id, new Intent(resultAction).setPackage(getPackageName()),
                            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
                    if (closed) throw new InterruptedIOException();
                    runOnUiThread(() -> {
                        if (alive() && session == id) message(confirmedUpdate ? "Устанавливаем обновление…"
                                : "Подтвердите установку в окне Android.", COL_MUTED);
                    });
                    install.commit(callback.getIntentSender());
                }
            } catch (Exception e) {
                abandon(session);
                runOnUiThread(() -> { if (alive()) failed("Android не принял пакет. Проверьте свободное место и разрешения."); });
            }
        }, "KaiInstallerSession").start();
    }

    private void abandon(int id) {
        if (id < 0) return;
        try { getPackageManager().getPackageInstaller().abandonSession(id); }
        catch (RuntimeException ignored) {}
    }

    private void nativeFallback(InstallerPackage p) {
        if (busy || current != p || p.archive.files.length != 1) return;
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateFileProvider.getStagedUri(p.archive.dir), APK)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(view, PackageManager.MATCH_SYSTEM_ONLY)) {
            String name = r.activityInfo.packageName;
            if (!name.equals("com.android.packageinstaller") && !name.equals("com.google.android.packageinstaller")
                    && !name.equals("com.vivo.packageinstaller")) continue;
            if (open(view.setClassName(name, r.activityInfo.name))) { handedOff = true; return; }
        }
        message("Штатный установщик недоступен.", COL_AMBER);
    }

    private void success() {
        session = -1;
        InstallerPackage p = current;
        waitForWork(false, "", COL_MUTED);
        content.removeAllViews();
        LinearLayout box = header();
        text(box, "УСТАНОВЛЕНО", 12, MINT, true);
        text(box, p.name, 22, Color.WHITE, true);
        text(box, p.info.packageName + "\nВерсия " + p.version, 14, PALE, false);
        if (!p.info.packageName.equals(getPackageName())) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(p.info.packageName);
            if (launch != null) primaryActionIn(box, "Открыть приложение", () -> open(launch)).setGravity(Gravity.CENTER);
        }
        discard();
    }

    private void failed(String reason) {
        session = -1;
        waitForWork(false, reason, COL_CORAL);
        if (fallback != null) fallback.setVisibility(View.VISIBLE);
    }

    private void message(String value, int color) {
        status.setVisibility(value == null || value.isEmpty() ? View.GONE : View.VISIBLE);
        status.setText(value);
        status.setTextColor(color);
    }

    private void waitForWork(boolean on, String label, int color) {
        busy = on;
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        for (TextView button : new TextView[]{pick, quick, system, fallback}) {
            if (button != null) { button.setEnabled(!on); button.setAlpha(on ? .5f : 1f); }
        }
        message(label, color);
    }

    private void discard() {
        permissionTarget = null;
        if (current != null && !handedOff) InstallerArchive.clear(current.archive.dir);
        handedOff = false;
        current = null;
        quick = system = fallback = methodHint = null;
    }

    @Override protected void onDestroy() {
        closed = true;
        try { Shizuku.removeRequestPermissionResultListener(permissionListener); } catch (RuntimeException ignored) {}
        if (registered) unregisterReceiver(receiver);
        discard();
        super.onDestroy();
    }
}
