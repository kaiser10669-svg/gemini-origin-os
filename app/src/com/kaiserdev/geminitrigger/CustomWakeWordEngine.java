package com.kaiserdev.geminitrigger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Ultra-Low-Power 3-Stage Offline Neural Custom Wake-Word Engine v2 ("Привет Кай" / any phrase):
 *
 *  Stage 0 (Eco Voice-Band Gate, ~10 us, ZERO ONNX, ZERO allocations):
 *           - 280-3400 Hz biquad voice-band filter + ZCR + impulse crest guard
 *           - Attenuates road noise, wind, sub-bass & desk clicks BEFORE waking Silero VAD
 *           - 3-tier idle AudioRecord batching: 128 ms -> 256 ms (4s) -> 384 ms (25s, 2.6 wakeups/s!)
 *  Stage 1 (Silero VAD v5, 2.1 MB, 1 LITTLE-core thread, zero-spin, persistent DirectFloatBuffer OnnxTensors)
 *  Stage 2 (openWakeWord Mel 1.0 MB + Google 96d Speech Embedding 1.3 MB + Continuous Talk Backoff)
 *  Stage 3 (WakeWordMatcher v2 Zero-Alloc DTW + Warp/Coverage Penalties + Channel-B Speaker-Mean
 *           Cancellation + KWV2 Hard-Negative Bank + 2-Frame Peak Confirmation with ~76 ms fast-path)
 */
public final class CustomWakeWordEngine {

    private static final String TAG = "CustomWakeWordEngine";

    public static final int SAMPLE_RATE = 16000;
    public static final int VAD_CHUNK_SAMPLES = 512;         // 32 ms active speech chunk
    public static final int IDLE_BATCH_CHUNKS = 4;           // 128 ms (7.8 wakeups/s)
    public static final int IDLE_BATCH_SAMPLES = VAD_CHUNK_SAMPLES * IDLE_BATCH_CHUNKS;
    public static final int DEEP_IDLE_BATCH_SAMPLES = VAD_CHUNK_SAMPLES * 8;   // 256 ms (3.9 wakeups/s)
    public static final int ULTRA_IDLE_BATCH_SAMPLES = VAD_CHUNK_SAMPLES * 16; // 512 ms (1.95 wakeups/s)
    public static final int SUPER_IDLE_BATCH_SAMPLES = VAD_CHUNK_SAMPLES * 20; // 640 ms (1.56 wakeups/s!)
    public static final long DEEP_IDLE_QUIET_MS = 4_000L;
    public static final long ULTRA_IDLE_QUIET_MS = 15_000L;
    public static final long SUPER_IDLE_QUIET_MS = 35_000L;
    public static final long STAGE2_IDLE_UNLOAD_MS = 30_000L; // Unload Mel+Emb after 30s of silence

    public static final int VAD_CONTEXT_SAMPLES = 64;        // 4 ms required by Silero VAD v5
    public static final int STEP_SAMPLES = 1280;             // 80 ms openWakeWord stride
    public static final int MEL_OVERLAP_SAMPLES = 480;       // 160 * 3 exact streaming lookback
    public static final int MEL_BINS = 32;
    public static final int EMB_WINDOW_FRAMES = 76;          // 760 ms receptive field
    public static final int EMB_STRIDE_FRAMES = 8;           // 80 ms stride
    public static final int MAX_MEL_BUFFER_FRAMES = 140;     // ~1.4 s rolling mel frames
    public static final int MAX_EMB_RING = 34;               // ~2.72 s rolling embeddings
    public static final int PRE_ROLL_SAMPLES = 2560;         // 160 ms speech onset pre-roll

    private static final float VAD_SPEECH_ONSET = 0.38f;
    private static final float VAD_SPEECH_STAY = 0.25f;
    private static final int VAD_HANGOVER_CHUNKS = 14;       // ~448 ms trailing speech window
    private static final int STAGE0_WARMUP_CHUNKS = 6;       // ~192 ms VAD keep-warm after voice burst
    private static final long CONTINUOUS_TALK_BACKOFF_MS = 2800L;
    private static final long MONOLOGUE_SUSPEND_STAGE2_MS = 6000L; // Pause Mel+Emb & 4x-decimate VAD during TV/chatter!
    private static final int MIN_SPEAKER_MEAN_SAMPLES = 25;
    private static final long TRIGGER_COOLDOWN_MS = 2600L;

    /** Dual-modal enrollment sample (96d neural embeddings + 16x10 CMVN-MFCC spectral contour). */
    public static final class EnrollmentSample {
        public final float[][] embeddings;
        public final float[][] spectralContour;

        public EnrollmentSample(float[][] embeddings, float[][] spectralContour) {
            this.embeddings = embeddings;
            this.spectralContour = spectralContour;
        }
    }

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
        public final int activeBatchMs;
        public final boolean speakerMediaBoosted;

        public StreamTelemetry(float vadProb, boolean speechActive, float matchScore,
                float firstHalfScore, float secondHalfScore, float threshold,
                float bgBaseline, boolean triggered, long inferMs,
                boolean ecoSkippedOnnx, int onnxCallsPerSec) {
            this(vadProb, speechActive, matchScore, firstHalfScore, secondHalfScore, threshold,
                    bgBaseline, triggered, inferMs, ecoSkippedOnnx, onnxCallsPerSec, 128, false);
        }

