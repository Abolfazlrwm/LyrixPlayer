package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Log;

import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class FileUtils {

    private static final String TAG = "FileUtils";

    private FileUtils() {
    }

    /**
     * Reads the songs of the library, as chosen in Settings ("Only show music"). Do not call on the
     * main thread with big libraries. Never throws: if MediaStore can't be read (permission taken
     * away, provider trouble) the answer is an empty list, so screens stop "loading" instead of
     * hanging.
     */
    public static List<Song> getSongs(Context context) {
        String selection;
        if (SettingsManager.get(context).isOnlyMusic()) {
            // "Only show music" is on: just what MediaStore marks as music
            selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
        } else {
            // Everything that is a real audio file, except the phone's own sounds. (IS_MUSIC != 0
            // would also hide audiobooks, podcasts and files whose tags don't say "music".)
            selection = "(" + MediaStore.Audio.Media.IS_RINGTONE + " IS NULL OR "
                    + MediaStore.Audio.Media.IS_RINGTONE + " = 0) AND ("
                    + MediaStore.Audio.Media.IS_NOTIFICATION + " IS NULL OR "
                    + MediaStore.Audio.Media.IS_NOTIFICATION + " = 0) AND ("
                    + MediaStore.Audio.Media.IS_ALARM + " IS NULL OR "
                    + MediaStore.Audio.Media.IS_ALARM + " = 0)";
        }
        return query(context, selection);
    }

    /** One song by its MediaStore id, whatever the "Only show music" setting says. null if it is gone. */
    @Nullable
    public static Song getSong(Context context, long id) {
        List<Song> songs = query(context, MediaStore.Audio.Media._ID + " = " + id);
        return songs.isEmpty() ? null : songs.get(0);
    }

    /**
     * The songs with these MediaStore ids, whatever the "Only show music" setting says (a playlist
     * keeps its songs either way). The order is not the order of {@code ids}; ids that no longer
     * exist are simply missing.
     */
    public static List<Song> getSongsByIds(Context context, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        // the ids are numbers, so putting them straight into the query is safe
        StringBuilder list = new StringBuilder();
        for (long id : ids) {
            if (list.length() > 0) {
                list.append(',');
            }
            list.append(id);
        }
        return query(context, MediaStore.Audio.Media._ID + " IN (" + list + ")");
    }

    @SuppressWarnings("deprecation") // DATA is the simplest way to get the full file path
    private static List<Song> query(Context context, String selection) {
        try {
            return queryUnsafe(context, selection);
        } catch (RuntimeException e) {
            // SecurityException (no / revoked permission), IllegalArgumentException, ...
            Log.w(TAG, "Could not read the music library", e);
            return new ArrayList<>();
        }
    }

    @SuppressWarnings("deprecation")
    private static List<Song> queryUnsafe(Context context, String selection) {

        List<Song> songs = new ArrayList<>();

        Uri collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        List<String> columns = new ArrayList<>();
        columns.add(MediaStore.Audio.Media._ID);
        columns.add(MediaStore.Audio.Media.TITLE);
        columns.add(MediaStore.Audio.Media.ARTIST);
        columns.add(MediaStore.Audio.Media.DURATION);
        columns.add(MediaStore.Audio.Media.ALBUM_ID);
        columns.add(MediaStore.Audio.Media.ALBUM);
        columns.add(MediaStore.Audio.Media.COMPOSER);
        columns.add(MediaStore.Audio.Media.YEAR);
        columns.add(MediaStore.Audio.Media.TRACK);
        columns.add(MediaStore.Audio.Media.DISPLAY_NAME);
        columns.add(MediaStore.Audio.Media.DATA);
        columns.add(MediaStore.Audio.Media.DATE_ADDED);
        columns.add(MediaStore.Audio.Media.DATE_MODIFIED);
        columns.add(MediaStore.Audio.Media.SIZE);
        columns.add(MediaStore.Audio.Media.MIME_TYPE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            columns.add(MediaStore.Audio.Media.GENRE);
            columns.add(MediaStore.Audio.Media.ALBUM_ARTIST);
            columns.add(MediaStore.Audio.Media.BITRATE);
        }

        String sortOrder = MediaStore.Audio.Media.TITLE + " ASC";

        try (Cursor cursor = context.getContentResolver().query(
                collection,
                columns.toArray(new String[0]),
                selection,
                null,
                sortOrder
        )) {

            if (cursor == null) {
                return songs;
            }

            int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            int titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
            int artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
            int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            int albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);

            // optional columns: -1 when the device doesn't have them
            int albumColumn = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int composerColumn = cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER);
            int yearColumn = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR);
            int trackColumn = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK);
            int nameColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME);
            int dataColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            int addedColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
            int modifiedColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED);
            int sizeColumn = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE);
            int mimeColumn = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
            int bitrateColumn = -1;
            int genreColumn = -1;
            int albumArtistColumn = -1;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                genreColumn = cursor.getColumnIndex(MediaStore.Audio.Media.GENRE);
                albumArtistColumn = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST);
                bitrateColumn = cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE);
            }

            while (cursor.moveToNext()) {

                long id = cursor.getLong(idColumn);
                long albumId = cursor.getLong(albumIdColumn);

                Uri songUri = ContentUris.withAppendedId(collection, id);

                // Android 10+: the cover is read from the song itself (see AudioThumbnailLoader).
                // Older versions still use the album-art address.
                Uri albumArtUri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? songUri
                        : ContentUris.withAppendedId(
                                Uri.parse("content://media/external/audio/albumart"), albumId);

                songs.add(new Song.Builder(id, songUri)
                        .title(cursor.getString(titleColumn))
                        .artist(cursor.getString(artistColumn))
                        .duration(cursor.getLong(durationColumn))
                        .albumArtUri(albumArtUri)
                        .album(string(cursor, albumColumn))
                        .albumArtist(string(cursor, albumArtistColumn))
                        .composer(string(cursor, composerColumn))
                        .genre(string(cursor, genreColumn))
                        .year(yearColumn >= 0 ? cursor.getInt(yearColumn) : 0)
                        .trackNumber(trackColumn >= 0 ? cursor.getInt(trackColumn) : 0)
                        .fileName(string(cursor, nameColumn))
                        .path(string(cursor, dataColumn))
                        .dateAdded(addedColumn >= 0 ? cursor.getLong(addedColumn) : 0)
                        .dateModified(modifiedColumn >= 0 ? cursor.getLong(modifiedColumn) : 0)
                        .size(sizeColumn >= 0 ? cursor.getLong(sizeColumn) : 0)
                        .mimeType(string(cursor, mimeColumn))
                        .bitrate(bitrateColumn >= 0 ? cursor.getInt(bitrateColumn) : 0)
                        .build());
            }
        }

        return songs;
    }

    private static String string(Cursor cursor, int column) {
        return column >= 0 ? cursor.getString(column) : null;
    }
}
