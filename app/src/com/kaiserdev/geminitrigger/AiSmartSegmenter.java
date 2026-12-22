package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import java.io.File;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vivo-Style On-Device Smart Object Selection & Passers-by Engine (100% Apache 2.0, 100% Offline):
 *
 * 1. SlimSAM-77 Quantized Encoder (8.5 MB) + Decoder (4.7 MB):
 *    - Precomputes image embeddings ONCE per photo (~0.4s on Snapdragon 8 Elite / ARM64).
 *    - Instant (~20ms) pixel-accurate object segmentation on:
 *      a) Single Tap (point prompt label = 1)
 *      b) Loose Circle / Lasso around object (box prompt labels = [2, 3])
 *      c) Quick scribble/line across object (multi-point prompt labels = [1, 1, 1])
 *
 * 2. YOLOX-s INT8 Person Detector (8.7 MB, OpenCV Zoo):
 *    - Instant 1-tap "Прохожие" mode: finds every person in the photo,
 *      segments each person's exact silhouette via SlimSAM Decoder,
 *      protects the main central subject, and highlights all passers-by for 1-tap removal.
 */
public final class AiSmartSegmenter {

    private static final int SAM_SIZE = 1024;
    private static final int SAM_MASK_SIZE = 256;
    private static final int YOLOX_SIZE = 640;

    private static final float[] IMAGENET_MEAN = new float[]{0.485f, 0.456f, 0.406f};
    private static final float[] IMAGENET_STD = new float[]{0.229f, 0.224f, 0.225f};

    private static final Object LOCK = new Object();
    private static OrtSession samEncSession;
    private static OrtSession samDecSession;
    private static OrtSession yoloxSession;

    // Cached SlimSAM embeddings for the currently edited bitmap
    private static long cachedKey = -1L;
    private static int cachedOrigW = 0;
    private static int cachedOrigH = 0;
    private static int cachedResizedW = 0;
    private static int cachedResizedH = 0;
    private static float cachedScale = 1f;
    private static float[] cachedImgEmb = null;
    private static float[] cachedPosEmb = null;

    public static final class SegmentResult {
        public boolean ok;
        public Bitmap maskBitmap; // ARGB_8888, size = origW x origH, white alpha where object is detected
        public Rect bounds;
        public float iouScore;
        public long elapsedMs;
        public String error;
    }

    public static final class DetectedPerson {
        public int id;
        public RectF boxImg;
        public float confidence;
        public Bitmap maskBitmap; // ARGB_8888 full-image or cropped-at-box? Full-res scaled mask at overlay size
        public boolean isMainSubject;
        public boolean selected;
    }

    public static final class PeopleScanResult {
        public boolean ok;
        public final List<DetectedPerson> people = new ArrayList<DetectedPerson>();
        public long elapsedMs;
        public String error;
    }

    public static final class SubjectResult {
        public boolean ok;
        public Bitmap subjectMask;
        public RectF personBoxImg;
        public RectF faceBoxImg;
        public long elapsedMs;
        public String error;
    }

