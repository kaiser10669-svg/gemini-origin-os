package com.kaiserdev.geminitrigger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The same Markdown file feeds the in-app reader and the public documentation. */
final class GuideIndex {
    static final int START = 0, FEATURES = 1, HELP = 2;
    private static final Pattern ID = Pattern.compile("<!-- guide:([a-z-]+) -->");
    private static final Pattern LINK = Pattern.compile("\\[([^]]+)\\]\\([^)]+\\)");

    static String fold(String s) {
        return s.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    static String[] terms(String query) {
        String q = fold(query).trim().replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return q.isEmpty() ? new String[0] : q.split(" +");
    }

    static final class Article {
        final String title;
        final int tab;
        final List<String> lines = new ArrayList<>();
        private final List<String> searchLines = new ArrayList<>();
        String id = "";

        Article(String title, int tab) {
            this.title = title;
            this.tab = tab;
        }

        void add(String line) {
            Matcher marker = ID.matcher(line);
            if (marker.matches()) {
                id = marker.group(1);
            } else if (!line.isEmpty() && !line.startsWith("<!--")) {
                lines.add(line);
                searchLines.add(fold(plain(line)));
            }
        }

        static String plain(String line) {
            return LINK.matcher(line).replaceAll("$1").replace("**", "")
                    .replaceFirst("^(?:### |[->] |\\d+\\. )", "");
        }

        // All terms must occur in the article. Prefer the most relevant paragraph.
        int match(String[] words) {
            String heading = fold(title);
            int best = 0, bestCount = 0;
            boolean[] hits = new boolean[words.length];
            for (int i = 0; i < searchLines.size(); i++) {
                int count = 0;
                for (int j = 0; j < words.length; j++) {
                    if (searchLines.get(i).contains(words[j])) {
                        hits[j] = true;
                        count++;
                    }
                }
                if (count > bestCount) {
                    bestCount = count;
                    best = i;
                }
            }
            for (int j = 0; j < words.length; j++) {
                if (!hits[j] && !heading.contains(words[j])) return -1;
            }
            return best;
        }

        String snippet(int index, String[] words) {
            String line = plain(lines.get(index));
            String folded = searchLines.get(index);
            int start = Integer.MAX_VALUE;
            for (String word : words) {
                int pos = folded.indexOf(word);
                if (pos >= 0) start = Math.min(start, pos);
            }
            if (start == Integer.MAX_VALUE || start < 52) return line;
            return "…" + line.substring(folded.lastIndexOf(' ', start - 22) + 1);
        }
    }

    static List<Article> read(Reader reader) throws IOException {
        List<Article> articles = new ArrayList<>();
        BufferedReader lines = new BufferedReader(reader);
        int tab = -1;
        Article current = null;
        String line;
        while ((line = lines.readLine()) != null) {
            line = line.trim();
            if (line.startsWith("# ")) {
                current = null;
                switch (line.substring(2)) {
                    case "Старт": tab = START; break;
                    case "Функции": tab = FEATURES; break;
                    case "Помощь": tab = HELP; break;
                    default: tab = -1;
                }
            } else if (line.startsWith("## ") && tab >= 0) {
                current = new Article(line.substring(3), tab);
                articles.add(current);
            } else if (current != null) {
                current.add(line);
            }
        }
        articles.removeIf(a -> a.lines.isEmpty());
        return articles;
    }

    private GuideIndex() {}
}
