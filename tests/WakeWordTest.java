import com.kaiserdev.geminitrigger.VivoNativeAiHelper;
import com.kaiserdev.geminitrigger.WakeWordMatcher;
import com.kaiserdev.geminitrigger.drivers.engine.OriginOsExecutionEngine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Pure-JVM unit tests for BOTH Voice Activation engines:
 *  1) WakeWordMatcher (Subsequence DTW, split-half structural guard, top-2 consensus,
 *     adaptive background contrast, enrollment consistency, KWV1 binary persistence)
 *  2) OriginOsExecutionEngine Hi Jovi / Xiao V voice-wakeup disambiguation & settings latch
 */
public final class WakeWordTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(boolean cond, String label) {
        if (cond) {
            passed++;
        } else {
            failed++;
            System.err.println("FAIL: " + label);
        }
    }

    private static float[][] makeSyntheticPhrase(long seed, int frames) {
        Random rnd = new Random(seed);
        float[][] seq = new float[frames][WakeWordMatcher.EMB_DIM];
        for (int t = 0; t < frames; t++) {
            for (int k = 0; k < WakeWordMatcher.EMB_DIM; k++) {
                // Smooth trajectory simulating sequential phonemes ("При-вет-Кай")
                double base = Math.sin((t + 1) * 0.45 + k * 0.17 + (seed % 17));
                seq[t][k] = (float) (base + 0.18 * rnd.nextGaussian());
            }
            WakeWordMatcher.l2NormalizeInPlace(seq[t]);
        }
        return seq;
    }

    private static float[][] perturb(float[][] src, long seed, float noiseScale, int targetFrames) {
        Random rnd = new Random(seed);
        float[][] out = new float[targetFrames][WakeWordMatcher.EMB_DIM];
        for (int t = 0; t < targetFrames; t++) {
            int srcIdx = Math.min(src.length - 1, (int) Math.round((t * (src.length - 1.0)) / Math.max(1, targetFrames - 1)));
            for (int k = 0; k < WakeWordMatcher.EMB_DIM; k++) {
                out[t][k] = src[srcIdx][k] + (float) (noiseScale * rnd.nextGaussian());
            }
            WakeWordMatcher.l2NormalizeInPlace(out[t]);
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        // 1) Synthetic "Привет Кай" enrollment templates (3 takes with natural speed & noise jitter)
        float[][] proto = makeSyntheticPhrase(42L, 10);
        List<float[][]> enrolled = new ArrayList<float[][]>();
        enrolled.add(perturb(proto, 101L, 0.045f, 9));
        enrolled.add(perturb(proto, 102L, 0.050f, 10));
        enrolled.add(perturb(proto, 103L, 0.045f, 11));

        float consistency = WakeWordMatcher.computePairwiseConsistency(enrolled);
        check(consistency > 0.78f && consistency <= 1.0f,
                "Enrollment pairwise consistency high (" + consistency + ")");

        // 2) Live stream containing ambient noise followed by "Привет Кай" at the tail (1.2x slower)
        float[][] liveHit = new float[22][];
        float[][] ambient = makeSyntheticPhrase(999L, 10);
        for (int i = 0; i < 10; i++) liveHit[i] = ambient[i];
        float[][] spoken = perturb(proto, 202L, 0.05f, 12);
        for (int i = 0; i < 12; i++) liveHit[10 + i] = spoken[i];

        WakeWordMatcher.Decision decHit = WakeWordMatcher.evaluateMultiTemplate(
                liveHit, liveHit.length, enrolled, 0.42f, WakeWordMatcher.SENSITIVITY_BALANCED, consistency);
        check(decHit.triggered, "Exact wake phrase at tail triggers (score=" + decHit.consensusScore
                + ", h1=" + decHit.firstHalfScore + ", h2=" + decHit.secondHalfScore + ", thr=" + decHit.threshold + ")");
        check(decHit.firstHalfScore > 0.72f && decHit.secondHalfScore > 0.72f,
                "Both halves ('Привет' and 'Кай') match strongly");

        // 3) Unrelated Russian speech MUST NOT trigger
        float[][] unrelated = makeSyntheticPhrase(7777L, 18);
        WakeWordMatcher.Decision decMiss = WakeWordMatcher.evaluateMultiTemplate(
                unrelated, unrelated.length, enrolled, 0.42f, WakeWordMatcher.SENSITIVITY_SENSITIVE, consistency);
        check(!decMiss.triggered, "Unrelated speech does not trigger (score=" + decMiss.consensusScore + ")");

        // 4) Half-match impostor ("Привет всем" -> first half matches, second half unrelated) MUST NOT trigger!
        float[][] halfImpostor = new float[10][];
        float[][] otherEnd = makeSyntheticPhrase(5555L, 5);
        for (int i = 0; i < 5; i++) halfImpostor[i] = perturb(proto, 301L, 0.03f, 10)[i];
        for (int i = 0; i < 5; i++) halfImpostor[5 + i] = otherEnd[i];
        WakeWordMatcher.Decision decHalf = WakeWordMatcher.evaluateMultiTemplate(
                halfImpostor, halfImpostor.length, enrolled, 0.40f, WakeWordMatcher.SENSITIVITY_BALANCED, consistency);
        check(!decHalf.triggered, "Half-match ('Привет всем') rejected by split-half guard (h1="
                + decHalf.firstHalfScore + ", h2=" + decHalf.secondHalfScore + ")");

        // 5) Binary persistence round-trip ("KWV1")
        File tmp = File.createTempFile("kai_kws_test_", ".bin");
        try {
            WakeWordMatcher.TemplateBundle orig = new WakeWordMatcher.TemplateBundle(
                    "Привет Кай", enrolled, consistency, 1797267125000L);
            WakeWordMatcher.saveBundle(tmp, orig);
            WakeWordMatcher.TemplateBundle loaded = WakeWordMatcher.loadBundle(tmp);
            check(loaded != null, "Loaded bundle non-null");
            check("Привет Кай".equals(loaded.phrase), "Phrase UTF-8 preserved");
            check(loaded.templates.size() == 3, "Template count preserved");
            check(Math.abs(loaded.consistency - consistency) < 1e-5f, "Consistency preserved");
            check(WakeWordMatcher.cosine(loaded.templates.get(0)[0], enrolled.get(0)[0]) > 0.9999f,
                    "Embedding vectors preserved bit-accurately");
        } finally {
            tmp.delete();
        }

        // 6) Variant 1: Hi Jovi / Xiao V voice-wakeup disambiguation & settings protection
        check(OriginOsExecutionEngine.isVoiceWakeupSettingsClass("com.vivo.voicewakeup.activities.WakeupSettingsActivity"),
                "WakeupSettingsActivity recognized as settings");
        check(OriginOsExecutionEngine.isVoiceWakeupSettingsClass("com.vivo.voicewakeup.activities.VoiceprintTrainingActivity"),
                "VoiceprintTrainingActivity recognized as settings");
        check(OriginOsExecutionEngine.isVoiceWakeupSettingsClass("com.vivo.voicewakeup.activities.WakeupWordSelectActivity"),
                "WakeupWordSelectActivity recognized as settings");
        check(!OriginOsExecutionEngine.isVoiceWakeupSettingsClass("com.vivo.ai.copilot.floating.dialog.AbstractDialog"),
                "AbstractDialog is NOT VoiceWakeup settings");

        check(OriginOsExecutionEngine.isVoiceWakeupCopilotTrigger(5000L, 4200L, 0L, false, "AbstractDialog"),
                "Recent com.vivo.voicewakeup signal classifies trigger as voice wakeup");
        check(OriginOsExecutionEngine.isVoiceWakeupCopilotTrigger(5000L, 0L, 4100L, true, "AbstractDialog"),
                "Locked screen-on followed by Copilot classifies trigger as voice wakeup");
        check(!OriginOsExecutionEngine.isVoiceWakeupCopilotTrigger(15000L, 4200L, 0L, false, "AbstractDialog"),
                "Normal unlocked power-button hold (stale voice signal) is NOT misclassified as voice wakeup");

        // 7) Stage-0 Eco RMS Gate & Adaptive Noise Floor
        short[] quietRoom = new short[512];
        for (int i = 0; i < 512; i++) quietRoom[i] = (short) ((i % 2 == 0) ? 28 : -28);
        float quietRms = WakeWordMatcher.computeChunkRms(quietRoom, 0, 512);
        check(quietRms > 25f && quietRms < 35f, "Quiet room RMS ~28 (" + quietRms + ")");
        check(!WakeWordMatcher.shouldWakeOnnxVad(quietRms, 100f, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Quiet room stays gated (0 ONNX calls)");

        short[] speechChunk = new short[512];
        for (int i = 0; i < 512; i++) speechChunk[i] = (short) Math.round(1400.0 * Math.sin(i * 0.25));
        float speechRms = WakeWordMatcher.computeChunkRms(speechChunk, 0, 512);
        check(WakeWordMatcher.shouldWakeOnnxVad(speechRms, 100f, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Normal voice (~990 RMS) wakes Stage-1 Silero VAD immediately");
        float floorAfterSpeech = WakeWordMatcher.updateNoiseFloor(100f, speechRms);
        check(floorAfterSpeech == 100f, "Loud speech burst does NOT drag noise floor upward");
        float floorInQuiet = WakeWordMatcher.updateNoiseFloor(200f, quietRms);
        check(floorInQuiet < 200f, "Noise floor adapts downward cleanly in quiet room");

        // 8) Free ("Привет Кай") vs PRO (any custom phrase) licensing gate
        check("Привет Кай".equals(WakeWordMatcher.resolveEffectivePhrase("Джарвис", false)),
                "Free tier enforces branded 'Привет Кай' phrase");
        check("Джарвис".equals(WakeWordMatcher.resolveEffectivePhrase("Джарвис", true)),
                "PRO tier unlocks custom wake phrase");
        WakeWordMatcher.TemplateBundle freeBundle = new WakeWordMatcher.TemplateBundle("Привет Кай", enrolled, consistency, 1L);
        WakeWordMatcher.TemplateBundle customBundle = new WakeWordMatcher.TemplateBundle("Джарвис", enrolled, consistency, 1L);
        check(WakeWordMatcher.isBundleAllowed(freeBundle, false), "Free user can run enrolled 'Привет Кай' bundle");
        check(!WakeWordMatcher.isBundleAllowed(customBundle, false), "Free user blocked from running custom PRO phrase bundle");
        check(WakeWordMatcher.isBundleAllowed(customBundle, true), "PRO user allowed to run custom phrase bundle");

        // 9) Vivo Native AI Eraser unban without VPN is gated behind KaiAssist PRO
        check(!VivoNativeAiHelper.isEraserUnbanPermitted(false), "Vivo NPU AI Eraser unban blocked when PRO is inactive");
        check(VivoNativeAiHelper.isEraserUnbanPermitted(true), "Vivo NPU AI Eraser unban permitted when PRO is active");

        System.out.println("WakeWordTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
