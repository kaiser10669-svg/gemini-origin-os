package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Ultra-Low-Power 3-Stage Offline Neural Custom Wake-Word Engine ("Привет Кай" / any phrase):
 *
 *  Stage 0 (Eco Gate, ~6 us, ZERO ONNX, ZERO allocations):
 *           - Adaptive RMS noise-floor gate skips ONNX completely during silence/quiet room
 *           - Allows 128 ms (2048-sample) idle AudioRecord batching (4x fewer CPU wakeups!)
 *  Stage 1 (Silero VAD v5, 2.1 MB, 1 LITTLE-core thread, allow_spinning=0):
 *           - Runs ONLY when Stage-0 detects voice-level energy
 *  Stage 2 (openWakeWord Mel 1.0 MB + Google 96d Speech Embedding 1.3 MB, 1 thread, allow_spinning=0):
 *           - Runs ONLY while Silero VAD confirms active human speech + 480 ms hangover
 *  Stage 3 (WakeWordMatcher multi-template banded Subsequence DTW + split-half & contrast guard)
 */
public final class CustomWakeWordEngine {

    private static final String TAG = "CustomWakeWordEngine";

    public static final int SAMPLE_RATE = 16000;
    public static final int VAD_CHUNK_SAMPLES = 512;     // 32 ms active chunk
    public static final int IDLE_BATCH_CHUNKS = 4;       // 128 ms (2048 samples) eco idle batch
    public static final int IDLE_BATCH_SAMPLES = VAD_CHUNK_SAMPLES * IDLE_BATCH_CHUNKS;
    public static final int VAD_CONTEXT_SAMPLES = 64;    // 4 ms required by Silero VAD v5
    public static final int STEP_SAMPLES = 1280;         // 80 ms openWakeWord stride
    public static final int MEL_OVERLAP_SAMPLES = 480;   // 160 * 3 exact streaming lookback
    public static final int MEL_BINS = 32;
    public static final int EMB_WINDOW_FRAMES = 76;      // 760 ms receptive field
    public static final int EMB_STRIDE_FRAMES = 8;       // 80 ms stride
    public static final int MAX_MEL_BUFFER_FRAMES = 140; // ~1.4 s rolling mel frames
    public static final int MAX_EMB_RING = 34;           // ~2.72 s rolling embeddings
    public static final int PRE_ROLL_SAMPLES = 2560;     // 160 ms speech onset pre-roll

    private static final float VAD_SPEECH_ONSET = 0.36f;
    private static final float VAD_SPEECH_STAY = 0.24f;
    private static final int VAD_HANGOVER_CHUNKS = 15;   // ~480 ms trailing speech window
    private static final int STAGE0_WARMUP_CHUNKS = 10;  // ~320 ms VAD keep-warm after energy burst
    private static final long TRIGGER_COOLDOWN_MS = 2600L;

    public static final class StreamTelemetry {
        public final float vadProb;
        public final boolean speechActive;
        public final float matchScore;
        public final float firstHalfScore;
        public final float secondHalfScore;
        public final float threshold;
        public final float bgBaseline;
        public final boolean triggered;
        public final long inferMs;
        public final boolean ecoSkippedOnnx;
        public final int onnxCallsPerSec;

        public StreamTelemetry(float vadProb, boolean speechActive, float matchScore,
                float firstHalfScore, float secondHalfScore, float threshold,
                float bgBaseline, boolean triggered, long inferMs,
                boolean ecoSkippedOnnx, int onnxCallsPerSec) {
            this.vadProb = vadProb;
            this.speechActive = speechActive;
            this.matchScore = matchScore;
            this.firstHalfScore = firstHalfScore;
            this.secondHalfScore = secondHalfScore;
            this.threshold = threshold;
            this.bgBaseline = bgBaseline;
            this.triggered = triggered;
            this.inferMs = inferMs;
            this.ecoSkippedOnnx = ecoSkippedOnnx;
            this.onnxCallsPerSec = onnxCallsPerSec;
        }
    }

