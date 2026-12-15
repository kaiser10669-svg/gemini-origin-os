package com.kaiserdev.geminitrigger;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.widget.TextView;
import java.io.*;

/** Single APK installer. Android retains signature checks and final confirmation. */
public final class ApkInstallActivity extends ToolPage {
    static final String APK = "application/vnd.android.package-archive";
    private File staged;
    private TextView status, install, quick, cancel;
    private volatile boolean closed;
    private boolean committing;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Установка APK");
        ShizukuHelper.requestBinderAsync(this);
        status = note("Выберите один APK. Android проверит подпись и запросит подтверждение.");
        Intent i = getIntent();
        Uri file = Intent.ACTION_SEND.equals(i.getAction()) ? i.getParcelableExtra(Intent.EXTRA_STREAM) : i.getData();
        if (file != null) prepare(file);
        else action("Выбрать APK", () -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType(APK), 1);
            } catch (RuntimeException e) { toast("Нет приложения для выбора файлов"); }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent i) {
        super.onActivityResult(request,result,i);
        if (request == 1 && result == RESULT_OK && i != null && i.getData() != null) prepare(i.getData());
    }

    private void prepare(Uri uri) {
        if (!"content".equals(uri.getScheme())) { status.setText("Откройте APK через «Файлы»."); return; }
        if (body.getChildCount() > 3) body.removeViews(3,body.getChildCount()-3);
        status.setText("Проверяю APK…");
        new Thread(() -> {
            File tmp = null;
            try {
                tmp = File.createTempFile("install-", ".apk", getCacheDir());
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buffer = new byte[128 * 1024];
                    long room = Math.min(2147483648L, getCacheDir().getUsableSpace() / 2);
                    for (int n; (n = in.read(buffer)) != -1;) {
                        if (closed || (room -= n) < 0) throw new IOException("Недостаточно места или файл больше 2 ГБ");
                        out.write(buffer,0,n);
                    }
                }
                PackageInfo info = getPackageManager().getPackageArchiveInfo(tmp.getPath(),0);
                if (info == null || info.applicationInfo == null) throw new IOException("Нужен целый APK, не архив или часть комплекта");
                File ready = tmp;
                runOnUiThread(() -> {
                    if (closed) { ready.delete(); return; }
                    staged = ready;
                    status.setText(info.packageName + "\nВерсия " + info.versionName + "  ·  "
                            + Math.max(1,ready.length()/1024) + " КБ\n\nУстанавливайте только файлы из знакомых источников.");
                    quick = action("Установить через Shizuku", () -> {
                        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) confirmQuick(info);
                        else toast("Запустите Shizuku и предоставьте KaiAssist доступ в разделе «Система».");
                    });
                    quick.setFilterTouchesWhenObscured(true);
                    install = action("Системная установка Android", this::commit);
                    cancel = action("Отмена", this::finish);
                });
            } catch (Exception e) {
                if (tmp != null) tmp.delete();
                runOnUiThread(() -> status.setText("Не удалось открыть APK. " + e.getMessage()));
            }
        }, "KaiApkRead").start();
    }

    private void confirmQuick(PackageInfo info) {
        if (committing || staged == null) return;
        AlertDialog confirm = new AlertDialog.Builder(this).setTitle("Установить приложение?")
                .setMessage(info.packageName + "\nВерсия " + info.versionName
                        + "\n\nShizuku передаст файл менеджеру пакетов Android для текущего пользователя. Если приложение уже установлено, оно обновится. Прошивка Vivo может дополнительно проверить файл и запросить подтверждение.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Установить", (dialog,which) -> {
                    if (committing || !alive()) return;
                    committing = true;
                    quick.setEnabled(false);
                    install.setEnabled(false);
                    cancel.setText("Закрыть");
                    status.setText("Установка…");
                    new Thread(() -> {
                        String error;
                        try { error = ShizukuHelper.installConfirmedApk(getApplicationContext(),staged); }
                        catch (Exception e) { error = "Не удалось выполнить установку. " + e.getMessage(); }
                        String result = error;
                        runOnUiThread(() -> {
                            if (!alive()) return;
                            if ("".equals(result)) { toast("Приложение установлено"); finish(); return; }
                            status.setText(result);
                            cancel.setText("Отмена");
                            committing = false;
                            quick.setEnabled(true);
                            install.setEnabled(true);
                        });
                    }, "KaiInstall").start();
                }).show();
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }

    private void commit() {
        if (committing || staged == null) return;
        if (!AppUpdateManager.canInstallPackages(this)) {
            toast("Разрешите установку из KaiAssist, затем нажмите «Установить» ещё раз.");
            AppUpdateManager.openUnknownSourcesSettings(this);
            return;
        }
        committing = true;
        if (quick != null) quick.setEnabled(false);
        install.setEnabled(false);
        install.setText("Подготовка…");
        new Thread(() -> {
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setSize(staged.length());
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                id = pi.createSession(p);
                try (PackageInstaller.Session session = pi.openSession(id)) {
                    try (InputStream input = new FileInputStream(staged);
                         OutputStream out = session.openWrite("base.apk",0,staged.length())) {
                        byte[] bytes = new byte[131072];
                        for (int n; (n = input.read(bytes)) != -1;) {
                            if (closed) throw new IOException("Отменено");
                            out.write(bytes,0,n);
                        }
                        session.fsync(out);
                    }
                    PendingIntent callback = PendingIntent.getActivity(this, id, new Intent(this, Result.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    if (closed) throw new IOException("Отменено");
                    session.commit(callback.getIntentSender());
                }
                runOnUiThread(this::finish);
            } catch (Exception e) {
                if (id >= 0) try { pi.abandonSession(id); } catch (RuntimeException ignored) {}
                runOnUiThread(() -> {
                    committing = false;
                    install.setEnabled(true);
                    if (quick != null) quick.setEnabled(true);
                    install.setText("Повторить");
                    status.setText("Android отклонил установку. " + e.getMessage());
                });
            }
        }, "KaiApkWrite").start();
    }

    @Override protected void onDestroy() {
        closed = true;
        if (staged != null) staged.delete();
        super.onDestroy();
    }

    public static final class Result extends Activity {
        @Override protected void onCreate(Bundle saved) {
            super.onCreate(saved);
            Intent data = getIntent();
            int status = data.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = data.getParcelableExtra(Intent.EXTRA_INTENT);
                try { startActivity(confirm); }
                catch (RuntimeException e) { message("Не удалось открыть подтверждение Android"); }
            } else if (status == PackageInstaller.STATUS_SUCCESS) message("Приложение установлено");
            else if (status != PackageInstaller.STATUS_FAILURE_ABORTED)
                message("Установка отклонена. " + data.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            finish();
        }
        private void message(String text) {
            android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
