package com.kaiserdev.geminitrigger;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;
import org.json.JSONArray;

public final class StudioNewsTest {
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }

    public static void main(String[] args) throws Exception {
        String raw = Files.readString(Path.of("app/assets/studio-news.json"));
        StudioNews current = StudioNews.parse(raw, false);
        StudioNews en = StudioNews.parse(raw, true);
        check(current != null && en != null && current.stories.size() == en.stories.size(), "bundled issue");
        check(current.revision == en.revision, "shared read state");
        JSONObject obj = new JSONObject(raw);
        JSONObject story = obj.getJSONArray("items").getJSONObject(0);
        story.remove("en");
        check(StudioNews.parse(obj.toString(), true).stories.get(0).title
                .equals(current.stories.get(0).title), "language fallback");
        check(StudioNews.newer(current, null) == current, "offline");
        check(StudioNews.newer(current, StudioNews.parse(obj.toString(), false)) == current, "same revision");
        obj.put("revision", current.revision + 1);
        StudioNews next = StudioNews.parse(obj.toString(), false);
        check(next != null && StudioNews.newer(current, next) == next, "new bulletin");
        check(StudioNews.newer(next, current) == next, "stale OTA");
        check(StudioNews.newer(null, current) == current, "missing asset");
        story.put("action", "https://example.com");
        check(StudioNews.parse(obj.toString(), false) == null, "reject external commands");
        story.put("action", "none");
        story.getJSONArray("ru").put(1, "x".repeat(601));
        check(StudioNews.parse(obj.toString(), false) == null, "oversize body");
        for (String invalid : new String[]{null, "", "{", "{}", "x".repeat(16385),
                obj.put("items",new JSONArray()).toString(), raw.replaceFirst("[0-9]{4}-[0-9]{2}-[0-9]{2}", "2026-02-31")}) {
            check(StudioNews.parse(invalid, false) == null, "invalid feed");
        }
        System.out.println("PASS bilingual content, revisions, fallback and malformed news");
    }
}
