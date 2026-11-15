package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;

/** One place to look for lyrics (the song file or an online service). Runs on a background thread. */
public interface LyricsProvider {

    /** One of the {@link LyricsSource} ids. */
    @NonNull
    String getId();

    /**
     * @return raw lyrics text (LRC with timestamps, or plain), or null if this provider has none.
     * @throws IOException on network / server problems
     */
    @Nullable
    String fetch(@NonNull LyricsQuery query) throws IOException;
}
