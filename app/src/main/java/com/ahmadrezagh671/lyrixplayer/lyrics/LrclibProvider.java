package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** https://lrclib.net : free, no key, mostly time-synced lyrics. */
public class LrclibProvider implements LyricsProvider {

    private static final String API = "https://lrclib.net/api/search";
    /** Entries whose length differs more than this from our file are probably another version. */
    private static final long DURATION_TOLERANCE_MS = 5000;

    @NonNull
    @Override
    public String getId() {
        return LyricsSource.LRCLIB;
    }

    @Nullable
    @Override
    public String fetch(@NonNull LyricsQuery query) throws IOException {
        String title = query.title;
        String artist = query.artist;
        long durationMs = query.durationMs;

        if (title.isEmpty()) {
            return null;
        }

        String searchQuery;
        if (!artist.isEmpty()) {
            searchQuery = "?track_name=" + HttpUtils.encode(title) + "&artist_name=" + HttpUtils.encode(artist);
        } else {
            searchQuery = "?q=" + HttpUtils.encode(title);
        }
        String found = pickBest(HttpUtils.get(API + searchQuery, null), durationMs);

        if (found == null && !artist.isEmpty()) {
            // tags can be messy (artist in the title, different spelling...): looser search
            found = pickBest(HttpUtils.get(API + "?q=" + HttpUtils.encode(artist + " " + title), null),
                    durationMs);
        }
        return found;
    }

    @Nullable
    private String pickBest(@Nullable String json, long durationMs) throws IOException {
        if (json == null) {
            return null;
        }
        try {
            JSONArray array = new JSONArray(json);

            String bestSynced = null;
            long bestSyncedDiff = Long.MAX_VALUE;
            String bestPlain = null;
            long bestPlainDiff = Long.MAX_VALUE;

            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);

                long diff = 0;
                if (durationMs > 0 && !item.isNull("duration")) {
                    long itemMs = Math.round(item.getDouble("duration") * 1000);
                    diff = Math.abs(itemMs - durationMs);
                    if (diff > DURATION_TOLERANCE_MS) {
                        continue;
                    }
                }

                String synced = item.isNull("syncedLyrics") ? "" : item.getString("syncedLyrics");
                String plain = item.isNull("plainLyrics") ? "" : item.getString("plainLyrics");

                if (!synced.trim().isEmpty() && diff < bestSyncedDiff) {
                    bestSynced = synced;
                    bestSyncedDiff = diff;
                } else if (!plain.trim().isEmpty() && diff < bestPlainDiff) {
                    bestPlain = plain;
                    bestPlainDiff = diff;
                }
            }
            return bestSynced != null ? bestSynced : bestPlain;
        } catch (JSONException e) {
            throw new IOException("Bad response", e);
        }
    }
}
