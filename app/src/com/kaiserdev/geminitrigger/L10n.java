package com.kaiserdev.geminitrigger;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Spanned;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Zero-risk, O(N) Trie-based RU -> EN UI localization layer.
 *
 * Russian is the default and source of truth: when Russian is active, every method is a
 * single-branch no-op with zero memory overhead. When English is active, dictionary entries
 * are loaded lazily from assets/l10n_en.tsv and applied at the UI presentation layer.
 */
public final class L10n {
    public static final String LANG_RU = "ru";
    public static final String LANG_EN = "en";
    private static final String PREFS = "kai_l10n";
    private static final String KEY_LANG = "lang";
    private static final String ASSET_EN = "l10n_en.tsv";

    private static volatile Context appContext;
    private static volatile boolean english = false;
    private static volatile boolean loaded = false;

    private static final HashMap<String, String> EXACT = new HashMap<>(4096);
    private static final TrieNode TRIE_ROOT = new TrieNode();
    private static final ConcurrentHashMap<String, String> CACHE = new ConcurrentHashMap<>(512);

    private static final Pattern UNIT_VOLT = Pattern.compile("(\\d)\\s*\u0412(?![\u0400-\u04FF])");
    private static final Pattern UNIT_AMP = Pattern.compile("(\\d)\\s*\u0410(?![\u0400-\u04FF])");
    private static final Pattern UNIT_SEC = Pattern.compile("(\\d)\\s*\u0441(?![\u0400-\u04FF])");
    private static final Pattern UNIT_HOUR = Pattern.compile("(\\d)\\s*\u0447(?![\u0400-\u04FF])");
    private static final Pattern UNIT_METER = Pattern.compile("(\\d)\\s*\u043c(?![\u0400-\u04FF])");
    private static final Pattern COMMA_SEC = Pattern.compile("(\\d),(\\d)\\s*s\\b");

    private L10n() {}

    public static void init(Context ctx) {
        if (ctx != null) {
            appContext = ctx.getApplicationContext();
        }
        english = LANG_EN.equals(getLanguage(ctx));
        if (english) {
            ensureLoaded();
        }
    }

    public static String getLanguage(Context ctx) {
        Context c = ctx != null ? ctx.getApplicationContext() : appContext;
        if (c == null) return LANG_RU;
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getString(KEY_LANG, LANG_RU);
    }

