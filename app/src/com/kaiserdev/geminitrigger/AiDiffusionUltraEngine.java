package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Flagship On-Device Generative Diffusion Inpainting Engine ("Ultra AI ✦", ~1.23 GB):
 *
 * Hybrid Pipeline (inspired by Vivo OriginOS AIGC Eraser & Photoshop Generative Remove):
 * 1. Optional LaMa FFC Pro pre-pass (~0.6s) establishes clean object-free background geometry.
 * 2. CLIP Text Encoder INT8 computes positive/negative clean-background embeddings ONCE
 *    and caches them to disk (ultra/clean_embeds.bin), consuming 0 MB RAM afterwards.
 * 3. VAE Encoder (FP32) encodes both the LaMa-cleaned base crop and masked original crop.
 * 4. Realistic Vision V5.1 Inpainting 9-Channel UNet (INT8 ONNX, FP32 conv_in) runs
 *    DPMSolver++ 2M (7 high-precision denoising steps with Smart Dynamic CFG) to synthesize
 *    photorealistic textures, lighting, foliage, architecture, and complex scenes from scratch.
 * 5. VAE Decoder (FP32) decodes back to 512x512 RGB, applies border luminance/color rim matching,
 *    and composites with ALPHA_8 Gaussian feathering onto the full-resolution original photo.
 */
public final class AiDiffusionUltraEngine {

    private static final int SIDE = 512;
    private static final int LATENT_SIDE = 64;
    private static final int LATENT_PLANE = LATENT_SIDE * LATENT_SIDE; // 4096
    private static final int LATENT_LEN = 4 * LATENT_PLANE;            // 16384
    private static final int SEQ_LEN = 77;
    private static final int EMBED_DIM = 768;
    private static final int EMBED_LEN = SEQ_LEN * EMBED_DIM;          // 59136
    private static final float VAE_SCALE = 0.18215f;

    // Exact CLIP vocab.json token IDs verified against latentdivergence/realvis51-inpaint-int8-onnx
    // Positive: "clean natural empty background, seamless realistic photo texture, matching lighting, sharp detailed photography"
    private static final long[] CLEAN_POS_IDS = new long[]{
            49406, 3772, 3288, 7893, 5994, 267, 29373, 16157, 1125, 16505,
            267, 11840, 5799, 267, 8157, 12609, 2108, 49407
    };
    // Negative: "person, people, human, object, text, logo, artifact, blurry, ugly, extra limbs, cartoon"
    private static final long[] CLEAN_NEG_IDS = new long[]{
            49406, 2533, 267, 1047, 267, 2751, 267, 14115, 267, 4160,
            267, 5750, 267, 37718, 267, 21977, 267, 8159, 267, 4231, 34886, 267, 7651, 49407
    };

    private static final String TAG = "AiDiffusionUltra";
    private static final Object LOCK = new Object();
    private static OrtSession unetSession;
    private static OrtSession textEncSession;
    private static OrtSession vaeEncSession;
    private static OrtSession vaeDecSession;
    private static float[] cachedPosEmbed;
    private static float[] cachedNegEmbed;
    private static String lastCustomPosPrompt;
    private static String lastCustomNegPrompt;
    private static float[] lastCustomPosEmbed;
    private static float[] lastCustomNegEmbed;

    // Precomputed SD 1.5 scaled-linear alpha_cumprod[0..999]
    private static final double[] ALPHA_BAR = buildAlphaBar();

    public interface ProgressListener {
        void onStage(String telemetryText, String hintText);
    }

    private AiDiffusionUltraEngine() {
    }

    private static double[] buildAlphaBar() {
        double[] ab = new double[1000];
        double sqrtStart = Math.sqrt(0.00085);
        double sqrtEnd = Math.sqrt(0.012);
        double prod = 1.0;
        for (int i = 0; i < 1000; i++) {
            double s = sqrtStart + (sqrtEnd - sqrtStart) * (i / 999.0);
            double beta = s * s;
            prod *= (1.0 - beta);
            ab[i] = prod;
        }
        return ab;
    }

    public static void releaseAll() {
        synchronized (LOCK) {
            if (unetSession != null) {
                try { unetSession.close(); } catch (Throwable ignored) {}
                unetSession = null;
            }
            if (textEncSession != null) {
                try { textEncSession.close(); } catch (Throwable ignored) {}
                textEncSession = null;
            }
            if (vaeEncSession != null) {
                try { vaeEncSession.close(); } catch (Throwable ignored) {}
                vaeEncSession = null;
            }
            if (vaeDecSession != null) {
                try { vaeDecSession.close(); } catch (Throwable ignored) {}
                vaeDecSession = null;
            }
            cachedPosEmbed = null;
            cachedNegEmbed = null;
            lastCustomPosPrompt = null;
            lastCustomNegPrompt = null;
            lastCustomPosEmbed = null;
            lastCustomNegEmbed = null;
        }
    }

