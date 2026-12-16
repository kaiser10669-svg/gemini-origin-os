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

        // 10) Stage-0 280-3400 Hz Voice Bandpass + Crest + ZCR gate (rejects car rumble & desk clicks)
        WakeWordMatcher.BandpassFilter bp = new WakeWordMatcher.BandpassFilter();
        short[] carRumble = new short[512];
        for (int i = 0; i < 512; i++) carRumble[i] = (short) Math.round(1500.0 * Math.sin(2.0 * Math.PI * 80.0 * i / 16000.0));
        // Settle filter over 2 chunks
        bp.analyzeChunk(carRumble, 0, 512);
        WakeWordMatcher.AcousticStats rumbleStats = bp.analyzeChunk(carRumble, 0, 512);
        check(rumbleStats.bandRms < rumbleStats.rawRms * 0.25f,
                "280-3400 Hz bandpass attenuates 80 Hz engine rumble by >12 dB (" + rumbleStats.bandRms + " vs " + rumbleStats.rawRms + ")");

        bp.reset();
        short[] deskClick = new short[512];
        deskClick[120] = 28000;
        deskClick[121] = -24000;
        WakeWordMatcher.AcousticStats clickStats = bp.analyzeChunk(deskClick, 0, 512);
        check(clickStats.crestFactor > 8.5f, "Sharp desk click exhibits high crest factor (" + clickStats.crestFactor + ")");

        bp.reset();
        short[] voiceFormant = new short[512];
        for (int i = 0; i < 512; i++) {
            double v = 1200.0 * Math.sin(2.0 * Math.PI * 750.0 * i / 16000.0)
                    + 900.0 * Math.sin(2.0 * Math.PI * 1450.0 * i / 16000.0);
            voiceFormant[i] = (short) Math.round(v);
        }
        bp.analyzeChunk(voiceFormant, 0, 512);
        WakeWordMatcher.AcousticStats voiceStats = bp.analyzeChunk(voiceFormant, 0, 512);
        check(WakeWordMatcher.shouldWakeOnnxVadVoiceBand(voiceStats, 100f, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Speech formant signal (750+1450 Hz) cleanly wakes Stage-0 voice-band gate");

        // 11) Channel-B Speaker-Timbre Cancellation (blocks ordinary speech from the exact same voice!)
        float[] speakerVoice = new float[96];
        speakerVoice[0] = 1f;
        WakeWordMatcher.l2NormalizeInPlace(speakerVoice);

        float[][] sameSpeakerTrue = new float[10][96];
        float[][] sameSpeakerFalse = new float[10][96];
        for (int f = 0; f < 10; f++) {
            // Heavy 87% speaker timbre dominance: raw cosine between ANY two phrases of this voice is ~0.76!
            sameSpeakerTrue[f][0] = 0.87f;
            sameSpeakerTrue[f][10 + f] = 0.493f;
            WakeWordMatcher.l2NormalizeInPlace(sameSpeakerTrue[f]);

            // Different word spoken by the EXACT same speaker
            sameSpeakerFalse[f][0] = 0.87f;
            sameSpeakerFalse[f][40 + f] = 0.493f;
            WakeWordMatcher.l2NormalizeInPlace(sameSpeakerFalse[f]);
        }
        List<float[][]> spkTemplates = new ArrayList<float[][]>();
        spkTemplates.add(sameSpeakerTrue);
        spkTemplates.add(sameSpeakerTrue);
        spkTemplates.add(sameSpeakerTrue);
        WakeWordMatcher.TemplateBundle spkBundle = new WakeWordMatcher.TemplateBundle(
                "Привет Кай", spkTemplates, 0.92f, 1L);
        WakeWordMatcher.DtwScratch scratch = new WakeWordMatcher.DtwScratch();

        WakeWordMatcher.Decision decSpkFalseNoChB = WakeWordMatcher.evaluateMultiTemplate(
                sameSpeakerFalse, sameSpeakerFalse.length, spkBundle, 0.42f,
                WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
        WakeWordMatcher.Decision decSpkTrue = WakeWordMatcher.evaluateMultiTemplate(
                sameSpeakerTrue, sameSpeakerTrue.length, spkBundle, 0.42f,
                WakeWordMatcher.SENSITIVITY_BALANCED, false, speakerVoice, scratch);
        WakeWordMatcher.Decision decSpkFalse = WakeWordMatcher.evaluateMultiTemplate(
                sameSpeakerFalse, sameSpeakerFalse.length, spkBundle, 0.42f,
                WakeWordMatcher.SENSITIVITY_BALANCED, false, speakerVoice, scratch);
        check(decSpkFalseNoChB.consensusScore > 0.74f && !decSpkFalseNoChB.triggered,
                "KWS v3 Lock 2 blocks heavy same-speaker timbre even without Channel-B (raw=" + decSpkFalseNoChB.consensusScore + ", disc=" + decSpkFalseNoChB.discriminativeScore + ")");
        check(decSpkTrue.triggered && decSpkTrue.discriminativeScore > 0.90f,
                "Channel-B keeps genuine wake phrase high (" + decSpkTrue.discriminativeScore + ")");
        check(!decSpkFalse.triggered && decSpkFalse.discriminativeScore < 0.35f,
                "Channel-B crushes same-speaker ordinary speech (" + decSpkFalse.discriminativeScore + ")");

        // Also run quick latency benchmark on Zero-Alloc DTW 2.0 (100 evaluations)
        long tBench0 = System.nanoTime();
        for (int r = 0; r < 100; r++) {
            WakeWordMatcher.evaluateMultiTemplate(
                    sameSpeakerTrue, sameSpeakerTrue.length, spkBundle, 0.42f,
                    WakeWordMatcher.SENSITIVITY_BALANCED, false, speakerVoice, scratch);
        }
        double usPerEval = (System.nanoTime() - tBench0) / 100_000.0;
        System.out.println("Zero-Alloc DTW 2.0 + Channel-B avg: " + String.format(java.util.Locale.US, "%.1f us/eval", usPerEval));

        // 12) DTW Warp & Coverage Penalty (blocks stretched 1-syllable fragment)
        float[][] oneSyllableStretch = new float[8][96];
        for (int f = 0; f < 8; f++) {
            // Only the very first phoneme matches; remaining frames are unrelated noise
            if (f == 0) {
                System.arraycopy(sameSpeakerTrue[0], 0, oneSyllableStretch[f], 0, 96);
            } else {
                oneSyllableStretch[f][70 + (f % 10)] = 1f;
            }
        }
        WakeWordMatcher.MatchResult stretchRes = WakeWordMatcher.scoreAlignedSlice(
                oneSyllableStretch, 0, 8, sameSpeakerTrue, 5, scratch);
        check(stretchRes.fullScore < 0.45f, "Stretched single-syllable fragment heavily penalized (" + stretchRes.fullScore + ")");

        // 13) 3-Zone Structural Guard (matching start + end with mismatched middle rejected)
        float[][] hollowMiddle = new float[10][96];
        for (int f = 0; f < 10; f++) {
            if (f >= 3 && f <= 6) {
                hollowMiddle[f][80 + f] = 1f;
            } else {
                System.arraycopy(sameSpeakerTrue[f], 0, hollowMiddle[f], 0, 96);
            }
        }
        WakeWordMatcher.Decision decHollow = WakeWordMatcher.evaluateMultiTemplate(
                hollowMiddle, 10, spkBundle, 0.40f,
                WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
        check(!decHollow.triggered, "3-zone guard blocks start+end match with mismatched middle");

        // 14) Hard-Negative Bank (KWV2 save/reload & look-alike rejection)
        float[][] lookAlike = new float[10][96];
        for (int f = 0; f < 10; f++) {
            // 82% similar to wake phrase -> would trigger before banning!
            for (int k = 0; k < 96; k++) lookAlike[f][k] = 0.85f * sameSpeakerTrue[f][k];
            lookAlike[f][60 + f] += 0.52f;
            WakeWordMatcher.l2NormalizeInPlace(lookAlike[f]);
        }
        WakeWordMatcher.Decision beforeBan = WakeWordMatcher.evaluateMultiTemplate(
                lookAlike, 10, spkBundle, 0.40f,
                WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
        check(beforeBan.triggered, "Close look-alike triggers before hard-negative ban (" + beforeBan.consensusScore + ")");

        WakeWordMatcher.TemplateBundle bannedBundle = WakeWordMatcher.withAddedHardNegative(spkBundle, lookAlike);
        File kwv2File = File.createTempFile("kwv2_test_", ".bin");
        try {
            WakeWordMatcher.saveBundle(kwv2File, bannedBundle);
            WakeWordMatcher.TemplateBundle loadedV2 = WakeWordMatcher.loadBundle(kwv2File);
            check(loadedV2 != null && loadedV2.hardNegatives.size() == 1,
                    "KWV2 save/load preserves hard-negative bank");
            WakeWordMatcher.Decision afterBan = WakeWordMatcher.evaluateMultiTemplate(
                    lookAlike, 10, loadedV2, 0.40f,
                    WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
            WakeWordMatcher.Decision genuineAfterBan = WakeWordMatcher.evaluateMultiTemplate(
                    sameSpeakerTrue, 10, loadedV2, 0.40f,
                    WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
            check(!afterBan.triggered, "Banned look-alike is strictly rejected by KWV2 hard-negative bank");
            check(genuineAfterBan.triggered, "Genuine wake phrase still triggers cleanly after adding hard negative");
        } finally {
            kwv2File.delete();
        }

        // 15) Speaker Media Boost + 3-Tier Ultra Idle Batch Scheduler
        WakeWordMatcher.Decision mediaBoosted = WakeWordMatcher.evaluateMultiTemplate(
                lookAlike, 10, spkBundle, 0.40f,
                WakeWordMatcher.SENSITIVITY_BALANCED, true, null, scratch);
        check(mediaBoosted.threshold > beforeBan.threshold + 0.04f,
                "Speaker media playback elevates threshold by +0.045 (" + mediaBoosted.threshold + " vs " + beforeBan.threshold + ")");

        check(com.kaiserdev.geminitrigger.CustomWakeWordEngine.resolveRecommendedBatchSamples(true, true, 50000L) == 512,
                "Active speech uses 32 ms (512 samples)");
        check(com.kaiserdev.geminitrigger.CustomWakeWordEngine.resolveRecommendedBatchSamples(true, false, 1000L) == 2048,
                "Short silence uses 128 ms (2048 samples)");
        check(com.kaiserdev.geminitrigger.CustomWakeWordEngine.resolveRecommendedBatchSamples(true, false, 6000L) == 4096,
                "Deep silence (>=4s) uses 256 ms (4096 samples)");
        check(com.kaiserdev.geminitrigger.CustomWakeWordEngine.resolveRecommendedBatchSamples(true, false, 20000L) == 8192,
                "Ultra silence (>=15s) uses 512 ms (8192 samples = 1.95 wakeups/s)");
        check(com.kaiserdev.geminitrigger.CustomWakeWordEngine.resolveRecommendedBatchSamples(true, false, 40000L) == 10240,
                "Super silence (>=35s) uses 640 ms (10240 samples = 1.56 wakeups/s)");

        // 16) Zero-Drain Smart Window power policy (99% less battery: AudioRecord CLOSED outside 10s window!)
        check(com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(true, true, false, 10_000L, 20_000L),
                "Smart Window listens inside active 10s window (screen ON & unlocked)");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(true, true, false, 21_000L, 20_000L),
                "Smart Window CLOSES AudioRecord (0.00 mA!) immediately after 10s window expires");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(true, false, false, 10_000L, 20_000L),
                "Smart Window stays CLOSED on lockscreen notifications");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(false, false, false, 10_000L, 20_000L),
                "Smart Window stays CLOSED (0.00 mA) when screen OFF unplugged");
        check(com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(false, false, true, 50_000L, 0L),
                "Smart Window stays continuously active while on charger (0% battery drain)");

        // Legacy Hybrid Smart policy (ZERO WakeLock on battery — even with A2DP watch/BT!)
        check(com.kaiserdev.geminitrigger.WakeWordService.shouldListenInHybridSmart(true, true, false, false),
                "Hybrid listens when screen ON & unlocked");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInHybridSmart(true, false, false, false),
                "Hybrid sleeps on lockscreen notifications (screen ON but locked, unplugged)");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInHybridSmart(false, false, false, false),
                "Hybrid sleeps at 0% when screen OFF unplugged (Hi Jovi DSP takes over)");
        check(com.kaiserdev.geminitrigger.WakeWordService.shouldListenInHybridSmart(false, false, true, false),
                "Hybrid listens when screen OFF on charger");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInHybridSmart(false, false, false, true),
                "Hybrid sleeps at 0% when screen OFF unplugged even with BT/smartwatch (zero WakeLock!)");

        // 17) Stage-0 non-speech noise floor adaptation (car/fan/AC returns to 0 ONNX/s within ~3s)
        float carFloor = 65f;
        for (int i = 0; i < 90; i++) {
            carFloor = WakeWordMatcher.adaptNoiseFloorOnNonSpeech(carFloor, 260f);
        }
        check(carFloor > 240f, "Non-speech steady car/fan noise adapts floor smoothly (" + carFloor + ")");
        WakeWordMatcher.AcousticStats steadyCar = new WakeWordMatcher.AcousticStats(300f, 260f, 0.14f, 2.2f);
        check(!WakeWordMatcher.shouldWakeOnnxVadVoiceBand(steadyCar, carFloor, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Adapted noise floor returns steady car/fan noise back to 0 ONNX/s");

        // 18) KWS v3 Lock 1: 8 kHz harmonicity & voice-band ratio rejects broadband fan/rain/rustle at 0 ONNX/s
        WakeWordMatcher.AcousticStats fanNoise = new WakeWordMatcher.AcousticStats(260f, 150f, 0.25f, 2.8f, 0.58f, 0.11f);
        check(!WakeWordMatcher.shouldWakeOnnxVadVoiceBand(fanNoise, 80f, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Lock 1 rejects broadband unvoiced fan/rain noise (harmonicity=0.11)");
        WakeWordMatcher.AcousticStats pocketRustle = new WakeWordMatcher.AcousticStats(900f, 180f, 0.12f, 3.2f, 0.20f, 0.35f);
        check(!WakeWordMatcher.shouldWakeOnnxVadVoiceBand(pocketRustle, 80f, WakeWordMatcher.SENSITIVITY_BALANCED),
                "Lock 1 rejects out-of-band wind/pocket rustle (voiceBandRatio=0.20)");
        WakeWordMatcher.AcousticStats realVoiced = new WakeWordMatcher.AcousticStats(320f, 250f, 0.14f, 3.1f, 0.78f, 0.68f);
        check(WakeWordMatcher.shouldWakeOnnxVadVoiceBand(realVoiced, 80f, WakeWordMatcher.SENSITIVITY_STRICT),
                "Lock 1 passes genuine voiced speech cleanly (ratio=0.78, harmonicity=0.68)");

        // 19) KWS v3 Lock 2: Dynamic Within-Phrase Trajectory Cosine rejects same-voice different words at COLD START (speakerMean=null!)
        float[] voiceTimbre = basis(90);
        float[][] wakeWithVoice = new float[10][];
        float[][] fakeSameVoice = new float[10][];
        for (int f = 0; f < 10; f++) {
            float[] w = new float[96];
            float[] fk = new float[96];
            float[] contentWake = f < 5 ? basis(10) : basis(20);
            float[] contentFake = f < 5 ? basis(30) : basis(40);
            for (int k = 0; k < 96; k++) {
                w[k] = 0.88f * voiceTimbre[k] + 0.475f * contentWake[k];
                fk[k] = 0.88f * voiceTimbre[k] + 0.475f * contentFake[k];
            }
            WakeWordMatcher.l2NormalizeInPlace(w);
            WakeWordMatcher.l2NormalizeInPlace(fk);
            wakeWithVoice[f] = w;
            fakeSameVoice[f] = fk;
        }
        float[] dynTrue = WakeWordMatcher.scoreDynamicTrajectory(wakeWithVoice, 0, 10, wakeWithVoice, 5, scratch);
        float[] dynFake = WakeWordMatcher.scoreDynamicTrajectory(fakeSameVoice, 0, 10, wakeWithVoice, 5, scratch);
        check(dynTrue[0] > 0.95f && dynTrue[1] > 0.95f, "Lock 2 dynamic trajectory matches genuine wake phrase (" + dynTrue[0] + ")");
        check(dynFake[0] < 0.35f, "Lock 2 crushes same-voice wrong-word phrase at cold start (" + dynFake[0] + ")");
        WakeWordMatcher.TemplateBundle coldBundle = new WakeWordMatcher.TemplateBundle(
                "Привет Кай", java.util.Arrays.asList(wakeWithVoice, wakeWithVoice), 0.92f, 1L);
        WakeWordMatcher.Decision coldFakeDec = WakeWordMatcher.evaluateMultiTemplate(
                fakeSameVoice, 10, coldBundle, 0.35f, WakeWordMatcher.SENSITIVITY_BALANCED, false, null, scratch);
        check(!coldFakeDec.triggered, "Lock 2 blocks same-voice wrong words even with speakerMean=null (cold start!)");

        // 20) KWS v3 Lock 3: 16x10 CMVN-MFCC Spectral Contour + Volume Invariance + KWV3 Binary Round-Trip
        float[][] melWake = new float[96][32];
        float[][] melWakeLoud = new float[96][32];
        float[][] melOther = new float[96][32];
        for (int f = 0; f < 96; f++) {
            for (int b = 0; b < 32; b++) {
                float v = (float) (Math.sin((f * 0.14) + (b * 0.28)) + 0.6 * Math.cos((f * 0.08) - (b * 0.19)));
                melWake[f][b] = v + 1.5f;
                melWakeLoud[f][b] = v + 4.2f; // +27 dB louder DC shift!
                melOther[f][b] = (float) (Math.cos((f * 0.21) - (b * 0.37)) - 0.7 * Math.sin((f * 0.06) + (b * 0.45))) + 1.5f;
            }
        }
        float[][] cWake = WakeWordMatcher.extractSpectralContour(melWake, 0, 96);
        float[][] cWakeLoud = WakeWordMatcher.extractSpectralContour(melWakeLoud, 0, 96);
        float[][] cOther = WakeWordMatcher.extractSpectralContour(melOther, 0, 96);
        check(cWake != null && cWake.length == 16 && cWake[0].length == 10, "Lock 3 extracts 16x10 CMVN-MFCC contour");
        float specSameVol = WakeWordMatcher.scoreSpectralContour(cWakeLoud, cWake, scratch);
        float specDiff = WakeWordMatcher.scoreSpectralContour(cOther, cWake, scratch);
        check(specSameVol > 0.98f, "Lock 3 CMVN-MFCC is volume-invariant (" + specSameVol + ")");
        check(specDiff < 0.35f, "Lock 3 rejects spectrally different phrase (" + specDiff + ")");

        java.io.File kwv3File = java.io.File.createTempFile("kwv3_test_", ".bin");
        try {
            WakeWordMatcher.TemplateBundle bV3 = new WakeWordMatcher.TemplateBundle(
                    "Привет Кай", java.util.Arrays.asList(wakeWithVoice, wakeWithVoice),
                    null, null, java.util.Arrays.asList(cWake, cWake), 0.90f, 12345L);
            WakeWordMatcher.saveBundle(kwv3File, bV3);
            WakeWordMatcher.TemplateBundle loadedV3 = WakeWordMatcher.loadBundle(kwv3File);
            check(loadedV3 != null && loadedV3.hasSpectralTemplates() && loadedV3.spectralTemplates.size() == 2,
                    "KWV3 round-trips spectral contours cleanly");
            check(WakeWordMatcher.scoreSpectralTemplates(cWakeLoud, loadedV3.spectralTemplates, scratch) > 0.98f,
                    "Loaded KWV3 spectral templates match cleanly");
        } finally {
            kwv3File.delete();
        }

        // High-frequency 3800 Hz hiss attenuation in 2x-decimated 8 kHz Stage-0 bandpass
        bp.reset();
        short[] hfHiss = new short[512];
        for (int i = 0; i < 512; i++) hfHiss[i] = (short) Math.round(1400.0 * Math.sin(2.0 * Math.PI * 3800.0 * i / 16000.0));
        bp.analyzeChunk(hfHiss, 0, 512);
        WakeWordMatcher.AcousticStats hissStats = bp.analyzeChunk(hfHiss, 0, 512);
        check(hissStats.bandRms < hissStats.rawRms * 0.25f,
                "8 kHz decimated bandpass attenuates 3800 Hz hiss (" + hissStats.bandRms + " vs " + hissStats.rawRms + ")");

        // 21) Microphone self-heal, OEM non-mic source filter, enrollment session grace & digital-silence detection
        check(com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(1999),
                "DSP HOTWORD (1999) ignored as external mic");
        check(com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(2000),
                "Ultrasonic virtual proximity sensor (2000) ignored as external mic");
        check(com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(1997),
                "ECHO_REFERENCE (1997) ignored as external mic");
        check(com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(1998),
                "RADIO_TUNER (1998) ignored as external mic");
        check(com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(8),
                "REMOTE_SUBMIX (8) ignored as external mic");
        check(!com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(1),
                "Real MIC (1) pauses WakeWordService cleanly");
        check(!com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(6),
                "Real VOICE_RECOGNITION (6) pauses WakeWordService cleanly");
        check(!com.kaiserdev.geminitrigger.WakeWordService.isIgnoredExternalAudioSource(7),
                "Real VOICE_COMMUNICATION (7, calls/WhatsApp) pauses WakeWordService cleanly");

        check(com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                101, 101, -1, 0L, -1, -1, 0L, 5000L),
                "Active own AudioRecord session recognized");
        check(com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                202, -1, -1, 0L, 202, -1, 0L, 5000L),
                "Active WakeWordActivity enrollment session recognized");
        check(com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                101, -1, 101, 4500L, -1, -1, 0L, 5000L),
                "Recently closed own session within 1200ms grace ignored");
        check(com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                202, -1, -1, 0L, -1, 202, 4200L, 5000L),
                "Recently closed enrollment session within 1200ms grace ignored");
        check(!com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                101, -1, 101, 3000L, -1, -1, 0L, 5000L),
                "Stale own session beyond 1200ms grace NOT ignored");
        check(!com.kaiserdev.geminitrigger.WakeWordService.isOwnOrRecentSession(
                999, 101, 102, 4800L, 202, 203, 4800L, 5000L),
                "Foreign app session ID detected as external mic");

        check(com.kaiserdev.geminitrigger.WakeWordService.isDigitalSilence(new short[512], 512),
                "All-zero PCM detected as digital silence (AudioPolicy silenced)");
        short[] liveFloor = new short[512];
        liveFloor[317] = -2;
        check(!com.kaiserdev.geminitrigger.WakeWordService.isDigitalSilence(liveFloor, 512),
                "Live hardware ADC noise floor (-2 LSB) NOT misclassified as digital silence");
        check(com.kaiserdev.geminitrigger.WakeWordService.selectFallbackAudioSource(6) == 1,
                "VOICE_RECOGNITION (6) falls back to MIC (1)");
        check(com.kaiserdev.geminitrigger.WakeWordService.selectFallbackAudioSource(1) == 6,
                "MIC (1) toggles back to VOICE_RECOGNITION (6) if needed");

        // 22) Hi Jovi temporary settings pause auto-clear (prevents 90s blackout after leaving WakeupSettingsActivity)
        check(!OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                false, true, true, false, false, false, 1500L, 1000L),
                "Grace window (<1800ms) keeps pause while WakeupSettingsActivity launches");
        check(!OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                false, false, false, true, false, false, 6000L, 1000L),
                "Staying inside com.vivo.voicewakeup / settings keeps pause active");
        check(!OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                false, false, true, false, false, false, 6000L, 1000L),
                "Transient system/Copilot overlay inside offline-models does NOT prematurely clear pause");
        check(!OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                true, false, false, false, false, true, 6000L, 1000L),
                "Active BlueLM automation wizard keeps pause protected");
        check(OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                true, false, false, false, false, false, 6000L, 1000L),
                "Returning to Home Launcher immediately clears Hi Jovi settings pause");
        check(OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                false, true, true, false, false, false, 6000L, 1000L),
                "Returning to KaiAssist WakeWordActivity immediately clears Hi Jovi settings pause");
        check(OriginOsExecutionEngine.shouldAutoClearCopilotPauseOnWindow(
                false, false, false, false, false, false, 6000L, 1000L),
                "Switching to any normal app immediately clears Hi Jovi settings pause");

        // v6.9.4: WakeWord software preamp + soft-knee limiter + perceptual mic level meter
        short[] quietVoice = new short[512];
        for (int i = 0; i < quietVoice.length; i++) {
            quietVoice[i] = (short) Math.round(85.0 * Math.sin(i * 0.25)); // RMS ~60 (quiet far-field Vivo VOICE_RECOGNITION)
        }
        float rmsBefore = WakeWordMatcher.computeChunkRms(quietVoice, 0, quietVoice.length);
        WakeWordMatcher.applyMicGainInPlace(quietVoice, 0, quietVoice.length, 0);
        check(Math.abs(WakeWordMatcher.computeChunkRms(quietVoice, 0, quietVoice.length) - rmsBefore) < 0.5f,
                "0 dB gain leaves PCM unchanged");
        WakeWordMatcher.applyMicGainInPlace(quietVoice, 0, quietVoice.length, 12);
        float rmsAfter12 = WakeWordMatcher.computeChunkRms(quietVoice, 0, quietVoice.length);
        check(rmsAfter12 > rmsBefore * 3.8f && rmsAfter12 < rmsBefore * 4.2f,
                "+12 dB gain lifts far-field quiet voice ~4x (" + rmsBefore + " -> " + rmsAfter12 + ")");
        check(WakeWordMatcher.shouldWakeOnnxVad(rmsAfter12, 95f, WakeWordMatcher.SENSITIVITY_STRICT),
                "Amplified +12 dB far-field voice reliably wakes Stage-0 even in STRICT mode");

        short[] loudPeak = new short[]{20000, -20000, 30000, -30000};
        WakeWordMatcher.applyMicGainInPlace(loudPeak, 0, loudPeak.length, 18);
        check(loudPeak[0] > 24000 && loudPeak[0] <= 32767 && loudPeak[1] < -24000 && loudPeak[1] >= -32768,
                "Soft-knee limiter protects loud close-mic peaks without integer overflow");

        short[] silence = new short[512];
        check(WakeWordMatcher.computeMicLevelPct(silence, 0, silence.length) == 0,
                "Digital silence maps to 0% mic meter");
        int voicePct = WakeWordMatcher.computeMicLevelPct(quietVoice, 0, quietVoice.length);
        check(voicePct >= 15 && voicePct <= 60,
                "Amplified normal speech maps cleanly into visible meter range (" + voicePct + "%)");
        check(WakeWordMatcher.formatMicGainLabel(18).contains("+18 дБ")
                        && WakeWordMatcher.formatMicGainLabel(18).contains("Дальнее поле"),
                "formatMicGainLabel formats Russian dB tier cleanly");

        // 23) WakeWord default gain = 0 dB, adaptive Lock-3 Spectral MFCC floor, and Voice UI continuous listening policy
        check(com.kaiserdev.geminitrigger.GeminiPowerService.DEFAULT_WAKE_WORD_MIC_GAIN_DB == 0,
                "Default mic gain is 0 dB (linear PCM, prevents spectral distortion for existing enrolled templates)");
        float strictBorderlineFloor = WakeWordMatcher.resolveEffectiveSpectralFloor(
                WakeWordMatcher.SENSITIVITY_STRICT, 0.795f, 0.785f, 0.79f, 0.79f, 0);
        check(Math.abs(strictBorderlineFloor - 0.52f) < 0.001f,
                "Borderline look-alike (margin=0.01) keeps full STRICT Lock-3 spectral floor 0.52 (" + strictBorderlineFloor + ")");
        float strongBalancedFloor = WakeWordMatcher.resolveEffectiveSpectralFloor(
                WakeWordMatcher.SENSITIVITY_STRICT, 0.939f, 0.785f, 0.92f, 0.91f, 0);
        check(strongBalancedFloor == 0f,
                "Overwhelming balanced embedding match (emb=0.939 vs thr=0.785) bypasses Lock-3 false blocks (" + strongBalancedFloor + ")");
        float gainRelaxedFloor = WakeWordMatcher.resolveEffectiveSpectralFloor(
                WakeWordMatcher.SENSITIVITY_STRICT, 0.855f, 0.785f, 0.84f, 0.82f, 12);
        check(gainRelaxedFloor >= 0.24f && gainRelaxedFloor < 0.35f,
                "Strong margin +12 dB gain relaxes Lock-3 floor cleanly (" + gainRelaxedFloor + ")");

        check(com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(
                true, true, false, true, 50_000L, 10_000L),
                "Smart Window stays OPEN while Voice settings UI is actively visible even after 10s expiry");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldListenInSmartWindow(
                true, true, false, false, 50_000L, 10_000L),
                "Smart Window closes in background after 10s expiry (0 mA standby)");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldPauseForLowBattery(
                true, false, true, false, 8),
                "Low battery never kills mic while user is actively on Voice UI testing");
        check(!com.kaiserdev.geminitrigger.WakeWordService.shouldPauseForLowBattery(
                true, false, false, false, 13),
                "13% battery no longer kills WakeWordService (cutoff lowered to <=10%)");
        check(com.kaiserdev.geminitrigger.WakeWordService.shouldPauseForLowBattery(
                true, false, false, false, 10),
                "<=10% unplugged battery pauses background WakeWordService in Eco mode");

        System.out.println("WakeWordTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static float[] basis(int idx) {
        float[] v = new float[96];
        v[idx % 96] = 1f;
        return v;
    }
}
