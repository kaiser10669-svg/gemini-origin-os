package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.os.SystemClock;
import java.io.File;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * High-Intelligence On-Device LaMa FFC Pro Inpainting Engine (Apache 2.0, Samsung AI / OpenCV Zoo).
 *
 * Key upgrades over MI-GAN 512:
 * - Uses Fast Fourier Convolutions (LaMa 2025 ONNX) with image-wide receptive field:
 *   reconstructs architecture, straight lines, horizons, brick/tile textures, and LARGE masks cleanly.
 * - Connected-component mask clustering: distant objects (e.g. multiple passers-by across a photo)
 *   are each inpainted in their own high-resolution 1:1 square context window instead of squishing
 *   the entire photo to 512px.
 * - Smart shadow/fringe dilation: automatically expands the mask slightly to remove object contact
 *   shadows & dark edge halos (like Vivo AI Eraser).
 * - Mirror/edge-clamp border padding when objects touch image borders (zero black border bleed).
 * - Full-resolution preservation with ALPHA_8 Gaussian feathered compositing.
 */
public final class AiEraserEngine {

    private static final int MODEL_SIDE = 512;
    private static final int MAX_CLUSTERS = 5;

    private static final Object SESSION_LOCK = new Object();
    private static OrtEnvironment ortEnv;
    private static OrtSession lamaSession;
    private static String loadedModelPath;

    public static final class EraseResult {
        public boolean ok;
        public Bitmap resultBitmap;
        public long elapsedMs;
        public int clusterCount;
        public String errorMessage;
    }

    private AiEraserEngine() {
    }

    public static OrtEnvironment getOrCreateEnv() {
        synchronized (SESSION_LOCK) {
            if (ortEnv == null) {
                ortEnv = OrtEnvironment.getEnvironment();
            }
            return ortEnv;
        }
    }

    public static void warmUp(Context context) throws Exception {
        ensureSession(context);
    }

    public static void releaseSession() {
        synchronized (SESSION_LOCK) {
            if (lamaSession != null) {
                try {
                    lamaSession.close();
                } catch (Throwable ignored) {
                }
                lamaSession = null;
                loadedModelPath = null;
            }
        }
    }

    private static OrtSession ensureSession(Context context) throws Exception {
        File modelFile = AiModelManager.getModelFile(context, AiModelManager.MODEL_LAMA);
        if (!modelFile.exists() || modelFile.length() != AiModelManager.MODEL_LAMA.expectedSizeBytes) {
            throw new IllegalStateException("Модель LaMa Pro не загружена");
        }
        String path = modelFile.getAbsolutePath();
        synchronized (SESSION_LOCK) {
            if (lamaSession != null && path.equals(loadedModelPath)) {
                return lamaSession;
            }
            if (lamaSession != null) {
                try {
                    lamaSession.close();
                } catch (Throwable ignored) {
                }
                lamaSession = null;
            }
            OrtEnvironment env = getOrCreateEnv();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            try {
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                int cores = Runtime.getRuntime().availableProcessors();
                int threads = Math.max(2, Math.min(4, cores / 2));
                opts.setIntraOpNumThreads(threads);
                opts.setInterOpNumThreads(1);
                lamaSession = env.createSession(path, opts);
                loadedModelPath = path;
            } finally {
                opts.close();
            }
            return lamaSession;
        }
    }

