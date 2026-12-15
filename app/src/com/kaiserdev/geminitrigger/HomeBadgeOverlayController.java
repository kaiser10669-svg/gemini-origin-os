package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Precision Zero-Touch Home Screen Notification Badge Overlay for Stock OriginOS / ColorOS Launchers:
 *  - Renders crisp OriginOS/iOS-style red numeric pills ("1", "5", "99+") or dots directly on top-right
 *    corners of real desktop icons (Telegram, WhatsApp, VK, Mail, etc.) without Root or changing launchers.
 *  - 100% pass-through (FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE): never intercepts a single tap or swipe.
 *  - ZERO idle power: completely detached whenever screen is OFF, any app is open, or unread count is 0!
 */
public final class HomeBadgeOverlayController {

    public static final class BadgeItem {
        public final float cx;
        public final float cy;
        public final String text;
        public final boolean dotOnly;

        public BadgeItem(float cx, float cy, String text, boolean dotOnly) {
            this.cx = cx;
            this.cy = cy;
            this.text = text;
            this.dotOnly = dotOnly;
        }
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final float density;
    private final Map<String, String> labelCache = new HashMap<String, String>();

    private BadgeCanvasView overlayView;
    private boolean attached = false;
    private int lastScannedNodes = 0;
    private int lastMaxDepth = 0;
    private int lastMatchedBadges = 0;

    public String getDiagnosticSummary() {
        return "attached=" + attached + ",matched=" + lastMatchedBadges
                + ",nodes=" + lastScannedNodes + ",maxD=" + lastMaxDepth;
    }

    public HomeBadgeOverlayController(AccessibilityService service) {
        this.service = service;
        this.windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        float d = service.getResources().getDisplayMetrics().density;
        this.density = d > 0f ? d : 3f;
    }

    public boolean isAttached() {
        return attached;
    }

    /** Hides & detaches the overlay completely (0% GPU/CPU when not on Home Screen or screen OFF). */
    public void hideAndDetach() {
        if (!attached || overlayView == null || windowManager == null) {
            return;
        }
        try {
            windowManager.removeViewImmediate(overlayView);
        } catch (Throwable ignored) {
            try {
                windowManager.removeView(overlayView);
            } catch (Throwable ignored2) {
            }
        }
        attached = false;
    }

    public void destroy() {
        hideAndDetach();
        overlayView = null;
        labelCache.clear();
    }

    /**
     * Scans the active Launcher Accessibility tree (~25-45 icon nodes, < 2 ms) and positions
     * crisp red numeric badges on the top-right corner of every matching visible desktop icon.
     */
    public void updateFromLauncherRoot(AccessibilityNodeInfo root) {
        if (root == null || !IconBadgeEngine.isEnabled(service)) {
            hideAndDetach();
            return;
        }
        Map<String, Integer> activeCounts = IconBadgeEngine.getActiveDisplayCounts(service);
        if (activeCounts.isEmpty()) {
            hideAndDetach();
            return;
        }

        // Build normalized label -> unread count lookup for all apps that currently have unread > 0
        Map<String, Integer> labelToCount = new HashMap<String, Integer>();
        for (Map.Entry<String, Integer> e : activeCounts.entrySet()) {
            String pkg = e.getKey();
            int count = e.getValue();
            if (count <= 0) continue;
            boolean clone = pkg.endsWith("@999");
            if (clone) pkg = pkg.substring(0, pkg.length() - 4);
            Map<String, Integer> aliases = new HashMap<>();
            putMax(aliases, getAppLabelNormalized(pkg), count);
            addCommonAliases(pkg, count, aliases);
            if (clone) putMax(labelToCount, IconBadgeEngine.cloneLabel(service,pkg),count);
            for (String name : aliases.keySet()) {
                putMax(labelToCount, (clone ? "@999:" : "") + name, count);
            }
        }
        if (labelToCount.isEmpty()) {
            hideAndDetach();
            return;
        }

        int screenW = service.getResources().getDisplayMetrics().widthPixels;
        int screenH = service.getResources().getDisplayMetrics().heightPixels;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            try {
                Rect b = windowManager.getCurrentWindowMetrics().getBounds();
                if (b != null && b.width() > 0 && b.height() > 0) {
                    screenW = b.width();
                    screenH = b.height();
                }
            } catch (Throwable ignored) {
            }
        }

        int style = IconBadgeEngine.getBadgeStyle(service);
        List<BadgeItem> items = new ArrayList<BadgeItem>();
        Set<String> placedKeys = new HashSet<String>();
        Rect tmpRect = new Rect();
        lastScannedNodes = 0;
        lastMaxDepth = 0;
        collectMatchingIcons(root, labelToCount, style, screenW, screenH, tmpRect, items, placedKeys, 0);
        lastMatchedBadges = items.size();

        if (items.isEmpty()) {
            hideAndDetach();
            return;
        }

        ensureAttached();
        if (overlayView != null) {
            overlayView.setItems(items);
        }
    }