    private final Object lock = new Object();
    private OrtEnvironment env;
    private OrtSession vadSession;
    private OrtSession melSession;
    private OrtSession embSession;
    private OnnxTensor reusableSrTensor; // Created once, reused across all VAD calls
    private String vadInputName = "input";
    private String vadStateName = "state";
    private String vadSrName = "sr";
    private String melInputName = "input";
    private String embInputName = "input_1";
    private boolean initialized = false;

    // Reusable zero-GC buffers for hot streaming loop
    private final float[] vadContext = new float[VAD_CONTEXT_SAMPLES];
    private final float[] vadState = new float[2 * 1 * 128];
    private final float[] vadInputBuf = new float[VAD_CONTEXT_SAMPLES + VAD_CHUNK_SAMPLES];
    private final float[] reusableStepRaw = new float[MEL_OVERLAP_SAMPLES + STEP_SAMPLES];
    private final short[] reusableStepPcm = new short[MEL_OVERLAP_SAMPLES + STEP_SAMPLES];
    private final float[] reusableSingleEmbFlat = new float[EMB_WINDOW_FRAMES * MEL_BINS];
    private final Map<String, OnnxTensor> reusableVadInputs = new HashMap<String, OnnxTensor>(3);
    private final Map<String, OnnxTensor> reusableMelInputs = new HashMap<String, OnnxTensor>(1);
    private final Map<String, OnnxTensor> reusableEmbInputs = new HashMap<String, OnnxTensor>(1);

    private boolean speechActive = false;
    private int hangoverLeft = 0;

    // Stage-0 adaptive eco acoustic gate state
    private volatile boolean ecoGateEnabled = true;
    private float noiseFloorRms = 115f;
    private int stage0WarmupLeft = 0;
    private long lastSpeechActivityMs = 0L;

    // Rolling ONNX calls/sec telemetry
    private long onnxSecWindowStartMs = 0L;
    private int onnxCallsInCurrentSec = 0;
    private int lastOnnxCallsPerSec = 0;

    // Pre-roll & streaming PCM accumulation
    private final short[] preRoll = new short[PRE_ROLL_SAMPLES];
    private int preRollCount = 0;
    private final short[] pcmQueue = new short[SAMPLE_RATE * 2];
    private int pcmQueueLen = 0;
    private final short[] melTailOverlap = new short[MEL_OVERLAP_SAMPLES];
    private boolean hasMelTailOverlap = false;

    // Rolling mel & embedding buffers
    private final float[][] melBuf = new float[MAX_MEL_BUFFER_FRAMES][MEL_BINS];
    private int melBufLen = 0;
    private int melFramesSinceLastEmb = 0;
    private final float[][] embBuf = new float[MAX_EMB_RING][WakeWordMatcher.EMB_DIM];
    private int embBufLen = 0;

    // Active templates & adaptive background speech baseline
    private volatile WakeWordMatcher.TemplateBundle activeBundle;
    private volatile int sensitivity = WakeWordMatcher.SENSITIVITY_BALANCED;
    private float bgBaseline = 0.42f;
    private long lastTriggerMs = 0L;
    private float lastMatchScore = 0f;
    private float lastFirstHalf = 0f;
    private float lastSecondHalf = 0f;

