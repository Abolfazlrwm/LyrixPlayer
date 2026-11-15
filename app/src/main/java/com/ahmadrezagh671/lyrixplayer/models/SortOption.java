package com.ahmadrezagh671.lyrixplayer.models;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.ahmadrezagh671.lyrixplayer.R;

import java.text.Collator;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The ways the song list can be ordered. Add a new one here and in bottom_sheet_sort.xml. */
public enum SortOption {
    NAME(R.string.sort_name),
    ARTIST(R.string.sort_artist),
    ALBUM(R.string.sort_album),
    DURATION(R.string.sort_duration),
    DATE_ADDED(R.string.sort_date_added),
    TRACK(R.string.sort_track);

    public static final SortOption DEFAULT = NAME;

    @StringRes
    private final int labelRes;

    SortOption(@StringRes int labelRes) {
        this.labelRes = labelRes;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    /** Safe against old / damaged saved values. */
    @NonNull
    public static SortOption fromName(String name) {
        for (SortOption option : values()) {
            if (option.name().equals(name)) {
                return option;
            }
        }
        return DEFAULT;
    }

    /** Sorts the list in place. Call it on a background thread for big libraries. */
    public static void sort(@NonNull List<Song> songs, @NonNull SortOption option, boolean ascending) {
        Comparator<Song> comparator = option.comparator();
        Collections.sort(songs, ascending ? comparator : Collections.reverseOrder(comparator));
    }

    private Comparator<Song> comparator() {
        // language-aware, ignores case and accents ("Émilie" sits with the E's)
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);

        Comparator<Song> byTitle = (a, b) -> collator.compare(text(a.getTitle()), text(b.getTitle()));

        Comparator<Song> main;
        switch (this) {
            case ARTIST:
                main = (a, b) -> collator.compare(text(a.getArtist()), text(b.getArtist()));
                break;
            case ALBUM:
                main = (a, b) -> collator.compare(text(a.getAlbum()), text(b.getAlbum()));
                break;
            case DURATION:
                main = (a, b) -> Long.compare(a.getDuration(), b.getDuration());
                break;
            case DATE_ADDED:
                main = (a, b) -> Long.compare(a.getDateAdded(), b.getDateAdded());
                break;
            case TRACK:
                // disc + track number; songs without a number go to the end
                main = (a, b) -> Integer.compare(trackKey(a), trackKey(b));
                break;
            case NAME:
            default:
                main = byTitle;
                break;
        }

        // equal values: fall back to the title, then to the id so the order is always stable
        return main
                .thenComparing(byTitle)
                .thenComparingLong(Song::getId);
    }

    private static int trackKey(Song song) {
        return song.getTrackNumber() > 0 ? song.getTrackNumber() : Integer.MAX_VALUE;
    }

    private static String text(String s) {
        if (s == null || "<unknown>".equals(s)) {
            return "";
        }
        return s;
    }
}
