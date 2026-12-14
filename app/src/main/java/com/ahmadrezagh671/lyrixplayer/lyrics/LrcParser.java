package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses .lrc text.
 * <pre>
 * [ar:Artist]                 <- metadata, ignored
 * [offset:+200]               <- optional global shift in ms
 * [00:12.50] First line
 * [00:15.00][01:30.00] Repeated line (several timestamps)
 * [00:20.10] <00:20.10>word <00:20.50>level (enhanced LRC: word timing)
 * </pre>
 * If the text has no timestamps at all it is returned as plain lyrics.
 */
public final class LrcParser {

    private static final String TIMESTAMP = "(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?";
    private static final Pattern TIME_TAG = Pattern.compile("\\[" + TIMESTAMP + "]");
    private static final Pattern WORD_TAG = Pattern.compile("<" + TIMESTAMP + ">");
    private static final Pattern OFFSET_TAG =
            Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern METADATA_TAG = Pattern.compile(
            "^\\s*\\[(?:ar|ti|al|au|by|length|offset|re|ve|tool|la|lang|id|hash|sign|encoding)\\s*:[^\\]]*]\\s*$",
            Pattern.CASE_INSENSITIVE);

    private LrcParser() {
    }

    /** @return parsed lyrics, or null when the text contains no usable lines. */
    @Nullable
    public static Lyrics parse(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        raw = raw.replace("\uFEFF", ""); // BOM

        long offset = 0;
        Matcher offsetMatcher = OFFSET_TAG.matcher(raw);
        if (offsetMatcher.find()) {
            try {
                // Bound the shift so adding it to a cue cannot overflow the player clock.
                offset = Integer.parseInt(offsetMatcher.group(1));
            } catch (NumberFormatException ignored) {
            }
        }

        List<LyricLine> timed = new ArrayList<>();
        List<LyricLine> plain = new ArrayList<>();

        for (String line : raw.split("\\r?\\n")) {
            Matcher m = TIME_TAG.matcher(line);

            List<Long> times = new ArrayList<>();
            int textStart = 0;
            // only timestamps at the very start of the line count
            while (m.find() && m.start() == textStart) {
                times.add(toMillis(m));
                textStart = m.end();
            }

            if (!times.isEmpty()) {
                StringBuilder text = new StringBuilder();
                List<LyricLine.Word> words = parseWords(line.substring(textStart), times.get(0), text);
                String display = text.toString().trim();
                for (long time : times) {
                    timed.add(new LyricLine(time - offset, display, words));
                }
            } else if (!OFFSET_TAG.matcher(line).find() && !isMetadataTag(line)) {
                plain.add(new LyricLine(-1, line.trim()));
            }
        }

        if (!timed.isEmpty()) {
            Collections.sort(timed, new Comparator<LyricLine>() {
                @Override
                public int compare(LyricLine a, LyricLine b) {
                    return Long.compare(a.timeMs, b.timeMs);
                }
            });
            return new Lyrics(timed, true);
        }

        // trim blank lines at the start / end of plain lyrics
        while (!plain.isEmpty() && plain.get(0).text.isEmpty()) {
            plain.remove(0);
        }
        while (!plain.isEmpty() && plain.get(plain.size() - 1).text.isEmpty()) {
            plain.remove(plain.size() - 1);
        }
        if (plain.isEmpty()) {
            return null;
        }
        return new Lyrics(plain, false);
    }

    /**
     * The header lines of an .lrc file: [ar:..] [ti:..] [al:..] [by:..] [length:..] ...
     * Only the known names count, so a plain lyric line like "[Chorus: x2]" is kept.
     */
    private static boolean isMetadataTag(String line) {
        return METADATA_TAG.matcher(line).matches();
    }

    /**
     * Tags are absolute song times. Store offsets from the first line tag, so repeated lines
     * can share both the text and its timing. Untagged opening text starts with the line.
     */
    private static List<LyricLine.Word> parseWords(String raw, long lineMs, StringBuilder text) {
        Matcher tag = WORD_TAG.matcher(raw);
        if (!tag.find()) {
            text.append(raw);
            return Collections.emptyList();
        }

        List<LyricLine.Word> words = new ArrayList<>();
        int from = 0;
        long offset = 0;
        boolean ordered = true;
        do {
            appendWord(text, words, offset, raw, from, tag.start());
            long next = toMillis(tag) - lineMs;
            if (next < offset) {
                ordered = false;
            }
            offset = next;
            from = tag.end();
        } while (tag.find());
        appendWord(text, words, offset, raw, from, raw.length());

        // Broken timestamps shouldn't hide the lyric or highlight words out of order.
        return ordered ? Collections.unmodifiableList(words) : Collections.emptyList();
    }

    private static void appendWord(StringBuilder text, List<LyricLine.Word> words, long offset,
                                   String raw, int from, int to) {
        // Match String.trim() at the left edge before recording any UTF-16 indices.
        if (text.length() == 0) {
            while (from < to && raw.charAt(from) <= ' ') {
                from++;
            }
        }
        int start = text.length();
        text.append(raw, from, to);
        int end = text.length();
        // Keep spacing in the displayed string, but not in the underline.
        while (start < end && isPadding(text.charAt(start))) {
            start++;
        }
        while (end > start && isPadding(text.charAt(end - 1))) {
            end--;
        }
        if (start < end) {
            words.add(new LyricLine.Word(offset, start, end));
        } else if (!words.isEmpty()) {
            // A tag with no following text ends the word, even before the next line.
            words.add(new LyricLine.Word(offset, 0, 0));
        }
    }

    private static boolean isPadding(char ch) {
        return ch <= ' ' || Character.isWhitespace(ch);
    }

    private static long toMillis(Matcher timestamp) {
        String min = timestamp.group(1);
        String sec = timestamp.group(2);
        String fraction = timestamp.group(3);
        long ms = Long.parseLong(min) * 60_000L + Long.parseLong(sec) * 1000L;
        if (fraction != null) {
            long f = Long.parseLong(fraction);
            if (fraction.length() == 1) {
                f *= 100;
            } else if (fraction.length() == 2) {
                f *= 10;
            }
            ms += f;
        }
        return ms;
    }
}