    public static void setLanguage(Context ctx, String lang) {
        Context c = ctx != null ? ctx.getApplicationContext() : appContext;
        if (c != null) {
            appContext = c;
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LANG, LANG_EN.equals(lang) ? LANG_EN : LANG_RU)
                    .commit();
        }
        english = LANG_EN.equals(lang);
        if (english) {
            ensureLoaded();
        }
    }

    public static boolean isEnglish() {
        return english;
    }

    private static void ensureLoaded() {
        if (loaded) return;
        synchronized (L10n.class) {
            if (loaded) return;
            Context c = appContext;
            if (c == null) return;
            try (InputStream is = c.getAssets().open(ASSET_EN);
                 BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8), 16384)) {
                String line;
                while ((line = br.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab <= 0) continue;
                    String ru = unescape(line.substring(0, tab));
                    String en = unescape(line.substring(tab + 1));
                    if (ru.isEmpty() || en.isEmpty()) continue;
                    EXACT.put(ru, en);
                    if (ru.length() >= 2 && ru.indexOf('\n') < 0) {
                        TRIE_ROOT.insert(ru, en);
                    }
                }
                loaded = true;
            } catch (Throwable ignored) {
                // Keep app running cleanly even if asset cannot be read
            }
        }
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char nxt = s.charAt(i + 1);
                if (nxt == 'n') {
                    sb.append('\n');
                    i++;
                    continue;
                } else if (nxt == '\\') {
                    sb.append('\\');
                    i++;
                    continue;
                }
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private static boolean isCyr(char c) {
        return (c >= '\u0400' && c <= '\u04FF');
    }

    private static boolean hasCyrillic(CharSequence s) {
        int n = s.length();
        for (int i = 0; i < n; i++) {
            if (isCyr(s.charAt(i))) return true;
        }
        return false;
    }

    /** Translates a Russian UI string to English; returns input unchanged when Russian is active. */
    public static String tr(String s) {
        if (!english || s == null || s.isEmpty()) return s;
        if (!hasCyrillic(s)) return s;
        String cached = CACHE.get(s);
        if (cached != null) return cached;
        ensureLoaded();
        if (!loaded) return s;

        String out = translateInternal(s);
        if (CACHE.size() > 4096) {
            CACHE.clear();
        }
        CACHE.put(s, out);
        return out;
    }

    /** Returns ru when Russian is active, en when English is active. */
    public static String pick(String ru, String en) {
        return english ? en : ru;
    }

    private static String translateInternal(String s) {
        String exact = EXACT.get(s);
        if (exact != null) return exact;

        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) <= ' ') start++;
        while (end > start && s.charAt(end - 1) <= ' ') end--;
        if (start > 0 || end < s.length()) {
            String trimmed = s.substring(start, end);
            String trimmedHit = EXACT.get(trimmed);
            if (trimmedHit != null) {
                return s.substring(0, start) + trimmedHit + s.substring(end);
            }
        }

        if (s.indexOf('\n') >= 0) {
            String[] lines = s.split("\n", -1);
            StringBuilder sb = new StringBuilder(s.length() + 16);
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) sb.append('\n');
                sb.append(translateSingleLine(lines[i]));
            }
            return sb.toString();
        }
        return translateSingleLine(s);
    }

    private static String translateSingleLine(String s) {
        if (s.isEmpty() || !hasCyrillic(s)) return s;
        String exact = EXACT.get(s);
        if (exact != null) return exact;

        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) <= ' ') start++;
        while (end > start && s.charAt(end - 1) <= ' ') end--;
        if (start > 0 || end < s.length()) {
            String trimmedHit = EXACT.get(s.substring(start, end));
            if (trimmedHit != null) {
                return s.substring(0, start) + trimmedHit + s.substring(end);
            }
        }

        // O(N) greedy longest-match Trie scan with Cyrillic word-boundary checks
        int len = s.length();
        StringBuilder out = new StringBuilder(len + 16);
        int i = 0;
        while (i < len) {
            TrieNode node = TRIE_ROOT;
            int bestEnd = -1;
            String bestVal = null;
            boolean prevCyr = (i > 0 && isCyr(s.charAt(i - 1)));
            boolean startOk = !prevCyr || !isCyr(s.charAt(i));

            if (startOk) {
                int j = i;
                while (j < len) {
                    node = node.get(s.charAt(j));
                    if (node == null) break;
                    j++;
                    if (node.value != null) {
                        boolean lastCyr = isCyr(s.charAt(j - 1));
                        boolean nextCyr = (j < len && isCyr(s.charAt(j)));
                        if (!lastCyr || !nextCyr) {
                            bestEnd = j;
                            bestVal = node.value;
                        }
                    }
                }
            }

            if (bestVal != null) {
                out.append(bestVal);
                i = bestEnd;
            } else {
                out.append(s.charAt(i));
                i++;
            }
        }

        String res = out.toString();
        if (hasCyrillic(res)) {
            res = UNIT_VOLT.matcher(res).replaceAll("$1 V");
            res = UNIT_AMP.matcher(res).replaceAll("$1 A");
            res = UNIT_SEC.matcher(res).replaceAll("$1 s");
            res = UNIT_HOUR.matcher(res).replaceAll("$1 h");
            res = UNIT_METER.matcher(res).replaceAll("$1 m");
            res = COMMA_SEC.matcher(res).replaceAll("$1.$2 s");
        }
        if (res.indexOf('\u00AB') >= 0 || res.indexOf('\u00BB') >= 0) {
            res = res.replace('\u00AB', '"').replace('\u00BB', '"');
        }
        return res;
    }

    /** Marks a view (and its subtree) to never be auto-translated (e.g. bilingual language picker). */
    public static void skip(View v) {
        if (v != null) {
            v.setTag(R.id.tag_l10n_skip, Boolean.TRUE);
        }
    }

    public static boolean isSkipped(View v) {
        return v != null && Boolean.TRUE.equals(v.getTag(R.id.tag_l10n_skip));
    }

    /** Attaches an immediate, zero-flicker view-tree translator to a root view (idempotent). */
    public static void attach(final View root) {
        if (!english || root == null) return;
        if (Boolean.TRUE.equals(root.getTag(R.id.tag_l10n_attached))) {
            translateTree(root);
            return;
        }
        root.setTag(R.id.tag_l10n_attached, Boolean.TRUE);
        translateTree(root);

        final boolean[] inPass = {false};
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                if (inPass[0] || !english) return;
                inPass[0] = true;
                try {
                    translateTree(root);
                } finally {
                    inPass[0] = false;
                }
            }
        });
    }

    /** Attaches the translator to an already-shown Dialog window. */
    public static void attachDialog(Dialog dialog) {
        if (!english || dialog == null) return;
        Window w = dialog.getWindow();
        if (w != null) {
            attach(w.getDecorView());
        }
    }

    /** Convenience: shows a Dialog and immediately translates its window before frame 1. */
    public static <T extends Dialog> T show(T dialog) {
        if (dialog == null) return null;
        dialog.show();
        attachDialog(dialog);
        return dialog;
    }

    /** Drop-in Toast.makeText replacement translating Russian text when English is active. */
    public static Toast makeToast(Context ctx, CharSequence text, int duration) {
        CharSequence out = (english && text != null) ? tr(text.toString()) : text;
        return Toast.makeText(ctx, out, duration);
    }

    /** Drop-in Toast.makeText(resId) replacement translating Russian text when English is active. */
    public static Toast makeToast(Context ctx, int resId, int duration) {
        if (!english || ctx == null) return Toast.makeText(ctx, resId, duration);
        return Toast.makeText(ctx, tr(ctx.getString(resId)), duration);
    }

    /** Walks a View hierarchy and translates visible TextViews, hints, and content descriptions. */
    public static void translateTree(View v) {
        if (!english || v == null) return;
        if (Boolean.TRUE.equals(v.getTag(R.id.tag_l10n_skip))) return;

        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            if (!(v instanceof EditText)) {
                CharSequence t = tv.getText();
                if (t != null && t.length() > 0 && !hasSpans(t)) {
                    Object last = tv.getTag(R.id.tag_l10n_last);
                    if (last == null || !t.equals(last)) {
                        String src = t.toString();
                        String out = hasCyrillic(src) ? tr(src) : src;
                        tv.setTag(R.id.tag_l10n_last, out);
                        if (!out.equals(src)) {
                            tv.setText(out);
                        }
                    }
                }
            }
            CharSequence hint = tv.getHint();
            if (hint != null && hint.length() > 0 && hasCyrillic(hint)) {
                String hs = hint.toString();
                String ho = tr(hs);
                if (!ho.equals(hs)) {
                    tv.setHint(ho);
                }
            }
        }
        CharSequence cd = v.getContentDescription();
        if (cd != null && cd.length() > 0 && hasCyrillic(cd)) {
            String cs = cd.toString();
            String co = tr(cs);
            if (!co.equals(cs)) {
                v.setContentDescription(co);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            int count = g.getChildCount();
            for (int i = 0; i < count; i++) {
                translateTree(g.getChildAt(i));
            }
        }
    }

    private static boolean hasSpans(CharSequence t) {
        if (!(t instanceof Spanned)) return false;
        Spanned sp = (Spanned) t;
        return sp.getSpans(0, sp.length(), Object.class).length > 0;
    }

    /** Compact sorted-array Trie node (~minimal heap, O(1) small-fanout lookup). */
    private static final class TrieNode {
        char[] keys;
        TrieNode[] kids;
        int size;
        String value;

        TrieNode get(char c) {
            int n = size;
            if (n == 0) return null;
            char[] k = keys;
            if (n <= 8) {
                for (int i = 0; i < n; i++) {
                    if (k[i] == c) return kids[i];
                }
                return null;
            }
            int lo = 0, hi = n - 1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                char mk = k[mid];
                if (mk < c) lo = mid + 1;
                else if (mk > c) hi = mid - 1;
                else return kids[mid];
            }
            return null;
        }

        void insert(String s, String val) {
            TrieNode cur = this;
            int len = s.length();
            for (int i = 0; i < len; i++) {
                cur = cur.getOrCreate(s.charAt(i));
            }
            cur.value = val;
        }

        private TrieNode getOrCreate(char c) {
            int lo = 0, hi = size - 1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                char mk = keys[mid];
                if (mk < c) lo = mid + 1;
                else if (mk > c) hi = mid - 1;
                else return kids[mid];
            }
            if (keys == null) {
                keys = new char[2];
                kids = new TrieNode[2];
            } else if (size == keys.length) {
                int newCap = Math.max(4, keys.length * 2);
                char[] nk = new char[newCap];
                TrieNode[] nc = new TrieNode[newCap];
                System.arraycopy(keys, 0, nk, 0, size);
                System.arraycopy(kids, 0, nc, 0, size);
                keys = nk;
                kids = nc;
            }
            int move = size - lo;
            if (move > 0) {
                System.arraycopy(keys, lo, keys, lo + 1, move);
                System.arraycopy(kids, lo, kids, lo + 1, move);
            }
            TrieNode child = new TrieNode();
            keys[lo] = c;
            kids[lo] = child;
            size++;
            return child;
        }
    }
}
