package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.pm.PackageManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dual-tier GPS / A-GPS Precision Engine for Chinese OriginOS / Vivo smartphones:
 *  Tier 1 (Basic, NO Shizuku & NO Root):
 *    - LocationManager.sendExtraCommand(GPS_PROVIDER): optional delete_aiding_data,
 *      force_time_injection & force_xtra_injection
 *    - Live GnssStatus.Callback + LocationListener satellite monitor (GPS / GLONASS / Galileo / BeiDou, CN0, accuracy)
 *  Tier 2 (Advanced, Shizuku or ADB WRITE_SECURE_SETTINGS):
 *    - Live inspection of Settings.Global (assisted_gps_enabled, assisted_gps_supl_host, assisted_gps_supl_port, ntp_server)
 *    - Pre-apply TCP reachability verification (2.5s timeout) before modifying SUPL host/port
 *    - 1-click SUPL presets (Vodafone / Google / Yandex / Custom) + reliable NTP + factory reset
 */
public final class AgpsManager {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static final String[][] SUPL_PRESETS = new String[][]{
            {"Vodafone SUPL (EU)", "supl.vodafone.com", "7275"},
            {"Google SUPL", "supl.google.com", "7275"},
            {"Яндекс SUPL (РФ)", "supl.yandex.net", "7275"}
    };

    public static final String[][] NTP_PRESETS = new String[][]{
            {"MSK-IX (РФ)", "ntp.msk-ix.ru"},
            {"NTP Pool", "pool.ntp.org"},
            {"Google Time", "time.google.com"}
    };

    public static final class BasicRefreshResult {
        public boolean providerAvailable;
        public boolean deletedOldData;
        public boolean timeInjected;
        public boolean xtraInjected;
        public String message;
    }

    public static final class GnssLiveStats {
        public boolean providerEnabled;
        public int totalSatellites;
        public int usedSatellites;
        public int gpsTotal;
        public int gpsUsed;
        public int glonassTotal;
        public int glonassUsed;
        public int galileoTotal;
        public int galileoUsed;
        public int beidouTotal;
        public int beidouUsed;
        public float avgCn0DbHz;
        public boolean hasFix;
        public float accuracyMeters;
        public double latitude;
        public double longitude;
    }

    public static final class AgpsSystemConfig {
        public boolean assistedGpsEnabled;
        public String suplHost;
        public String suplPort;
        public String ntpServer;
        public boolean canWriteAdvanced;
        public String privilegeSource;
    }

    public interface GnssUpdateListener {
        void onGnssUpdated(GnssLiveStats stats);
    }

    public interface ApplyCallback {
        void onProgress(String status);
        void onComplete(boolean ok, String summary);
    }

    private AgpsManager() {
    }