    private static boolean isHighRamDevice(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                return mi.totalMem >= 10L * 1024L * 1024L * 1024L; // >= 10 GB RAM
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static OrtSession openSession(File modelFile, int threads) throws Exception {
        return openSession(modelFile, threads, false);
    }

    private static OrtSession openSession(File modelFile, int threads, boolean disableOpt) throws Exception {
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        try {
            opts.setOptimizationLevel(disableOpt
                    ? OrtSession.SessionOptions.OptLevel.NO_OPT
                    : OrtSession.SessionOptions.OptLevel.ALL_OPT);
            opts.setIntraOpNumThreads(threads);
            opts.setInterOpNumThreads(1);
            return env.createSession(modelFile.getAbsolutePath(), opts);
        } finally {
            opts.close();
        }
    }

    /**
     * Runs the Hybrid LaMa -> Realistic Vision 5.1 INT8 Generative Diffusion pipeline.
     */
    public static AiEraserEngine.EraseResult eraseUltra(
            Context context,
            Bitmap sourceBitmap,
            Bitmap maskBitmap,
            ProgressListener progress
    ) {
        AiEraserEngine.EraseResult out = new AiEraserEngine.EraseResult();
        long t0 = SystemClock.elapsedRealtime();

        if (!AiModelManager.isUltraReady(context)) {
            out.errorMessage = "Генеративный пакет Ultra AI (1.23 ГБ) не загружен";
            return out;
        }
        if (sourceBitmap == null || maskBitmap == null) {
            out.errorMessage = "Не выбрано изображение или область удаления";
            return out;
        }

        int imgW = sourceBitmap.getWidth();
        int imgH = sourceBitmap.getHeight();
        Bitmap workingMask = maskBitmap;
        boolean recycleWorkingMask = false;

        try {
            if (maskBitmap.getWidth() != imgW || maskBitmap.getHeight() != imgH) {
                workingMask = Bitmap.createScaledBitmap(maskBitmap, imgW, imgH, true);
                recycleWorkingMask = true;
            }

            Rect bbox = findOverallMaskBounds(workingMask, imgW, imgH);
            if (bbox == null) {
                out.errorMessage = "Выделите объект или проведите кистью по области удаления";
                return out;
            }

            boolean highRam = isHighRamDevice(context);
            int cores = Runtime.getRuntime().availableProcessors();
            int unetThreads = highRam ? Math.max(4, Math.min(6, cores - 2)) : Math.max(2, Math.min(4, cores / 2));

            // 1. Optional Stage 0: LaMa FFC Pro pre-pass builds clean object-free geometry first!
            Bitmap baseSource = sourceBitmap;
            boolean usedLamaBase = false;
            if (AiModelManager.isLamaReady(context)) {
                notifyStage(progress, "ULTRA 1/4 · БАЗА LaMa FFC...", "Строю чистую структуру фона (LaMa)...");
                AiEraserEngine.EraseResult lamaRes = AiEraserEngine.erase(context, sourceBitmap, workingMask, 0);
                if (lamaRes.ok && lamaRes.resultBitmap != null) {
                    baseSource = lamaRes.resultBitmap;
                    usedLamaBase = true;
                }
                if (!highRam) {
                    AiEraserEngine.releaseSession();
                }
            }

            // Free SlimSAM / YOLOX temporarily on <= 8 GB phones to guarantee zero OOM during 821 MB UNet
            if (!highRam) {
                AiSmartSegmenter.releaseAll();
            }

            // 2. Compute square 1:1 context crop (generous 2.4x framing around object)
            int span = Math.max(bbox.width(), bbox.height());
            int adaptiveDilate = Math.max(5, Math.min(18, Math.round(span * 0.028f)));
            int maxImgSide = Math.max(imgW, imgH);
            int cropSide = Math.round(span * 2.45f) + adaptiveDilate * 4;
            cropSide = Math.max(SIDE, Math.min(maxImgSide, cropSide));
            if (span > maxImgSide * 0.55f) {
                cropSide = maxImgSide;
            }
            int cropLeft = (cropSide <= imgW)
                    ? Math.max(0, Math.min(imgW - cropSide, bbox.centerX() - cropSide / 2))
                    : (imgW - cropSide) / 2;
            int cropTop = (cropSide <= imgH)
                    ? Math.max(0, Math.min(imgH - cropSide, bbox.centerY() - cropSide / 2))
                    : (imgH - cropSide) / 2;

            Bitmap origCrop512 = extractSquareClamped512(sourceBitmap, cropLeft, cropTop, cropSide);
            Bitmap initCrop512 = usedLamaBase
                    ? extractSquareClamped512(baseSource, cropLeft, cropTop, cropSide)
                    : origCrop512.copy(Bitmap.Config.ARGB_8888, false);
            Bitmap maskRaw512 = extractSquareMask512(workingMask, cropLeft, cropTop, cropSide);

            // Dilate mask cleanly at 512px to remove object shadows & halo edges
            byte[] dilatedMask512 = buildDilatedBinaryMask512(maskRaw512, adaptiveDilate, cropSide);
            maskRaw512.recycle();

            // 3. Stage 1: Load or compute cached CLIP embeddings (0 MB RAM after caching!)
            notifyStage(progress, "ULTRA 2/4 · CLIP + VAE...", "Кодирую сцену в латентное пространство...");
            long tStage2 = SystemClock.elapsedRealtime();
            ensureCleanEmbeddings(context);

            // 4. Stage 2: VAE Encode initCrop512 & masked origCrop512 (closes VAE immediately after!)
            // Note: initCrop512 is pixel-identical to origCrop512 outside the mask, so initLatent also serves
            // as origLatent outside mask64 — saving a full 3rd VAE Encoder pass (~33% faster!).
            int vaeThreads = highRam ? Math.min(6, unetThreads) : Math.min(4, unetThreads);
            float[] initLatent;
            float[] maskedLatent;
            float[] origLatent;
            {
                float[] initRgb = bitmapToMinusOneToOne(initCrop512, null);
                float[] maskedRgb = bitmapToMinusOneToOne(origCrop512, dilatedMask512);

                File vaeEncFile = AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_ENC);
                OrtSession vaeEnc = openSession(vaeEncFile, vaeThreads);
                try {
                    initLatent = encodeVaeLatent(vaeEnc, initRgb);
                    maskedLatent = encodeVaeLatent(vaeEnc, maskedRgb);
                    origLatent = initLatent;
                } finally {
                    try { vaeEnc.close(); } catch (Throwable ignored) {}
                }
            }
            initCrop512.recycle();
            Log.i(TAG, "Stage 2 (CLIP + 2x VAE Encode) completed in " + (SystemClock.elapsedRealtime() - tStage2) + " ms");

            // Downsample dilated 512x512 mask -> 64x64 float mask (max-pool 8x8 block so thin strokes never vanish)
            float[] mask64 = downsampleMaskTo64(dilatedMask512);

            // 5. Stage 3: Realistic Vision 5.1 INT8 9-channel UNet + DPMSolver++ 2M!
            // Hybrid LaMa-init starts at t=720 (7 crisp steps -> fast on X300 Ultra); pure start at t=960 (10 steps)
            int[] timesteps = usedLamaBase
                    ? new int[]{720, 610, 500, 390, 275, 160, 55}
                    : new int[]{960, 860, 760, 655, 550, 445, 340, 235, 130, 35};
            int numSteps = timesteps.length;

            OrtSession unet = ensureUnetSession(context, unetThreads, progress);

            // Initialize x_t0 = alpha(t0) * initLatent + sigma(t0) * GaussianNoise
            Random rng = new Random(SystemClock.elapsedRealtimeNanos() ^ (imgW * 31L + imgH));
            float[] noise = new float[LATENT_LEN];
            for (int i = 0; i < LATENT_LEN; i++) {
                noise[i] = (float) rng.nextGaussian();
            }

            double ab0 = ALPHA_BAR[timesteps[0]];
            float a0 = (float) Math.sqrt(ab0);
            float s0 = (float) Math.sqrt(1.0 - ab0);
            float[] x = new float[LATENT_LEN];
            for (int i = 0; i < LATENT_LEN; i++) {
                x[i] = a0 * initLatent[i] + s0 * noise[i];
            }

            float[] prevX0Pred = null;
            double prevLambda = 0.0;
            float[] unetInput = new float[9 * LATENT_PLANE];
            float cfgScale = 5.2f;

            for (int step = 0; step < numSteps; step++) {
                int t = timesteps[step];
                notifyStage(progress,
                        String.format("ULTRA 3/4 · ШАГ %d/%d", step + 1, numSteps),
                        "Диффузия Realistic Vision · шаг " + (step + 1) + " из " + numSteps + "...");

                // Assemble [1, 9, 64, 64] = [x(4), mask64(1), maskedLatent(4)]
                System.arraycopy(x, 0, unetInput, 0, LATENT_LEN);
                System.arraycopy(mask64, 0, unetInput, LATENT_LEN, LATENT_PLANE);
                System.arraycopy(maskedLatent, 0, unetInput, LATENT_LEN + LATENT_PLANE, LATENT_LEN);

                // Smart Dynamic CFG: full guidance on structure steps, 1x cond pass on final 2 texture steps
                boolean useCfg = (step < numSteps - 2);
                float[] eps;
                if (useCfg) {
                    float[] epsUncond = runUnetOnce(unet, unetInput, (float) t, cachedNegEmbed);
                    float[] epsCond = runUnetOnce(unet, unetInput, (float) t, cachedPosEmbed);
                    eps = new float[LATENT_LEN];
                    for (int i = 0; i < LATENT_LEN; i++) {
                        eps[i] = epsUncond[i] + cfgScale * (epsCond[i] - epsUncond[i]);
                    }
                } else {
                    eps = runUnetOnce(unet, unetInput, (float) t, cachedPosEmbed);
                }

                // DPMSolver++ 2M step
                double abT = ALPHA_BAR[t];
                double alphaT = Math.sqrt(abT);
                double sigmaT = Math.sqrt(1.0 - abT);
                double lambdaT = Math.log(alphaT / sigmaT);

                float[] x0Pred = new float[LATENT_LEN];
                for (int i = 0; i < LATENT_LEN; i++) {
                    double v = (x[i] - sigmaT * eps[i]) / alphaT;
                    if (v > 4.5) v = 4.5;
                    else if (v < -4.5) v = -4.5;
                    x0Pred[i] = (float) v;
                }

                if (step == numSteps - 1) {
                    // Final step: land cleanly on predicted denoised latent x0
                    for (int i = 0; i < LATENT_LEN; i++) {
                        int spatial = i % LATENT_PLANE;
                        x[i] = (mask64[spatial] > 0.5f) ? x0Pred[i] : origLatent[i];
                    }
                } else {
                    int tNext = timesteps[step + 1];
                    double abNext = ALPHA_BAR[tNext];
                    double alphaNext = Math.sqrt(abNext);
                    double sigmaNext = Math.sqrt(1.0 - abNext);
                    double lambdaNext = Math.log(alphaNext / sigmaNext);
                    double h = lambdaNext - lambdaT;
                    double sigRatio = sigmaNext / sigmaT;
                    double expNegHMinus1 = Math.expm1(-h); // exp(-h) - 1

                    boolean secondOrder = (prevX0Pred != null && step > 0);
                    double r = secondOrder ? ((lambdaT - prevLambda) / Math.max(1e-6, h)) : 1.0;
                    double c0 = secondOrder ? (1.0 + 0.5 / r) : 1.0;
                    double c1 = secondOrder ? (-0.5 / r) : 0.0;

                    for (int i = 0; i < LATENT_LEN; i++) {
                        double d = secondOrder ? (c0 * x0Pred[i] + c1 * prevX0Pred[i]) : x0Pred[i];
                        double xNext = sigRatio * x[i] - alphaNext * expNegHMinus1 * d;
                        // Keep unmasked regions softly anchored to true noisy original latent
                        int spatial = i % LATENT_PLANE;
                        if (mask64[spatial] < 0.5f) {
                            double origNoisy = alphaNext * origLatent[i] + sigmaNext * noise[i];
                            xNext = 0.75 * origNoisy + 0.25 * xNext;
                        }
                        x[i] = (float) xNext;
                    }
                    prevX0Pred = x0Pred;
                    prevLambda = lambdaT;
                }
            }

            if (!highRam) {
                releaseAll();
            }

            // 6. Stage 4: VAE Decode latent -> photorealistic 512x512 RGB
            notifyStage(progress, "ULTRA 4/4 · ФИНАЛЬНАЯ СБОРКА...", "Декодирую фото и свожу границы...");
            long tStage4 = SystemClock.elapsedRealtime();
            Bitmap decoded512;
            {
                File vaeDecFile = AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_DEC);
                OrtSession vaeDec = openSession(vaeDecFile, vaeThreads);
                try {
                    decoded512 = decodeVaeLatent(vaeDec, x);
                } finally {
                    try { vaeDec.close(); } catch (Throwable ignored) {}
                }
            }
            Log.i(TAG, "Stage 4 (VAE Decode) completed in " + (SystemClock.elapsedRealtime() - tStage4) + " ms");

            // Gentle rim color/exposure matching so decoded patch matches original photo white balance seamlessly
            matchBorderColorInPlace(origCrop512, decoded512, dilatedMask512);
            origCrop512.recycle();

            // Build full-resolution result: start from sourceBitmap (untouched pixels stay 100% native!)
            Bitmap finalResult = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true);
            Bitmap maskVis512 = binaryToMaskBitmap512(dilatedMask512);
            compositeFeatheredBack(finalResult, decoded512, maskVis512, cropLeft, cropTop, cropSide);
            decoded512.recycle();
            maskVis512.recycle();
            if (usedLamaBase && baseSource != sourceBitmap && !baseSource.isRecycled()) {
                baseSource.recycle();
            }

