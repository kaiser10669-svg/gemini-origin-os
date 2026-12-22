package com.kaiserdev.geminitrigger;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** GigaAM v3 E2E CTC. Mono 16 kHz, periodic Hann, power spectrum, 64 HTK Mel bands. */
final class RussianSpeech implements AutoCloseable {
    private static final int N = 320, BANDS = 64;
    private final float[][] cosine = new float[161][N], sine = new float[161][N];
    private final float[][] mel = new float[BANDS][161];
    private final String[] tokens = new String[257];
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;

    RussianSpeech(File model, InputStream vocab) throws Exception {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(vocab, "UTF-8"))) {
            for (String line; (line = r.readLine()) != null;) {
                int i = line.lastIndexOf(' ');
                tokens[Integer.parseInt(line.substring(i + 1))] = line.substring(0, i).replace('▁', ' ');
            }
        }
        double[] hz = new double[BANDS + 2];
        for (int i = 0; i < hz.length; i++) hz[i] = 700 * (Math.pow(1 + 8000.0 / 700, i / 65.0) - 1);
        for (int k = 0; k <= N / 2; k++) {
            for (int i = 0; i < N; i++) {
                double angle = 2 * Math.PI * i / N;
                double scale = (0.5 - 0.5 * Math.cos(angle)) / 32768;
                cosine[k][i] = (float) (scale * Math.cos(angle * k));
                sine[k][i] = (float) (scale * Math.sin(angle * k));
            }
            double f = k * 50;
            for (int b = 0; b < BANDS; b++) {
                mel[b][k] = (float) Math.max(0, Math.min((f - hz[b]) / (hz[b+1] - hz[b]),
                        (hz[b+2] - f) / (hz[b+2] - hz[b+1])));
            }
        }
        try (OrtSession.SessionOptions opt = new OrtSession.SessionOptions()) {
            opt.setIntraOpNumThreads(3);
            opt.setMemoryPatternOptimization(false);
            session = env.createSession(model.getAbsolutePath(), opt);
        }
    }

    String recognize(short[] pcm, int length) throws Exception {
        if (length < N) return "";
        int frames = 1 + (length - N) / 160;
        float[] features = new float[BANDS * frames];
        float[] power = new float[161];
        for (int t = 0; t < frames; t++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            int pos = 160 * t;
            for (int k = 0; k < power.length; k++) {
                float[] c = cosine[k], s = sine[k];
                float re = 0, im = 0;
                for (int i = 0; i < N; i++) {
                    float sample = pcm[pos + i];
                    re += sample * c[i];
                    im += sample * s[i];
                }
                power[k] = re * re + im * im;
            }
            for (int b = 0; b < BANDS; b++) {
                float sum = 0;
                for (int k = 0; k < power.length; k++) sum += power[k] * mel[b][k];
                features[b * frames + t] = (float) Math.log(Math.max(1e-9f, sum));
            }
        }
        try (OnnxTensor x = OnnxTensor.createTensor(env, FloatBuffer.wrap(features), new long[]{1,BANDS,frames});
             OnnxTensor len = OnnxTensor.createTensor(env, new long[]{frames})) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put("features", x);
            inputs.put("feature_lengths", len);
            try (OrtSession.Result result = session.run(inputs)) {
                float[][] logits = ((float[][][]) result.get(0).getValue())[0];
                StringBuilder out = new StringBuilder();
                int previous = -1;
                for (float[] row : logits) {
                    int best = 0;
                    for (int i = 1; i < row.length; i++) if (row[i] > row[best]) best = i;
                    if (best != previous && best > 0 && best < 256) out.append(tokens[best]);
                    previous = best;
                }
                return out.toString().trim();
            }
        }
    }

    @Override public void close() throws OrtException { session.close(); }
}
