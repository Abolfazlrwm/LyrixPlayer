package com.ahmadrezagh671.lyrixplayer.lyrics;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class LrcParserTest {

    @Test
    public void demoFollowsBothScriptsAndReplaysTheChorusAfterSeeking() throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/karaoke.lrc")) {
            assertNotNull(input);
            Lyrics lyrics = parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            assertHighlight(lyrics, 0, 0, "One", 500);
            assertHighlight(lyrics, 500, 0, "two", 1000);
            assertHighlight(lyrics, 1500, 0, null, 2000);
            assertHighlight(lyrics, 2500, 1, "دو", 3000);
            assertHighlight(lyrics, 9500, 4, "sky", 10000);
            assertHighlight(lyrics, 6000, 3, null, 8000);
            assertHighlight(lyrics, 5500, 2, "sky", 6000);
            assertHighlight(lyrics, 10000, 5, null, -1);
        }
    }

    @Test
    public void delayedFirstWordAndExplicitEndLeaveUnhighlightedIntervals() {
        Lyrics lyrics = parse("[00:01] <00:01.2>Read <00:01.45>this<00:01:555>  ");
        assertHighlight(lyrics, 999, -1, null, 1000);
        assertHighlight(lyrics, 1000, 0, null, 1200);
        assertHighlight(lyrics, 1449, 0, "Read", 1450);
        assertHighlight(lyrics, 1450, 0, "this", 1555);
        assertHighlight(lyrics, 1555, 0, null, -1);
    }

    @Test
    public void preservesInteriorSpacesButExcludesThemFromTheHighlight() {
        Lyrics lyrics = parse("[00:00]   Start here  <00:01>  and <00:02>finish    ");
        assertEquals("Start here    and finish", lyrics.lines.get(0).text);
        assertHighlight(lyrics, 0, 0, "Start here", 1000);
        assertHighlight(lyrics, 1000, 0, "and", 2000);
        assertHighlight(lyrics, 2000, 0, "finish", -1);
    }

    @Test
    public void trimmedControlCharactersNeverExtendTheSpanPastTheDisplayedText() {
        Lyrics lyrics = parse("[00:00]<00:00>First <00:01>last\0");
        assertEquals("First last", lyrics.lines.get(0).text);
        assertHighlight(lyrics, 1000, 0, "last", -1);
    }

    @Test
    public void handlesEmojiAndAdjacentSyllablesWithoutSplittingOnSpaces() {
        Lyrics lyrics = parse("[00:00]<00:00>🎧<00:00.25>می‌<00:00.50>خوانم!");
        assertEquals("🎧می‌خوانم!", lyrics.lines.get(0).text);
        assertHighlight(lyrics, 0, 0, "🎧", 250);
        assertHighlight(lyrics, 250, 0, "می‌", 500);
        assertHighlight(lyrics, 500, 0, "خوانم!", -1);
    }

    @Test
    public void positiveOffsetCanMovePartOfALineBeforeZero() {
        Lyrics lyrics = parse("[offset:+300]\n[00:00.10]A <00:00.40>B<00:01>");
        assertEquals(0, lyrics.lines.get(0).timeMs);
        assertHighlight(lyrics, 0, 0, "A", 100);
        assertHighlight(lyrics, 100, 0, "B", 700);
        assertHighlight(lyrics, 700, 0, null, -1);
    }

    @Test
    public void negativeOffsetShiftsEveryRepetitionExactlyOnce() {
        Lyrics lyrics = parse("[offset:-250]\n[00:02][00:10]Go <00:02.4>now").withSource("local");
        assertHighlight(lyrics, 2249, -1, null, 2250);
        assertHighlight(lyrics, 2250, 0, "Go", 2650);
        assertHighlight(lyrics, 2650, 0, "now", 10250);
        assertHighlight(lyrics, 10250, 1, "Go", 10650);
        assertHighlight(lyrics, 10650, 1, "now", -1);
        assertSame(lyrics.highlightAt(2650).word, lyrics.highlightAt(10650).word);
    }

    @Test
    public void nextLineWinsOverLateWordEvenWhenInputIsUnsorted() {
        Lyrics lyrics = parse("[00:03]Next\n[00:01]Early <00:04>late");
        assertHighlight(lyrics, 2999, 0, "Early", 3000);
        assertHighlight(lyrics, 4000, 1, null, -1);
    }

    @Test
    public void gapsAndTiedTimestampsScheduleOnlyFutureChanges() {
        Lyrics lyrics = parse("[00:00]Go<00:01> <00:02>back <00:02>again");
        assertHighlight(lyrics, 0, 0, "Go", 1000);
        assertHighlight(lyrics, 1500, 0, null, 2000);
        assertHighlight(lyrics, 2000, 0, "again", -1);
    }

    @Test
    public void decreasingWordTimesFallBackToTheCleanLineOnly() {
        Lyrics lyrics = parse("[00:01]A <00:04>B <00:02>C\n[00:05]D <00:06>E");
        assertEquals("A B C", lyrics.lines.get(0).text);
        assertFalse(lyrics.lines.get(0).hasWordTiming());
        assertHighlight(lyrics, 2000, 0, null, 5000);
        assertHighlight(lyrics, 5000, 1, "D", 6000);
    }

    @Test
    public void ordinaryLrcKeepsBlankLinesAndLiteralAngleBrackets() {
        Lyrics lyrics = parse("\uFEFF[ar:Artist]\r\n[00:01]A < B\r\n[00:03]\r\n[00:04]Done");
        assertTrue(lyrics.synced);
        assertEquals("A < B", lyrics.lines.get(0).text);
        assertEquals("", lyrics.lines.get(1).text);
        assertHighlight(lyrics, 1000, 0, null, 3000);
        assertHighlight(lyrics, 3000, 1, null, 4000);
    }

    @Test
    public void plainLyricsKeepTextAndNeverScheduleAHighlight() {
        Lyrics lyrics = parse("[ti:Title]\n\n[Chorus: x2]\n<00:01>Notes\n  ");
        assertFalse(lyrics.synced);
        assertEquals(2, lyrics.lines.size());
        assertEquals("[Chorus: x2]", lyrics.lines.get(0).text);
        assertEquals("<00:01>Notes", lyrics.lines.get(1).text);
        assertHighlight(lyrics, 2000, -1, null, -1);
    }

    @Test
    public void emptyAndMetadataOnlyInputHaveNoLyrics() {
        assertNull(LrcParser.parse(null));
        assertNull(LrcParser.parse("\n \n"));
        assertNull(LrcParser.parse("[ar:Artist]\n[offset:+150]"));
    }

    private static Lyrics parse(String raw) {
        Lyrics lyrics = LrcParser.parse(raw);
        assertNotNull(lyrics);
        return lyrics;
    }

    private static void assertHighlight(Lyrics lyrics, long positionMs, int lineIndex,
                                        String expectedText, long nextChangeMs) {
        Lyrics.Highlight highlight = lyrics.highlightAt(positionMs);
        String at = "At " + positionMs + " ms";
        assertEquals(at, lineIndex, highlight.lineIndex);
        assertEquals(at, nextChangeMs, highlight.nextChangeMs);
        if (expectedText == null) {
            assertNull(at, highlight.word);
        } else {
            assertNotNull(at, highlight.word);
            String text = lyrics.lines.get(lineIndex).text;
            assertEquals(at, expectedText, text.substring(highlight.word.start, highlight.word.end));
        }
    }
}
