package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

import static com.kaiserdev.geminitrigger.HomeLoopGesture.*;

/** Optional OriginOS desktop loop. No touch layer, simulated swipes or idle polling. */
final class HomeLoopController {
    static final String ENABLED = "home_loop_enabled", KEEP_FEED = "home_loop_keep_feed";
    private static final String HOME = "com.bbk.launcher2", BOARD = "com.vivo.hiboard";
    private static final String WORKSPACE = HOME + ":id/workspace";
    private final GeminiPowerService service;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HomeLoopGesture gesture = new HomeLoopGesture();
    private final Landing landing = new Landing();
    private final EdgeReturn returning = new EdgeReturn();
    private final StableEdge stable = new StableEdge();
    private int missingScans;
    private final boolean keepFeed;
    private boolean listening, closed;
    private int edge, count, width, homeId = -1;
    private int feedId = -1, pendingEdge, remaining, completed;
    private long sentAt, lastArrivalMs;
    private boolean feedStarted, feedPull;
    private long feedUntil, quietUntil;
    private AccessibilityNodeInfo moving;
    private String state = "idle", lastFeed = "none";
    private String lastWrap = "none";
    private int lastX, lastDx;

    HomeLoopController(GeminiPowerService service, boolean keepFeed) {
        this.service = service;
        this.keepFeed = keepFeed;
    }

    boolean keepsFeed() { return keepFeed; }
    boolean watching() { return listening && !closed; }

    String status() {
        return state + " listening=" + listening + " edge=" + edge + " pages=" + count
                + " x=" + lastX + " dx=" + lastDx + " wraps=" + completed + " keepFeed=" + keepFeed
                + " feed=" + lastFeed + " arrivalMs=" + lastArrivalMs + " result=" + lastWrap;
    }

    private boolean allowed() {
        return !closed && service.isMasterEnabled() && !service.isForegroundAppBlacklisted()
                && service.isScreenInteractiveNow() && !service.isKeyguardLockedNow()
                && service.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    private void listen(boolean on) {
        if (listening == on) return;
        listening = on;
        service.homeLoopProfileChanged();
    }

    void close() {
        closed = true;
        leave();
    }

    private void leave() {
        if (moving != null || pendingEdge != 0 || landing.pending()) lastWrap = "interrupted";
        main.removeCallbacksAndMessages(null);
        landing.reset();
        returning.reset();
        stable.reset();
        missingScans = 0;
        if (moving != null) moving.recycle();
        moving = null;
        gesture.reset();
        remaining = pendingEdge = edge = count = 0;
        homeId = feedId = -1;
        feedUntil = quietUntil = 0;
        feedStarted = feedPull = false;
        state = "away";
        listen(false);
    }

    void refresh() {
        if (!allowed()) { leave(); return; }
        if (moving != null || feedId >= 0 || pendingEdge != 0 || landing.pending()) return;
        scheduleScan(110);
    }

    private void scheduleScan(int delay) {
        main.removeCallbacks(scan);
        main.postDelayed(scan, delay);
    }

    // The launcher and HiBoard are separate windows in the same home task.
    // Some releases deliver the focus change before the board's first scroll.
    private void startFeed(int id, long now) {
        if (id < 0 || keepFeed || !listening || edge != FIRST || feedId >= 0
                || now < quietUntil || pendingEdge != 0 || moving != null) return;
        main.removeCallbacks(scan);
        gesture.reset();
        feedId = id;
        feedUntil = now + 1450;
        feedStarted = feedPull = false;
        state = "feed";
        lastFeed = "entered";
        main.postDelayed(expireFeed, 1470);
    }

    void event(AccessibilityEvent e, String pkg, int type) {
        if (closed) return;
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            int changes = e.getWindowChanges();
            // Focus changes from the shade or a transient side panel can arrive
            // without a package or a second window-state event from the launcher.
            if ((changes & (AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
                    | AccessibilityEvent.WINDOWS_CHANGE_FOCUSED)) != 0 && feedId < 0 && moving == null
                    && !landing.pending()) {
                if (returning.pending() && e.getWindowId() == homeId) scheduleScan(16);
                else if (pendingEdge == 0) scheduleScan(150);
            }
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String cls = String.valueOf(e.getClassName());
            if (GeminiPowerService.isToastWindowClass(cls)) return;
            if (HOME.equals(pkg) && !GeminiPowerService.isRecentsOrOverviewClass(cls)) {
                if (!allowed()) { leave(); return; }
                listen(true);
                if (feedId >= 0) {
                    // A long enough pull can return to the launcher without fully opening the cards.
                    boolean wrap = feedPull && now < feedUntil;
                    clearFeed();
                    if (wrap) {
                        returning.start(FIRST, true, now + 420);
                        request(FIRST, 65);
                    }
                }
                if (moving == null && pendingEdge == 0 && !landing.pending()) scheduleScan(180);
            } else if (BOARD.equals(pkg) && !keepFeed && listening && edge == FIRST) {
                startFeed(e.getWindowId(), now);
            } else if (!pkg.isEmpty() && !(BOARD.equals(pkg) && feedId >= 0)
                    && !(service.getPackageName().equals(pkg) && !cls.endsWith("Activity"))) {
                boolean checkReturn = listening;
                leave();
                if (checkReturn) scheduleScan(300);
            }
            return;
        }
        if (type != AccessibilityEvent.TYPE_VIEW_SCROLLED || !watching()
                || moving != null || pendingEdge != 0 || landing.pending() || now < quietUntil) return;
        int x = e.getScrollX();
        if (BOARD.equals(pkg) && feedId < 0 && edge == FIRST && !keepFeed) {
            startFeed(e.getWindowId(), now);
        }
        if (BOARD.equals(pkg) && e.getWindowId() == feedId && feedId >= 0 && now < feedUntil
                && "android.widget.FrameLayout".contentEquals(String.valueOf(e.getClassName()))) {
            lastX = x;
            lastDx = e.getScrollDeltaX();
            feedStarted |= enteringFeed(width, x, lastDx, e.getScrollDeltaY());
            feedPull |= feedStarted && committedFeedSwipe(width, x, e.getScrollDeltaY());
            lastFeed = feedPull ? "pull" : "motion";
            if (feedPull && x <= width / 24) {
                main.removeCallbacks(closeFeed);
                main.postDelayed(closeFeed, 55);
            } else main.removeCallbacks(closeFeed);
            return;
        }
        if (!HOME.equals(pkg) || feedId >= 0 || e.getWindowId() != homeId) return;
        // The class name varies by launcher build. Only accept the actual
        // workspace; never interpret widget or folder scrolls as a pull.
        scheduleScan(scanDelay(count, width, x));
        if (edge == MIDDLE) return;
        AccessibilityNodeInfo source = e.getSource();
        if (source == null) return;
        boolean workspace = WORKSPACE.equals(source.getViewIdResourceName());
        source.recycle();
        if (!workspace) return;
        lastX = x;
        lastDx = e.getScrollDeltaX();
        if (gesture.pull(edge, count, width, x, now)) {
            returning.start(edge, false, now + 520);
            request(edge, 24);
        }
    }

