package com.kaiserdev.geminitrigger;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Public output consists only of images the user explicitly saves. */
final class StudioMedia {
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
    interface Result { void finish(Uri uri); }

    static void export(Activity host, StudioStyle style, Bitmap tile, Result callback) {
        Context context = host.getApplicationContext();
        Rect bounds = host.getWindowManager().getMaximumWindowMetrics().getBounds();
        float ratio = (float)Math.max(bounds.height(),bounds.width()) / Math.max(1,Math.min(bounds.width(),bounds.height()));
        int height = Math.round(1440 * Math.min(2.4f,ratio));
        WRITER.execute(() -> {
            Uri outcome = null;
            try {
                Bitmap result = tile;
                if (result == null) {
                    result = Bitmap.createBitmap(1440,height,Bitmap.Config.ARGB_8888);
                    StudioArt.draw(new Canvas(result),style,1440,height);
                }
                String prefix = tile == null ? "Kai-" + style.key() : "Kai-icon";
                outcome = write(context.getContentResolver(),result,prefix);
            } catch (IOException | RuntimeException | OutOfMemoryError ignored) {}
            Uri uri = outcome;
            host.runOnUiThread(() -> {
                if (!host.isFinishing() && !host.isDestroyed()) callback.finish(uri);
            });
        });
    }

    private static Uri write(ContentResolver resolver, Bitmap bitmap, String prefix) throws IOException {
        ContentValues info = new ContentValues();
        info.put(MediaStore.Images.Media.DISPLAY_NAME,prefix + "-" + System.currentTimeMillis() + ".png");
        info.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
        info.put(MediaStore.Images.Media.RELATIVE_PATH,Environment.DIRECTORY_PICTURES + "/KaiAssist");
        info.put(MediaStore.Images.Media.IS_PENDING,1);
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,info);
        if (uri == null) throw new IOException("MediaStore unavailable");
        boolean published = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null || !bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) {
                    throw new IOException("Cannot encode image");
                }
            }
            info.clear();
            info.put(MediaStore.Images.Media.IS_PENDING,0);
            if (resolver.update(uri,info,null,null) != 1) throw new IOException("Cannot publish image");
            published = true;
            return uri;
        } finally {
            if (!published) resolver.delete(uri,null,null);
        }
    }

    static void previewWallpaper(Activity host, Uri image) {
        try {
            Intent intent = WallpaperManager.getInstance(host).getCropAndSetWallpaperIntent(image);
            host.startActivity(intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException unavailable) {
            L10n.makeToast(host,"Обои сохранены в Pictures/KaiAssist. Установите их из галереи.",Toast.LENGTH_LONG).show();
        }
    }
}
