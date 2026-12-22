package com.kaiserdev.geminitrigger;

import java.nio.file.*;
import java.util.*;

public final class GuideIndexTest {
    public static void main(String[] args) throws Exception {
        Path doc = Path.of("docs/GUIDE_RU.md");
        Path asset = Path.of("app/assets/docs/GUIDE_RU.md");
        if (!Files.readString(asset).equals(Files.readString(doc))) throw new AssertionError("Asset out of sync");
        Map<String, GuideIndex.Article> byId = new LinkedHashMap<>();
        try (java.io.Reader reader = Files.newBufferedReader(doc)) {
            for (GuideIndex.Article a : GuideIndex.read(reader)) {
                if (a.id.isEmpty() || byId.put(a.id, a) != null) throw new AssertionError("Bad id " + a.id);
                if (a.lines.isEmpty()) throw new AssertionError(a.title);
            }
        }
        check(byId.get("first"), 0, "gemini");
        check(byId.get("badges"), 1, "счетчики");
        check(byId.get("home-gestures"), 1, "бесконечные столы");
        check(byId.get("home-gestures"), 1, "громкость сбоку");
        check(byId.get("home-gestures"), 1, "боковая кнопка");
        check(byId.get("home-gestures"), 1, "скрыть полоску");
        check(byId.get("home-gestures"), 1, "анимация лаунчера");
        check(byId.get("home-gestures"), 1, "домой удержание");
        check(byId.get("home-gestures"), 1, "подпись клона");
        check(byId.get("missing-badges"), 2, "СЧЁТЧИКИ 12");
        check(byId.get("wallet"), 2, "ColorOS кошелёк");
        check(byId.get("power-window"), 2, "белая рамка");
        check(byId.get("jovi"), 2, "Плавающие окна Jovi");
        check(byId.get("voice"), 0, "HI   JOVI");
        if (byId.get("first").match(GuideIndex.terms("xyzzy")) >= 0) throw new AssertionError("False match");
        if (GuideIndex.terms("...").length != 0) throw new AssertionError("Punctuation");
        System.out.println("Guide articles passed: " + byId.size());
    }

    private static void check(GuideIndex.Article a, int tab, String query) {
        String[] terms = GuideIndex.terms(query);
        int hit = a.match(terms);
        if (a.tab != tab || hit < 0 || a.snippet(hit, terms).isEmpty()) throw new AssertionError(query);
    }
}
