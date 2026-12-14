package com.ahmadrezagh671.lyrixplayer.lyrics;

import org.junit.Test;

import static org.junit.Assert.*;

public class LyricsPracticeTest {

    @Test
    public void seeksToTheTappedOccurrenceNotTheFirstChorus() {
        Lyrics lyrics = parse("[00:04][00:34]Light <00:04.5>up <00:05>the <00:05.5>sky<00:06>");
        assertEquals(5500, lyrics.seekTimeMs(0, 3));
        assertEquals(35500, lyrics.seekTimeMs(1, 3));
        assertEquals(34000, lyrics.seekTimeMs(1, -1));
        assertEquals(34000, lyrics.seekTimeMs(1, 4));
        assertPhrase(lyrics, 1, 34000, 36000);
    }

    @Test
    public void seekingHonorsOffsetsEvenForCuesBeforeZero() {
        Lyrics lyrics = parse("[offset:+200]\n[00:00.1]یک <00:00.6>دو <00:01.1>سه<00:01.6>");
        assertEquals(0, lyrics.seekTimeMs(0, 0));
        assertEquals(400, lyrics.seekTimeMs(0, 1));
        assertPhrase(lyrics, 0, 0, 1400);
    }

    @Test
    public void aLateTagDoesNotSeekOrLoopIntoAnotherLine() {
        Lyrics lyrics = parse("[00:01]Hello <00:04>world<00:05>\n[00:03]Next");
        assertEquals(1000, lyrics.seekTimeMs(0, 1));
        assertPhrase(lyrics, 0, 1000, 3000);
    }

    @Test
    public void explicitEndExcludesSilenceButKeepsPausesInsideTheLine() {
        Lyrics lyrics = parse("[00:01]A<00:02> <00:03>B<00:04><00:05>\n[00:10]Next");
        assertPhrase(lyrics, 0, 1000, 4000);
    }

    @Test
    public void ordinaryLinesUseTheNextTimestampAsAnExclusiveBound() {
        Lyrics lyrics = parse("[00:02]Line one\n[00:05]Line two");
        Lyrics.Phrase phrase = lyrics.phraseAt(0, 12000);
        assertNotNull(phrase);
        assertFalse(phrase.contains(1999));
        assertTrue(phrase.contains(2000));
        assertTrue(phrase.contains(4999));
        assertFalse(phrase.contains(5000));
        assertNull(lyrics.phraseAt(1, 12000));
    }

    @Test
    public void plainTextGapsAndOutOfBoundsRowsAreNotLoopTargets() {
        Lyrics lyrics = parse("[00:02]\n[00:04]Last");
        assertNull(lyrics.phraseAt(-1, 5000));
        assertNull(lyrics.phraseAt(0, 5000));
        assertNull(lyrics.phraseAt(2, 5000));
        assertNull(parse("No times").phraseAt(0, 5000));
    }

    @Test
    public void duplicateAndVeryShortPhrasesCannotStartSeekStorms() {
        Lyrics lyrics = parse("[00:00]A\n[00:00]B\n[00:00.499]C\n[00:00.999]D");
        assertNull(lyrics.phraseAt(0, 5000));
        assertNull(lyrics.phraseAt(1, 5000));
        assertPhrase(lyrics, 2, 499, 999);
    }

    @Test
    public void doesNotRaceTheEndOfTheTrack() {
        Lyrics lyrics = parse("[00:01]Line<00:04>");
        assertNull(lyrics.phraseAt(0, 3000));
        assertNull(lyrics.phraseAt(0, 4000));
        assertNotNull(lyrics.phraseAt(0, 5000));
    }

    private static Lyrics parse(String raw) {
        Lyrics result = LrcParser.parse(raw);
        assertNotNull(result);
        return result;
    }

    private static void assertPhrase(Lyrics lyrics, int index, long start, long end) {
        Lyrics.Phrase phrase = lyrics.phraseAt(index, 60000);
        assertNotNull(phrase);
        assertEquals(start, phrase.startMs);
        assertEquals(end, phrase.endMs);
    }
}
