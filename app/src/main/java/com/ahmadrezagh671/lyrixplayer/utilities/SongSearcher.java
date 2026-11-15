package com.ahmadrezagh671.lyrixplayer.utilities;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Song;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * In-memory search over a list of songs. Build it once (it pre-computes the searchable text of
 * every song), then call [search] for every query. Safe to call from a background thread.
 *
 * How a query is handled:
 *  - it is normalized (case, accents, punctuation, Persian / Arabic letter variants)
 *  - it is split into words; EVERY word must be found in at least one field of the song,
 *    so "adele hello 25" finds the song by artist + title + album
 *  - fields are weighted: title > artist > album / file name > the rest
 *  - matches at the start of a word beat matches in the middle of one, and exact / prefix
 *    matches of the whole field get a bonus
 *  - a word also matches when punctuation / spaces are ignored ("acdc" finds "AC/DC")
 */
public final class SongSearcher {

    /** The parts of a song that are searched. */
    public enum Field {
        TITLE(100, 0),
        ARTIST(60, 0),
        ALBUM(40, R.string.search_field_album),
        ALBUM_ARTIST(30, R.string.search_field_album_artist),
        COMPOSER(25, R.string.search_field_composer),
        GENRE(25, R.string.search_field_genre),
        FILE_NAME(30, R.string.search_field_file),
        FOLDER(12, R.string.search_field_folder),
        YEAR(12, R.string.search_field_year);

        final int weight;
        @StringRes
        private final int labelRes;

        Field(int weight, @StringRes int labelRes) {
            this.weight = weight;
            this.labelRes = labelRes;
        }

        /** Label to show next to a match, or 0 for title / artist (already visible in the row). */
        @StringRes
        public int getLabelRes() {
            return labelRes;
        }
    }

    public static final class Result {
        @NonNull
        public final Song song;
        /** Set only when the match was found in a part the row doesn't already show. */
        @Nullable
        public final Field matchField;
        @Nullable
        public final String matchValue;

        Result(@NonNull Song song, @Nullable Field matchField, @Nullable String matchValue) {
            this.song = song;
            this.matchField = matchField;
            this.matchValue = matchValue;
        }
    }

    private static final Field[] FIELDS = Field.values();

    private static final class Entry {
        final Song song;
        final String[] raw = new String[FIELDS.length];
        final String[] norm = new String[FIELDS.length];
        final String[] compact = new String[FIELDS.length];

        Entry(Song song) {
            this.song = song;
            raw[Field.TITLE.ordinal()] = clean(song.getTitle());
            raw[Field.ARTIST.ordinal()] = clean(song.getArtist());
            raw[Field.ALBUM.ordinal()] = clean(song.getAlbum());
            raw[Field.ALBUM_ARTIST.ordinal()] = clean(song.getAlbumArtist());
            raw[Field.COMPOSER.ordinal()] = clean(song.getComposer());
            raw[Field.GENRE.ordinal()] = clean(song.getGenre());
            raw[Field.FILE_NAME.ordinal()] = clean(song.getFileName());
            raw[Field.FOLDER.ordinal()] = folderOf(song.getPath());
            raw[Field.YEAR.ordinal()] = song.getYear() > 0 ? String.valueOf(song.getYear()) : "";

            for (int i = 0; i < FIELDS.length; i++) {
                norm[i] = SearchText.normalize(raw[i]);
                compact[i] = SearchText.compact(norm[i]);
            }
        }
    }

    private static final class Scored {
        final Entry entry;
        final double score;
        final Field matchField;

        Scored(Entry entry, double score, Field matchField) {
            this.entry = entry;
            this.score = score;
            this.matchField = matchField;
        }
    }

    private final List<Entry> entries;

    public SongSearcher(@NonNull List<Song> songs) {
        entries = new ArrayList<>(songs.size());
        for (Song song : songs) {
            entries.add(new Entry(song));
        }
    }

    /** Best matches first. An empty / punctuation-only query gives an empty list. */
    @NonNull
    public List<Result> search(@Nullable String query) {
        String q = SearchText.normalize(query);
        if (q.isEmpty()) {
            return Collections.emptyList();
        }
        String[] tokens = q.split(" ");
        int titleIndex = Field.TITLE.ordinal();

        List<Scored> scored = new ArrayList<>();
        for (Entry entry : entries) {
            double total = 0;
            Field otherField = null;
            double otherScore = 0;
            boolean allFound = true;

            for (String token : tokens) {
                double best = 0;
                Field bestField = null;
                for (Field field : FIELDS) {
                    double s = scoreToken(entry, field.ordinal(), token);
                    if (s > best) {
                        best = s;
                        bestField = field;
                    }
                }
                if (bestField == null) {
                    allFound = false;
                    break;
                }
                total += best;
                if (bestField.labelRes != 0 && best > otherScore) {
                    otherScore = best;
                    otherField = bestField;
                }
            }
            if (!allFound) {
                continue;
            }

            // whole query written the same way in the title
            String title = entry.norm[titleIndex];
            if (tokens.length > 1 && title.contains(q)) {
                total += 60;
            }
            if (title.startsWith(q)) {
                total += 40;
            }
            scored.add(new Scored(entry, total, otherField));
        }

        Collections.sort(scored, (a, b) -> {
            int c = Double.compare(b.score, a.score);
            if (c != 0) {
                return c;
            }
            return a.entry.norm[titleIndex].compareTo(b.entry.norm[titleIndex]);
        });

        List<Result> results = new ArrayList<>(scored.size());
        for (Scored s : scored) {
            Field f = s.matchField;
            results.add(new Result(s.entry.song, f, f == null ? null : s.entry.raw[f.ordinal()]));
        }
        return results;
    }

    private static double scoreToken(Entry entry, int field, String token) {
        String text = entry.norm[field];
        if (text.isEmpty()) {
            return 0;
        }
        double weight = FIELDS[field].weight;

        int index = text.indexOf(token);
        if (index >= 0) {
            boolean wordStart = index == 0
                    || text.charAt(index - 1) == ' '
                    || text.contains(" " + token);
            double score = wordStart ? weight : weight * 0.6;
            if (text.equals(token)) {
                score += weight * 0.5;
            } else if (text.startsWith(token)) {
                score += weight * 0.25;
            }
            return score;
        }

        if (entry.compact[field].contains(token)) {
            return weight * 0.4;
        }
        return 0;
    }

    @NonNull
    private static String clean(@Nullable String s) {
        if (s == null) {
            return "";
        }
        s = s.trim();
        return "<unknown>".equals(s) ? "" : s;
    }

    /** "/storage/emulated/0/Music/Rock/a.mp3" -> "Music/Rock" */
    @NonNull
    private static String folderOf(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        String p = path.replaceFirst("^/storage/emulated/\\d+/", "")
                .replaceFirst("^/storage/[^/]+/", "");
        int slash = p.lastIndexOf('/');
        return slash > 0 ? p.substring(0, slash) : "";
    }
}
