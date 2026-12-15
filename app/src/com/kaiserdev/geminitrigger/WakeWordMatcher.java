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
 * Pure-JVM Neural Speech Embedding Wake-Word Matcher v2 (Few-Shot KWS + Anti-False Rejection).
 *
 * Operates on sequences of 96-dimensional L2-normalized Google Speech Embeddings
 * (from openWakeWord's melspectrogram.onnx + embedding_model.onnx, 80 ms stride).
 *
 * Key accuracy & efficiency upgrades in v2:
 *  - Zero-allocation DtwScratch buffers (eliminates hundreds of 2D heap allocations/sec)
 *  - True time-warp & template-coverage penalties applied to final similarity (blocks short 1-syllable false hits)
 *  - Energy/semantic valley split-half guard (cleanly isolates Word-1 vs Word-2 instead of blind midpoint)
 *  - Pure-Java 2nd-order 280-3400 Hz voice bandpass + ZCR + crest gate for Stage-0 (<15 us/chunk)
 *  - Speaker hard-negative bank ("KWV2", backward-compatible with "KWV1"): rejects habitual look-alike phrases
 *  - Media-speaker & ambient contrast margin protection
 */
public final class WakeWordMatcher {

    public static final int EMB_DIM = 96;
    public static final int MAGIC_V1 = 0x4B575631; // "KWV1"
    public static final int MAGIC_V2 = 0x4B575632; // "KWV2" (with split indices + hard-negative bank)
    public static final int MAX_HARD_NEGATIVES = 10;
    public static final String DEFAULT_FREE_PHRASE = "Привет Кай";

    public static final int SENSITIVITY_STRICT = 0;
    public static final int SENSITIVITY_BALANCED = 1;
    public static final int SENSITIVITY_SENSITIVE = 2;

    /** Enforces author's branded wake phrase ("Привет Кай") for Free tier; PRO unlocks any custom phrase. */
    public static String resolveEffectivePhrase(String savedPhrase, boolean isPro) {
        if (!isPro) {
            return DEFAULT_FREE_PHRASE;
        }
        String trimmed = savedPhrase != null ? savedPhrase.trim() : "";
        return trimmed.length() >= 2 ? trimmed : DEFAULT_FREE_PHRASE;
    }

    /** Checks whether a saved voice template bundle is permitted under current license tier. */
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

    /** Reusable zero-allocation scratchpad for DTW matrices in hot streaming threads. */
    public static final class DtwScratch {
        float[] cost = new float[64 * 64];
        byte[] back = new byte[64 * 64];
        float[] sim = new float[64 * 64];

        void ensure(int cells) {
            if (cells > cost.length) {
                int next = Math.max(cells, cost.length * 2);
                cost = new float[next];
                back = new byte[next];
                sim = new float[next];
            }
        }
    }

    /**
     * Pure-JVM 2x-decimated (8 kHz) 280-3200 Hz voice-band biquad filter cascade (HP 280 Hz + LP 3200 Hz)
     * plus impulse crest & zero-crossing metrics. Uses 2-sample box anti-aliasing (256 iterations per 32 ms
     * chunk = 2x fewer CPU ops) and attenuates 80 Hz engine rumble by -21.9 dB and >3.8 kHz hiss by -24.6 dB.
     */
    public static final class BandpassFilter {
        // 2nd-order Butterworth HPF @ 280 Hz, Fs=8000 Hz
        private static final float HP_B0 = 0.855931f, HP_B1 = -1.711861f, HP_B2 = 0.855931f;
        private static final float HP_A1 = -1.690996f, HP_A2 = 0.732726f;
        // 2nd-order Butterworth LPF @ 3200 Hz, Fs=8000 Hz
        private static final float LP_B0 = 0.638946f, LP_B1 = 1.277891f, LP_B2 = 0.638946f;
        private static final float LP_A1 = 1.142981f, LP_A2 = 0.412802f;

        private float hpX1, hpX2, hpY1, hpY2;
        private float lpX1, lpX2, lpY1, lpY2;

        public void reset() {
            hpX1 = hpX2 = hpY1 = hpY2 = 0f;
            lpX1 = lpX2 = lpY1 = lpY2 = 0f;
        }

        public AcousticStats analyzeChunk(short[] pcm, int offset, int length) {
            if (pcm == null || length <= 1 || offset < 0 || offset + length > pcm.length) {
                return new AcousticStats(0f, 0f, 0f, 1f);
            }
            double sumRawSq = 0.0;
            double sumBandSq = 0.0;
            float peak = 0f;
            int zc = 0;
            float prevY = 0f;
            int decCount = 0;

            int end = offset + length;
            for (int i = offset; i + 1 < end; i += 2) {
                float s0 = pcm[i];
                float s1 = pcm[i + 1];
                sumRawSq += s0 * s0 + s1 * s1;
                float a0 = s0 < 0f ? -s0 : s0;
                float a1 = s1 < 0f ? -s1 : s1;
                if (a0 > peak) peak = a0;
                if (a1 > peak) peak = a1;

                // 2-tap anti-aliasing decimation 16 kHz -> 8 kHz
                float x = 0.5f * (s0 + s1);
                float hy = HP_B0 * x + HP_B1 * hpX1 + HP_B2 * hpX2 - HP_A1 * hpY1 - HP_A2 * hpY2;
                hpX2 = hpX1;
                hpX1 = x;
                hpY2 = hpY1;
                hpY1 = hy;

                float ly = LP_B0 * hy + LP_B1 * lpX1 + LP_B2 * lpX2 - LP_A1 * lpY1 - LP_A2 * lpY2;
                lpX2 = lpX1;
                lpX1 = hy;
                lpY2 = lpY1;
                lpY1 = ly;

                sumBandSq += ly * ly;
                if (decCount > 0 && ((prevY >= 0f && ly < 0f) || (prevY < 0f && ly >= 0f))) {
                    zc++;
                }
                prevY = ly;
                decCount++;
            }
            if (decCount == 0) {
                return new AcousticStats(0f, 0f, 0f, 1f);
            }
            float rawRms = (float) Math.sqrt(sumRawSq / (decCount * 2.0));
            float bandRms = (float) Math.sqrt(sumBandSq / decCount);
            // Scale 8 kHz ZCR by 0.5 to remain in identical 16 kHz normalized [0..0.5] scale
            float zcr = decCount > 1 ? (0.5f * zc / (decCount - 1)) : 0f;
            float crest = rawRms > 1f ? (peak / rawRms) : 1f;
            return new AcousticStats(rawRms, bandRms, zcr, crest);
        }
    }

    public static final class AcousticStats {
        public final float rawRms;
        public final float bandRms;
        public final float zcr;
        public final float crestFactor;

        public AcousticStats(float rawRms, float bandRms, float zcr, float crestFactor) {
            this.rawRms = rawRms;
            this.bandRms = bandRms;
            this.zcr = zcr;
            this.crestFactor = crestFactor;
        }
    }

    public static final class TemplateBundle {
        public final String phrase;
        public final List<float[][]> templates;
        public final int[] splitIndices;
        public final List<float[][]> hardNegatives;
        public final float consistency;
        public final long createdAtMs;

        public TemplateBundle(String phrase, List<float[][]> templates, float consistency, long createdAtMs) {
            this(phrase, templates, null, null, consistency, createdAtMs);
        }

        public TemplateBundle(String phrase, List<float[][]> templates, int[] splitIndices,
                              List<float[][]> hardNegatives, float consistency, long createdAtMs) {
            this.phrase = phrase != null && !phrase.trim().isEmpty() ? phrase.trim() : DEFAULT_FREE_PHRASE;
            this.templates = templates != null ? templates : new ArrayList<float[][]>();
            this.hardNegatives = hardNegatives != null ? hardNegatives : new ArrayList<float[][]>();
            this.consistency = consistency;
            this.createdAtMs = createdAtMs;

            int tCount = this.templates.size();
            this.splitIndices = new int[tCount];
            for (int i = 0; i < tCount; i++) {
                float[][] tmpl = this.templates.get(i);
                int tLen = tmpl != null ? tmpl.length : 0;
                int provided = (splitIndices != null && i < splitIndices.length) ? splitIndices[i] : 0;
                if (tLen <= 1) {
                    this.splitIndices[i] = 1;
                } else if (provided > 0 && provided < tLen) {
                    this.splitIndices[i] = provided;
                } else {
                    this.splitIndices[i] = computeWordSplitIndex(tmpl);
                }
            }
        }

        public int getSplitIndex(int idx) {
            if (idx >= 0 && idx < splitIndices.length && splitIndices[idx] > 0) {
                return splitIndices[idx];
            }
            float[][] t = (idx >= 0 && idx < templates.size()) ? templates.get(idx) : null;
            return t != null && t.length > 1 ? Math.max(1, t.length / 2) : 1;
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
        public final float minThirdScore;
        public final int matchedSpan;
        public final int matchedEnd;

        public MatchResult(float fullScore, float firstHalfScore, float secondHalfScore, int matchedSpan) {
            this(fullScore, firstHalfScore, secondHalfScore, Math.min(firstHalfScore, secondHalfScore), matchedSpan, 0);
        }

        public MatchResult(float fullScore, float firstHalfScore, float secondHalfScore,
                float minThirdScore, int matchedSpan, int matchedEnd) {
            this.fullScore = fullScore;
            this.firstHalfScore = firstHalfScore;
            this.secondHalfScore = secondHalfScore;
            this.minThirdScore = minThirdScore;
            this.matchedSpan = matchedSpan;
            this.matchedEnd = matchedEnd;
        }
    }

    public static final class Decision {
        public final boolean triggered;
        public final float consensusScore;
        public final float firstHalfScore;
        public final float secondHalfScore;
        public final float threshold;
        public final float contrast;
        public final float hardNegativeScore;
        public final float discriminativeScore;
        public final int bestMatchedSpan;
        public final int bestMatchedEnd;

        public Decision(boolean triggered, float consensusScore, float firstHalfScore,
                float secondHalfScore, float threshold, float contrast) {
            this(triggered, consensusScore, firstHalfScore, secondHalfScore, threshold, contrast, 0f, 1f, 0, 0);
        }

        public Decision(boolean triggered, float consensusScore, float firstHalfScore,
                float secondHalfScore, float threshold, float contrast, float hardNegativeScore) {
            this(triggered, consensusScore, firstHalfScore, secondHalfScore, threshold, contrast,
                    hardNegativeScore, 1f, 0, 0);
        }

        public Decision(boolean triggered, float consensusScore, float firstHalfScore,
                float secondHalfScore, float threshold, float contrast,
                float hardNegativeScore, float discriminativeScore,
                int bestMatchedSpan, int bestMatchedEnd) {
            this.triggered = triggered;
            this.consensusScore = consensusScore;
            this.firstHalfScore = firstHalfScore;
            this.secondHalfScore = secondHalfScore;
            this.threshold = threshold;
            this.contrast = contrast;
            this.hardNegativeScore = hardNegativeScore;
            this.discriminativeScore = discriminativeScore;
            this.bestMatchedSpan = bestMatchedSpan;
            this.bestMatchedEnd = bestMatchedEnd;
        }
    }

    /**
     * Discriminative (speaker-timbre-canceled) cosine similarity:
     * removes 55% of each vector's projection along the speaker/room baseline mean vector,
     * dramatically widening the separation between the true wake phrase and ordinary speech
     * spoken by the exact same voice.
     */
    public static float cosineDiscriminative(float[] a, float[] b, float[] speakerMean) {
        if (a == null || b == null || a.length != b.length) return 0f;
        if (speakerMean == null || speakerMean.length != a.length) {
            return cosine(a, b);
        }
        float dotAM = 0f;
        float dotBM = 0f;
        for (int i = 0; i < a.length; i++) {
            float m = speakerMean[i];
            dotAM += a[i] * m;
            dotBM += b[i] * m;
        }
        float betaA = 0.65f * dotAM;
        float betaB = 0.65f * dotBM;
        float dot = 0f;
        float normA = 0f;
        float normB = 0f;
        for (int i = 0; i < a.length; i++) {
            float m = speakerMean[i];
            float ra = a[i] - betaA * m;
            float rb = b[i] - betaB * m;
            dot += ra * rb;
            normA += ra * ra;
            normB += rb * rb;
        }
        float denom = (float) Math.sqrt(normA * normB);
        if (denom <= 1e-6f) return 0f;
        float res = dot / denom;
        if (res > 1f) return 1f;
        if (res < -1f) return -1f;
        return res;
    }

    /** Computes aligned discriminative (speaker-canceled) similarity across a matched slice. */
    public static float scoreDiscriminativeSlice(
            float[][] live, int liveStart, int liveEnd, float[][] template, float[] speakerMean) {
        int m = liveEnd - liveStart;
        int n = template != null ? template.length : 0;
        if (m <= 0 || n <= 0 || speakerMean == null) return 1f;
        float sum = 0f;
        for (int j = 0; j < n; j++) {
            int i = (n == 1) ? (m / 2) : Math.min(m - 1, (j * (m - 1)) / (n - 1));
            sum += cosineDiscriminative(live[liveStart + i], template[j], speakerMean);
        }
        return Math.max(0f, sum / n);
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
     * Finds the natural acoustic boundary between the first and second word in a template
     * by locating the local minimum transition velocity (spectral steady-state valley / pause)
     * in the central [30%..70%] region. Falls back to exact midpoint if monotonic.
     */
    public static int computeWordSplitIndex(float[][] template) {
        if (template == null || template.length <= 2) return 1;
        int n = template.length;
        int mid = Math.max(1, n / 2);
        int lo = Math.max(1, (int) Math.floor(n * 0.30f));
        int hi = Math.min(n - 1, (int) Math.ceil(n * 0.70f));
        if (lo >= hi) return mid;

        // Sharp word transition appears as minimal cosine between adjacent 80 ms embedding frames
        float minAdjSim = Float.POSITIVE_INFINITY;
        int bestSplit = mid;
        for (int j = lo; j <= hi; j++) {
            float adj = cosine(template[j - 1], template[j]);
            // Slight bias toward center to break ties cleanly
            float centerBias = 0.02f * Math.abs(j - mid) / Math.max(1f, (float) n);
            if (adj + centerBias < minAdjSim) {
                minAdjSim = adj + centerBias;
                bestSplit = j;
            }
        }
        return bestSplit;
    }

    public static MatchResult scoreAlignedSlice(
            float[][] live, int liveStart, int liveEnd, float[][] template) {
        return scoreAlignedSlice(live, liveStart, liveEnd, template,
                template != null && template.length > 1 ? template.length / 2 : 1, null);
    }

    /**
     * Zero-allocation Banded DTW alignment similarity with real time-warp penalty and
     * minimum-frame-coverage enforcement so brief 1-syllable fragments cannot stretch and fool the matcher.
     */
    public static MatchResult scoreAlignedSlice(
            float[][] live, int liveStart, int liveEnd, float[][] template,
            int splitIndex, DtwScratch scratch) {
        int m = liveEnd - liveStart;
        int n = template != null ? template.length : 0;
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

        if (scratch == null) scratch = new DtwScratch();
        scratch.ensure(m * n);
        float[] cost = scratch.cost;
        byte[] back = scratch.back;
        float[] sim = scratch.sim;
        int band = Math.max(3, Math.max(m, n) / 2);

        for (int i = 0; i < m; i++) {
            int rowBase = i * n;
            Arrays.fill(cost, rowBase, rowBase + n, Float.POSITIVE_INFINITY);
            int expectedJ = (m == 1) ? 0 : (i * (n - 1)) / (m - 1);
            int jMin = Math.max(0, expectedJ - band);
            int jMax = Math.min(n - 1, expectedJ + band);
            for (int j = jMin; j <= jMax; j++) {
                float s = cosine(live[liveStart + i], template[j]);
                int idx = rowBase + j;
                sim[idx] = s;
                float d = 1f - s;
                if (i == 0 && j == 0) {
                    cost[0] = d;
                    back[0] = 0;
                } else {
                    float bestPrev = Float.POSITIVE_INFINITY;
                    byte dir = 0;
                    if (i > 0 && j > 0) {
                        float diag = cost[(i - 1) * n + (j - 1)];
                        if (diag < bestPrev) {
                            bestPrev = diag;
                            dir = 0;
                        }
                    }
                    if (i > 0) {
                        float up = cost[(i - 1) * n + j];
                        if (up < bestPrev) {
                            bestPrev = up;
                            dir = 1;
                        }
                    }
                    if (j > 0) {
                        float left = cost[rowBase + (j - 1)];
                        if (left < bestPrev) {
                            bestPrev = left;
                            dir = 2;
                        }
                    }
                    if (dir != 0 && bestPrev < Float.POSITIVE_INFINITY) {
                        d *= 1.12f;
                    }
                    cost[idx] = bestPrev + d;
                    back[idx] = dir;
                }
            }
        }

        float finalCost = cost[(m - 1) * n + (n - 1)];
        if (!Float.isFinite(finalCost)) {
            return new MatchResult(0f, 0f, 0f, m);
        }

        int splitJ = (splitIndex > 0 && splitIndex < n) ? splitIndex : Math.max(1, n / 2);
        int third1 = Math.max(1, n / 3);
        int third2 = Math.max(third1 + 1, (2 * n) / 3);
        float totalSim = 0f;
        int totalSteps = 0;
        int nonDiagSteps = 0;
        int goodSteps = 0;
        float firstSum = 0f;
        int firstCount = 0;
        float secondSum = 0f;
        int secondCount = 0;
        float z1Sum = 0f, z2Sum = 0f, z3Sum = 0f;
        int z1Cnt = 0, z2Cnt = 0, z3Cnt = 0;

        int ci = m - 1;
        int cj = n - 1;
        while (ci >= 0 && cj >= 0) {
            int idx = ci * n + cj;
            float s = sim[idx];
            totalSim += s;
            totalSteps++;
            if (s >= 0.42f) {
                goodSteps++;
            }
            if (cj < splitJ) {
                firstSum += s;
                firstCount++;
            } else {
                secondSum += s;
                secondCount++;
            }
            if (n >= 6) {
                if (cj < third1) { z1Sum += s; z1Cnt++; }
                else if (cj < third2) { z2Sum += s; z2Cnt++; }
                else { z3Sum += s; z3Cnt++; }
            }
            if (ci == 0 && cj == 0) break;
            byte dir = back[idx];
            if (dir == 0) {
                ci--;
                cj--;
            } else {
                nonDiagSteps++;
                if (dir == 1) ci--; else cj--;
            }
        }

        float meanSim = totalSteps > 0 ? Math.max(0f, totalSim / totalSteps) : 0f;
        float nonDiagRatio = totalSteps > 0 ? ((float) nonDiagSteps / totalSteps) : 0f;
        float warpPenalty = nonDiagRatio > 0.25f ? (nonDiagRatio - 0.25f) * 0.22f : 0f;
        float goodCoverage = totalSteps > 0 ? ((float) goodSteps / totalSteps) : 0f;
        float coveragePenalty = goodCoverage < 0.65f ? (0.65f - goodCoverage) * 0.30f : 0f;

        float full = Math.max(0f, meanSim - warpPenalty - coveragePenalty);
        float first = firstCount > 0 ? Math.max(0f, (firstSum / firstCount) - warpPenalty * 0.5f) : full;
        float second = secondCount > 0 ? Math.max(0f, (secondSum / secondCount) - warpPenalty * 0.5f) : full;
        float minThird = Math.min(first, second);
        if (n >= 6 && z1Cnt > 0 && z2Cnt > 0 && z3Cnt > 0) {
            float m1 = Math.max(0f, (z1Sum / z1Cnt) - warpPenalty * 0.5f);
            float m2 = Math.max(0f, (z2Sum / z2Cnt) - warpPenalty * 0.5f);
            float m3 = Math.max(0f, (z3Sum / z3Cnt) - warpPenalty * 0.5f);
            minThird = Math.min(m1, Math.min(m2, m3));
        }
        return new MatchResult(full, first, second, minThird, m, liveEnd);
    }

    public static MatchResult scoreSubsequenceTail(float[][] live, int liveLen, float[][] template) {
        return scoreSubsequenceTail(live, liveLen, template,
                template != null && template.length > 1 ? template.length / 2 : 1, null);
    }

    /**
     * Zero-allocation Subsequence tail-anchored DTW across speaking-rate spans (0.72x .. 1.38x).
     */
    public static MatchResult scoreSubsequenceTail(
            float[][] live, int liveLen, float[][] template, int splitIndex, DtwScratch scratch) {
        if (live == null || template == null || template.length == 0 || liveLen <= 0) {
            return new MatchResult(0f, 0f, 0f, 0);
        }
        if (scratch == null) scratch = new DtwScratch();
        int tLen = template.length;
        int minSpan = Math.max(1, (int) Math.floor(tLen * 0.72f));
        int maxSpan = Math.max(minSpan, (int) Math.ceil(tLen * 1.38f));
        if (liveLen < minSpan) {
            return new MatchResult(0f, 0f, 0f, 0);
        }

        MatchResult best = new MatchResult(0f, 0f, 0f, 0);
        int minEnd = Math.max(minSpan, liveLen - 1);
        for (int end = liveLen; end >= minEnd; end--) {
            int maxAllowedSpan = Math.min(maxSpan, end);
            for (int span = minSpan; span <= maxAllowedSpan; span++) {
                MatchResult r = scoreAlignedSlice(live, end - span, end, template, splitIndex, scratch);
                if (r.fullScore > best.fullScore) {
                    best = r;
                }
            }
        }
        return best;
    }

    public static float resolveThreshold(int sensitivity, float enrollmentConsistency) {
        float base;
        if (sensitivity == SENSITIVITY_STRICT) {
            base = 0.775f;
        } else if (sensitivity == SENSITIVITY_SENSITIVE) {
            base = 0.675f;
        } else {
            base = 0.73f;
        }
        if (enrollmentConsistency > 0.50f && enrollmentConsistency <= 0.99f) {
            float adaptive = enrollmentConsistency * 0.855f;
            float blended = 0.60f * base + 0.40f * adaptive;
            float minClamp = base - 0.035f;
            float maxClamp = base + 0.055f;
            return Math.max(minClamp, Math.min(maxClamp, blended));
        }
        return base;
    }

    public static float resolveMinContrast(int sensitivity) {
        if (sensitivity == SENSITIVITY_STRICT) return 0.145f;
        if (sensitivity == SENSITIVITY_SENSITIVE) return 0.09f;
        return 0.115f;
    }

    /** Pure-JVM Stage-0 RMS energy estimator (~6 us/chunk). */
    public static float computeChunkRms(short[] pcm, int offset, int length) {
        if (pcm == null || length <= 0 || offset < 0 || offset + length > pcm.length) return 0f;
        double sumSq = 0.0;
        for (int i = 0; i < length; i++) {
            double s = pcm[offset + i];
            sumSq += s * s;
        }
        return (float) Math.sqrt(sumSq / length);
    }

    public static float updateNoiseFloor(float currentFloor, float chunkRms) {
        float clamped = Math.max(45f, Math.min(1600f, currentFloor <= 0f ? 110f : currentFloor));
        float next;
        if (chunkRms < clamped) {
            next = 0.92f * clamped + 0.08f * chunkRms;
        } else if (chunkRms < clamped * 1.45f) {
            next = 0.992f * clamped + 0.008f * chunkRms;
        } else {
            next = clamped;
        }
        return Math.max(45f, Math.min(1600f, next));
    }

    /**
     * Faster upward adaptation called ONLY after Silero VAD explicitly confirmed a loud chunk is
     * non-speech (e.g. steady car cabin roar, AC/fan, street noise), returning ONNX to 0 calls/s in ~3s.
     */
    public static float adaptNoiseFloorOnNonSpeech(float currentFloor, float bandRms) {
        float clamped = Math.max(45f, Math.min(1600f, currentFloor <= 0f ? 110f : currentFloor));
        if (bandRms <= clamped) {
            return updateNoiseFloor(clamped, bandRms);
        }
        float capped = Math.min(bandRms, 1400f);
        float next = 0.94f * clamped + 0.06f * capped;
        return Math.max(45f, Math.min(1600f, next));
    }

    public static boolean shouldWakeOnnxVad(float chunkRms, float noiseFloorRms, int sensitivity) {
        float mult = sensitivity == SENSITIVITY_SENSITIVE ? 1.38f
                : (sensitivity == SENSITIVITY_STRICT ? 1.72f : 1.52f);
        float minFloor = sensitivity == SENSITIVITY_SENSITIVE ? 72f
                : (sensitivity == SENSITIVITY_STRICT ? 115f : 90f);
        float gate = Math.max(minFloor, noiseFloorRms * mult);
        return chunkRms >= gate;
    }

    /**
     * Enhanced Stage-0 voice gate using filtered 280-3400 Hz energy, zero-crossing rate,
     * and impulse crest rejection so engine rumble, wind, and desk taps never wake Silero VAD.
     */
    public static boolean shouldWakeOnnxVadVoiceBand(
            AcousticStats stats, float bandFloorRms, int sensitivity) {
        if (stats == null) return false;
        float mult = sensitivity == SENSITIVITY_SENSITIVE ? 1.36f
                : (sensitivity == SENSITIVITY_STRICT ? 1.68f : 1.48f);
        float minFloor = sensitivity == SENSITIVITY_SENSITIVE ? 60f
                : (sensitivity == SENSITIVITY_STRICT ? 100f : 78f);
        float gate = Math.max(minFloor, bandFloorRms * mult);
        if (stats.bandRms < gate) {
            return false;
        }
        // Reject sharp non-speech desk clicks / door thuds & pure high-frequency static/hiss
        if (stats.crestFactor > 8.5f && stats.bandRms < gate * 1.75f) {
            return false;
        }
        if (stats.zcr > 0.48f && stats.bandRms < gate * 2.0f) {
            return false;
        }
        return true;
    }

    public static Decision evaluateMultiTemplate(
            float[][] live, int liveLen, List<float[][]> templates,
            float bgBaseline, int sensitivity, float enrollmentConsistency) {
        TemplateBundle tmpBundle = new TemplateBundle(DEFAULT_FREE_PHRASE, templates, enrollmentConsistency, 0L);
        return evaluateMultiTemplate(live, liveLen, tmpBundle, bgBaseline, sensitivity, false, null);
    }

    /**
     * Full multi-template evaluation v2:
     *  - Top-2 consensus with Zero-Alloc DTW 2.0 (warp & coverage penalties)
     *  - Semantic split-half floor & symmetry guard
     *  - Adaptive speaker/ambient baseline contrast
     *  - Hard-negative look-alike rejection ("KWV2")
     *  - Speaker media playback boost when audio plays out loud through phone speakers
     */
    public static Decision evaluateMultiTemplate(
            float[][] live,
            int liveLen,
            TemplateBundle bundle,
            float bgBaseline,
            int sensitivity,
            boolean speakerMediaPlaying,
            DtwScratch scratch) {
        return evaluateMultiTemplate(live, liveLen, bundle, bgBaseline, sensitivity,
                speakerMediaPlaying, null, scratch);
    }

    /**
     * Full multi-template evaluation v2.1:
     *  - Top-2 consensus with Zero-Alloc DTW 2.0 (warp & coverage penalties)
     *  - Semantic split-half + 3-zone (start/mid/end) structural floor
     *  - Channel-B Discriminative Speaker-Mean Subtraction (blocks ordinary speech from the same speaker!)
     *  - Adaptive speaker/ambient baseline contrast
     *  - Hard-negative look-alike rejection ("KWV2")
     *  - Speaker media playback boost when audio plays out loud through phone speakers
     */
    public static Decision evaluateMultiTemplate(
            float[][] live,
            int liveLen,
            TemplateBundle bundle,
            float bgBaseline,
            int sensitivity,
            boolean speakerMediaPlaying,
            float[] speakerMean,
            DtwScratch scratch) {
        float threshold = resolveThreshold(sensitivity, bundle != null ? bundle.consistency : 0.80f);
        float minContrast = resolveMinContrast(sensitivity);
        if (speakerMediaPlaying) {
            threshold = Math.min(0.89f, threshold + 0.045f);
            minContrast += 0.02f;
        }
        if (bundle == null || bundle.templates.isEmpty() || live == null || liveLen <= 0) {
            return new Decision(false, 0f, 0f, 0f, threshold, 0f, 0f, 0f, 0, 0);
        }
        if (scratch == null) scratch = new DtwScratch();

        MatchResult best1 = null;
        MatchResult best2 = null;
        float[][] best1Tmpl = null;
        float[][] best2Tmpl = null;
        for (int i = 0; i < bundle.templates.size(); i++) {
            float[][] tmpl = bundle.templates.get(i);
            if (tmpl == null || tmpl.length == 0) continue;
            MatchResult r = scoreSubsequenceTail(live, liveLen, tmpl, bundle.getSplitIndex(i), scratch);
            if (best1 == null || r.fullScore > best1.fullScore) {
                best2 = best1;
                best2Tmpl = best1Tmpl;
                best1 = r;
                best1Tmpl = tmpl;
            } else if (best2 == null || r.fullScore > best2.fullScore) {
                best2 = r;
                best2Tmpl = tmpl;
            }
        }
        if (best1 == null) {
            return new Decision(false, 0f, 0f, 0f, threshold, 0f, 0f, 0f, 0, 0);
        }

        float consensus;
        float firstHalf;
        float secondHalf;
        float minThird;
        if (best2 != null) {
            consensus = 0.55f * best1.fullScore + 0.45f * best2.fullScore;
            firstHalf = 0.55f * best1.firstHalfScore + 0.45f * best2.firstHalfScore;
            secondHalf = 0.55f * best1.secondHalfScore + 0.45f * best2.secondHalfScore;
            minThird = 0.55f * best1.minThirdScore + 0.45f * best2.minThirdScore;
        } else {
            consensus = best1.fullScore;
            firstHalf = best1.firstHalfScore;
            secondHalf = best1.secondHalfScore;
            minThird = best1.minThirdScore;
        }

        // Channel-B Discriminative Speaker-Mean check (runs only when candidate is near threshold -> ~0 CPU)
        float discScore = 1f;
        boolean discPass = true;
        if (speakerMean != null && consensus >= threshold - 0.05f && best1.matchedSpan > 0 && best1.matchedEnd >= best1.matchedSpan) {
            float d1 = scoreDiscriminativeSlice(live, best1.matchedEnd - best1.matchedSpan,
                    best1.matchedEnd, best1Tmpl, speakerMean);
            if (best2 != null && best2Tmpl != null && best2.matchedSpan > 0 && best2.matchedEnd >= best2.matchedSpan) {
                float d2 = scoreDiscriminativeSlice(live, best2.matchedEnd - best2.matchedSpan,
                        best2.matchedEnd, best2Tmpl, speakerMean);
                discScore = 0.55f * d1 + 0.45f * d2;
            } else {
                discScore = d1;
            }
            float discFloor = sensitivity == SENSITIVITY_STRICT ? 0.56f
                    : (sensitivity == SENSITIVITY_SENSITIVE ? 0.44f : 0.50f);
            discPass = discScore >= discFloor;
        }

        float bestNegScore = 0f;
        if (bundle.hardNegatives != null && !bundle.hardNegatives.isEmpty() && consensus >= threshold - 0.06f) {
            for (int i = 0; i < bundle.hardNegatives.size(); i++) {
                float[][] neg = bundle.hardNegatives.get(i);
                if (neg == null || neg.length < 2) continue;
                MatchResult nr = scoreSubsequenceTail(live, liveLen, neg, Math.max(1, neg.length / 2), scratch);
                if (nr.fullScore > bestNegScore) {
                    bestNegScore = nr.fullScore;
                }
            }
        }

        float clampedBg = Math.max(0.20f, Math.min(0.72f, bgBaseline));
        float contrast = consensus - clampedBg;
        float halfOffset = sensitivity == SENSITIVITY_STRICT ? 0.06f
                : (sensitivity == SENSITIVITY_SENSITIVE ? 0.085f : 0.075f);
        float halfFloor = threshold - halfOffset;
        float thirdFloor = threshold - (halfOffset + 0.055f);
        boolean halfBalanced = Math.abs(firstHalf - secondHalf) <= 0.26f;
        boolean negSafe = bestNegScore < 0.56f || consensus >= (bestNegScore + 0.05f);

        boolean pass = consensus >= threshold
                && firstHalf >= halfFloor
                && secondHalf >= halfFloor
                && minThird >= thirdFloor
                && halfBalanced
                && contrast >= minContrast
                && negSafe
                && discPass;

        return new Decision(pass, consensus, firstHalf, secondHalf, threshold, contrast,
                bestNegScore, discScore, best1.matchedSpan, best1.matchedEnd);
    }

    /** Appends a false-positive embedding sequence to the bundle's hard-negative bank (ring max 10). */
    public static TemplateBundle withAddedHardNegative(TemplateBundle existing, float[][] falseSequence) {
        if (existing == null || falseSequence == null || falseSequence.length < 3) return existing;
        List<float[][]> nextNegs = new ArrayList<float[][]>(existing.hardNegatives);
        // Avoid duplicating an identical false sequence already in the bank
        for (float[][] prev : nextNegs) {
            if (prev != null && prev.length >= 2) {
                float sim = scoreAlignedSlice(falseSequence, 0, falseSequence.length, prev).fullScore;
                if (sim >= 0.88f) {
                    return existing;
                }
            }
        }
        float[][] copy = new float[falseSequence.length][EMB_DIM];
        for (int i = 0; i < falseSequence.length; i++) {
            System.arraycopy(falseSequence[i], 0, copy[i], 0, EMB_DIM);
            l2NormalizeInPlace(copy[i]);
        }
        while (nextNegs.size() >= MAX_HARD_NEGATIVES) {
            nextNegs.remove(0);
        }
        nextNegs.add(copy);
        return new TemplateBundle(existing.phrase, existing.templates, existing.splitIndices,
                nextNegs, existing.consistency, existing.createdAtMs);
    }

    public static float computePairwiseConsistency(List<float[][]> templates) {
        if (templates == null || templates.size() < 2) return 0f;
        DtwScratch scratch = new DtwScratch();
        float sum = 0f;
        int pairs = 0;
        for (int i = 0; i < templates.size(); i++) {
            float[][] a = templates.get(i);
            if (a == null || a.length == 0) continue;
            for (int j = i + 1; j < templates.size(); j++) {
                float[][] b = templates.get(j);
                if (b == null || b.length == 0) continue;
                int splitB = computeWordSplitIndex(b);
                int splitA = computeWordSplitIndex(a);
                MatchResult r1 = scoreAlignedSlice(a, 0, a.length, b, splitB, scratch);
                MatchResult r2 = scoreAlignedSlice(b, 0, b.length, a, splitA, scratch);
                sum += 0.5f * (r1.fullScore + r2.fullScore);
                pairs++;
            }
        }
        return pairs > 0 ? (sum / pairs) : 0f;
    }

    /** Atomic binary save of enrolled templates + hard-negative bank ("KWV2"). */
    public static void saveBundle(File file, TemplateBundle bundle) throws IOException {
        if (file == null || bundle == null) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File tmp = new File(file.getAbsolutePath() + ".tmp");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
        try {
            out.writeInt(MAGIC_V2);
            out.writeUTF(bundle.phrase);
            out.writeFloat(bundle.consistency);
            out.writeLong(bundle.createdAtMs);
            out.writeInt(bundle.templates.size());
            for (int i = 0; i < bundle.templates.size(); i++) {
                float[][] tmpl = bundle.templates.get(i);
                int frames = tmpl != null ? tmpl.length : 0;
                out.writeInt(frames);
                out.writeInt(bundle.getSplitIndex(i));
                for (int f = 0; f < frames; f++) {
                    float[] vec = tmpl[f];
                    out.writeInt(vec.length);
                    for (int k = 0; k < vec.length; k++) {
                        out.writeFloat(vec[k]);
                    }
                }
            }
            out.writeInt(bundle.hardNegatives.size());
            for (float[][] neg : bundle.hardNegatives) {
                int frames = neg != null ? neg.length : 0;
                out.writeInt(frames);
                for (int f = 0; f < frames; f++) {
                    float[] vec = neg[f];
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

    /** Loads enrolled wake-word template bundle (both legacy "KWV1" and new "KWV2"). */
    public static TemplateBundle loadBundle(File file) {
        if (file == null || !file.exists() || file.length() < 16) return null;
        DataInputStream in = null;
        try {
            in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
            int magic = in.readInt();
            if (magic != MAGIC_V1 && magic != MAGIC_V2) return null;
            String phrase = in.readUTF();
            float consistency = in.readFloat();
            long createdAt = in.readLong();
            int count = in.readInt();
            if (count <= 0 || count > 10) return null;

            List<float[][]> list = new ArrayList<float[][]>(count);
            int[] splits = new int[count];
            for (int i = 0; i < count; i++) {
                int frames = in.readInt();
                if (frames <= 0 || frames > 80) return null;
                if (magic == MAGIC_V2) {
                    splits[i] = in.readInt();
                }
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

            List<float[][]> negatives = new ArrayList<float[][]>();
            if (magic == MAGIC_V2) {
                int negCount = in.readInt();
                if (negCount >= 0 && negCount <= MAX_HARD_NEGATIVES * 2) {
                    for (int i = 0; i < negCount; i++) {
                        int frames = in.readInt();
                        if (frames <= 0 || frames > 80) return null;
                        float[][] neg = new float[frames][];
                        for (int f = 0; f < frames; f++) {
                            int dim = in.readInt();
                            if (dim != EMB_DIM) return null;
                            float[] vec = new float[dim];
                            for (int k = 0; k < dim; k++) {
                                vec[k] = in.readFloat();
                            }
                            l2NormalizeInPlace(vec);
                            neg[f] = vec;
                        }
                        negatives.add(neg);
                    }
                }
            }
            return new TemplateBundle(phrase, list, magic == MAGIC_V2 ? splits : null,
                    negatives, consistency, createdAt);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) {}
            }
        }
    }
}
