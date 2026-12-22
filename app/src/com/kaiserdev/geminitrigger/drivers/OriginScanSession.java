package com.kaiserdev.geminitrigger.drivers;

import java.util.Locale;

/** OriginOS routes scanner results through Wallet. Only package/class names are needed. */
public final class OriginScanSession {
    private static final long SESSION_MS = 5 * 60_000L;
    private static final long EXIT_MS = 1200L;
    private long until;

    public static boolean isScanner(String pkg, CharSequence cls) {
        if ("com.vivo.scanner".equals(pkg) || "com.vivo.camerascan".equals(pkg)) return true;
        if (cls == null || pkg == null || !("com.vivo.vtouch".equals(pkg)
                || "com.vivo.base.vtouch".equals(pkg) || "com.vivo.quickpay".equals(pkg)
                || "com.vivo.pay".equals(pkg) || pkg.startsWith("com.vivo.pay.")
                || "com.vivo.wallet".equals(pkg) || pkg.startsWith("com.vivo.wallet."))) return false;
        String low = cls.toString().toLowerCase(Locale.ROOT);
        return low.contains("scan") || low.contains("qrcode") || low.contains("barcode")
                || low.contains("qrresult") || low.contains(".resultpage.");
    }

    public void enter(long now) { until = now + SESSION_MS; }
    public void leave(long now) { until = Math.min(until, now + EXIT_MS); }
    public void reset() { until = 0L; }
    public boolean active(long now) { return now < until; }

    // Both the named event and the anonymous window/root fallback go through this check.
    public boolean blocksOverlay(long now, String cls, boolean wallet) {
        if (!active(now)) return false;
        String low = cls == null ? "" : cls.toLowerCase(Locale.ROOT);
        boolean explicit = wallet
                ? low.endsWith("swipeactivity") || low.endsWith("swipeanimactivity")
                        || low.contains("swingsplash") || low.endsWith("quickpayactivity")
                : low.contains("screenrecognitionoverlay") || low.contains("circletosearch")
                        || low.contains("circle_to_search") || low.contains("systembarcall");
        if (explicit) reset();
        return !explicit;
    }
}
