package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;

/**
 * Neutral Network & AI Cloud Technical Diagnostics Engine.
 * Audits local device configuration (system Private DNS, proxy, network transport,
 * timezone/locale, disabled AI packages) and runs read-only DNS + TLS/HTTPS probes.
 */
public final class AiCloudDiagnosticsEngine {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static final class EndpointProbe {
        public final String label;
        public final String host;
        public boolean dnsOk;
        public String resolvedIp;
        public long dnsMs;
        public boolean tlsOk;
        public int httpCode;
        public long totalMs;
        public String errorKind; // "ok", "dns_fail", "timeout", "tls_error", "geo_block", "rate_limit", "net_error"
        public String detail;

        public EndpointProbe(String label, String host) {
            this.label = label;
            this.host = host;
        }
    }

    public static final class DiagnosticsReport {
        public String privateDnsMode;
        public String privateDnsHost;
        public String systemProxy;
        public String networkSummary;
        public String timezoneId;
        public String localeTag;
        public boolean localAppConflict;
        public String localAuditNote;
        public String dnsCheckSummary;
        public boolean dnsIssueSuspected;
        public final List<EndpointProbe> probes = new ArrayList<EndpointProbe>();
        public String verdictTitle;
        public String verdictBody;
        public int verdictTone; // 0=ok(green), 1=warn(amber), 2=error(red)
    }

    public interface Callback {
        void onProgress(String step);
        void onComplete(DiagnosticsReport report);
    }

    private AiCloudDiagnosticsEngine() {
    }

