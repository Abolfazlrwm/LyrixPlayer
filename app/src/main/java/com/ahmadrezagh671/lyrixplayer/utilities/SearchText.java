package com.ahmadrezagh671.lyrixplayer.utilities;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;

/**
 * Turns text into a form that is easy to compare, so "Beyoncé", "BEYONCE" and "beyonce" all match,
 * punctuation doesn't get in the way, and Arabic / Persian variants of the same letter are equal.
 */
public final class SearchText {

    private SearchText() {
    }

    /**
     * Lower-case, no accents / diacritics, punctuation becomes a single space, digits from other
     * scripts become 0-9, Persian / Arabic look-alike letters are unified. Result has no leading or
     * trailing space.
     */
    @NonNull
    public static String normalize(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD);
        StringBuilder sb = new StringBuilder(decomposed.length());
        boolean lastWasSpace = true;

        for (int i = 0; i < decomposed.length(); i++) {
            char ch = decomposed.charAt(i);

            int type = Character.getType(ch);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK) {
                continue; // accents, Arabic harakat ...
            }
            if (ch == '\u200c' || ch == '\u200d' || ch == '\u0640') {
                continue; // zero-width (non-)joiner, tatweel
            }

            ch = mapChar(ch);

            if (Character.isLetterOrDigit(ch)) {
                sb.append(Character.toLowerCase(ch));
                lastWasSpace = false;
            } else if (!lastWasSpace) {
                sb.append(' ');
                lastWasSpace = true;
            }
        }

        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }

    /** Same as [normalize] without the spaces: "AC/DC" -> "acdc", "Don't" -> "dont". */
    @NonNull
    public static String compact(@NonNull String normalized) {
        return normalized.replace(" ", "");
    }

    private static char mapChar(char ch) {
        switch (ch) {
            case '\u064A': // Arabic yeh
            case '\u0649': // alef maksura
                return '\u06CC'; // Persian yeh
            case '\u0643': // Arabic kaf
                return '\u06A9'; // Persian keheh
            case '\u0629': // teh marbuta
            case '\u06C0': // heh with yeh above
                return '\u0647'; // heh
            case '\u0623': // alef with hamza above
            case '\u0625': // alef with hamza below
            case '\u0622': // alef with madda
                return '\u0627'; // alef
            case '\u0142': // ł
                return 'l';
            case '\u00F8': // ø
                return 'o';
            case '\u0111': // đ
                return 'd';
            default:
                break;
        }
        if (ch > 127 && Character.isDigit(ch)) {
            int digit = Character.digit(ch, 10);
            if (digit >= 0) {
                return (char) ('0' + digit); // Persian / Arabic-Indic digits
            }
        }
        return ch;
    }
}
