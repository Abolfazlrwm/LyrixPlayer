package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.R;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Ids of the places lyrics can come from, and their display names. */
public final class LyricsSource {

    public static final String LRCLIB = "lrclib";
    public static final String LYRICS_OVH = "lyricsovh";
    /** Lyrics stored inside the audio file's tags. */
    public static final String EMBEDDED = "embedded";
    /** A .lrc file the user imported (or anything stored on the device without a known origin). */
    public static final String LOCAL = "local";

    /** Every source the user can order, in the default order (the file itself first: instant and offline). */
    public static final List<String> ORDERABLE =
            Collections.unmodifiableList(Arrays.asList(EMBEDDED, LRCLIB, LYRICS_OVH));

    private LyricsSource() {
    }

    /** One short line shown under the source name in the settings screen. */
    @NonNull
    public static String description(@NonNull Context context, @NonNull String source) {
        switch (source) {
            case EMBEDDED:
                return context.getString(R.string.lyrics_source_desc_embedded);
            case LRCLIB:
                return context.getString(R.string.lyrics_source_desc_lrclib);
            case LYRICS_OVH:
                return context.getString(R.string.lyrics_source_desc_lyricsovh);
            default:
                return "";
        }
    }

    @NonNull
    public static String label(@NonNull Context context, @Nullable String source) {
        if (source == null) {
            return context.getString(R.string.lyrics_source_local);
        }
        switch (source) {
            case EMBEDDED:
                return context.getString(R.string.lyrics_source_embedded);
            case LRCLIB:
                return context.getString(R.string.lyrics_source_lrclib);
            case LYRICS_OVH:
                return context.getString(R.string.lyrics_source_lyricsovh);
            default:
                return context.getString(R.string.lyrics_source_local);
        }
    }
}
