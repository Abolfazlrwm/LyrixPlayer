package com.ahmadrezagh671.lyrixplayer.models;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.ahmadrezagh671.lyrixplayer.R;

import java.text.Collator;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The ways the album list can be ordered. Add a new one here and in bottom_sheet_album_sort.xml. */
public enum AlbumSortOption {
    NAME(R.string.sort_name),
    ARTIST(R.string.sort_artist),
    YEAR(R.string.sort_year),
    SONG_COUNT(R.string.sort_song_count);

    public static final AlbumSortOption DEFAULT = NAME;

    @StringRes
    private final int labelRes;

    AlbumSortOption(@StringRes int labelRes) {
        this.labelRes = labelRes;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    /** Safe against old / damaged saved values. */
    @NonNull
    public static AlbumSortOption fromName(String name) {
        for (AlbumSortOption option : values()) {
            if (option.name().equals(name)) {
                return option;
            }
        }
        return DEFAULT;
    }

    /**
     * Sorts the list in place. "Unknown album" always stays at the end, and so do albums without a
     * year when sorting by year, whatever the direction. Call it on a background thread for big
     * libraries.
     */
    public static void sort(@NonNull List<Album> albums, @NonNull AlbumSortOption option, boolean ascending) {
        Comparator<Album> comparator = option.comparator();
        Collections.sort(albums, (a, b) -> {
            if (a.isUnknown() != b.isUnknown()) {
                return a.isUnknown() ? 1 : -1;
            }
            if (option == YEAR && (a.getYear() == 0) != (b.getYear() == 0)) {
                return a.getYear() == 0 ? 1 : -1;
            }
            int result = comparator.compare(a, b);
            return ascending ? result : -result;
        });
    }

    private Comparator<Album> comparator() {
        // language-aware, ignores case and accents (same rule as the song list)
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);

        Comparator<Album> byName = (a, b) -> collator.compare(a.getName(), b.getName());

        Comparator<Album> main;
        switch (this) {
            case ARTIST:
                main = (a, b) -> collator.compare(a.getArtistName(), b.getArtistName());
                break;
            case YEAR:
                main = (a, b) -> Integer.compare(a.getYear(), b.getYear());
                break;
            case SONG_COUNT:
                main = (a, b) -> Integer.compare(a.getSongCount(), b.getSongCount());
                break;
            case NAME:
            default:
                main = byName;
                break;
        }

        // equal values: fall back to the name, then to the key so the order is always stable
        return main
                .thenComparing(byName)
                .thenComparing(Album::getKey);
    }
}
