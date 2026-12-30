package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.kaiserdev.geminitrigger.HomeLoopGesture.*;

/**
 * Low-latency OriginOS desktop loop with 120Hz seamless live finger-following wrap.
 * Uses a 1x1 zero-touch ACTION_OUTSIDE probe + Accessibility bounds tracking only during active drags:
 * no touch interception, no gesture injection, and zero idle polling.
 */
final class HomeLoopController {
    static final String ENABLED = "home_loop_enabled";
    static final String KEEP_FEED = "home_loop_keep_feed";
    static final String SMOOTH = "home_loop_smooth_wrap";

    private static final String HOME = "com.bbk.launcher2", BOARD = "com.vivo.hiboard";
    private static final String WORKSPACE = HOME + ":id/workspace";
    // Anchor strictly to Hotseat (always visible, never hides during scroll unlike search indicator).
    private static final String[] DOCK_BOUNDARY_IDS = { HOME + ":id/hotseat" };
    private static final ExecutorService TRACK_WORKER = Executors.newSingleThreadExecutor();

    private final GeminiPowerService service;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HomeLoopGesture gesture = new HomeLoopGesture();
    private final Landing landing = new Landing();
    private final EdgeReturn returning = new EdgeReturn();
    private final StableEdge stable = new StableEdge();
    private final HomeLoopTransitionOverlay overlay;

    private final boolean keepFeed;
    private final boolean smoothWrap;

    private TouchProbeView touchProbe;
    private boolean probeAttached;

    private int missingScans;
    private boolean listening, closed;
    private int edge, count, width, screenW, screenH, wsLeft, cropTop, cropBottom, homeId = -1;
    private long lastRestX = -1L;
    private long nearEdgeAt;

    private int feedId = -1, pendingEdge, remaining, stepRetries, completed;
    private int wrapTarget;
    private long sentAt, lastArrivalMs;
    private boolean feedStarted, feedPull;
    private long feedUntil, quietUntil;
    private AccessibilityNodeInfo moving;

    private volatile int trackToken;
    private boolean trackRunning;
    private boolean liveDragActive;

    private String state = "idle", lastFeed = "none", lastWrap = "none";
    private int lastX, lastDx;

    HomeLoopController(GeminiPowerService service, boolean keepFeed, boolean smoothWrap) {
        this.service = service;
        this.wm = service.getSystemService(WindowManager.class);
        this.keepFeed = keepFeed;
        this.smoothWrap = smoothWrap;
        this.overlay = smoothWrap ? new HomeLoopTransitionOverlay(service) : null;
        if (this.overlay != null) {
            this.overlay.setOnCacheLoaded(this::syncTouchProbe);
        }
    }

    boolean keepsFeed() { return keepFeed; }
    boolean isSmoothWrap() { return smoothWrap; }
    boolean watching() { return listening && !closed; }
    boolean isTransitionActive() {
        return moving != null || pendingEdge != 0 || landing.pending()
                || liveDragActive || (overlay != null && overlay.isActive());
    }

    String status() {
        String snap = overlay == null ? "off" : overlay.cacheSummary();
        return state + " listening=" + listening + " edge=" + edge + " pages=" + count
                + " restX=" + lastRestX + " x=" + lastX + " dx=" + lastDx
                + " wraps=" + completed + " keepFeed=" + keepFeed + " smooth=" + smoothWrap
                + " snap=" + snap + " probe=" + probeAttached + " feed=" + lastFeed
                + " arrivalMs=" + lastArrivalMs + " result=" + lastWrap;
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

    void pauseKeepingCache() {
        leave(false);
    }

    void close() {
        closed = true;
        leave(true);
        detachTouchProbe();
        if (overlay != null) overlay.close();
    }

    private void stopTracker(boolean cancelLiveOverlay) {
        ++trackToken;
        trackRunning = false;
        if (cancelLiveOverlay && liveDragActive) {
            liveDragActive = false;
            if (overlay != null) overlay.cancelImmediate();
            service.onHomeLoopWrapState(false);
        }
    }

    private void syncTouchProbe() {
        boolean want = allowed() && listening && smoothWrap && overlay != null
                && (edge == FIRST || edge == LAST) && !(edge == FIRST && keepFeed)
                && overlay.hasBothSnapshots(screenW, screenH, count);
        if (want) {
            attachTouchProbe();
        } else {
            detachTouchProbe();
            if (overlay != null) overlay.releasePrewarm();
        }
    }

    private void attachTouchProbe() {
        if (probeAttached || wm == null) return;
        if (touchProbe == null) touchProbe = new TouchProbeView(service);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        lp.setTitle("KaiLoopTouchProbe");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(touchProbe, lp);
            probeAttached = true;
        } catch (Throwable ignored) {
            probeAttached = false;
        }
    }

    private void detachTouchProbe() {
        if (!probeAttached || wm == null || touchProbe == null) {
            probeAttached = false;
            return;
        }
        try {
            wm.removeViewImmediate(touchProbe);
        } catch (Throwable ignored) {
            try { wm.removeView(touchProbe); } catch (Throwable ignored2) {}
        }
        probeAttached = false;
    }

