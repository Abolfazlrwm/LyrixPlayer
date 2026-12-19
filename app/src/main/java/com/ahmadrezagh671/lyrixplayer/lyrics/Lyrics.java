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

    /** A tap on padding, an empty cue or a tag belonging to the next line seeks to the row. */
    public long seekTimeMs(int lineIndex, int wordIndex) {
        LyricLine line = lines.get(lineIndex);
        if (wordIndex < 0 || wordIndex >= line.words.size()) {
            return line.timeMs;
        }
        LyricLine.Word word = line.words.get(wordIndex);
        long time = Math.max(0, line.wordTimeMs(wordIndex));
        if (word.start == word.end || (lineIndex + 1 < lines.size()
                && time >= lines.get(lineIndex + 1).timeMs)) {
            return line.timeMs;
        }
        return time;
    }

    /** A bounded phrase, independent of the player's track/queue repeat settings. */
    public static final class Phrase {
        private static final long MIN_LENGTH_MS = 500;
        public final long startMs;
        public final long endMs;

        private Phrase(long startMs, long endMs) {
            this.startMs = startMs;
            this.endMs = endMs;
        }

        public boolean contains(long positionMs) {
            return positionMs >= startMs && positionMs < endMs;
        }
    }

    /** Never guess the end of a final line or loop across a track transition. */
    @Nullable
    public Phrase phraseAt(int index, long durationMs) {
        if (!synced || index < 0 || index >= lines.size()) {
            return null;
        }
        LyricLine line = lines.get(index);
        if (line.text.isEmpty()) {
            return null;
        }
        long end = index + 1 < lines.size() ? lines.get(index + 1).timeMs : Long.MAX_VALUE;
        // A final empty tag is an explicit stop; do not loop the silence after it.
        for (int i = line.words.size() - 1; i >= 0; i--) {
            LyricLine.Word word = line.words.get(i);
            if (word.start != word.end) {
                break;
            }
            end = Math.min(end, line.wordTimeMs(i));
        }
        if (end == Long.MAX_VALUE || end - line.timeMs < Phrase.MIN_LENGTH_MS
                || (durationMs > 0 && end >= durationMs)) {
            return null;
        }
        return new Phrase(line.timeMs, end);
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
