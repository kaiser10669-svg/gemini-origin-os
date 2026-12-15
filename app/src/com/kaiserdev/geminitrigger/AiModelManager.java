package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Dual-Tier On-Device AI Eraser Model Suite Manager (100% Offline after download):
 *
 * TIER 1 — Smart Pro Suite (~110.1 MB, Apache 2.0):
 *   - LaMa FFC Pro (88.3 MB) — fast structural inpainting (~0.7s)
 *   - SlimSAM-77 Encoder (8.5 MB) + Decoder (4.7 MB) — Vivo-style tap & circle object selection (~20ms)
 *   - YOLOX-s INT8 (8.7 MB) — 1-tap passers-by detection
 *
 * TIER 2 — Generative Ultra Diffusion Pack (~1.23 GB, Realistic Vision 5.1 Inpainting INT8):
 *   - UNet 9-channel INT8 (1.8 MB graph + 821.1 MB external weights)
 *   - VAE Encoder FP32 (130.4 MB) + VAE Decoder FP32 (188.9 MB)
 *   - CLIP Text Encoder INT8 (0.4 MB graph + 117.7 MB external weights)
 *
 * Supports HTTP Range resumable downloads (critical for 821 MB weights on mobile Wi-Fi),
 * primary kaistudio.ru/dl/ hosting + automatic HuggingFace mirror fallback, and strict SHA-256 checks.
 */
public final class AiModelManager {

    public static final class ModelSpec {
        public final String id;
        public final String displayName;
        public final String relativePath; // relative inside files/ai_models/
        public final long expectedSizeBytes;
        public final String expectedSha256;
        public final String[] urls;

        ModelSpec(String id, String displayName, String relativePath, long expectedSizeBytes, String expectedSha256, String[] urls) {
            this.id = id;
            this.displayName = displayName;
            this.relativePath = relativePath;
            this.expectedSizeBytes = expectedSizeBytes;
            this.expectedSha256 = expectedSha256;
            this.urls = urls;
        }
    }

    // ==================== TIER 1: SMART PRO SUITE (110.1 MB, Apache 2.0) ====================

    static final ModelSpec SPEECH_RU = new ModelSpec(
            "speech_ru", "GigaAM v3 · русский", "gigaam-v3-int8.onnx", 224893668L,
            "784d77aaa7a0899a247e72c71d667792087ee4dec985db1f57961767a5f6014f",
            new String[]{"https://huggingface.co/nocmt/GigaAM-v3-E2E-CTC-int8-ONNX/resolve/main/model.int8.onnx"});

    static void downloadSpeech(Context context, DownloadCallback cb) {
        downloadGroupAsync(context, new ModelSpec[]{SPEECH_RU}, SPEECH_RU.expectedSizeBytes,
                "Модель русского языка готова", false, false, cb);
    }

    public static final ModelSpec MODEL_LAMA = new ModelSpec(
            "lama_pro",
            "LaMa FFC Pro",
            "kaiser_lama_pro_2025.onnx",
            92591623L,
            "7df918ac3921d3daf0aae1d219776cf0dc4e4935f035af81841b40adcf74fdf2",
            new String[]{
                    "https://kaistudio.ru/dl/kaiser_lama_pro_2025.onnx",
                    "https://kaistudio.ru/api/license/download_model.php?model=lama_pro",
                    "https://huggingface.co/opencv/inpainting_lama/resolve/main/inpainting_lama_2025jan.onnx"
            }
    );

    public static final ModelSpec MODEL_SAM_ENC = new ModelSpec(
            "slimsam_enc",
            "Умный выбор (Энкодер)",
            "kaiser_slimsam_enc_q.onnx",
            8882165L,
            "cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971",
            new String[]{
                    "https://kaistudio.ru/dl/kaiser_slimsam_enc_q.onnx",
                    "https://kaistudio.ru/api/license/download_model.php?model=slimsam_enc",
                    "https://huggingface.co/Xenova/slimsam-77-uniform/resolve/main/onnx/vision_encoder_quantized.onnx"
            }
    );

    public static final ModelSpec MODEL_SAM_DEC = new ModelSpec(
            "slimsam_dec",
            "Умный выбор (Декодер)",
            "kaiser_slimsam_dec_q.onnx",
            4903810L,
            "cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2",
            new String[]{
                    "https://kaistudio.ru/dl/kaiser_slimsam_dec_q.onnx",
                    "https://kaistudio.ru/api/license/download_model.php?model=slimsam_dec",
                    "https://huggingface.co/Xenova/slimsam-77-uniform/resolve/main/onnx/prompt_encoder_mask_decoder_quantized.onnx"
            }
    );

