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
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Collections;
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
 *  - Detached when the screen is off, another app is open or no selected icon needs a badge.
 */
public final class HomeBadgeOverlayController {

    public interface TouchInteractionListener {
        void onLauncherTouchDown();
        void onSlideFinished();
    }

    // Resolve the package and count together, including aliases and renamed clones.
    static final class BadgeSource {
        final int count;
        final String dotPackage;
        BadgeSource(int count, String dotPackage) {
            this.count = count;
            this.dotPackage = dotPackage;
        }
    }

    public static final class BadgeItem {
        public final float cx;
        public final float cy;
        public final String text;
        public final boolean dotOnly;
        final String dotPackage;
        final float dotRadius;
        private BadgeDotColors.Tint tint;
        private boolean onPage;
        private int pageShift;
        private int cellX, cellTop, cellWidth, cellHeight;
        private boolean folder;

        private void cell(int x, int top, int width, int height, boolean isFolder) {
            cellX = x;
            cellTop = top;
            cellWidth = width;
            cellHeight = height;
            folder = isFolder;
        }

        public BadgeItem(float cx, float cy, String text, boolean dotOnly) {
            this(cx, cy, text, dotOnly, null, 0f);
        }

        private BadgeItem(float cx, float cy, String text, boolean dotOnly, String dotPackage, float dotRadius) {
            this.dotPackage = dotPackage;
            this.dotRadius = dotRadius;
            this.cx = cx;
            this.cy = cy;
            this.text = text;
            this.dotOnly = dotOnly;
        }
    }

    private final AccessibilityService service;
    private final WindowManager windowManager;
    private final float density;
    private final boolean originOs;
    private final Map<String, String> labelCache = new HashMap<String, String>();

    private TouchInteractionListener touchInteractionListener;
    private BadgeCanvasView overlayView;
    private TouchProbeView touchProbeView;
    private boolean attached = false;
    private boolean probeAttached = false;
    private boolean visuallySuppressed = false;
    private List<BadgeItem> pendingCandidateItems = null;
    private long pendingCandidateCaptureMs = 0L;
    private int lastScannedNodes = 0;
    private int lastMaxDepth = 0;
    private int lastMatchedBadges = 0;
    private boolean overviewVisible;
    private boolean checkNativeBadges;
    private int nativeBadgeCount;
    private static final int NO_PAGE = Integer.MIN_VALUE;
    private final Rect pageBounds = new Rect();
    private AccessibilityNodeInfo scannedPage;
    private AccessibilityNodeInfo scannedIcon;
    private final Rect iconBounds = new Rect();
    private boolean partialWorkspace;
    private final List<BadgeItem> neighbors = new ArrayList<>();
    private boolean preservingSlide;
    private final BadgeSlide slide = new BadgeSlide(new BadgeSlide.Listener() {
        @Override public void position(float x) {
            if (overlayView != null && attached && !visuallySuppressed) overlayView.slideTo(x);
        }

        @Override public void finished(boolean valid) {
            if (!attached || visuallySuppressed) return;
            if (!valid) hideVisualTemporarily();
            else preservingSlide = true;
            if (touchInteractionListener != null) touchInteractionListener.onSlideFinished();
        }
    });

    boolean trackingPage() { return slide.running(); }

    boolean startPageMotion() {
        if (!attached || visuallySuppressed || overlayView == null) return false;
        if (slide.running()) return true;
        android.view.Display display = overlayView.getDisplay();
        if (!slide.start(display == null ? 60f : display.getRefreshRate(), Math.round(overlayView.slideX))) return false;
        // Wake the renderer on touch down, before the first translated frame.
        overlayView.invalidate();
        preservingSlide = false;
        return true;
    }

    private void clearScannedPage() {
        if (scannedPage != null) scannedPage.recycle();
        scannedPage = null;
        if (scannedIcon != null) scannedIcon.recycle();
        scannedIcon = null;
        neighbors.clear();
    }


    public void setTouchInteractionListener(TouchInteractionListener listener) {
        this.touchInteractionListener = listener;
    }

    public boolean isVisuallySuppressed() {
        return visuallySuppressed;
    }

    public boolean hasPendingCandidate() {
        return pendingCandidateItems != null;
    }

    public String getDiagnosticSummary() {
        return "attached=" + attached + ",probe=" + probeAttached + ",suppressed=" + visuallySuppressed
                + ",matched=" + lastMatchedBadges + ",native=" + nativeBadgeCount
                + ",adjacent=" + (overlayView == null ? 0 : overlayView.adjacent.size())
                + ",page=" + (scannedPage != null) + ",icon=" + (scannedIcon != null)
                + ",tracking=" + slide.running() + ",offset=" + (overlayView == null ? 0 : (int) overlayView.slideX)
                + ",nodes=" + lastScannedNodes + ",maxD=" + lastMaxDepth;
    }

    public HomeBadgeOverlayController(AccessibilityService service) {
        this.service = service;
        this.windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        float d = service.getResources().getDisplayMetrics().density;
        this.density = d > 0f ? d : 3f;
        this.originOs = RomProfile.isOriginOs(service);
    }