    private void collectMatchingIcons(
            AccessibilityNodeInfo node,
            Map<String, Integer> labelToCount,
            int style,
            int screenW,
            int screenH,
            Rect tmpRect,
            List<BadgeItem> out,
            Set<String> placedKeys,
            int depth) {
        if (node == null || depth > 22 || out.size() >= 24) return;
        lastScannedNodes++;
        if (depth > lastMaxDepth) lastMaxDepth = depth;

        // Fast-prune off-screen launcher pages (e.g. OriginOS ExploreCellLayout pages 2..6)
        if (depth >= 4 && depth <= 10) {
            node.getBoundsInScreen(tmpRect);
            if (tmpRect.width() > 0 && tmpRect.height() > 0) {
                if (tmpRect.right <= 4 || tmpRect.left >= screenW - 4
                        || tmpRect.bottom <= 4 || tmpRect.top >= screenH - 4) {
                    return;
                }
            }
        }

        CharSequence txt = node.getText();
        CharSequence desc = node.getContentDescription();
        boolean isClone = isCloneLabel(txt) || isCloneLabel(desc);
        Integer matchedCount = matchLabel(txt, labelToCount, isClone);
        if (matchedCount == null) matchedCount = matchLabel(desc, labelToCount, isClone);

        if (matchedCount != null && matchedCount.intValue() > 0 && node.isVisibleToUser()) {
            node.getBoundsInScreen(tmpRect);
            int minIconPx = Math.round(32f * density);
            int maxIconPx = Math.round(165f * density);
            int maxHeightPx = Math.round(185f * density);

            // Handle ViewGroup(ImageView + TextView) launchers where the label TextView is short (< 38dp)
            if (tmpRect.height() < Math.round(38f * density)) {
                AccessibilityNodeInfo parent = node.getParent();
                if (parent != null) {
                    try {
                        Rect pRect = new Rect();
                        parent.getBoundsInScreen(pRect);
                        if (pRect.width() >= minIconPx && pRect.width() <= maxIconPx
                                && pRect.height() >= Math.round(44f * density) && pRect.height() <= maxHeightPx) {
                            tmpRect.set(pRect);
                        }
                    } finally {
                        parent.recycle();
                    }
                }
            }

            int w = tmpRect.width();
            int h = tmpRect.height();
            // Only match real home-screen app icon bounds (exclude full-width search bars/widgets/status bar)
            if (w >= minIconPx && w <= maxIconPx && h >= minIconPx && h <= maxHeightPx
                    && tmpRect.left >= -8 && tmpRect.right <= screenW + 8
                    && tmpRect.top >= Math.round(28f * density) && tmpRect.bottom <= screenH) {
                String dedup = (tmpRect.left / 20) + ":" + (tmpRect.top / 20);
                if (!placedKeys.contains(dedup)) {
                    placedKeys.add(dedup);
                    // Position badge cleanly at top-right corner of the icon artwork (above bottom text label)
                    float iconSquare = Math.min(w, Math.round(62f * density));
                    float iconRight = tmpRect.centerX() + (iconSquare * 0.5f);
                    float iconTop = tmpRect.top + Math.round(4f * density);
                    float cx = Math.min(screenW - 14f * density, iconRight - 3f * density);
                    float cy = Math.max(24f * density, iconTop + 5f * density);
                    boolean dot = (style == IconBadgeEngine.STYLE_DOT);
                    out.add(new BadgeItem(cx, cy, IconBadgeEngine.formatBadgeText(matchedCount, style), dot));
                    return; // Don't duplicate badge on inner child TextViews of the same icon
                }
            }
        }

        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collectMatchingIcons(child, labelToCount, style, screenW, screenH, tmpRect, out, placedKeys, depth + 1);
            } finally {
                child.recycle();
            }
        }
    }

    private static final java.util.regex.Pattern CLONE_MARK = java.util.regex.Pattern.compile(
            "(?iu)(?:^|[\\s(,·\\[（])(?:клон(?: приложения)?|клонированное приложение|"
            + "app clone|clone(?:d app)?|dual app|分身|应用分身|双开)(?=$|[\\s),·\\]）:])|"
            + "^(?:\\|\\||Ⅱ|II)[.· ]+|[（(]分身[）)]");

    static boolean isCloneLabel(CharSequence raw) {
        return raw != null && CLONE_MARK.matcher(raw).find();
    }

    static Integer matchLabel(CharSequence raw, Map<String, Integer> map, boolean clone) {
        String norm = IconBadgeEngine.normalizeIconLabel(raw);
        if (norm.isEmpty() || norm.length() > 120) return null;
        if (clone) {
            norm = CLONE_MARK.matcher(norm).replaceAll("").replaceAll("^[,:·\\s]+|[)）\\]\\s]+$", "");
        }
        String prefix = clone ? "@999:" : "";
        Integer direct = map.get(prefix + norm);
        if (direct != null) return direct;
        int sep = norm.indexOf(',');
        if (sep < 0) sep = norm.indexOf(" · ");
        if (sep < 0) sep = norm.indexOf(" (");
        return sep > 1 ? map.get(prefix + norm.substring(0, sep).trim()) : null;
    }

    private String getAppLabelNormalized(String pkg) {
        String cached = labelCache.get(pkg);
        if (cached != null) return cached;
        String label = "";
        try {
            PackageManager pm = service.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = pm.getApplicationLabel(ai);
            label = IconBadgeEngine.normalizeIconLabel(cs);
        } catch (Throwable ignored) {
        }
        if (labelCache.size() > 128) labelCache.clear();
        labelCache.put(pkg, label);
        return label;
    }

    private static void putMax(Map<String, Integer> map, String key, int count) {
        if (key == null || key.isEmpty() || count <= 0) return;
        Integer cur = map.get(key);
        if (cur == null || count > cur.intValue()) {
            map.put(key, count);
        }
    }

    private static void addCommonAliases(String pkg, int count, Map<String, Integer> map) {
        if ("org.telegram.messenger".equals(pkg) || "org.telegram.messenger.web".equals(pkg)) {
            putMax(map, "telegram", count);
            putMax(map, "телеграм", count);
        } else if ("org.thunderdog.challegram".equals(pkg)) {
            putMax(map, "telegram x", count);
        } else if ("tw.nekomimi.nekogram".equals(pkg)) {
            putMax(map, "nekogram", count);
        } else if ("xyz.nextalone.nagram".equals(pkg)) {
            putMax(map, "nagram", count);
        } else if ("com.whatsapp".equals(pkg)) {
            putMax(map, "whatsapp", count);
        } else if ("com.whatsapp.w4b".equals(pkg)) {
            putMax(map, "wa business", count);
            putMax(map, "whatsapp business", count);
        } else if ("com.vkontakte.android".equals(pkg)) {
            putMax(map, "vk", count);
            putMax(map, "вк", count);
            putMax(map, "вконтакте", count);
        } else if ("com.vk.im".equals(pkg)) {
            putMax(map, "vk мессенджер", count);
            putMax(map, "vk messenger", count);
        } else if ("ua.itaysonlab.vkx".equals(pkg)) {
            putMax(map, "vk x", count);
        } else if ("com.google.android.gm".equals(pkg)) {
            putMax(map, "gmail", count);
        } else if ("ru.yandex.mail".equals(pkg)) {
            putMax(map, "яндекс почта", count);
            putMax(map, "почта", count);
            putMax(map, "yandex mail", count);
        } else if ("ru.mail.mailapp".equals(pkg)) {
            putMax(map, "почта mail", count);
            putMax(map, "почта mail.ru", count);
            putMax(map, "mail", count);
        } else if ("com.maxmessenger".equals(pkg) || "ru.oneme.app".equals(pkg)) {
            putMax(map, "max", count);
            putMax(map, "макс", count);
        }
    }

    private void ensureAttached() {
        if (attached || windowManager == null) return;
        if (overlayView == null) {
            overlayView = new BadgeCanvasView(service, density);
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("KaiHomeBadges");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            windowManager.addView(overlayView, lp);
            attached = true;
        } catch (Throwable ignored) {
            attached = false;
        }
    }

    private static final class BadgeCanvasView extends View {
        private final float dp;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private List<BadgeItem> items = new ArrayList<BadgeItem>();

        BadgeCanvasView(Context context, float density) {
            super(context);
            this.dp = density;
            bgPaint.setColor(0xFFFF3B30);
            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setShadowLayer(2.5f * dp, 0f, 1.2f * dp, 0x55000000);

            borderPaint.setColor(0xEEFFFFFF);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(1.2f * dp);

            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(11.5f * dp);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setItems(List<BadgeItem> next) {
            this.items = next != null ? next : new ArrayList<BadgeItem>();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (items == null || items.isEmpty()) return;
            for (int i = 0; i < items.size(); i++) {
                BadgeItem b = items.get(i);
                if (b.dotOnly || b.text == null || b.text.isEmpty()) {
                    float r = 5.5f * dp;
                    canvas.drawCircle(b.cx, b.cy, r, bgPaint);
                    canvas.drawCircle(b.cx, b.cy, r, borderPaint);
                } else {
                    float h = 19.5f * dp;
                    float r = h * 0.5f;
                    float tw = textPaint.measureText(b.text);
                    float w = Math.max(h, tw + 10.5f * dp);
                    pillRect.set(b.cx - w * 0.5f, b.cy - r, b.cx + w * 0.5f, b.cy + r);
                    canvas.drawRoundRect(pillRect, r, r, bgPaint);
                    canvas.drawRoundRect(pillRect, r, r, borderPaint);
                    Paint.FontMetrics fm = textPaint.getFontMetrics();
                    float baseline = b.cy - (fm.ascent + fm.descent) * 0.5f;
                    canvas.drawText(b.text, b.cx, baseline, textPaint);
                }
            }
        }
    }
}
