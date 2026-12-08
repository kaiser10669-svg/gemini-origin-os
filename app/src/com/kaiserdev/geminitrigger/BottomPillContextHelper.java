package com.kaiserdev.geminitrigger;

import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * Stateful, pure-JVM helper for deciding when the Bottom Pill overlay should
 * pause for IME or portrait immersive fullscreen without causing false-hides
 * or flicker on Android 14-17 ROMs that use edge-to-edge drawing or omit
 * TYPE_SYSTEM StatusBar windows during transient animations.
 */
public final class BottomPillContextHelper {

    private static final int MAX_OBSERVED_PKGS = 32;

    /** Continuous absence of full-width StatusBar required before triggering portrait hide_fs. */
    public static final long FULLSCREEN_CONFIRM_MS = 320L;

    /** Minimum vertical height of a real expanded keyboard window in dp. */
    private static final float MIN_IME_HEIGHT_DP = 72f;

    /** Margin above the bottom edge treated as a docked keyboard (dp). */
    private static final float DOCKED_IME_BOTTOM_MARGIN_DP = 96f;

    /** Clearance above the pill touch zone when evaluating floating keyboards (dp). */
    private static final float FLOATING_IME_CLEARANCE_DP = 24f;

    private final LinkedHashSet<String> pkgsWithFullWidthStatusBar = new LinkedHashSet<String>();
    private String pendingFsPkg = "";
    private long pendingFsSinceMs = 0L;
    private boolean confirmedPortraitFullscreen = false;

    public synchronized void reset() {
        pkgsWithFullWidthStatusBar.clear();
        clearPendingFullscreenLocked();
    }

    public synchronized void clearPendingFullscreen() {
        clearPendingFullscreenLocked();
    }

    private void clearPendingFullscreenLocked() {
        pendingFsPkg = "";
        pendingFsSinceMs = 0L;
        confirmedPortraitFullscreen = false;
    }

    /**
     * Only counts real full-width top StatusBar windows, ignoring top floating islands,
     * capsules, cutout pills, or narrow heads-up banners.
     */
    public static boolean isFullWidthStatusBarRect(int left, int top, int width, int height, int displayWidth) {
        if (left > 8 || top > 8 || height < 20 || height > 260) {
            return false;
        }
        int minWidth = displayWidth > 0 ? Math.round(displayWidth * 0.80f) : 540;
        return width >= minWidth;
    }

    /**
     * Ignores invisible 0-height, offscreen, or pre-warm TYPE_INPUT_METHOD windows that some
     * keyboards keep attached even when the keyboard is collapsed.
     */
    public static boolean isVisibleImeWindowRect(int left, int top, int right, int bottom,
                                                 int displayWidth, int displayHeight, float density) {
        float d = density > 0f ? density : 3f;
        int w = right - left;
        int h = bottom - top;
        if (w <= 0 || h <= 0) {
            return false;
        }
        if (right <= 0 || bottom <= 0) {
            return false;
        }
        if (displayWidth > 0 && left >= displayWidth) {
            return false;
        }
        int minHeightPx = Math.round(MIN_IME_HEIGHT_DP * d);
        if (h < minHeightPx) {
            return false;
        }
        int minWidthPx = displayWidth > 0 ? (displayWidth / 3) : Math.round(140f * d);
        if (w < minWidthPx) {
            return false;
        }
        if (displayHeight > 0 && top >= displayHeight - Math.round(24f * d)) {
            return false;
        }
        return true;
    }

    /**
     * Evaluates whether a visible TYPE_INPUT_METHOD window actually interferes with the bottom pill:
     *  - Standard docked keyboards (bottom near display bottom) always hide the pill.
     *  - Floating keyboards dragged into the upper part of the screen keep the pill usable,
     *    while floating keyboards positioned down near or over the pill hide it cleanly.
     */
    public static boolean isImeOverlappingBottomZone(
            int left, int top, int right, int bottom,
            int displayWidth, int displayHeight, float density,
            int pillOffsetYDp, int pillHeightDp
    ) {
        if (!isVisibleImeWindowRect(left, top, right, bottom, displayWidth, displayHeight, density)) {
            return false;
        }
        if (displayHeight <= 0) {
            return true;
        }
        float d = density > 0f ? density : 3f;
        int dockedThresholdY = displayHeight - Math.round(DOCKED_IME_BOTTOM_MARGIN_DP * d);
        if (bottom >= dockedThresholdY) {
            return true;
        }
        int safeOffsetY = Math.max(0, pillOffsetYDp);
        int safeHeight = Math.max(14, pillHeightDp);
        int pillTopY = displayHeight - Math.round((safeOffsetY + safeHeight + FLOATING_IME_CLEARANCE_DP) * d);
        int pillBottomY = displayHeight - Math.round(Math.max(0, safeOffsetY - FLOATING_IME_CLEARANCE_DP) * d);
        return bottom >= pillTopY && top <= pillBottomY;
    }