    /**
     * Detects the primary person/subject in the photo (YOLOX-s + SlimSAM-77) and estimates
     * their facial region for Vivo-style Scene Swap ("Я в космосе!") and Face-Lock Style Makeover.
     */
    public static SubjectResult detectMainSubject(Context context, Bitmap bitmap, long bitmapKey) {
        SubjectResult out = new SubjectResult();
        long t0 = SystemClock.elapsedRealtime();
        PeopleScanResult pr = detectPassersBy(context, bitmap, bitmapKey);
        if (!pr.ok) {
            out.error = pr.error;
            return out;
        }
        if (pr.people.isEmpty()) {
            out.ok = true;
            out.elapsedMs = SystemClock.elapsedRealtime() - t0;
            return out;
        }
        DetectedPerson main = null;
        for (DetectedPerson dp : pr.people) {
            if (dp.isMainSubject) {
                main = dp;
                break;
            }
        }
        if (main == null) main = pr.people.get(0);

        for (DetectedPerson dp : pr.people) {
            if (dp != main && dp.maskBitmap != null && !dp.maskBitmap.isRecycled()) {
                dp.maskBitmap.recycle();
            }
        }
        out.subjectMask = main.maskBitmap;
        out.personBoxImg = new RectF(main.boxImg);

        float bw = main.boxImg.width();
        float bh = main.boxImg.height();
        float aspect = bh / Math.max(1f, bw);
        float faceH = (aspect < 1.65f)
                ? Math.min(bh * 0.43f, bw * 0.58f)
                : Math.min(bh * 0.27f, bw * 0.62f);
        float faceW = Math.min(bw * 0.48f, faceH * 0.84f);
        float cx = main.boxImg.centerX();
        float topY = main.boxImg.top + bh * (aspect < 1.65f ? 0.04f : 0.02f);

        // Refine horizontal head center from the upper silhouette band of subjectMask (handles outstretched arms!)
        if (main.maskBitmap != null && !main.maskBitmap.isRecycled()) {
            int mw = main.maskBitmap.getWidth();
            int mh = main.maskBitmap.getHeight();
            int yStart = Math.max(0, Math.round(topY));
            int yEnd = Math.min(mh, Math.round(topY + faceH * 0.85f));
            int xStart = Math.max(0, Math.round(main.boxImg.left));
            int xEnd = Math.min(mw, Math.round(main.boxImg.right));
            int step = Math.max(2, Math.min(mw, mh) / 240);
            long sumX = 0L, cnt = 0L;
            for (int y = yStart; y < yEnd; y += step) {
                for (int x = xStart; x < xEnd; x += step) {
                    if ((main.maskBitmap.getPixel(x, y) >>> 24) > 40) {
                        sumX += x;
                        cnt++;
                    }
                }
            }
            if (cnt >= 12) {
                cx = (float) sumX / (float) cnt;
            }
        }
        out.faceBoxImg = new RectF(
                Math.max(0f, cx - faceW * 0.5f),
                Math.max(0f, topY),
                Math.min(bitmap.getWidth(), cx + faceW * 0.5f),
                Math.min(bitmap.getHeight(), topY + faceH)
        );
        out.ok = true;
        out.elapsedMs = SystemClock.elapsedRealtime() - t0;
        return out;
    }

    private AiSmartSegmenter() {
    }

    public static void invalidateEmbeddingCache() {
        synchronized (LOCK) {
            cachedKey = -1L;
            cachedImgEmb = null;
            cachedPosEmb = null;
        }
    }

    public static void releaseAll() {
        synchronized (LOCK) {
            cachedKey = -1L;
            cachedImgEmb = null;
            cachedPosEmb = null;
            closeQuietly(samEncSession);
            closeQuietly(samDecSession);
            closeQuietly(yoloxSession);
            samEncSession = null;
            samDecSession = null;
            yoloxSession = null;
        }
    }

    private static void closeQuietly(OrtSession s) {
        if (s != null) {
            try { s.close(); } catch (Throwable ignored) {}
        }
    }

    private static OrtSession createFastSession(File modelFile, int threads) throws Exception {
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        try {
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            opts.setIntraOpNumThreads(threads);
            opts.setInterOpNumThreads(1);
            return env.createSession(modelFile.getAbsolutePath(), opts);
        } finally {
            opts.close();
        }
    }

    private static void ensureSamSessions(Context context) throws Exception {
        synchronized (LOCK) {
            if (samEncSession == null) {
                File f = AiModelManager.getModelFile(context, AiModelManager.MODEL_SAM_ENC);
                if (!f.exists() || f.length() != AiModelManager.MODEL_SAM_ENC.expectedSizeBytes) {
                    throw new IllegalStateException("Модель Умного выбора (Энкодер) не загружена");
                }
                int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
                samEncSession = createFastSession(f, threads);
            }
            if (samDecSession == null) {
                File f = AiModelManager.getModelFile(context, AiModelManager.MODEL_SAM_DEC);
                if (!f.exists() || f.length() != AiModelManager.MODEL_SAM_DEC.expectedSizeBytes) {
                    throw new IllegalStateException("Модель Умного выбора (Декодер) не загружена");
                }
                samDecSession = createFastSession(f, 2);
            }
        }
    }

    private static OrtSession ensureYoloxSession(Context context) throws Exception {
        synchronized (LOCK) {
            if (yoloxSession == null) {
                File f = AiModelManager.getModelFile(context, AiModelManager.MODEL_YOLOX);
                if (!f.exists() || f.length() != AiModelManager.MODEL_YOLOX.expectedSizeBytes) {
                    throw new IllegalStateException("Модель поиска прохожих (YOLOX) не загружена");
                }
                int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
                yoloxSession = createFastSession(f, threads);
            }
            return yoloxSession;
        }
    }

