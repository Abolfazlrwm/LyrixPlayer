package com.ahmadrezagh671.lyrixplayer.models;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.utilities.SearchText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One artist and all of that artist's songs, built from the songs' artist tag.
 * <p>
 * Spellings that only differ in case, accents or punctuation ("Beyoncé", "BEYONCE") are the same
 * artist. Songs without an artist tag are collected under one "Unknown artist" entry.
 */
public final class Artist {

    /** Key of the "Unknown artist" entry. Can never clash with a normalized name (no letters / digits). */
    private static final String UNKNOWN_KEY = "\u0000";

    private final String key;
    private final String name;
    private final List<Song> songs = new ArrayList<>();

    private Artist(@NonNull String key, @NonNull String name) {
        this.key = key;
        this.name = name;
    }

    /** Stable identity of this artist (used to find it again after the library was read again). */
    @NonNull
    public String getKey() {
        return key;
    }

    /** Name to show, as written in the first song's tag ("Unknown artist" for untagged songs). */
    @NonNull
    public String getName() {
        return name;
    }

    public boolean isUnknown() {
        return UNKNOWN_KEY.equals(key);
    }

    @NonNull
    public List<Song> getSongs() {
        return Collections.unmodifiableList(songs);
    }

    public int getSongCount() {
        return songs.size();
    }

    /**
     * Picture for the list: the cover of the artist's first song. (The artist has no picture of
     * its own; a song without a cover simply shows the placeholder.)
     */
    @Nullable
    public Uri getCoverUri() {
        return songs.isEmpty() ? null : songs.get(0).getAlbumArtUri();
    }

    /**
     * Groups songs by artist. The artists come back in the order they were first seen; sort them
     * with {@link ArtistSortOption#sort}.
     *
     * @param unknownName what to call the artist of songs that have no artist tag
     */
    @NonNull
    public static List<Artist> group(@NonNull List<Song> songs, @NonNull String unknownName) {
        Map<String, Artist> byKey = new LinkedHashMap<>();
        for (Song song : songs) {
            String key = keyOf(song.getArtist());
            Artist artist = byKey.get(key);
            if (artist == null) {
                String name = UNKNOWN_KEY.equals(key) ? unknownName : song.getArtist().trim();
                artist = new Artist(key, name);
                byKey.put(key, artist);
            }
            artist.songs.add(song);
        }
        return new ArrayList<>(byKey.values());
    }

    /** The artist with this key, or null (the artist is gone, e.g. all its songs were deleted). */
    @Nullable
    public static Artist find(@NonNull List<Artist> artists, @Nullable String key) {
        if (key == null) {
            return null;
        }
        for (Artist artist : artists) {
            if (artist.key.equals(key)) {
                return artist;
            }
        }
        return null;
    }

    @NonNull
    private static String keyOf(@Nullable String artist) {
        if (artist == null || artist.trim().isEmpty() || "<unknown>".equals(artist)) {
            return UNKNOWN_KEY;
        }
        String key = SearchText.normalize(artist);
        // a name made only of symbols ("!!!") normalizes to nothing: it is still a real artist
        return key.isEmpty() ? artist.trim().toLowerCase(Locale.ROOT) : key;
    }
}
