package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.kaiserdev.geminitrigger.drivers.OemDriverRegistry;
import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reassess on a new process. No network, polling, settings writes or restart alarms. */
final class GestureProtection {
    private static final AtomicBoolean checked = new AtomicBoolean();
    private static volatile boolean pressureDetected;

    private GestureProtection() {}

    static boolean supportsAuto(String driver) {
        return OemInterceptionDriver.DRIVER_ORIGINOS_VIVO.equals(driver)
                || OemInterceptionDriver.DRIVER_ORIGINOS_IQOO.equals(driver);
    }

    static boolean shouldProtect(boolean explicit, boolean requested, boolean defaultOn,
                                 boolean autoSupported, boolean evicted, boolean connected) {
        if (explicit) return requested;
        return defaultOn || (autoSupported && evicted && connected);
    }

    static boolean automatic(Context ctx) {
        return pressureDetected && GeminiPowerService.instance != null
                && supportsAuto(OemDriverRegistry.getActiveDriver(ctx).getDriverId())
                && !GeminiPowerService.getPrefs(ctx).contains(GeminiPowerService.PREF_KEEP_ALIVE_SHIELD);
    }

    static boolean enabled(Context ctx) {
        if (ctx == null || !BootReceiver.isUserStorageUnlocked(ctx)) return false;
        SharedPreferences prefs = GeminiPowerService.getPrefs(ctx);
        String key = GeminiPowerService.PREF_KEEP_ALIVE_SHIELD;
        OemInterceptionDriver driver = OemDriverRegistry.getActiveDriver(ctx);
        return shouldProtect(prefs.contains(key), GeminiPowerService.isPrefEnabled(ctx, key, false),
                driver.isKeepAliveShieldDefaultOn(), supportsAuto(driver.getDriverId()),
                pressureDetected, GeminiPowerService.instance != null);
    }

    static void selectAuto(Context context) {
        GeminiPowerService.getPrefs(context).edit().remove(GeminiPowerService.PREF_KEEP_ALIVE_SHIELD).apply();
        GeminiPowerService current = GeminiPowerService.instance;
        if (current != null && GeminiPowerService.isMasterEnabled(context)) checkOnConnect(current);
        KeepAliveShieldService.syncState(context);
    }

    static void checkOnConnect(GeminiPowerService service) {
        if (checked.get() || !supportsAuto(service.getActiveDriver().getDriverId())
                || GeminiPowerService.getPrefs(service).contains(GeminiPowerService.PREF_KEEP_ALIVE_SHIELD)
                || !checked.compareAndSet(false, true)) return;
        Context app = service.getApplicationContext();
        new Thread(() -> {
            boolean repeated = LocalExitHistory.repeatedEvictions(
                    LocalExitHistory.read(app), System.currentTimeMillis());
            if (!repeated) return;
            new Handler(Looper.getMainLooper()).post(() -> {
                pressureDetected = true;
                GeminiPowerService current = GeminiPowerService.instance;
                if (current != null && automatic(app) && GeminiPowerService.isMasterEnabled(app)) {
                    KeepAliveShieldService.syncState(app);
                    current.notifyStatusChanged();
                }
            });
        }, "KaiAssist-ExitCheck").start();
    }
}