        public StreamTelemetry(float vadProb, boolean speechActive, float matchScore,
                float firstHalfScore, float secondHalfScore, float threshold,
                float bgBaseline, boolean triggered, long inferMs,
                boolean ecoSkippedOnnx, int onnxCallsPerSec,
                int activeBatchMs, boolean speakerMediaBoosted) {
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
            this.activeBatchMs = activeBatchMs;
            this.speakerMediaBoosted = speakerMediaBoosted;
        }
    }

    /** Pure-JVM 5-tier adaptive batch-size scheduler (32 -> 128 -> 256 -> 512 -> 640 ms super idle). */
    public static int resolveRecommendedBatchSamples(
            boolean ecoEnabled, boolean speechOrWarmup, long quietElapsedMs) {
        if (!ecoEnabled || speechOrWarmup) {
            return VAD_CHUNK_SAMPLES;
        }
        if (quietElapsedMs >= SUPER_IDLE_QUIET_MS) {
            return SUPER_IDLE_BATCH_SAMPLES;
        }
        if (quietElapsedMs >= ULTRA_IDLE_QUIET_MS) {
            return ULTRA_IDLE_BATCH_SAMPLES;
        }
        if (quietElapsedMs >= DEEP_IDLE_QUIET_MS) {
            return DEEP_IDLE_BATCH_SAMPLES;
        }
        return IDLE_BATCH_SAMPLES;
    }

    private final Object lock = new Object();
    private Context appContext;
    private OrtEnvironment env;
    private OrtSession vadSession;
    private OrtSession melSession;
    private OrtSession embSession;
    private boolean stage2Loaded = false;
    private long lastStage2UseMs = 0L;

    // Persistent direct-buffer OnnxTensors (zero JNI createTensor/close allocations in hot loop!)
    private FloatBuffer vadInputDirect;
    private FloatBuffer vadStateDirect;
    private FloatBuffer melStepDirect;
    private FloatBuffer embSingleDirect;
    private OnnxTensor reusableSrTensor;
    private OnnxTensor reusableVadInputTensor;
    private OnnxTensor reusableVadStateTensor;
    private OnnxTensor reusableMelStepTensor;
    private OnnxTensor reusableEmbSingleTensor;

    private String vadInputName = "input";
    private String vadStateName = "state";
    private String vadSrName = "sr";
    private String melInputName = "input";
    private String embInputName = "input_1";
    private boolean initialized = false;

    // Reusable zero-GC buffers
    private final float[] vadContext = new float[VAD_CONTEXT_SAMPLES];
    private final float[] vadState = new float[2 * 1 * 128];
    private final float[] vadInputBuf = new float[VAD_CONTEXT_SAMPLES + VAD_CHUNK_SAMPLES];
    private final float[] reusableStepRaw = new float[MEL_OVERLAP_SAMPLES + STEP_SAMPLES];
    private final short[] reusableStepPcm = new short[MEL_OVERLAP_SAMPLES + STEP_SAMPLES];
    private final float[] reusableSingleEmbFlat = new float[EMB_WINDOW_FRAMES * MEL_BINS];
    private final Map<String, OnnxTensor> reusableVadInputs = new HashMap<String, OnnxTensor>(3);
    private final Map<String, OnnxTensor> reusableMelInputs = new HashMap<String, OnnxTensor>(1);
    private final Map<String, OnnxTensor> reusableEmbInputs = new HashMap<String, OnnxTensor>(1);
    private final WakeWordMatcher.DtwScratch dtwScratch = new WakeWordMatcher.DtwScratch();
    private final WakeWordMatcher.BandpassFilter bandpassFilter = new WakeWordMatcher.BandpassFilter();

    private boolean speechActive = false;
    private int hangoverLeft = 0;
    private int activeVadDecimCounter = 0;
    private float lastVadProbCached = 0f;
    private long continuousSpeechStartMs = 0L;
    private float segmentPeakScore = 0f;

    // Stage-0 adaptive voice-band gate
    private volatile boolean ecoGateEnabled = true;
    private volatile boolean speakerMediaActive = false;
    private volatile int activeMicGainDb = 0;
    private float noiseFloorRms = 95f;
    private int stage0WarmupLeft = 0;
    private int stage0ConsecutiveHits = 0;
    private long lastSpeechActivityMs = 0L;
    private int lastBatchMs = 128;

    // Peak confirmation & false-positive capture
    private int pendingConfirmFrames = 0;
    private float[][] lastTriggeredSequence;

    // Online + persisted speaker/room background voice mean vector (Channel-B timbre cancellation)
    private final float[] speakerMeanAccum = new float[WakeWordMatcher.EMB_DIM];
    private final float[] speakerMeanNorm = new float[WakeWordMatcher.EMB_DIM];
    private int speakerMeanSamples = 0;
    private boolean speakerBaselineDirty = false;
    private long lastSpeakerSaveMs = 0L;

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

    // Active templates & adaptive background baseline
    private volatile WakeWordMatcher.TemplateBundle activeBundle;
    private volatile int sensitivity = WakeWordMatcher.SENSITIVITY_STRICT;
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
        return speechActive || stage0WarmupLeft > 0 || stage0ConsecutiveHits > 0;
    }

    public long getLastSpeechActivityMs() {
        return lastSpeechActivityMs;
    }

    public int getRecommendedBatchSamples(long nowMs) {
        long ref = lastSpeechActivityMs > 0L ? lastSpeechActivityMs : onnxSecWindowStartMs;
        long quietMs = ref > 0L ? Math.max(0L, nowMs - ref) : 0L;
        return resolveRecommendedBatchSamples(ecoGateEnabled, isSpeechOrWarmupActive(), quietMs);
    }

    public void setEcoGateEnabled(boolean enabled) {
        this.ecoGateEnabled = enabled;
    }

    public void setSpeakerMediaActive(boolean active) {
        this.speakerMediaActive = active;
    }

    public void setActiveMicGainDb(int gainDb) {
        this.activeMicGainDb = Math.max(0, Math.min(24, gainDb));
    }

    public float[][] getLastTriggeredSequence() {
        synchronized (lock) {
            return lastTriggeredSequence;
        }
    }

    private static FloatBuffer allocateDirectFloatBuffer(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private OrtSession.SessionOptions createEcoSessionOptions() throws Exception {
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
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

    public boolean isStage2Loaded() {
        return stage2Loaded;
    }

    public boolean initialize(Context context) {
        synchronized (lock) {
            if (initialized) return true;
            if (!AiModelManager.isKwsReady(context)) {
                Log.w(TAG, "KWS ONNX models not downloaded yet");
                return false;
            }
            appContext = context.getApplicationContext();
            OrtSession.SessionOptions opts = null;
            try {
                env = OrtEnvironment.getEnvironment();
                opts = createEcoSessionOptions();

                // Lazy Stage-2 loading: only load Silero VAD (2.1 MB) at idle startup;
                // Mel + Google 96d sessions load on-demand at first speech & auto-unload after 2 min silence!
                File vadFile = AiModelManager.getModelFile(appContext, AiModelManager.MODEL_KWS_VAD);
                vadSession = env.createSession(vadFile.getAbsolutePath(), opts);

                reusableSrTensor = OnnxTensor.createTensor(
                        env, LongBuffer.wrap(new long[]{(long) SAMPLE_RATE}), new long[]{});

                vadInputDirect = allocateDirectFloatBuffer(VAD_CONTEXT_SAMPLES + VAD_CHUNK_SAMPLES);
                vadStateDirect = allocateDirectFloatBuffer(vadState.length);
                reusableVadInputTensor = OnnxTensor.createTensor(env, vadInputDirect,
                        new long[]{1L, (long) (VAD_CONTEXT_SAMPLES + VAD_CHUNK_SAMPLES)});
                reusableVadStateTensor = OnnxTensor.createTensor(env, vadStateDirect,
                        new long[]{2L, 1L, 128L});

                for (String n : vadSession.getInputNames()) {
                    if (n.equals("input")) vadInputName = n;
                    else if (n.equals("state")) vadStateName = n;
                    else if (n.equals("sr")) vadSrName = n;
                }

                reusableVadInputs.clear();
                reusableVadInputs.put(vadInputName, reusableVadInputTensor);
                reusableVadInputs.put(vadStateName, reusableVadStateTensor);
                reusableVadInputs.put(vadSrName, reusableSrTensor);

                resetStreamStateLocked();
                loadSpeakerBaselineLocked(appContext);
                initialized = true;
                Log.i(TAG, "Initialized Eco KWS v3 (4-Lock Phonetic+Spectral, Persisted Channel-B, 640ms Super Idle)");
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

    private boolean ensureStage2LoadedLocked() {
        if (stage2Loaded && melSession != null && embSession != null) {
            lastStage2UseMs = SystemClock.elapsedRealtime();
            return true;
        }
        if (!initialized || env == null || appContext == null) return false;
        OrtSession.SessionOptions opts = null;
        try {
            opts = createEcoSessionOptions();
            File melFile = AiModelManager.getModelFile(appContext, AiModelManager.MODEL_KWS_MEL);
            File embFile = AiModelManager.getModelFile(appContext, AiModelManager.MODEL_KWS_EMB);
            melSession = env.createSession(melFile.getAbsolutePath(), opts);
            embSession = env.createSession(embFile.getAbsolutePath(), opts);

            melStepDirect = allocateDirectFloatBuffer(MEL_OVERLAP_SAMPLES + STEP_SAMPLES);
            embSingleDirect = allocateDirectFloatBuffer(EMB_WINDOW_FRAMES * MEL_BINS);
            reusableMelStepTensor = OnnxTensor.createTensor(env, melStepDirect,
                    new long[]{1L, (long) (MEL_OVERLAP_SAMPLES + STEP_SAMPLES)});
            reusableEmbSingleTensor = OnnxTensor.createTensor(env, embSingleDirect,
                    new long[]{1L, (long) EMB_WINDOW_FRAMES, (long) MEL_BINS, 1L});

            if (!melSession.getInputNames().isEmpty()) {
                melInputName = melSession.getInputNames().iterator().next();
            }
            if (!embSession.getInputNames().isEmpty()) {
                embInputName = embSession.getInputNames().iterator().next();
            }
            reusableMelInputs.clear();
            reusableMelInputs.put(melInputName, reusableMelStepTensor);
            reusableEmbInputs.clear();
            reusableEmbInputs.put(embInputName, reusableEmbSingleTensor);

            stage2Loaded = true;
            lastStage2UseMs = SystemClock.elapsedRealtime();
            Log.i(TAG, "Lazy-loaded Stage-2 ONNX sessions (Mel + Google 96d)");
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to lazy-load Stage-2 ONNX sessions", t);
            releaseStage2Locked();
            return false;
        } finally {
            closeQuietly(opts);
        }
    }

    private void releaseStage2Locked() {
        stage2Loaded = false;
        reusableMelInputs.clear();
        reusableEmbInputs.clear();
        closeQuietly(reusableMelStepTensor);
        closeQuietly(reusableEmbSingleTensor);
        closeQuietly(melSession);
        closeQuietly(embSession);
        reusableMelStepTensor = null;
        reusableEmbSingleTensor = null;
        melStepDirect = null;
        embSingleDirect = null;
        melSession = null;
        embSession = null;
    }

    /** Releases Stage-2 (Mel + Google 96d) ONNX sessions after prolonged quiet idle to save RAM & threads. */
    public void releaseStage2IfIdle(long nowMs) {
        synchronized (lock) {
            if (speakerBaselineDirty && appContext != null && (nowMs - lastSpeakerSaveMs) >= 180_000L) {
                saveSpeakerBaselineLocked(appContext, nowMs);
            }
            if (stage2Loaded && !speechActive && lastStage2UseMs > 0L
                    && (nowMs - lastStage2UseMs) >= STAGE2_IDLE_UNLOAD_MS) {
                releaseStage2Locked();
                Log.i(TAG, "Auto-unloaded Stage-2 ONNX sessions after 30s silence");
            }
        }
    }

    private static File getSpeakerBaselineFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), "wakeword_speaker_bg.bin");
    }

    private void loadSpeakerBaselineLocked(Context ctx) {
        if (ctx == null || speakerMeanSamples >= MIN_SPEAKER_MEAN_SAMPLES) return;
        File f = getSpeakerBaselineFile(ctx);
        if (!f.exists() || f.length() < 4 + WakeWordMatcher.EMB_DIM * 4) return;
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            int magic = in.readInt();
            if (magic != 0x53504B31) return; // "SPK1"
            int count = in.readInt();
            if (count < MIN_SPEAKER_MEAN_SAMPLES) return;
            for (int i = 0; i < WakeWordMatcher.EMB_DIM; i++) {
                float v = in.readFloat();
                speakerMeanAccum[i] = v;
                speakerMeanNorm[i] = v;
            }
            WakeWordMatcher.l2NormalizeInPlace(speakerMeanNorm);
            speakerMeanSamples = Math.min(count, 200);
            speakerBaselineDirty = false;
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(in);
        }
    }

    private void saveSpeakerBaselineLocked(Context ctx, long nowMs) {
        if (ctx == null || speakerMeanSamples < MIN_SPEAKER_MEAN_SAMPLES) return;
        File f = getSpeakerBaselineFile(ctx);
        File tmp = new File(f.getAbsolutePath() + ".tmp");
        DataOutputStream out = null;
        try {
            out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
            out.writeInt(0x53504B31); // "SPK1"
            out.writeInt(speakerMeanSamples);
            for (int i = 0; i < WakeWordMatcher.EMB_DIM; i++) {
                out.writeFloat(speakerMeanAccum[i]);
            }
            out.flush();
            out.close();
            out = null;
            if (f.exists()) f.delete();
            tmp.renameTo(f);
            speakerBaselineDirty = false;
            lastSpeakerSaveMs = nowMs;
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(out);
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
        bandpassFilter.reset();
        speechActive = false;
        hangoverLeft = 0;
        activeVadDecimCounter = 0;
        lastVadProbCached = 0f;
        continuousSpeechStartMs = 0L;
        segmentPeakScore = 0f;
        stage0WarmupLeft = 0;
        stage0ConsecutiveHits = 0;
        pendingConfirmFrames = 0;
        noiseFloorRms = 95f;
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
        if (speakerBaselineDirty && appContext != null) {
            saveSpeakerBaselineLocked(appContext, SystemClock.elapsedRealtime());
        }
        initialized = false;
        releaseStage2Locked();
        reusableVadInputs.clear();
        closeQuietly(reusableVadInputTensor);
        closeQuietly(reusableVadStateTensor);
        closeQuietly(reusableSrTensor);
        closeQuietly(vadSession);
        reusableVadInputTensor = null;
        reusableVadStateTensor = null;
        reusableSrTensor = null;
        vadInputDirect = null;
        vadStateDirect = null;
        vadSession = null;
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

        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            vadInputDirect.rewind();
            vadInputDirect.put(vadInputBuf);
            vadInputDirect.rewind();

            vadStateDirect.rewind();
            vadStateDirect.put(vadState);
            vadStateDirect.rewind();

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
        }
    }

    private float[][] runMelSpectrogramLocked(short[] pcm, int offset, int length, boolean useReusable) {
        if (!ensureStage2LoadedLocked() || melSession == null || length < 512) return null;
        boolean fastDirect = useReusable && length == reusableStepRaw.length && melStepDirect != null;
        OnnxTensor tTemp = null;
        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            if (fastDirect) {
                for (int i = 0; i < length; i++) {
                    reusableStepRaw[i] = (float) pcm[offset + i];
                }
                melStepDirect.rewind();
                melStepDirect.put(reusableStepRaw);
                melStepDirect.rewind();
                res = melSession.run(reusableMelInputs);
            } else {
                float[] raw = new float[length];
                for (int i = 0; i < length; i++) {
                    raw[i] = (float) pcm[offset + i];
                }
                tTemp = OnnxTensor.createTensor(env, FloatBuffer.wrap(raw), new long[]{1L, (long) length});
                Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(1);
                map.put(melInputName, tTemp);
                res = melSession.run(map);
            }

            OnnxTensor out = (OnnxTensor) res.get(0);
            FloatBuffer fb = out.getFloatBuffer();
            fb.rewind();
            int nFrames = fb.remaining() / MEL_BINS;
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
            closeQuietly(tTemp);
        }
    }

    private float[][] runEmbeddingsBatchLocked(float[][][] windows) {
        if (!ensureStage2LoadedLocked() || embSession == null || windows == null || windows.length == 0) return null;
        int batch = windows.length;
        boolean fastSingle = (batch == 1 && embSingleDirect != null);
        float[] flat = fastSingle ? reusableSingleEmbFlat : new float[batch * EMB_WINDOW_FRAMES * MEL_BINS];
        int p = 0;
        for (int b = 0; b < batch; b++) {
            float[][] w = windows[b];
            for (int f = 0; f < EMB_WINDOW_FRAMES; f++) {
                System.arraycopy(w[f], 0, flat, p, MEL_BINS);
                p += MEL_BINS;
            }
        }
        OnnxTensor tTemp = null;
        OrtSession.Result res = null;
        try {
            recordOnnxCallLocked(SystemClock.elapsedRealtime());
            if (fastSingle) {
                embSingleDirect.rewind();
                embSingleDirect.put(flat);
                embSingleDirect.rewind();
                res = embSession.run(reusableEmbInputs);
            } else {
                tTemp = OnnxTensor.createTensor(env, FloatBuffer.wrap(flat),
                        new long[]{(long) batch, (long) EMB_WINDOW_FRAMES, (long) MEL_BINS, 1L});
                Map<String, OnnxTensor> map = new HashMap<String, OnnxTensor>(1);
                map.put(embInputName, tTemp);
                res = embSession.run(map);
            }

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
            closeQuietly(tTemp);
        }
    }

    /**
     * Extracts BOTH the 96-dim neural embedding sequence AND the 16x10 CMVN-MFCC spectral contour
     * from a single enrolled recording (zero extra ONNX models or inference calls!).
     */
    public EnrollmentSample extractEnrollmentSample(short[] rawPcm) {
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
                    if (prob >= 0.34f) {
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

            // Use real surrounding acoustic context (~120 ms) before resorting to minimal padding
            int pad = 1920; // 120 ms
            int start = Math.max(0, firstSpeechSample - pad);
            int end = Math.min(rawPcm.length, lastSpeechSample + pad);
            int minSamples = 14400; // ~0.90 s needed for >=2 embedding windows
            int maxSamples = 40000;

            if (end - start < minSamples) {
                int missing = minSamples - (end - start);
                int takeLeft = Math.min(start, missing / 2);
                start -= takeLeft;
                int takeRight = Math.min(rawPcm.length - end, missing - takeLeft);
                end += takeRight;
                if (end - start < minSamples && start > 0) {
                    start = Math.max(0, end - minSamples);
                }
            }
            if (end - start > maxSamples) {
                end = start + maxSamples;
            }

            int trimmedLen = end - start;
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
            float[][] embs = runEmbeddingsBatchLocked(batch);
            if (embs == null || embs.length < 2) return null;
            float[][] spectral = WakeWordMatcher.extractSpectralContour(mel, 0, mel.length);
            return new EnrollmentSample(embs, spectral);
        }
    }

    /** Legacy wrapper returning only the 96-dim embedding sequence. */
    public float[][] extractEnrollmentTemplate(short[] rawPcm) {
        EnrollmentSample s = extractEnrollmentSample(rawPcm);
        return s != null ? s.embeddings : null;
    }

    public StreamTelemetry processStreamBatch(short[] pcm, int sampleCount) {
        synchronized (lock) {
            lastBatchMs = Math.max(32, (sampleCount * 1000) / SAMPLE_RATE);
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
                    currentOnnxRateLocked(SystemClock.elapsedRealtime()), lastBatchMs, speakerMediaActive);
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

    private void updateSpeakerBaselineLocked(float[] emb, float alpha) {
        if (emb == null || emb.length != WakeWordMatcher.EMB_DIM) return;
        if (speakerMeanSamples == 0) {
            System.arraycopy(emb, 0, speakerMeanAccum, 0, WakeWordMatcher.EMB_DIM);
        } else {
            float keep = 1f - alpha;
            for (int i = 0; i < WakeWordMatcher.EMB_DIM; i++) {
                speakerMeanAccum[i] = keep * speakerMeanAccum[i] + alpha * emb[i];
            }
        }
        speakerMeanSamples++;
        if (speakerMeanSamples >= MIN_SPEAKER_MEAN_SAMPLES) {
            System.arraycopy(speakerMeanAccum, 0, speakerMeanNorm, 0, WakeWordMatcher.EMB_DIM);
            WakeWordMatcher.l2NormalizeInPlace(speakerMeanNorm);
            speakerBaselineDirty = true;
        }
    }

    private void snapshotTriggeredSequenceLocked(int matchedSpan, int matchedEnd) {
        int end = (matchedEnd > 0 && matchedEnd <= embBufLen) ? matchedEnd : embBufLen;
        int span = (matchedSpan >= 3 && matchedSpan <= end) ? matchedSpan : Math.min(end, 14);
        if (span < 3) {
            lastTriggeredSequence = null;
            return;
        }
        int start = Math.max(0, end - span);
        int count = end - start;
        float[][] snap = new float[count][WakeWordMatcher.EMB_DIM];
        for (int i = 0; i < count; i++) {
            System.arraycopy(embBuf[start + i], 0, snap[i], 0, WakeWordMatcher.EMB_DIM);
        }
        lastTriggeredSequence = snap;
    }

    private StreamTelemetry processStreamChunkLocked(short[] pcm, int offset) {
        WakeWordMatcher.TemplateBundle bundle = activeBundle;
        float threshold = WakeWordMatcher.resolveThreshold(
                sensitivity, bundle != null ? bundle.consistency : 0.80f);
        if (speakerMediaActive) {
            threshold = Math.min(0.89f, threshold + 0.045f);
        }
        long t0 = SystemClock.elapsedRealtime();
        if (!initialized || pcm == null || offset + VAD_CHUNK_SAMPLES > pcm.length) {
            return new StreamTelemetry(0f, false, 0f, 0f, 0f, threshold, bgBaseline, false, 0L, true, 0,
                    lastBatchMs, speakerMediaActive);
        }

        // ---- STAGE 0: Pure-Java 8 kHz Decimated 280-3200 Hz Voice Bandpass + ZCR + Crest Gate (~5 us, 0 ONNX!) ----
        float chunkBandRms = 0f;
        if (ecoGateEnabled && !speechActive) {
            WakeWordMatcher.AcousticStats stats = bandpassFilter.analyzeChunk(pcm, offset, VAD_CHUNK_SAMPLES);
            chunkBandRms = stats.bandRms;
            boolean voiceEnergyHit = WakeWordMatcher.shouldWakeOnnxVadVoiceBand(stats, noiseFloorRms, sensitivity);
            noiseFloorRms = WakeWordMatcher.updateNoiseFloor(noiseFloorRms, stats.bandRms);

            if (voiceEnergyHit) {
                stage0ConsecutiveHits++;
                // Strong voice onset wakes immediately; soft burst requires 2 consecutive chunks (64 ms)
                boolean strongOnset = stats.bandRms >= Math.max(220f, noiseFloorRms * 2.35f) && stats.crestFactor < 6.8f;
                if (stage0ConsecutiveHits >= 2 || strongOnset) {
                    stage0WarmupLeft = STAGE0_WARMUP_CHUNKS;
                } else {
                    pushPreRollLocked(pcm, offset);
                    return new StreamTelemetry(0f, false, 0f, 0f, 0f, threshold, bgBaseline, false,
                            SystemClock.elapsedRealtime() - t0, true, currentOnnxRateLocked(t0),
                            lastBatchMs, speakerMediaActive);
                }
            } else {
                stage0ConsecutiveHits = 0;
                if (stage0WarmupLeft > 0) {
                    stage0WarmupLeft--;
                    if (stage0WarmupLeft == 0) {
                        Arrays.fill(vadState, 0f);
                    }
                } else {
                    pushPreRollLocked(pcm, offset);
                    return new StreamTelemetry(0f, false, 0f, 0f, 0f, threshold, bgBaseline, false,
                            SystemClock.elapsedRealtime() - t0, true, currentOnnxRateLocked(t0),
                            lastBatchMs, speakerMediaActive);
                }
            }
        }

        // ---- STAGE 1: Silero VAD v5 (2x decimated during speech, 4x decimated during >6s monologue/TV!) ----
        float vadProb;
        boolean inMonologueWindow = ecoGateEnabled && speechActive && continuousSpeechStartMs > 0L
                && (t0 - continuousSpeechStartMs) >= MONOLOGUE_SUSPEND_STAGE2_MS
                && segmentPeakScore < (threshold - 0.14f);
        int vadMask = inMonologueWindow ? 3 : 1; // 4x (128 ms) during endless TV/chatter, 2x (64 ms) during speech
        boolean skipVadDecim = ecoGateEnabled && speechActive && hangoverLeft > 2
                && ((activeVadDecimCounter++ & vadMask) != 0);
        if (skipVadDecim) {
            vadProb = lastVadProbCached;
        } else {
            vadProb = runVadChunkLocked(pcm, offset);
            lastVadProbCached = vadProb;
        }

        // Fast non-speech floor learning: steady car/AC/fan roar adapts in ~3s back to 0 ONNX/s!
        if (!speechActive && ecoGateEnabled && vadProb < 0.18f && chunkBandRms > 0f) {
            noiseFloorRms = WakeWordMatcher.adaptNoiseFloorOnNonSpeech(noiseFloorRms, chunkBandRms);
        }

        if (vadProb >= VAD_SPEECH_ONSET || (speechActive && vadProb >= VAD_SPEECH_STAY)) {
            lastSpeechActivityMs = t0;
            if (!speechActive) {
                speechActive = true;
                activeVadDecimCounter = 0;
                continuousSpeechStartMs = t0;
                segmentPeakScore = 0f;
                pendingConfirmFrames = 0;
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
            // Brief natural speech pause while in long monologue resets Stage-2 suspend cleanly
            if (vadProb < 0.22f && continuousSpeechStartMs > 0L
                    && (t0 - continuousSpeechStartMs) >= MONOLOGUE_SUSPEND_STAGE2_MS) {
                continuousSpeechStartMs = t0;
            }
            if (hangoverLeft <= 0) {
                speechActive = false;
                activeVadDecimCounter = 0;
                continuousSpeechStartMs = 0L;
                segmentPeakScore = 0f;
                pendingConfirmFrames = 0;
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
                    SystemClock.elapsedRealtime() - t0, false, currentOnnxRateLocked(t0),
                    lastBatchMs, speakerMediaActive);
        }

        // ---- STAGE 2: Monologue/TV Deep Suspend (-90% ONNX during endless non-matching chatter!) ----
        long continuousMs = continuousSpeechStartMs > 0L ? (t0 - continuousSpeechStartMs) : 0L;
        boolean monologueSuspended = ecoGateEnabled
                && continuousMs >= MONOLOGUE_SUSPEND_STAGE2_MS
                && segmentPeakScore < (threshold - 0.14f)
                && pendingConfirmFrames == 0;
        if (monologueSuspended) {
            // Keep pre-roll fresh, wake Stage-2 instantly if close-mic loudness jumps sharply
            WakeWordMatcher.AcousticStats st = bandpassFilter.analyzeChunk(pcm, offset, VAD_CHUNK_SAMPLES);
            if (st.bandRms >= Math.max(420f, noiseFloorRms * 3.6f) && st.crestFactor < 7.0f) {
                continuousSpeechStartMs = t0;
                pcmQueueLen = 0;
                if (preRollCount > 0) {
                    System.arraycopy(preRoll, 0, pcmQueue, 0, preRollCount);
                    pcmQueueLen = preRollCount;
                }
            } else {
                return new StreamTelemetry(vadProb, true, 0f, 0f, 0f, threshold, bgBaseline, false,
                        SystemClock.elapsedRealtime() - t0, true, currentOnnxRateLocked(t0),
                        lastBatchMs, speakerMediaActive);
            }
        }

        // ---- STAGE 2: Mel + Google 96d + Continuous Talk Backoff + Stage 3 DTW 2.0 ----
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

        // Continuous Talk Backoff: during long uninterrupted speech (>2.8 s) with low match scores,
        // drop Stage-2 embedding stride to 3x (240 ms) to save ~67% active ONNX CPU!
        boolean talkBackoff = ecoGateEnabled
                && continuousSpeechStartMs > 0L
                && (t0 - continuousSpeechStartMs) >= CONTINUOUS_TALK_BACKOFF_MS
                && segmentPeakScore < (threshold - 0.12f)
                && pendingConfirmFrames == 0;
        int effEmbStride = talkBackoff ? (EMB_STRIDE_FRAMES * 3) : EMB_STRIDE_FRAMES;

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

            if (melBufLen >= EMB_WINDOW_FRAMES && melFramesSinceLastEmb >= effEmbStride) {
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
                        float[] activeSpeakerMean = (speakerMeanSamples >= MIN_SPEAKER_MEAN_SAMPLES)
                                ? speakerMeanNorm : null;
                        WakeWordMatcher.Decision dec = WakeWordMatcher.evaluateMultiTemplate(
                                embBuf, embBufLen, bundle, bgBaseline,
                                sensitivity, speakerMediaActive, activeSpeakerMean, dtwScratch);
                        bestScore = dec.consensusScore;
                        bestFirst = dec.firstHalfScore;
                        bestSecond = dec.secondHalfScore;
                        threshold = dec.threshold;
                        lastMatchScore = bestScore;
                        lastFirstHalf = bestFirst;
                        lastSecondHalf = bestSecond;
                        if (bestScore > segmentPeakScore) {
                            segmentPeakScore = bestScore;
                        }

                        long now = SystemClock.elapsedRealtime();
                        boolean confirmedTrigger = false;
                        if (dec.triggered && (now - lastTriggerMs) >= TRIGGER_COOLDOWN_MS) {
                            // Fast-path (~76 ms) on high-margin clean match; 2-frame confirm on borderline or speaker media
                            boolean strongPeak = !speakerMediaActive
                                    && dec.consensusScore >= (dec.threshold + 0.055f)
                                    && dec.discriminativeScore >= 0.60f;
                            if (strongPeak || pendingConfirmFrames >= 1) {
                                confirmedTrigger = true;
                            } else {
                                pendingConfirmFrames = 1;
                            }
                        } else if (pendingConfirmFrames > 0) {
                            // Second frame sustained near threshold confirms borderline genuine wake word
                            if (dec.consensusScore >= (dec.threshold - 0.018f)
                                    && dec.discriminativeScore >= 0.50f
                                    && (now - lastTriggerMs) >= TRIGGER_COOLDOWN_MS) {
                                confirmedTrigger = true;
                            } else {
                                pendingConfirmFrames = 0;
                            }
                        }

                        if (confirmedTrigger) {
                            // Lock 3 — Cross-Modal 10 ms Spectral CMVN-MFCC Verification (< 20 us, runs ONLY on candidate trigger!)
                            if (bundle.hasSpectralTemplates() && melBufLen >= EMB_WINDOW_FRAMES) {
                                float specFloor = WakeWordMatcher.resolveEffectiveSpectralFloor(
                                        sensitivity, dec.consensusScore, dec.threshold,
                                        dec.firstHalfScore, dec.secondHalfScore, activeMicGainDb);
                                if (specFloor > 0f) {
                                    int spanMel = Math.max(EMB_WINDOW_FRAMES,
                                            (Math.max(1, dec.bestMatchedSpan) - 1) * EMB_STRIDE_FRAMES + EMB_WINDOW_FRAMES);
                                    int takeMel = Math.min(melBufLen, spanMel);
                                    float[][] liveSpectral = WakeWordMatcher.extractSpectralContour(
                                            melBuf, melBufLen - takeMel, takeMel);
                                    float specScore = WakeWordMatcher.scoreSpectralTemplates(
                                            liveSpectral, bundle.spectralTemplates, dtwScratch);
                                    if (specScore < specFloor) {
                                        Log.i(TAG, String.format(
                                                "BLOCKED BY LOCK-3 SPECTRAL MFCC: score=%.3f < floor=%.3f (emb=%.3f thr=%.3f gain=%ddB)",
                                                specScore, specFloor, dec.consensusScore, dec.threshold, activeMicGainDb));
                                        confirmedTrigger = false;
                                        pendingConfirmFrames = 0;
                                    }
                                }
                            }
                        }

                        if (confirmedTrigger) {
                            lastTriggerMs = now;
                            pendingConfirmFrames = 0;
                            triggered = true;
                            snapshotTriggeredSequenceLocked(dec.bestMatchedSpan, dec.bestMatchedEnd);
                            Log.i(TAG, String.format(
                                    "WAKE WORD '%s' TRIGGERED! score=%.3f (h1=%.3f h2=%.3f disc=%.3f neg=%.3f thr=%.3f bg=%.3f media=%b)",
                                    bundle.phrase, dec.consensusScore, dec.firstHalfScore,
                                    dec.secondHalfScore, dec.discriminativeScore, dec.hardNegativeScore,
                                    dec.threshold, bgBaseline, speakerMediaActive));
                            speechActive = false;
                            continuousSpeechStartMs = 0L;
                            segmentPeakScore = 0f;
                            hangoverLeft = 0;
                            stage0WarmupLeft = 0;
                            stage0ConsecutiveHits = 0;
                            pcmQueueLen = 0;
                            melBufLen = 0;
                            embBufLen = 0;
                            break;
                        } else if (dec.consensusScore > 0.14f && dec.consensusScore < dec.threshold - 0.04f) {
                            // Faster upward adaptation on ambient look-alike speech + online Channel-B speaker mean
                            boolean nearMiss = dec.consensusScore >= dec.threshold - 0.14f;
                            float bgAlpha = nearMiss ? 0.08f : 0.045f;
                            bgBaseline = (1f - bgAlpha) * bgBaseline + bgAlpha * dec.consensusScore;
                            if (bgBaseline < 0.28f) bgBaseline = 0.28f;
                            if (bgBaseline > 0.70f) bgBaseline = 0.70f;
                            updateSpeakerBaselineLocked(embOut[0], nearMiss ? 0.055f : 0.025f);
                        }
                    }
                }
            }
        }

        long nowEnd = SystemClock.elapsedRealtime();
        return new StreamTelemetry(vadProb, speechActive, bestScore, bestFirst, bestSecond,
                threshold, bgBaseline, triggered, nowEnd - t0, false, currentOnnxRateLocked(nowEnd),
                lastBatchMs, speakerMediaActive);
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
