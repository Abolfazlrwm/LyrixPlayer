package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.Nullable;

import java.util.List;

public class Lyrics {

    public final List<LyricLine> lines;
    /** true = every line has a time (karaoke style), false = plain text. */
    public final boolean synced;
    /** Where these lyrics came from, see {@link LyricsSource}. Null while still being parsed. */
    @Nullable
    public final String source;

    public Lyrics(List<LyricLine> lines, boolean synced) {
        this(lines, synced, null);
    }

    public Lyrics(List<LyricLine> lines, boolean synced, @Nullable String source) {
        this.lines = lines;
        this.synced = synced;
        this.source = source;
    }

    public Lyrics withSource(String source) {
        return new Lyrics(lines, synced, source);
    }

    /** Index of the line that should be highlighted at [positionMs], or -1 before the first line. */
    public int indexAt(long positionMs) {
        if (!synced || lines.isEmpty()) {
            return -1;
        }
        int low = 0;
        int high = lines.size() - 1;
        int result = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lines.get(mid).timeMs <= positionMs) {
                result = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return result;
    }
}