    public static boolean hasFineLocationPermission(Context context) {
        if (context == null) return false;
        return context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION")
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWriteSecureSettings(Context context) {
        if (context == null) return false;
        return context.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean canUseAdvancedMode(Context context) {
        return hasWriteSecureSettings(context)
                || (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission());
    }

    // ==================== TIER 1: BASIC A-GPS (NO SHIZUKU, NO ROOT) ====================

    public static BasicRefreshResult refreshAgpsBasic(Context context, boolean clearOldAidingData) {
        BasicRefreshResult res = new BasicRefreshResult();
        if (context == null) {
            res.message = "Контекст недоступен";
            return res;
        }
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                res.message = "Служба LocationManager недоступна на устройстве.";
                return res;
            }
            res.providerAvailable = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);

            if (clearOldAidingData) {
                try {
                    res.deletedOldData = lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "delete_aiding_data", null);
                } catch (Throwable ignored) {
                }
            }
            try {
                res.timeInjected = lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_time_injection", null);
            } catch (Throwable ignored) {
            }
            try {
                res.xtraInjected = lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "force_xtra_injection", null);
            } catch (Throwable ignored) {
            }

            StringBuilder sb = new StringBuilder();
            if (!res.providerAvailable) {
                sb.append("Внимание: Геолокация (GPS) выключена в шторке — включите её для фикса.\n");
            }
            if (clearOldAidingData) {
                sb.append("• Сброс старых данных (delete_aiding_data): ")
                        .append(res.deletedOldData ? "OK" : "отклонено HAL").append("\n");
            }
            sb.append("• Синхронизация времени (force_time_injection): ")
                    .append(res.timeInjected ? "запрос отправлен" : "отклонено HAL").append("\n");
            sb.append("• Загрузка альманахов XTRA (force_xtra_injection): ")
                    .append(res.xtraInjected ? "запрос отправлен" : "отклонено HAL");
            if (res.timeInjected || res.xtraInjected) {
                sb.append("\nВыйдите на открытое небо или к окну на 15–30 сек для фикса.");
            }
            res.message = sb.toString();
        } catch (SecurityException se) {
            res.message = "Нужно разрешение на точную геолокацию (ACCESS_FINE_LOCATION).";
        } catch (Throwable t) {
            res.message = "Ошибка A-GPS команды: " + t.getMessage();
        }
        return res;
    }

    /**
     * Leak-free GNSS satellite + fix monitor. Must be stopped in Dialog.onDismiss().
     */
    public static final class GnssMonitorSession {
        private final Context appCtx;
        private final LocationManager lm;
        private final GnssUpdateListener listener;
        private final GnssLiveStats stats = new GnssLiveStats();
        private GnssStatus.Callback gnssCallback;
        private LocationListener locationListener;
        private boolean started = false;

        public GnssMonitorSession(Context context, GnssUpdateListener listener) {
            this.appCtx = context.getApplicationContext();
            this.lm = (LocationManager) appCtx.getSystemService(Context.LOCATION_SERVICE);
            this.listener = listener;
        }

        public boolean start() {
            if (started || lm == null || !hasFineLocationPermission(appCtx)) {
                return false;
            }
            try {
                stats.providerEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    gnssCallback = new GnssStatus.Callback() {
                        @Override
                        public void onSatelliteStatusChanged(GnssStatus status) {
                            if (status == null || !started) return;
                            int count = status.getSatelliteCount();
                            int used = 0;
                            int gpsT = 0, gpsU = 0;
                            int gloT = 0, gloU = 0;
                            int galT = 0, galU = 0;
                            int bdsT = 0, bdsU = 0;
                            float cn0Sum = 0f;
                            int cn0Count = 0;

                            for (int i = 0; i < count; i++) {
                                boolean inFix = status.usedInFix(i);
                                if (inFix) used++;
                                float cn0 = status.getCn0DbHz(i);
                                if (cn0 > 0f) {
                                    cn0Sum += cn0;
                                    cn0Count++;
                                }
                                int cType = status.getConstellationType(i);
                                if (cType == GnssStatus.CONSTELLATION_GPS) {
                                    gpsT++;
                                    if (inFix) gpsU++;
                                } else if (cType == GnssStatus.CONSTELLATION_GLONASS) {
                                    gloT++;
                                    if (inFix) gloU++;
                                } else if (cType == GnssStatus.CONSTELLATION_GALILEO) {
                                    galT++;
                                    if (inFix) galU++;
                                } else if (cType == GnssStatus.CONSTELLATION_BEIDOU) {
                                    bdsT++;
                                    if (inFix) bdsU++;
                                }
                            }
                            stats.providerEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
                            stats.totalSatellites = count;
                            stats.usedSatellites = used;
                            stats.gpsTotal = gpsT;
                            stats.gpsUsed = gpsU;
                            stats.glonassTotal = gloT;
                            stats.glonassUsed = gloU;
                            stats.galileoTotal = galT;
                            stats.galileoUsed = galU;
                            stats.beidouTotal = bdsT;
                            stats.beidouUsed = bdsU;
                            stats.avgCn0DbHz = cn0Count > 0 ? (cn0Sum / cn0Count) : 0f;
                            dispatch();
                        }
                    };
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        lm.registerGnssStatusCallback(appCtx.getMainExecutor(), gnssCallback);
                    } else {
                        lm.registerGnssStatusCallback(gnssCallback, MAIN);
                    }
                }

                locationListener = new LocationListener() {
                    @Override
                    public void onLocationChanged(Location location) {
                        if (location == null || !started) return;
                        stats.providerEnabled = true;
                        stats.hasFix = true;
                        stats.accuracyMeters = location.hasAccuracy() ? location.getAccuracy() : 0f;
                        stats.latitude = location.getLatitude();
                        stats.longitude = location.getLongitude();
                        dispatch();
                    }

                    @Override
                    public void onProviderEnabled(String provider) {
                        stats.providerEnabled = true;
                        dispatch();
                    }

                    @Override
                    public void onProviderDisabled(String provider) {
                        stats.providerEnabled = false;
                        stats.hasFix = false;
                        dispatch();
                    }

                    @Override
                    public void onStatusChanged(String provider, int status, Bundle extras) {
                    }
                };
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener, Looper.getMainLooper());
                }
                started = true;
                dispatch();
                return true;
            } catch (Throwable ignored) {
                stop();
                return false;
            }
        }

        private void dispatch() {
            if (listener != null && started) {
                listener.onGnssUpdated(stats);
            }
        }

        public void stop() {
            started = false;
            if (lm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && gnssCallback != null) {
                    try {
                        lm.unregisterGnssStatusCallback(gnssCallback);
                    } catch (Throwable ignored) {
                    }
                }
                if (locationListener != null) {
                    try {
                        lm.removeUpdates(locationListener);
                    } catch (Throwable ignored) {
                    }
                }
            }
            gnssCallback = null;
            locationListener = null;
        }
    }

    // ==================== TIER 2: ADVANCED SUPL / NTP (SHIZUKU OR ADB) ====================

    public static AgpsSystemConfig readSystemConfig(Context context) {
        AgpsSystemConfig cfg = new AgpsSystemConfig();
        try {
            int agpsEn = Settings.Global.getInt(context.getContentResolver(), "assisted_gps_enabled", 1);
            cfg.assistedGpsEnabled = agpsEn != 0;
            String host = Settings.Global.getString(context.getContentResolver(), "assisted_gps_supl_host");
            String port = Settings.Global.getString(context.getContentResolver(), "assisted_gps_supl_port");
            String ntp = Settings.Global.getString(context.getContentResolver(), "ntp_server");
            cfg.suplHost = (host != null && !host.trim().isEmpty()) ? host.trim() : "Заводской (по умолчанию)";
            cfg.suplPort = (port != null && !port.trim().isEmpty()) ? port.trim() : "7275";
            cfg.ntpServer = (ntp != null && !ntp.trim().isEmpty()) ? ntp.trim() : "Заводской (по умолчанию)";
        } catch (Throwable ignored) {
            cfg.assistedGpsEnabled = true;
            cfg.suplHost = "н/д";
            cfg.suplPort = "7275";
            cfg.ntpServer = "н/д";
        }
        if (hasWriteSecureSettings(context)) {
            cfg.canWriteAdvanced = true;
            cfg.privilegeSource = "WRITE_SECURE_SETTINGS (ADB)";
        } else if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            cfg.canWriteAdvanced = true;
            cfg.privilegeSource = "Shizuku Shell";
        } else {
            cfg.canWriteAdvanced = false;
            cfg.privilegeSource = "Требуется Shizuku или ADB";
        }
        return cfg;
    }

    public static void testAndApplySuplAsync(final Context context,
                                             final String rawHost,
                                             final int port,
                                             final String ntpHost,
                                             final ApplyCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                String host = rawHost != null ? rawHost.trim() : "";
                if (host.isEmpty() || !host.matches("^[a-zA-Z0-9._-]+$") || port <= 0 || port > 65535) {
                    postComplete(cb, false, "Некорректный адрес SUPL. Формат: host:port (например supl.vodafone.com:7275)");
                    return;
                }
                if (!canUseAdvancedMode(appCtx)) {
                    postComplete(cb, false, "Для смены системного SUPL требуется активный Shizuku или право WRITE_SECURE_SETTINGS (через ПК-скрипт / ADB).");
                    return;
                }

                // Mandatory pre-apply TCP reachability check (2.5s timeout) so we never configure a dead server
                postProgress(cb, "Проверка TCP-доступности " + host + ":" + port + "...");
                long rttMs = probeTcpLatency(host, port, 2600);
                if (rttMs < 0L) {
                    postComplete(cb, false, "Сервер " + host + ":" + port
                            + " недоступен из вашей текущей сети (TCP-таймаут). Настройки не изменены — выберите другой пресет.");
                    return;
                }

                postProgress(cb, "Сервер отвечает (" + rttMs + " мс)! Применяем SUPL и NTP...");
                boolean ok = writeGlobalSetting(appCtx, "assisted_gps_enabled", "1")
                        && writeGlobalSetting(appCtx, "assisted_gps_supl_host", host)
                        && writeGlobalSetting(appCtx, "assisted_gps_supl_port", String.valueOf(port));
                if (ok && ntpHost != null && !ntpHost.trim().isEmpty() && ntpHost.trim().matches("^[a-zA-Z0-9._-]+$")) {
                    writeGlobalSetting(appCtx, "ntp_server", ntpHost.trim());
                }

                if (ok) {
                    // Immediately kick time & XTRA injection if location permission is available
                    if (hasFineLocationPermission(appCtx)) {
                        refreshAgpsBasic(appCtx, false);
                    }
                    String ntpInfo = (ntpHost != null && !ntpHost.trim().isEmpty()) ? (" · NTP: " + ntpHost.trim()) : "";
                    postComplete(cb, true, String.format(Locale.US,
                            "Применено: %s:%d (TCP %d мс)%s.\nЗапрошено обновление XTRA и времени.",
                            host, port, rttMs, ntpInfo));
                } else {
                    postComplete(cb, false, "Не удалось записать Settings.Global. Проверьте статус Shizuku / WRITE_SECURE_SETTINGS.");
                }
            }
        });
    }

    public static void resetAgpsToStockAsync(final Context context, final ApplyCallback cb) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                if (!canUseAdvancedMode(appCtx)) {
                    postComplete(cb, false, "Для сброса системных ключей SUPL требуется Shizuku или ADB.");
                    return;
                }
                postProgress(cb, "Сброс SUPL и NTP к заводским настройкам Vivo...");
                boolean ok = deleteGlobalSetting(appCtx, "assisted_gps_supl_host")
                        && deleteGlobalSetting(appCtx, "assisted_gps_supl_port")
                        && deleteGlobalSetting(appCtx, "ntp_server");
                writeGlobalSetting(appCtx, "assisted_gps_enabled", "1");
                postComplete(cb, ok, ok
                        ? "Заводские настройки A-GPS (SUPL / NTP) восстановлены."
                        : "Часть ключей не удалось сбросить — проверьте права Shizuku.");
            }
        });
    }

    private static long probeTcpLatency(String host, int port, int timeoutMs) {
        Socket socket = null;
        try {
            long t0 = android.os.SystemClock.elapsedRealtime();
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
        } catch (Throwable ignored) {
            return -1L;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static boolean writeGlobalSetting(Context ctx, String key, String value) {
        if (hasWriteSecureSettings(ctx)) {
            try {
                Settings.Global.putString(ctx.getContentResolver(), key, value);
                return true;
            } catch (Throwable ignored) {
            }
        }
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            ShizukuHelper.ExecResult r = ShizukuHelper.exec("settings put global " + key + " " + value);
            return r.exitCode == 0;
        }
        return false;
    }

    private static boolean deleteGlobalSetting(Context ctx, String key) {
        if (ShizukuHelper.isBinderAlive() && ShizukuHelper.hasPermission()) {
            ShizukuHelper.ExecResult r = ShizukuHelper.exec("settings delete global " + key);
            if (r.exitCode == 0) return true;
        }
        if (hasWriteSecureSettings(ctx)) {
            try {
                Settings.Global.putString(ctx.getContentResolver(), key, null);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static void postProgress(final ApplyCallback cb, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static void postComplete(final ApplyCallback cb, final boolean ok, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(ok, msg);
            }
        });
    }
}
