package com.kaiserdev.geminitrigger;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Locale;
import rikka.shizuku.Shizuku;

/** Single APK installer. Android retains signature checks and final confirmation. */
public final class ApkInstallActivity extends ToolPage {
    static final String APK = "application/vnd.android.package-archive";
    private static final String ACTION_INSTALL_RESULT = "com.kaiserdev.geminitrigger.ACTION_APK_INSTALL_RESULT";
    private static final int REQ_PICK_APK = 1;

    private File staged;
    private String stagedPkg = "";
    private String stagedAppName = "";
    private String stagedVersion = "";
    private PackageInfo stagedInfo;

    private LinearLayout infoCard;
    private ImageView appIconView;
    private TextView appNameView, appMetaView, statusView;
    private LinearLayout actionsBox;
    private TextView pickBtn, quickBtn, systemBtn, fallbackBtn, openBtn;

    private volatile boolean closed;
    private boolean committing;
    private boolean pendingQuickAfterPerm;
    private boolean receiverRegistered;

    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!alive() || intent == null) return;
            handleInstallStatusIntent(intent);
        }
    };

    private final Shizuku.OnRequestPermissionResultListener shizukuPermCb = (requestCode, grantResult) -> {
        runOnUiThread(() -> {
            if (!alive()) return;
            if (grantResult == PackageManager.PERMISSION_GRANTED && pendingQuickAfterPerm && stagedInfo != null) {
                pendingQuickAfterPerm = false;
                confirmQuick(stagedInfo);
            } else if (pendingQuickAfterPerm) {
                pendingQuickAfterPerm = false;
                toast("Разрешение Shizuku не предоставлено");
            }
        });
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Установка APK");
        ShizukuHelper.requestBinderAsync(this);
        try { Shizuku.addRequestPermissionResultListener(shizukuPermCb); } catch (Throwable ignored) {}
        registerInstallReceiver();

        infoCard = card();
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        appIconView = new ImageView(this);
        appIconView.setVisibility(View.GONE);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        iconLp.rightMargin = dp(12);
        headerRow.addView(appIconView, iconLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        appNameView = makeLabel("APK не выбран", 17, Color.WHITE);
        appNameView.setTypeface(AppTypography.bold(this));
        appNameView.setPadding(0, 0, 0, dp(2));
        titleCol.addView(appNameView, new LinearLayout.LayoutParams(-1, -2));

        appMetaView = makeLabel("Выберите один установочный файл (.apk). Android проверит подпись и запросит подтверждение.", 13, COL_MUTED);
        appMetaView.setPadding(0, 0, 0, 0);
        titleCol.addView(appMetaView, new LinearLayout.LayoutParams(-1, -2));
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1f));
        infoCard.addView(headerRow, new LinearLayout.LayoutParams(-1, -2));

        statusView = makeLabel("", 14, COL_ACCENT);
        statusView.setPadding(0, dp(10), 0, 0);
        statusView.setVisibility(View.GONE);
        infoCard.addView(statusView, new LinearLayout.LayoutParams(-1, -2));

        actionsBox = new LinearLayout(this);
        actionsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(-1, -2);
        boxLp.topMargin = dp(6);
        body.addView(actionsBox, boxLp);

        pickBtn = action("Выбрать APK", this::openPicker);

        Uri incoming = extractUriFromIntent(getIntent());
        if (incoming != null) {
            prepare(incoming);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Uri incoming = extractUriFromIntent(intent);
        if (incoming != null && !committing) {
            prepare(incoming);
        }
    }

    private void registerInstallReceiver() {
        if (receiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(ACTION_INSTALL_RESULT);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(installReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(installReceiver, filter);
            }
            receiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    private Uri extractUriFromIntent(Intent i) {
        if (i == null) return null;
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            Uri stream = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) return stream;
        }
        if (i.getData() != null) return i.getData();
        ClipData clip = i.getClipData();
        if (clip != null && clip.getItemCount() > 0) {
            return clip.getItemAt(0).getUri();
        }
        return null;
    }

    private void openPicker() {
        if (committing) return;
        try {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{APK, "application/octet-stream", "*/*"});
            startActivityForResult(picker, REQ_PICK_APK);
        } catch (RuntimeException e) {
            try {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_PICK_APK);
            } catch (RuntimeException e2) {
                toast("Нет приложения для выбора файлов");
            }
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent i) {
        super.onActivityResult(request, result, i);
        if (request == REQ_PICK_APK && result == RESULT_OK && i != null) {
            Uri uri = extractUriFromIntent(i);
            if (uri != null) prepare(uri);
        }
    }

    private void setStatus(String text, int color) {
        if (text == null || text.isEmpty()) {
            statusView.setVisibility(View.GONE);
            return;
        }
        statusView.setVisibility(View.VISIBLE);
        statusView.setTextColor(color);
        statusView.setText(text);
    }

    private void prepare(Uri uri) {
        if (uri == null) return;
        String scheme = uri.getScheme();
        if (!"content".equals(scheme) && !"file".equals(scheme)) {
            setStatus("Откройте APK через «Файлы» или кнопку «Выбрать APK».", COL_AMBER);
            return;
        }
        actionsBox.removeAllViews();
        quickBtn = systemBtn = fallbackBtn = openBtn = null;
        stagedInfo = null;
        stagedPkg = "";
        appIconView.setVisibility(View.GONE);
        appNameView.setText("Проверка APK…");
        appMetaView.setText("Читаем пакет и подпись…");
        setStatus("Копирование во временное хранилище…", COL_AMBER);
        pickBtn.setEnabled(false);

        new Thread(() -> {
            File target = UpdateFileProvider.getStagedFile(this);
            File tmp = new File(target.getParentFile(), "staging-" + System.currentTimeMillis() + ".apk");
            try {
                long room = Math.min(2147483648L, Math.max(64L * 1024 * 1024, getCacheDir().getUsableSpace() / 2));
                try (InputStream in = openUriStream(uri);
                     OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("Не удалось открыть выбранный файл");
                    byte[] buffer = new byte[128 * 1024];
                    long copied = 0L;
                    for (int n; (n = in.read(buffer)) != -1;) {
                        if (closed) throw new IOException("Отменено");
                        copied += n;
                        if (copied > room) throw new IOException("Недостаточно места или файл больше 2 ГБ");
                        out.write(buffer, 0, n);
                    }
                    if (copied < 1024L) throw new IOException("Файл слишком мал для APK");
                }
                if (target.exists()) target.delete();
                if (!tmp.renameTo(target)) {
                    // Fallback copy if rename failed across paths
                    copyFile(tmp, target);
                    tmp.delete();
                }

                PackageManager pm = getPackageManager();
                PackageInfo info = pm.getPackageArchiveInfo(target.getPath(), 0);
                if (info == null || info.applicationInfo == null) {
                    throw new IOException("Нужен целый файл .apk (не ZIP-архив и не часть split-пакета)");
                }
                info.applicationInfo.sourceDir = target.getPath();
                info.applicationInfo.publicSourceDir = target.getPath();
                CharSequence lbl = info.applicationInfo.loadLabel(pm);
                String appName = (lbl != null && lbl.length() > 0) ? lbl.toString() : info.packageName;
                Drawable icon = null;
                try { icon = info.applicationInfo.loadIcon(pm); } catch (Throwable ignored) {}
                String ver = (info.versionName != null ? info.versionName : "—");
                long verCode = (Build.VERSION.SDK_INT >= 28) ? info.getLongVersionCode() : info.versionCode;
                String sizeText = formatSize(target.length());
                final Drawable finalIcon = icon;

                runOnUiThread(() -> {
                    if (!alive() || closed) return;
                    pickBtn.setEnabled(true);
                    pickBtn.setText("Выбрать другой APK");
                    staged = target;
                    stagedInfo = info;
                    stagedPkg = info.packageName;
                    stagedAppName = appName;
                    stagedVersion = ver + " (" + verCode + ")";

                    if (finalIcon != null) {
                        appIconView.setImageDrawable(finalIcon);
                        appIconView.setVisibility(View.VISIBLE);
                    } else {
                        appIconView.setVisibility(View.GONE);
                    }
                    appNameView.setText(appName);
                    appMetaView.setText(info.packageName + "\nВерсия " + stagedVersion + "  ·  " + sizeText);
                    setStatus("Готов к установке. Устанавливайте файлы только из проверенных источников.", COL_MUTED);
                    buildInstallButtons(info);
                });
            } catch (Exception e) {
                tmp.delete();
                runOnUiThread(() -> {
                    if (!alive()) return;
                    pickBtn.setEnabled(true);
                    pickBtn.setText("Выбрать APK");
                    appNameView.setText("Не удалось открыть APK");
                    appMetaView.setText("Проверьте, что выбран корректный .apk файл.");
                    setStatus(e.getMessage(), COL_CORAL);
                });
            }
        }, "KaiApkRead").start();
    }

    private InputStream openUriStream(Uri uri) throws IOException {
        if ("file".equals(uri.getScheme())) {
            String path = uri.getPath();
            if (path == null) throw new IOException("Неверный путь к файлу");
            return new FileInputStream(new File(path));
        }
        return getContentResolver().openInputStream(uri);
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[128 * 1024];
            for (int n; (n = in.read(buf)) != -1;) out.write(buf, 0, n);
        }
    }

    private static String formatSize(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0));
        }
        return Math.max(1, bytes / 1024L) + " КБ";
    }

    private void buildInstallButtons(PackageInfo info) {
        actionsBox.removeAllViews();
        quickBtn = primaryActionIn(actionsBox, "Установить через Shizuku", () -> startQuickFlow(info));
        quickBtn.setFilterTouchesWhenObscured(true);

        systemBtn = actionIn(actionsBox, "Системная установка Android", this::commitSystemInstall);
        systemBtn.setFilterTouchesWhenObscured(true);

        fallbackBtn = actionIn(actionsBox, "Открыть в стандартном установщике", this::openNativeInstallerFallback);
        fallbackBtn.setVisibility(View.GONE);
    }

    private void startQuickFlow(PackageInfo info) {
        if (committing || staged == null) return;
        setButtonsEnabled(false);
        setStatus("Проверяю подключение к Shizuku…", COL_AMBER);
        new Thread(() -> {
            if (!ShizukuHelper.isBinderAlive()) {
                ShizukuHelper.waitForBinderSync(getApplicationContext(), 1600L);
            }
            ShizukuHelper.State st = ShizukuHelper.getState(getApplicationContext());
            runOnUiThread(() -> {
                if (!alive()) return;
                setButtonsEnabled(true);
                if (st == ShizukuHelper.State.READY) {
                    setStatus("Готов к установке через Shizuku.", COL_MUTED);
                    confirmQuick(info);
                } else if (st == ShizukuHelper.State.NO_PERMISSION) {
                    pendingQuickAfterPerm = true;
                    setStatus("Подтвердите доступ KaiAssist в окне Shizuku…", COL_AMBER);
                    ShizukuHelper.requestPermission(ShizukuHelper.SHIZUKU_REQ_CODE);
                } else {
                    setStatus("Shizuku не запущен. Запустите Shizuku или используйте «Системная установка Android».", COL_AMBER);
                    toast("Shizuku не запущен — доступна системная установка Android");
                }
            });
        }, "KaiApkShizukuCheck").start();
    }

    private void confirmQuick(PackageInfo info) {
        if (committing || staged == null || !alive()) return;
        String msg = stagedAppName + " (" + info.packageName + ")\n"
                + "Версия: " + stagedVersion + "\n\n"
                + "Shizuku передаст APK напрямую менеджеру пакетов Android. "
                + "Если приложение уже установлено с той же подписью, оно обновится без потери данных.";
        createDarkDialog("Установить через Shizuku?", msg, null, "Установить", () -> {
            if (committing || !alive() || staged == null) return;
            committing = true;
            setButtonsEnabled(false);
            setStatus("Установка через Shizuku… Не закрывайте экран.", COL_AMBER);
            new Thread(() -> {
                String error;
                try {
                    error = ShizukuHelper.installConfirmedApk(getApplicationContext(), staged);
                } catch (Exception e) {
                    error = "Не удалось выполнить установку: " + e.getMessage();
                }
                final String result = error;
                runOnUiThread(() -> {
                    if (!alive()) return;
                    committing = false;
                    if ("".equals(result)) {
                        onInstallSucceeded();
                    } else {
                        setButtonsEnabled(true);
                        setStatus("Ошибка Shizuku: " + result, COL_CORAL);
                        if (fallbackBtn != null) fallbackBtn.setVisibility(View.VISIBLE);
                    }
                });
            }, "KaiInstall").start();
        }, "Отмена").show();
    }

    private void commitSystemInstall() {
        if (committing || staged == null) return;
        if (!AppUpdateManager.canInstallPackages(this)) {
            setStatus("Разрешите установку из неизвестных источников для KaiAssist, затем нажмите кнопку ещё раз.", COL_AMBER);
            toast("Разрешите установку из KaiAssist");
            AppUpdateManager.openUnknownSourcesSettings(this);
            return;
        }
        committing = true;
        setButtonsEnabled(false);
        if (systemBtn != null) systemBtn.setText("Подготовка пакета…");
        setStatus("Передаю пакет системному установщику Android…", COL_AMBER);

        new Thread(() -> {
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setSize(staged.length());
                if (stagedPkg != null && !stagedPkg.isEmpty()) p.setAppPackageName(stagedPkg);
                if (Build.VERSION.SDK_INT >= 31) {
                    p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
                }
                id = pi.createSession(p);
                try (PackageInstaller.Session session = pi.openSession(id)) {
                    try (InputStream input = new FileInputStream(staged);
                         OutputStream out = session.openWrite("base.apk", 0, staged.length())) {
                        byte[] bytes = new byte[131072];
                        for (int n; (n = input.read(bytes)) != -1;) {
                            if (closed) throw new IOException("Отменено");
                            out.write(bytes, 0, n);
                        }
                        session.fsync(out);
                    }
                    Intent cbIntent = new Intent(ACTION_INSTALL_RESULT).setPackage(getPackageName());
                    int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent callback = PendingIntent.getBroadcast(this, id, cbIntent, piFlags);
                    if (closed) throw new IOException("Отменено");
                    session.commit(callback.getIntentSender());
                }
                // Keep Activity ALIVE in foreground so STATUS_PENDING_USER_ACTION opens confirmation reliably (no Android 14-17 BAL block!)
                runOnUiThread(() -> {
                    if (!alive()) return;
                    if (systemBtn != null) systemBtn.setText("Ожидание подтверждения…");
                    setStatus("Ожидаю системное окно подтверждения Android…", COL_AMBER);
                });
            } catch (Exception e) {
                if (id >= 0) try { pi.abandonSession(id); } catch (RuntimeException ignored) {}
                runOnUiThread(() -> {
                    if (!alive()) return;
                    committing = false;
                    setButtonsEnabled(true);
                    if (systemBtn != null) systemBtn.setText("Системная установка Android");
                    setStatus("Android отклонил сессию установки: " + e.getMessage(), COL_CORAL);
                    if (fallbackBtn != null) fallbackBtn.setVisibility(View.VISIBLE);
                });
            }
        }, "KaiApkWrite").start();
    }

    private void handleInstallStatusIntent(Intent data) {
        int status = data.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = data.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                try {
                    startActivity(confirm);
                    return;
                } catch (RuntimeException e) {
                    committing = false;
                    setButtonsEnabled(true);
                    if (systemBtn != null) systemBtn.setText("Системная установка Android");
                    setStatus("Система не открыла подтверждение. Попробуйте стандартный установщик ниже.", COL_AMBER);
                    if (fallbackBtn != null) fallbackBtn.setVisibility(View.VISIBLE);
                    return;
                }
            }
        }
        committing = false;
        if (status == PackageInstaller.STATUS_SUCCESS) {
            onInstallSucceeded();
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            setButtonsEnabled(true);
            if (systemBtn != null) systemBtn.setText("Системная установка Android");
            setStatus("Установка отменена.", COL_AMBER);
        } else {
            String rawMsg = data.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            setButtonsEnabled(true);
            if (systemBtn != null) systemBtn.setText("Системная установка Android");
            setStatus("Установка не выполнена: " + ShizukuHelper.formatInstallErrorRu(rawMsg), COL_CORAL);
            if (fallbackBtn != null) fallbackBtn.setVisibility(View.VISIBLE);
        }
    }

    private void openNativeInstallerFallback() {
        if (staged == null || !staged.isFile()) return;
        Uri uri = UpdateFileProvider.getStagedUri();
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(uri, APK);
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!open(view)) {
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            install.setData(uri);
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            if (!open(install)) {
                toast("Стандартный установщик не найден");
            }
        }
    }

    private void onInstallSucceeded() {
        setButtonsEnabled(true);
        if (systemBtn != null) systemBtn.setText("Системная установка Android");
        setStatus("✓ Приложение «" + stagedAppName + "» успешно установлено!", COL_GREEN);
        toast("Приложение установлено");
        if (stagedPkg != null && !stagedPkg.isEmpty() && !stagedPkg.equals(getPackageName())) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(stagedPkg);
            if (launch != null) {
                if (openBtn == null) {
                    openBtn = primaryActionIn(actionsBox, "Открыть «" + stagedAppName + "»", () -> {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        open(launch);
                    });
                }
                openBtn.setVisibility(View.VISIBLE);
            }
        }
    }

    private void setButtonsEnabled(boolean enabled) {
        if (quickBtn != null) {
            quickBtn.setEnabled(enabled);
            quickBtn.setAlpha(enabled ? 1f : 0.45f);
        }
        if (systemBtn != null) {
            systemBtn.setEnabled(enabled);
            systemBtn.setAlpha(enabled ? 1f : 0.45f);
        }
        if (fallbackBtn != null) {
            fallbackBtn.setEnabled(enabled);
            fallbackBtn.setAlpha(enabled ? 1f : 0.45f);
        }
        if (pickBtn != null) {
            pickBtn.setEnabled(enabled);
            pickBtn.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    @Override protected void onDestroy() {
        closed = true;
        try { Shizuku.removeRequestPermissionResultListener(shizukuPermCb); } catch (Throwable ignored) {}
        if (receiverRegistered) {
            try { unregisterReceiver(installReceiver); } catch (Throwable ignored) {}
            receiverRegistered = false;
        }
        super.onDestroy();
    }

    /** Kept as manifest compatibility fallback if invoked externally. */
    public static final class Result extends Activity {
        @Override protected void onCreate(Bundle saved) {
            super.onCreate(saved);
            Intent data = getIntent();
            int status = data.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = data.getParcelableExtra(Intent.EXTRA_INTENT);
                try { if (confirm != null) startActivity(confirm); }
                catch (RuntimeException e) { message("Не удалось открыть подтверждение Android"); }
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                message("Приложение установлено");
            } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                message("Установка отклонена: "
                        + ShizukuHelper.formatInstallErrorRu(data.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)));
            }
            finish();
        }
        private void message(String text) {
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        }
    }
}
