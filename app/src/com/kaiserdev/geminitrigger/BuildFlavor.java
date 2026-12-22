package com.kaiserdev.geminitrigger;

/**
 * Compile-time build flavor switch.
 * Full build keeps IS_LITE = false; build_apk.ps1 -Lite compiles with IS_LITE = true
 * and strips ONNX Runtime, AI Photo Studio, Style Studio, Anime Icon Packs, Keyboard, and video assets.
 */
public final class BuildFlavor {
    public static final boolean IS_LITE = false;

    private BuildFlavor() {
    }
}