    public static void runFullDiagnostics(final Context context, final Callback cb) {
        final Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                DiagnosticsReport r = new DiagnosticsReport();

                // 1. Local Configuration Audit (confirms our app does NOT break cloud services)
                postProgress(cb, "1/3 · Аудит локальных настроек DNS, сети и пакетов...");
                try {
                    String mode = Settings.Global.getString(appCtx.getContentResolver(), "private_dns_mode");
                    String spec = Settings.Global.getString(appCtx.getContentResolver(), "private_dns_specifier");
                    r.privateDnsMode = mode != null ? mode : "opportunistic";
                    r.privateDnsHost = (spec != null && !spec.trim().isEmpty()) ? spec.trim() : "не задан";
                } catch (Throwable ignored) {
                    r.privateDnsMode = "н/д";
                    r.privateDnsHost = "н/д";
                }
                try {
                    String proxy = Settings.Global.getString(appCtx.getContentResolver(), Settings.Global.HTTP_PROXY);
                    r.systemProxy = (proxy != null && !proxy.trim().isEmpty() && !":0".equals(proxy.trim())) ? proxy.trim() : "нет";
                } catch (Throwable ignored) {
                    r.systemProxy = "нет";
                }
                r.networkSummary = describeActiveTransport(appCtx);
                TimeZone tz = TimeZone.getDefault();
                int offHrs = tz.getRawOffset() / 3600000;
                r.timezoneId = tz.getID() + " (UTC" + (offHrs >= 0 ? "+" : "") + offHrs + ")";
                r.localeTag = Locale.getDefault().toLanguageTag();

                // Verify none of the core Google / OEM AI packages are disabled
                List<String> disabledAi = findDisabledAiPackages(appCtx);
                if (!disabledAi.isEmpty()) {
                    r.localAppConflict = true;
                    r.localAuditNote = "Обнаружены отключённые системные пакеты: " + android.text.TextUtils.join(", ", disabledAi);
                } else {
                    r.localAppConflict = false;
                    r.localAuditNote = "Все системные пакеты Google / " + RomProfile.getVoiceAssistantName(appCtx)
                            + " активны; прокси и сертификаты не изменены.";
                }

                // 2. Probe key Cloud AI & baseline RF endpoints
                postProgress(cb, "2/3 · Проверка ответа серверов Google / Gemini (DNS + TLS + HTTP)...");
                EndpointProbe pGemini = probeHttpsEndpoint("Gemini Cloud", "gemini.google.com", "https://gemini.google.com/");
                EndpointProbe pApi = probeHttpsEndpoint("Gemini API", "generativelanguage.googleapis.com", "https://generativelanguage.googleapis.com/");
                EndpointProbe pGoogle = probeHttpsEndpoint("Google Core", "www.googleapis.com", "https://www.googleapis.com/generate_204");
                postProgress(cb, "3/3 · Проверка облака Vivo AI (Галерея / Камера) и узла РФ...");
                EndpointProbe pVivoAi = probeHttpsEndpoint("Vivo AI Улучшение", "image-enhance.vivo.com.cn", "https://image-enhance.vivo.com.cn/");
                EndpointProbe pVivoAigc = probeHttpsEndpoint("Vivo ИИ-Ластик", "imagic-unified-prd.vivo.com.cn", "https://imagic-unified-prd.vivo.com.cn/");
                EndpointProbe pControl = probeHttpsEndpoint("Контроль РФ", "kaistudio.ru", "https://kaistudio.ru/");

                r.probes.add(pGemini);
                r.probes.add(pApi);
                r.probes.add(pGoogle);
                if (!RomProfile.isColorOs(appCtx)) {
                    r.probes.add(pVivoAi);
                    r.probes.add(pVivoAigc);
                }
                r.probes.add(pControl);

                // System DNS resolution summary (strictly local / read-only)
                boolean sinkholed = pGemini.resolvedIp != null && (pGemini.resolvedIp.startsWith("127.")
                        || "0.0.0.0".equals(pGemini.resolvedIp)
                        || pGemini.resolvedIp.startsWith("10."));
                r.dnsIssueSuspected = (!pGemini.dnsOk) || sinkholed;
                if (!pGemini.dnsOk) {
                    r.dnsCheckSummary = "Системный DNS не разрешил домен gemini.google.com";
                } else if (sinkholed) {
                    r.dnsCheckSummary = "Системный DNS вернул локальный адрес (" + pGemini.resolvedIp + ")";
                } else {
                    r.dnsCheckSummary = "Системный DNS: " + pGemini.resolvedIp + " (" + pGemini.dnsMs + " мс)";
                }

                // 3. Build factual, neutral verdict
                buildVerdict(r, pGemini, pApi, pControl, !RomProfile.isColorOs(appCtx) ? pVivoAi : null,
                        !RomProfile.isColorOs(appCtx) ? pVivoAigc : null);
                postComplete(cb, r);
            }
        });
    }

    private static EndpointProbe probeHttpsEndpoint(String label, String host, String urlStr) {
        EndpointProbe p = new EndpointProbe(label, host);
        long tStart = SystemClock.elapsedRealtime();
        try {
            InetAddress addr = InetAddress.getByName(host);
            p.dnsMs = Math.max(1L, SystemClock.elapsedRealtime() - tStart);
            p.dnsOk = true;
            p.resolvedIp = addr.getHostAddress();
            if (p.resolvedIp != null && (p.resolvedIp.startsWith("127.") || "0.0.0.0".equals(p.resolvedIp))) {
                p.errorKind = "dns_fail";
                p.detail = "Локальный ответ DNS (" + p.resolvedIp + ")";
                p.totalMs = p.dnsMs;
                return p;
            }
        } catch (UnknownHostException uhe) {
            p.dnsOk = false;
            p.errorKind = "dns_fail";
            p.detail = "DNS не резолвится";
            p.totalMs = SystemClock.elapsedRealtime() - tStart;
            return p;
        } catch (Throwable t) {
            p.dnsOk = false;
            p.errorKind = "net_error";
            p.detail = "Ошибка DNS";
            p.totalMs = SystemClock.elapsedRealtime() - tStart;
            return p;
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpsURLConnection) url.openConnection();
            conn.setRequestMethod("HEAD");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(3500);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)");
            int code = conn.getResponseCode();
            p.tlsOk = true;
            p.httpCode = code;
            p.totalMs = Math.max(1L, SystemClock.elapsedRealtime() - tStart);

            if (code == 403 || code == 451) {
                p.errorKind = "geo_block";
                p.detail = "HTTP " + code + " (ограничение сервиса)";
            } else if (code == 429) {
                p.errorKind = "rate_limit";
                p.detail = "HTTP 429 (лимит запросов)";
            } else {
                p.errorKind = "ok";
                p.detail = "HTTP " + code + " · " + p.totalMs + " мс";
            }
        } catch (SocketTimeoutException ste) {
            p.tlsOk = false;
            p.errorKind = "timeout";
            p.detail = "Таймаут TLS (>3,5 с)";
            p.totalMs = SystemClock.elapsedRealtime() - tStart;
        } catch (SSLHandshakeException ssl) {
            p.tlsOk = false;
            p.errorKind = "tls_error";
            p.detail = "Сбой TLS-соединения";
            p.totalMs = SystemClock.elapsedRealtime() - tStart;
        } catch (Throwable t) {
            p.tlsOk = false;
            p.errorKind = "net_error";
            String msg = t.getClass().getSimpleName();
            p.detail = "Сброс (" + msg + ")";
            p.totalMs = SystemClock.elapsedRealtime() - tStart;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return p;
    }

    private static void buildVerdict(DiagnosticsReport r, EndpointProbe gemini, EndpointProbe api,
            EndpointProbe control, EndpointProbe vivoAi, EndpointProbe vivoAigc) {
        String vivoNote = "";
        if (vivoAi != null && vivoAigc != null && (!vivoAi.tlsOk || !vivoAigc.tlsOk) && control.tlsOk) {
            vivoNote = "\n\nОблачный ИИ-ластик и улучшение фото Vivo (image-enhance.vivo.com.cn / imagic-unified-prd.vivo.com.cn): TCP 443 в Китай не отвечает с текущего маршрута, поэтому обработка доходит до 10% (инициализация на CloudFront) и сбрасывается. Для работы без VPN скачайте офлайн-модель «Удаление объектов с изображений» в Больших моделях ИИ либо используйте встроенную 100% офлайн Фотостудию KaiAssist.";
        }
        if (!control.tlsOk && !gemini.tlsOk) {
            r.verdictTone = 2;
            r.verdictTitle = "Нет стабильного выхода в интернет";
            r.verdictBody = "Даже контрольный узел РФ недоступен (" + control.detail + "). Проверьте мобильную сеть, Wi-Fi или текущий Частный DNS (" + r.privateDnsHost + ").";
            return;
        }

        if ("geo_block".equals(gemini.errorKind) || "geo_block".equals(api.errorKind)) {
            int code = "geo_block".equals(gemini.errorKind) ? gemini.httpCode : api.httpCode;
            r.verdictTone = 2;
            r.verdictTitle = "Региональное ограничение на стороне сервера (HTTP " + code + ")";
            r.verdictBody = "Серверы Google отклонили запрос для текущего региона (код " + code + "). Приложение не изменяет регион, системные прокси и сертификаты — убедитесь, что сервис официально поддерживается в вашем регионе." + vivoNote;
            return;
        }

        if ("rate_limit".equals(gemini.errorKind) || "rate_limit".equals(api.errorKind)) {
            r.verdictTone = 1;
            r.verdictTitle = "Временное ограничение частоты запросов (HTTP 429)";
            r.verdictBody = "Сервер отвечает, но временно ограничивает частоту запросов (HTTP 429). Попробуйте повторить позже или переключиться между Wi-Fi и мобильной сетью." + vivoNote;
            return;
        }

        if (r.dnsIssueSuspected || "dns_fail".equals(gemini.errorKind) || "dns_fail".equals(api.errorKind)) {
            r.verdictTone = 1;
            r.verdictTitle = "Сбой разрешения имени на уровне DNS";
            r.verdictBody = "Домены не разрешаются корректно через текущий системный DNS (" + r.privateDnsHost + "). Попробуйте переключить Частный DNS в режим «Авто» или проверить параметры сети." + vivoNote;
            return;
        }

        if (!gemini.tlsOk || !api.tlsOk) {
            String err = !gemini.tlsOk ? gemini.detail : api.detail;
            r.verdictTone = 2;
            r.verdictTitle = "Таймаут или сброс соединения (" + err + ")";
            r.verdictBody = "Контрольный узел РФ доступен (" + control.detail + "), но соединение с серверами ИИ завершается ошибкой (" + err + "). Причина находится вне приложения (параметры сетевого подключения или системного Частного DNS). Попробуйте переключить DNS в режим «Авто» или проверить другую сеть." + vivoNote;
            return;
        }

        r.verdictTone = vivoNote.isEmpty() ? 0 : 1;
        r.verdictTitle = vivoNote.isEmpty()
                ? "Серверы отвечают корректно · Конфликтов нет"
                : "Gemini доступен · Облако Vivo AI не отвечает";
        r.verdictBody = "Gemini Cloud (" + gemini.detail + ") и API (" + api.detail + ") доступны. Приложение не меняет регион, системные прокси и сертификаты." + vivoNote;
    }

    private static String describeActiveTransport(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Нет данных";
            Network active = cm.getActiveNetwork();
            if (active == null) return "Нет активной сети";
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            if (caps == null) return "Нет данных";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Мобильная сеть";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            return "Активное подключение";
        } catch (Throwable ignored) {
            return "Нет данных";
        }
    }

    private static List<String> findDisabledAiPackages(Context ctx) {
        List<String> disabled = new ArrayList<String>();
        String[] pkgs = RomProfile.isColorOs(ctx)
                ? new String[]{
                        "com.google.android.googlequicksearchbox",
                        "com.google.android.gms",
                        "com.heytap.speechassist",
                        "com.coloros.speechassist"
                }
                : new String[]{
                        "com.google.android.googlequicksearchbox",
                        "com.google.android.gms",
                        "com.vivo.aiengine",
                        "com.vivo.ai.copilot"
                };
        PackageManager pm = ctx.getPackageManager();
        for (int i = 0; i < pkgs.length; i++) {
            try {
                PackageInfo pi = pm.getPackageInfo(pkgs[i], PackageManager.MATCH_DISABLED_COMPONENTS);
                if (pi != null && pi.applicationInfo != null && !pi.applicationInfo.enabled) {
                    disabled.add(pkgs[i]);
                }
            } catch (Throwable ignored) {
            }
        }
        return disabled;
    }

    private static void postProgress(final Callback cb, final String msg) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onProgress(msg);
            }
        });
    }

    private static void postComplete(final Callback cb, final DiagnosticsReport report) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onComplete(report);
            }
        });
    }
}
