package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import static com.kaiserdev.geminitrigger.HomeLoopGesture.FIRST;
import static com.kaiserdev.geminitrigger.HomeLoopGesture.LAST;

/**
 * Zero-latency, hardware-accelerated pass-through seamless transition overlay for OriginOS infinite desktops.
 * Pre-warms an INVISIBLE WindowManager Surface while resting on FIRST/LAST so live finger-following
 * engages in 0 ms without SurfaceFlinger allocation delay, and hands off in 0 ms when the launcher lands.
 */
final class HomeLoopTransitionOverlay {
    private static final long CAPTURE_COOLDOWN_MS = 1150L;
    private static final long SNAPSHOT_TTL_MS = 45_000L;
    private static final long PREWARM_IDLE_RELEASE_MS = 2200L;
    private static final long SLIDE_DURATION_MS = 95L;
    private static final long CANCEL_DURATION_MS = 70L;
    private static final long WATCHDOG_MS = 450L;
    private static final long LIVE_DRAG_WATCHDOG_MS = 1800L;
    private static final String CACHE_FIRST = "homeloop_snap_first.jpg";
    private static final String CACHE_LAST = "homeloop_snap_last.jpg";
    private static final String CACHE_META = "homeloop_snap_meta.txt";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final PathInterpolator ONE_UI_CURVE = new PathInterpolator(0.15f, 1.0f, 0.25f, 1.0f);

    private static final class Snapshot {
        final Bitmap bitmap;
        final int screenW, screenH, cropTop, cropBottom, pageCount;
        final long capturedAt;
        final long wallMinute;
        boolean stale;

        Snapshot(Bitmap bitmap, int screenW, int screenH, int cropTop, int cropBottom, int pageCount, long capturedAt) {
            this.bitmap = bitmap;
            this.screenW = screenW;
            this.screenH = screenH;
            this.cropTop = cropTop;
            this.cropBottom = cropBottom;
            this.pageCount = pageCount;
            this.capturedAt = capturedAt;
            this.wallMinute = System.currentTimeMillis() / 60_000L;
        }

        boolean matchesGrid(int w, int h, int pages) {
            return !bitmap.isRecycled() && screenW == w && screenH == h && pageCount == pages;
        }

        boolean matches(int w, int h, int top, int bottom, int pages) {
            return matchesGrid(w, h, pages)
                    && Math.abs(cropTop - top) <= 16 && Math.abs(cropBottom - bottom) <= 16;
        }

