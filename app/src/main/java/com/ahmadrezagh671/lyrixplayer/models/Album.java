package com.ahmadrezagh671.lyrixplayer.models;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.utilities.SearchText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One album and its songs, built from the songs' album tag.
 * <p>
 * Songs belong to the same album when the album name <b>and</b> the album's artist match (the "album
 * artist" tag, or the song's artist when there is none), so two different "Greatest Hits" don't get
 * mixed. Spellings that only differ in case, accents or punctuation are the same. Songs without an
 * album tag are collected under one "Unknown album" entry.
 */
public final class Album {

    /** Key of the "Unknown album" entry. Can never clash with a normalized name (no letters / digits). */
    private static final String UNKNOWN_KEY = "\u0000";
    /** Between the album part and the artist part of a key. */
    private static final char KEY_SEPARATOR = '\u0001';

    private final String key;
    private final String name;
    private final String artistName;
    private final List<Song> songs = new ArrayList<>();
    /** Oldest year of the songs, 0 when no song has one. */
    private int year;

    private Album(@NonNull String key, @NonNull String name, @NonNull String artistName) {
        this.key = key;
        this.name = name;
        this.artistName = artistName;
    }

    /** Stable identity of this album (used to find it again after the library was read again). */
    @NonNull
    public String getKey() {
        return key;
    }

    /** Name to show, as written in the first song's tag ("Unknown album" for untagged songs). */
    @NonNull
    public String getName() {
        return name;
    }

    /** Album artist to show; empty for "Unknown album" (its songs come from many artists). */
    @NonNull
    public String getArtistName() {
        return artistName;
    }

    public boolean isUnknown() {
        return UNKNOWN_KEY.equals(key);
    }

    /** The album's year, or 0 when none of its songs has one. */
    public int getYear() {
        return year;
    }

    @NonNull
    public List<Song> getSongs() {
        return Collections.unmodifiableList(songs);
    }

    public int getSongCount() {
        return songs.size();
    }

    /**
     * Picture for the list: the cover of the album's first song. (The album has no picture of its
     * own; a song without a cover simply shows the placeholder.)
     */
    @Nullable
    public Uri getCoverUri() {
        return songs.isEmpty() ? null : songs.get(0).getAlbumArtUri();
    }

    /** Second line of a row / the header: "Artist · 12 songs" (just "12 songs" for "Unknown album"). */
    @NonNull
    public String getDetails(@NonNull Context context) {
        int count = songs.size();
        String countText = context.getResources().getQuantityString(R.plurals.song_count, count, count);
        return artistName.isEmpty() ? countText : context.getString(R.string.album_details, artistName, countText);
    }

    /**
     * Groups songs by album. The albums come back in the order they were first seen; sort them
     * with {@link AlbumSortOption#sort}.
     *
     * @param unknownAlbumName  what to call the album of songs that have no album tag
     * @param unknownArtistName what to call an album whose artist is not tagged
     */
    @NonNull
    public static List<Album> group(@NonNull List<Song> songs, @NonNull String unknownAlbumName,
                                    @NonNull String unknownArtistName) {
        Map<String, Album> byKey = new LinkedHashMap<>();
        for (Song song : songs) {
            String artist = albumArtistOf(song);
            String key = keyOf(song.getAlbum(), artist);
            Album album = byKey.get(key);
            if (album == null) {
                if (UNKNOWN_KEY.equals(key)) {
                    album = new Album(key, unknownAlbumName, "");
                } else {
                    album = new Album(key, song.getAlbum().trim(), artist.isEmpty() ? unknownArtistName : artist);
                }
                byKey.put(key, album);
            }
            album.songs.add(song);
            if (song.getYear() > 0 && (album.year == 0 || song.getYear() < album.year)) {
                album.year = song.getYear();
            }
        }
        return new ArrayList<>(byKey.values());
    }

    /** The album with this key, or null (the album is gone, e.g. all its songs were deleted). */
    @Nullable
    public static Album find(@NonNull List<Album> albums, @Nullable String key) {
        if (key == null) {
            return null;
        }
        for (Album album : albums) {
            if (album.key.equals(key)) {
                return album;
            }
        }
        return null;
    }

    /** The album artist tag, or the song's artist when the album has none. Empty when both are missing. */
    @NonNull
    private static String albumArtistOf(@NonNull Song song) {
        String albumArtist = song.getAlbumArtist();
        if (isTagged(albumArtist)) {
            return albumArtist.trim();
        }
        return isTagged(song.getArtist()) ? song.getArtist().trim() : "";
    }

    @NonNull
    private static String keyOf(@Nullable String album, @NonNull String artist) {
        if (!isTagged(album)) {
            return UNKNOWN_KEY;
        }
        return comparable(album) + KEY_SEPARATOR + comparable(artist);
    }

    private static boolean isTagged(@Nullable String tag) {
        return tag != null && !tag.trim().isEmpty() && !"<unknown>".equals(tag);
    }

    @NonNull
    private static String comparable(@NonNull String text) {
        String normalized = SearchText.normalize(text);
        // a name made only of symbols ("!!!") normalizes to nothing: it is still a real name
        return normalized.isEmpty() ? text.trim().toLowerCase(Locale.ROOT) : normalized;
    }
}