    /**
     * Precomputes and caches the SlimSAM-77 vision embedding for bitmapKey.
     * Safe to call in background right after opening/modifying a photo so taps are instant (~20ms).
     */
    public static void ensureImageEmbedded(Context context, Bitmap bitmap, long bitmapKey) throws Exception {
        if (bitmap == null) return;
        synchronized (LOCK) {
            if (cachedKey == bitmapKey && cachedImgEmb != null && cachedPosEmb != null
                    && cachedOrigW == bitmap.getWidth() && cachedOrigH == bitmap.getHeight()) {
                return;
            }
        }
        ensureSamSessions(context);

        int origW = bitmap.getWidth();
        int origH = bitmap.getHeight();
        float scale = (float) SAM_SIZE / (float) Math.max(origW, origH);
        int rw = Math.max(1, Math.min(SAM_SIZE, Math.round(origW * scale)));
        int rh = Math.max(1, Math.min(SAM_SIZE, Math.round(origH * scale)));

        Bitmap resized = Bitmap.createScaledBitmap(bitmap, rw, rh, true);
        int[] px = new int[rw * rh];
        resized.getPixels(px, 0, rw, 0, 0, rw, rh);
        resized.recycle();

        // Build [1, 3, 1024, 1024] ImageNet-normalized RGB, padded with 0.0f on bottom/right
        int plane = SAM_SIZE * SAM_SIZE;
        float[] input = new float[3 * plane]; // zero-initialized = exact 0.0f padding!
        int planeG = plane;
        int planeB = 2 * plane;

        float inv255 = 1.0f / 255.0f;
        float mR = IMAGENET_MEAN[0], mG = IMAGENET_MEAN[1], mB = IMAGENET_MEAN[2];
        float sR = 1.0f / IMAGENET_STD[0], sG = 1.0f / IMAGENET_STD[1], sB = 1.0f / IMAGENET_STD[2];

        for (int y = 0; y < rh; y++) {
            int srcRow = y * rw;
            int dstRow = y * SAM_SIZE;
            for (int x = 0; x < rw; x++) {
                int c = px[srcRow + x];
                int dIdx = dstRow + x;
                input[dIdx] = (((c >> 16) & 0xFF) * inv255 - mR) * sR;
                input[planeG + dIdx] = (((c >> 8) & 0xFF) * inv255 - mG) * sG;
                input[planeB + dIdx] = ((c & 0xFF) * inv255 - mB) * sB;
            }
        }

        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OnnxTensor pvTensor = null;
        OrtSession.Result res = null;
        try {
            pvTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), new long[]{1, 3, SAM_SIZE, SAM_SIZE});
            Map<String, OnnxTensor> inMap = new HashMap<String, OnnxTensor>(1);
            inMap.put("pixel_values", pvTensor);