            out.ok = true;
            out.resultBitmap = finalResult;
            out.clusterCount = 1;
            out.elapsedMs = SystemClock.elapsedRealtime() - t0;
            Log.i(TAG, "Ultra AI eraseUltra SUCCEEDED in " + out.elapsedMs + " ms!");
            return out;
        } catch (Throwable t) {
            Log.e(TAG, "Ultra AI eraseUltra FAILED: " + t.getMessage(), t);
            out.errorMessage = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return out;
        } finally {
            if (recycleWorkingMask && workingMask != null) {
                workingMask.recycle();
            }
        }
    }

    private static OrtSession ensureUnetSession(Context context, int threads, ProgressListener progress) throws Exception {
        synchronized (LOCK) {
            if (unetSession != null) {
                return unetSession;
            }
            OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
            if (OnnxUnetCompatPatcher.needsFirstTimePatch(context)) {
                notifyStage(progress, "ULTRA 3/4 · ОПТИМИЗАЦИЯ ARM64...", "Первичная оптимизация весов UNet (1 раз)...");
            }
            long tPrep = SystemClock.elapsedRealtime();
            OnnxUnetCompatPatcher.PreparedUnet prep = OnnxUnetCompatPatcher.prepareCompatibleUnet(context, env);
            Log.i(TAG, "Prepared UNet (" + prep.modeTag + ") in " + (SystemClock.elapsedRealtime() - tPrep) + " ms");

            notifyStage(progress, "ULTRA 3/4 · ЗАГРУЗКА UNET...", "Загружаю генеративную нейросеть (860 МБ)...");
            long tLoad = SystemClock.elapsedRealtime();
            unetSession = openSession(prep.modelFile, threads, prep.disableGraphOpt);
            Log.i(TAG, "Loaded UNet session in " + (SystemClock.elapsedRealtime() - tLoad) + " ms");
            return unetSession;
        }
    }

    private static void ensureCleanEmbeddings(Context context) throws Exception {
        synchronized (LOCK) {
            if (cachedPosEmbed != null && cachedNegEmbed != null) {
                return;
            }
        }
        File cacheFile = new File(AiModelManager.getModelsDir(context), "ultra/clean_embeds.bin");
        long expectedBytes = (long) (EMBED_LEN * 2) * 4L;
        if (cacheFile.exists() && cacheFile.length() == expectedBytes) {
            float[] pos = new float[EMBED_LEN];
            float[] neg = new float[EMBED_LEN];
            DataInputStream dis = new DataInputStream(new FileInputStream(cacheFile));
            try {
                for (int i = 0; i < EMBED_LEN; i++) pos[i] = dis.readFloat();
                for (int i = 0; i < EMBED_LEN; i++) neg[i] = dis.readFloat();
            } finally {
                dis.close();
            }
            synchronized (LOCK) {
                cachedPosEmbed = pos;
                cachedNegEmbed = neg;
            }
            return;
        }

        // Compute once via CLIP Text Encoder INT8 and cache to disk!
        File textFile = AiModelManager.getModelFile(context, AiModelManager.ULTRA_TEXT_ONNX);
        OrtSession textSess = openSession(textFile, 2);
        float[] pos;
        float[] neg;
        try {
            pos = encodeClipTokens(textSess, CLEAN_POS_IDS);
            neg = encodeClipTokens(textSess, CLEAN_NEG_IDS);
        } finally {
            try { textSess.close(); } catch (Throwable ignored) {}
        }

        try {
            File parent = cacheFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            DataOutputStream dos = new DataOutputStream(new FileOutputStream(cacheFile));
            try {
                for (int i = 0; i < EMBED_LEN; i++) dos.writeFloat(pos[i]);
                for (int i = 0; i < EMBED_LEN; i++) dos.writeFloat(neg[i]);
                dos.flush();
            } finally {
                dos.close();
            }
        } catch (Throwable ignored) {
        }

        synchronized (LOCK) {
            cachedPosEmbed = pos;
            cachedNegEmbed = neg;
        }
    }

    private static float[] encodeClipTokens(OrtSession textSess, long[] tokens) throws Exception {
        long[] padded = new long[SEQ_LEN];
        for (int i = 0; i < SEQ_LEN; i++) {
            padded[i] = (i < tokens.length) ? tokens[i] : 49407L;
        }
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OnnxTensor inT = null;
        OrtSession.Result res = null;
        try {
            inT = OnnxTensor.createTensor(env, LongBuffer.wrap(padded), new long[]{1, SEQ_LEN});
            Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(1);
            String inName = textSess.getInputNames().iterator().next();
            map.put(inName, inT);
            res = textSess.run(map);
            FloatBuffer fb = ((OnnxTensor) res.get(0)).getFloatBuffer();
            float[] arr = new float[EMBED_LEN];
            fb.get(arr);
            return arr;
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (inT != null) try { inT.close(); } catch (Throwable ignored) {}
        }
    }

    private static float[] encodeVaeLatent(OrtSession vaeEnc, float[] rgbNchw) throws Exception {
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OnnxTensor inT = null;
        OrtSession.Result res = null;
        try {
            inT = OnnxTensor.createTensor(env, FloatBuffer.wrap(rgbNchw), new long[]{1, 3, SIDE, SIDE});
            Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(1);
            String inName = vaeEnc.getInputNames().iterator().next();
            map.put(inName, inT);
            res = vaeEnc.run(map);
            FloatBuffer fb = ((OnnxTensor) res.get(0)).getFloatBuffer();
            int rem = fb.remaining();
            float[] latent = new float[LATENT_LEN];
            if (rem >= LATENT_LEN) {
                // If VAE outputs 8-ch moments (mean + logvar), first 4 channels = mean!
                fb.get(latent, 0, LATENT_LEN);
            }
            for (int i = 0; i < LATENT_LEN; i++) {
                latent[i] *= VAE_SCALE;
            }
            return latent;
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (inT != null) try { inT.close(); } catch (Throwable ignored) {}
        }
    }

    private static float[] runUnetOnce(OrtSession unet, float[] sample9Ch, float timestep, float[] textEmbed) throws Exception {
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OnnxTensor tSample = null, tStep = null, tEmb = null;
        OrtSession.Result res = null;
        try {
            tSample = OnnxTensor.createTensor(env, FloatBuffer.wrap(sample9Ch), new long[]{1, 9, LATENT_SIDE, LATENT_SIDE});
            // rv51_unet.onnx expects 0-D scalar FLOAT32 [] for timestep!
            tStep = OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[]{timestep}), new long[]{});
            tEmb = OnnxTensor.createTensor(env, FloatBuffer.wrap(textEmbed), new long[]{1, SEQ_LEN, EMBED_DIM});

            Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(3);
            map.put("sample", tSample);
            map.put("timestep", tStep);
            map.put("encoder_hidden_states", tEmb);

            res = unet.run(map);
            FloatBuffer fb = ((OnnxTensor) res.get(0)).getFloatBuffer();
            float[] eps = new float[LATENT_LEN];
            fb.get(eps);
            return eps;
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (tSample != null) try { tSample.close(); } catch (Throwable ignored) {}
            if (tStep != null) try { tStep.close(); } catch (Throwable ignored) {}
            if (tEmb != null) try { tEmb.close(); } catch (Throwable ignored) {}
        }
    }

    private static Bitmap decodeVaeLatent(OrtSession vaeDec, float[] scaledLatent) throws Exception {
        float[] unscaled = new float[LATENT_LEN];
        float invScale = 1.0f / VAE_SCALE;
        for (int i = 0; i < LATENT_LEN; i++) {
            unscaled[i] = scaledLatent[i] * invScale;
        }
        OrtEnvironment env = AiEraserEngine.getOrCreateEnv();
        OnnxTensor inT = null;
        OrtSession.Result res = null;
        try {
            inT = OnnxTensor.createTensor(env, FloatBuffer.wrap(unscaled), new long[]{1, 4, LATENT_SIDE, LATENT_SIDE});
            Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(1);
            String inName = vaeDec.getInputNames().iterator().next();
            map.put(inName, inT);
            res = vaeDec.run(map);
            FloatBuffer fb = ((OnnxTensor) res.get(0)).getFloatBuffer();
            int hw = SIDE * SIDE;
            float[] outData = new float[3 * hw];
            fb.get(outData);

            int[] px = new int[hw];
            for (int i = 0; i < hw; i++) {
                int r = clamp255(Math.round((outData[i] * 0.5f + 0.5f) * 255.0f));
                int g = clamp255(Math.round((outData[hw + i] * 0.5f + 0.5f) * 255.0f));
                int b = clamp255(Math.round((outData[2 * hw + i] * 0.5f + 0.5f) * 255.0f));
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            Bitmap bmp = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
            bmp.setPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
            return bmp;
        } finally {
            if (res != null) try { res.close(); } catch (Throwable ignored) {}
            if (inT != null) try { inT.close(); } catch (Throwable ignored) {}
        }
    }

    private static float[] bitmapToMinusOneToOne(Bitmap bmp512, byte[] zeroWhereMask) {
        int hw = SIDE * SIDE;
        int[] px = new int[hw];
        bmp512.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
        float[] out = new float[3 * hw];
        for (int i = 0; i < hw; i++) {
            if (zeroWhereMask != null && zeroWhereMask[i] != 0) {
                // Masked area = 0.0 in [-1, 1] space (standard SD inpaint convention)
                continue;
            }
            int c = px[i];
            out[i] = ((c >> 16) & 0xFF) / 127.5f - 1.0f;
            out[hw + i] = ((c >> 8) & 0xFF) / 127.5f - 1.0f;
            out[2 * hw + i] = (c & 0xFF) / 127.5f - 1.0f;
        }
        return out;
    }

    private static float[] downsampleMaskTo64(byte[] mask512) {
        float[] m64 = new float[LATENT_PLANE];
        for (int ly = 0; ly < LATENT_SIDE; ly++) {
            for (int lx = 0; lx < LATENT_SIDE; lx++) {
                boolean hit = false;
                int sy0 = ly * 8;
                int sx0 = lx * 8;
                outer:
                for (int dy = 0; dy < 8; dy++) {
                    int row = (sy0 + dy) * SIDE + sx0;
                    for (int dx = 0; dx < 8; dx++) {
                        if (mask512[row + dx] != 0) {
                            hit = true;
                            break outer;
                        }
                    }
                }
                m64[ly * LATENT_SIDE + lx] = hit ? 1.0f : 0.0f;
            }
        }
        return m64;
    }

    private static float[] downsampleMaskTo64Average(byte[] mask512) {
        float[] m64 = new float[LATENT_PLANE];
        for (int ly = 0; ly < LATENT_SIDE; ly++) {
            for (int lx = 0; lx < LATENT_SIDE; lx++) {
                int ones = 0;
                int sy0 = ly * 8;
                int sx0 = lx * 8;
                for (int dy = 0; dy < 8; dy++) {
                    int row = (sy0 + dy) * SIDE + sx0;
                    for (int dx = 0; dx < 8; dx++) {
                        if (mask512[row + dx] != 0) ones++;
                    }
                }
                m64[ly * LATENT_SIDE + lx] = (ones >= 32) ? 1.0f : 0.0f;
            }
        }
        return m64;
    }

    /**
     * Subtle border rim exposure/color matching between original photo and VAE decoded patch.
     */
    private static void matchBorderColorInPlace(Bitmap orig512, Bitmap decoded512, byte[] mask512) {
        int hw = SIDE * SIDE;
        int[] origPx = new int[hw];
        int[] decPx = new int[hw];
        orig512.getPixels(origPx, 0, SIDE, 0, 0, SIDE, SIDE);
        decoded512.getPixels(decPx, 0, SIDE, 0, 0, SIDE, SIDE);

        byte[] outerBand = dilateBinaryBox(mask512, SIDE, SIDE, 6);
        long sumDr = 0, sumDg = 0, sumDb = 0, cnt = 0;
        for (int i = 0; i < hw; i++) {
            if (outerBand[i] != 0 && mask512[i] == 0) {
                int o = origPx[i];
                int d = decPx[i];
                sumDr += ((o >> 16) & 0xFF) - ((d >> 16) & 0xFF);
                sumDg += ((o >> 8) & 0xFF) - ((d >> 8) & 0xFF);
                sumDb += (o & 0xFF) - (d & 0xFF);
                cnt++;
            }
        }
        if (cnt < 32) return;
        int dr = Math.max(-14, Math.min(14, (int) (sumDr / cnt)));
        int dg = Math.max(-14, Math.min(14, (int) (sumDg / cnt)));
        int db = Math.max(-14, Math.min(14, (int) (sumDb / cnt)));
        if (dr == 0 && dg == 0 && db == 0) return;

        for (int i = 0; i < hw; i++) {
            if (mask512[i] != 0) {
                int c = decPx[i];
                int r = clamp255(((c >> 16) & 0xFF) + dr);
                int g = clamp255(((c >> 8) & 0xFF) + dg);
                int b = clamp255((c & 0xFF) + db);
                decPx[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        decoded512.setPixels(decPx, 0, SIDE, 0, 0, SIDE, SIDE);
    }

    private static byte[] buildDilatedBinaryMask512(Bitmap maskRaw512, int adaptiveDilate, int cropSide) {
        int hw = SIDE * SIDE;
        int[] px = new int[hw];
        maskRaw512.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
        byte[] bin = new byte[hw];
        for (int i = 0; i < hw; i++) {
            bin[i] = ((px[i] >>> 24) > 22) ? (byte) 1 : (byte) 0;
        }
        int rad = Math.max(3, Math.min(8, Math.round(adaptiveDilate * (float) SIDE / (float) cropSide) + 2));
        return dilateBinaryBox(bin, SIDE, SIDE, rad);
    }

    private static Bitmap binaryToMaskBitmap512(byte[] bin) {
        int hw = SIDE * SIDE;
        int[] px = new int[hw];
        for (int i = 0; i < hw; i++) {
            px[i] = (bin[i] != 0) ? 0xFFFFFFFF : 0x00000000;
        }
        Bitmap b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        b.setPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
        return b;
    }

    private static Bitmap extractSquareClamped512(Bitmap src, int cropLeft, int cropTop, int cropSide) {
        int imgW = src.getWidth();
        int imgH = src.getHeight();
        Bitmap out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (cropLeft >= 0 && cropTop >= 0 && cropLeft + cropSide <= imgW && cropTop + cropSide <= imgH) {
            c.drawBitmap(src,
                    new Rect(cropLeft, cropTop, cropLeft + cropSide, cropTop + cropSide),
                    new Rect(0, 0, SIDE, SIDE), p);
            return out;
        }
        int vx1 = Math.max(0, cropLeft);
        int vy1 = Math.max(0, cropTop);
        int vx2 = Math.min(imgW, cropLeft + cropSide);
        int vy2 = Math.min(imgH, cropTop + cropSide);
        float s = (float) SIDE / (float) cropSide;
        int dx1 = Math.round((vx1 - cropLeft) * s);
        int dy1 = Math.round((vy1 - cropTop) * s);
        int dx2 = Math.round((vx2 - cropLeft) * s);
        int dy2 = Math.round((vy2 - cropTop) * s);
        if (dx1 > 0) c.drawBitmap(src, new Rect(vx1, vy1, Math.min(imgW, vx1 + 2), vy2), new Rect(0, dy1, dx1, dy2), p);
        if (dx2 < SIDE) c.drawBitmap(src, new Rect(Math.max(0, vx2 - 2), vy1, vx2, vy2), new Rect(dx2, dy1, SIDE, dy2), p);
        if (dy1 > 0) c.drawBitmap(src, new Rect(vx1, vy1, vx2, Math.min(imgH, vy1 + 2)), new Rect(dx1, 0, dx2, dy1), p);
        if (dy2 < SIDE) c.drawBitmap(src, new Rect(vx1, Math.max(0, vy2 - 2), vx2, vy2), new Rect(dx1, dy2, dx2, SIDE), p);
        c.drawBitmap(src, new Rect(vx1, vy1, vx2, vy2), new Rect(dx1, dy1, dx2, dy2), p);
        return out;
    }

    private static Bitmap extractSquareMask512(Bitmap fullMask, int cropLeft, int cropTop, int cropSide) {
        int imgW = fullMask.getWidth();
        int imgH = fullMask.getHeight();
        Bitmap out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        int vx1 = Math.max(0, cropLeft);
        int vy1 = Math.max(0, cropTop);
        int vx2 = Math.min(imgW, cropLeft + cropSide);
        int vy2 = Math.min(imgH, cropTop + cropSide);
        if (vx2 <= vx1 || vy2 <= vy1) return out;
        float s = (float) SIDE / (float) cropSide;
        int dx1 = Math.round((vx1 - cropLeft) * s);
        int dy1 = Math.round((vy1 - cropTop) * s);
        int dx2 = Math.round((vx2 - cropLeft) * s);
        int dy2 = Math.round((vy2 - cropTop) * s);
        c.drawBitmap(fullMask, new Rect(vx1, vy1, vx2, vy2), new Rect(dx1, dy1, dx2, dy2), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static void compositeFeatheredBack(
            Bitmap fullTarget,
            Bitmap decoded512,
            Bitmap maskVis512,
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
        if (vx2 <= vx1 || vy2 <= vy1) return;

        float s = (float) SIDE / (float) cropSide;
        int sx1 = Math.max(0, Math.min(SIDE - 1, Math.round((vx1 - cropLeft) * s)));
        int sy1 = Math.max(0, Math.min(SIDE - 1, Math.round((vy1 - cropTop) * s)));
        int sx2 = Math.max(sx1 + 1, Math.min(SIDE, Math.round((vx2 - cropLeft) * s)));
        int sy2 = Math.max(sy1 + 1, Math.min(SIDE, Math.round((vy2 - cropTop) * s)));

        Bitmap softMask = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Bitmap alpha8 = maskVis512.extractAlpha();
        try {
            Canvas mc = new Canvas(softMask);
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setColor(Color.WHITE);
            bp.setMaskFilter(new BlurMaskFilter(6.5f, BlurMaskFilter.Blur.NORMAL));
            mc.drawBitmap(alpha8, 0f, 0f, bp);
        } finally {
            alpha8.recycle();
        }

        Bitmap patch = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        try {
            Canvas pc = new Canvas(patch);
            pc.drawBitmap(decoded512, 0f, 0f, null);
            Paint xp = new Paint(Paint.ANTI_ALIAS_FLAG);
            xp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            pc.drawBitmap(softMask, 0f, 0f, xp);

            Canvas tc = new Canvas(fullTarget);
            tc.drawBitmap(patch, new Rect(sx1, sy1, sx2, sy2), new Rect(vx1, vy1, vx2, vy2),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        } finally {
            softMask.recycle();
            patch.recycle();
        }
    }

    private static Rect findOverallMaskBounds(Bitmap mask, int imgW, int imgH) {
        int grid = 256;
        float sc = Math.min(1f, (float) grid / (float) Math.max(imgW, imgH));
        int gw = Math.max(16, Math.round(imgW * sc));
        int gh = Math.max(16, Math.round(imgH * sc));
        Bitmap small = Bitmap.createScaledBitmap(mask, gw, gh, false);
        int[] px = new int[gw * gh];
        small.getPixels(px, 0, gw, 0, 0, gw, gh);
        small.recycle();
        int minX = gw, minY = gh, maxX = -1, maxY = -1;
        for (int y = 0; y < gh; y++) {
            int row = y * gw;
            for (int x = 0; x < gw; x++) {
                if ((px[row + x] >>> 24) > 20) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) return null;
        return new Rect(
                Math.max(0, Math.round(minX / sc) - 4),
                Math.max(0, Math.round(minY / sc) - 4),
                Math.min(imgW, Math.round((maxX + 1) / sc) + 4),
                Math.min(imgH, Math.round((maxY + 1) / sc) + 4)
        );
    }

    private static byte[] dilateBinaryBox(byte[] src, int w, int h, int radius) {
        if (radius <= 0) return src;
        byte[] tmp = new byte[w * h];
        byte[] dst = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sum = 0;
            for (int x = 0; x < Math.min(w, radius); x++) sum += src[row + x];
            for (int x = 0; x < w; x++) {
                int add = x + radius;
                if (add < w) sum += src[row + add];
                int rem = x - radius - 1;
                if (rem >= 0) sum -= src[row + rem];
                tmp[row + x] = (sum > 0) ? (byte) 1 : (byte) 0;
            }
        }
        for (int x = 0; x < w; x++) {
            int sum = 0;
            for (int y = 0; y < Math.min(h, radius); y++) sum += tmp[y * w + x];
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

    // ==================== GENERATIVE AI STUDIO MODES (SCENE / REPLACE / STYLE) ====================

    /**
     * Unified On-Device Generative AI Studio Pipeline (uses the SAME 1.23 GB Realistic Vision 5.1 INT8
     * already downloaded on device — 0 extra MB download, 100% offline!).
     */
    public static AiEraserEngine.EraseResult generateStudio(
            Context context,
            Bitmap sourceBitmap,
            Bitmap maskBitmap,
            int studioMode,
            String enPosPrompt,
            String enNegPrompt,
            float strength,
            boolean preserveFace,
            RectF faceBoxImg,
            ProgressListener progress
    ) {
        AiEraserEngine.EraseResult out = new AiEraserEngine.EraseResult();
        long t0 = SystemClock.elapsedRealtime();

        if (!AiModelManager.isUltraReady(context)) {
            out.errorMessage = "Для AI-Студии (Фон / Замена / Образ) скачайте пакет Ultra AI (1.23 ГБ)";
            return out;
        }
        if (sourceBitmap == null) {
            out.errorMessage = "Сначала выберите фотографию";
            return out;
        }

        int imgW = sourceBitmap.getWidth();
        int imgH = sourceBitmap.getHeight();
        Bitmap workingMask = maskBitmap;
        boolean recycleWorkingMask = false;

        try {
            if (workingMask != null && (workingMask.getWidth() != imgW || workingMask.getHeight() != imgH)) {
                workingMask = Bitmap.createScaledBitmap(workingMask, imgW, imgH, true);
                recycleWorkingMask = true;
            }

            boolean highRam = isHighRamDevice(context);
            int cores = Runtime.getRuntime().availableProcessors();
            int unetThreads = highRam ? Math.max(4, Math.min(6, cores - 2)) : Math.max(2, Math.min(4, cores / 2));
            int vaeThreads = highRam ? Math.min(6, unetThreads) : Math.min(4, unetThreads);

            if (!highRam) {
                AiEraserEngine.releaseSession();
                AiSmartSegmenter.releaseAll();
            }

            // Stage 1: Encode custom prompt via real 49,408-token CLIP BPE + Text Encoder INT8
            notifyStage(progress, "STUDIO 1/4 · АНАЛИЗ ПРОМПТА...", "Кодирую описание сцены (CLIP)...");
            long tClip = SystemClock.elapsedRealtime();
            float[][] embeds = encodeCustomPromptPair(context, enPosPrompt, enNegPrompt, highRam);
            float[] posEmbed = embeds[0];
            float[] negEmbed = embeds[1];
            Log.i(TAG, "Studio Stage 1 (CLIP BPE) in " + (SystemClock.elapsedRealtime() - tClip) + " ms");

            int cropSide;
            int cropLeft;
            int cropTop;
            byte[] genMask512;
            Bitmap subjectKeepMaskFull = null;

            if (studioMode == AiPromptPresets.STUDIO_REPLACE) {
                if (workingMask == null) {
                    out.errorMessage = "Выделите объект, одежду или область для замены";
                    return out;
                }
                Rect bbox = findOverallMaskBounds(workingMask, imgW, imgH);
                if (bbox == null) {
                    out.errorMessage = "Выделите область на фото для замены";
                    return out;
                }
                int span = Math.max(bbox.width(), bbox.height());
                int adaptiveDilate = Math.max(5, Math.min(18, Math.round(span * 0.03f)));
                int maxImgSide = Math.max(imgW, imgH);
                cropSide = Math.round(span * 2.35f) + adaptiveDilate * 4;
                cropSide = Math.max(SIDE, Math.min(maxImgSide, cropSide));
                if (span > maxImgSide * 0.55f) cropSide = maxImgSide;
                cropLeft = (cropSide <= imgW)
                        ? Math.max(0, Math.min(imgW - cropSide, bbox.centerX() - cropSide / 2))
                        : (imgW - cropSide) / 2;
                cropTop = (cropSide <= imgH)
                        ? Math.max(0, Math.min(imgH - cropSide, bbox.centerY() - cropSide / 2))
                        : (imgH - cropSide) / 2;

                Bitmap maskRaw512 = extractSquareMask512(workingMask, cropLeft, cropTop, cropSide);
                genMask512 = buildDilatedBinaryMask512(maskRaw512, adaptiveDilate, cropSide);
                maskRaw512.recycle();
            } else {
                // Full-frame 1:1 aspect-preserved square framing (zero face squishing!)
                cropSide = Math.max(imgW, imgH);
                cropLeft = (imgW - cropSide) / 2;
                cropTop = (imgH - cropSide) / 2;

                if (studioMode == AiPromptPresets.STUDIO_SCENE) {
                    if (workingMask == null) {
                        out.errorMessage = "Выделите человека или объект, который нужно оставить";
                        return out;
                    }
                    subjectKeepMaskFull = workingMask;
                    Bitmap subjRaw512 = extractSquareMask512(workingMask, cropLeft, cropTop, cropSide);
                    int hw = SIDE * SIDE;
                    int[] px = new int[hw];
                    subjRaw512.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
                    subjRaw512.recycle();

                    byte[] rawBg = new byte[hw];
                    int keepCount = 0;
                    for (int i = 0; i < hw; i++) {
                        if ((px[i] >>> 24) > 32) {
                            rawBg[i] = 0;
                            keepCount++;
                        } else {
                            rawBg[i] = 1;
                        }
                    }
                    if (keepCount < 64) {
                        out.errorMessage = "Не удалось выделить объект на фото — выделите его тапом или кистью";
                        return out;
                    }
                    genMask512 = dilateBinaryBox(rawBg, SIDE, SIDE, 2);
                } else {
                    // STUDIO_STYLE: full-photo transformation (optionally protecting face oval!)
                    int hw = SIDE * SIDE;
                    genMask512 = new byte[hw];
                    for (int i = 0; i < hw; i++) genMask512[i] = 1;

                    if (preserveFace && faceBoxImg != null && faceBoxImg.width() > 8f && faceBoxImg.height() > 8f) {
                        float s = (float) SIDE / (float) cropSide;
                        float cx = (faceBoxImg.centerX() - cropLeft) * s;
                        float cy = (faceBoxImg.centerY() - cropTop) * s;
                        float rx = Math.max(14f, faceBoxImg.width() * 0.50f * s);
                        float ry = Math.max(16f, faceBoxImg.height() * 0.52f * s);
                        for (int y = 0; y < SIDE; y++) {
                            float dy = (y - cy) / ry;
                            float dy2 = dy * dy;
                            if (dy2 > 1.0f) continue;
                            int row = y * SIDE;
                            for (int x = 0; x < SIDE; x++) {
                                float dx = (x - cx) / rx;
                                if (dx * dx + dy2 <= 1.0f) {
                                    genMask512[row + x] = 0;
                                }
                            }
                        }
                    }
                }
            }

            Bitmap origCrop512 = extractSquareClamped512(sourceBitmap, cropLeft, cropTop, cropSide);

            // Stage 2: VAE Encode (in-distribution masked_image_latent for SD1.5 Inpainting 9-ch UNet!)
            notifyStage(progress, "STUDIO 2/4 · КОДИРОВАНИЕ СЦЕНЫ...", "Перевожу фото в латентное пространство...");
            long tVaeE = SystemClock.elapsedRealtime();
            float[] origLatent;
            float[] maskedLatent;
            {
                OrtSession vaeEnc = obtainVaeEncSession(context, vaeThreads, highRam);
                try {
                    if (studioMode == AiPromptPresets.STUDIO_STYLE) {
                        float[] origRgb = bitmapToMinusOneToOne(origCrop512, null);
                        origLatent = encodeVaeLatent(vaeEnc, origRgb);
                        float[] maskedRgb = bitmapToMinusOneToOne(origCrop512, genMask512);
                        maskedLatent = encodeVaeLatent(vaeEnc, maskedRgb);
                    } else {
                        float[] maskedRgb = bitmapToMinusOneToOne(origCrop512, genMask512);
                        maskedLatent = encodeVaeLatent(vaeEnc, maskedRgb);
                        origLatent = maskedLatent;
                    }
                } finally {
                    if (!highRam) {
                        try { vaeEnc.close(); } catch (Throwable ignored) {}
                    }
                }
            }
            Log.i(TAG, "Studio Stage 2 (VAE Encode) in " + (SystemClock.elapsedRealtime() - tVaeE) + " ms");

            float[] mask64 = (studioMode == AiPromptPresets.STUDIO_STYLE)
                    ? downsampleMaskTo64Average(genMask512)
                    : downsampleMaskTo64(genMask512);

            int[] timesteps;
            float cfgScale;
            boolean pureNoiseInit;
            if (studioMode == AiPromptPresets.STUDIO_STYLE) {
                float clampedStr = Math.max(0.36f, Math.min(0.86f, strength));
                int tStart = Math.max(360, Math.min(960, Math.round(clampedStr * 980f)));
                int steps = 7;
                timesteps = new int[steps];
                for (int i = 0; i < steps; i++) {
                    float frac = i / (float) (steps - 1);
                    timesteps[i] = Math.max(35, Math.round(tStart * (1.0f - frac) + 35f * frac));
                }
                cfgScale = 7.4f;
                pureNoiseInit = false;
            } else if (studioMode == AiPromptPresets.STUDIO_SCENE) {
                // Start at t=960 (2x more numerically stable than t=999 for large 75% background masks)
                timesteps = new int[]{960, 845, 725, 600, 470, 340, 200, 50};
                cfgScale = 7.5f;
                pureNoiseInit = true;
            } else {
                timesteps = new int[]{999, 860, 720, 580, 440, 300, 165, 35};
                cfgScale = 7.6f;
                pureNoiseInit = true;
            }
            int numSteps = timesteps.length;

            OrtSession unet = ensureUnetSession(context, unetThreads, progress);

            Random rng = new Random(SystemClock.elapsedRealtimeNanos() ^ (imgW * 37L + imgH * 13L));
            float[] noise = new float[LATENT_LEN];
            for (int i = 0; i < LATENT_LEN; i++) {
                noise[i] = (float) rng.nextGaussian();
            }

            float[] x = new float[LATENT_LEN];
            if (pureNoiseInit) {
                System.arraycopy(noise, 0, x, 0, LATENT_LEN);
            } else {
                double ab0 = ALPHA_BAR[timesteps[0]];
                float a0 = (float) Math.sqrt(ab0);
                float s0 = (float) Math.sqrt(1.0 - ab0);
                for (int i = 0; i < LATENT_LEN; i++) {
                    x[i] = a0 * origLatent[i] + s0 * noise[i];
                }
            }

            float[] prevX0Pred = null;
            double prevLambda = 0.0;
            float[] unetInput = new float[9 * LATENT_PLANE];

            for (int step = 0; step < numSteps; step++) {
                int t = timesteps[step];
                notifyStage(progress,
                        String.format("STUDIO 3/4 · ШАГ %d/%d", step + 1, numSteps),
                        "Генерирую сцену (Realistic Vision) · шаг " + (step + 1) + " из " + numSteps + "...");

                System.arraycopy(x, 0, unetInput, 0, LATENT_LEN);
                System.arraycopy(mask64, 0, unetInput, LATENT_LEN, LATENT_PLANE);
                System.arraycopy(maskedLatent, 0, unetInput, LATENT_LEN + LATENT_PLANE, LATENT_LEN);

                boolean useCfg = (step < numSteps - 2);
                float[] eps;
                if (useCfg) {
                    float[] epsUncond = runUnetOnce(unet, unetInput, (float) t, negEmbed);
                    float[] epsCond = runUnetOnce(unet, unetInput, (float) t, posEmbed);
                    eps = new float[LATENT_LEN];
                    for (int i = 0; i < LATENT_LEN; i++) {
                        eps[i] = epsUncond[i] + cfgScale * (epsCond[i] - epsUncond[i]);
                    }
                } else {
                    eps = runUnetOnce(unet, unetInput, (float) t, posEmbed);
                }

                double abT = ALPHA_BAR[t];
                double alphaT = Math.sqrt(abT);
                double sigmaT = Math.sqrt(1.0 - abT);
                double lambdaT = Math.log(alphaT / sigmaT);

                float[] x0Pred = new float[LATENT_LEN];
                for (int i = 0; i < LATENT_LEN; i++) {
                    double v = (x[i] - sigmaT * eps[i]) / alphaT;
                    if (v > 4.6) v = 4.6;
                    else if (v < -4.6) v = -4.6;
                    x0Pred[i] = (float) v;
                }

                if (step == numSteps - 1) {
                    for (int i = 0; i < LATENT_LEN; i++) {
                        int spatial = i % LATENT_PLANE;
                        if (mask64[spatial] < 0.5f && studioMode != AiPromptPresets.STUDIO_STYLE) {
                            x[i] = origLatent[i];
                        } else {
                            x[i] = x0Pred[i];
                        }
                    }
                } else {
                    int tNext = timesteps[step + 1];
                    double abNext = ALPHA_BAR[tNext];
                    double alphaNext = Math.sqrt(abNext);
                    double sigmaNext = Math.sqrt(1.0 - abNext);
                    double lambdaNext = Math.log(alphaNext / sigmaNext);
                    double h = lambdaNext - lambdaT;
                    double sigRatio = sigmaNext / sigmaT;
                    double expNegHMinus1 = Math.expm1(-h);

                    boolean secondOrder = (prevX0Pred != null && step > 0);
                    double r = secondOrder ? ((lambdaT - prevLambda) / Math.max(1e-6, h)) : 1.0;
                    double c0 = secondOrder ? (1.0 + 0.5 / r) : 1.0;
                    double c1 = secondOrder ? (-0.5 / r) : 0.0;

                    for (int i = 0; i < LATENT_LEN; i++) {
                        double d = secondOrder ? (c0 * x0Pred[i] + c1 * prevX0Pred[i]) : x0Pred[i];
                        double xNext = sigRatio * x[i] - alphaNext * expNegHMinus1 * d;
                        int spatial = i % LATENT_PLANE;
                        if (mask64[spatial] < 0.5f) {
                            double origNoisy = alphaNext * origLatent[i] + sigmaNext * noise[i];
                            double anchor = (studioMode == AiPromptPresets.STUDIO_STYLE) ? 0.55 : 0.80;
                            xNext = anchor * origNoisy + (1.0 - anchor) * xNext;
                        }
                        x[i] = (float) xNext;
                    }
                    prevX0Pred = x0Pred;
                    prevLambda = lambdaT;
                }
            }

            if (!highRam) {
                releaseAll();
            }

            notifyStage(progress, "STUDIO 4/4 · СБОРКА И СВЕТ...", "Декодирую сцену и свожу освещение...");
            long tVaeD = SystemClock.elapsedRealtime();
            Bitmap decoded512;
            {
                OrtSession vaeDec = obtainVaeDecSession(context, vaeThreads, highRam);
                try {
                    decoded512 = decodeVaeLatent(vaeDec, x);
                } finally {
                    if (!highRam) {
                        try { vaeDec.close(); } catch (Throwable ignored) {}
                    }
                }
            }
            Log.i(TAG, "Studio Stage 4 (VAE Decode) in " + (SystemClock.elapsedRealtime() - tVaeD) + " ms");

            // Diagnostic telemetry: verify decoded512 pixel range & non-zero variance
            {
                int pA = decoded512.getPixel(32, 32);
                int pB = decoded512.getPixel(256, 64);
                int pC = decoded512.getPixel(480, 256);
                Log.i(TAG, String.format("Decoded512 probe: (32,32)=#%08X (256,64)=#%08X (480,256)=#%08X crop=(%d,%d,%d)",
                        pA, pB, pC, cropLeft, cropTop, cropSide));
            }

            Bitmap finalResult;
            if (studioMode == AiPromptPresets.STUDIO_REPLACE) {
                matchBorderColorInPlace(origCrop512, decoded512, genMask512);
                finalResult = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true);
                Bitmap maskVis512 = binaryToMaskBitmap512(genMask512);
                compositeFeatheredBack(finalResult, decoded512, maskVis512, cropLeft, cropTop, cropSide);
                maskVis512.recycle();
            } else if (studioMode == AiPromptPresets.STUDIO_SCENE) {
                finalResult = extractDecodedFullRes(decoded512, imgW, imgH, cropLeft, cropTop, cropSide);
                Log.i(TAG, String.format("SceneFull pre-composite (16,16)=#%08X (%d,%d)=#%08X",
                        finalResult.getPixel(16, 16), imgW / 2, 32, finalResult.getPixel(imgW / 2, 32)));
                compositeHarmonizedSubjectOnScene(finalResult, sourceBitmap, subjectKeepMaskFull, decoded512, genMask512);
                Log.i(TAG, String.format("SceneFull post-composite (16,16)=#%08X (%d,%d)=#%08X",
                        finalResult.getPixel(16, 16), imgW / 2, 32, finalResult.getPixel(imgW / 2, 32)));
            } else {
                finalResult = extractDecodedFullRes(decoded512, imgW, imgH, cropLeft, cropTop, cropSide);
                if (preserveFace && faceBoxImg != null && faceBoxImg.width() > 8f && faceBoxImg.height() > 8f) {
                    compositeHarmonizedFaceOval(finalResult, sourceBitmap, faceBoxImg, decoded512);
                }
            }

            origCrop512.recycle();
            decoded512.recycle();

            out.ok = true;
            out.resultBitmap = finalResult;
            out.clusterCount = 1;
            out.elapsedMs = SystemClock.elapsedRealtime() - t0;
            Log.i(TAG, "Studio generateStudio(mode=" + studioMode + ") SUCCEEDED in " + out.elapsedMs + " ms!");
            return out;
        } catch (Throwable t) {
            Log.e(TAG, "Studio generateStudio FAILED: " + t.getMessage(), t);
            out.errorMessage = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return out;
        } finally {
            if (recycleWorkingMask && workingMask != null) {
                workingMask.recycle();
            }
        }
    }

    private static OrtSession obtainVaeEncSession(Context context, int threads, boolean cache) throws Exception {
        if (!cache) {
            return openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_ENC), threads);
        }
        synchronized (LOCK) {
            if (vaeEncSession == null) {
                vaeEncSession = openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_ENC), threads);
            }
            return vaeEncSession;
        }
    }

    private static OrtSession obtainVaeDecSession(Context context, int threads, boolean cache) throws Exception {
        if (!cache) {
            return openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_DEC), threads);
        }
        synchronized (LOCK) {
            if (vaeDecSession == null) {
                vaeDecSession = openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_VAE_DEC), threads);
            }
            return vaeDecSession;
        }
    }

    private static float[][] encodeCustomPromptPair(
            Context context, String posPrompt, String negPrompt, boolean cacheSession
    ) throws Exception {
        String pKey = posPrompt != null ? posPrompt.trim() : "";
        String nKey = negPrompt != null ? negPrompt.trim() : "";
        synchronized (LOCK) {
            if (pKey.equals(lastCustomPosPrompt) && nKey.equals(lastCustomNegPrompt)
                    && lastCustomPosEmbed != null && lastCustomNegEmbed != null) {
                return new float[][]{lastCustomPosEmbed, lastCustomNegEmbed};
            }
        }

        long[] posIds = ClipBpeTokenizer.tokenizeTo77(context, pKey);
        long[] negIds = ClipBpeTokenizer.tokenizeTo77(context, nKey);

        OrtSession textSess;
        boolean closeAfter = !cacheSession;
        if (cacheSession) {
            synchronized (LOCK) {
                if (textEncSession == null) {
                    textEncSession = openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_TEXT_ONNX), 4);
                }
                textSess = textEncSession;
            }
        } else {
            textSess = openSession(AiModelManager.getModelFile(context, AiModelManager.ULTRA_TEXT_ONNX), 2);
        }

        float[] pos;
        float[] neg;
        try {
            pos = encodeClipTokens(textSess, posIds);
            neg = encodeClipTokens(textSess, negIds);
        } finally {
            if (closeAfter) {
                try { textSess.close(); } catch (Throwable ignored) {}
            }
        }

        synchronized (LOCK) {
            lastCustomPosPrompt = pKey;
            lastCustomNegPrompt = nKey;
            lastCustomPosEmbed = pos;
            lastCustomNegEmbed = neg;
        }
        return new float[][]{pos, neg};
    }

    private static Bitmap extractDecodedFullRes(
            Bitmap decoded512, int imgW, int imgH, int cropLeft, int cropTop, int cropSide
    ) {
        float s = (float) SIDE / (float) cropSide;
        int sx1 = Math.max(0, Math.min(SIDE - 1, Math.round((0 - cropLeft) * s)));
        int sy1 = Math.max(0, Math.min(SIDE - 1, Math.round((0 - cropTop) * s)));
        int sx2 = Math.max(sx1 + 1, Math.min(SIDE, Math.round((imgW - cropLeft) * s)));
        int sy2 = Math.max(sy1 + 1, Math.min(SIDE, Math.round((imgH - cropTop) * s)));

        Bitmap out = Bitmap.createBitmap(imgW, imgH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(decoded512, new Rect(sx1, sy1, sx2, sy2), new Rect(0, 0, imgW, imgH), p);
        return out;
    }

    private static void compositeHarmonizedSubjectOnScene(
            Bitmap sceneFull,
            Bitmap origFull,
            Bitmap subjectMaskFull,
            Bitmap decoded512,
            byte[] bgMask512
    ) {
        if (subjectMaskFull == null) return;
        int imgW = sceneFull.getWidth();
        int imgH = sceneFull.getHeight();

        int hw = SIDE * SIDE;
        int[] dPx = new int[hw];
        decoded512.getPixels(dPx, 0, SIDE, 0, 0, SIDE, SIDE);
        long sr = 0, sg = 0, sb = 0, cnt = 0;
        for (int i = 0; i < hw; i += 2) {
            if (bgMask512[i] != 0) {
                int c = dPx[i];
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
                cnt++;
            }
        }
        int bgR = cnt > 0 ? (int) (sr / cnt) : 128;
        int bgG = cnt > 0 ? (int) (sg / cnt) : 128;
        int bgB = cnt > 0 ? (int) (sb / cnt) : 128;

        float featherPx = Math.max(2.0f, Math.min(4.8f, Math.max(imgW, imgH) * 0.0024f));
        Bitmap softSubjMask = Bitmap.createBitmap(imgW, imgH, Bitmap.Config.ARGB_8888);
        Bitmap alpha8 = subjectMaskFull.extractAlpha();
        try {
            Canvas mc = new Canvas(softSubjMask);
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            bp.setColor(Color.WHITE);
            bp.setMaskFilter(new BlurMaskFilter(featherPx, BlurMaskFilter.Blur.NORMAL));
            mc.drawBitmap(alpha8, 0f, 0f, bp);
        } finally {
            alpha8.recycle();
        }

        // Deterministic pure-integer opaque ARGB compositing (zero PorterDuff/Skia alpha surprises!)
        int total = imgW * imgH;
        int[] scPx = new int[total];
        int[] orPx = new int[total];
        int[] mPx = new int[total];
        sceneFull.getPixels(scPx, 0, imgW, 0, 0, imgW, imgH);
        origFull.getPixels(orPx, 0, imgW, 0, 0, imgW, imgH);
        softSubjMask.getPixels(mPx, 0, imgW, 0, 0, imgW, imgH);
        softSubjMask.recycle();

        final int tintW = 34; // ~13.3% ambient color bounce from generated scene onto subject
        final int invTintW = 255 - tintW;
        for (int i = 0; i < total; i++) {
            int a = (mPx[i] >>> 24);
            int sp = scPx[i];
            if (a <= 2) {
                scPx[i] = 0xFF000000 | (sp & 0x00FFFFFF);
                continue;
            }
            int op = orPx[i];
            int orR = (((op >> 16) & 0xFF) * invTintW + bgR * tintW) / 255;
            int orG = (((op >> 8) & 0xFF) * invTintW + bgG * tintW) / 255;
            int orB = ((op & 0xFF) * invTintW + bgB * tintW) / 255;
            if (a >= 253) {
                scPx[i] = 0xFF000000 | (orR << 16) | (orG << 8) | orB;
            } else {
                int invA = 255 - a;
                int r = (orR * a + ((sp >> 16) & 0xFF) * invA) / 255;
                int g = (orG * a + ((sp >> 8) & 0xFF) * invA) / 255;
                int b = (orB * a + (sp & 0xFF) * invA) / 255;
                scPx[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        sceneFull.setPixels(scPx, 0, imgW, 0, 0, imgW, imgH);
    }

    private static void compositeHarmonizedFaceOval(
            Bitmap styledFull,
            Bitmap origFull,
            RectF faceBoxImg,
            Bitmap decoded512
    ) {
        int imgW = styledFull.getWidth();
        int imgH = styledFull.getHeight();
        int hw = SIDE * SIDE;
        int[] dPx = new int[hw];
        decoded512.getPixels(dPx, 0, SIDE, 0, 0, SIDE, SIDE);
        long sr = 0, sg = 0, sb = 0, cnt = 0;
        for (int i = 0; i < hw; i += 4) {
            int c = dPx[i];
            sr += (c >> 16) & 0xFF;
            sg += (c >> 8) & 0xFF;
            sb += c & 0xFF;
            cnt++;
        }
        int bgR = cnt > 0 ? (int) (sr / cnt) : 128;
        int bgG = cnt > 0 ? (int) (sg / cnt) : 128;
        int bgB = cnt > 0 ? (int) (sb / cnt) : 128;

        int pad = Math.round(Math.max(faceBoxImg.width(), faceBoxImg.height()) * 0.45f);
        int x1 = Math.max(0, Math.round(faceBoxImg.left) - pad);
        int y1 = Math.max(0, Math.round(faceBoxImg.top) - pad);
        int x2 = Math.min(imgW, Math.round(faceBoxImg.right) + pad);
        int y2 = Math.min(imgH, Math.round(faceBoxImg.bottom) + pad);
        int bw = x2 - x1;
        int bh = y2 - y1;
        if (bw < 16 || bh < 16) return;

        Bitmap facePatch = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Bitmap ovalMask = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        try {
            Canvas fc = new Canvas(facePatch);
            fc.drawBitmap(origFull, new Rect(x1, y1, x2, y2), new Rect(0, 0, bw, bh),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            Paint tintP = new Paint(Paint.ANTI_ALIAS_FLAG);
            tintP.setColor((40 << 24) | (bgR << 16) | (bgG << 8) | bgB);
            tintP.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            fc.drawRect(0, 0, bw, bh, tintP);

            Canvas mc = new Canvas(ovalMask);
            Paint op = new Paint(Paint.ANTI_ALIAS_FLAG);
            op.setColor(0xDCFFFFFF);
            float blur = Math.max(10f, Math.min(bw, bh) * 0.16f);
            op.setMaskFilter(new BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL));
            RectF inner = new RectF(
                    faceBoxImg.left - x1 + faceBoxImg.width() * 0.08f,
                    faceBoxImg.top - y1 + faceBoxImg.height() * 0.06f,
                    faceBoxImg.right - x1 - faceBoxImg.width() * 0.08f,
                    faceBoxImg.bottom - y1 - faceBoxImg.height() * 0.06f
            );
            mc.drawOval(inner, op);

            Paint xp = new Paint(Paint.ANTI_ALIAS_FLAG);
            xp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            fc.drawBitmap(ovalMask, 0f, 0f, xp);

            Canvas outC = new Canvas(styledFull);
            outC.drawBitmap(facePatch, x1, y1, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        } finally {
            facePatch.recycle();
            ovalMask.recycle();
        }
    }

    private static void notifyStage(ProgressListener l, String telemetry, String hint) {
        if (l != null) l.onStage(telemetry, hint);
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