    public static final ModelSpec MODEL_YOLOX = new ModelSpec(
            "yolox_people",
            "Детектор прохожих",
            "kaiser_yolox_people_int8.onnx",
            9079452L,
            "01a3b0f400b30bc1e45230e991b2e499ab42622485a330021947333fbaf03935",
            new String[]{
                    "https://kaistudio.ru/dl/kaiser_yolox_people_int8.onnx",
                    "https://kaistudio.ru/api/license/download_model.php?model=yolox_people",
                    "https://huggingface.co/opencv/object_detection_yolox/resolve/main/object_detection_yolox_2022nov_int8.onnx"
            }
    );

    public static final ModelSpec[] SUITE_MODELS = new ModelSpec[]{
            MODEL_SAM_ENC,
            MODEL_SAM_DEC,
            MODEL_YOLOX,
            MODEL_LAMA
    };

    public static final long TOTAL_SUITE_BYTES =
            MODEL_LAMA.expectedSizeBytes
                    + MODEL_SAM_ENC.expectedSizeBytes
                    + MODEL_SAM_DEC.expectedSizeBytes
                    + MODEL_YOLOX.expectedSizeBytes;

    // ==================== TIER 2: GENERATIVE ULTRA DIFFUSION (1.23 GB, RealVis 5.1 INT8) ====================
    // Note: ONNX external data filenames ("model_int8.onnx.data") MUST stay exact inside their subfolders!