    /**
     * Immediate (zero-debounce) pure evaluation kept for backwards-compatible unit contracts.
     */
    public synchronized boolean evaluatePortraitImmersiveFullscreen(
            boolean landscapeHideEnabled,
            String activeNonLauncherPkg,
            boolean activeAppCoversFullScreen,
            boolean fullWidthStatusBarVisible,
            boolean imeShown) {
        if (!landscapeHideEnabled || activeNonLauncherPkg == null || activeNonLauncherPkg.isEmpty()) {
            return false;
        }
        if (fullWidthStatusBarVisible) {
            recordStatusBarObservedLocked(activeNonLauncherPkg);
            return false;
        }
        if (imeShown || !activeAppCoversFullScreen) {
            return false;
        }
        return pkgsWithFullWidthStatusBar.contains(activeNonLauncherPkg);
    }

    /**
     * Production anti-flicker evaluation for portrait immersive fullscreen (hide_fs):
     *  - Restores in 0 ms the instant StatusBar returns, package changes, IME opens,
     *    or window stops covering full screen.
     *  - Requires FULLSCREEN_CONFIRM_MS (320 ms) of continuous StatusBar absence across
     *    at least two samples before activating hide_fs, eliminating transient animation drops.
     *  - Supports portrait fullscreen games (CATEGORY_GAME) even on their very first launch
     *    once this ROM has proven it exposes TYPE_SYSTEM StatusBar in at least one normal app,
     *    while keeping zero false-hides in non-game edge-to-edge apps.
     */
    public synchronized boolean evaluatePortraitImmersiveFullscreenDebounced(
            boolean landscapeHideEnabled,
            String activeNonLauncherPkg,
            boolean activeAppCoversFullScreen,
            boolean fullWidthStatusBarVisible,
            boolean imeShown,
            boolean isGameApp,
            long nowMs) {
        if (!landscapeHideEnabled || activeNonLauncherPkg == null || activeNonLauncherPkg.isEmpty()) {
            clearPendingFullscreenLocked();
            return false;
        }
        if (fullWidthStatusBarVisible) {
            recordStatusBarObservedLocked(activeNonLauncherPkg);
            clearPendingFullscreenLocked();
            return false;
        }
        if (imeShown || !activeAppCoversFullScreen) {
            clearPendingFullscreenLocked();
            return false;
        }

        boolean eligible = pkgsWithFullWidthStatusBar.contains(activeNonLauncherPkg)
                || (isGameApp && !pkgsWithFullWidthStatusBar.isEmpty());
        if (!eligible) {
            clearPendingFullscreenLocked();
            return false;
        }

        if (!activeNonLauncherPkg.equals(pendingFsPkg)) {
            pendingFsPkg = activeNonLauncherPkg;
            pendingFsSinceMs = nowMs;
            confirmedPortraitFullscreen = false;
            return false;
        }
        if (confirmedPortraitFullscreen) {
            return true;
        }
        long elapsed = nowMs - pendingFsSinceMs;
        if (elapsed >= FULLSCREEN_CONFIRM_MS) {
            confirmedPortraitFullscreen = true;
            return true;
        }
        return false;
    }

    public synchronized boolean hasPendingFullscreenConfirmation() {
        return !pendingFsPkg.isEmpty() && !confirmedPortraitFullscreen;
    }

    public synchronized long getRemainingFullscreenConfirmMs(long nowMs) {
        if (!hasPendingFullscreenConfirmation()) {
            return 0L;
        }
        long elapsed = Math.max(0L, nowMs - pendingFsSinceMs);
        return Math.max(20L, (FULLSCREEN_CONFIRM_MS - elapsed) + 20L);
    }

    public synchronized int getObservedStatusBarAppCount() {
        return pkgsWithFullWidthStatusBar.size();
    }

    private void recordStatusBarObservedLocked(String pkg) {
        pkgsWithFullWidthStatusBar.remove(pkg);
        pkgsWithFullWidthStatusBar.add(pkg);
        while (pkgsWithFullWidthStatusBar.size() > MAX_OBSERVED_PKGS) {
            Iterator<String> it = pkgsWithFullWidthStatusBar.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
    }
}