    private final class TouchProbeView extends View {
        TouchProbeView(Context ctx) {
            super(ctx);
            setWillNotDraw(true);
            setAlpha(0f);
            setClickable(false);
            setFocusable(false);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                onEdgeTouchDown();
            }
            return false;
        }
    }

    private void onEdgeTouchDown() {
        if (closed || !allowed() || !listening || !smoothWrap || overlay == null) return;
        if (moving != null || pendingEdge != 0 || feedId >= 0) return;
        if (landing.pending()) {
            // Allow instant back-to-back swipe once launcher has had >= 40ms to settle.
            if (SystemClock.uptimeMillis() - sentAt < 40L) return;
            int target = landing.target();
            if (target == FIRST && keepFeed) return;
            finishLanding(target, SystemClock.uptimeMillis(), true);
        }
        if (edge != FIRST && edge != LAST) return;
        if (edge == FIRST && keepFeed) return;
        if (SystemClock.uptimeMillis() < quietUntil) return;
        if (!overlay.hasBothSnapshots(screenW, screenH, count)) return;
        if (overlay.isActive() && !overlay.isLiveDragging()) overlay.cancelImmediate();
        // Pre-warm SlideView on finger-down (~30ms ahead of touchSlop) so Surface is fresh & 0ms hot.
        overlay.prewarmSurface(screenW, screenH, count);
        main.removeCallbacks(captureSnap);
        startLiveDragTracker(edge);
    }

    private void leave(boolean clearSnapshots) {
        boolean wasActive = isTransitionActive();
        if (moving != null || pendingEdge != 0 || landing.pending()) lastWrap = "interrupted";
        main.removeCallbacksAndMessages(null);
        stopTracker(false);
        liveDragActive = false;
        detachTouchProbe();
        if (overlay != null) {
            if (clearSnapshots) overlay.clearCache();
            else {
                overlay.cancelImmediate();
                overlay.releasePrewarm();
                overlay.markStale();
            }
        }
        landing.reset();
        returning.reset();
        stable.reset();
        missingScans = 0;
        if (moving != null) moving.recycle();
        moving = null;
        gesture.reset();
        remaining = pendingEdge = stepRetries = wrapTarget = edge = count = 0;
        homeId = feedId = -1;
        lastRestX = -1L;
        feedUntil = quietUntil = nearEdgeAt = 0;
        feedStarted = feedPull = false;
        state = "away";
        listen(false);
        if (wasActive) service.onHomeLoopWrapState(false);
    }

    void refresh() {
        if (!allowed()) { leave(false); return; }
        if (moving != null || feedId >= 0 || pendingEdge != 0 || landing.pending()) return;
        scheduleScan(45);
    }

    private void scheduleScan(int delay) {
        main.removeCallbacks(scan);
        main.postDelayed(scan, delay);
    }

    private void scheduleSnapshotCapture(int delay) {
        main.removeCallbacks(captureSnap);
        if (!smoothWrap || overlay == null) return;
        if (edge != FIRST && edge != LAST) return;
        main.postDelayed(captureSnap, delay);
    }

    private void captureEdgeSnapshot() {
        if (!allowed() || overlay == null || !smoothWrap) return;
        if (moving != null || pendingEdge != 0 || landing.pending() || feedId >= 0 || liveDragActive) return;
        if (edge != FIRST && edge != LAST) return;
        if (gesture.isArmed(SystemClock.uptimeMillis()) || trackRunning) return;
        final int captureEdge = edge;
        final int captureHomeId = homeId;
        final int capturePages = count;
        overlay.captureIfNeeded(captureEdge, screenW, screenH, cropTop, cropBottom, capturePages,
                () -> {
                    boolean ok = allowed() && listening && homeId == captureHomeId && count == capturePages
                            && edge == captureEdge && moving == null && feedId < 0
                            && !landing.pending() && !liveDragActive && !gesture.isArmed(SystemClock.uptimeMillis());
                    if (ok) main.post(this::syncTouchProbe);
                    return ok;
                });
    }
    private final Runnable captureSnap = this::captureEdgeSnapshot;

    private void startFeed(int id, long now) {
        if (id < 0 || keepFeed || !listening || feedId >= 0
                || now < quietUntil || pendingEdge != 0 || moving != null) return;
        if (edge != FIRST && !(edge == MIDDLE && now - nearEdgeAt <= 900L)) return;
        main.removeCallbacks(scan);
        main.removeCallbacks(captureSnap);
        stopTracker(true);
        gesture.reset();
        edge = FIRST;
        feedId = id;
        feedUntil = now + 1350;
        feedStarted = feedPull = false;
        state = "feed";
        lastFeed = "entered";
        main.postDelayed(expireFeed, 1370);
    }

    void event(AccessibilityEvent e, String pkg, int type) {
        if (closed) return;
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            int changes = e.getWindowChanges();
            if ((changes & (AccessibilityEvent.WINDOWS_CHANGE_ACTIVE
                    | AccessibilityEvent.WINDOWS_CHANGE_FOCUSED
                    | AccessibilityEvent.WINDOWS_CHANGE_ADDED
                    | AccessibilityEvent.WINDOWS_CHANGE_REMOVED)) != 0 && feedId < 0 && moving == null
                    && !landing.pending() && !liveDragActive && allowed()) {
                if (returning.pending() && e.getWindowId() == homeId) scheduleScan(10);
                else if (pendingEdge == 0) scheduleScan(listening ? 65 : 40);
            }
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            String cls = String.valueOf(e.getClassName());
            if (GeminiPowerService.isToastWindowClass(cls)) return;
            if (HOME.equals(pkg) && !GeminiPowerService.isRecentsOrOverviewClass(cls)) {
                if (!allowed()) { leave(false); return; }
                listen(true);
                if (feedId >= 0) {
                    boolean wrap = feedPull && now < feedUntil;
                    clearFeed();
                    if (wrap) {
                        returning.start(FIRST, true, now + 450);
                        requestAfterFeed(FIRST, 20);
                    }
                }
                if (moving == null && pendingEdge == 0 && !landing.pending() && !liveDragActive) scheduleScan(45);
            } else if (BOARD.equals(pkg) && !keepFeed && listening
                    && (edge == FIRST || (edge == MIDDLE && now - nearEdgeAt <= 900L))) {
                startFeed(e.getWindowId(), now);
            } else if (!pkg.isEmpty() && !(BOARD.equals(pkg) && feedId >= 0)
                    && !(service.getPackageName().equals(pkg) && !cls.endsWith("Activity"))) {
                boolean checkReturn = listening;
                leave(false);
                if (checkReturn) scheduleScan(200);
            }
            return;
        }
        if (type != AccessibilityEvent.TYPE_VIEW_SCROLLED || moving != null || pendingEdge != 0 || now < quietUntil) return;
        if (!watching()) {
            if (HOME.equals(pkg) && allowed()) {
                listen(true);
                scheduleScan(0);
            }
            return;
        }

        int x = e.getScrollX();
        if (BOARD.equals(pkg) && feedId < 0 && !keepFeed
                && (edge == FIRST || (edge == MIDDLE && now - nearEdgeAt <= 900L))) {
            startFeed(e.getWindowId(), now);
        }
        if (BOARD.equals(pkg) && e.getWindowId() == feedId && feedId >= 0 && now < feedUntil
                && "android.widget.FrameLayout".contentEquals(String.valueOf(e.getClassName()))) {
            lastX = x;
            lastDx = e.getScrollDeltaX();
            feedStarted |= enteringFeed(width, x, lastDx, e.getScrollDeltaY());
            feedPull |= feedStarted && committedFeedSwipe(width, x, e.getScrollDeltaY());
            lastFeed = feedPull ? "pull" : "motion";
            if (feedPull && x <= Math.max(width / 6, 160)) {
                main.removeCallbacks(closeFeed);
                main.post(closeFeed);
            } else {
                main.removeCallbacks(closeFeed);
            }
            return;
        }

        if (!HOME.equals(pkg) || feedId >= 0) return;
        if (e.getWindowId() != homeId) {
            scheduleScan(0);
            return;
        }

        AccessibilityNodeInfo source = e.getSource();
        if (source == null) return;
        boolean workspace = WORKSPACE.equals(source.getViewIdResourceName());
        source.recycle();
        if (!workspace) return;

        if (landing.pending()) {
            if (now - sentAt < 130L) return;
            int target = landing.target();
            if (target == FIRST && keepFeed) return;
            long out = outwardOffset(target, count, width, lastRestX, x);
            if (out >= armThreshold(width)) {
                finishLanding(target, now, true);
            } else {
                return;
            }
        }

        main.removeCallbacks(captureSnap);
        lastX = x;
        lastDx = e.getScrollDeltaX();
        if (isNearEdgeScroll(count, width, lastRestX, x)) {
            nearEdgeAt = now;
        }
        if (!liveDragActive) {
            scheduleScan(scanDelay(count, width, lastRestX, x));
        }

        if (edge == MIDDLE) {
            int inferred = inferEdgeFromOverscroll(count, width, lastRestX, x, now - nearEdgeAt <= 750L);
            if (inferred != MIDDLE && !(inferred == FIRST && keepFeed)) {
                edge = inferred;
            } else {
                return;
            }
        }
        if (edge == FIRST && keepFeed) return;

        int peakBefore = gesture.currentPeak();
        long curOut = outwardOffset(edge, count, width, lastRestX, x);

        // If user dragged outward and we didn't catch ACTION_OUTSIDE (e.g. rapid chained swipe),
        // also engage live drag immediately from TYPE_VIEW_SCROLLED when both snapshots are ready.
        if (!liveDragActive && smoothWrap && overlay != null && curOut >= 12L
                && overlay.hasBothSnapshots(screenW, screenH, count) && !trackRunning) {
            overlay.prewarmSurface(screenW, screenH, count);
            startLiveDragTracker(edge);
        }

        if (gesture.pull(edge, count, width, lastRestX, x, now)) {
            int initialPull = Math.max(peakBefore, (int) Math.max(0L, curOut));
            if (liveDragActive && overlay != null && overlay.isLiveDragging()) {
                stopTracker(false);
                commitLiveDragAndWrap(edge);
            } else {
                stopTracker(true);
                triggerWrapImmediate(edge, initialPull);
            }
        } else if (gesture.isArmed(now)) {
            if (!trackRunning) startFallbackReboundWatch(edge, now);
        } else if (curOut < -16L && (trackRunning || liveDragActive)) {
            // User swiped inward toward an adjacent page -> cancel live drag immediately.
            stopTracker(true);
        }
    }

    /**
     * 165Hz (6ms) live finger-following tracker launched directly on ACTION_OUTSIDE when resting on
     * FIRST or LAST page with both snapshots cached. Shows the opposite page seamlessly attached to
     * the user's finger with zero visible boundary, then commits or springs back on release.
     */
    private void startLiveDragTracker(int watchedEdge) {
        if (trackRunning || !allowed() || overlay == null || !smoothWrap) return;
        if (watchedEdge != FIRST && watchedEdge != LAST) return;
        if (!overlay.hasBothSnapshots(screenW, screenH, count)) return;

        AccessibilityNodeInfo ws = workspace(false);
        if (ws == null) return;
        AccessibilityNodeInfo pageNode = null;
        Rect baseRect = new Rect();
        Rect wsRect = new Rect();
        try {
            ws.getBoundsInScreen(wsRect);
            int idx = watchedEdge == FIRST ? 0 : ws.getChildCount() - 1;
            if (idx >= 0 && idx < ws.getChildCount()) {
                pageNode = ws.getChild(idx);
                if (pageNode != null) pageNode.getBoundsInScreen(baseRect);
            }
        } finally {
            ws.recycle();
        }
        if (pageNode == null || baseRect.width() < width / 2) {
            if (pageNode != null) pageNode.recycle();
            return;
        }

        trackRunning = true;
        final int token = ++trackToken;
        final int w = width;
        // Anchor horizontal & vertical baseline strictly to the resting workspace frame,
        // NOT the potentially already-displaced mid-drag pageNode bounds.
        final int baseL = wsLeft, baseR = wsLeft + w;
        final int baseT = wsRect.height() > screenH / 2 ? wsRect.top : baseRect.top;
        final int baseB = wsRect.height() > screenH / 2 ? wsRect.bottom : baseRect.bottom;
        final int commitMin = liveDragCommitThreshold(w);
        final int restTol = Math.max(10, w / 72);
        final long began = SystemClock.uptimeMillis();
        final AccessibilityNodeInfo trackedPage = pageNode;

        TRACK_WORKER.execute(() -> {
            Rect r = new Rect();
            boolean liveStarted = false;
            int peakOut = 0;
            int prevOut = 0;
            int shrinkTicks = 0;
            long liveStartedAt = began;
            long peakAt = began;
            long lastWatchdogRefresh = began;
            try {
                while (token == trackToken) {
                    long t = SystemClock.uptimeMillis();
                    if (t - began > 2400L) break;
                    if (!trackedPage.refresh()) break;
                    trackedPage.getBoundsInScreen(r);
                    int out = outwardBoundsDisplacement(watchedEdge, r.left, r.right, r.top, r.bottom,
                            baseL, baseR, baseT, baseB, w, trackedPage.isVisibleToUser());

                    if (out == INVALID_BOUNDS || out < -10) {
                        if (liveStarted) {
                            main.post(() -> cancelLiveDragOnMain(token));
                        }
                        return;
                    }

                    if (!liveStarted) {
                        if (out < 2) {
                            if (t - began > 650L) return;
                            SystemClock.sleep(4L);
                            continue;
                        }
                        liveStarted = true;
                        liveStartedAt = t;
                        peakAt = t;
                        peakOut = out;
                        prevOut = out;
                        final float startPx = mapOverscrollToVisualPx(out, w);
                        main.post(() -> beginLiveDragOnMain(watchedEdge, startPx, token));
                        SystemClock.sleep(4L);
                        continue;
                    }

                    // Live drag active: feed snappy visual offset directly to 120Hz Choreographer.
                    float visualPx = mapOverscrollToVisualPx(out, w);
                    overlay.updateLiveDrag(visualPx);
                    if (t - lastWatchdogRefresh > 220L) {
                        lastWatchdogRefresh = t;
                        main.post(() -> { if (token == trackToken) overlay.refreshLiveWatchdog(); });
                    }

                    if (out > peakOut) {
                        peakOut = out;
                        peakAt = t;
                        shrinkTicks = 0;
                    } else if (out < prevOut) {
                        shrinkTicks++;
                    } else if (out > prevOut) {
                        shrinkTicks = 0;
                    }
                    prevOut = out;

                    // Instant commit on fast flicks or deep drags (>72%) without waiting for full spring rebound
                    // so the page never pauses mid-flight at 80-85% before finishing.
                    long climbMs = Math.max(12L, peakAt - liveStartedAt);
                    boolean fastFlick = peakOut >= commitMin && (long) peakOut * 1000L >= (long) w * 9L / 10L * climbMs;
                    boolean fastPeakCommit = fastFlick && (peakOut - out >= 2 || (t - peakAt >= 16L && out <= peakOut));
                    boolean deepCommit = peakOut >= commitMin && mapOverscrollToVisualPx(peakOut, w) >= w * 0.72f
                            && peakOut - out >= 2;
                    boolean fastDrop = (peakOut - out) >= Math.max(12, w / 80);
                    boolean committed = fastPeakCommit || deepCommit
                            || (peakOut >= commitMin
                                && isReboundingFromPeak(peakOut, out, w)
                                && (shrinkTicks >= 2 || (shrinkTicks >= 1 && fastDrop) || out <= restTol));
                    if (committed) {
                        main.post(() -> {
                            if (token != trackToken || closed) return;
                            trackRunning = false;
                            commitLiveDragAndWrap(watchedEdge);
                        });
                        return;
                    }

                    // Short peek cancelled: finger pulled slightly (< commitMin) and returned to rest.
                    if (peakOut < commitMin && out <= 6 && shrinkTicks >= 1) {
                        main.post(() -> cancelLiveDragOnMain(token));
                        return;
                    }

                    SystemClock.sleep(4L);
                }
                if (liveStarted) {
                    final boolean shouldCommit = peakOut >= commitMin;
                    main.post(() -> {
                        if (token != trackToken || closed) return;
                        trackRunning = false;
                        if (shouldCommit) commitLiveDragAndWrap(watchedEdge);
                        else cancelLiveDragOnMain(token);
                    });
                }
            } catch (RuntimeException ignored) {
                if (liveStarted) {
                    main.post(() -> cancelLiveDragOnMain(token));
                }
            } finally {
                try { trackedPage.recycle(); } catch (RuntimeException ignored) {}
                main.post(() -> {
                    if (token == trackToken) trackRunning = false;
                });
            }
        });
    }

    private void beginLiveDragOnMain(int watchedEdge, float startPx, int token) {
        if (token != trackToken || closed || !allowed() || overlay == null) return;
        if (edge != watchedEdge || moving != null || pendingEdge != 0 || feedId >= 0 || landing.pending()) return;
        main.removeCallbacks(scan);
        main.removeCallbacks(captureSnap);
        service.onHomeLoopWrapState(true);
        boolean ok = overlay.beginLiveDrag(watchedEdge, screenW, screenH, count, startPx,
                () -> {
                    liveDragActive = false;
                    service.onHomeLoopWrapState(false);
                });
        if (ok) {
            liveDragActive = true;
            state = "dragging";
        } else {
            service.onHomeLoopWrapState(false);
        }
    }

    private void cancelLiveDragOnMain(int token) {
        if (token != trackToken) return;
        trackRunning = false;
        if (!liveDragActive) return;
        liveDragActive = false;
        state = "ready";
        if (overlay != null && overlay.isLiveDragging()) {
            overlay.cancelLiveDrag();
        } else {
            service.onHomeLoopWrapState(false);
        }
        scheduleScan(60);
    }

    private void commitLiveDragAndWrap(int fromEdge) {
        if (closed || !allowed() || moving != null) {
            if (overlay != null) overlay.cancelImmediate();
            liveDragActive = false;
            service.onHomeLoopWrapState(false);
            return;
        }
        gesture.reset();
        liveDragActive = false;
        if (overlay != null && overlay.isLiveDragging()) {
            overlay.commitLiveDrag(() -> service.onHomeLoopWrapState(false));
        }
        triggerWrapImmediate(fromEdge, width / 4);
    }

    /**
     * Fallback 10ms rebound watch when only 0 or 1 snapshot is cached (before snap=FL is ready)
     * or when Smooth mode is disabled.
     */
    private void startFallbackReboundWatch(int watchedEdge, long armedAt) {
        if (trackRunning || !allowed() || (watchedEdge != FIRST && watchedEdge != LAST)) return;
        AccessibilityNodeInfo ws = workspace(false);
        if (ws == null) return;
        AccessibilityNodeInfo pageNode = null;
        try {
            int idx = watchedEdge == FIRST ? 0 : ws.getChildCount() - 1;
            if (idx >= 0 && idx < ws.getChildCount()) pageNode = ws.getChild(idx);
        } finally {
            ws.recycle();
        }
        if (pageNode == null) return;

        trackRunning = true;
        final int token = ++trackToken;
        final int w = width;
        final int leftRef = wsLeft;
        final AccessibilityNodeInfo trackedPage = pageNode;

        TRACK_WORKER.execute(() -> {
            Rect r = new Rect();
            int peakDeform = 0;
            int prevDeform = -1;
            int shrinkTicks = 0;
            try {
                while (token == trackToken) {
                    long t = SystemClock.uptimeMillis();
                    if (t - armedAt > 1350L) break;
                    if (!trackedPage.refresh()) break;
                    trackedPage.getBoundsInScreen(r);
                    int deform = pageDeformation(r.left, r.right, leftRef, w, trackedPage.isVisibleToUser());
                    if (deform > peakDeform) {
                        peakDeform = deform;
                        shrinkTicks = 0;
                    } else if (deform >= 0 && prevDeform >= 0 && deform < prevDeform) {
                        shrinkTicks++;
                    } else if (deform >= 0 && prevDeform >= 0 && deform > prevDeform) {
                        shrinkTicks = 0;
                    }
                    prevDeform = deform;
                    boolean rebounding = isReboundingFromPeak(peakDeform, deform, w)
                            && (shrinkTicks >= 2 || deform <= Math.max(10, w / 72));
                    if (rebounding) {
                        final int pullPx = Math.max(deform, peakDeform);
                        main.post(() -> {
                            if (token != trackToken || closed) return;
                            trackRunning = false;
                            long now = SystemClock.uptimeMillis();
                            if (edge == watchedEdge && moving == null && pendingEdge == 0
                                    && !landing.pending() && feedId < 0 && gesture.isArmed(now)) {
                                int peak = gesture.consumeArmed(now);
                                if (peak > 0) triggerWrapImmediate(watchedEdge, Math.max(peak, pullPx));
                            }
                        });
                        return;
                    }
                    SystemClock.sleep(10L);
                }
            } catch (RuntimeException ignored) {
            } finally {
                try { trackedPage.recycle(); } catch (RuntimeException ignored) {}
                main.post(() -> {
                    if (token == trackToken) trackRunning = false;
                });
            }
        });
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
            leave(false);
        }
    }

    private void dismissConfirmedFeed() {
        if (!allowed() || !feedPull || SystemClock.uptimeMillis() >= feedUntil) return;
        lastFeed = "checking";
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
                    startSmoothOverlayIfReady(FIRST, width / 5);
                    returning.start(FIRST, true, SystemClock.uptimeMillis() + 750);
                    requestAfterFeed(FIRST, 35);
                }
                return;
            }
        } finally { root.recycle(); }
    }
    private final Runnable closeFeed = this::closeOpenedFeed;

    private void requestAfterFeed(int from, int delay) {
        main.removeCallbacks(scan);
        main.removeCallbacks(captureSnap);
        stable.reset();
        pendingEdge = from;
        lastWrap = "requested";
        state = "pending";
        main.postDelayed(scan, delay);
    }

    private boolean startSmoothOverlayIfReady(int fromEdge, int initialPullPx) {
        if (!smoothWrap || overlay == null || screenW < 240 || cropBottom <= cropTop + 120) return false;
        service.onHomeLoopWrapState(true);
        boolean started = overlay.startWrap(fromEdge, screenW, screenH, cropTop, cropBottom,
                count, initialPullPx, () -> service.onHomeLoopWrapState(false));
        if (!started) {
            service.onHomeLoopWrapState(false);
        }
        return started;
    }

    private void triggerWrapImmediate(int fromEdge, int initialPullPx) {
        if (!allowed() || !supported(count) || moving != null) return;
        main.removeCallbacks(scan);
        main.removeCallbacks(captureSnap);
        stopTracker(false);
        stable.reset();
        returning.reset();
        pendingEdge = 0;

        AccessibilityNodeInfo ws = workspace(true);
        if (ws == null) {
            returning.start(fromEdge, false, SystemClock.uptimeMillis() + 360);
            requestAfterFeed(fromEdge, 20);
            return;
        }
        int n = ws.getChildCount();
        if (ws.getWindowId() != homeId || n != count || !supported(n)) {
            ws.recycle();
            lastWrap = "grid_changed";
            if (overlay != null) overlay.cancelImmediate();
            service.onHomeLoopWrapState(false);
            scheduleScan(25);
            return;
        }
        if (overlay == null || !overlay.isActive()) {
            startSmoothOverlayIfReady(fromEdge, initialPullPx);
        }
        beginScrollSteps(ws, fromEdge, n);
    }

    private void beginScrollSteps(AccessibilityNodeInfo ws, int fromEdge, int n) {
        remaining = steps(fromEdge, n);
        if (remaining == 0) {
            ws.recycle();
            if (overlay != null) overlay.cancelImmediate();
            service.onHomeLoopWrapState(false);
            return;
        }
        wrapTarget = -fromEdge;
        stepRetries = 0;
        moving = ws;
        state = "moving";
        lastWrap = "stepping";
        step();
    }

    private void updateScreenMetrics() {
        int sw = service.getResources().getDisplayMetrics().widthPixels;
        int sh = service.getResources().getDisplayMetrics().heightPixels;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            try {
                Rect b = wm.getCurrentWindowMetrics().getBounds();
                if (b != null && b.width() > 0 && b.height() > 0) {
                    sw = b.width();
                    sh = b.height();
                }
            } catch (Throwable ignored) {
            }
        }
        screenW = sw;
        screenH = sh;
    }

    private int statusBarHeightFallback() {
        int resId = service.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resId > 0) {
            int px = service.getResources().getDimensionPixelSize(resId);
            if (px > 0) return px;
        }
        return Math.round(service.getResources().getDisplayMetrics().density * 32f);
    }

    private int findDockTop(AccessibilityNodeInfo root) {
        if (root == null || screenH <= 0) return 0;
        int best = 0;
        Rect r = new Rect();
        for (String id : DOCK_BOUNDARY_IDS) {
            List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByViewId(id);
            if (found == null) continue;
            for (int i = 0; i < found.size(); i++) {
                AccessibilityNodeInfo node = found.get(i);
                if (node == null) continue;
                try {
                    if (node.isVisibleToUser()) {
                        node.getBoundsInScreen(r);
                        if (r.height() > 0 && r.top > screenH * 7 / 10 && r.top < screenH
                                && (best == 0 || r.top < best)) {
                            best = r.top;
                        }
                    }
                } finally {
                    node.recycle();
                }
            }
            if (best > 0) return best;
        }
        return best;
    }

    private AccessibilityNodeInfo workspace(boolean measureCrop) {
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
            }
            List<AccessibilityNodeInfo> result = root.findAccessibilityNodeInfosByViewId(WORKSPACE);
            if (result == null || result.isEmpty()) {
                if (listening) scheduleScan(45);
                return null;
            }
            AccessibilityNodeInfo node = result.get(0);
            for (int i = 1; i < result.size(); ++i) result.get(i).recycle();
            if (node.isVisibleToUser() && node.getWindowId() == root.getWindowId()
                    && supported(node.getChildCount()) && HOME.contentEquals(String.valueOf(node.getPackageName()))) {
                if (measureCrop) {
                    updateScreenMetrics();
                    Rect wsRect = new Rect();
                    node.getBoundsInScreen(wsRect);
                    int pageTop = wsRect.top;
                    int pageBottom = wsRect.bottom;
                    AccessibilityNodeInfo samplePage = node.getChild(0);
                    if (samplePage != null) {
                        try {
                            Rect pr = new Rect();
                            samplePage.getBoundsInScreen(pr);
                            if (pr.height() > screenH / 3) {
                                pageTop = pr.top;
                                pageBottom = pr.bottom;
                            }
                        } finally {
                            samplePage.recycle();
                        }
                    }
                    int dockTop = findDockTop(root);
                    int[] v = cropVertical(screenH, pageTop, pageBottom, dockTop, statusBarHeightFallback());
                    cropTop = v[0];
                    cropBottom = v[1];
                }
                return node;
            }
            node.recycle();
            return null;
        } finally { root.recycle(); }
    }

    private static int pageOffset(AccessibilityNodeInfo ws, int index, Rect area, boolean verify) {
        AccessibilityNodeInfo page = ws.getChild(index);
        if (page == null) return NO_CENTER;
        try {
            if (verify && !page.refresh()) return NO_CENTER;
            Rect r = new Rect();
            page.getBoundsInScreen(r);
            return centerOffset(r.left, r.right, r.height(), area.left, area.width(),
                    area.height(), page.isVisibleToUser());
        } finally { page.recycle(); }
    }

    private void finishLanding(int landedEdge, long now, boolean immediateNextSwipe) {
        landing.reset();
        completed++;
        lastArrivalMs = now - sentAt;
        lastWrap = "landed";
        edge = landedEdge;
        quietUntil = 0L;
        state = "ready";
        if (overlay != null) {
            if (immediateNextSwipe) overlay.cancelImmediate();
            else overlay.notifyLanded();
        }
        if (overlay == null || !overlay.isActive()) {
            service.onHomeLoopWrapState(false);
        }
        syncTouchProbe();
        if (!immediateNextSwipe) {
            scheduleSnapshotCapture(220);
        }
    }

    private void scanHome() {
        if (moving != null || feedId >= 0 || liveDragActive) return;
        if (!allowed()) { leave(false); return; }
        AccessibilityNodeInfo ws = null;
        try {
            boolean wasListening = listening;
            ws = workspace(true);
            if (ws == null) {
                stable.reset();
                if ((!wasListening && listening) || feedId >= 0) return;
                if (returning.pending()) {
                    boolean feed = returning.feed();
                    int wait = returning.check(SystemClock.uptimeMillis(), true, false, MIDDLE);
                    if (wait > 0) { scheduleScan(wait); return; }
                    pendingEdge = 0;
                    lastWrap = feed ? "feed_timeout" : "missing_workspace";
                    if (overlay != null) overlay.cancelImmediate();
                    service.onHomeLoopWrapState(false);
                }
                if (listening && !landing.pending() && missingScans++ < 2) {
                    edge = MIDDLE;
                    gesture.reset();
                    stopTracker(false);
                    syncTouchProbe();
                    scheduleScan(85);
                    return;
                }
                leave(false);
                return;
            }
            missingScans = 0;
            Rect bounds = new Rect();
            ws.getBoundsInScreen(bounds);
            int w = bounds.width(), n = ws.getChildCount();
            wsLeft = bounds.left;
            boolean sameGridDims = n == count && width == w;
            boolean same = sameGridDims && homeId == ws.getWindowId();
            if (returning.pending() && returning.feed() && sameGridDims) {
                homeId = ws.getWindowId();
                same = true;
            }
            if (!same) {
                lastRestX = -1L;
                if (overlay != null) overlay.invalidateForGrid(screenW, screenH, n);
            }
            boolean strict = landing.pending() || returning.pending();
            int delta = pageOffset(ws, 0, bounds, strict);
            int found = FIRST;
            if (delta == NO_CENTER) {
                delta = pageOffset(ws, n - 1, bounds, strict);
                found = delta == NO_CENTER ? MIDDLE : LAST;
            }
            boolean exactCenter = delta != NO_CENTER && Math.abs(delta) <= Math.max(4, w / 160);
            long now = SystemClock.uptimeMillis();
            if (strict) found = stable.sample(found, delta, w, now);
            else stable.reset();

            int hold = gesture.holdDelay(edge, found, same, now);
            if (hold > 0) {
                scheduleScan(hold);
                return;
            }

            if (returning.pending()) {
                boolean feed = returning.feed();
                int wait = returning.check(now, homeId == ws.getWindowId(), same, found);
                if (wait > 0) { scheduleScan(wait); return; }
                if (wait == EdgeReturn.CANCEL) {
                    lastWrap = !same ? "grid_changed" : feed ? "feed_not_first" : "rebound_cancelled";
                    pendingEdge = 0;
                    if (overlay != null) overlay.cancelImmediate();
                    service.onHomeLoopWrapState(false);
                    if (found == MIDDLE) scheduleScan(90);
                }
            }

            if (landing.pending()) {
                int wait = landing.check(found, same, exactCenter, now);
                if (wait > 0) { scheduleScan(wait); return; }
                if (wait == Landing.CONFIRMED) {
                    width = w;
                    count = n;
                    homeId = ws.getWindowId();
                    finishLanding(found, now, false);
                    return;
                } else {
                    lastWrap = "not_landed";
                    if (overlay != null) overlay.cancelImmediate();
                    service.onHomeLoopWrapState(false);
                    if (found == MIDDLE) scheduleScan(90);
                }
            }

            int from = pendingEdge;
            pendingEdge = 0;
            gesture.reset();
            stopTracker(false);
            edge = found;
            width = w;
            count = n;
            homeId = ws.getWindowId();
            if (found == LAST && same && lastX > 0) {
                long minValid = (long) (n - 1) * (w - 4);
                long maxValid = (long) (n - 1) * w + 4L;
                if (lastX >= minValid && lastX <= maxValid) {
                    lastRestX = lastX;
                }
            }
            if (found == FIRST || found == LAST) {
                nearEdgeAt = now;
            }
            state = "ready";
            syncTouchProbe();

            if (from == MIDDLE) {
                if (found == FIRST || found == LAST) scheduleSnapshotCapture(140);
                return;
            }
            if (!same || from != found || now < quietUntil) {
                lastWrap = "page_changed";
                if (overlay != null) overlay.cancelImmediate();
                service.onHomeLoopWrapState(false);
                return;
            }
            if (overlay == null || !overlay.isActive()) {
                startSmoothOverlayIfReady(from, 0);
            }
            AccessibilityNodeInfo toMove = ws;
            ws = null;
            beginScrollSteps(toMove, from, n);
        } catch (RuntimeException unavailable) {
            state = "unavailable";
            leave(false);
        } finally { if (ws != null) ws.recycle(); }
    }
    private final Runnable scan = this::scanHome;

    private void step() {
        if (moving == null) return;
        int action = remaining > 0 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                                   : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        boolean acceptedAny = false;
        try {
            if (allowed() && service.isBadgeHomeWindow(moving)) {
                // Burst all remaining steps synchronously so PagedView jumps straight to the target page.
                while (remaining != 0) {
                    if (!moving.performAction(action)) break;
                    acceptedAny = true;
                    stepRetries = 0;
                    remaining += remaining > 0 ? -1 : 1;
                }
            }
        } catch (RuntimeException ignored) { }

        if (remaining == 0) {
            sentAt = SystemClock.uptimeMillis();
            stable.reset();
            landing.start(wrapTarget, sentAt);
            moving.recycle();
            moving = null;
            state = "landing";
            lastWrap = "sent";
            edge = MIDDLE;
            scheduleScan(16);
            return;
        }

        if (allowed() && stepRetries < 14) {
            stepRetries++;
            try {
                if (!acceptedAny && !moving.refresh()) {
                    AccessibilityNodeInfo fresh = workspace(false);
                    if (fresh != null && fresh.getWindowId() == homeId && fresh.getChildCount() == count) {
                        moving.recycle();
                        moving = fresh;
                    } else if (fresh != null) {
                        fresh.recycle();
                    }
                }
            } catch (RuntimeException ignored) { }
            main.postDelayed(scroll, 14);
            return;
        }

        state = "cancelled";
        lastWrap = "refused";
        moving.recycle();
        moving = null;
        if (overlay != null) overlay.cancelImmediate();
        service.onHomeLoopWrapState(false);
        quietUntil = SystemClock.uptimeMillis() + 120;
        edge = MIDDLE;
        syncTouchProbe();
        scheduleScan(120);
    }
    private final Runnable scroll = this::step;
}