    public static File getTemplatesFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), "wakeword_templates.bin");
    }

    public static WakeWordMatcher.TemplateBundle loadSavedTemplates(Context context) {
        return WakeWordMatcher.loadBundle(getTemplatesFile(context));
    }

    public boolean isInitialized() {
        return initialized;
    }

    public boolean isSpeechOrWarmupActive() {
        return speechActive || stage0WarmupLeft > 0;
    }

    public long getLastSpeechActivityMs() {
        return lastSpeechActivityMs;
    }

    public void setEcoGateEnabled(boolean enabled) {
        this.ecoGateEnabled = enabled;
    }

    private OrtSession.SessionOptions createEcoSessionOptions() throws Exception {
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        // Strictly 1 thread + ZERO busy-spinning: eliminates idle worker threads & keeps work on LITTLE cores
        opts.setIntraOpNumThreads(1);
        opts.setInterOpNumThreads(1);
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        try {
            opts.addConfigEntry("session.intra_op.allow_spinning", "0");
            opts.addConfigEntry("session.inter_op.allow_spinning", "0");
            opts.addConfigEntry("session.set_denormal_as_zero", "1");
        } catch (Throwable ignored) {
        }
        return opts;
    }

    public boolean initialize(Context context) {
        synchronized (lock) {
            if (initialized) return true;
            if (!AiModelManager.isKwsReady(context)) {
                Log.w(TAG, "KWS ONNX models not downloaded yet");
                return false;
            }
            OrtSession.SessionOptions opts = null;
            try {
                env = OrtEnvironment.getEnvironment();
                opts = createEcoSessionOptions();

                File vadFile = AiModelManager.getModelFile(context, AiModelManager.MODEL_KWS_VAD);
                File melFile = AiModelManager.getModelFile(context, AiModelManager.MODEL_KWS_MEL);
                File embFile = AiModelManager.getModelFile(context, AiModelManager.MODEL_KWS_EMB);

                vadSession = env.createSession(vadFile.getAbsolutePath(), opts);
                melSession = env.createSession(melFile.getAbsolutePath(), opts);
                embSession = env.createSession(embFile.getAbsolutePath(), opts);
                reusableSrTensor = OnnxTensor.createTensor(
                        env, LongBuffer.wrap(new long[]{(long) SAMPLE_RATE}), new long[]{});

                if (!melSession.getInputNames().isEmpty()) {
                    melInputName = melSession.getInputNames().iterator().next();
                }
                if (!embSession.getInputNames().isEmpty()) {
                    embInputName = embSession.getInputNames().iterator().next();
                }
                for (String n : vadSession.getInputNames()) {
                    if (n.equals("input")) vadInputName = n;
                    else if (n.equals("state")) vadStateName = n;
                    else if (n.equals("sr")) vadSrName = n;
                }

                resetStreamStateLocked();
                initialized = true;
                Log.i(TAG, "Initialized Eco KWS ONNX sessions (1-thread, zero-spin, Stage-0 RMS gate)");
                return true;
            } catch (Throwable t) {
                Log.e(TAG, "Failed to initialize KWS ONNX sessions", t);
                releaseLocked();
                return false;
            } finally {
                closeQuietly(opts);
            }
        }
    }

    public void setTemplates(WakeWordMatcher.TemplateBundle bundle) {
        this.activeBundle = bundle;
    }

    public void setSensitivity(int sensitivity) {
        this.sensitivity = sensitivity;
    }

    public void resetStream() {
        synchronized (lock) {
            resetStreamStateLocked();
        }
    }

    private void resetStreamStateLocked() {
        Arrays.fill(vadContext, 0f);
        Arrays.fill(vadState, 0f);
        speechActive = false;
        hangoverLeft = 0;
        stage0WarmupLeft = 0;
        noiseFloorRms = 115f;
        preRollCount = 0;
        pcmQueueLen = 0;
        hasMelTailOverlap = false;
        Arrays.fill(melTailOverlap, (short) 0);
        melBufLen = 0;
        melFramesSinceLastEmb = 0;
        embBufLen = 0;
        lastMatchScore = 0f;
        lastFirstHalf = 0f;
        lastSecondHalf = 0f;
        onnxSecWindowStartMs = SystemClock.elapsedRealtime();
        onnxCallsInCurrentSec = 0;
        lastOnnxCallsPerSec = 0;
    }

    public void release() {
        synchronized (lock) {
            releaseLocked();
        }
    }

    private void releaseLocked() {
        initialized = false;
        closeQuietly(reusableSrTensor);
        closeQuietly(vadSession);
        closeQuietly(melSession);
        closeQuietly(embSession);
        reusableSrTensor = null;
        vadSession = null;
        melSession = null;
        embSession = null;
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c != null) {
            try { c.close(); } catch (Throwable ignored) {}
        }
    }

    private void recordOnnxCallLocked(long nowMs) {
        if (onnxSecWindowStartMs == 0L) {
            onnxSecWindowStartMs = nowMs;
        }
        if (nowMs - onnxSecWindowStartMs >= 1000L) {
            lastOnnxCallsPerSec = onnxCallsInCurrentSec;
            onnxCallsInCurrentSec = 0;
            onnxSecWindowStartMs = nowMs;
        }
        onnxCallsInCurrentSec++;
    }

    private int currentOnnxRateLocked(long nowMs) {
        if (onnxSecWindowStartMs == 0L) return 0;
        if (nowMs - onnxSecWindowStartMs >= 1000L) {
            lastOnnxCallsPerSec = onnxCallsInCurrentSec;
            onnxCallsInCurrentSec = 0;
            onnxSecWindowStartMs = nowMs;
        }
        return lastOnnxCallsPerSec;
    }

    /** Runs Silero VAD v5 on a single 512-sample (32 ms) 16 kHz PCM chunk. */
    public float runVadChunk(short[] pcm512) {
        synchronized (lock) {
            if (!initialized || vadSession == null || pcm512 == null || pcm512.length < VAD_CHUNK_SAMPLES) {
                return 0f;
            }
            return runVadChunkLocked(pcm512, 0);
        }
    }

    private float runVadChunkLocked(short[] pcm, int offset) {
        System.arraycopy(vadContext, 0, vadInputBuf, 0, VAD_CONTEXT_SAMPLES);
        for (int i = 0; i < VAD_CHUNK_SAMPLES; i++) {
            vadInputBuf[VAD_CONTEXT_SAMPLES + i] = pcm[offset + i] / 32768.0f;
        }
        System.arraycopy(vadInputBuf, VAD_CHUNK_SAMPLES, vadContext, 0, VAD_CONTEXT_SAMPLES);

        OnnxTensor tInput = null;
        OnnxTensor tState = null;
        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            tInput = OnnxTensor.createTensor(env, FloatBuffer.wrap(vadInputBuf),
                    new long[]{1L, (long) (VAD_CONTEXT_SAMPLES + VAD_CHUNK_SAMPLES)});
            tState = OnnxTensor.createTensor(env, FloatBuffer.wrap(vadState), new long[]{2L, 1L, 128L});

            reusableVadInputs.clear();
            reusableVadInputs.put(vadInputName, tInput);
            reusableVadInputs.put(vadStateName, tState);
            reusableVadInputs.put(vadSrName, reusableSrTensor);

            res = vadSession.run(reusableVadInputs);
            OnnxTensor outProb = (OnnxTensor) res.get(0);
            FloatBuffer pb = outProb.getFloatBuffer();
            float prob = pb.hasRemaining() ? pb.get(0) : 0f;

            if (res.size() > 1) {
                OnnxTensor outState = (OnnxTensor) res.get(1);
                FloatBuffer sb = outState.getFloatBuffer();
                sb.rewind();
                int count = Math.min(vadState.length, sb.remaining());
                sb.get(vadState, 0, count);
            }
            return prob;
        } catch (Throwable t) {
            Log.w(TAG, "VAD inference error: " + t.getMessage());
            return 0f;
        } finally {
            closeQuietly(res);
            closeQuietly(tInput);
            closeQuietly(tState);
        }
    }

    /**
     * Runs melspectrogram.onnx on raw int16 samples cast to float32 (exact openWakeWord convention)
     * and applies mandatory (x / 10.0f) + 2.0f affine normalization.
     */
    private float[][] runMelSpectrogramLocked(short[] pcm, int offset, int length, boolean useReusable) {
        if (melSession == null || length < 512) return null;
        float[] raw = (useReusable && length == reusableStepRaw.length) ? reusableStepRaw : new float[length];
        for (int i = 0; i < length; i++) {
            raw[i] = (float) pcm[offset + i];
        }
        OnnxTensor tIn = null;
        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            tIn = OnnxTensor.createTensor(env, FloatBuffer.wrap(raw), new long[]{1L, (long) length});
            reusableMelInputs.clear();
            reusableMelInputs.put(melInputName, tIn);
            res = melSession.run(reusableMelInputs);
            OnnxTensor out = (OnnxTensor) res.get(0);
            FloatBuffer fb = out.getFloatBuffer();
            fb.rewind();
            int total = fb.remaining();
            int nFrames = total / MEL_BINS;
            if (nFrames <= 0) return null;
            float[][] frames = new float[nFrames][MEL_BINS];
            for (int f = 0; f < nFrames; f++) {
                float[] row = frames[f];
                for (int b = 0; b < MEL_BINS; b++) {
                    row[b] = (fb.get() / 10.0f) + 2.0f;
                }
            }
            return frames;
        } catch (Throwable t) {
            Log.w(TAG, "Mel inference error: " + t.getMessage());
            return null;
        } finally {
            closeQuietly(res);
            closeQuietly(tIn);
        }
    }

    /** Runs Google speech_embedding (embedding_model.onnx) on a batch of [B, 76, 32, 1] mel windows. */
    private float[][] runEmbeddingsBatchLocked(float[][][] windows) {
        if (embSession == null || windows == null || windows.length == 0) return null;
        int batch = windows.length;
        float[] flat = (batch == 1) ? reusableSingleEmbFlat : new float[batch * EMB_WINDOW_FRAMES * MEL_BINS];
        int p = 0;
        for (int b = 0; b < batch; b++) {
            float[][] w = windows[b];
            for (int f = 0; f < EMB_WINDOW_FRAMES; f++) {
                System.arraycopy(w[f], 0, flat, p, MEL_BINS);
                p += MEL_BINS;
            }
        }
        OnnxTensor tIn = null;
        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            tIn = OnnxTensor.createTensor(env, FloatBuffer.wrap(flat),
                    new long[]{(long) batch, (long) EMB_WINDOW_FRAMES, (long) MEL_BINS, 1L});
            reusableEmbInputs.clear();
            reusableEmbInputs.put(embInputName, tIn);
            res = embSession.run(reusableEmbInputs);
            OnnxTensor out = (OnnxTensor) res.get(0);
            FloatBuffer fb = out.getFloatBuffer();
            fb.rewind();
            int dim = WakeWordMatcher.EMB_DIM;
            if (fb.remaining() < batch * dim) return null;
            float[][] embs = new float[batch][dim];
            for (int b = 0; b < batch; b++) {
                fb.get(embs[b], 0, dim);
                WakeWordMatcher.l2NormalizeInPlace(embs[b]);
            }
            return embs;
        } catch (Throwable t) {
            Log.w(TAG, "Embedding inference error: " + t.getMessage());
            return null;
        } finally {
            closeQuietly(res);
            closeQuietly(tIn);
        }
    }

    /**
     * Extracts a clean, VAD-trimmed neural speech embedding sequence (T x 96)
     * from a single enrollment recording (16 kHz mono PCM16).
     */
    public float[][] extractEnrollmentTemplate(short[] rawPcm) {
        synchronized (lock) {
            if (!initialized || rawPcm == null || rawPcm.length < SAMPLE_RATE / 3) {
                return null;
            }
            float[] savedCtx = Arrays.copyOf(vadContext, vadContext.length);
            float[] savedState = Arrays.copyOf(vadState, vadState.length);
            Arrays.fill(vadContext, 0f);
            Arrays.fill(vadState, 0f);

            int firstSpeechSample = -1;
            int lastSpeechSample = -1;
            int speechChunks = 0;
            try {
                for (int off = 0; off + VAD_CHUNK_SAMPLES <= rawPcm.length; off += VAD_CHUNK_SAMPLES) {
                    float prob = runVadChunkLocked(rawPcm, off);
                    if (prob >= 0.32f) {
                        if (firstSpeechSample < 0) firstSpeechSample = off;
                        lastSpeechSample = off + VAD_CHUNK_SAMPLES;
                        speechChunks++;
                    }
                }
            } finally {
                System.arraycopy(savedCtx, 0, vadContext, 0, vadContext.length);
                System.arraycopy(savedState, 0, vadState, 0, vadState.length);
            }

            if (speechChunks < 7 || firstSpeechSample < 0) {
                return null;
            }

            int pad = 2560; // 160 ms
            int start = Math.max(0, firstSpeechSample - pad);
            int end = Math.min(rawPcm.length, lastSpeechSample + pad);
            int trimmedLen = end - start;

            int minSamples = 16800;
            int maxSamples = 40000;
            if (trimmedLen > maxSamples) trimmedLen = maxSamples;

            short[] clip;
            if (trimmedLen < minSamples) {
                clip = new short[minSamples];
                int leftPad = (minSamples - trimmedLen) / 2;
                System.arraycopy(rawPcm, start, clip, leftPad, trimmedLen);
            } else {
                clip = new short[trimmedLen];
                System.arraycopy(rawPcm, start, clip, 0, trimmedLen);
            }

            float[][] mel = runMelSpectrogramLocked(clip, 0, clip.length, false);
            if (mel == null || mel.length < EMB_WINDOW_FRAMES) {
                return null;
            }

            int numWindows = 1 + (mel.length - EMB_WINDOW_FRAMES) / EMB_STRIDE_FRAMES;
            if (numWindows <= 0) return null;
            float[][][] batch = new float[numWindows][EMB_WINDOW_FRAMES][];
            for (int w = 0; w < numWindows; w++) {
                int base = w * EMB_STRIDE_FRAMES;
                for (int f = 0; f < EMB_WINDOW_FRAMES; f++) {
                    batch[w][f] = mel[base + f];
                }
            }
            return runEmbeddingsBatchLocked(batch);
        }
    }

    /**
     * Processes a batch of N * 512 samples (either 1 chunk = 32 ms during active speech,
     * or 4 chunks = 128 ms during eco idle silence for 4x fewer CPU wakeups!).
     */
    public StreamTelemetry processStreamBatch(short[] pcm, int sampleCount) {
        synchronized (lock) {
            StreamTelemetry last = null;
            for (int off = 0; off + VAD_CHUNK_SAMPLES <= sampleCount; off += VAD_CHUNK_SAMPLES) {
                last = processStreamChunkLocked(pcm, off);
                if (last.triggered) {
                    return last;
                }
            }
            if (last != null) return last;
            WakeWordMatcher.TemplateBundle b = activeBundle;
            float thr = WakeWordMatcher.resolveThreshold(sensitivity, b != null ? b.consistency : 0.80f);
            return new StreamTelemetry(0f, false, 0f, 0f, 0f, thr, bgBaseline, false, 0L, true,
                    currentOnnxRateLocked(SystemClock.elapsedRealtime()));
        }
    }

    public StreamTelemetry processStreamChunk512(short[] chunk512) {
        return processStreamBatch(chunk512, chunk512 != null ? Math.min(chunk512.length, VAD_CHUNK_SAMPLES) : 0);
    }

    private void pushPreRollLocked(short[] pcm, int offset) {
        if (preRollCount + VAD_CHUNK_SAMPLES <= PRE_ROLL_SAMPLES) {
            System.arraycopy(pcm, offset, preRoll, preRollCount, VAD_CHUNK_SAMPLES);
            preRollCount += VAD_CHUNK_SAMPLES;
        } else {
            int shift = PRE_ROLL_SAMPLES - VAD_CHUNK_SAMPLES;
            System.arraycopy(preRoll, VAD_CHUNK_SAMPLES, preRoll, 0, shift);
            System.arraycopy(pcm, offset, preRoll, shift, VAD_CHUNK_SAMPLES);
            preRollCount = PRE_ROLL_SAMPLES;
        }
    }

    private StreamTelemetry processStreamChunkLocked(short[] pcm, int offset) {
        WakeWordMatcher.TemplateBundle bundle = activeBundle;
        float threshold = WakeWordMatcher.resolveThreshold(
                sensitivity, bundle != null ? bundle.consistency : 0.80f);
        long t0 = SystemClock.elapsedRealtime();
        if (!initialized || pcm == null || offset + VAD_CHUNK_SAMPLES > pcm.length) {
            return new StreamTelemetry(0f, false, 0f, 0f, 0f, threshold, bgBaseline, false, 0L, true, 0);
        }

        // ---- STAGE 0: Pure-Java Adaptive RMS Energy Gate (~6 us, 0 ONNX calls in silence!) ----
        if (ecoGateEnabled && !speechActive) {
            float rms = WakeWordMatcher.computeChunkRms(pcm, offset, VAD_CHUNK_SAMPLES);
            boolean energyHit = WakeWordMatcher.shouldWakeOnnxVad(rms, noiseFloorRms, sensitivity);
            noiseFloorRms = WakeWordMatcher.updateNoiseFloor(noiseFloorRms, rms);
            if (energyHit) {
                stage0WarmupLeft = STAGE0_WARMUP_CHUNKS;
            } else if (stage0WarmupLeft > 0) {
                stage0WarmupLeft--;
                if (stage0WarmupLeft == 0) {
                    // Reset VAD LSTM state cleanly when returning to deep eco silence
                    Arrays.fill(vadState, 0f);
                }
            } else {
                pushPreRollLocked(pcm, offset);
                return new StreamTelemetry(0f, false, 0f, 0f, 0f, threshold, bgBaseline, false,
                        SystemClock.elapsedRealtime() - t0, true, currentOnnxRateLocked(t0));
            }
        }

        // ---- STAGE 1: Silero VAD v5 ----
        float vadProb = runVadChunkLocked(pcm, offset);
        if (vadProb >= VAD_SPEECH_ONSET || (speechActive && vadProb >= VAD_SPEECH_STAY)) {
            lastSpeechActivityMs = t0;
            if (!speechActive) {
                speechActive = true;
                pcmQueueLen = 0;
                if (preRollCount > 0) {
                    System.arraycopy(preRoll, 0, pcmQueue, 0, preRollCount);
                    pcmQueueLen = preRollCount;
                }
                hasMelTailOverlap = false;
                melBufLen = 0;
                melFramesSinceLastEmb = 0;
                embBufLen = 0;
            }
            hangoverLeft = VAD_HANGOVER_CHUNKS;
            stage0WarmupLeft = STAGE0_WARMUP_CHUNKS;
        } else if (speechActive) {
            hangoverLeft--;
            if (hangoverLeft <= 0) {
                speechActive = false;
                pcmQueueLen = 0;
                hasMelTailOverlap = false;
                melBufLen = 0;
                melFramesSinceLastEmb = 0;
                embBufLen = 0;
                lastMatchScore = 0f;
                lastFirstHalf = 0f;
                lastSecondHalf = 0f;
            }
        }

        pushPreRollLocked(pcm, offset);

        if (!speechActive) {
            return new StreamTelemetry(vadProb, false, 0f, 0f, 0f, threshold, bgBaseline, false,
                    SystemClock.elapsedRealtime() - t0, false, currentOnnxRateLocked(t0));
        }

        // ---- STAGE 2: Mel + Google 96-dim Speech Embeddings + Stage 3 DTW ----
        if (pcmQueueLen + VAD_CHUNK_SAMPLES > pcmQueue.length) {
            int drop = (pcmQueueLen + VAD_CHUNK_SAMPLES) - pcmQueue.length;
            System.arraycopy(pcmQueue, drop, pcmQueue, 0, pcmQueueLen - drop);
            pcmQueueLen -= drop;
        }
        System.arraycopy(pcm, offset, pcmQueue, pcmQueueLen, VAD_CHUNK_SAMPLES);
        pcmQueueLen += VAD_CHUNK_SAMPLES;

        boolean triggered = false;
        float bestScore = lastMatchScore;
        float bestFirst = lastFirstHalf;
        float bestSecond = lastSecondHalf;

        while (pcmQueueLen >= STEP_SAMPLES) {
            if (hasMelTailOverlap) {
                System.arraycopy(melTailOverlap, 0, reusableStepPcm, 0, MEL_OVERLAP_SAMPLES);
            } else {
                Arrays.fill(reusableStepPcm, 0, MEL_OVERLAP_SAMPLES, (short) 0);
            }
            System.arraycopy(pcmQueue, 0, reusableStepPcm, MEL_OVERLAP_SAMPLES, STEP_SAMPLES);
            System.arraycopy(pcmQueue, STEP_SAMPLES - MEL_OVERLAP_SAMPLES,
                    melTailOverlap, 0, MEL_OVERLAP_SAMPLES);
            hasMelTailOverlap = true;

            int remain = pcmQueueLen - STEP_SAMPLES;
            if (remain > 0) {
                System.arraycopy(pcmQueue, STEP_SAMPLES, pcmQueue, 0, remain);
            }
            pcmQueueLen = remain;

            float[][] newMel = runMelSpectrogramLocked(reusableStepPcm, 0, reusableStepPcm.length, true);
            if (newMel != null && newMel.length > 0) {
                appendMelFramesLocked(newMel);
                melFramesSinceLastEmb += newMel.length;
            }

            if (melBufLen >= EMB_WINDOW_FRAMES && melFramesSinceLastEmb >= EMB_STRIDE_FRAMES) {
                melFramesSinceLastEmb = 0;
                float[][][] win = new float[1][EMB_WINDOW_FRAMES][];
                int startF = melBufLen - EMB_WINDOW_FRAMES;
                for (int f = 0; f < EMB_WINDOW_FRAMES; f++) {
                    win[0][f] = melBuf[startF + f];
                }
                float[][] embOut = runEmbeddingsBatchLocked(win);
                if (embOut != null && embOut.length > 0) {
                    appendEmbeddingLocked(embOut[0]);

                    if (bundle != null && !bundle.templates.isEmpty()) {
                        WakeWordMatcher.Decision dec = WakeWordMatcher.evaluateMultiTemplate(
                                embBuf, embBufLen, bundle.templates, bgBaseline,
                                sensitivity, bundle.consistency);
                        bestScore = dec.consensusScore;
                        bestFirst = dec.firstHalfScore;
                        bestSecond = dec.secondHalfScore;
                        threshold = dec.threshold;
                        lastMatchScore = bestScore;
                        lastFirstHalf = bestFirst;
                        lastSecondHalf = bestSecond;

                        long now = SystemClock.elapsedRealtime();
                        if (dec.triggered && (now - lastTriggerMs) >= TRIGGER_COOLDOWN_MS) {
                            lastTriggerMs = now;
                            triggered = true;
                            Log.i(TAG, String.format("WAKE WORD '%s' TRIGGERED! score=%.3f (h1=%.3f h2=%.3f thr=%.3f bg=%.3f)",
                                    bundle.phrase, dec.consensusScore, dec.firstHalfScore,
                                    dec.secondHalfScore, dec.threshold, bgBaseline));
                            speechActive = false;
                            hangoverLeft = 0;
                            stage0WarmupLeft = 0;
                            pcmQueueLen = 0;
                            melBufLen = 0;
                            embBufLen = 0;
                            break;
                        } else if (dec.consensusScore > 0.15f && dec.consensusScore < dec.threshold - 0.05f) {
                            bgBaseline = 0.96f * bgBaseline + 0.04f * dec.consensusScore;
                            if (bgBaseline < 0.28f) bgBaseline = 0.28f;
                            if (bgBaseline > 0.60f) bgBaseline = 0.60f;
                        }
                    }
                }
            }
        }

        long nowEnd = SystemClock.elapsedRealtime();
        return new StreamTelemetry(vadProb, speechActive, bestScore, bestFirst, bestSecond,
                threshold, bgBaseline, triggered, nowEnd - t0, false, currentOnnxRateLocked(nowEnd));
    }

    private void appendMelFramesLocked(float[][] frames) {
        for (int i = 0; i < frames.length; i++) {
            if (melBufLen < MAX_MEL_BUFFER_FRAMES) {
                System.arraycopy(frames[i], 0, melBuf[melBufLen], 0, MEL_BINS);
                melBufLen++;
            } else {
                float[] recycled = melBuf[0];
                System.arraycopy(melBuf, 1, melBuf, 0, MAX_MEL_BUFFER_FRAMES - 1);
                System.arraycopy(frames[i], 0, recycled, 0, MEL_BINS);
                melBuf[MAX_MEL_BUFFER_FRAMES - 1] = recycled;
            }
        }
    }

    private void appendEmbeddingLocked(float[] emb) {
        if (embBufLen < MAX_EMB_RING) {
            System.arraycopy(emb, 0, embBuf[embBufLen], 0, WakeWordMatcher.EMB_DIM);
            embBufLen++;
        } else {
            float[] recycled = embBuf[0];
            System.arraycopy(embBuf, 1, embBuf, 0, MAX_EMB_RING - 1);
            System.arraycopy(emb, 0, recycled, 0, WakeWordMatcher.EMB_DIM);
            embBuf[MAX_EMB_RING - 1] = recycled;
        }
    }
}