        void recycle() {
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private final AccessibilityService service;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Snapshot firstSnap;
    private Snapshot lastSnap;
    private boolean capturing;
    private long lastCaptureAt;

    private SlideView hostView;
    private WindowManager.LayoutParams hostLp;
    private boolean hostAttached;
    private boolean showing;

    private ValueAnimator slideAnim;
    private boolean liveDragging;
    private volatile float targetDragPx;
    private int liveGeneration;
    private boolean slideDone;
    private boolean landed;
    private boolean hasDestinationSnap;
    private boolean closed;
    private Runnable onFinished;

    private final Runnable watchdog = this::hideImmediately;
    private final Runnable liveWatchdog = this::cancelLiveDrag;
    private final Runnable releasePrewarmIdle = () -> {
        if (!showing) detachHost();
    };
    private Runnable onCacheLoaded;

    HomeLoopTransitionOverlay(AccessibilityService service) {
        this.service = service;
        this.wm = service.getSystemService(WindowManager.class);
        restoreDiskCacheAsync();
    }

    void setOnCacheLoaded(Runnable cb) {
        this.onCacheLoaded = cb;
    }

    private void restoreDiskCacheAsync() {
        final java.io.File dir = service.getCacheDir();
        if (dir == null) return;
        WORKER.execute(() -> {
            try {
                java.io.File metaFile = new java.io.File(dir, CACHE_META);
                java.io.File fFile = new java.io.File(dir, CACHE_FIRST);
                java.io.File lFile = new java.io.File(dir, CACHE_LAST);
                if (!metaFile.isFile() || !fFile.isFile() || !lFile.isFile()) return;
                String metaTxt;
                try (java.io.FileInputStream fis = new java.io.FileInputStream(metaFile)) {
                    byte[] raw = new byte[(int) Math.min(256, metaFile.length())];
                    int n = fis.read(raw);
                    if (n <= 0) return;
                    metaTxt = new String(raw, 0, n, java.nio.charset.StandardCharsets.US_ASCII).trim();
                }
                String[] parts = metaTxt.split(",");
                if (parts.length != 5) return;
                int w = Integer.parseInt(parts[0]);
                int h = Integer.parseInt(parts[1]);
                int top = Integer.parseInt(parts[2]);
                int bot = Integer.parseInt(parts[3]);
                int pages = Integer.parseInt(parts[4]);
                if (w < 240 || h < 400 || bot <= top + 120 || pages < 2) return;

                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap fb = android.graphics.BitmapFactory.decodeFile(fFile.getAbsolutePath(), opts);
                Bitmap lb = android.graphics.BitmapFactory.decodeFile(lFile.getAbsolutePath(), opts);
                if (fb == null || lb == null) {
                    if (fb != null && !fb.isRecycled()) fb.recycle();
                    if (lb != null && !lb.isRecycled()) lb.recycle();
                    return;
                }
                main.post(() -> {
                    if (closed) {
                        if (!fb.isRecycled()) fb.recycle();
                        if (!lb.isRecycled()) lb.recycle();
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    boolean loadedAny = false;
                    if (firstSnap == null) {
                        firstSnap = new Snapshot(fb, w, h, top, bot, pages, now);
                        firstSnap.stale = true;
                        loadedAny = true;
                    } else if (!fb.isRecycled()) {
                        fb.recycle();
                    }
                    if (lastSnap == null) {
                        lastSnap = new Snapshot(lb, w, h, top, bot, pages, now);
                        lastSnap.stale = true;
                        loadedAny = true;
                    } else if (!lb.isRecycled()) {
                        lb.recycle();
                    }
                    if (loadedAny && onCacheLoaded != null) onCacheLoaded.run();
                });
            } catch (Throwable ignored) {}
        });
    }

    private void persistEdgeAsync(int edge, Bitmap copySrc, int w, int h, int top, int bot, int pages) {
        final java.io.File dir = service.getCacheDir();
        if (dir == null || copySrc == null || copySrc.isRecycled()) return;
        final Bitmap snapCopy;
        try {
            snapCopy = copySrc.copy(Bitmap.Config.RGB_565, false);
        } catch (Throwable t) {
            return;
        }
        if (snapCopy == null) return;
        WORKER.execute(() -> {
            try {
                java.io.File dst = new java.io.File(dir, edge == FIRST ? CACHE_FIRST : CACHE_LAST);
                java.io.File tmp = new java.io.File(dir, dst.getName() + ".tmp");
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                    snapCopy.compress(Bitmap.CompressFormat.JPEG, 88, fos);
                }
                tmp.renameTo(dst);
                java.io.File meta = new java.io.File(dir, CACHE_META);
                java.io.File metaTmp = new java.io.File(dir, CACHE_META + ".tmp");
                String line = w + "," + h + "," + top + "," + bot + "," + pages;
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(metaTmp)) {
                    fos.write(line.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                }
                metaTmp.renameTo(meta);
            } catch (Throwable ignored) {
            } finally {
                if (!snapCopy.isRecycled()) snapCopy.recycle();
            }
        });
    }

    boolean isActive() { return showing; }
    boolean isLiveDragging() { return liveDragging && showing; }

    boolean hasBothSnapshots(int screenW, int screenH, int pageCount) {
        return firstSnap != null && lastSnap != null
                && firstSnap.matchesGrid(screenW, screenH, pageCount)
                && lastSnap.matchesGrid(screenW, screenH, pageCount);
    }

    String cacheSummary() {
        return (firstSnap != null && !firstSnap.bitmap.isRecycled() ? "F" : "-")
                + (lastSnap != null && !lastSnap.bitmap.isRecycled() ? "L" : "-");
    }

    void markStale() {
        if (firstSnap != null) firstSnap.stale = true;
        if (lastSnap != null) lastSnap.stale = true;
    }

    void invalidateForGrid(int screenW, int screenH, int pageCount) {
        if (firstSnap != null && (firstSnap.screenW != screenW || firstSnap.screenH != screenH || firstSnap.pageCount != pageCount)) {
            firstSnap.recycle();
            firstSnap = null;
        }
        if (lastSnap != null && (lastSnap.screenW != screenW || lastSnap.screenH != screenH || lastSnap.pageCount != pageCount)) {
            lastSnap.recycle();
            lastSnap = null;
        }
        if (!showing) detachHost();
    }

    void clearCache() {
        cancelImmediate();
        detachHost();
        if (firstSnap != null) {
            firstSnap.recycle();
            firstSnap = null;
        }
        if (lastSnap != null) {
            lastSnap.recycle();
            lastSnap = null;
        }
    }

    void close() {
        closed = true;
        clearCache();
    }

    /**
     * On-demand pre-warm invoked on ACTION_OUTSIDE (finger down) and briefly kept hot after a wrap.
     * Auto-detaches after PREWARM_IDLE_RELEASE_MS so zero full-screen hardware surfaces sit idle
     * on the OriginOS desktop (preventing LTPO/SurfaceFlinger staleness after minutes idle).
     */
    void prewarmSurface(int screenW, int screenH, int pageCount) {
        if (closed || wm == null || showing) return;
        if (!hasBothSnapshots(screenW, screenH, pageCount)) {
            detachHost();
            return;
        }
        int top = firstSnap.cropTop;
        int sliceH = firstSnap.cropBottom - top;
        if (sliceH < 120) return;
        if (ensureHostAttached(screenW, top, sliceH)) {
            main.removeCallbacks(releasePrewarmIdle);
            main.postDelayed(releasePrewarmIdle, PREWARM_IDLE_RELEASE_MS);
        }
    }

    void releasePrewarm() {
        main.removeCallbacks(releasePrewarmIdle);
        if (!showing) detachHost();
    }

    private boolean ensureHostAttached(int screenW, int top, int sliceH) {
        if (wm == null || closed || screenW < 240 || sliceH < 120) return false;
        if (hostAttached && hostView != null && hostLp != null) {
            if (hostLp.width == screenW && hostLp.height == sliceH && hostLp.y == top) {
                return true;
            }
            hostLp.width = screenW;
            hostLp.height = sliceH;
            hostLp.y = top;
            try {
                wm.updateViewLayout(hostView, hostLp);
                return true;
            } catch (Throwable ignored) {
                detachHost();
            }
        }
        SlideView view = hostView != null ? hostView : new SlideView();
        view.setVisibility(View.INVISIBLE);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                screenW,
                sliceH,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = top;
        lp.setFitInsetsTypes(0);
        lp.setTitle("KaiAssistLoopTransition");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(view, lp);
            hostView = view;
            hostLp = lp;
            hostAttached = true;
            return true;
        } catch (Throwable ignored) {
            hostAttached = false;
            return false;
        }
    }