    public boolean isAttached() {
        return attached;
    }

    /**
     * Instantly hides badge artwork without tearing down the WindowManager Surface, keeping the
     * 1x1 ACTION_OUTSIDE touch probe alive while the user remains on the home screen.
     */
    public void hideVisualTemporarily() {
        slide.reset();
        preservingSlide = false;
        clearScannedPage();
        visuallySuppressed = true;
        pendingCandidateItems = null;
        pendingCandidateCaptureMs = 0L;
        if (overlayView != null) {
            overlayView.setItems(Collections.<BadgeItem>emptyList());
            if (overlayView.getVisibility() != View.INVISIBLE) {
                overlayView.setVisibility(View.INVISIBLE);
            }
        }
    }

    /** Hides & detaches both overlays completely (0% GPU/CPU when not on Home Screen or screen OFF). */
    public void hideAndDetach() {
        hideVisualTemporarily();
        visuallySuppressed = false;
        pendingCandidateItems = null;
        pendingCandidateCaptureMs = 0L;
        if (windowManager != null) {
            if (attached && overlayView != null) {
                detachViewSafe(overlayView);
            }
            if (probeAttached && touchProbeView != null) {
                detachViewSafe(touchProbeView);
            }
        }
        attached = false;
        probeAttached = false;
    }

    private void detachViewSafe(View v) {
        try {
            windowManager.removeViewImmediate(v);
        } catch (Throwable ignored) {
            try {
                windowManager.removeView(v);
            } catch (Throwable ignored2) {
            }
        }
    }

    public void destroy() {
        hideAndDetach();
        overlayView = null;
        touchProbeView = null;
        touchInteractionListener = null;
        labelCache.clear();
    }

    /** Pure-JVM stability guard: ensures desktop icons have stopped sliding before revealing badges. */
    public static boolean areBadgePositionsStable(List<BadgeItem> prev, List<BadgeItem> cur, float tolerancePx) {
        if (prev == null || cur == null || prev.size() != cur.size()) {
            return false;
        }
        float tol = Math.max(1f, tolerancePx);
        for (int i = 0; i < cur.size(); i++) {
            BadgeItem a = prev.get(i);
            BadgeItem b = cur.get(i);
            if (a == null || b == null) return false;
            // A push changes the text, not the position of its icon.
            if (a.onPage != b.onPage || Math.abs(a.cx - b.cx) > tol || Math.abs(a.cy - b.cy) > tol) {
                return false;
            }
        }
        return true;
    }

    public void updateFromLauncherRoot(AccessibilityNodeInfo root) {
        updateFromLauncherRoot(root, false);
    }

    /**
     * Scans the active Launcher Accessibility tree (~25-45 icon nodes, < 2 ms) and positions
     * crisp red numeric badges on the top-right corner of every matching visible desktop icon.
     * When requireStableLayout is true (after touch/scroll), waits for two consistent frames
     * (>= 45 ms apart) before revealing so badges never freeze mid-animation.
     *
     * @return true if badges are now visible on screen, false if suppressed/pending/empty.
     */
    public boolean updateFromLauncherRoot(AccessibilityNodeInfo root, boolean requireStableLayout) {
        return updateFromLauncherRoot(root, requireStableLayout, null);
    }

