package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** https://lyrics.ovh : free, no key, PLAIN lyrics only (no timestamps). Used as a last resort. */
public class LyricsOvhProvider implements LyricsProvider {

    private static final String API = "https://api.lyrics.ovh/v1/";

    @NonNull
    @Override
    public String getId() {
        return LyricsSource.LYRICS_OVH;
    }

    @Nullable
    @Override
    public String fetch(@NonNull LyricsQuery query) throws IOException {
        String title = query.title;
        String artist = query.artist;
        long durationMs = query.durationMs;

        if (title.isEmpty() || artist.isEmpty()) {
            return null; // needs both
        }

        // path segments need %20, not the '+' that URLEncoder produces
        String url = API + HttpUtils.encode(artist).replace("+", "%20")
                + "/" + HttpUtils.encode(title).replace("+", "%20");

        String json = HttpUtils.get(url, null);
        if (json == null) {
            return null;
        }
        try {
            String text = new JSONObject(json).optString("lyrics", "").replace("\r\n", "\n").trim();
            if (text.isEmpty()) {
                return null;
            }
            // the site sometimes adds a "Paroles de la chanson ..." header line
            if (text.startsWith("Paroles de la chanson")) {
                int newline = text.indexOf('\n');
                text = newline < 0 ? "" : text.substring(newline + 1).trim();
            }
            return text.isEmpty() ? null : text;
        } catch (JSONException e) {
            throw new IOException("Bad response", e);
        }
    }
}
