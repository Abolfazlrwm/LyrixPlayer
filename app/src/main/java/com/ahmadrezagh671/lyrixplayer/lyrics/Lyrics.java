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

    /** What to show now and when the player should check again (-1 at the end). */
    public static final class Highlight {
        public final int lineIndex;
        @Nullable public final LyricLine.Word word;
        public final long nextChangeMs;

        private Highlight(int lineIndex, @Nullable LyricLine.Word word, long nextChangeMs) {
            this.lineIndex = lineIndex;
            this.word = word;
            this.nextChangeMs = nextChangeMs;
        }
    }

    public Highlight highlightAt(long positionMs) {
        int index = indexAt(positionMs);
        long next = synced && index + 1 < lines.size() ? lines.get(index + 1).timeMs : Long.MAX_VALUE;
        LyricLine.Word word = null;
        if (index >= 0) {
            LyricLine line = lines.get(index);
            int upcoming = line.nextWordIndex(positionMs);
            if (upcoming > 0) {
                LyricLine.Word current = line.words.get(upcoming - 1);
                if (current.start < current.end) {
                    word = current;
                }
            }
            if (upcoming < line.words.size()) {
                // A new line takes precedence over any remaining tags in this one.
                next = Math.min(next, line.wordTimeMs(upcoming));
            }
        }
        return new Highlight(index, word, next == Long.MAX_VALUE ? -1 : next);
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
