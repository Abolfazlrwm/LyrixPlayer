package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What we know about the song we want lyrics for. */
public final class LyricsQuery {

    @NonNull
    public final String title;
    /** Empty when the song has no artist tag. */
    @NonNull
    public final String artist;
    /** 0 when unknown. */
    public final long durationMs;
    /** The audio file itself (needed to read lyrics embedded in it). May be null. */
    @Nullable
    public final Uri uri;

    public LyricsQuery(@NonNull String title, @NonNull String artist, long durationMs, @Nullable Uri uri) {
        this.title = title;
        this.artist = artist;
        this.durationMs = durationMs;
        this.uri = uri;
    }
}
