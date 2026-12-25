package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A small bilingual bulletin carried by the OTA manifest. No URLs or intents in the payload. */
final class StudioNews {
    enum Action { accessibility, badges, gestures, guide, none }

    static final class Story {
        final LocalDate date;
        final Action action;
        final String title, body;
        Story(JSONObject item, boolean english) throws JSONException {
            date = LocalDate.parse(item.getString("date"));
            // Older cached issues can contain a channel button. Keep the story readable.
            String target = item.getString("action");
            action = "telegram".equals(target) ? Action.none : Action.valueOf(target);
            JSONArray ru = item.getJSONArray("ru");
            JSONArray en = item.optJSONArray("en");
            if (item.has("en") && en == null) throw new IllegalArgumentException();
            String headline = text(ru, 0, 68), message = text(ru, 1, 600);
            if (en != null) {
                String englishTitle = text(en, 0, 68), englishBody = text(en, 1, 600);
                if (english) {
                    headline = englishTitle;
                    message = englishBody;
                }
            }
            title = headline;
            body = message;
        }

        private static String text(JSONArray pair, int index, int limit) throws JSONException {
            if (pair.length() != 2 || !(pair.get(index) instanceof String)) throw new IllegalArgumentException();
            String value = pair.getString(index).trim();
            if (value.isEmpty() || value.length() > limit) throw new IllegalArgumentException();
            return value;
        }
    }

    private static final String CACHE = "issue", READ = "read_revision";
    private static final int LIMIT = 16384;
    private static volatile String bundled;
    final long revision;
    final List<Story> stories;

    private StudioNews(JSONObject obj, boolean english) throws JSONException {
        Object version = obj.get("revision");
        if (!(version instanceof Integer || version instanceof Long)) throw new IllegalArgumentException();
        revision = obj.getLong("revision");
        JSONArray items = obj.getJSONArray("items");
        if (revision < 1 || revision > 9999999999L || items.length() < 1 || items.length() > 6) {
            throw new IllegalArgumentException();
        }
        List<Story> parsed = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) parsed.add(new Story(items.getJSONObject(i), english));
        stories = Collections.unmodifiableList(parsed);
    }

    static StudioNews parse(String raw, boolean english) {
        if (raw == null || raw.length() > LIMIT) return null;
        try {
            return new StudioNews(new JSONObject(raw), english);
        } catch (JSONException | RuntimeException invalid) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("studio_news", Context.MODE_PRIVATE);
    }

    static StudioNews newer(StudioNews base, StudioNews candidate) {
        return candidate != null && (base == null || candidate.revision > base.revision) ? candidate : base;
    }

    static StudioNews load(Context context, boolean english) {
        if (bundled == null) {
            try (InputStream in = context.getAssets().open("studio-news.json")) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[2048];
                int n;
                while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
                bundled = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException ignored) { /* Still try the last good OTA bulletin. */ }
        }
        return newer(parse(bundled, english), parse(prefs(context).getString(CACHE, null), english));
    }

    // Runs on the existing serial update worker, never on a timer of its own.
    static void accept(Context context, JSONObject payload) {
        if (payload == null) return;
        try {
            String raw = payload.toString();
            StudioNews incoming = parse(raw, false);
            if (incoming != null && newer(load(context, false), incoming) == incoming) {
                prefs(context).edit().putString(CACHE, raw).apply();
            }
        } catch (RuntimeException ignored) { /* Optional news must never block an APK update. */ }
    }

    boolean unread(Context context) { return revision > prefs(context).getLong(READ, 0); }

    void markRead(Context context) {
        if (unread(context)) prefs(context).edit().putLong(READ, revision).apply();
    }
}
