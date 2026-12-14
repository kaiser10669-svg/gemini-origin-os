package com.kaiserdev.geminitrigger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-JVM Neural Speech Embedding Wake-Word Matcher (Few-Shot KWS).
 *
 * Operates on sequences of 96-dimensional L2-normalized Google Speech Embeddings
 * (from openWakeWord's melspectrogram.onnx + embedding_model.onnx, 80 ms stride).
 *
 * Supports ANY custom wake word in Russian, English, or any other language
 * (default: "Привет Кай") from 3 quick voice recordings:
 *  - Banded Subsequence DTW anchored at the live stream tail (tolerates 0.68x..1.45x speed)
 *  - Split-half structural guard (BOTH first half "Привет" AND second half "Кай" must match)
 *  - Top-2 multi-template consensus (eliminates 1-off accidental matches)
 *  - Adaptive background speech contrast margin (rejects TV/podcasts/ambient conversation)
 *  - Compact binary template storage ("KWV1", ~15 KB on disk)
 */
public final class WakeWordMatcher {

    public static final int EMB_DIM = 96;
    public static final int MAGIC_V1 = 0x4B575631; // "KWV1"
    public static final String DEFAULT_FREE_PHRASE = "Привет Кай";

    public static final int SENSITIVITY_STRICT = 0;
    public static final int SENSITIVITY_BALANCED = 1;
    public static final int SENSITIVITY_SENSITIVE = 2;

    /**
     * Enforces author's branded wake phrase ("Привет Кай") for Free users,
     * unlocking arbitrary custom wake phrases when KaiAssist PRO is active.
     */
    public static String resolveEffectivePhrase(String savedPhrase, boolean isPro) {
        if (!isPro) {
            return DEFAULT_FREE_PHRASE;
        }
        String trimmed = savedPhrase != null ? savedPhrase.trim() : "";
        return trimmed.length() >= 2 ? trimmed : DEFAULT_FREE_PHRASE;
    }

    /**
     * Checks whether a saved voice template bundle is permitted under current license tier.
     * Free tier allows only the branded "Привет Кай" phrase; PRO unlocks any custom phrase.
     */
    public static boolean isBundleAllowed(TemplateBundle bundle, boolean isPro) {
        if (bundle == null || bundle.templates == null || bundle.templates.isEmpty()) {
            return false;
        }
        if (isPro) {
            return true;
        }
        return DEFAULT_FREE_PHRASE.equalsIgnoreCase(bundle.phrase != null ? bundle.phrase.trim() : "");
    }

    private WakeWordMatcher() {}

    public static final class TemplateBundle {
        public final String phrase;
        public final List<float[][]> templates;
        public final float consistency;
        public final long createdAtMs;

        public TemplateBundle(String phrase, List<float[][]> templates, float consistency, long createdAtMs) {
            this.phrase = phrase != null && !phrase.trim().isEmpty() ? phrase.trim() : "Привет Кай";
            this.templates = templates != null ? templates : new ArrayList<float[][]>();
            this.consistency = consistency;
            this.createdAtMs = createdAtMs;
        }

        public int maxTemplateFrames() {
            int max = 0;
            for (float[][] t : templates) {
                if (t != null && t.length > max) max = t.length;
            }
            return max;
        }
    }

    public static final class MatchResult {
        public final float fullScore;
        public final float firstHalfScore;
        public final float secondHalfScore;
        public final int matchedSpan;

        public MatchResult(float fullScore, float firstHalfScore, float secondHalfScore, int matchedSpan) {
            this.fullScore = fullScore;
            this.firstHalfScore = firstHalfScore;
            this.secondHalfScore = secondHalfScore;
            this.matchedSpan = matchedSpan;
        }
    }

    public static final class Decision {
        public final boolean triggered;
        public final float consensusScore;
        public final float firstHalfScore;
        public final float secondHalfScore;
        public final float threshold;
        public final float contrast;

        public Decision(boolean triggered, float consensusScore, float firstHalfScore,
                float secondHalfScore, float threshold, float contrast) {
            this.triggered = triggered;
            this.consensusScore = consensusScore;
            this.firstHalfScore = firstHalfScore;
            this.secondHalfScore = secondHalfScore;
            this.threshold = threshold;
            this.contrast = contrast;
        }
    }

    public static void l2NormalizeInPlace(float[] vec) {
        if (vec == null || vec.length == 0) return;
        double sum = 0.0;
        for (int i = 0; i < vec.length; i++) {
            double v = vec[i];
            sum += v * v;
        }
        if (sum <= 1e-12) return;
        float inv = (float) (1.0 / Math.sqrt(sum));
        for (int i = 0; i < vec.length; i++) {
            vec[i] *= inv;
        }
    }

    /** Cosine similarity of two L2-normalized vectors. */
    public static float cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;
        float dot = 0f;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        if (dot > 1f) return 1f;
        if (dot < -1f) return -1f;
        return dot;
    }

    /**
     * Computes optimal DTW alignment similarity between a live embedding slice
     * [liveStart .. liveEnd) and a template [0 .. T-1], plus split-half scores.
     */
    public static MatchResult scoreAlignedSlice(
            float[][] live, int liveStart, int liveEnd, float[][] template) {
        int m = liveEnd - liveStart;
        int n = template.length;
        if (m <= 0 || n <= 0) {
            return new MatchResult(0f, 0f, 0f, 0);
        }
        if (n == 1) {
            float best = -1f;
            for (int i = 0; i < m; i++) {
                float c = cosine(live[liveStart + i], template[0]);
                if (c > best) best = c;
            }
            float cl = Math.max(0f, best);
            return new MatchResult(cl, cl, cl, m);
        }

        // Standard DTW maximizing average cosine similarity (cost = 1 - cosine)
        // with Sakoe-Chiba band constraint so path cannot warp wildly
        float[][] cost = new float[m][n];
        byte[][] back = new byte[m][n]; // 0=diag, 1=up(live+1), 2=left(tmpl+1)
        float[][] sim = new float[m][n];
        int band = Math.max(3, Math.max(m, n) / 2);

        for (int i = 0; i < m; i++) {
            Arrays.fill(cost[i], Float.POSITIVE_INFINITY);
            int expectedJ = (m == 1) ? 0 : (i * (n - 1)) / (m - 1);
            int jMin = Math.max(0, expectedJ - band);
            int jMax = Math.min(n - 1, expectedJ + band);
            for (int j = jMin; j <= jMax; j++) {
                float s = cosine(live[liveStart + i], template[j]);
                sim[i][j] = s;
                float d = 1f - s;
                if (i == 0 && j == 0) {
                    cost[0][0] = d;
                    back[0][0] = 0;
                } else {
                    float bestPrev = Float.POSITIVE_INFINITY;
                    byte dir = 0;
                    if (i > 0 && j > 0 && cost[i - 1][j - 1] < bestPrev) {
                        bestPrev = cost[i - 1][j - 1];
                        dir = 0;
                    }
                    if (i > 0 && cost[i - 1][j] < bestPrev) {
                        bestPrev = cost[i - 1][j];
                        dir = 1;
                    }
                    if (j > 0 && cost[i][j - 1] < bestPrev) {
                        bestPrev = cost[i][j - 1];
                        dir = 2;
                    }
                    // Diagonal transitions cost slightly less (natural 1:1 speed preference)
                    if (dir != 0 && bestPrev < Float.POSITIVE_INFINITY) {
                        d *= 1.08f;
                    }
                    cost[i][j] = bestPrev + d;
                    back[i][j] = dir;
                }
            }
        }

        if (!Float.isFinite(cost[m - 1][n - 1])) {
            return new MatchResult(0f, 0f, 0f, m);
        }

        // Backtrack to compute exact path mean cosine + first/second half means
        int splitJ = Math.max(1, n / 2);
        float totalSim = 0f;
        int totalSteps = 0;
        float firstSum = 0f;
        int firstCount = 0;
        float secondSum = 0f;
        int secondCount = 0;

        int ci = m - 1;
        int cj = n - 1;
        while (ci >= 0 && cj >= 0) {
            float s = sim[ci][cj];
            totalSim += s;
            totalSteps++;
            if (cj < splitJ) {
                firstSum += s;
                firstCount++;
            } else {
                secondSum += s;
                secondCount++;
            }
            if (ci == 0 && cj == 0) break;
            byte dir = back[ci][cj];
            if (dir == 0) {
                ci--;
                cj--;
            } else if (dir == 1) {
                ci--;
            } else {
                cj--;
            }
        }

        float full = totalSteps > 0 ? Math.max(0f, totalSim / totalSteps) : 0f;
        float first = firstCount > 0 ? Math.max(0f, firstSum / firstCount) : full;
        float second = secondCount > 0 ? Math.max(0f, secondSum / secondCount) : full;
        return new MatchResult(full, first, second, m);
    }

    /**
     * Subsequence tail-anchored DTW: checks if the tail of the live embedding buffer
     * matches the given template across allowed speaking-rate spans (0.68x .. 1.45x).
     */
    public static MatchResult scoreSubsequenceTail(float[][] live, int liveLen, float[][] template) {
        if (live == null || template == null || template.length == 0 || liveLen <= 0) {
            return new MatchResult(0f, 0f, 0f, 0);
        }
        int tLen = template.length;
        int minSpan = Math.max(1, (int) Math.floor(tLen * 0.68f));
        int maxSpan = Math.max(minSpan, (int) Math.ceil(tLen * 1.45f));
        if (liveLen < minSpan) {
            return new MatchResult(0f, 0f, 0f, 0);
        }

        MatchResult best = new MatchResult(0f, 0f, 0f, 0);
        // Check end at liveLen (latest frame) and liveLen - 1 (80 ms trailing silence tolerance)
        int minEnd = Math.max(minSpan, liveLen - 1);
        for (int end = liveLen; end >= minEnd; end--) {
            int maxAllowedSpan = Math.min(maxSpan, end);
            for (int span = minSpan; span <= maxAllowedSpan; span++) {
                MatchResult r = scoreAlignedSlice(live, end - span, end, template);
                if (r.fullScore > best.fullScore) {
                    best = r;
                }
            }
        }
        return best;
    }

    /** Computes base similarity threshold from sensitivity level and user's enrollment consistency. */
    public static float resolveThreshold(int sensitivity, float enrollmentConsistency) {
        float base;
        if (sensitivity == SENSITIVITY_STRICT) {
            base = 0.77f;
        } else if (sensitivity == SENSITIVITY_SENSITIVE) {
            base = 0.66f;
        } else {
            base = 0.72f;
        }
        // Gently adapt to user's own self-consistency (clamped so it never gets unreachable or too loose)
        if (enrollmentConsistency > 0.50f && enrollmentConsistency <= 0.99f) {
            float adaptive = enrollmentConsistency * 0.85f;
            float blended = 0.60f * base + 0.40f * adaptive;
            float minClamp = base - 0.04f;
            float maxClamp = base + 0.05f;
            return Math.max(minClamp, Math.min(maxClamp, blended));
        }
        return base;
    }

    public static float resolveMinContrast(int sensitivity) {
        if (sensitivity == SENSITIVITY_STRICT) return 0.14f;
        if (sensitivity == SENSITIVITY_SENSITIVE) return 0.08f;
        return 0.11f;
    }

    /**
     * Pure-JVM Stage-0 ultra-low-power RMS energy estimator for 16 kHz PCM16 audio (~6 us/chunk).
     * Gates ONNX Silero VAD completely during silence so idle CPU drops to near-zero.
     */
    public static float computeChunkRms(short[] pcm, int offset, int length) {
        if (pcm == null || length <= 0 || offset < 0 || offset + length > pcm.length) return 0f;
        double sumSq = 0.0;
        for (int i = 0; i < length; i++) {
            double s = pcm[offset + i];
            sumSq += s * s;
        }
        return (float) Math.sqrt(sumSq / length);
    }

    /**
     * Pure-JVM adaptive noise floor update: drops fast in quiet rooms, rises slowly in
     * constant ambient noise (car/fan), and stays clamped to safe acoustic bounds.
     */
    public static float updateNoiseFloor(float currentFloor, float chunkRms) {
        float clamped = Math.max(45f, Math.min(1600f, currentFloor <= 0f ? 110f : currentFloor));
        float next;
        if (chunkRms < clamped) {
            next = 0.92f * clamped + 0.08f * chunkRms;
        } else if (chunkRms < clamped * 1.45f) {
            next = 0.992f * clamped + 0.008f * chunkRms;
        } else {
            next = clamped; // Loud speech burst must NOT drag noise floor upward
        }
        return Math.max(45f, Math.min(1600f, next));
    }

    /** Returns true when Stage-0 acoustic energy is strong enough to wake Stage-1 ONNX VAD. */
    public static boolean shouldWakeOnnxVad(float chunkRms, float noiseFloorRms, int sensitivity) {
        float mult = sensitivity == SENSITIVITY_SENSITIVE ? 1.38f
                : (sensitivity == SENSITIVITY_STRICT ? 1.72f : 1.52f);
        float minFloor = sensitivity == SENSITIVITY_SENSITIVE ? 72f
                : (sensitivity == SENSITIVITY_STRICT ? 115f : 90f);
        float gate = Math.max(minFloor, noiseFloorRms * mult);
        return chunkRms >= gate;
    }

    /**
     * Multi-template evaluation with top-2 consensus, split-half structural guard,
     * and adaptive background contrast margin.
     */
    public static Decision evaluateMultiTemplate(
            float[][] live,
            int liveLen,
            List<float[][]> templates,
            float bgBaseline,
            int sensitivity,
            float enrollmentConsistency) {
        float threshold = resolveThreshold(sensitivity, enrollmentConsistency);
        float minContrast = resolveMinContrast(sensitivity);
        if (templates == null || templates.isEmpty() || live == null || liveLen <= 0) {
            return new Decision(false, 0f, 0f, 0f, threshold, 0f);
        }

        MatchResult best1 = null;
        MatchResult best2 = null;
        for (int i = 0; i < templates.size(); i++) {
            float[][] tmpl = templates.get(i);
            if (tmpl == null || tmpl.length == 0) continue;
            MatchResult r = scoreSubsequenceTail(live, liveLen, tmpl);
            if (best1 == null || r.fullScore > best1.fullScore) {
                best2 = best1;
                best1 = r;
            } else if (best2 == null || r.fullScore > best2.fullScore) {
                best2 = r;
            }
        }
        if (best1 == null) {
            return new Decision(false, 0f, 0f, 0f, threshold, 0f);
        }

        float consensus;
        float firstHalf;
        float secondHalf;
        if (best2 != null) {
            consensus = 0.55f * best1.fullScore + 0.45f * best2.fullScore;
            firstHalf = 0.55f * best1.firstHalfScore + 0.45f * best2.firstHalfScore;
            secondHalf = 0.55f * best1.secondHalfScore + 0.45f * best2.secondHalfScore;
        } else {
            consensus = best1.fullScore;
            firstHalf = best1.firstHalfScore;
            secondHalf = best1.secondHalfScore;
        }

        float clampedBg = Math.max(0.20f, Math.min(0.64f, bgBaseline));
        float contrast = consensus - clampedBg;
        float halfFloor = threshold - 0.09f;

        boolean pass = consensus >= threshold
                && firstHalf >= halfFloor
                && secondHalf >= halfFloor
                && contrast >= minContrast;

        return new Decision(pass, consensus, firstHalf, secondHalf, threshold, contrast);
    }

    /**
     * Evaluates pairwise DTW similarity across enrollment samples to verify
     * all recordings actually represent the same wake phrase.
     */
    public static float computePairwiseConsistency(List<float[][]> templates) {
        if (templates == null || templates.size() < 2) return 0f;
        float sum = 0f;
        int pairs = 0;
        for (int i = 0; i < templates.size(); i++) {
            float[][] a = templates.get(i);
            if (a == null || a.length == 0) continue;
            for (int j = i + 1; j < templates.size(); j++) {
                float[][] b = templates.get(j);
                if (b == null || b.length == 0) continue;
                MatchResult r1 = scoreAlignedSlice(a, 0, a.length, b);
                MatchResult r2 = scoreAlignedSlice(b, 0, b.length, a);
                sum += 0.5f * (r1.fullScore + r2.fullScore);
                pairs++;
            }
        }
        return pairs > 0 ? (sum / pairs) : 0f;
    }

    /** Atomic binary save of enrolled templates ("KWV1"). */
    public static void saveBundle(File file, TemplateBundle bundle) throws IOException {
        if (file == null || bundle == null) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File tmp = new File(file.getAbsolutePath() + ".tmp");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
        try {
            out.writeInt(MAGIC_V1);
            out.writeUTF(bundle.phrase);
            out.writeFloat(bundle.consistency);
            out.writeLong(bundle.createdAtMs);
            out.writeInt(bundle.templates.size());
            for (float[][] tmpl : bundle.templates) {
                int frames = tmpl != null ? tmpl.length : 0;
                out.writeInt(frames);
                for (int f = 0; f < frames; f++) {
                    float[] vec = tmpl[f];
                    out.writeInt(vec.length);
                    for (int k = 0; k < vec.length; k++) {
                        out.writeFloat(vec[k]);
                    }
                }
            }
            out.flush();
        } finally {
            out.close();
        }
        if (file.exists()) {
            file.delete();
        }
        if (!tmp.renameTo(file)) {
            throw new IOException("Failed to rename wake-word templates file");
        }
    }

    /** Loads enrolled wake-word template bundle, or null if absent/corrupt. */
    public static TemplateBundle loadBundle(File file) {
        if (file == null || !file.exists() || file.length() < 16) return null;
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
            int magic = in.readInt();
            if (magic != MAGIC_V1) return null;
            String phrase = in.readUTF();
            float consistency = in.readFloat();
            long createdAt = in.readLong();
            int count = in.readInt();
            if (count <= 0 || count > 10) return null;
            List<float[][]> list = new ArrayList<float[][]>(count);
            for (int i = 0; i < count; i++) {
                int frames = in.readInt();
                if (frames <= 0 || frames > 80) return null;
                float[][] tmpl = new float[frames][];
                for (int f = 0; f < frames; f++) {
                    int dim = in.readInt();
                    if (dim != EMB_DIM) return null;
                    float[] vec = new float[dim];
                    for (int k = 0; k < dim; k++) {
                        vec[k] = in.readFloat();
                    }
                    l2NormalizeInPlace(vec);
                    tmpl[f] = vec;
                }
                list.add(tmpl);
            }
            return new TemplateBundle(phrase, list, consistency, createdAt);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) {}
            }
        }
    }
}
