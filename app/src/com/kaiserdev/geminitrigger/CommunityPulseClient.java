package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight, privacy-clean client for https://kaistudio.ru/api/online.php
 * and its Obsidian Glass "KaiAssist Community · Live" modal.
 *
 * Strictly read-only GET with 60s in-memory cache; never sends device identifiers or PII,
 * fails silently when offline so UI stays clean and zero-jank.
 */
final class CommunityPulseClient {

    private static final String ENDPOINT_URL = "https://kaistudio.ru/api/online.php";
    private static final long CACHE_TTL_MS = 60_000L;

    static final class Snapshot {
        final int online;
        final int active1h;
        final int active24h;
        final int totalDevices;
        final int downloadsTotal;
        final int triggersToday;
        final int originOsPct;
        final int colorOsPct;

        Snapshot(int online, int active1h, int active24h, int totalDevices,
                 int downloadsTotal, int triggersToday, int originOsPct, int colorOsPct) {
            this.online = online;
            this.active1h = active1h;
            this.active24h = active24h;
            this.totalDevices = totalDevices;
            this.downloadsTotal = downloadsTotal;
            this.triggersToday = triggersToday;
            this.originOsPct = originOsPct;
            this.colorOsPct = colorOsPct;
        }
    }

    interface Callback {
        void onSnapshot(Snapshot snapshot);
    }

    private static volatile Snapshot cached;
    private static volatile long cachedAtElapsedMs = 0L;
    private static final AtomicBoolean inFlight = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private CommunityPulseClient() {}

    static Snapshot getCached() {
        return cached;
    }

    static void fetchAsync(final boolean forceRefresh, final Callback callback) {
        final long now = SystemClock.elapsedRealtime();
        final Snapshot cur = cached;
        if (!forceRefresh && cur != null && (now - cachedAtElapsedMs) < CACHE_TTL_MS) {
            if (callback != null) MAIN.post(() -> callback.onSnapshot(cur));
            return;
        }
        if (cur != null && callback != null) {
            MAIN.post(() -> callback.onSnapshot(cur));
        }
        if (!inFlight.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            Snapshot fresh = null;
            HttpURLConnection conn = null;
            try {
                URL url = new URL(ENDPOINT_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Accept", "application/json");
                if (conn.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder(256);
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject obj = new JSONObject(sb.toString());
                    if (obj.optBoolean("ok", false)) {
                        int online = Math.max(1, obj.optInt("online", 0));
                        int active1h = Math.max(online, obj.optInt("active_1h", online));
                        int active24h = Math.max(active1h, obj.optInt("active_24h", active1h));
                        int total = Math.max(active24h, obj.optInt("total_devices", active24h));
                        int dl = Math.max(0, obj.optInt("downloads_total", 0));
                        int trig = Math.max(0, obj.optInt("triggers_today", 0));
                        int orig = Math.max(0, Math.min(100, obj.optInt("originos_pct", 80)));
                        int col = Math.max(0, Math.min(100, obj.optInt("coloros_pct", 100 - orig)));
                        fresh = new Snapshot(online, active1h, active24h, total, dl, trig, orig, col);
                        cached = fresh;
                        cachedAtElapsedMs = SystemClock.elapsedRealtime();
                    }
                }
            } catch (Throwable ignored) {
                // Offline or transient network error — keep silent
            } finally {
                if (conn != null) conn.disconnect();
                inFlight.set(false);
            }
            final Snapshot result = fresh != null ? fresh : cached;
            if (callback != null && result != null) {
                MAIN.post(() -> callback.onSnapshot(result));
            }
        }, "KaiCommunityPulse");
        t.setDaemon(true);
        t.start();
    }

