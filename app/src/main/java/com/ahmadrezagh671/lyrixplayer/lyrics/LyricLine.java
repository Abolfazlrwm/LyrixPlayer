package com.ahmadrezagh671.lyrixplayer.lyrics;

import java.util.Collections;
import java.util.List;

public class LyricLine {

    /** A timed range in the displayed text. An empty range ends the previous highlight. */
    public static final class Word {
        final long offsetMs;
        public final int start;
        public final int end;

        Word(long offsetMs, int start, int end) {
            this.offsetMs = offsetMs;
            this.start = start;
            this.end = end;
        }
    }

    /** Start time in ms. -1 for plain (not time-synced) lyrics. */
    public final long timeMs;
    public final String text;
    final List<Word> words;
    private final long originMs;

    public LyricLine(long timeMs, String text) {
        this.timeMs = timeMs;
        this.text = text;
        this.originMs = timeMs;
        this.words = Collections.emptyList();
    }

    LyricLine(long originMs, String text, List<Word> words) {
        // Clamp the seek target, not the origin: [offset:] may put just part of a line before 0.
        this.timeMs = Math.max(0, originMs);
        this.text = text;
        this.originMs = originMs;
        this.words = words;
    }

    public boolean hasWordTiming() {
        return !words.isEmpty();
    }

    long wordTimeMs(int index) {
        return originMs + words.get(index).offsetMs;
    }

    /** First boundary strictly after positionMs. Works in either playback direction after a seek. */
    int nextWordIndex(long positionMs) {
        int low = 0;
        int high = words.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (wordTimeMs(mid) <= positionMs) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
