package com.kaiserdev.geminitrigger;

import ai.onnxruntime.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.concurrent.*;

/** Local luminance super-resolution. Neighbouring tiles overlap to avoid edge seams. */
public final class PhotoDetailActivity extends ToolPage {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ImageView preview;
    private TextView status, save, choose, process;
    private Bitmap source, output;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("Детализация фото");
        note("ИИ работает без сети. Снимки до 1,3 Мп увеличиваются втрое по каждой стороне. Для крупных фото усиливается детализация, результат до 12 Мп. Оригинал сохраняется.");
        choose = action("Выбрать фото", () -> {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),1); }
            catch (RuntimeException e) { toast("Не удалось открыть галерею"); }
        });
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(dp(350));
        body.addView(preview,new LinearLayout.LayoutParams(-1,-2));
        status = note("");
        process = action("Улучшить на телефоне", this::enhance);
        save = action("Сохранить копию в галерею", this::save);
        preview.setOnClickListener(v -> {
            if (output == null) return;
            boolean original = preview.getTag() == null;
            preview.setTag(original ? "original" : null);
            preview.setImageBitmap(original ? source : output);
            status.setText(original ? "Оригинал · нажмите для сравнения" : "Результат · нажмите для сравнения");
        });
        busy(false);
        if (Intent.ACTION_SEND.equals(getIntent().getAction())) load(getIntent().getParcelableExtra(Intent.EXTRA_STREAM));
    }

    private void busy(boolean value) {
        choose.setEnabled(!value);
        save.setVisibility(output == null ? View.GONE : View.VISIBLE);
        save.setEnabled(!value);
        process.setVisibility(source == null || output != null ? View.GONE : View.VISIBLE);
        process.setEnabled(!value);
    }

    @Override protected void onActivityResult(int request,int code,Intent data) {
        super.onActivityResult(request,code,data);
        if (request == 1 && code == RESULT_OK && data != null) load(data.getData());
    }

    private void load(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return;
        busy(true);
        source = output = null;
        preview.setImageDrawable(null);
        preview.setTag(null);
        status.setText("Открываю фото…");
        worker.execute(() -> {
            try {
                Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(d,info,s) -> {
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    double factor = Math.min(1,Math.sqrt(12000000.0 / w / h));
                    d.setTargetSize(Math.max(1,(int)(w*factor)),Math.max(1,(int)(h*factor)));
                });
                runOnUiThread(() -> {
                    if (!alive()) return;
                    source = bitmap;
                    preview.setImageBitmap(source);
                    status.setText(bitmap.getWidth()+" × "+bitmap.getHeight()+"   ·   "+(scale(bitmap)==3 ? "Увеличение ×3" : "Детализация"));
                    busy(false);
                });
            } catch (Exception | OutOfMemoryError e) { done("Не удалось прочитать фото"); }
        });
    }

    private static int scale(Bitmap image) {
        return image.getWidth() * (long)image.getHeight() <= 12000000/9 ? 3 : 1;
    }

    private static int clamp(int x) { return Math.min(255,Math.max(0,x)); }
    private static float y(int color) {
        return (0.299f*Color.red(color)+0.587f*Color.green(color)+0.114f*Color.blue(color));
    }

    private void enhance() {
        busy(true);
        status.setText("Обработка…");
        worker.execute(() -> {
            try (InputStream model = getAssets().open("super-resolution-10.onnx");
                 OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                options.setIntraOpNumThreads(3);
                OrtEnvironment env = OrtEnvironment.getEnvironment();
                byte[] weights = new byte[240078];
                new DataInputStream(model).readFully(weights);
                try (OrtSession session = env.createSession(weights,options)) {
                    Bitmap enhanced = runTiles(env,session,source);
                    runOnUiThread(() -> {
                        if (!alive()) return;
                        output = enhanced;
                        preview.setImageBitmap(output);
                        status.setText(output.getWidth()+" × "+output.getHeight()+" · нажмите для сравнения");
                        busy(false);
                    });
                }
            } catch (Exception | OutOfMemoryError | LinkageError e) { done("Не удалось обработать фото. "+e.getMessage()); }
        });
    }

    private Bitmap runTiles(OrtEnvironment env, OrtSession session, Bitmap src) throws Exception {
        int w = src.getWidth(), h = src.getHeight(), scale = scale(src);
        Bitmap dest = Bitmap.createBitmap(w*scale,h*scale,Bitmap.Config.ARGB_8888);
        new Canvas(dest).drawBitmap(src,null,new Rect(0,0,dest.getWidth(),dest.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
        float[] input = new float[224*224];
        int[] pixels = new int[224*224], colors = new int[624*624];
        for (int top=0;top<h;top+=208) {
            final int percent = 100*top/h;
            runOnUiThread(() -> status.setText("Обработка · " + percent + "%"));
            for (int left=0;left<w;left+=208) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                int x0=Math.max(0,left-8), y0=Math.max(0,top-8);
                int x1=Math.min(w,left+216), y1=Math.min(h,top+216);
                src.getPixels(pixels,0,224,x0,y0,x1-x0,y1-y0);
                for (int j=0;j<224;j++) for (int i=0;i<224;i++) {
                    int x=Math.max(x0,Math.min(x1-1,left+i-8))-x0;
                    int y=Math.max(y0,Math.min(y1-1,top+j-8))-y0;
                    input[j*224+i] = y(pixels[y*224+x])/255;
                }
                int tw = Math.min(w-left,208)*scale, th = Math.min(h-top,208)*scale;
                dest.getPixels(colors,0,tw,left*scale,top*scale,tw,th);
                try (OnnxTensor x = OnnxTensor.createTensor(env,FloatBuffer.wrap(input),new long[]{1,1,224,224});
                     OrtSession.Result out = session.run(Collections.singletonMap("input",x))) {
                    FloatBuffer luma = ((OnnxTensor)out.get(0)).getFloatBuffer();
                    for (int j=0;j<th;j++) for (int i=0;i<tw;i++) {
                        int c=colors[j*tw+i];
                        int sx=24+(scale==3 ? i : i*3+1), sy=24+(scale==3 ? j : j*3+1);
                        int delta=Math.round(255*luma.get(sy*672+sx)-y(c));
                        colors[j*tw+i]=Color.rgb(clamp(Color.red(c)+delta),clamp(Color.green(c)+delta),clamp(Color.blue(c)+delta));
                    }
                }
                dest.setPixels(colors,0,tw,left*scale,top*scale,tw,th);
            }
        }
        return dest;
    }

    private void done(String message) {
        runOnUiThread(() -> { if (alive()) { status.setText(message); busy(false); } });
    }

    private void save() {
        busy(true);
        worker.execute(() -> {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME,"KaiDetail-"+System.currentTimeMillis()+".jpg");
                cv.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/KaiAssist");
                cv.put(MediaStore.Images.Media.IS_PENDING,1);
                ContentResolver cr = getContentResolver();
                Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);
                if (uri == null) throw new IOException();
                try {
                    try (OutputStream out=cr.openOutputStream(uri)) {
                        if (!output.compress(Bitmap.CompressFormat.JPEG,96,out)) throw new IOException();
                    }
                    cv.clear();
                    cv.put(MediaStore.Images.Media.IS_PENDING,0);
                    cr.update(uri,cv,null,null);
                } catch (Exception e) { cr.delete(uri,null,null); throw e; }
                done("Копия сохранена в Pictures/KaiAssist");
            } catch (Exception e) { done("Не удалось сохранить фото"); }
        });
    }

    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