            float[] embArr;
            float[] posArr;
            synchronized (LOCK) {
                OrtSession enc = samEncSession;
                if (enc == null) {
                    return;
                }
                res = enc.run(inMap);
                FloatBuffer embFb = ((OnnxTensor) res.get("image_embeddings").get()).getFloatBuffer();
                FloatBuffer posFb = ((OnnxTensor) res.get("image_positional_embeddings").get()).getFloatBuffer();
                embArr = new float[embFb.remaining()];
                posArr = new float[posFb.remaining()];
                embFb.get(embArr);
                posFb.get(posArr);
                res.close();
                res = null;

                cachedKey = bitmapKey;
                cachedOrigW = origW;
                cachedOrigH = origH;
                cachedResizedW = rw;
                cachedResizedH = rh;
                cachedScale = scale;
                cachedImgEmb = embArr;
                cachedPosEmb = posArr;
            }
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (pvTensor != null) try { pvTensor.close(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Single-tap Smart Object Selection (Vivo tap-to-select).
     */
    public static SegmentResult segmentTap(Context context, Bitmap bitmap, long bitmapKey, float imgX, float imgY) {
        return runSamDecoder(context, bitmap, bitmapKey,
                new float[]{imgX, imgY},
                new long[]{1L},
                true);
    }

    /**
     * Circle / Lasso / Scribble Smart Object Selection (Vivo circle-to-erase).
     * Automatically distinguishes between:
     * - Circling around an object -> SAM box prompt [topLeft(2), bottomRight(3)]
     * - Slashing / scribbling across an object -> multi-point prompt [p1(1), p2(1), p3(1)]
     */
    public static SegmentResult segmentStroke(
            Context context,
            Bitmap bitmap,
            long bitmapKey,
            List<float[]> strokePointsImg
    ) {
        if (strokePointsImg == null || strokePointsImg.isEmpty()) {
            SegmentResult r = new SegmentResult();
            r.error = "Пустой жест выделения";
            return r;
        }
        if (strokePointsImg.size() <= 3) {
            float[] p = strokePointsImg.get(strokePointsImg.size() / 2);
            return segmentTap(context, bitmap, bitmapKey, p[0], p[1]);
        }

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] pt : strokePointsImg) {
            if (pt[0] < minX) minX = pt[0];
            if (pt[0] > maxX) maxX = pt[0];
            if (pt[1] < minY) minY = pt[1];
            if (pt[1] > maxY) maxY = pt[1];
        }
        float bw = maxX - minX;
        float bh = maxY - minY;
        float diag = (float) Math.hypot(bw, bh);
        float minDim = Math.min(bitmap.getWidth(), bitmap.getHeight());

        // Very tiny drag -> treat as single tap
        if (diag < Math.max(18f, minDim * 0.025f)) {
            return segmentTap(context, bitmap, bitmapKey, (minX + maxX) * 0.5f, (minY + maxY) * 0.5f);
        }

        // Check if user circled around an object (closed or wide loop) vs thin line slash
        float[] first = strokePointsImg.get(0);
        float[] last = strokePointsImg.get(strokePointsImg.size() - 1);
        float endDist = (float) Math.hypot(first[0] - last[0], first[1] - last[1]);
        float aspect = Math.min(bw, bh) / Math.max(1f, Math.max(bw, bh));
        boolean looksLikeLoopOrBox = (aspect >= 0.30f && (endDist < diag * 0.65f || (bw > minDim * 0.08f && bh > minDim * 0.08f)));

        if (looksLikeLoopOrBox) {
            // SAM box prompt [topLeft (2), bottomRight (3)] — ultra-clean object isolation!
            return segmentBox(context, bitmap, bitmapKey, new RectF(minX, minY, maxX, maxY));
        } else {
            // Slash / scribble across object -> 3 positive points along stroke
            int n = strokePointsImg.size();
            float[] p1 = strokePointsImg.get(n / 5);
            float[] p2 = strokePointsImg.get(n / 2);
            float[] p3 = strokePointsImg.get((n * 4) / 5);
            return runSamDecoder(context, bitmap, bitmapKey,
                    new float[]{p1[0], p1[1], p2[0], p2[1], p3[0], p3[1]},
                    new long[]{1L, 1L, 1L},
                    true);
        }
    }

    /**
     * Exact SAM Box Prompt segmentation [topLeft(2), bottomRight(3)].
     */
    public static SegmentResult segmentBox(Context context, Bitmap bitmap, long bitmapKey, RectF boxImg) {
        float x1 = Math.max(0f, Math.min(bitmap.getWidth() - 1f, boxImg.left));
        float y1 = Math.max(0f, Math.min(bitmap.getHeight() - 1f, boxImg.top));
        float x2 = Math.max(x1 + 2f, Math.min(bitmap.getWidth() - 1f, boxImg.right));
        float y2 = Math.max(y1 + 2f, Math.min(bitmap.getHeight() - 1f, boxImg.bottom));
        return runSamDecoder(context, bitmap, bitmapKey,
                new float[]{x1, y1, x2, y2},
                new long[]{2L, 3L},
                false);
    }

