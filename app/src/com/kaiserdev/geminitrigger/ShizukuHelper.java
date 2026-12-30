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

    /** Reads live Android AudioService Multi-Audio Focus state via Shizuku UserService (1=ON, 0=OFF, -1=unavailable). */
    public static int getSystemMultiAudioFocus(Context context) {
        if (!isBinderAlive() || !hasPermission()) return -1;
        for (int attempt = 0; attempt < 2; attempt++) {
            IShizukuShellBridge bridge = acquireUserServiceBridge(context);
            if (bridge == null) break;
            try {
                int st = bridge.getMultiAudioFocus();
                if (st == 0 || st == 1) return st;
                break;
            } catch (Throwable t) {
                Log.w(TAG, "getMultiAudioFocus bridge retry: " + t.getMessage());
                boundBridge = null;
            }
        }
        ExecResult r = exec(context, "dumpsys audio | grep -i 'Multi Audio Focus enabled' | head -n 1");
        if (r != null && r.stdout != null) {
            return MultiAudioEngine.parseMultiAudioFocusDump(r.stdout);
        }
        return -1;
    }

    /** Toggles Android AudioService Multi-Audio Focus immediately via Shizuku UserService (1=ON, 0=OFF, -1=failed). */
    public static int setSystemMultiAudioFocus(Context context, boolean enabled) {
        if (!isBinderAlive() || !hasPermission()) return -1;
        for (int attempt = 0; attempt < 2; attempt++) {
            IShizukuShellBridge bridge = acquireUserServiceBridge(context);
            if (bridge == null) break;
            try {
                return bridge.setMultiAudioFocus(enabled);
            } catch (Throwable t) {
                Log.w(TAG, "setMultiAudioFocus bridge retry: " + t.getMessage());
                boundBridge = null;
            }
        }
        return -1;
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

    private static final java.util.concurrent.atomic.AtomicBoolean configuring =
            new java.util.concurrent.atomic.AtomicBoolean();

    static boolean configuring() { return configuring.get(); }

    static void runAutoConfigure(Context context, SetupPlan plan, AutoConfigCallback callback) {
        final Context app = context.getApplicationContext();
        if (plan == null || plan.size() == 0 || !configuring.compareAndSet(false, true)) {
            postComplete(callback, false, L10n.pick("Проверьте выбор или дождитесь завершения настройки.",
                    "Check your selection or wait for the previous setup to finish."));
            return;
        }
        EXECUTOR.execute(() -> {
            boolean ok = false;
            String message;
            try {
                if (!app.getSystemService(android.os.UserManager.class).isSystemUser()) {
                    message = L10n.pick("Для дополнительного профиля измените доступ вручную в Android.",
                            "Manage permissions manually for a secondary profile.");
                } else if (!hasPermission()) {
                    message = L10n.pick("Запустите Shizuku и предоставьте доступ.", "Start Shizuku and grant access.");
                } else if (plan.needsSecure(hasSecure(app))) {
                    message = L10n.pick("Для службы нужны расширенные настройки. Её можно включить вручную в Android.",
                            "Enable secure settings or turn on the service manually in Android.");
                } else if (!RestoreScope.save(app, plan)) {
                    message = L10n.pick("Не удалось сохранить выбор.", "Could not save your selection.");
                } else {
                    StringBuilder report = new StringBuilder();
                    int[] failures = {0};
                    plan.run(step -> {
                        String name = L10n.pick(step.ru, step.en);
                        postProgress(callback, name);
                        String problem;
                        try {
                            problem = hasPermission() ? applyStep(app, step, callback)
                                    : L10n.pick("нет связи с Shizuku", "Shizuku unavailable");
                        } catch (RuntimeException error) {
                            problem = L10n.pick("проверьте в Android", "check in Android");
                        }
                        if (problem != null) failures[0]++;
                        if (report.length() > 0) report.append('\n');
                        report.append(problem == null ? "✓ " : "• ").append(name);
                        if (problem != null) report.append(" — ").append(problem);
                    });
                    ok = failures[0] == 0;
                    message = report.toString();
                    if (plan.has(SetupPlan.Step.GESTURES)) {
                        GeminiPowerService.setPrefEnabled(app, PREF_SHIZUKU_AUTOCONFIG_DONE,
                                hasSecure(app) && GestureSetupCheck.read(app).ready() && ok);
                    }
                }
            } catch (RuntimeException failed) {
                message = L10n.pick("Проверьте состояние доступа в Android.", "Check permissions in Android.");
            } finally {
                configuring.set(false);
            }
            postComplete(callback, ok, message);
        });
    }

    private static boolean hasSecure(Context app) {
        return app.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    // Only the requested action is performed. A failed prerequisite never grants another right.
    private static String applyStep(Context app, SetupPlan.Step step, AutoConfigCallback cb) {
        String pkg = app.getPackageName();
        String denied = L10n.pick("Android не подтвердил, проверьте вручную", "not confirmed by Android, check manually");
        switch (step) {
            case SECURE:
                if (!hasSecure(app)) exec(app, "pm grant " + pkg + " android.permission.WRITE_SECURE_SETTINGS");
                return hasSecure(app) ? null : denied;
            case NOTIFY:
                if (android.os.Build.VERSION.SDK_INT >= 33)
                    exec(app, "pm grant " + pkg + " android.permission.POST_NOTIFICATIONS");
                else exec(app, "cmd appops set " + pkg + " POST_NOTIFICATION allow");
                return app.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled() ? null : denied;
            case WRITE:
                exec(app, "cmd appops set " + pkg + " WRITE_SETTINGS allow");
                return Settings.System.canWrite(app) ? null : denied;
            case OVERLAY:
                exec(app, "cmd appops set " + pkg + " SYSTEM_ALERT_WINDOW allow");
                return OverlayPermission.granted(app) ? null : denied;
            case BATTERY:
                exec(app, "dumpsys deviceidle whitelist +" + pkg);
                return app.getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(pkg) ? null : denied;
            case GESTURES:
                if (!hasSecure(app)) return L10n.pick("включите в спецвозможностях", "enable in Accessibility");
                return verifyGestureSetup(app, cb);
            case POWER:
                String cmd = OemDriverRegistry.getActiveDriver(app).buildShizukuPowerKeyCommands();
                if (cmd == null || cmd.trim().isEmpty()) return L10n.pick("не поддерживается", "not supported");
                if (!exec(app, cmd).isSuccess()) return denied;
                return Settings.Global.getInt(app.getContentResolver(), "power_button_long_press", -1) == 5
                        ? null : denied;
            case GOOGLE:
                if (ChatGptPowerSession.isChatGptService(app))
                    return L10n.pick("оставлена служба ChatGPT", "kept the ChatGPT service");
                String google = "com.google.android.googlequicksearchbox";
                try { app.getPackageManager().getApplicationInfo(google, 0); }
                catch (PackageManager.NameNotFoundException missing) {
                    return L10n.pick("Google не установлен", "Google is not installed");
                }
                String vis = google + "/com.google.android.voiceinteraction.GsaVoiceInteractionService";
                String rec = google + "/com.google.android.voicesearch.serviceapi.GoogleRecognitionService";
                int user = 0; // Setup above is restricted to the Android system user.
                if (!exec(app, "cmd role add-role-holder --user " + user + " android.app.role.ASSISTANT " + google).isSuccess()
                        || !exec(app, "settings --user " + user + " put secure assistant " + vis).isSuccess()
                        || !exec(app, "settings --user " + user + " put secure voice_interaction_service " + vis).isSuccess()
                        || !exec(app, "settings --user " + user + " put secure voice_recognition_service " + rec).isSuccess())
                    return denied;
                return VoiceAssistInvoker.isGoogleVoiceInteractionActive(app) ? null : denied;
            default: throw new IllegalArgumentException("Invalid action");
        }
    }

    private static String verifyGestureSetup(Context app, AutoConfigCallback cb) {
        GestureSetupCheck.Trial check = GestureSetupCheck.startAuto(app);
        try {
            addServiceDuringSetup(app);
            postProgress(cb, L10n.pick("Проверяем подключение службы в течение 8 секунд…",
                    "Checking the service connection for 8 seconds…"));
            long start = android.os.SystemClock.elapsedRealtime();
            for (;;) {
                GestureSetupCheck.State sample = GestureSetupCheck.read(app);
                long now = android.os.SystemClock.elapsedRealtime();
                check.observe(sample, now);
                if (sample.ready() && check.stable(now)) return null;
                if (now - start >= 12_000L) return GestureSetupCheck.hint(check.result(sample));
                try { Thread.sleep(250L); } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return L10n.pick("проверка прервана", "check interrupted");
                }
            }
        } finally { GestureSetupCheck.endAuto(); }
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
