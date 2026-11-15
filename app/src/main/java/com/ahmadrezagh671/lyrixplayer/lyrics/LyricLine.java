package com.ahmadrezagh671.lyrixplayer.lyrics;

public class LyricLine {

    /** Start time in ms. -1 for plain (not time-synced) lyrics. */
    public final long timeMs;
    public final String text;

    public LyricLine(long timeMs, String text) {
        this.timeMs = timeMs;
        this.text = text;
    }
}