    /**
     * Erases all masked areas from sourceBitmap using LaMa FFC Pro.
     *
     * @param sourceBitmap  Full-resolution source bitmap (untouched, returns a new Bitmap).
     * @param maskBitmap    Same dimensions as sourceBitmap; alpha > 20 marks pixels to erase.
     * @param autoExpandPx  Extra smart dilation in source pixels to catch soft shadows & object fringe.
     */
    public static EraseResult erase(Context context, Bitmap sourceBitmap, Bitmap maskBitmap, int autoExpandPx) {
        EraseResult out = new EraseResult();
        long t0 = SystemClock.elapsedRealtime();

        if (sourceBitmap == null || maskBitmap == null) {
            out.errorMessage = "Не выбрано изображение или область удаления";
            return out;
        }
        int imgW = sourceBitmap.getWidth();
        int imgH = sourceBitmap.getHeight();
        if (imgW < 16 || imgH < 16) {
            out.errorMessage = "Изображение слишком маленькое";
            return out;
        }

        Bitmap workingMask = maskBitmap;
        boolean recycleWorkingMask = false;
        try {
            if (maskBitmap.getWidth() != imgW || maskBitmap.getHeight() != imgH) {
                workingMask = Bitmap.createScaledBitmap(maskBitmap, imgW, imgH, true);
                recycleWorkingMask = true;
            }

            // 1. Discover spatially distinct mask clusters so distant objects each get full 512px fidelity
            List<Rect> clusters = findMaskClusters(workingMask, imgW, imgH);
            if (clusters.isEmpty()) {
                out.errorMessage = "Выделите объект или проведите кистью по области удаления";
                return out;
            }

            OrtSession session = ensureSession(context);
            OrtEnvironment env = getOrCreateEnv();

            Bitmap current = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true);
            for (int cIdx = 0; cIdx < clusters.size(); cIdx++) {
                Rect bbox = clusters.get(cIdx);
                inpaintClusterInPlace(env, session, current, workingMask, bbox, autoExpandPx);
            }

            out.ok = true;
            out.resultBitmap = current;
            out.clusterCount = clusters.size();
            out.elapsedMs = SystemClock.elapsedRealtime() - t0;
            return out;
        } catch (Throwable t) {
            out.errorMessage = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return out;
        } finally {
            if (recycleWorkingMask && workingMask != null) {
                workingMask.recycle();
            }
        }
    }

    /**
     * Inpaints a single clustered bounding box with an undistorted 1:1 square context window
     * and seamless ALPHA_8 feathered blending back into full-res targetBitmap.
     */
    private static void inpaintClusterInPlace(
            OrtEnvironment env,
            OrtSession session,
            Bitmap targetBitmap,
            Bitmap fullMask,
            Rect bbox,
            int extraDilatePx
    ) throws Exception {
        int imgW = targetBitmap.getWidth();
        int imgH = targetBitmap.getHeight();

        int bw = Math.max(1, bbox.width());
        int bh = Math.max(1, bbox.height());
        int span = Math.max(bw, bh);

        // Adaptive dilation catches soft edges & object contact shadows cleanly
        int adaptiveDilate = extraDilatePx > 0
                ? extraDilatePx
                : Math.max(4, Math.min(16, Math.round(span * 0.025f)));

        int cx = bbox.centerX();
        int cy = bbox.centerY();

        // Generous 2.4x square context window (gives LaMa FFC rich architectural & texture lines)
        int maxImgSide = Math.max(imgW, imgH);
        int cropSide = Math.round(span * 2.45f) + adaptiveDilate * 4;
        cropSide = Math.max(MODEL_SIDE, Math.min(maxImgSide, cropSide));
        // If mask itself is very large (>55% of max side), include full scene for global context
        if (span > maxImgSide * 0.55f) {
            cropSide = maxImgSide;
        }

        int half = cropSide / 2;
        int cropLeft = cx - half;
        int cropTop = cy - half;
        // Keep crop inside image wherever possible; if cropSide > imgW/imgH, center symmetrically
        if (cropSide <= imgW) {
            cropLeft = Math.max(0, Math.min(imgW - cropSide, cropLeft));
        } else {
            cropLeft = (imgW - cropSide) / 2;
        }
        if (cropSide <= imgH) {
            cropTop = Math.max(0, Math.min(imgH - cropSide, cropTop));
        } else {
            cropTop = (imgH - cropSide) / 2;
        }

        // Build 512x512 undistorted square input image (with edge-clamp padding, NEVER black!) and mask
        Bitmap sqImg512 = extractSquareClamped512(targetBitmap, cropLeft, cropTop, cropSide);
        Bitmap sqMaskRaw512 = extractSquareMask512(fullMask, cropLeft, cropTop, cropSide, bbox, adaptiveDilate);

        // Prepare LaMa tensors:
        // image: FLOAT32 [1, 3, 512, 512] RGB in [0.0, 1.0]
        // mask:  FLOAT32 [1, 1, 512, 512] binary 1.0 = erase, 0.0 = keep
        int hw = MODEL_SIDE * MODEL_SIDE;
        int[] imgPixels = new int[hw];
        sqImg512.getPixels(imgPixels, 0, MODEL_SIDE, 0, 0, MODEL_SIDE, MODEL_SIDE);

        int[] maskPixels = new int[hw];
        sqMaskRaw512.getPixels(maskPixels, 0, MODEL_SIDE, 0, 0, MODEL_SIDE, MODEL_SIDE);

        // Dilate mask by 2px at 512x512 scale so antialiased object edges never leak into known pixels
        byte[] binMask = new byte[hw];
        for (int i = 0; i < hw; i++) {
            binMask[i] = ((maskPixels[i] >>> 24) > 22) ? (byte) 1 : (byte) 0;
        }
        int dilate512 = Math.max(2, Math.min(6, Math.round(adaptiveDilate * (float) MODEL_SIDE / (float) cropSide) + 1));
        byte[] dilatedMask = dilateBinaryBox(binMask, MODEL_SIDE, MODEL_SIDE, dilate512);

        FloatBuffer imgBuf = FloatBuffer.allocate(3 * hw);
        FloatBuffer maskBuf = FloatBuffer.allocate(hw);
        float[] rPlane = new float[hw];
        float[] gPlane = new float[hw];
        float[] bPlane = new float[hw];
        float[] mPlane = new float[hw];

        for (int i = 0; i < hw; i++) {
            int c = imgPixels[i];
            float mVal = dilatedMask[i] != 0 ? 1.0f : 0.0f;
            mPlane[i] = mVal;
            // Zero-out masked pixels in input image (matches standard LaMa training: img * (1 - mask))
            float keep = 1.0f - mVal;
            rPlane[i] = (((c >> 16) & 0xFF) / 255.0f) * keep;
            gPlane[i] = (((c >> 8) & 0xFF) / 255.0f) * keep;
            bPlane[i] = ((c & 0xFF) / 255.0f) * keep;
        }
        imgBuf.put(rPlane);
        imgBuf.put(gPlane);
        imgBuf.put(bPlane);
        imgBuf.rewind();
        maskBuf.put(mPlane);
        maskBuf.rewind();

        sqImg512.recycle();
        sqMaskRaw512.recycle();

        OnnxTensor imageTensor = null;
        OnnxTensor maskTensor = null;
        OrtSession.Result ortRes = null;
        Bitmap out512 = null;
        Bitmap dilatedMaskBmp512 = null;
        try {
            imageTensor = OnnxTensor.createTensor(env, imgBuf, new long[]{1, 3, MODEL_SIDE, MODEL_SIDE});
            maskTensor = OnnxTensor.createTensor(env, maskBuf, new long[]{1, 1, MODEL_SIDE, MODEL_SIDE});

            Map<String, OnnxTensor> inputs = new HashMap<String, OnnxTensor>(2);
            inputs.put("image", imageTensor);
            inputs.put("mask", maskTensor);

            ortRes = session.run(inputs);
            OnnxTensor outTensor = (OnnxTensor) ortRes.get(0);
            FloatBuffer outFb = outTensor.getFloatBuffer();
            float[] outData = new float[3 * hw];
            outFb.get(outData);

            // Detect value scale defensively (OpenCV LaMa outputs 0..255 float, some exports output 0..1)
            float sampleMax = 0f;
            for (int i = 0; i < outData.length; i += 64) {
                if (outData[i] > sampleMax) sampleMax = outData[i];
            }
            float scaleOut = (sampleMax <= 2.0f) ? 255.0f : 1.0f;

            int[] outPixels = new int[hw];
            int[] maskVisPixels = new int[hw];
            for (int i = 0; i < hw; i++) {
                int r = clamp255(Math.round(outData[i] * scaleOut));
                int g = clamp255(Math.round(outData[hw + i] * scaleOut));
                int b = clamp255(Math.round(outData[2 * hw + i] * scaleOut));
                outPixels[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
                maskVisPixels[i] = (dilatedMask[i] != 0) ? 0xFFFFFFFF : 0x00000000;
            }

            out512 = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
            out512.setPixels(outPixels, 0, MODEL_SIDE, 0, 0, MODEL_SIDE, MODEL_SIDE);

            dilatedMaskBmp512 = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
            dilatedMaskBmp512.setPixels(maskVisPixels, 0, MODEL_SIDE, 0, 0, MODEL_SIDE, MODEL_SIDE);

            // Composite ONLY the feathered masked region back onto full-resolution targetBitmap!
            compositeFeatheredBack(targetBitmap, out512, dilatedMaskBmp512, cropLeft, cropTop, cropSide);
        } finally {
            if (ortRes != null) try { ortRes.close(); } catch (Throwable ignored) {}
            if (imageTensor != null) try { imageTensor.close(); } catch (Throwable ignored) {}
            if (maskTensor != null) try { maskTensor.close(); } catch (Throwable ignored) {}
            if (out512 != null) out512.recycle();
            if (dilatedMaskBmp512 != null) dilatedMaskBmp512.recycle();
        }
    }

    /**
     * Extracts a 512x512 square view of src centered at (cropLeft, cropTop, cropSide),
     * clamping out-of-bounds coordinates to nearest edge pixel (never black!).
     */
    private static Bitmap extractSquareClamped512(Bitmap src, int cropLeft, int cropTop, int cropSide) {
        int imgW = src.getWidth();
        int imgH = src.getHeight();
        if (cropLeft >= 0 && cropTop >= 0 && cropLeft + cropSide <= imgW && cropTop + cropSide <= imgH) {
            Bitmap out = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(src,
                    new Rect(cropLeft, cropTop, cropLeft + cropSide, cropTop + cropSide),
                    new Rect(0, 0, MODEL_SIDE, MODEL_SIDE), p);
            return out;
        }
        // Out-of-bounds square: draw edge-clamped strips + valid center cleanly via bilinear sampling
        Bitmap out = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);

        int vx1 = Math.max(0, cropLeft);
        int vy1 = Math.max(0, cropTop);
        int vx2 = Math.min(imgW, cropLeft + cropSide);
        int vy2 = Math.min(imgH, cropTop + cropSide);

        float s = (float) MODEL_SIDE / (float) cropSide;
        int dx1 = Math.round((vx1 - cropLeft) * s);
        int dy1 = Math.round((vy1 - cropTop) * s);
        int dx2 = Math.round((vx2 - cropLeft) * s);
        int dy2 = Math.round((vy2 - cropTop) * s);

        // Fill left/right/top/bottom border extensions with 1px clamped strips from real edges (no black!)
        if (dx1 > 0) {
            c.drawBitmap(src, new Rect(vx1, vy1, Math.min(imgW, vx1 + 2), vy2),
                    new Rect(0, dy1, dx1, dy2), p);
        }
        if (dx2 < MODEL_SIDE) {
            c.drawBitmap(src, new Rect(Math.max(0, vx2 - 2), vy1, vx2, vy2),
                    new Rect(dx2, dy1, MODEL_SIDE, dy2), p);
        }
        if (dy1 > 0) {
            c.drawBitmap(src, new Rect(vx1, vy1, vx2, Math.min(imgH, vy1 + 2)),
                    new Rect(dx1, 0, dx2, dy1), p);
        }
        if (dy2 < MODEL_SIDE) {
            c.drawBitmap(src, new Rect(vx1, Math.max(0, vy2 - 2), vx2, vy2),
                    new Rect(dx1, dy2, dx2, MODEL_SIDE), p);
        }
        // Corners
        if (dx1 > 0 && dy1 > 0) {
            p.setColor(src.getPixel(vx1, vy1));
            c.drawRect(0, 0, dx1, dy1, p);
        }
        if (dx2 < MODEL_SIDE && dy1 > 0) {
            p.setColor(src.getPixel(Math.max(0, vx2 - 1), vy1));
            c.drawRect(dx2, 0, MODEL_SIDE, dy1, p);
        }
        if (dx1 > 0 && dy2 < MODEL_SIDE) {
            p.setColor(src.getPixel(vx1, Math.max(0, vy2 - 1)));
            c.drawRect(0, dy2, dx1, MODEL_SIDE, p);
        }
        if (dx2 < MODEL_SIDE && dy2 < MODEL_SIDE) {
            p.setColor(src.getPixel(Math.max(0, vx2 - 1), Math.max(0, vy2 - 1)));
            c.drawRect(dx2, dy2, MODEL_SIDE, MODEL_SIDE, p);
        }
        // Valid central image
        c.drawBitmap(src, new Rect(vx1, vy1, vx2, vy2), new Rect(dx1, dy1, dx2, dy2), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static Bitmap extractSquareMask512(
            Bitmap fullMask,
            int cropLeft,
            int cropTop,
            int cropSide,
            Rect clusterBox,
            int padPx
    ) {
        int imgW = fullMask.getWidth();
        int imgH = fullMask.getHeight();
        Bitmap out = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        // Restrict mask strictly to this cluster's expanded rect so distant clusters aren't half-erased
        int rx1 = Math.max(0, Math.max(cropLeft, clusterBox.left - padPx));
        int ry1 = Math.max(0, Math.max(cropTop, clusterBox.top - padPx));
        int rx2 = Math.min(imgW, Math.min(cropLeft + cropSide, clusterBox.right + padPx));
        int ry2 = Math.min(imgH, Math.min(cropTop + cropSide, clusterBox.bottom + padPx));
        if (rx2 <= rx1 || ry2 <= ry1) {
            return out;
        }

        float s = (float) MODEL_SIDE / (float) cropSide;
        int dx1 = Math.round((rx1 - cropLeft) * s);
        int dy1 = Math.round((ry1 - cropTop) * s);
        int dx2 = Math.round((rx2 - cropLeft) * s);
        int dy2 = Math.round((ry2 - cropTop) * s);

        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(fullMask, new Rect(rx1, ry1, rx2, ry2), new Rect(dx1, dy1, dx2, dy2), p);
        return out;
    }

    /**
     * Composites only the soft-feathered masked patch back onto the full-resolution target bitmap.
     */
    private static void compositeFeatheredBack(
            Bitmap fullTarget,
            Bitmap inpainted512,
            Bitmap dilatedMask512,
            int cropLeft,
            int cropTop,
            int cropSide
    ) {
        int imgW = fullTarget.getWidth();
        int imgH = fullTarget.getHeight();

        int vx1 = Math.max(0, cropLeft);
        int vy1 = Math.max(0, cropTop);
        int vx2 = Math.min(imgW, cropLeft + cropSide);
        int vy2 = Math.min(imgH, cropTop + cropSide);
        int vw = vx2 - vx1;
        int vh = vy2 - vy1;
        if (vw <= 0 || vh <= 0) return;

        // Compute sub-rect inside 512x512 corresponding to valid image region
        float s = (float) MODEL_SIDE / (float) cropSide;
        int sx1 = Math.max(0, Math.min(MODEL_SIDE - 1, Math.round((vx1 - cropLeft) * s)));
        int sy1 = Math.max(0, Math.min(MODEL_SIDE - 1, Math.round((vy1 - cropTop) * s)));
        int sx2 = Math.max(sx1 + 1, Math.min(MODEL_SIDE, Math.round((vx2 - cropLeft) * s)));
        int sy2 = Math.max(sy1 + 1, Math.min(MODEL_SIDE, Math.round((vy2 - cropTop) * s)));

        // Feather the 512 mask in ALPHA_8 space so BlurMaskFilter works reliably on software Canvas
        Bitmap softMask512 = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
        Bitmap alpha8 = dilatedMask512.extractAlpha();
        try {
            Canvas mc = new Canvas(softMask512);
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setColor(Color.WHITE);
            bp.setMaskFilter(new BlurMaskFilter(5.0f, BlurMaskFilter.Blur.NORMAL));
            mc.drawBitmap(alpha8, 0f, 0f, bp);
        } finally {
            alpha8.recycle();
        }

        // Apply soft alpha mask to inpainted512 -> maskedPatch512
        Bitmap maskedPatch512 = Bitmap.createBitmap(MODEL_SIDE, MODEL_SIDE, Bitmap.Config.ARGB_8888);
        try {
            Canvas pc = new Canvas(maskedPatch512);
            pc.drawBitmap(inpainted512, 0f, 0f, null);
            Paint xp = new Paint(Paint.ANTI_ALIAS_FLAG);
            xp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            pc.drawBitmap(softMask512, 0f, 0f, xp);

            // Blend masked patch onto full-resolution target photo
            Canvas tc = new Canvas(fullTarget);
            Paint drawP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            tc.drawBitmap(maskedPatch512,
                    new Rect(sx1, sy1, sx2, sy2),
                    new Rect(vx1, vy1, vx2, vy2),
                    drawP);
        } finally {
            softMask512.recycle();
            maskedPatch512.recycle();
        }
    }

    /**
     * Separable 2-pass box dilation on binary mask (O(W*H), ~1ms for 512x512).
     */
    private static byte[] dilateBinaryBox(byte[] src, int w, int h, int radius) {
        if (radius <= 0) return src;
        byte[] tmp = new byte[w * h];
        byte[] dst = new byte[w * h];
        // Horizontal pass with running sum
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sum = 0;
            for (int x = 0; x < Math.min(w, radius); x++) {
                sum += src[row + x];
            }
            for (int x = 0; x < w; x++) {
                int add = x + radius;
                if (add < w) sum += src[row + add];
                int rem = x - radius - 1;
                if (rem >= 0) sum -= src[row + rem];
                tmp[row + x] = (sum > 0) ? (byte) 1 : (byte) 0;
            }
        }
        // Vertical pass with running sum
        for (int x = 0; x < w; x++) {
            int sum = 0;
            for (int y = 0; y < Math.min(h, radius); y++) {
                sum += tmp[y * w + x];
            }
            for (int y = 0; y < h; y++) {
                int add = y + radius;
                if (add < h) sum += tmp[add * w + x];
                int rem = y - radius - 1;
                if (rem >= 0) sum -= tmp[rem * w + x];
                dst[y * w + x] = (sum > 0) ? (byte) 1 : (byte) 0;
            }
        }
        return dst;
    }

    /**
     * Finds connected mask clusters at a fast 256px grid and merges nearby clusters
     * so distant passers-by/objects each receive dedicated 512px LaMa inference.
     */
    private static List<Rect> findMaskClusters(Bitmap mask, int imgW, int imgH) {
        int gridMax = 256;
        float scale = Math.min(1f, (float) gridMax / (float) Math.max(imgW, imgH));
        int gw = Math.max(16, Math.round(imgW * scale));
        int gh = Math.max(16, Math.round(imgH * scale));
        Bitmap small = Bitmap.createScaledBitmap(mask, gw, gh, false);
        int[] px = new int[gw * gh];
        small.getPixels(px, 0, gw, 0, 0, gw, gh);
        small.recycle();

        boolean[] vis = new boolean[gw * gh];
        int[] qx = new int[gw * gh];
        int[] qy = new int[gw * gh];
        List<Rect> boxes = new ArrayList<Rect>();

        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                int idx = y * gw + x;
                if (vis[idx] || ((px[idx] >>> 24) <= 20)) continue;
                int head = 0, tail = 0;
                qx[tail] = x;
                qy[tail] = y;
                tail++;
                vis[idx] = true;
                int minX = x, maxX = x, minY = y, maxY = y;
                while (head < tail) {
                    int cx = qx[head];
                    int cy = qy[head];
                    head++;
                    if (cx < minX) minX = cx;
                    if (cx > maxX) maxX = cx;
                    if (cy < minY) minY = cy;
                    if (cy > maxY) maxY = cy;
                    // 4-neighbors
                    if (cx > 0) {
                        int ni = cy * gw + (cx - 1);
                        if (!vis[ni] && ((px[ni] >>> 24) > 20)) { vis[ni] = true; qx[tail] = cx - 1; qy[tail] = cy; tail++; }
                    }
                    if (cx + 1 < gw) {
                        int ni = cy * gw + (cx + 1);
                        if (!vis[ni] && ((px[ni] >>> 24) > 20)) { vis[ni] = true; qx[tail] = cx + 1; qy[tail] = cy; tail++; }
                    }
                    if (cy > 0) {
                        int ni = (cy - 1) * gw + cx;
                        if (!vis[ni] && ((px[ni] >>> 24) > 20)) { vis[ni] = true; qx[tail] = cx; qy[tail] = cy - 1; tail++; }
                    }
                    if (cy + 1 < gh) {
                        int ni = (cy + 1) * gw + cx;
                        if (!vis[ni] && ((px[ni] >>> 24) > 20)) { vis[ni] = true; qx[tail] = cx; qy[tail] = cy + 1; tail++; }
                    }
                }
                int rx1 = Math.max(0, Math.round(minX / scale) - 4);
                int ry1 = Math.max(0, Math.round(minY / scale) - 4);
                int rx2 = Math.min(imgW, Math.round((maxX + 1) / scale) + 4);
                int ry2 = Math.min(imgH, Math.round((maxY + 1) / scale) + 4);
                boxes.add(new Rect(rx1, ry1, rx2, ry2));
            }
        }

        if (boxes.size() <= 1) {
            return boxes;
        }

        // Merge nearby/overlapping boxes so close strokes run in a single coherent context
        int mergeMargin = Math.max(24, Math.min(imgW, imgH) / 14);
        boolean merged = true;
        while (merged && boxes.size() > 1) {
            merged = false;
            outer:
            for (int i = 0; i < boxes.size(); i++) {
                Rect a = boxes.get(i);
                Rect ae = new Rect(a.left - mergeMargin, a.top - mergeMargin, a.right + mergeMargin, a.bottom + mergeMargin);
                for (int j = i + 1; j < boxes.size(); j++) {
                    Rect b = boxes.get(j);
                    if (Rect.intersects(ae, b)) {
                        a.union(b);
                        boxes.remove(j);
                        merged = true;
                        break outer;
                    }
                }
            }
        }

        // Cap cluster count to MAX_CLUSTERS by merging smallest pair if needed
        while (boxes.size() > MAX_CLUSTERS) {
            Rect last = boxes.remove(boxes.size() - 1);
            boxes.get(boxes.size() - 1).union(last);
        }
        return boxes;
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