    private static SegmentResult runSamDecoder(
            Context context,
            Bitmap bitmap,
            long bitmapKey,
            float[] coordsImgXY,
            long[] labels,
            boolean isPointPrompt
    ) {
        SegmentResult out = new SegmentResult();
        long t0 = SystemClock.elapsedRealtime();
        try {
            ensureImageEmbedded(context, bitmap, bitmapKey);

            float scale;
            int origW, origH, rw, rh;
            float[] emb, pos;
            OrtSession dec;
            synchronized (LOCK) {
                scale = cachedScale;
                origW = cachedOrigW;
                origH = cachedOrigH;
                rw = cachedResizedW;
                rh = cachedResizedH;
                emb = cachedImgEmb;
                pos = cachedPosEmb;
                dec = samDecSession;
            }

            int numPts = labels.length;
            float[] scaledPts = new float[numPts * 2];
            for (int i = 0; i < numPts; i++) {
                scaledPts[i * 2] = Math.max(0f, Math.min(rw - 1f, coordsImgXY[i * 2] * scale));
                scaledPts[i * 2 + 1] = Math.max(0f, Math.min(rh - 1f, coordsImgXY[i * 2 + 1] * scale));
            }

            OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
            OnnxTensor tPts = null, tLbl = null, tEmb = null, tPos = null;
            OrtSession.Result res = null;
            try {
                tPts = OnnxTensor.createTensor(env, FloatBuffer.wrap(scaledPts), new long[]{1, 1, numPts, 2});
                tLbl = OnnxTensor.createTensor(env, LongBuffer.wrap(labels), new long[]{1, 1, numPts});
                tEmb = OnnxTensor.createTensor(env, FloatBuffer.wrap(emb), new long[]{1, 256, 64, 64});
                tPos = OnnxTensor.createTensor(env, FloatBuffer.wrap(pos), new long[]{1, 256, 64, 64});

                Map<String, OnnxTensor> inMap = new HashMap<String, OnnxTensor>(4);
                inMap.put("input_points", tPts);
                inMap.put("input_labels", tLbl);
                inMap.put("image_embeddings", tEmb);
                inMap.put("image_positional_embeddings", tPos);

                float[] ious;
                float[] allMasks;
                synchronized (LOCK) {
                    OrtSession activeDec = samDecSession;
                    if (activeDec == null) {
                        out.error = "Сессия сегментации закрыта";
                        return out;
                    }
                    res = activeDec.run(inMap);

                    FloatBuffer iouFb = ((OnnxTensor) res.get("iou_scores").get()).getFloatBuffer();
                    ious = new float[iouFb.remaining()];
                    iouFb.get(ious);

                    FloatBuffer maskFb = ((OnnxTensor) res.get("pred_masks").get()).getFloatBuffer();
                    allMasks = new float[maskFb.remaining()];
                    maskFb.get(allMasks);
                    res.close();
                    res = null;
                }

                int validW256 = Math.max(1, Math.min(SAM_MASK_SIZE, Math.round(rw * (SAM_MASK_SIZE / (float) SAM_SIZE))));
                int validH256 = Math.max(1, Math.min(SAM_MASK_SIZE, Math.round(rh * (SAM_MASK_SIZE / (float) SAM_SIZE))));
                int maskPlane = SAM_MASK_SIZE * SAM_MASK_SIZE;

                // Pick best mask among the 3 SAM outputs:
                // For taps, avoid accidentally grabbing the entire background (>72% area) when a tighter object mask exists
                int bestIdx = 0;
                float bestScore = -999f;
                int totalValidPx = validW256 * validH256;
                for (int m = 0; m < Math.min(3, ious.length); m++) {
                    int offset = m * maskPlane;
                    int posCount = 0;
                    for (int y = 0; y < validH256; y++) {
                        int row = offset + y * SAM_MASK_SIZE;
                        for (int x = 0; x < validW256; x++) {
                            if (allMasks[row + x] > 0.0f) posCount++;
                        }
                    }
                    float areaFrac = posCount / (float) Math.max(1, totalValidPx);
                    float score = ious[m];
                    if (isPointPrompt && areaFrac > 0.72f) {
                        score -= 0.45f; // penalize whole-frame background grab on tap
                    }
                    if (posCount < 8) {
                        score -= 1.0f;
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        bestIdx = m;
                    }
                }

                // Extract validW256 x validH256 binary mask, fill any enclosed interior holes
                // (stickers, logos, text, sunglasses inside the tapped object), then upscale cleanly
                int offset = bestIdx * maskPlane;
                boolean[] binMask = new boolean[validW256 * validH256];
                int minX = validW256, minY = validH256, maxX = -1, maxY = -1;
                for (int y = 0; y < validH256; y++) {
                    int sRow = offset + y * SAM_MASK_SIZE;
                    int dRow = y * validW256;
                    for (int x = 0; x < validW256; x++) {
                        if (allMasks[sRow + x] > 0.0f) {
                            binMask[dRow + x] = true;
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }

                if (maxX < minX || maxY < minY) {
                    out.error = "Объект не распознан — попробуйте обвести точнее";
                    return out;
                }

                closeBinaryMask(binMask, validW256, validH256, 3);
                fillEnclosedMaskHoles(binMask, validW256, validH256);

                int[] smallPx = new int[validW256 * validH256];
                for (int i = 0; i < binMask.length; i++) {
                    if (binMask[i]) smallPx[i] = 0xFFFFFFFF;
                }

                Bitmap smallMask = Bitmap.createBitmap(validW256, validH256, Bitmap.Config.ARGB_8888);
                smallMask.setPixels(smallPx, 0, validW256, 0, 0, validW256, validH256);

                // Upscale with smooth bilinear filter & crisp threshold at target resolution
                Bitmap fullMask = Bitmap.createBitmap(origW, origH, Bitmap.Config.ARGB_8888);
                Canvas mc = new Canvas(fullMask);
                Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                mc.drawBitmap(smallMask, new Rect(0, 0, validW256, validH256), new Rect(0, 0, origW, origH), mp);
                smallMask.recycle();

                float sx = (float) origW / (float) validW256;
                float sy = (float) origH / (float) validH256;
                out.bounds = new Rect(
                        Math.max(0, Math.round(minX * sx)),
                        Math.max(0, Math.round(minY * sy)),
                        Math.min(origW, Math.round((maxX + 1) * sx)),
                        Math.min(origH, Math.round((maxY + 1) * sy))
                );
                out.maskBitmap = fullMask;
                out.iouScore = ious[bestIdx];
                out.ok = true;
                out.elapsedMs = SystemClock.elapsedRealtime() - t0;
                return out;
            } finally {
                if (res != null) try { res.close(); } catch (Throwable ignored) {}
                if (tPts != null) try { tPts.close(); } catch (Throwable ignored) {}
                if (tLbl != null) try { tLbl.close(); } catch (Throwable ignored) {}
                if (tEmb != null) try { tEmb.close(); } catch (Throwable ignored) {}
                if (tPos != null) try { tPos.close(); } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            out.error = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return out;
        }
    }

    /**
     * Vivo-style "Прохожие" (1-Tap Passers-by Detection + Exact SAM Silhouettes).
     * Runs YOLOX-s INT8 to find all people, runs SlimSAM Decoder on every person box,
     * automatically keeps the #1 central main subject unselected and selects all passers-by.
     */
    public static PeopleScanResult detectPassersBy(Context context, Bitmap bitmap, long bitmapKey) {
        PeopleScanResult result = new PeopleScanResult();
        long t0 = SystemClock.elapsedRealtime();
        try {
            OrtSession yolo = ensureYoloxSession(context);
            ensureImageEmbedded(context, bitmap, bitmapKey);

            int origW = bitmap.getWidth();
            int origH = bitmap.getHeight();
            float ratio = Math.min((float) YOLOX_SIZE / (float) origW, (float) YOLOX_SIZE / (float) origH);
            int rw = Math.max(1, Math.min(YOLOX_SIZE, Math.round(origW * ratio)));
            int rh = Math.max(1, Math.min(YOLOX_SIZE, Math.round(origH * ratio)));

            Bitmap resized = Bitmap.createScaledBitmap(bitmap, rw, rh, true);
            int[] px = new int[rw * rh];
            resized.getPixels(px, 0, rw, 0, 0, rw, rh);
            resized.recycle();

            // Exact OpenCV YOLOX preprocessing: BGR planar float32 in [0..255], padded with 114.0f
            int plane = YOLOX_SIZE * YOLOX_SIZE;
            float[] input = new float[3 * plane];
            for (int i = 0; i < input.length; i++) {
                input[i] = 114.0f;
            }
            int pG = plane;
            int pR = 2 * plane;
            for (int y = 0; y < rh; y++) {
                int sRow = y * rw;
                int dRow = y * YOLOX_SIZE;
                for (int x = 0; x < rw; x++) {
                    int c = px[sRow + x];
                    int d = dRow + x;
                    input[d] = (float) (c & 0xFF);            // B
                    input[pG + d] = (float) ((c >> 8) & 0xFF); // G
                    input[pR + d] = (float) ((c >> 16) & 0xFF); // R
                }
            }

            OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
            OnnxTensor inTensor = null;
            OrtSession.Result ortRes = null;
            List<float[]> personDetections = new ArrayList<float[]>(); // [x1, y1, x2, y2, score]
            try {
                inTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), new long[]{1, 3, YOLOX_SIZE, YOLOX_SIZE});
                Map<String, OnnxTensor> inMap = new HashMap<String, OnnxTensor>(1);
                inMap.put("images", inTensor);
                float[] raw;
                synchronized (LOCK) {
                    OrtSession activeYolo = yoloxSession;
                    if (activeYolo == null) {
                        result.error = "Сессия поиска прохожих закрыта";
                        return result;
                    }
                    ortRes = activeYolo.run(inMap);

                    FloatBuffer outFb = ((OnnxTensor) ortRes.get(0)).getFloatBuffer();
                    raw = new float[outFb.remaining()];
                    outFb.get(raw);
                    ortRes.close();
                    ortRes = null;
                }

                // Decode 8400 YOLOX anchors across strides [8, 16, 32]
                int[] strides = new int[]{8, 16, 32};
                int anchorIdx = 0;
                for (int stride : strides) {
                    int grid = YOLOX_SIZE / stride;
                    for (int gy = 0; gy < grid; gy++) {
                        for (int gx = 0; gx < grid; gx++) {
                            int base = anchorIdx * 85;
                            anchorIdx++;
                            if (base + 6 > raw.length) break;
                            float obj = raw[base + 4];
                            if (obj < 0.25f) continue;
                            float personCls = raw[base + 5]; // COCO class 0 = person
                            float score = obj * personCls;
                            if (score < 0.34f) continue;

                            float cx = (raw[base] + gx) * stride;
                            float cy = (raw[base + 1] + gy) * stride;
                            float bw = (float) Math.exp(raw[base + 2]) * stride;
                            float bh = (float) Math.exp(raw[base + 3]) * stride;

                            float x1 = Math.max(0f, (cx - bw * 0.5f) / ratio);
                            float y1 = Math.max(0f, (cy - bh * 0.5f) / ratio);
                            float x2 = Math.min(origW - 1f, (cx + bw * 0.5f) / ratio);
                            float y2 = Math.min(origH - 1f, (cy + bh * 0.5f) / ratio);
                            if ((x2 - x1) < 16f || (y2 - y1) < 24f) continue;
                            personDetections.add(new float[]{x1, y1, x2, y2, score});
                        }
                    }
                }
            } finally {
                if (ortRes != null) try { ortRes.close(); } catch (Throwable ignored) {}
                if (inTensor != null) try { inTensor.close(); } catch (Throwable ignored) {}
            }

            List<float[]> kept = nmsBoxes(personDetections, 0.45f, 12);
            if (kept.isEmpty()) {
                result.ok = true;
                result.elapsedMs = SystemClock.elapsedRealtime() - t0;
                return result;
            }

            // Score each detected person for "Main Subject" salience (size + center proximity)
            int mainIdx = -1;
            float bestSalience = -1f;
            float imgArea = (float) Math.max(1, origW * origH);
            if (kept.size() >= 2) {
                for (int i = 0; i < kept.size(); i++) {
                    float[] b = kept.get(i);
                    float areaFrac = ((b[2] - b[0]) * (b[3] - b[1])) / imgArea;
                    float dx = (((b[0] + b[2]) * 0.5f) / origW) - 0.5f;
                    float dy = (((b[1] + b[3]) * 0.5f) / origH) - 0.5f;
                    float centerWeight = Math.max(0.25f, 1.0f - (float) Math.hypot(dx, dy) * 1.15f);
                    float salience = areaFrac * centerWeight;
                    if (salience > bestSalience) {
                        bestSalience = salience;
                        mainIdx = i;
                    }
                }
            }

            // Segment exact silhouette of every detected person with SlimSAM Decoder (~20ms each!)
            for (int i = 0; i < kept.size(); i++) {
                float[] b = kept.get(i);
                RectF rf = new RectF(b[0], b[1], b[2], b[3]);
                SegmentResult seg = segmentBox(context, bitmap, bitmapKey, rf);
                if (!seg.ok || seg.maskBitmap == null) continue;

                DetectedPerson dp = new DetectedPerson();
                dp.id = i + 1;
                dp.boxImg = rf;
                dp.confidence = b[4];
                dp.maskBitmap = seg.maskBitmap;
                dp.isMainSubject = (i == mainIdx);
                // Main subject starts protected (unselected), background passers-by start selected!
                dp.selected = !dp.isMainSubject;
                result.people.add(dp);
            }

            result.ok = true;
            result.elapsedMs = SystemClock.elapsedRealtime() - t0;
            return result;
        } catch (Throwable t) {
            result.error = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return result;
        }
    }

    /**
     * 1 ms separable morphological closing (dilate then erode) on the 256x256 SAM mask:
     * bridges tiny open micro-gaps on beards, hair edges, or textured clothing before hole-filling.
     */
    private static void closeBinaryMask(boolean[] mask, int w, int h, int r) {
        if (r <= 0 || w <= 0 || h <= 0) return;
        int n = w * h;
        boolean[] tmp = new boolean[n];
        boolean[] dil = new boolean[n];
        // Dilate H -> V
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int cnt = 0;
            for (int x = 0; x < Math.min(w, r); x++) if (mask[row + x]) cnt++;
            for (int x = 0; x < w; x++) {
                if (x + r < w && mask[row + x + r]) cnt++;
                if (x - r - 1 >= 0 && mask[row + x - r - 1]) cnt--;
                tmp[row + x] = cnt > 0;
            }
        }
        for (int x = 0; x < w; x++) {
            int cnt = 0;
            for (int y = 0; y < Math.min(h, r); y++) if (tmp[y * w + x]) cnt++;
            for (int y = 0; y < h; y++) {
                if (y + r < h && tmp[(y + r) * w + x]) cnt++;
                if (y - r - 1 >= 0 && tmp[(y - r - 1) * w + x]) cnt--;
                dil[y * w + x] = cnt > 0;
            }
        }
        // Erode H -> V (inverted dilate)
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int zcnt = 0;
            for (int x = 0; x < Math.min(w, r); x++) if (!dil[row + x]) zcnt++;
            for (int x = 0; x < w; x++) {
                if (x + r < w && !dil[row + x + r]) zcnt++;
                if (x - r - 1 >= 0 && !dil[row + x - r - 1]) zcnt--;
                tmp[row + x] = (zcnt == 0);
            }
        }
        for (int x = 0; x < w; x++) {
            int zcnt = 0;
            for (int y = 0; y < Math.min(h, r); y++) if (!tmp[y * w + x]) zcnt++;
            for (int y = 0; y < h; y++) {
                if (y + r < h && !tmp[(y + r) * w + x]) zcnt++;
                if (y - r - 1 >= 0 && !tmp[(y - r - 1) * w + x]) zcnt--;
                mask[y * w + x] = (zcnt == 0);
            }
        }
    }

    /**
     * 1 ms BFS exterior flood-fill on the 256x256 SAM mask: fills any completely enclosed interior holes
     * (e.g., white labels/stickers on bins, logos on shirts, glasses/eyes) so LaMa & Ultra erase cleanly.
     */
    private static void fillEnclosedMaskHoles(boolean[] mask, int w, int h) {
        int total = w * h;
        if (total <= 0) return;
        boolean[] outside = new boolean[total];
        int[] queue = new int[total];
        int head = 0, tail = 0;

        for (int x = 0; x < w; x++) {
            int top = x;
            if (!mask[top] && !outside[top]) {
                outside[top] = true;
                queue[tail++] = top;
            }
            int bot = (h - 1) * w + x;
            if (!mask[bot] && !outside[bot]) {
                outside[bot] = true;
                queue[tail++] = bot;
            }
        }
        for (int y = 1; y < h - 1; y++) {
            int left = y * w;
            if (!mask[left] && !outside[left]) {
                outside[left] = true;
                queue[tail++] = left;
            }
            int right = y * w + (w - 1);
            if (!mask[right] && !outside[right]) {
                outside[right] = true;
                queue[tail++] = right;
            }
        }

        while (head < tail) {
            int idx = queue[head++];
            int x = idx % w;
            int y = idx / w;
            if (x > 0) {
                int n = idx - 1;
                if (!mask[n] && !outside[n]) { outside[n] = true; queue[tail++] = n; }
            }
            if (x + 1 < w) {
                int n = idx + 1;
                if (!mask[n] && !outside[n]) { outside[n] = true; queue[tail++] = n; }
            }
            if (y > 0) {
                int n = idx - w;
                if (!mask[n] && !outside[n]) { outside[n] = true; queue[tail++] = n; }
            }
            if (y + 1 < h) {
                int n = idx + w;
                if (!mask[n] && !outside[n]) { outside[n] = true; queue[tail++] = n; }
            }
        }

        for (int i = 0; i < total; i++) {
            if (!outside[i]) {
                mask[i] = true;
            }
        }
    }

    private static List<float[]> nmsBoxes(List<float[]> dets, float iouThresh, int maxCount) {
        Collections.sort(dets, new Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return Float.compare(b[4], a[4]);
            }
        });
        List<float[]> kept = new ArrayList<float[]>();
        for (float[] cand : dets) {
            boolean suppress = false;
            for (float[] k : kept) {
                if (computeIoU(cand, k) > iouThresh) {
                    suppress = true;
                    break;
                }
            }
            if (!suppress) {
                kept.add(cand);
                if (kept.size() >= maxCount) break;
            }
        }
        return kept;
    }

    private static float computeIoU(float[] a, float[] b) {
        float ix1 = Math.max(a[0], b[0]);
        float iy1 = Math.max(a[1], b[1]);
        float ix2 = Math.min(a[2], b[2]);
        float iy2 = Math.min(a[3], b[3]);
        float iw = Math.max(0f, ix2 - ix1);
        float ih = Math.max(0f, iy2 - iy1);
        float inter = iw * ih;
        if (inter <= 0f) return 0f;
        float areaA = Math.max(1f, (a[2] - a[0]) * (a[3] - a[1]));
        float areaB = Math.max(1f, (b[2] - b[0]) * (b[3] - b[1]));
        return inter / (areaA + areaB - inter);
    }
}
