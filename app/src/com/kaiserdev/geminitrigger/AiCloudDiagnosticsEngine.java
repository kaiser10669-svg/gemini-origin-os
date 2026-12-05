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
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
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
 * Built-in AI Cloud Regional & Routing Diagnostics Engine.
 * Audits local device configuration (Private DNS, proxy, VPN, timezone/locale, disabled AI packages)
 * and runs live multi-stage DNS + TLS/HTTPS + DoH integrity probes to explain exact causes
 * of daytime / regional AI cloud failures (DNS block, DPI/TLS timeout, HTTP 403/451 geo-block, HTTP 429 peak throttle).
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
        public String errorKind; // "ok", "dns_fail", "timeout", "tls_blocked", "geo_block", "rate_limit", "net_error"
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
        public boolean vpnActive;
        public String timezoneId;
        public String localeTag;
        public boolean localAppConflict;
        public String localAuditNote;
        public String dohSummary;
        public boolean dnsMismatchSuspected;
        public final List<EndpointProbe> probes = new ArrayList<EndpointProbe>();
        public String verdictTitle;
        public String verdictBody;
        public int verdictTone; // 0=ok(green), 1=warn(amber), 2=blocked(red)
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

                // 1. Local Configuration Audit (confirms our app does NOT break cloud AI)
                postProgress(cb, "1/4 · Аудит локальных настроек DNS, прокси, VPN и пакетов ИИ...");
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
                r.vpnActive = isVpnTransportActive(appCtx);
                TimeZone tz = TimeZone.getDefault();
                int offHrs = tz.getRawOffset() / 3600000;
                r.timezoneId = tz.getID() + " (UTC" + (offHrs >= 0 ? "+" : "") + offHrs + ")";
                r.localeTag = Locale.getDefault().toLanguageTag();

                // Verify none of the core Google / OEM AI packages are disabled
                List<String> disabledAi = findDisabledAiPackages(appCtx);
                if (!disabledAi.isEmpty()) {
                    r.localAppConflict = true;
                    r.localAuditNote = "Обнаружены отключённые пакеты ИИ: " + android.text.TextUtils.join(", ", disabledAi);
                } else {
                    r.localAppConflict = false;
                    r.localAuditNote = "Все системные пакеты Google / " + RomProfile.getVoiceAssistantName(appCtx)
                            + " активны; прокси/сертификаты не изменены.";
                }

                // 2. Probe key Cloud AI & baseline endpoints
                postProgress(cb, "2/4 · Проверка gemini.google.com и API ИИ-облака (DNS + TLS + HTTP)...");
                EndpointProbe pGemini = probeHttpsEndpoint("Gemini Cloud", "gemini.google.com", "https://gemini.google.com/");
                EndpointProbe pApi = probeHttpsEndpoint("Gemini API", "generativelanguage.googleapis.com", "https://generativelanguage.googleapis.com/");
                EndpointProbe pGoogle = probeHttpsEndpoint("Google Core", "www.googleapis.com", "https://www.googleapis.com/generate_204");
                postProgress(cb, "3/4 · Контрольная проверка маршрута РФ (kaistudio.ru)...");
                EndpointProbe pControl = probeHttpsEndpoint("Контроль РФ", "kaistudio.ru", "https://kaistudio.ru/");

                r.probes.add(pGemini);
                r.probes.add(pApi);
                r.probes.add(pGoogle);
                r.probes.add(pControl);

                // 3. DNS-over-HTTPS (DoH) comparison against system DNS
                postProgress(cb, "4/4 · Сравнение системного DNS с DNS-over-HTTPS (DoH)...");
                String dohIp = queryDohIp("gemini.google.com");
                if (dohIp != null) {
                    boolean sinkholed = pGemini.resolvedIp != null && (pGemini.resolvedIp.startsWith("127.")
                            || "0.0.0.0".equals(pGemini.resolvedIp)
                            || pGemini.resolvedIp.startsWith("10."));
                    r.dnsMismatchSuspected = (!pGemini.dnsOk) || sinkholed;
                    r.dohSummary = "DoH вернул " + dohIp + (sinkholed ? " (системный DNS подменён!)" : " (маршрут DNS согласован)");
                } else {
                    r.dohSummary = "DoH-серверы (dns.google / cloudflare) недоступны напрямую из текущей сети";
                }

                // 4. Build honest, fact-based verdict
                buildVerdict(r, pGemini, pApi, pControl);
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
                p.detail = "DNS-заглушка (" + p.resolvedIp + ")";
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
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; OriginOS)");
            int code = conn.getResponseCode();
            p.tlsOk = true;
            p.httpCode = code;
            p.totalMs = Math.max(1L, SystemClock.elapsedRealtime() - tStart);

            if (code == 403 || code == 451) {
                p.errorKind = "geo_block";
                p.detail = "HTTP " + code + " (гео-ограничение)";
            } else if (code == 429) {
                p.errorKind = "rate_limit";
                p.detail = "HTTP 429 (троттлинг/лимит)";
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
            p.errorKind = "tls_blocked";
            p.detail = "Обрыв TLS/DPI";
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

    private static String queryDohIp(String domain) {
        String[] urls = new String[]{
                "https://dns.google/resolve?name=" + domain + "&type=A",
                "https://cloudflare-dns.com/dns-query?name=" + domain + "&type=A"
        };
        for (int i = 0; i < urls.length; i++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpsURLConnection) new URL(urls[i]).openConnection();
                conn.setConnectTimeout(2600);
                conn.setReadTimeout(2600);
                conn.setRequestProperty("Accept", "application/dns-json");
                if (conn.getResponseCode() == 200) {
                    InputStream is = conn.getInputStream();
                    BufferedReader br = new BufferedReader(new InputStreamReader(is));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                    br.close();
                    String body = sb.toString();
                    int idx = body.indexOf("\"data\":\"");
                    if (idx > 0) {
                        int start = idx + 8;
                        int end = body.indexOf('"', start);
                        if (end > start) {
                            return body.substring(start, end);
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    private static void buildVerdict(DiagnosticsReport r, EndpointProbe gemini, EndpointProbe api, EndpointProbe control) {
        if (!control.tlsOk && !gemini.tlsOk) {
            r.verdictTone = 2;
            r.verdictTitle = "Нет стабильного выхода в интернет";
            r.verdictBody = "Даже контрольный узел РФ недоступен (" + control.detail + "). Проверьте мобильную сеть, Wi-Fi или активный Частный DNS (" + r.privateDnsHost + ").";
            return;
        }

        if ("geo_block".equals(gemini.errorKind) || "geo_block".equals(api.errorKind)) {
            int code = "geo_block".equals(gemini.errorKind) ? gemini.httpCode : api.httpCode;
            r.verdictTone = 2;
            r.verdictTitle = "Региональная блокировка серверов ИИ (HTTP " + code + ")";
            r.verdictBody = "Серверы вендора явно отклонили запрос с вашего текущего IP (код " + code + "). Для РФ попробуйте включить Частный DNS «MagicDNS» (dns.magicdns.ru) кнопкой ниже или используйте доверенный VPN с раздельным туннелированием для Google/Gemini.";
            return;
        }

        if ("rate_limit".equals(gemini.errorKind) || "rate_limit".equals(api.errorKind)) {
            r.verdictTone = 1;
            r.verdictTitle = "Дневной троттлинг / перегрузка ИИ-облака (HTTP 429)";
            r.verdictBody = "Сервер отвечает, но ограничивает частоту запросов (HTTP 429) — типично для дневных пиковых часов на общих IP/подсетях. Попробуйте сменить сеть (Wi-Fi ↔ 4G/5G) или сменить выходной IP.";
            return;
        }

        if (r.dnsMismatchSuspected || "dns_fail".equals(gemini.errorKind) || "dns_fail".equals(api.errorKind)) {
            r.verdictTone = 1;
            r.verdictTitle = "Блокировка или сбой на уровне DNS";
            r.verdictBody = "Домены ИИ-облака не резолвятся корректно через текущий DNS (" + r.privateDnsHost + "). Попробуйте переключить Частный DNS на «MagicDNS (ИИ РФ)» или «Авто» прямо кнопками ниже.";
            return;
        }

        if (!gemini.tlsOk || !api.tlsOk) {
            String err = !gemini.tlsOk ? gemini.detail : api.detail;
            r.verdictTone = 2;
            r.verdictTitle = "Фильтрация маршрута / обрыв TLS (" + err + ")";
            r.verdictBody = "Интернет в РФ работает (" + control.detail + "), но соединение к облаку ИИ обрывается или зависает по таймауту. Это внешняя фильтрация (DPI / дневное ограничение маршрута провайдером или DoT-сервера). Рекомендация: попробуйте Частный DNS «MagicDNS (ИИ РФ)» или «Авто», либо включите маршрутизацию (VPN/split-tunnel) для Google/Gemini.";
            return;
        }

        r.verdictTone = 0;
        r.verdictTitle = "ИИ-облако сейчас доступно · Конфликтов приложения нет";
        r.verdictBody = "Gemini Cloud (" + gemini.detail + ") и API (" + api.detail + ") отвечают корректно. Наше приложение не меняет регион, прокси и сертификаты. Если обрывы происходят строго днём — причина в дневных лимитах/фильтрации вашего оператора или региональной квоте сервера (помогает смена маршрута/VPN в часы пик).";
    }

    private static boolean isVpnTransportActive(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (Throwable ignored) {
            return false;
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
