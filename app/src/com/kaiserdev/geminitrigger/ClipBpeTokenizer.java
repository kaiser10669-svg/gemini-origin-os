package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Exact 49,408-token OpenAI / Realistic Vision 5.1 CLIP Byte-Level BPE Tokenizer.
 * Loads R.raw.clip_bpe_pack (~390 KB gzipped) once in ~60 ms, 100% offline.
 */
public final class ClipBpeTokenizer {

    private static final String TAG = "ClipBpeTokenizer";
    public static final int BOS_TOKEN_ID = 49406;
    public static final int EOS_TOKEN_ID = 49407;
    public static final int MAX_SEQ_LEN = 77;

    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "'s|'t|'re|'ve|'m|'ll|'d|[\\p{L}]+|[\\p{N}]|[^\\s\\p{L}\\p{N}]+",
            Pattern.CASE_INSENSITIVE
    );

    private static final String[] BYTE_ENCODER = buildByteEncoder();
    private static final Object LOCK = new Object();

    private static Map<String, Integer> vocab;
    private static Map<String, Integer> bpeRanks;
    private static final Map<String, List<String>> BPE_CACHE = new HashMap<String, List<String>>(256);

    private ClipBpeTokenizer() {
    }

    private static String[] buildByteEncoder() {
        boolean[] direct = new boolean[256];
        for (int b = '!'; b <= '~'; b++) direct[b] = true;
        for (int b = 0xA1; b <= 0xAC; b++) direct[b] = true;
        for (int b = 0xAE; b <= 0xFF; b++) direct[b] = true;

        String[] table = new String[256];
        int n = 0;
        for (int b = 0; b < 256; b++) {
            if (direct[b]) {
                table[b] = String.valueOf((char) b);
            } else {
                table[b] = String.valueOf((char) (256 + n));
                n++;
            }
        }
        return table;
    }

    public static void ensureLoaded(Context context) throws Exception {
        synchronized (LOCK) {
            if (vocab != null && bpeRanks != null) {
                return;
            }
            long t0 = System.currentTimeMillis();
            InputStream raw = context.getApplicationContext().getResources().openRawResource(R.raw.clip_bpe_pack);
            GZIPInputStream gz = new GZIPInputStream(raw, 32768);
            BufferedReader br = new BufferedReader(new InputStreamReader(gz, StandardCharsets.UTF_8), 32768);
            try {
                String header = br.readLine();
                if (header == null) {
                    throw new IllegalStateException("Empty CLIP BPE pack");
                }
                String[] parts = header.trim().split("\\s+");
                int vCount = Integer.parseInt(parts[0]);
                int mCount = Integer.parseInt(parts[1]);

                Map<String, Integer> vMap = new HashMap<String, Integer>(vCount * 4 / 3 + 16);
                for (int i = 0; i < vCount; i++) {
                    String tok = br.readLine();
                    if (tok == null) break;
                    vMap.put(tok, i);
                }

                Map<String, Integer> rMap = new HashMap<String, Integer>(mCount * 4 / 3 + 16);
                for (int i = 0; i < mCount; i++) {
                    String merge = br.readLine();
                    if (merge == null) break;
                    rMap.put(merge, i);
                }

                vocab = vMap;
                bpeRanks = rMap;
                Log.i(TAG, "Loaded CLIP BPE vocab=" + vMap.size() + " merges=" + rMap.size()
                        + " in " + (System.currentTimeMillis() - t0) + " ms");
            } finally {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Tokenizes any English prompt into exact 77-length CLIP token IDs [BOS, ..., EOS, EOS, ...].
     */
    public static long[] tokenizeTo77(Context context, String prompt) throws Exception {
        ensureLoaded(context);
        long[] out = new long[MAX_SEQ_LEN];
        out[0] = BOS_TOKEN_ID;
        int outIdx = 1;

        String cleaned = prompt == null ? "" : prompt.trim().replaceAll("\\s+", " ").toLowerCase(Locale.US);
        if (!cleaned.isEmpty()) {
            Matcher m = TOKEN_PATTERN.matcher(cleaned);
            while (m.find() && outIdx < MAX_SEQ_LEN - 1) {
                String piece = m.group();
                byte[] utf8 = piece.getBytes(StandardCharsets.UTF_8);
                StringBuilder encoded = new StringBuilder(utf8.length);
                for (byte b : utf8) {
                    encoded.append(BYTE_ENCODER[b & 0xFF]);
                }
                List<String> bpeTokens = bpe(encoded.toString());
                for (String bt : bpeTokens) {
                    if (outIdx >= MAX_SEQ_LEN - 1) break;
                    Integer id = vocab.get(bt);
                    if (id != null) {
                        out[outIdx++] = id.longValue();
                    }
                }
            }
        }

        for (int i = outIdx; i < MAX_SEQ_LEN; i++) {
            out[i] = EOS_TOKEN_ID;
        }
        return out;
    }

    private static List<String> bpe(String token) {
        synchronized (BPE_CACHE) {
            List<String> cached = BPE_CACHE.get(token);
            if (cached != null) {
                return cached;
            }
        }

        int n = token.length();
        List<String> word = new ArrayList<String>(n);
        for (int i = 0; i < n; i++) {
            String ch = String.valueOf(token.charAt(i));
            if (i == n - 1) {
                ch = ch + "</w>";
            }
            word.add(ch);
        }

        while (word.size() > 1) {
            int bestRank = Integer.MAX_VALUE;
            String bestFirst = null;
            String bestSecond = null;

            for (int i = 0; i < word.size() - 1; i++) {
                String a = word.get(i);
                String b = word.get(i + 1);
                Integer rank = bpeRanks.get(a + " " + b);
                if (rank != null && rank < bestRank) {
                    bestRank = rank;
                    bestFirst = a;
                    bestSecond = b;
                }
            }

            if (bestFirst == null) {
                break;
            }

            List<String> next = new ArrayList<String>(word.size());
            int i = 0;
            while (i < word.size()) {
                if (i < word.size() - 1
                        && word.get(i).equals(bestFirst)
                        && word.get(i + 1).equals(bestSecond)) {
                    next.add(bestFirst + bestSecond);
                    i += 2;
                } else {
                    next.add(word.get(i));
                    i++;
                }
            }
            word = next;
        }

        synchronized (BPE_CACHE) {
            if (BPE_CACHE.size() < 2048) {
                BPE_CACHE.put(token, word);
            }
        }
        return word;
    }
}