    private void detachHost() {
        if (!hostAttached || hostView == null || wm == null) {
            hostAttached = false;
            return;
        }
        SlideView v = hostView;
        v.clearBitmaps();
        hostAttached = false;
        hostLp = null;
        try {
            wm.removeViewImmediate(v);
        } catch (Throwable ignored) {
            try { wm.removeView(v); } catch (Throwable ignored2) {}
        }
    }

    /** Silently captures a workspace-cropped snapshot of FIRST or LAST page while resting. */
    void captureIfNeeded(int edge, int screenW, int screenH, int cropTop, int cropBottom,
                         int pageCount, BooleanSupplier stillValid) {
        if (closed || capturing || showing || wm == null) return;
        if (edge != FIRST && edge != LAST) return;
        if (screenW < 240 || cropBottom <= cropTop + 120) return;

        long now = SystemClock.uptimeMillis();
        if (now - lastCaptureAt < CAPTURE_COOLDOWN_MS) return;

        Snapshot cur = edge == FIRST ? firstSnap : lastSnap;
        long nowMinute = System.currentTimeMillis() / 60_000L;
        if (cur != null && !cur.stale && cur.wallMinute == nowMinute
                && cur.matches(screenW, screenH, cropTop, cropBottom, pageCount)
                && now - cur.capturedAt < SNAPSHOT_TTL_MS) {
            return;
        }

        capturing = true;
        lastCaptureAt = now;
        final int targetTop = Math.max(0, cropTop);
        final int targetBottom = Math.min(screenH, cropBottom);
        final int targetW = screenW;
        final int targetH = screenH;
        final int targetPages = pageCount;

        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, WORKER, new AccessibilityService.TakeScreenshotCallback() {
                @Override
                public void onSuccess(AccessibilityService.ScreenshotResult result) {
                    Bitmap cropped = null;
                    try (HardwareBuffer hb = result.getHardwareBuffer()) {
                        ColorSpace cs = result.getColorSpace();
                        Bitmap hwBmp = Bitmap.wrapHardwareBuffer(hb, cs);
                        if (hwBmp != null) {
                            Bitmap swFull = null;
                            try {
                                swFull = hwBmp.copy(Bitmap.Config.ARGB_8888, false);
                                if (swFull != null) {
                                    int bmpW = swFull.getWidth();
                                    int bmpH = swFull.getHeight();
                                    int top = Math.max(0, Math.min(targetTop, bmpH - 1));
                                    int bottom = Math.max(top + 1, Math.min(targetBottom, bmpH));
                                    int w = Math.min(targetW, bmpW);
                                    int h = bottom - top;
                                    if (w >= 240 && h >= 120) {
                                        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
                                        Canvas c = new Canvas(out);
                                        c.drawBitmap(swFull, new Rect(0, top, w, bottom), new Rect(0, 0, w, h), null);
                                        cropped = out;
                                    }
                                }
                            } finally {
                                if (swFull != null && !swFull.isRecycled()) swFull.recycle();
                                if (!hwBmp.isRecycled()) hwBmp.recycle();
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    final Bitmap ready = cropped;
                    main.post(() -> {
                        capturing = false;
                        if (ready == null) return;
                        if (closed || showing || (stillValid != null && !stillValid.getAsBoolean())) {
                            if (!ready.isRecycled()) ready.recycle();
                            return;
                        }
                        Snapshot next = new Snapshot(ready, targetW, targetH, targetTop, targetBottom,
                                targetPages, SystemClock.uptimeMillis());
                        if (edge == FIRST) {
                            if (firstSnap != null) firstSnap.recycle();
                            firstSnap = next;
                        } else {
                            if (lastSnap != null) lastSnap.recycle();
                            lastSnap = next;
                        }
                        persistEdgeAsync(edge, ready, targetW, targetH, targetTop, targetBottom, targetPages);
                    });
                }

                @Override
                public void onFailure(int errorCode) {
                    main.post(() -> capturing = false);
                }
            });
        } catch (Throwable ignored) {
            capturing = false;
        }
    }

    /**
     * 0 ms engagement: flips the pre-warmed INVISIBLE Surface to VISIBLE on the very first drag pixel
     * and locks both pages 1:1 to the user's finger at 120 Hz.
     */
    boolean beginLiveDrag(int fromEdge, int screenW, int screenH, int pageCount,
                          float initialVisualPx, Runnable finishedCallback) {
        if (closed || wm == null || (fromEdge != FIRST && fromEdge != LAST)) return false;
        if (!hasBothSnapshots(screenW, screenH, pageCount)) return false;

        Snapshot fromSnap = fromEdge == FIRST ? firstSnap : lastSnap;
        Snapshot toSnap = fromEdge == FIRST ? lastSnap : firstSnap;
        int top = toSnap.cropTop;
        int sliceH = toSnap.cropBottom - top;
        if (sliceH < 120) return false;

        cancelImmediate();
        if (!ensureHostAttached(screenW, top, sliceH)) return false;

        onFinished = finishedCallback;
        slideDone = false;
        landed = false;
        hasDestinationSnap = true;
        liveDragging = true;
        showing = true;

        main.removeCallbacks(releasePrewarmIdle);
        float startPx = Math.max(0f, Math.min(screenW, initialVisualPx));
        targetDragPx = startPx;
        SlideView view = hostView;
        view.bind(fromEdge, fromSnap.bitmap, toSnap.bitmap, screenW, sliceH, startPx);
        view.setAlpha(1f);
        view.setVisibility(View.VISIBLE);

        final int gen = ++liveGeneration;
        main.removeCallbacks(liveWatchdog);
        main.postDelayed(liveWatchdog, LIVE_DRAG_WATCHDOG_MS);

        Choreographer clock = Choreographer.getInstance();
        clock.postFrameCallback(new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                if (gen != liveGeneration || !liveDragging || !showing || hostView != view) return;
                float cur = view.dragPx;
                float tgt = targetDragPx;
                float diff = tgt - cur;
                float next = Math.abs(diff) <= 1.5f ? tgt : cur + diff * 0.92f;
                if (next != cur) {
                    view.setDragPx(next);
                }
                clock.postFrameCallback(this);
            }
        });
        return true;
    }

