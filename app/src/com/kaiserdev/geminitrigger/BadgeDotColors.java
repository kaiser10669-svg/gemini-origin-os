package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Only the local launcher icon is sampled. Never sample the screen or notification. */
final class BadgeDotColors {
    private BadgeDotColors() {}

    static final class Tint {
        int color;
        private long expires;
        private final ArrayList<WeakReference<View>> waiting = new ArrayList<>();
        private void watch(View v) {
            for (int i = waiting.size()-1; i >= 0; i--) {
                View target = waiting.get(i).get();
                if (target == null) waiting.remove(i);
                else if (target == v) return;
            }
            waiting.add(new WeakReference<>(v));
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Tint> CACHE = new LruCache<>(192);
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> new Thread(task, "KaiDotColors"));

    // Main-thread only. Share one in-flight request across the dock, pages and clones.
    static Tint request(View target, String pkg) {
        Tint existing = CACHE.get(pkg);
        if (existing != null && existing.expires > SystemClock.elapsedRealtime()) {
            if (existing.expires == Long.MAX_VALUE) existing.watch(target);
            return existing;
        }
        Context app = target.getContext().getApplicationContext();
        Tint tint = new Tint();
        if (existing != null) tint.color = existing.color;
        tint.expires = Long.MAX_VALUE;
        tint.watch(target);
        CACHE.put(pkg, tint);
        WORKER.execute(() -> {
            int sampled = sample(app.getPackageManager(), pkg);
            MAIN.post(() -> {
                tint.color = sampled == 0 ? BadgeDotPalette.NEUTRAL : sampled;
                tint.expires = SystemClock.elapsedRealtime() + (sampled == 0 ? 60_000L : 3_600_000L);
                for (WeakReference<View> ref : tint.waiting) {
                    View v = ref.get();
                    if (v != null) v.postInvalidateOnAnimation();
                }
                tint.waiting.clear();
            });
        });
        return tint;
    }

    private static int sample(PackageManager pm, String pkg) {
        Bitmap tile = null;
        try {
            Intent launcher = pm.getLaunchIntentForPackage(pkg);
            Drawable icon = launcher != null ? pm.getActivityIcon(launcher) : pm.getApplicationIcon(pkg);
            if (icon == null) return 0;
            final int size = 40;
            tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Rect original = icon.copyBounds();
            try {
                icon.setBounds(0, 0, size, size);
                icon.draw(new Canvas(tile));
            } finally {
                icon.setBounds(original);
            }
            int[] pixels = new int[size * size];
            tile.getPixels(pixels, 0, size, 0, 0, size, size);
            return BadgeDotPalette.fromPixels(pixels);
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError unavailable) {
            return 0;
        } finally {
            if (tile != null) tile.recycle();
        }
    }
}
