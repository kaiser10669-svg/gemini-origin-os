package com.kaiserdev.geminitrigger;

import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * Stateful, pure-Java helper for deciding when the Bottom Pill overlay should
 * pause for IME or portrait immersive fullscreen without causing false-hides
 * on Android 14-17 ROMs (ColorOS, HyperOS, OriginOS, OneUI) that use edge-to-edge
 * drawing or omit TYPE_SYSTEM StatusBar windows inside third-party apps.
 */
public final class BottomPillContextHelper {

    private static final int MAX_OBSERVED_PKGS = 32;
    private final LinkedHashSet<String> pkgsWithFullWidthStatusBar = new LinkedHashSet<String>();

    public synchronized void reset() {
        pkgsWithFullWidthStatusBar.clear();
    }

    /**
     * Only counts real full-width top StatusBar windows, ignoring top floating islands,
     * capsules (OriginOS Atomic Island / ColorOS Fluid Cloud), cutout pills, or heads-up bars.
     */
    public static boolean isFullWidthStatusBarRect(int left, int top, int width, int height, int displayWidth) {
        if (left > 8 || top > 8 || height < 20 || height > 260) {
            return false;
        }
        int minWidth = displayWidth > 0 ? Math.round(displayWidth * 0.80f) : 540;
        return width >= minWidth;
    }

    /**
     * Ignores invisible 0-height or offscreen pre-warm TYPE_INPUT_METHOD windows that some
     * OEM keyboards keep attached even when the keyboard is collapsed.
     */
    public static boolean isVisibleImeWindowRect(int left, int top, int right, int bottom,
                                                 int displayWidth, int displayHeight, float density) {
        float d = density > 0f ? density : 3f;
        int w = right - left;
        int h = bottom - top;
        if (w <= 0 || h <= 0) {
            return false;
        }
        int minHeightPx = Math.round(72f * d);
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
     * Updates per-package baseline and returns true ONLY for genuine portrait immersive fullscreen
     * inside an app that previously displayed a real full-width StatusBar window on this ROM.
     * Prevents false-hiding inside normal edge-to-edge apps when the keyboard is hidden.
     */
    public synchronized boolean evaluatePortraitImmersiveFullscreen(
            boolean landscapeHideEnabled,
            String activeNonLauncherPkg,
            boolean activeAppCoversFullScreen,
            boolean fullWidthStatusBarVisible,
            boolean imeShown) {
        if (!landscapeHideEnabled) {
            return false;
        }
        if (activeNonLauncherPkg == null || activeNonLauncherPkg.isEmpty()) {
            return false;
        }
        if (fullWidthStatusBarVisible) {
            // Re-insert so LRU order stays fresh
            pkgsWithFullWidthStatusBar.remove(activeNonLauncherPkg);
            pkgsWithFullWidthStatusBar.add(activeNonLauncherPkg);
            while (pkgsWithFullWidthStatusBar.size() > MAX_OBSERVED_PKGS) {
                Iterator<String> it = pkgsWithFullWidthStatusBar.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            return false;
        }
        if (imeShown || !activeAppCoversFullScreen) {
            return false;
        }
        return pkgsWithFullWidthStatusBar.contains(activeNonLauncherPkg);
    }

    public synchronized int getObservedStatusBarAppCount() {
        return pkgsWithFullWidthStatusBar.size();
    }
}