    static String formatCount(int n) {
        if (n < 1000) return String.valueOf(n);
        String s = String.valueOf(n);
        StringBuilder sb = new StringBuilder();
        int len = s.length();
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) sb.append('\u2009');
            sb.append(s.charAt(i));
        }
        return sb.toString();
    }

    static void showModal(final Activity activity, Snapshot snap) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (snap == null) snap = cached;
        if (snap == null) return;

        final float dp = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.76f);
        }

        LinearLayout outer = new LinearLayout(activity);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(px(dp, 16), px(dp, 16), px(dp, 16), px(dp, 16));

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(dp, 20), px(dp, 18), px(dp, 20), px(dp, 16));
        card.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 24f,
                EliteUiComponents.COL_SOLID_SURFACE_TOP, EliteUiComponents.COL_SOLID_SURFACE_BOT,
                0x3834D399, 0x20FFFFFF, 0x16FFFFFF
        ));

        // Header row: Title + LIVE pill
        LinearLayout hdr = new LinearLayout(activity);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(activity);
        title.setText("Сообщество KaiAssist");
        AppTypography.applyModalTitle(title);
        hdr.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout livePill = new LinearLayout(activity);
        livePill.setOrientation(LinearLayout.HORIZONTAL);
        livePill.setGravity(Gravity.CENTER_VERTICAL);
        livePill.setPadding(px(dp, 9), px(dp, 4), px(dp, 10), px(dp, 4));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(px(dp, 999));
        pillBg.setColor(0x2234D399);
        pillBg.setStroke(Math.max(1, px(dp, 1)), 0x5534D399);
        livePill.setBackground(pillBg);

        View dot = new View(activity);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFF34D399);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(px(dp, 6), px(dp, 6));
        dLp.setMarginEnd(px(dp, 6));
        livePill.addView(dot, dLp);

        TextView tvLive = new TextView(activity);
        tvLive.setText("LIVE");
        tvLive.setTextSize(10.5f);
        tvLive.setTypeface(AppTypography.bold(activity));
        tvLive.setTextColor(0xFF6EE7B7);
        livePill.addView(tvLive);
        hdr.addView(livePill);
        card.addView(hdr);

        TextView sub = new TextView(activity);
        sub.setText("Живая сводка владельцев OriginOS и ColorOS");
        AppTypography.applyBody(sub);
        sub.setPadding(0, px(dp, 5), 0, px(dp, 14));
        card.addView(sub);

        // 3 Metric Tiles
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(buildMetricTile(activity, dp, formatCount(snap.online), "Онлайн", 0xFF6EE7B7),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(new View(activity), new LinearLayout.LayoutParams(px(dp, 8), 1));
        row.addView(buildMetricTile(activity, dp, formatCount(snap.active24h), "За 24 ч", 0xFF8AB4F8),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(new View(activity), new LinearLayout.LayoutParams(px(dp, 8), 1));
        row.addView(buildMetricTile(activity, dp, formatCount(snap.totalDevices), "Устройств", EliteUiComponents.COL_INK),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);

        // Activity well (AI triggers today + downloads)
        if (snap.triggersToday > 0 || snap.downloadsTotal > 0) {
            LinearLayout well = new LinearLayout(activity);
            well.setOrientation(LinearLayout.VERTICAL);
            well.setPadding(px(dp, 13), px(dp, 11), px(dp, 13), px(dp, 11));
            well.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                    dp, 15f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                    0x22FFFFFF, 0x14FFFFFF, 0x10FFFFFF
            ));
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            wLp.topMargin = px(dp, 10);
            well.setLayoutParams(wLp);

            if (snap.triggersToday > 0) {
                well.addView(buildStatLine(activity, dp,
                        "Вызовов ИИ и жестов сегодня", formatCount(snap.triggersToday), 0xFF67E8F9));
            }
            if (snap.downloadsTotal > 0) {
                LinearLayout dlLine = buildStatLine(activity, dp,
                        "Загрузок с kaistudio.ru", formatCount(snap.downloadsTotal), EliteUiComponents.COL_PLATINUM);
                if (snap.triggersToday > 0) dlLine.setPadding(0, px(dp, 6), 0, 0);
                well.addView(dlLine);
            }
            card.addView(well);
        }

        // Firmware ratio bar (OriginOS vs ColorOS)
        LinearLayout romBox = new LinearLayout(activity);
        romBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = px(dp, 12);
        romBox.setLayoutParams(rLp);

        LinearLayout romLabels = new LinearLayout(activity);
        romLabels.setOrientation(LinearLayout.HORIZONTAL);
        TextView tvOrig = new TextView(activity);
        tvOrig.setText("OriginOS · " + snap.originOsPct + "%");
        tvOrig.setTextSize(11.5f);
        tvOrig.setTypeface(AppTypography.semiBold(activity));
        tvOrig.setTextColor(0xFF93C5FD);
        romLabels.addView(tvOrig, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvCol = new TextView(activity);
        tvCol.setText("ColorOS · " + snap.colorOsPct + "%");
        tvCol.setTextSize(11.5f);
        tvCol.setTypeface(AppTypography.semiBold(activity));
        tvCol.setTextColor(0xFF6EE7B7);
        romLabels.addView(tvCol);
        romBox.addView(romLabels);

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(dp, 6));
        barLp.topMargin = px(dp, 6);
        bar.setLayoutParams(barLp);

        View segOrig = new View(activity);
        GradientDrawable origBg = new GradientDrawable();
        origBg.setColor(0xFF5B95FF);
        origBg.setCornerRadii(new float[]{px(dp, 6), px(dp, 6), 0, 0, 0, 0, px(dp, 6), px(dp, 6)});
        segOrig.setBackground(origBg);
        bar.addView(segOrig, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(5, snap.originOsPct)));

        View gap = new View(activity);
        bar.addView(gap, new LinearLayout.LayoutParams(px(dp, 3), LinearLayout.LayoutParams.MATCH_PARENT));

        View segCol = new View(activity);
        GradientDrawable colBg = new GradientDrawable();
        colBg.setColor(0xFF34D399);
        colBg.setCornerRadii(new float[]{0, 0, px(dp, 6), px(dp, 6), px(dp, 6), px(dp, 6), 0, 0});
        segCol.setBackground(colBg);
        bar.addView(segCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, Math.max(5, snap.colorOsPct)));
        romBox.addView(bar);
        card.addView(romBox);

        // Telegram Community CTA
        TextView btnTg = new TextView(activity);
        AppTypography.applyButtonLabel(btnTg, 13f);
        btnTg.setText("Сообщество в Telegram @kaiStudi ↗");
        btnTg.setGravity(Gravity.CENTER);
        btnTg.setTextColor(EliteUiComponents.COL_CTA_INK);
        btnTg.setPadding(px(dp, 16), px(dp, 12), px(dp, 16), px(dp, 12));
        btnTg.setMinHeight(px(dp, 46));
        GradientDrawable ctaBg = new GradientDrawable();
        ctaBg.setColor(EliteUiComponents.COL_CTA_BG);
        ctaBg.setCornerRadius(px(dp, 28));
        btnTg.setBackground(ctaBg);
        btnTg.setClickable(true);
        EliteUiComponents.attachPressPhysics(btnTg, 0.97f);
        btnTg.setOnClickListener(v -> {
            HapticEngine.playClick(activity, v);
            dialog.dismiss();
            InfoModalsHelper.openTelegramChannel(activity);
        });
        LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ctaLp.topMargin = px(dp, 16);
        card.addView(btnTg, ctaLp);

        TextView note = new TextView(activity);
        AppTypography.applyCaption(note);
        note.setText("Обезличенная сводка · обновляется раз в минуту");
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, px(dp, 10), 0, px(dp, 4));
        card.addView(note);

        TextView close = new TextView(activity);
        close.setText("Закрыть");
        close.setTextSize(12.5f);
        close.setTypeface(AppTypography.medium(activity));
        close.setTextColor(EliteUiComponents.COL_SECONDARY);
        close.setGravity(Gravity.CENTER);
        close.setPadding(px(dp, 12), px(dp, 8), px(dp, 12), px(dp, 2));
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        card.addView(close);

        ScrollView sv = new ScrollView(activity);
        sv.setVerticalScrollBarEnabled(false);
        outer.addView(card);
        sv.addView(outer);
        dialog.setContentView(sv);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        L10n.show(dialog);
    }

    private static LinearLayout buildMetricTile(Activity activity, float dp,
                                                String value, String label, int valueColor) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(px(dp, 8), px(dp, 12), px(dp, 8), px(dp, 11));
        box.setBackground(new EliteUiComponents.MachinedGlassDrawable(
                dp, 16f, EliteUiComponents.COL_WELL, EliteUiComponents.COL_WELL,
                0x24FFFFFF, 0x16FFFFFF, 0x10FFFFFF
        ));

        TextView tvVal = new TextView(activity);
        tvVal.setText(value);
        tvVal.setTextSize(21f);
        tvVal.setTypeface(AppTypography.bold(activity));
        tvVal.setTextColor(valueColor);
        tvVal.setGravity(Gravity.CENTER);
        tvVal.setSingleLine(true);
        box.addView(tvVal, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView tvLbl = new TextView(activity);
        tvLbl.setText(label);
        tvLbl.setTextSize(11f);
        tvLbl.setTypeface(AppTypography.medium(activity));
        tvLbl.setTextColor(EliteUiComponents.COL_SECONDARY);
        tvLbl.setGravity(Gravity.CENTER);
        tvLbl.setSingleLine(true);
        tvLbl.setPadding(0, px(dp, 3), 0, 0);
        box.addView(tvLbl, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private static LinearLayout buildStatLine(Activity activity, float dp,
                                              String label, String value, int valColor) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvL = new TextView(activity);
        tvL.setText(label);
        tvL.setTextSize(12.2f);
        tvL.setTypeface(AppTypography.regular(activity));
        tvL.setTextColor(EliteUiComponents.COL_SECONDARY);
        row.addView(tvL, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvV = new TextView(activity);
        tvV.setText(value);
        tvV.setTextSize(13f);
        tvV.setTypeface(AppTypography.bold(activity));
        tvV.setTextColor(valColor);
        row.addView(tvV);
        return row;
    }

    private static int px(float dp, int v) {
        return Math.round(dp * v);
    }
}