    void updateLiveDrag(float visualPx) {
        if (!liveDragging || !showing || hostView == null) return;
        targetDragPx = Math.max(0f, Math.min(hostView.width, visualPx));
    }

    void refreshLiveWatchdog() {
        if (!liveDragging) return;
        main.removeCallbacks(liveWatchdog);
        main.postDelayed(liveWatchdog, LIVE_DRAG_WATCHDOG_MS);
    }

    /** Ultra-snappy completion glide from exact finger position to full screen, then 0 ms handoff. */
    boolean commitLiveDrag(Runnable finishedCallback) {
        SlideView view = hostView;
        if (!liveDragging || !showing || view == null) return false;
        liveDragging = false;
        ++liveGeneration;
        main.removeCallbacks(liveWatchdog);
        if (finishedCallback != null) onFinished = finishedCallback;

        float startPx = Math.max(view.dragPx, targetDragPx);
        startPx = Math.max(0f, Math.min(view.width, startPx));
        float remFrac = (view.width - startPx) / Math.max(1f, view.width);
        long dur = Math.max(38L, Math.min(SLIDE_DURATION_MS, Math.round(remFrac * 100f)));

        ValueAnimator anim = ValueAnimator.ofFloat(startPx, view.width);
        anim.setDuration(dur);
        anim.setInterpolator(ONE_UI_CURVE);
        anim.addUpdateListener(a -> {
            if (showing && hostView == view) view.setDragPx((Float) a.getAnimatedValue());
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!showing || hostView != view) return;
                slideDone = true;
                if (landed || !hasDestinationSnap) hideImmediately();
            }
        });
        slideAnim = anim;
        main.postDelayed(watchdog, WATCHDOG_MS);
        anim.start();
        return true;
    }

    void cancelLiveDrag() {
        SlideView view = hostView;
        if (!liveDragging || !showing || view == null) return;
        liveDragging = false;
        ++liveGeneration;
        main.removeCallbacks(liveWatchdog);

        float startPx = view.dragPx;
        if (startPx <= 2f) {
            hideImmediately();
            return;
        }
        long dur = Math.max(45L, Math.min(CANCEL_DURATION_MS, Math.round((startPx / Math.max(1f, view.width)) * 160f)));
        ValueAnimator anim = ValueAnimator.ofFloat(startPx, 0f);
        anim.setDuration(dur);
        anim.setInterpolator(ONE_UI_CURVE);
        anim.addUpdateListener(a -> {
            if (showing && hostView == view) view.setDragPx((Float) a.getAnimatedValue());
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                hideImmediately();
            }
        });
        slideAnim = anim;
        main.postDelayed(watchdog, dur + 60L);
        anim.start();
    }

    boolean startWrap(int fromEdge, int screenW, int screenH, int cropTop, int cropBottom,
                      int pageCount, int initialPullPx, Runnable finishedCallback) {
        if (closed || wm == null || (fromEdge != FIRST && fromEdge != LAST)) return false;
        if (screenW < 240 || cropBottom <= cropTop + 120) return false;

        Snapshot fromSnap = fromEdge == FIRST ? firstSnap : lastSnap;
        Snapshot toSnap = fromEdge == FIRST ? lastSnap : firstSnap;
        Bitmap fromBmp = (fromSnap != null && fromSnap.matchesGrid(screenW, screenH, pageCount))
                ? fromSnap.bitmap : null;
        Bitmap toBmp = (toSnap != null && toSnap.matchesGrid(screenW, screenH, pageCount))
                ? toSnap.bitmap : null;
        if (fromBmp == null && toBmp == null) return false;

        cancelImmediate();
        int top = toSnap != null && toBmp != null ? toSnap.cropTop
                : fromSnap != null && fromBmp != null ? fromSnap.cropTop : cropTop;
        int bottom = toSnap != null && toBmp != null ? toSnap.cropBottom
                : fromSnap != null && fromBmp != null ? fromSnap.cropBottom : cropBottom;
        int sliceH = bottom - top;
        if (sliceH < 120) return false;
        if (!ensureHostAttached(screenW, top, sliceH)) return false;

        onFinished = finishedCallback;
        slideDone = false;
        landed = false;
        hasDestinationSnap = toBmp != null;
        liveDragging = false;
        showing = true;

        float startPx = Math.max(0f, Math.min(screenW * 0.35f, initialPullPx));
        SlideView view = hostView;
        view.bind(fromEdge, fromBmp, toBmp, screenW, sliceH, startPx);
        view.setAlpha(1f);
        view.setVisibility(View.VISIBLE);

        ValueAnimator anim = ValueAnimator.ofFloat(startPx, screenW);
        anim.setDuration(SLIDE_DURATION_MS);
        anim.setInterpolator(ONE_UI_CURVE);
        anim.addUpdateListener(a -> {
            if (showing && hostView == view) view.setDragPx((Float) a.getAnimatedValue());
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!showing || hostView != view) return;
                slideDone = true;
                if (landed || !hasDestinationSnap) hideImmediately();
            }
        });
        slideAnim = anim;
        main.postDelayed(watchdog, WATCHDOG_MS);
        anim.start();
        return true;
    }

    /** 0 ms handoff: hides the pre-warmed surface the exact instant slide & landing both finish. */
    void notifyLanded() {
        landed = true;
        if (showing && slideDone && !liveDragging) {
            hideImmediately();
        }
    }

    void cancelImmediate() {
        main.removeCallbacks(watchdog);
        main.removeCallbacks(liveWatchdog);
        liveDragging = false;
        ++liveGeneration;
        if (slideAnim != null) {
            slideAnim.cancel();
            slideAnim = null;
        }
        if (showing) hideImmediately();
    }

    private void hideImmediately() {
        main.removeCallbacks(watchdog);
        main.removeCallbacks(liveWatchdog);
        liveDragging = false;
        ++liveGeneration;
        if (slideAnim != null) {
            slideAnim.cancel();
            slideAnim = null;
        }
        if (!showing) return;
        showing = false;
        slideDone = false;
        landed = false;
        if (hostView != null) {
            hostView.setVisibility(View.INVISIBLE);
            hostView.clearBitmaps();
            // Keep surface warm briefly for rapid chained wraps, then detach cleanly when idle.
            main.removeCallbacks(releasePrewarmIdle);
            main.postDelayed(releasePrewarmIdle, PREWARM_IDLE_RELEASE_MS);
        }
        Runnable cb = onFinished;
        onFinished = null;
        if (cb != null) cb.run();
    }

    private final class SlideView extends View {
        int fromEdge;
        Bitmap fromBmp;
        Bitmap toBmp;
        int width;
        int height;
        float dragPx;
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect dst = new Rect();

        SlideView() {
            super(service);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        void bind(int fromEdge, Bitmap fromBmp, Bitmap toBmp, int width, int height, float initialDragPx) {
            this.fromEdge = fromEdge;
            this.fromBmp = fromBmp;
            this.toBmp = toBmp;
            this.width = width;
            this.height = height;
            this.dragPx = initialDragPx;
            invalidate();
        }

        void clearBitmaps() {
            this.fromBmp = null;
            this.toBmp = null;
        }

        void setDragPx(float px) {
            dragPx = Math.max(0f, Math.min(width, px));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!showing) return;
            float p = dragPx / Math.max(1f, width);
            float fromX = fromEdge == LAST ? -dragPx : dragPx;
            float toX = fromEdge == LAST ? (width - dragPx) : (-width + dragPx);

            if (fromBmp != null && !fromBmp.isRecycled()) {
                bmpPaint.setAlpha(toBmp == null ? Math.round(255f * (1f - p * 0.85f)) : 255);
                dst.set(Math.round(fromX), 0, Math.round(fromX) + width, height);
                canvas.drawBitmap(fromBmp, null, dst, bmpPaint);
            }
            if (toBmp != null && !toBmp.isRecycled()) {
                int alpha = fromBmp == null ? Math.min(255, Math.round(255f * Math.min(1f, p * 4f))) : 255;
                bmpPaint.setAlpha(alpha);
                dst.set(Math.round(toX), 0, Math.round(toX) + width, height);
                canvas.drawBitmap(toBmp, null, dst, bmpPaint);
            }
        }
    }
}
