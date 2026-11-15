package com.ahmadrezagh671.lyrixplayer.models;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.ahmadrezagh671.lyrixplayer.R;

import java.text.Collator;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The ways the artist list can be ordered. Add a new one here and in bottom_sheet_artist_sort.xml. */
public enum ArtistSortOption {
    NAME(R.string.sort_name),
    SONG_COUNT(R.string.sort_song_count);

    public static final ArtistSortOption DEFAULT = NAME;

    @StringRes
    private final int labelRes;

    ArtistSortOption(@StringRes int labelRes) {
        this.labelRes = labelRes;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    /** Safe against old / damaged saved values. */
    @NonNull
    public static ArtistSortOption fromName(String name) {
        for (ArtistSortOption option : values()) {
            if (option.name().equals(name)) {
                return option;
            }
        }
        return DEFAULT;
    }

    /**
     * Sorts the list in place. "Unknown artist" always stays at the end, whatever the direction.
     * Call it on a background thread for big libraries.
     */
    public static void sort(@NonNull List<Artist> artists, @NonNull ArtistSortOption option, boolean ascending) {
        Comparator<Artist> comparator = option.comparator();
        Comparator<Artist> directed = ascending ? comparator : Collections.reverseOrder(comparator);
        Collections.sort(artists, (a, b) -> {
            if (a.isUnknown() != b.isUnknown()) {
                return a.isUnknown() ? 1 : -1;
            }
            return directed.compare(a, b);
        });
    }

    private Comparator<Artist> comparator() {
        // language-aware, ignores case and accents (same rule as the song list)
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);

        Comparator<Artist> byName = (a, b) -> collator.compare(a.getName(), b.getName());

        Comparator<Artist> main = this == SONG_COUNT
                ? (a, b) -> Integer.compare(a.getSongCount(), b.getSongCount())
                : byName;

        // equal values: fall back to the name, then to the key so the order is always stable
        return main
                .thenComparing(byName)
                .thenComparing(Artist::getKey);
    }
}