    public static final ModelSpec ULTRA_TEXT_ONNX = new ModelSpec(
            "ultra_text_onnx",
            "Ultra CLIP (граф)",
            "ultra/text_encoder/model.onnx",
            419223L,
            "1bead67ef54eacedacc242dc6a4519cd72aed60e8466b13748e1eeb1666fc63c",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/text_encoder/model.onnx",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/text_encoder/model.onnx"
            }
    );

    public static final ModelSpec ULTRA_TEXT_DATA = new ModelSpec(
            "ultra_text_data",
            "Ultra CLIP (веса 118 МБ)",
            "ultra/text_encoder/model_int8.onnx.data",
            123424512L,
            "71cd6d396df37fd8b22249791b94fdeab76f7c280706ee3c772db35c0da12e4a",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/text_encoder/model_int8.onnx.data",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/text_encoder/model_int8.onnx.data"
            }
    );

    public static final ModelSpec ULTRA_VAE_ENC = new ModelSpec(
            "ultra_vae_enc",
            "Ultra VAE Энкодер (130 МБ)",
            "ultra/vae_encoder/model.onnx",
            136756675L,
            "4b661371ed08d22ccbd7759decac8ea6897be4f7b8b8019cf23fc84aab51f956",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/vae_encoder/model.onnx",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/vae_encoder/model.onnx"
            }
    );

    public static final ModelSpec ULTRA_VAE_DEC = new ModelSpec(
            "ultra_vae_dec",
            "Ultra VAE Декодер (189 МБ)",
            "ultra/vae_decoder/model.onnx",
            198078197L,
            "837d77e9da7baf9cf21353ed25f6d53411a6d1a90c2a3780b6b839a88c181f0d",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/vae_decoder/model.onnx",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/vae_decoder/model.onnx"
            }
    );

    public static final ModelSpec ULTRA_UNET_ONNX = new ModelSpec(
            "ultra_unet_onnx",
            "Ultra Diffusion UNet (граф)",
            "ultra/unet/model.onnx",
            1890121L,
            "94f8633d340ab47582ef6dbe528e2869d48971bfc20df449963a5851c8e9cf70",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/unet/model.onnx",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/unet/model.onnx"
            }
    );

    public static final ModelSpec ULTRA_UNET_DATA = new ModelSpec(
            "ultra_unet_data",
            "Ultra Diffusion UNet (821 МБ)",
            "ultra/unet/model_int8.onnx.data",
            860944640L,
            "cd1f20af92daa02118949aac3a9d8f588efe9478500b13b04f345d4e28ce43bb",
            new String[]{
                    "https://kaistudio.ru/dl/ultra/unet/model_int8.onnx.data",
                    "https://huggingface.co/latentdivergence/realvis51-inpaint-int8-onnx/resolve/main/unet/model_int8.onnx.data"
            }
    );

    public static final ModelSpec[] ULTRA_MODELS = new ModelSpec[]{
            ULTRA_TEXT_ONNX,
            ULTRA_TEXT_DATA,
            ULTRA_VAE_ENC,
            ULTRA_VAE_DEC,
            ULTRA_UNET_ONNX,
            ULTRA_UNET_DATA
    };

    public static final long TOTAL_ULTRA_BYTES =
            ULTRA_TEXT_ONNX.expectedSizeBytes
                    + ULTRA_TEXT_DATA.expectedSizeBytes
                    + ULTRA_VAE_ENC.expectedSizeBytes
                    + ULTRA_VAE_DEC.expectedSizeBytes
                    + ULTRA_UNET_ONNX.expectedSizeBytes
                    + ULTRA_UNET_DATA.expectedSizeBytes;

    // ==================== TIER 3: OFFLINE CUSTOM WAKE WORD KWS (4.4 MB, Apache 2.0 / MIT) ====================

    public static final ModelSpec MODEL_KWS_MEL = new ModelSpec(
            "kws_melspectrogram",
            "Акустический мел-спектрограф",
            "kws/melspectrogram.onnx",
            1087958L,
            "ba2b0e0f8b7b875369a2c89cb13360ff53bac436f2895cced9f479fa65eb176f",
            new String[]{
                    "https://kaistudio.ru/dl/kws/melspectrogram.onnx",
                    "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1/melspectrogram.onnx"
            }
    );

    public static final ModelSpec MODEL_KWS_EMB = new ModelSpec(
            "kws_speech_embedding",
            "Нейро-эмбеддинги речи (Google 96d)",
            "kws/embedding_model.onnx",
            1326578L,
            "70d164290c1d095d1d4ee149bc5e00543250a7316b59f31d056cff7bd3075c1f",
            new String[]{
                    "https://kaistudio.ru/dl/kws/embedding_model.onnx",
                    "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1/embedding_model.onnx"
            }
    );

    public static final ModelSpec MODEL_KWS_VAD = new ModelSpec(
            "kws_silero_vad",
            "Детектор речи Silero VAD v5",
            "kws/silero_vad.onnx",
            2204103L,
            "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31",
            new String[]{
                    "https://kaistudio.ru/dl/kws/silero_vad.onnx",
                    "https://raw.githubusercontent.com/snakers4/silero-vad/master/src/silero_vad/data/silero_vad.onnx"
            }
    );

    public static final ModelSpec[] KWS_MODELS = new ModelSpec[]{
            MODEL_KWS_MEL,
            MODEL_KWS_EMB,
            MODEL_KWS_VAD
    };

    public static final long TOTAL_KWS_BYTES =
            MODEL_KWS_MEL.expectedSizeBytes
                    + MODEL_KWS_EMB.expectedSizeBytes
                    + MODEL_KWS_VAD.expectedSizeBytes;

    private static final String LEGACY_MIGAN_FILE = "kaiser_eraser_migan_v2.onnx";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean CANCEL_FLAG = new AtomicBoolean(false);
    private static final AtomicBoolean DOWNLOADING = new AtomicBoolean(false);
    private static final CopyOnWriteArrayList<DownloadCallback> LISTENERS = new CopyOnWriteArrayList<DownloadCallback>();

    private static volatile boolean downloadingUltra = false;
    private static volatile long lastDoneBytes = 0L;
    private static volatile long lastTotalBytes = 0L;
    private static volatile int lastSpeedKb = 0;
    private static volatile String lastStageText = "";

    public interface DownloadCallback {
        void onProgress(long downloadedBytes, long totalBytes, int speedKbSec, String stageText);
        void onComplete(boolean ok, String message);
    }

    public static void addDownloadListener(DownloadCallback cb) {
        if (cb == null) return;
        LISTENERS.addIfAbsent(cb);
        if (DOWNLOADING.get() && lastTotalBytes > 0L) {
            final long d = lastDoneBytes;
            final long t = lastTotalBytes;
            final int s = lastSpeedKb;
            final String st = lastStageText;
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    cb.onProgress(d, t, s, st);
                }
            });
        }
    }

    public static void removeDownloadListener(DownloadCallback cb) {
        if (cb != null) {
            LISTENERS.remove(cb);
        }
    }

    public static boolean isDownloadingUltra() {
        return DOWNLOADING.get() && downloadingUltra;
    }

    private AiModelManager() {
    }

    public static File getModelsDir(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), "ai_models");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static File getModelFile(Context context, ModelSpec spec) {
        File f = new File(getModelsDir(context), spec.relativePath);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        return f;
    }

    public static boolean isSpecReady(Context context, ModelSpec spec) {
        File f = getModelFile(context, spec);
        return f.exists() && f.isFile() && f.length() == spec.expectedSizeBytes;
    }

    public static boolean isLamaReady(Context context) {
        return isSpecReady(context, MODEL_LAMA);
    }

    public static boolean isSamReady(Context context) {
        return isSpecReady(context, MODEL_SAM_ENC) && isSpecReady(context, MODEL_SAM_DEC);
    }

    public static boolean isPeopleReady(Context context) {
        return isSpecReady(context, MODEL_YOLOX);
    }

    public static boolean isSuiteReady(Context context) {
        for (ModelSpec spec : SUITE_MODELS) {
            if (!isSpecReady(context, spec)) return false;
        }
        return true;
    }

    public static boolean isUltraReady(Context context) {
        for (ModelSpec spec : ULTRA_MODELS) {
            if (!isSpecReady(context, spec)) return false;
        }
        return true;
    }

    public static boolean isKwsReady(Context context) {
        for (ModelSpec spec : KWS_MODELS) {
            if (!isSpecReady(context, spec)) return false;
        }
        return true;
    }

    public static long getMissingKwsBytes(Context context) {
        return getMissingBytesFor(context, KWS_MODELS, TOTAL_KWS_BYTES);
    }

    public static boolean isModelReady(Context context) {
        return isSuiteReady(context);
    }

    public static long getMissingSuiteBytes(Context context) {
        return getMissingBytesFor(context, SUITE_MODELS, TOTAL_SUITE_BYTES);
    }

    public static long getMissingUltraBytes(Context context) {
        return getMissingBytesFor(context, ULTRA_MODELS, TOTAL_ULTRA_BYTES);
    }

    public static long getMissingBytes(Context context) {
        return getMissingSuiteBytes(context);
    }

    private static long getMissingBytesFor(Context context, ModelSpec[] specs, long totalBytes) {
        long have = 0L;
        for (ModelSpec spec : specs) {
            File target = getModelFile(context, spec);
            if (target.exists() && target.length() == spec.expectedSizeBytes) {
                have += spec.expectedSizeBytes;
            } else {
                File tmp = new File(target.getAbsolutePath() + ".tmp");
                if (tmp.exists() && tmp.length() < spec.expectedSizeBytes) {
                    have += tmp.length();
                }
            }
        }
        return Math.max(0L, totalBytes - have);
    }

    public static boolean isDownloading() {
        return DOWNLOADING.get();
    }

    public static void cancelDownload() {
        CANCEL_FLAG.set(true);
    }

    public static void deleteUltraModels(Context context) {
        AiDiffusionUltraEngine.releaseAll();
        for (ModelSpec spec : ULTRA_MODELS) {
            File f = getModelFile(context, spec);
            if (f.exists()) f.delete();
            File tmp = new File(f.getAbsolutePath() + ".tmp");
            if (tmp.exists()) tmp.delete();
        }
        File cache = new File(getModelsDir(context), "ultra/clean_embeds.bin");
        if (cache.exists()) cache.delete();
        OnnxUnetCompatPatcher.cleanupPatchedFiles(context);
    }

    public static void downloadSuiteAsync(Context context, DownloadCallback cb) {
        downloadGroupAsync(context, SUITE_MODELS, TOTAL_SUITE_BYTES,
                "AI-пакет Pro (LaMa + Умный выбор + Прохожие) готов!", true, false, cb);
    }

    public static void downloadUltraAsync(Context context, DownloadCallback cb) {
        downloadGroupAsync(context, ULTRA_MODELS, TOTAL_ULTRA_BYTES,
                "Генеративный Ultra AI (Realistic Vision 5.1) готов к работе!", false, true, cb);
    }

    public static void downloadKwsAsync(Context context, DownloadCallback cb) {
        downloadGroupAsync(context, KWS_MODELS, TOTAL_KWS_BYTES,
                "Нейромодели голосовой активации (4,4 МБ) готовы!", false, false, cb);
    }

    private static void downloadGroupAsync(
            final Context context,
            final ModelSpec[] specs,
            final long groupTotalBytes,
            final String doneMessage,
            final boolean cleanLegacyMigan,
            final boolean isUltraGroup,
            final DownloadCallback cb
    ) {
        if (!DOWNLOADING.compareAndSet(false, true)) {
            if (cb != null) {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onComplete(false, "Загрузка нейросетей уже выполняется в фоне");
                    }
                });
            }
            return;
        }
        downloadingUltra = isUltraGroup;
        lastDoneBytes = 0L;
        lastTotalBytes = groupTotalBytes;
        lastSpeedKb = 0;
        lastStageText = "Подготовка...";
        CANCEL_FLAG.set(false);
        final Context app = context.getApplicationContext();

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    long completedBefore = 0L;
                    for (ModelSpec spec : specs) {
                        if (isSpecReady(app, spec)) {
                            completedBefore += spec.expectedSizeBytes;
                        }
                    }

                    int stepNum = 0;
                    int totalSteps = specs.length;
                    for (ModelSpec spec : specs) {
                        stepNum++;
                        if (CANCEL_FLAG.get()) {
                            postComplete(cb, false, "Загрузка приостановлена (можно докачать позже)");
                            return;
                        }
                        if (isSpecReady(app, spec)) {
                            postProgress(cb, completedBefore, groupTotalBytes, 0,
                                    "Готово (" + stepNum + "/" + totalSteps + "): " + spec.displayName);
                            continue;
                        }

                        String err = downloadSingleResumable(app, spec, stepNum, totalSteps, completedBefore, groupTotalBytes, cb);
                        if (err != null) {
                            postComplete(cb, false, err);
                            return;
                        }
                        completedBefore += spec.expectedSizeBytes;
                    }

                    if (cleanLegacyMigan) {
                        File legacy = new File(getModelsDir(app), LEGACY_MIGAN_FILE);
                        if (legacy.exists()) legacy.delete();
                    }

                    postProgress(cb, groupTotalBytes, groupTotalBytes, 0, "Все файлы проверены (SHA-256 OK)");
                    postComplete(cb, true, doneMessage);
                } finally {
                    DOWNLOADING.set(false);
                }
            }
        });
    }

    /**
     * Resumable HTTP Range downloader with atomic swap and full-file SHA-256 verification.
     * Keeps partial .tmp on cancel/network drop so large 821 MB weights resume seamlessly.
     */
    private static String downloadSingleResumable(
            Context app,
            ModelSpec spec,
            int stepNum,
            int totalSteps,
            long completedBefore,
            long groupTotalBytes,
            DownloadCallback cb
    ) {
        File target = getModelFile(app, spec);
        File tmp = new File(target.getAbsolutePath() + ".tmp");
        String lastError = "Не удалось загрузить " + spec.displayName;

        for (int i = 0; i < spec.urls.length; i++) {
            if (CANCEL_FLAG.get()) {
                return "Загрузка приостановлена (можно докачать позже)";
            }
            String urlStr = spec.urls[i];
            String hostLbl = urlStr.contains("kaistudio.ru")
                    ? "kaistudio.ru"
                    : (urlStr.contains("github") ? "GitHub" : "зеркало HF");
            String prefix = "[" + stepNum + "/" + totalSteps + "] " + spec.displayName + " (" + hostLbl + ")";

            long existing = (tmp.exists() && tmp.length() > 0L && tmp.length() < spec.expectedSizeBytes)
                    ? tmp.length()
                    : 0L;
            if (tmp.exists() && tmp.length() > spec.expectedSizeBytes) {
                tmp.delete();
                existing = 0L;
            }

            postProgress(cb, completedBefore + existing, groupTotalBytes, 0,
                    existing > 0 ? (prefix + " · докачка...") : (prefix + "..."));

            HttpURLConnection conn = null;
            InputStream is = null;
            FileOutputStream fos = null;
            try {
                String currentUrl = urlStr;
                int redirects = 0;
                int code = -1;
                while (redirects < 6) {
                    if (conn != null) conn.disconnect();
                    URL u = new URL(currentUrl);
                    conn = (HttpURLConnection) u.openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "GeminiByKaiser-AIStudio/5.4");
                    if (existing > 0L) {
                        conn.setRequestProperty("Range", "bytes=" + existing + "-");
                    }
                    code = conn.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = conn.getHeaderField("Location");
                        if (loc == null || loc.isEmpty()) break;
                        currentUrl = new URL(u, loc).toString();
                        redirects++;
                        continue;
                    }
                    break;
                }

                boolean append = false;
                if (existing > 0L && code == 206) {
                    append = true;
                } else if (code == 200) {
                    existing = 0L;
                    append = false;
                } else if (code == 416 && tmp.exists() && tmp.length() == spec.expectedSizeBytes) {
                    // Already completely downloaded in .tmp; jump straight to SHA-256 check!
                    existing = spec.expectedSizeBytes;
                } else {
                    lastError = prefix + ": HTTP " + code;
                    continue;
                }

                if (existing < spec.expectedSizeBytes) {
                    is = conn.getInputStream();
                    fos = new FileOutputStream(tmp, append);
                    byte[] buf = new byte[65536];
                    long done = existing;
                    long sessionBytes = 0L;
                    long startMs = SystemClock.elapsedRealtime();
                    long lastNotify = 0L;
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        if (CANCEL_FLAG.get()) {
                            throw new InterruptedException("Пауза");
                        }
                        fos.write(buf, 0, n);
                        done += n;
                        sessionBytes += n;
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastNotify >= 130L || done >= spec.expectedSizeBytes) {
                            lastNotify = now;
                            long elapsed = Math.max(1L, now - startMs);
                            int kbSec = (int) ((sessionBytes * 1000L) / (elapsed * 1024L));
                            postProgress(cb, completedBefore + done, groupTotalBytes, kbSec, prefix);
                        }
                    }
                    fos.flush();
                    fos.close();
                    fos = null;
                    is.close();
                    is = null;
                }

                // Full-file SHA-256 verification (supports resumed files cleanly!)
                postProgress(cb, completedBefore + spec.expectedSizeBytes, groupTotalBytes, 0,
                        "[" + stepNum + "/" + totalSteps + "] Проверка SHA-256 · " + spec.displayName);
                String sha = sha256File(tmp);
                if (!spec.expectedSha256.equalsIgnoreCase(sha)) {
                    tmp.delete();
                    lastError = "Контрольная сумма SHA-256 не совпала (" + spec.displayName + ")";
                    continue;
                }

                if (target.exists()) target.delete();
                if (!tmp.renameTo(target)) {
                    copyFile(tmp, target);
                    tmp.delete();
                }
                if (spec == ULTRA_UNET_ONNX || spec == ULTRA_UNET_DATA) {
                    OnnxUnetCompatPatcher.cleanupPatchedFiles(app);
                }
                return null;
            } catch (InterruptedException ie) {
                // Keep .tmp intact for resume!
                return "Загрузка приостановлена (можно докачать позже)";
            } catch (Throwable t) {
                lastError = prefix + ": " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
            } finally {
                try { if (fos != null) fos.close(); } catch (Throwable ignored) {}
                try { if (is != null) is.close(); } catch (Throwable ignored) {}
                if (conn != null) conn.disconnect();
            }
        }
        return lastError;
    }

    public static String formatSizeMb(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f ГБ", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0));
    }

    private static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream fis = new FileInputStream(f);
        try {
            byte[] buf = new byte[131072];
            int n;
            while ((n = fis.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        } finally {
            fis.close();
        }
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) {
            sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private static void copyFile(File src, File dst) throws Exception {
        FileInputStream fis = new FileInputStream(src);
        FileOutputStream fos = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[131072];
            int n;
            while ((n = fis.read(buf)) != -1) {
                fos.write(buf, 0, n);
            }
            fos.flush();
        } finally {
            fis.close();
            fos.close();
        }
    }

    private static void postProgress(final DownloadCallback cb, final long done, final long total,
                                     final int speedKb, final String stage) {
        lastDoneBytes = done;
        lastTotalBytes = total;
        lastSpeedKb = speedKb;
        lastStageText = stage != null ? stage : "";
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (cb != null) {
                    cb.onProgress(done, total, speedKb, lastStageText);
                }
                for (DownloadCallback l : LISTENERS) {
                    if (l != null && l != cb) {
                        l.onProgress(done, total, speedKb, lastStageText);
                    }
                }
            }
        });
    }

    private static void postComplete(final DownloadCallback cb, final boolean ok, final String msg) {
        downloadingUltra = false;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (cb != null) {
                    cb.onComplete(ok, msg);
                }
                for (DownloadCallback l : LISTENERS) {
                    if (l != null && l != cb) {
                        l.onComplete(ok, msg);
                    }
                }
            }
        });
    }
}
