package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.util.Log;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuProvider;

public class ShizukuHelper {

    private static final String TAG = "ShizukuHelper";
    public static final int SHIZUKU_REQ_CODE = 8801;
    public static final String PREF_SHIZUKU_AUTOCONFIG_DONE = "pref_shizuku_autoconfig_done";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static volatile Handler mainHandler;
    private static Handler mainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        return h;
    }

    public enum State {
        NOT_INSTALLED,
        NOT_RUNNING,
        NO_PERMISSION,
        READY
    }

    public interface AutoConfigCallback {
        void onProgress(String message);
        void onComplete(boolean success, String message);
    }

    public static class ExecResult {
        public int exitCode;
        public String stdout = "";
        public String stderr = "";

        public boolean isSuccess() {
            return exitCode == 0;
        }

        @Override
        public String toString() {
            return "ExecResult{code=" + exitCode + ", stdout='" + stdout + "', stderr='" + stderr + "'}";
        }
    }

    private static final Object BRIDGE_LOCK = new Object();
    private static volatile IShizukuShellBridge boundBridge = null;
    private static volatile CountDownLatch pendingBindLatch = null;
    private static volatile Shizuku.UserServiceArgs activeArgs = null;
    private static final ServiceConnection USER_SERVICE_CONN = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (service != null && service.pingBinder()) {
                boundBridge = IShizukuShellBridge.Stub.asInterface(service);
            } else {
                boundBridge = null;
            }
            CountDownLatch latch = pendingBindLatch;
            if (latch != null) {
                latch.countDown();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundBridge = null;
        }
    };

    public static boolean isShizukuInstalled(Context context) {
        if (context == null) {
            return false;
        }
        try {
            context.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    private static volatile long lastBinderRequestElapsedMs = 0L;
    private static volatile boolean binderRequestedInProcess = false;

    public static void tryRequestBinderSync(Context context) {
        if (context == null || isBinderAlive()) {
            binderRequestedInProcess = false;
            return;
        }
        if (binderRequestedInProcess) {
            return;
        }
        binderRequestedInProcess = true;
        try {
            ShizukuProvider.requestBinderForNonProviderProcess(context.getApplicationContext());
        } catch (Throwable ignored) {
        }
    }

    /**
     * Non-blocking binder request safe for UI lifecycle (onCreate/onResume).
     * Never blocks the main thread on cross-process ContentResolver.call() if Shizuku is frozen after reboot/force-stop,
     * and prevents leaking repeated BroadcastReceivers inside ShizukuProvider.
     */
    public static void requestBinderAsync(Context context) {
        if (context == null || isBinderAlive()) {
            binderRequestedInProcess = false;
            return;
        }
        if (binderRequestedInProcess) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if ((now - lastBinderRequestElapsedMs) < 2500L) {
            return;
        }
        lastBinderRequestElapsedMs = now;
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            if (!isBinderAlive()) {
                tryRequestBinderSync(appCtx);
            }
        });
    }

    public static boolean hasPermission() {
        try {
            if (!isBinderAlive()) {
                return false;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static State getState(Context context) {
        if (!isShizukuInstalled(context)) {
            return State.NOT_INSTALLED;
        }
        if (!isBinderAlive()) {
            return State.NOT_RUNNING;
        }
        if (!hasPermission()) {
            return State.NO_PERMISSION;
        }
        return State.READY;
    }

    public static boolean isFullyConfigured(Context context) {
        if (context == null) {
            return false;
        }
        boolean writeSecure = context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
        return writeSecure && !GestureSetupCheck.checking() && GestureSetupCheck.read(context).ready();
    }

    static boolean containsService(String value, String pkg, String cls) {
        if (value == null || value.isEmpty()) return false;
        String full = pkg + "/" + cls;
        String shortForm = cls.startsWith(pkg + ".") ? pkg + "/" + cls.substring(pkg.length()) : full;
        for (String part : value.split(":")) {
            if (full.equals(part.trim()) || shortForm.equals(part.trim())) return true;
        }
        return false;
    }

    public static boolean isAccessibilityServiceListed(Context context) {
        if (context == null) return false;
        try {
            return containsService(Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), context.getPackageName(),
                    GeminiPowerService.class.getName());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    static String accessibilityHint(Context context) {
        return GestureSetupCheck.hint(GestureSetupCheck.result(GestureSetupCheck.read(context)));
    }

    // A null result means no write. An empty list while accessibility is active
    // may be a transient or filtered read, so require system confirmation.
    static String serviceListForSetup(String before, String current, boolean accessibilityOn,
                                      String pkg, String cls) {
        if (!java.util.Objects.equals(before, current) || containsService(current, pkg, cls)) return null;
        String component = pkg + "/" + cls;
        if (current == null || current.trim().isEmpty() || "null".equals(current.trim())) {
            return accessibilityOn ? null : component;
        }
        return current + ":" + component;
    }

    // Only the explicit setup action may add KaiAssist. Never remove an existing service.
    private static void addServiceDuringSetup(Context context) {
        if (GeminiPowerService.instance != null) return;
        try {
            android.content.ContentResolver cr = context.getContentResolver();
            String key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES;
            String value = Settings.Secure.getString(cr, key);
            String pkg = context.getPackageName();
            String cls = GeminiPowerService.class.getName();
            boolean active = Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 0;
            String next = serviceListForSetup(value, Settings.Secure.getString(cr, key), active, pkg, cls);
            if (next != null && GeminiPowerService.instance == null) {
                Settings.Secure.putString(cr, key, next);
            }
        } catch (RuntimeException denied) {
            // OEM permission policy can require confirmation in Settings.
        }
    }

    public static void requestPermission(int requestCode) {
        try {
            if (isBinderAlive()) {
                Shizuku.requestPermission(requestCode);
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to request Shizuku permission", t);
        }
    }

    private static IShizukuShellBridge acquireUserServiceBridge(Context context) {
        if (!isBinderAlive() || !hasPermission()) {
            return null;
        }
        IShizukuShellBridge current = boundBridge;
        if (current != null && current.asBinder().pingBinder()) {
            return current;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return null;
        }
        synchronized (BRIDGE_LOCK) {
            current = boundBridge;
            if (current != null && current.asBinder().pingBinder()) {
                return current;
            }
            try {
                String pkg = context != null ? context.getPackageName() : "com.kaiserdev.geminitrigger";
                int vCode = 29;
                if (context != null) {
                    try {
                        PackageInfo pi = context.getPackageManager().getPackageInfo(pkg, 0);
                        vCode = (int) pi.getLongVersionCode();
                    } catch (Throwable ignored) {
                    }
                }
                final CountDownLatch latch = new CountDownLatch(1);
                pendingBindLatch = latch;
                final Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                        new ComponentName(pkg, ShizukuUserService.class.getName())
                )
                        .daemon(false)
                        .processNameSuffix("shizuku_shell")
                        .debuggable(false)
                        .version(vCode);
                activeArgs = args;
                mainHandler().post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Shizuku.bindUserService(args, USER_SERVICE_CONN);
                        } catch (Throwable t) {
                            Log.w(TAG, "bindUserService error", t);
                            latch.countDown();
                        }
                    }
                });
                latch.await(3200, TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                Log.w(TAG, "acquireUserServiceBridge interrupted", t);
            }
            return boundBridge;
        }
    }

    public static void unbindUserServiceSafe() {
        try {
            Shizuku.UserServiceArgs args = activeArgs;
            if (args != null && isBinderAlive()) {
                Shizuku.unbindUserService(args, USER_SERVICE_CONN, true);
            }
        } catch (Throwable ignored) {
        } finally {
            boundBridge = null;
        }
    }

    /** Triggers binder sync on a background thread and waits briefly for Shizuku binder to respond. */
    public static boolean waitForBinderSync(Context context, long maxWaitMs) {
        if (isBinderAlive()) return true;
        if (context == null || !isShizukuInstalled(context)) return false;
        tryRequestBinderSync(context);
        long deadline = android.os.SystemClock.elapsedRealtime() + Math.max(0L, maxWaitMs);
        while (!isBinderAlive() && android.os.SystemClock.elapsedRealtime() < deadline) {
            try { Thread.sleep(60L); } catch (InterruptedException e) { break; }
        }
        return isBinderAlive();
    }

    static String installConfirmedApks(Context ctx, java.io.File[] files) throws Exception {
        if (files.length < 1 || files.length > InstallerArchive.MAX_PARTS) return "Некорректный комплект APK.";
        if (!isBinderAlive()) waitForBinderSync(ctx, 1600L);
        if (!isBinderAlive()) return "Служба Shizuku не запущена";
        if (!hasPermission()) return "Нет разрешения Shizuku для KaiAssist";
        IShizukuShellBridge service = acquireUserServiceBridge(ctx);
        if (service == null) return "Не удалось подключиться к службе Shizuku";
        ParcelFileDescriptor[] fd = new ParcelFileDescriptor[files.length];
        try {
            for (int i = 0; i < files.length; i++) {
                fd[i] = ParcelFileDescriptor.open(files[i], ParcelFileDescriptor.MODE_READ_ONLY);
            }
            String res = fd.length == 1 ? service.installApk(fd[0]) : service.installSet(fd);
            return "".equals(res) ? "" : formatInstallErrorRu(res);
        } catch (android.os.RemoteException dead) {
            boundBridge = null;
            return "Связь с Shizuku прервалась. Проверьте, установлено ли приложение.";
        } finally {
            for (ParcelFileDescriptor f : fd) if (f != null) try { f.close(); } catch (java.io.IOException ignored) {}
        }
    }

    /** Pure-JVM decoder for Android PackageManager / PackageInstaller errors into readable Russian. */
    public static String formatInstallErrorRu(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "Android отклонил установку";
        String u = raw.toUpperCase(java.util.Locale.ROOT);
        if (u.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE")
                || u.contains("INCONSISTENT_CERTIFICATES")
                || u.contains("SIGNATURE")) {
            return "Конфликт подписи. Получите обновление из того же источника, что и установленное приложение.";
        }
        if (u.contains("INSTALL_FAILED_VERSION_DOWNGRADE")) {
            return "Уже установлена более новая версия этого приложения.";
        }
        if (u.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE")) {
            return "Недостаточно свободного места на устройстве.";
        }
        if (u.contains("INSTALL_FAILED_NO_MATCHING_ABIS")) {
            return "Этот APK не подходит для процессора вашего смартфона (ABI).";
        }
        if (u.contains("INSTALL_FAILED_OLDER_SDK") || u.contains("INSTALL_FAILED_NEWER_SDK")) {
            return "Этот APK несовместим с вашей версией Android.";
        }
        if (u.contains("INSTALL_FAILED_USER_RESTRICTED") || u.contains("INSTALL_FAILED_ABORTED")) {
            return "Установка отменена или заблокирована системной защитой.";
        }
        if (u.contains("INSTALL_PARSE_FAILED")) {
            return "Файл APK повреждён, неполный или не является установочным пакетом.";
        }
        if (u.contains("INSTALL_FAILED_ALREADY_EXISTS")) {
            return "Приложение уже установлено с другой конфигурацией.";
        }
        return raw.trim();
    }

    // A user gesture cannot be queued behind a slow Shizuku bind or replayed after an
    // ambiguous IPC failure. Revalidate *after* binding and send at most one key.
    static int requestGoogleAssist(Context c, java.util.function.BooleanSupplier valid) {
        if (!hasPermission()) return GoogleAssistPanel.UNAVAILABLE;
        IShizukuShellBridge bridge = acquireUserServiceBridge(c);
        if (!valid.getAsBoolean()) return GoogleAssistPanel.CANCELLED;
        try {
            ExecResult result = bridge != null ? bridge.execShell(GoogleAssistPanel.ASSIST_KEY)
                    : execViaRemoteProcessFallback(GoogleAssistPanel.ASSIST_KEY);
            if (result == null) return GoogleAssistPanel.UNCERTAIN;
            if (result.exitCode == GoogleAssistPanel.ROLE_CHANGED) return GoogleAssistPanel.ROLE_CHANGED;
            return result.isSuccess() ? 0 : GoogleAssistPanel.UNCERTAIN;
        } catch (Exception unknown) {
            return GoogleAssistPanel.UNCERTAIN;
        }
    }

    public static ExecResult exec(String command) {
        return exec(null, command);
    }

    public static ExecResult exec(Context context, String command) {
        ExecResult res = new ExecResult();
        if (!isBinderAlive()) {
            res.exitCode = -1;
            res.stderr = "Сервер Shizuku не подключен или не запущен";
            return res;
        }
        if (!hasPermission()) {
            res.exitCode = -2;
            res.stderr = "Нет разрешения Shizuku";
            return res;
        }

        // Primary official channel: Shizuku.bindUserService() AIDL bridge
        IShizukuShellBridge bridge = acquireUserServiceBridge(context);
        if (bridge != null) {
            try {
                ExecResult r = bridge.execShell(command);
                if (r != null) {
                    return r;
                }
            } catch (Throwable t) {
                Log.w(TAG, "UserService exec failed, resetting bridge: " + t.getMessage());
                boundBridge = null;
            }
        }

        // Secondary fallback if legacy Shizuku / pre-UserService server prevents bindUserService
        return execViaRemoteProcessFallback(command);
    }

    private static ExecResult execViaRemoteProcessFallback(String command) {
        ExecResult res = new ExecResult();
        try {
            IShizukuService service = IShizukuService.Stub.asInterface(Shizuku.getBinder());
            if (service == null) {
                res.exitCode = -3;
                res.stderr = "IShizukuService binder is null";
                return res;
            }
            IRemoteProcess process = service.newProcess(new String[]{"sh", "-c", command}, null, null);
            if (process == null) {
                res.exitCode = -4;
                res.stderr = "Не удалось создать удаленный процесс Shizuku";
                return res;
            }

            final StringBuilder outSb = new StringBuilder();
            final StringBuilder errSb = new StringBuilder();

            Thread tOut = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(process.getInputStream());
                         BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            outSb.append(line).append('\n');
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });

            Thread tErr = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(process.getErrorStream());
                         BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            errSb.append(line).append('\n');
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });

            tOut.start();
            tErr.start();

            res.exitCode = process.waitFor();
            tOut.join(3000);
            tErr.join(3000);

            res.stdout = outSb.toString().trim();
            res.stderr = errSb.toString().trim();
            return res;
        } catch (Throwable t) {
            Log.e(TAG, "exec error for [" + command + "]", t);
            res.exitCode = -5;
            res.stderr = t.getMessage();
            return res;
        }
    }

    public static void runAutoConfigure(final Context context, final AutoConfigCallback callback) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!isBinderAlive() || !hasPermission()) {
                    postComplete(callback, false, "Сначала запустите Shizuku и выдайте разрешение этому приложению.");
                    return;
                }

                try {
                    String pkg = appCtx.getPackageName();
                    postProgress(callback, "Подключение UserService Shizuku...");

                    // Test privilege channel & grant WRITE_SECURE_SETTINGS
                    postProgress(callback, "Выдача системного права WRITE_SECURE_SETTINGS...");
                    ExecResult grantRes = exec(appCtx, "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS");
                    if (!grantRes.isSuccess()) {
                        String errLow = (grantRes.stderr != null ? grantRes.stderr : "").toLowerCase();
                        String hint = "";
                        if (errLow.contains("securityexception")
                                || errLow.contains("user")
                                || errLow.contains("permission")) {
                            String romLabel = RomProfile.getOsShortLabel(appCtx);
                            hint = "\n\nПодсказка для " + romLabel
                                    + ": включите в Меню разработчика пункт «Отключение мониторинга разрешений» (Disable permission monitoring) или запустите Setup_Gemini_OriginOS.bat через ПК.";
                        }
                        String detail = !errLow.isEmpty() ? grantRes.stderr : ("Код выхода: " + grantRes.exitCode);
                        postComplete(callback, false, "Система отклонила выдачу WRITE_SECURE_SETTINGS:\n" + detail + hint);
                        return;
                    }

                    exec(appCtx, "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS");
                    exec(appCtx, "cmd appops set " + pkg + " WRITE_SETTINGS allow");
                    exec(appCtx, "cmd appops set " + pkg + " SYSTEM_ALERT_WINDOW allow");
                    exec(appCtx, "cmd appops set " + pkg + " ACCESS_RESTRICTED_SETTINGS allow");
                    exec(appCtx, "cmd appops set " + pkg + " POST_NOTIFICATION allow");
                    exec(appCtx, "cmd appops set " + pkg + " RUN_IN_BACKGROUND allow");
                    exec(appCtx, "cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow");
                    exec(appCtx, "cmd appops set " + pkg + " START_FOREGROUND allow");
                    exec(appCtx, "cmd appops set " + pkg + " WAKE_LOCK allow");
                    exec(appCtx, "cmd appops set " + pkg + " AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore");
                    exec(appCtx, "cmd appops set " + pkg + " SYSTEM_EXEMPT_FROM_HIBERNATION allow");
                    exec(appCtx, "cmd app_hibernation set-state " + pkg + " false");
                    exec(appCtx, "am set-standby-bucket " + pkg + " active");

                    postProgress(callback, "Отключение ограничений энергосбережения (Doze / Athena / PEM)...");
                    exec(appCtx, "dumpsys deviceidle whitelist +" + pkg);
                    exec(appCtx, "dumpsys deviceidle whitelist +com.google.android.googlequicksearchbox");
                    exec(appCtx, "dumpsys deviceidle whitelist +com.google.android.apps.bard");
                    exec(appCtx, "cmd appops set com.google.android.googlequicksearchbox RUN_IN_BACKGROUND allow");
                    exec(appCtx, "cmd appops set com.google.android.googlequicksearchbox RUN_ANY_IN_BACKGROUND allow");
                    exec(appCtx, "am set-standby-bucket com.google.android.googlequicksearchbox active");
                    exec(appCtx, "am set-standby-bucket com.google.android.apps.bard active");

                    if (!ChatGptPowerSession.isChatGptService(appCtx)) {
                        postProgress(callback, "Назначение Google / Gemini ассистентом...");
                        String gsaVis = "com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService";
                        String gsaRec = "com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService";
                        exec(appCtx, "cmd role add-role-holder --user 0 android.app.role.ASSISTANT com.google.android.googlequicksearchbox");
                        exec(appCtx, "settings put secure assistant " + gsaVis);
                        exec(appCtx, "settings put secure voice_interaction_service " + gsaVis);
                        exec(appCtx, "settings put secure voice_recognition_service " + gsaRec);
                        exec(appCtx, "settings put secure assist_structure_enabled 1");
                        exec(appCtx, "settings put secure assist_screenshot_enabled 1");
                    } else {
                        postProgress(callback, "Сохранение службы ChatGPT и защита от сна...");
                        exec(appCtx, "dumpsys deviceidle whitelist +" + ChatGptPowerSession.PACKAGE);
                        exec(appCtx, "cmd appops set " + ChatGptPowerSession.PACKAGE + " RUN_IN_BACKGROUND allow");
                        exec(appCtx, "cmd appops set " + ChatGptPowerSession.PACKAGE + " RUN_ANY_IN_BACKGROUND allow");
                        exec(appCtx, "am set-standby-bucket " + ChatGptPowerSession.PACKAGE + " active");
                    }

                    postProgress(callback, "Автоактивация службы Спец. возможностей...");
                    GestureSetupCheck.Trial check = GestureSetupCheck.startAuto(appCtx);
                    addServiceDuringSetup(appCtx);

                    OemInterceptionDriver activeDrv = OemDriverRegistry.getActiveDriver(appCtx);
                    String osName = activeDrv.getDisplayRomName(OemDriverRegistry.getFingerprint(appCtx));
                    postProgress(callback, "Привязка кнопки питания " + osName + "...");
                    String oemCmd = activeDrv.buildShizukuPowerKeyCommands();
                    if (oemCmd != null && !oemCmd.isEmpty()) {
                        exec(appCtx, oemCmd);
                    }

                    // A transient bind can be followed by a settings rollback within seconds.
                    // Verify on this worker. Do not retry the setting or hold the main thread.
                    postProgress(callback, "Проверяем, остаётся ли служба включённой в течение 8 секунд…");
                    long started = android.os.SystemClock.elapsedRealtime();
                    for (;;) {
                        GestureSetupCheck.State sample = GestureSetupCheck.read(appCtx);
                        long at = android.os.SystemClock.elapsedRealtime();
                        check.observe(sample, at);
                        if (check.stable(at) || at - started >= 12_000L) break;
                        Thread.sleep(250L);
                    }
                    mainHandler().post(() -> {
                        GestureSetupCheck.endAuto();
                        boolean hasSecure = appCtx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                                == PackageManager.PERMISSION_GRANTED;
                        GestureSetupCheck.State current = GestureSetupCheck.read(appCtx);
                        long at = android.os.SystemClock.elapsedRealtime();
                        check.observe(current, at);
                        boolean ready = hasSecure && current.ready() && check.stable(at);
                        GeminiPowerService.setPrefEnabled(appCtx, PREF_SHIZUKU_AUTOCONFIG_DONE, ready);
                        TriggerActivity.ensureSystemSettingsIfPermitted(appCtx);
                        if (callback != null) {
                            callback.onComplete(ready, ready
                                    ? "Системные права выданы. Служба жестов подключена."
                                    : !hasSecure ? "Android не подтвердил выдачу WRITE_SECURE_SETTINGS."
                                    : current.ready() ? "Служба подключилась с задержкой. Проверьте её ещё раз в мастере настройки."
                                    : GestureSetupCheck.hint(check.result(current)));
                        }
                    });
                } catch (final Throwable t) {
                    GestureSetupCheck.endAuto();
                    postComplete(callback, false, "Ошибка авто-настройки: " + t.getMessage());
                }
            }
        });
    }

    private static void postProgress(final AutoConfigCallback callback, final String message) {
        mainHandler().post(new Runnable() {
            @Override
            public void run() {
                if (callback != null) {
                    callback.onProgress(message);
                }
            }
        });
    }

    private static void postComplete(final AutoConfigCallback callback, final boolean ok, final String message) {
        mainHandler().post(new Runnable() {
            @Override
            public void run() {
                if (callback != null) {
                    callback.onComplete(ok, message);
                }
            }
        });
    }
}