    private void clearFeed() {
        main.removeCallbacks(closeFeed);
        main.removeCallbacks(expireFeed);
        feedUntil = 0;
        feedId = -1;
        feedStarted = feedPull = false;
    }

    private void expireFeedWindow() {
        clearFeed();
        edge = MIDDLE;
        scheduleScan(0);
    }
    private final Runnable expireFeed = this::expireFeedWindow;

    private void closeOpenedFeed() {
        try {
            dismissConfirmedFeed();
        } catch (RuntimeException staleWindow) {
            leave();
        }
    }

    private void dismissConfirmedFeed() {
        if (!allowed() || !feedPull || SystemClock.uptimeMillis() >= feedUntil) return;
        lastFeed = "checking";
        // Never send Back to an arbitrary foreground app or to a previously open feed.
        AccessibilityNodeInfo root = service.getRootInActiveWindowSafe();
        if (root == null) return;
        try {
            if (root.getWindowId() != feedId || !BOARD.contentEquals(String.valueOf(root.getPackageName()))) return;
            List<AccessibilityWindowInfo> windows = service.getWindowsSafe();
            if (windows == null) return;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getId() != feedId || !w.isFocused() || !w.isActive()
                        || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || (w.getTitle() != null && !"HiBoard".equals(w.getTitle().toString()))) continue;
                clearFeed();
                if (service.sendGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
                    lastFeed = "dismissed";
                    returning.start(FIRST, true, SystemClock.uptimeMillis() + 850);
                    request(FIRST, 90);
                }
                return;
            }
        } finally { root.recycle(); }
    }
    private final Runnable closeFeed = this::closeOpenedFeed;

    private void request(int from, int delay) {
        main.removeCallbacks(scan);
        stable.reset();
        pendingEdge = from;
        lastWrap = "requested";
        state = "pending";
        main.postDelayed(scan, delay);
    }

    private AccessibilityNodeInfo workspace() {
        AccessibilityNodeInfo root = service.getRootInActiveWindowSafe();
        if (root == null) return null;
        try {
            if (BOARD.contentEquals(String.valueOf(root.getPackageName()))) {
                startFeed(root.getWindowId(), SystemClock.uptimeMillis());
                return null;
            }
            if (!HOME.contentEquals(String.valueOf(root.getPackageName())) || !service.isBadgeHomeWindow(root)) return null;
            if (!listening) {
                listen(true);
                scheduleScan(140);
                return null;
            }
            List<AccessibilityNodeInfo> result = root.findAccessibilityNodeInfosByViewId(WORKSPACE);
            if (result == null || result.isEmpty()) return null;
            AccessibilityNodeInfo node = result.get(0);
            for (int i = 1; i < result.size(); ++i) result.get(i).recycle();
            if (node.isVisibleToUser() && node.getWindowId() == root.getWindowId()
                    && supported(node.getChildCount()) && HOME.contentEquals(String.valueOf(node.getPackageName()))) return node;
            node.recycle();
            return null;
        } finally { root.recycle(); }
    }

    private static int pageOffset(AccessibilityNodeInfo ws, int index, Rect area, boolean verify) {
        AccessibilityNodeInfo page = ws.getChild(index);
        if (page == null) return NO_CENTER;
        try {
            // Accessibility can keep clipped bounds from an earlier scroll.
            if (verify && !page.refresh()) return NO_CENTER;
            Rect r = new Rect();
            page.getBoundsInScreen(r);
            return centerOffset(r.left, r.right, r.height(), area.left, area.width(),
                    area.height(), page.isVisibleToUser());
        } finally { page.recycle(); }
    }

    private void scanHome() {
        if (moving != null || feedId >= 0) return;
        if (!allowed()) { leave(); return; }
        AccessibilityNodeInfo ws = null;
        try {
            boolean wasListening = listening;
            ws = workspace();
            if (ws == null) {
                stable.reset();
                if ((!wasListening && listening) || feedId >= 0) return;
                if (returning.pending()) {
                    boolean feed = returning.feed();
                    int wait = returning.check(SystemClock.uptimeMillis(), true, false, MIDDLE);
                    if (wait > 0) { scheduleScan(wait); return; }
                    pendingEdge = 0;
                    lastWrap = feed ? "feed_timeout" : "missing_workspace";
                }
                // OriginOS may briefly remove the workspace while rebuilding
                // the launcher. Re-detect only, never carry a queued wrap across it.
                if (listening && !landing.pending() && missingScans++ < 2) {
                    edge = MIDDLE;
                    gesture.reset();
                    scheduleScan(110);
                    return;
                }
                leave();
                return;
            }
            missingScans = 0;
            Rect bounds = new Rect();
            ws.getBoundsInScreen(bounds);
            int w = bounds.width(), n = ws.getChildCount();
            boolean same = n == count && homeId == ws.getWindowId() && width == w;
            boolean strict = landing.pending() || returning.pending();
            int delta = pageOffset(ws, 0, bounds, strict);
            int found = FIRST;
            if (delta == NO_CENTER) {
                delta = pageOffset(ws, n - 1, bounds, strict);
                found = delta == NO_CENTER ? MIDDLE : LAST;
            }
            if (strict) found = stable.sample(found, delta, w, SystemClock.uptimeMillis());
            else stable.reset();
            int hold = gesture.holdDelay(edge, found, same, SystemClock.uptimeMillis());
            if (hold > 0) {
                scheduleScan(hold);
                return;
            }
            if (returning.pending()) {
                boolean feed = returning.feed();
                int wait = returning.check(SystemClock.uptimeMillis(), homeId == ws.getWindowId(), same, found);
                if (wait > 0) { scheduleScan(wait); return; }
                if (wait == EdgeReturn.CANCEL) {
                    lastWrap = !same ? "grid_changed" : feed ? "feed_not_first" : "rebound_cancelled";
                    pendingEdge = 0;
                    if (found == MIDDLE) scheduleScan(160);
                }
            }
            if (landing.pending()) {
                long now = SystemClock.uptimeMillis();
                int wait = landing.check(found, same, now);
                if (wait > 0) { scheduleScan(wait); return; }
                if (wait == Landing.CONFIRMED) {
                    completed++;
                    lastArrivalMs = now - sentAt;
                    lastWrap = "landed";
                } else {
                    lastWrap = "not_landed";
                    if (found == MIDDLE) scheduleScan(160);
                }
            }
            int from = pendingEdge;
            pendingEdge = 0;
            gesture.reset();
            edge = found;
            width = w;
            count = n;
            homeId = ws.getWindowId();
            state = "ready";
            if (from == MIDDLE) return;
            if (!same || from != found || SystemClock.uptimeMillis() < quietUntil) {
                lastWrap = "page_changed";
                return;
            }
            remaining = steps(from, n);
            moving = ws;
            ws = null;
            state = "moving";
            step();
        } catch (RuntimeException unavailable) {
            state = "unavailable";
            leave();
        } finally { if (ws != null) ws.recycle(); }
    }
    private final Runnable scan = this::scanHome;

    // Yield to the main loop between native scrolls. A window switch or a
    // stopped service cancels the rest. Never replay a refused command.
    private void step() {
        if (moving == null) return;
        boolean accepted = false;
        try {
            accepted = allowed() && service.isBadgeHomeWindow(moving)
                    && moving.performAction(remaining > 0 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                                                        : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        } catch (RuntimeException ignored) { }
        if (accepted) {
            int towards = remaining > 0 ? LAST : FIRST;
            remaining += remaining > 0 ? -1 : 1;
            if (remaining != 0) { main.post(scroll); return; }
            sentAt = SystemClock.uptimeMillis();
            stable.reset();
            landing.start(towards, sentAt);
        }
        state = accepted ? "sent" : "cancelled";
        lastWrap = accepted ? "sent" : "refused";
        moving.recycle();
        moving = null;
        quietUntil = accepted ? 0L : SystemClock.uptimeMillis() + 180;
        edge = MIDDLE;
        scheduleScan(accepted ? 90 : 190);
    }
    private final Runnable scroll = this::step;
}