    boolean updateFromLauncherRoot(AccessibilityNodeInfo root, boolean requireStableLayout,
                                   java.util.function.BooleanSupplier stillFocused) {
        long scanStarted = SystemClock.uptimeMillis();
        if (root == null || !IconBadgeEngine.isEnabled(service)) {
            hideAndDetach();
            return false;
        }
        Map<String, Integer> activeCounts = IconBadgeEngine.getActiveDisplayCounts(service);
        if (activeCounts.isEmpty()) {
            hideAndDetach();
            return false;
        }

        // A missing entry hides the badge. An explicit zero requests a neutral label.
        int style = IconBadgeEngine.getBadgeStyle(service);
        boolean colored = style == IconBadgeEngine.STYLE_DOT && IconBadgeEngine.useIconColor(service);
        Map<String, BadgeSource> labels = new HashMap<>();
        for (Map.Entry<String, Integer> e : activeCounts.entrySet()) {
            String pkg = e.getKey();
            int count = e.getValue();
            if (count < 0) continue;
            int profileSep = pkg.indexOf('@');
            boolean clone = profileSep > 0;
            if (clone) pkg = pkg.substring(0, profileSep);
            BadgeSource source = new BadgeSource(count, colored ? pkg : null);
            Map<String, Integer> aliases = new HashMap<>();
            putMax(aliases, getAppLabelNormalized(pkg), count);
            addCommonAliases(pkg, count, aliases);
            String custom = IconBadgeEngine.cloneLabel(service, pkg);
            if (!custom.isEmpty() && !aliases.containsKey(custom)) {
                // Reserve this label even when the clone has no notifications.
                // The description may still contain the original app's name.
                if (!isCloneLabel(custom)) labels.put(CUSTOM_PREFIX + custom, source);
                String plain = stripCloneMark(custom);
                if (clone && !plain.isEmpty()) putSource(labels, CLONE_PREFIX + plain, source);
            }
            for (String name : aliases.keySet()) {
                putSource(labels, (clone ? CLONE_PREFIX : "") + name, source);
            }
        }
        if (labels.isEmpty()) {
            hideAndDetach();
            return false;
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

        List<BadgeItem> items = new ArrayList<BadgeItem>();
        Set<String> placedKeys = new HashSet<String>();
        Rect tmpRect = new Rect();
        lastScannedNodes = 0;
        lastMaxDepth = 0;
        overviewVisible = false;
        partialWorkspace = false;
        nativeBadgeCount = 0;
        checkNativeBadges = originOs && IconBadgeEngine.isSystemNotificationBadgingEnabled(service);
        clearScannedPage();
        BadgeRows rows = originOs && style == IconBadgeEngine.STYLE_DOT ? new BadgeRows(density) : null;
        collectMatchingIcons(root, rows, labels, style, screenW, screenH, tmpRect, items, placedKeys, 0, false, false, NO_PAGE, false, false);
        if (rows != null && !overviewVisible) {
            alignDots(rows, items);
            alignDots(rows, neighbors);
        }
        lastMatchedBadges = overviewVisible ? 0 : items.size();

        if (overviewVisible) {
            hideAndDetach();
            return false;
        }
        if ((partialWorkspace && scannedPage == null) || !stillOnScannedPage(screenW)) {
            // A swipe can start while we are reading the grid. Keep the last
            // coherent pair of pages rather than mixing two coordinate spaces.
            if (!startPageMotion()) hideVisualTemporarily();
            return false;
        }
        if (!canTrackGrid(!items.isEmpty(), scannedPage != null, !neighbors.isEmpty())) {
            hideAndDetach();
            return false;
        }

        // A widget/layout event can precede the scroll event. Do not paint the
        // first intermediate set of coordinates while a page is moving.
        boolean moved = overlayView != null && !overlayView.items.isEmpty()
                && !areBadgePositionsStable(overlayView.items, items, 2f * density);
        // A late scroll event can arrive after the final position was already
        // committed. Keep that identical, focused grid visible during the recheck.
        boolean anchored = scannedPage != null || scannedIcon != null;
        boolean sameVisibleGrid = anchored && !moved && !visuallySuppressed
                && attached && overlayView != null && overlayView.getVisibility() == View.VISIBLE
                && overlayView.slideX == 0f;
        // A settled track already confirmed a stationary page across successive
        // samples. Rebind immediately so the next touch has the new anchor.
        boolean landed = preservingSlide && anchored && attached && !visuallySuppressed;
        boolean gateByStability = !landed && ((requireStableLayout && !sameVisibleGrid) || visuallySuppressed || moved);
        if (gateByStability) {
            long now = SystemClock.uptimeMillis();
            long ageMs = pendingCandidateCaptureMs > 0L ? (now - pendingCandidateCaptureMs) : -1L;
            boolean samePosition = areBadgePositionsStable(pendingCandidateItems, items, 1.5f * density);
            boolean settled = ageMs >= 45L && ageMs <= 600L && samePosition;
            if (!settled) {
                if (samePosition && ageMs >= 0L && ageMs < 45L) return false;
                pendingCandidateItems = items;
                pendingCandidateCaptureMs = now;
                if (!preservingSlide && overlayView != null) {
                    overlayView.setItems(Collections.<BadgeItem>emptyList());
                    if (overlayView.getVisibility() != View.INVISIBLE) {
                        overlayView.setVisibility(View.INVISIBLE);
                    }
                }
                return false;
            }
        }

        // Binder calls while walking a large launcher grid can outlive the window.
        // Re-check focus before revealing the surface, even if the old tree looks stable.
        if (stillFocused != null && (gateByStability || landed || !attached
                || SystemClock.uptimeMillis() - scanStarted > 60L) && !stillFocused.getAsBoolean()) {
            hideAndDetach();
            return false;
        }
        pendingCandidateItems = null;
        pendingCandidateCaptureMs = 0L;
        visuallySuppressed = false;
        preservingSlide = false;
        slide.bind(scannedPage, pageBounds, scannedIcon, iconBounds, screenW);
        ensureAttached();
        ensureTouchProbeAttached();
        if (overlayView != null) {
            if (overlayView.getVisibility() != View.VISIBLE) {
                overlayView.setVisibility(View.VISIBLE);
            }
            overlayView.setItems(items, new ArrayList<>(neighbors));
        }
        return true;
    }

    private static String localId(String viewId) {
        if (viewId == null) return "";
        return viewId.substring(viewId.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
    }

    static boolean isOverviewContainer(CharSequence cls, String viewId) {
        String type = cls == null ? "" : cls.toString().toLowerCase(java.util.Locale.ROOT);
        String id = localId(viewId);
        return type.contains("recentsview") || type.contains("overviewpanel")
                || type.contains("recenttask") || type.contains("recentapps") || type.contains("recentview")
                || type.endsWith("taskstackview") || type.endsWith("taskthumbnailview")
                || type.endsWith("recentsactivity") || type.endsWith("taskview")
                || id.startsWith("overview_") || id.startsWith("recents_") || id.startsWith("recent_task")
                || id.equals("recent_view") || id.equals("task_view")
                || id.equals("task_thumbnail") || id.equals("task_view_thumbnail") || id.equals("task_stack_view");
    }

    static boolean isOverviewTitle(CharSequence title) {
        if (title == null || title.length() > 52) return false;
        switch (title.toString().trim().toLowerCase(java.util.Locale.ROOT)) {
            case "recent apps": case "recents": case "recent tasks": case "overview":
            case "недавние приложения": case "недавние задачи": case "недавние":
            case "последние приложения": case "обзор задач": case "最近任务": case "最近应用": case "多任务":
                return true;
            default: return false;
        }
    }

    private static boolean clearLabel(CharSequence text) {
        if (text == null || text.length() > 56) return false;
        switch (text.toString().trim().toLowerCase(java.util.Locale.ROOT).replace('ё', 'е')) {
            case "закрыть все": case "очистить все": case "закрыть все приложения":
            case "очистить все задачи": case "очистить память": case "очистить недавние приложения":
            case "clear all": case "close all": case "close all apps": case "clear all tasks":
            case "clear all apps": case "clear recent apps": case "一键清理": case "一键加速":
            case "全部清除": case "全部清理": case "清除全部": case "清理全部": case "关闭全部": case "全部关闭":
                return true;
            default: return false;
        }
    }

    // Some OriginOS builds expose only a small clear button below the carousel.
    // It must not be subjected to the large-container area threshold.
    static boolean isOverviewControl(String viewId, CharSequence label, CharSequence description,
                                     int centerX, int centerY, int width, int height) {
        if (width <= 0 || height <= 0 || centerY < height * .70f || centerY >= height
                || Math.abs(centerX - width / 2) > width * .20f) return false;
        String id = localId(viewId);
        return id.contains("clear_all") || id.contains("clearall") || id.contains("close_all")
                || id.contains("clear_recent") || id.contains("recent_clear") || id.contains("recents_clear")
                || id.equals("clear_task") || id.equals("clear_button") || id.equals("clear_btn")
                || id.equals("clear_memory") || id.equals("clean_all") || id.equals("clean_button")
                || clearLabel(label) || clearLabel(description);
    }

    static boolean canTrackGrid(boolean visible, boolean anchored, boolean nearby) {
        return visible || (anchored && nearby);
    }

    // The launcher clips the outer edge of each page. Classify the inner
    // edge instead. Cache two pages in either direction for consecutive flicks.
    static int neighborShift(int left, int right, int width) {
        if (width <= 0) return NO_PAGE;
        if (left >= width - 8 && left < width * 1.3f) return width;
        if (right <= 8 && right > -width * .3f) return -width;
        if (left >= 2 * width - 12 && left < width * 2.3f) return width * 2;
        if (right <= -width + 12 && right > -width * 1.3f) return -width * 2;
        return NO_PAGE;
    }

    private boolean stillOnScannedPage(int width) {
        if (scannedPage == null) return true;
        if (!scannedPage.refresh()) return false;
        Rect now = new Rect();
        scannedPage.getBoundsInScreen(now);
        return samePageFrame(pageBounds.left, pageBounds.right, now.left, now.right, width)
                && Math.abs(now.top - pageBounds.top) <= 4 && Math.abs(now.bottom - pageBounds.bottom) <= 4;
    }

    static boolean samePageFrame(int left, int right, int newLeft, int newRight, int width) {
        return width > 0 && Math.abs(left - newLeft) <= 4 && Math.abs(right - newRight) <= 4
                && Math.abs(newLeft + newRight - width) <= 10;
    }

    static boolean dockContainer(String id) {
        String name = localId(id);
        return name.contains("hotseat") || name.contains("hot_seat")
                || name.equals("dock") || name.startsWith("dock_") || name.equals("dockbar");
    }

    // Some launcher trees flatten the page between the workspace and the icons.
    // In a tree without IDs only use the upper grid, never guess about the dock.
    static boolean scrollingIcon(boolean dock, boolean inWorkspace, boolean onPage,
                                 int centerY, int screenW, int screenH) {
        if (dock) return false;
        if (inWorkspace || onPage) return true;
        return screenH > screenW && centerY < screenH * .83f;
    }

    private void alignDots(BadgeRows rows, List<BadgeItem> items) {
        for (int i = 0; i < items.size(); i++) {
            BadgeItem b = items.get(i);
            if (!b.onPage) continue;
            int top = rows.alignedTop(b.pageShift, b.cellX, b.cellTop, b.cellWidth, b.cellHeight, b.folder);
            if (top == b.cellTop) continue;
            BadgeItem aligned = new BadgeItem(b.cx, Math.max(24f * density, b.cy + top - b.cellTop),
                    b.text, b.dotOnly, b.dotPackage, b.dotRadius);
            aligned.onPage = true;
            aligned.pageShift = b.pageShift;
            items.set(i, aligned);
        }
    }

    private void collectMatchingIcons(
            AccessibilityNodeInfo node, BadgeRows rows,
            Map<String, BadgeSource> labels,
            int style,
            int screenW,
            int screenH,
            Rect tmpRect,
            List<BadgeItem> out,
            Set<String> placedKeys,
            int depth, boolean parentClone, boolean workspaceChild, int pageShift,
            boolean inWorkspace, boolean dock) {
        if (node == null || depth > 22 || overviewVisible) return;
        lastScannedNodes++;
        if (depth > lastMaxDepth) lastMaxDepth = depth;

        if (workspaceChild) {
            node.getBoundsInScreen(tmpRect);
            if (tmpRect.height() > screenH / 2) {
                if (Math.abs(tmpRect.centerX() - screenW / 2) <= 5 && tmpRect.width() > screenW * .7f) {
                    if (scannedPage == null) {
                        scannedPage = AccessibilityNodeInfo.obtain(node);
                        pageBounds.set(tmpRect);
                    }
                    pageShift = 0;
                } else {
                    pageShift = neighborShift(tmpRect.left, tmpRect.right, screenW);
                    if (pageShift == NO_PAGE) {
                        if (tmpRect.right > 0 && tmpRect.left < screenW) partialWorkspace = true;
                        return;
                    }
                }
            }
        }
        boolean adjacent = pageShift != NO_PAGE && pageShift != 0;
        // Keep off-screen descendants of the cached pages.
        if (!adjacent && depth >= 4 && depth <= 10) {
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
        String id = node.getViewIdResourceName();
        boolean workspace = id != null && id.endsWith(":id/workspace");
        dock |= id != null && dockContainer(id);
        if (node.isVisibleToUser()) {
            node.getBoundsInScreen(tmpRect);
            boolean large = tmpRect.width() > screenW / 3 && tmpRect.height() > screenH / 4;
            if (tmpRect.intersects(0, 0, screenW, screenH) &&
                    ((large && (isOverviewContainer(node.getClassName(), id) || isOverviewTitle(desc)
                            || isOverviewTitle(node.getPaneTitle())))
                    || isOverviewControl(id, txt, desc, tmpRect.centerX(), tmpRect.centerY(), screenW, screenH))) {
                overviewVisible = true;
                return;
            }
        }
        if (out.size() >= 24 && !adjacent && depth > 4 && !workspace) return;
        boolean isClone = parentClone || isCloneLabel(txt) || isCloneLabel(desc)
                || isCloneLabel(node.getStateDescription()) || isCustomClone(txt, desc, labels);
        BadgeSource source = matchLabel(txt, labels, isClone);
        if (source == null) source = matchLabel(desc, labels, isClone);

        // Android caches each child independently. After a cancelled drag a
        // neighbor can still have its mid-swipe screen X even when the page is
        // centered again. Refresh only matched grid icons, then check the page
        // once before committing. Never bind a recycled icon to the old label.
        if (source != null && !dock && (inWorkspace || originOs)) {
            if (!node.refresh() || !android.text.TextUtils.equals(txt, node.getText())
                    || !android.text.TextUtils.equals(desc, node.getContentDescription())) return;
        }

        boolean gridDot = rows != null && !dock && (source != null || node.isClickable())
                && (txt != null || desc != null);
        boolean folder = gridDot && BadgeRows.folder(id, node.getClassName(), txt, desc);
        if (gridDot && !folder && (adjacent || node.isVisibleToUser())) {
            node.getBoundsInScreen(tmpRect);
            if (adjacent) {
                Rect cell = new Rect();
                node.getBoundsInParent(cell);
                int left = pageShift > 0 ? tmpRect.left : tmpRect.right - cell.width();
                rows.add(pageShift, left - pageShift + cell.width() / 2, tmpRect.top, cell.width(), cell.height());
            } else if (scrollingIcon(dock, inWorkspace, pageShift == 0, tmpRect.centerY(), screenW, screenH)) {
                rows.add(0, tmpRect.centerX(), tmpRect.top, tmpRect.width(), tmpRect.height());
            }
        }

        Rect local = null;
        if (source != null && (adjacent || node.isVisibleToUser())) {
            node.getBoundsInScreen(tmpRect);
            if (adjacent) {
                local = new Rect();
                node.getBoundsInParent(local);
            }
            // A short label or preview thumbnail belongs to its containing cell.
            // Use the same outer geometry on the incoming and stationary pages.
            if ((adjacent ? local.height() : tmpRect.height()) < Math.round(38f * density)) {
                AccessibilityNodeInfo parent = node.getParent();
                if (parent != null) {
                    try {
                        Rect size = new Rect();
                        if (adjacent) parent.getBoundsInParent(size);
                        else parent.getBoundsInScreen(size);
                        if (size.width() >= Math.round(32f * density) && size.width() <= Math.round(165f * density)
                                && size.height() >= Math.round(44f * density) && size.height() <= Math.round(185f * density)) {
                            if (gridDot) folder |= BadgeRows.folder(parent.getViewIdResourceName(),
                                    parent.getClassName(), parent.getText(), parent.getContentDescription());
                            if (adjacent) local.set(size);
                            parent.getBoundsInScreen(tmpRect);
                        }
                    } finally {
                        parent.recycle();
                    }
                }
            }
        }
        if (adjacent && source != null && neighbors.size() < 96) {
            // Accessibility clips off-screen coordinates. Only use the icon's original
            // size and its unclipped edge, never guess coordinates from the grid.
            int w = local.width();
            int left = pageShift > 0 ? tmpRect.left : tmpRect.right - w;
            if (w >= 32 * density && w <= 165 * density && local.height() >= 32 * density
                    && local.height() <= 185 * density && tmpRect.top >= 28 * density && tmpRect.bottom <= screenH
                    && left >= pageShift - 8 && left + w <= pageShift + screenW + 8
                    && !(checkNativeBadges && hasNativeBadge(desc, node.getStateDescription()))
                    && placedKeys.add("p" + left / 20 + ":" + tmpRect.top / 20)) {
                int center = left - pageShift + w / 2;
                BadgeItem item = placeBadge(center, tmpRect.top, w, screenW, density, originOs, source, style, pageShift);
                item.onPage = true;
                item.pageShift = pageShift;
                item.cell(center, tmpRect.top, w, local.height(), folder);
                neighbors.add(item);
                return;
            }
        }
        if (!adjacent && out.size() < 24 && source != null && node.isVisibleToUser()) {
            int minIconPx = Math.round(32f * density);
            int maxIconPx = Math.round(165f * density);
            int maxHeightPx = Math.round(185f * density);
            int w = tmpRect.width();
            int h = tmpRect.height();
            // Only match real home-screen app icon bounds (exclude full-width search bars/widgets/status bar)
            if (w >= minIconPx && w <= maxIconPx && h >= minIconPx && h <= maxHeightPx
                    && tmpRect.left >= -8 && tmpRect.right <= screenW + 8
                    && tmpRect.top >= Math.round(28f * density) && tmpRect.bottom <= screenH) {
                String dedup = (tmpRect.left / 20) + ":" + (tmpRect.top / 20);
                if (!placedKeys.contains(dedup)) {
                    placedKeys.add(dedup);
                    if (checkNativeBadges && hasNativeBadge(desc, node.getStateDescription())) {
                        nativeBadgeCount++;
                        return;
                    }
                    BadgeItem item = placeBadge(tmpRect.centerX(), tmpRect.top, w, screenW, density,
                            originOs, source, style, 0);
                    item.cell(tmpRect.centerX(), tmpRect.top, w, h, folder);
                    item.onPage = scrollingIcon(dock, inWorkspace, pageShift == 0,
                            tmpRect.centerY(), screenW, screenH);
                    // Keep the node's own bounds, even if the badge was placed
                    // using a larger parent around a short text label.
                    if (item.onPage && (scannedIcon == null || Math.abs(tmpRect.centerX() - screenW / 2)
                            < Math.abs(iconBounds.centerX() - screenW / 2))) {
                        node.getBoundsInScreen(tmpRect);
                        if (!tmpRect.isEmpty() && tmpRect.left >= 0 && tmpRect.right <= screenW) {
                            if (scannedIcon != null) scannedIcon.recycle();
                            scannedIcon = AccessibilityNodeInfo.obtain(node);
                            iconBounds.set(tmpRect);
                        }
                    }
                    out.add(item);
                    return; // Don't duplicate badge on inner child TextViews of the same icon
                }
            }
        }

        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && !overviewVisible; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collectMatchingIcons(child, rows, labels, style, screenW, screenH, tmpRect, out, placedKeys, depth + 1,
                        isClone, originOs && workspace, pageShift, inWorkspace || workspace, dock);
            } finally {
                child.recycle();
            }
        }
    }

    static final String CLONE_PREFIX = "@clone:";
    static final String CUSTOM_PREFIX = "@custom:";
    static boolean isCustomClone(CharSequence label, CharSequence desc, Map<String, ?> map) {
        return (label != null && map.containsKey(CUSTOM_PREFIX + IconBadgeEngine.normalizeIconLabel(label)))
                || (desc != null && map.containsKey(CUSTOM_PREFIX + IconBadgeEngine.normalizeIconLabel(desc)));
    }

    private static final java.util.regex.Pattern CLONE_MARK = java.util.regex.Pattern.compile(
            "(?iu)(?:^|[\\s(,，·\\[（【:])(?:клон(?: приложения)?|клонированное приложение|"
            + "app clone|clone(?:d app)?|dual app|分身|应用分身|双开)(?=$|[\\s),，·\\]）】:：])[)）\\]】]?|"
            + "^[\\s\\p{Zs}\\p{Cf}]*(?:(?:[|｜][\\s\\p{Zs}\\p{Cf}]*[|｜]|Ⅱ|ⅱ|∥|‖)[.·•:：\\s\\p{Zs}\\p{Cf}]*"
            + "|II[.·•:：\\s\\p{Zs}\\p{Cf}]+)|[（(【\\[]分身[）)】\\]]");
    private static final java.util.regex.Pattern CLONE_TRIM = java.util.regex.Pattern.compile(
            "^[.,，:：·\\s)）\\]】]+|[.,，:：·)）\\]】\\s]+$");

    static boolean isCloneLabel(CharSequence raw) {
        if (raw == null || raw.length() == 0 || raw.length() > 150) return false;
        return CLONE_MARK.matcher(raw).find();
    }

    private static String stripCloneMark(String norm) {
        return CLONE_TRIM.matcher(CLONE_MARK.matcher(norm).replaceAll("")).replaceAll("");
    }

    static <T> T matchLabel(CharSequence raw, Map<String, T> map, boolean clone) {
        String norm = IconBadgeEngine.normalizeIconLabel(raw);
        if (norm.isEmpty() || norm.length() > 150) return null;
        if (clone) norm = stripCloneMark(norm);
        String prefix = clone ? CLONE_PREFIX : "";
        T direct = map.get(prefix + norm);
        if (direct != null) return direct;
        int sep = norm.indexOf(',');
        if (sep < 0) sep = norm.indexOf('，');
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

    static void putSource(Map<String, BadgeSource> labels, String key, BadgeSource source) {
        BadgeSource prev = labels.get(key);
        if (prev == null || source.count > prev.count) labels.put(key, source);
    }

    private static void putMax(Map<String, Integer> map, String key, int count) {
        if (key == null || key.isEmpty() || count < 0) return;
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

    private static final java.util.regex.Pattern NATIVE_COUNT = java.util.regex.Pattern.compile(
            "(?iu)(?:^|[\\s,，(（])(?:[1-9][0-9]{0,3}\\+?\\s*(?:(?:нов\\p{L}*|непрочитанн\\p{L}*|new|unread)\\s+)?"
            + "(?:сообщени\\p{L}*|уведомлени\\p{L}*|notifications?|messages?|unread|条(?:未读)?(?:消息|通知))"
            + "|(?:уведомлени\\p{L}*|непрочитанн\\p{L}*|notifications?|unread)\\s*[:：]\\s*[1-9][0-9]{0,3}\\+?)"
            + "(?:$|[\\s.,，)）])");

    static boolean hasNativeBadge(CharSequence description, CharSequence state) {
        return (description != null && description.length() <= 150 && NATIVE_COUNT.matcher(description).find())
                || (state != null && state.length() <= 80 && NATIVE_COUNT.matcher(state).find());
    }

    static BadgeItem placeBadge(int centerX, int top, int width, int screenW, float dp,
                                boolean originOs, int count, int style) {
        return placeBadge(centerX, top, width, screenW, dp, originOs, new BadgeSource(count, null), style, 0);
    }

    static BadgeItem placeBadge(int centerX, int top, int width, int screenW, float dp,
                                boolean originOs, BadgeSource source, int style, int pageShift) {
        int count = source.count;
        // The native right edge is fixed: the one-digit circle sits ~7px
        // farther right than the two-digit pill on a 490dpi OriginOS 7 grid.
        float iconSide = Math.min(width, Math.round((originOs ? 50f : 62f) * dp));
        if (style == IconBadgeEngine.STYLE_DOT && source.dotPackage != null && count > 0) {
            float radius = iconSide * BadgeDotPalette.RADIUS;
            // Circular masks have an empty corner. Pull the dot in a little on
            // other launchers so it overlaps the glyph rather than floating off it.
            float inset = iconSide * (originOs ? BadgeDotPalette.INSET : .10f);
            float x = Math.min(screenW - radius, centerX + .5f * iconSide - inset);
            float y = Math.max(24f * dp, top + (originOs ? 9f : 5f) * dp + inset);
            return new BadgeItem(x + pageShift, y, "", true, source.dotPackage, radius);
        }
        boolean single = style == IconBadgeEngine.STYLE_NUMBER && count > 0 && count < 10;
        float offset = originOs ? iconSide * (single ? 0.41f : 0.365f) : iconSide * 0.5f - 3f * dp;
        float cx = Math.min(screenW - 14f * dp, centerX + offset);
        float cy = Math.max(24f * dp, top + (originOs ? (count > 0 ? 12f : 13f) * dp
                : Math.round(4f * dp) + 5f * dp));
        String text = count == 0 ? "0" : IconBadgeEngine.formatBadgeText(count, style);
        return new BadgeItem(cx + pageShift, cy, text, style == IconBadgeEngine.STYLE_DOT);
    }

    private void ensureAttached() {
        if (attached || windowManager == null) return;
        if (overlayView == null) {
            overlayView = new BadgeCanvasView(service, density, originOs);
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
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

    /**
     * Attaches a 1x1 invisible touch probe in the (0,0) top-left screen bezel corner with
     * FLAG_NOT_TOUCH_MODAL | FLAG_WATCH_OUTSIDE_TOUCH. Android InputDispatcher delivers
     * MotionEvent.ACTION_OUTSIDE synchronously at 0 ms on ACTION_DOWN anywhere on screen without
     * blocking or altering a single tap or swipe.
     */
    private void ensureTouchProbeAttached() {
        if (probeAttached || windowManager == null) return;
        if (touchProbeView == null) {
            touchProbeView = new TouchProbeView(service);
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        lp.setTitle("KaiBadgeTouchProbe");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            windowManager.addView(touchProbeView, lp);
            probeAttached = true;
        } catch (Throwable ignored) {
            probeAttached = false;
        }
    }

    private final class TouchProbeView extends View {
        TouchProbeView(Context context) {
            super(context);
            setWillNotDraw(true);
            setAlpha(0f);
            setClickable(false);
            setFocusable(false);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                if (!startPageMotion()) hideVisualTemporarily();
                TouchInteractionListener l = touchInteractionListener;
                if (l != null) {
                    l.onLauncherTouchDown();
                }
            }
            return false;
        }
    }

    private static final class BadgeCanvasView extends android.widget.FrameLayout {
        private final float dp;
        private final boolean originOs;
        private final float baselineOffset;
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private List<BadgeItem> items = new ArrayList<BadgeItem>();

        BadgeCanvasView(Context context, float density, boolean originOs) {
            super(context);
            this.dp = density;
            this.originOs = originOs;
            bgPaint.setStyle(Paint.Style.FILL);
            if (!originOs) {
                bgPaint.setShadowLayer(2.5f * dp, 0f, 1.2f * dp, 0x55000000);
                borderPaint.setColor(0xEEFFFFFF);
                borderPaint.setStyle(Paint.Style.STROKE);
                borderPaint.setStrokeWidth(1.2f * dp);
            }

            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize((originOs ? 11f : 11.5f) * dp);
            textPaint.setTypeface(originOs ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
            if (originOs) {
                Rect digit = new Rect();
                textPaint.getTextBounds("0", 0, 1, digit);
                baselineOffset = -digit.exactCenterY();
            } else {
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                baselineOffset = -(fm.ascent + fm.descent) * 0.5f;
            }
        }

        private List<BadgeItem> adjacent = Collections.emptyList();
        private float slideX;

        // A hardware display list per occupied page. Move only the transform on
        // each frame. The dock has a separate, fixed layer and never scrolls.
        private final class Page extends View {
            final int offset;
            final List<BadgeItem> marks = new ArrayList<>();

            Page(int offset) {
                super(BadgeCanvasView.this.getContext());
                this.offset = offset;
                setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }

            @Override protected void onDraw(Canvas canvas) {
                for (int i = 0; i < marks.size(); i++) {
                    BadgeItem b = marks.get(i);
                    drawMark(canvas, b, b.cx - b.pageShift);
                }
            }
        }

        void slideTo(float x) {
            slideX = x;
            for (int i = 0; i < getChildCount(); i++) {
                Page page = (Page) getChildAt(i);
                if (page.offset != NO_PAGE) page.setTranslationX(page.offset + x);
            }
        }

        private void addMark(BadgeItem b) {
            int offset = b.onPage ? b.pageShift : NO_PAGE;
            Page page = null;
            for (int i = 0; i < getChildCount(); i++) {
                Page candidate = (Page) getChildAt(i);
                if (candidate.offset == offset) {
                    page = candidate;
                    break;
                }
            }
            if (page == null) {
                page = new Page(offset);
                addView(page, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
            }
            if (b.dotPackage != null) b.tint = BadgeDotColors.request(page, b.dotPackage);
            page.marks.add(b);
        }

        void setItems(List<BadgeItem> next) {
            setItems(next, Collections.emptyList());
        }

        void setItems(List<BadgeItem> next, List<BadgeItem> nearby) {
            items = next;
            adjacent = nearby;
            for (int i = 0; i < getChildCount(); i++) ((Page) getChildAt(i)).marks.clear();
            for (BadgeItem b : items) addMark(b);
            for (BadgeItem b : adjacent) addMark(b);
            for (int i = getChildCount() - 1; i >= 0; i--) {
                Page page = (Page) getChildAt(i);
                if (page.marks.isEmpty()) removeViewAt(i);
                else page.invalidate();
            }
            slideTo(0f);
        }

        private void drawMark(Canvas canvas, BadgeItem b, float x) {
            if (b.tint != null) {
                // Defer the first frame until the icon is ready. No flash of the legacy red dot.
                if (b.tint.color != 0) {
                    dotPaint.setColor(b.tint.color);
                    canvas.drawCircle(x, b.cy, b.dotRadius, dotPaint);
                }
                return;
            }
            bgPaint.setColor("0".equals(b.text) ? 0xFF606977 : (originOs ? 0xFFFF2D00 : 0xFFFF3B30));
            if (b.dotOnly || b.text == null || b.text.isEmpty()) {
                float r = 5.5f * dp;
                canvas.drawCircle(x, b.cy, r, bgPaint);
                if (!originOs) canvas.drawCircle(x, b.cy, r, borderPaint);
            } else {
                float h = (originOs ? 18f : 19.5f) * dp;
                float r = h * 0.5f;
                float tw = textPaint.measureText(b.text);
                float w = Math.max(h, tw + (originOs ? 5.5f : 10.5f) * dp);
                pillRect.set(x - w * 0.5f, b.cy - r, x + w * 0.5f, b.cy + r);
                canvas.drawRoundRect(pillRect, r, r, bgPaint);
                if (!originOs) canvas.drawRoundRect(pillRect, r, r, borderPaint);
                canvas.drawText(b.text, x, b.cy + baselineOffset, textPaint);
            }
        }
    }
}
