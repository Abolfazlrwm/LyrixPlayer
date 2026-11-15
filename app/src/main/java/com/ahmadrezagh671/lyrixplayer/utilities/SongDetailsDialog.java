package com.ahmadrezagh671.lyrixplayer.utilities;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shows everything we know about a song's file: tags, format, size, where it is stored... */
public final class SongDetailsDialog {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private SongDetailsDialog() {
    }

    /** Looks the song up (off the main thread) and shows the dialog. Pass an Activity as {@code context}. */
    public static void show(@NonNull Context context, long songId) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Song song = null;
            try {
                song = FileUtils.getSong(app, songId);
            } catch (RuntimeException ignored) {
                // no permission / MediaStore trouble: treated like "song not found"
            }
            Song found = song;
            HANDLER.post(() -> {
                if (context instanceof Activity && ((Activity) context).isFinishing()) {
                    return; // the screen was closed while we were reading
                }
                if (found == null) {
                    Toast.makeText(context, R.string.song_not_found, Toast.LENGTH_SHORT).show();
                } else {
                    showDialog(context, found);
                }
            });
        });
    }

    private static void showDialog(Context context, Song song) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_song_details, null);
        LinearLayout container = view.findViewById(R.id.layoutDetails);

        addRow(context, container, R.string.detail_title, song.getTitle());
        addRow(context, container, R.string.detail_artist, song.getArtist());
        addRow(context, container, R.string.detail_album, song.getAlbum());
        addRow(context, container, R.string.detail_album_artist, song.getAlbumArtist());
        addRow(context, container, R.string.detail_composer, song.getComposer());
        addRow(context, container, R.string.detail_genre, song.getGenre());
        addRow(context, container, R.string.detail_year, song.getYear() > 0 ? String.valueOf(song.getYear()) : null);
        // MediaStore keeps disc * 1000 + track in one number
        int track = song.getTrackNumber() % 1000;
        addRow(context, container, R.string.detail_track, track > 0 ? String.valueOf(track) : null);
        addRow(context, container, R.string.detail_duration, formatDuration(song.getDuration()));
        addRow(context, container, R.string.detail_file_name, song.getFileName());
        addRow(context, container, R.string.detail_path, song.getPath());
        addRow(context, container, R.string.detail_size,
                song.getSize() > 0 ? Formatter.formatFileSize(context, song.getSize()) : null);
        addRow(context, container, R.string.detail_format, song.getMimeType());
        addRow(context, container, R.string.detail_bitrate, song.getBitrate() > 0
                ? context.getString(R.string.detail_bitrate_value, song.getBitrate() / 1000) : null);
        addRow(context, container, R.string.detail_date_added, formatDate(song.getDateAdded()));
        addRow(context, container, R.string.detail_date_modified, formatDate(song.getDateModified()));

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.song_details)
                .setView(view)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    /** Adds "label / value" to the dialog. Missing values are left out instead of showing "null". */
    private static void addRow(Context context, LinearLayout container, @StringRes int label, @Nullable String value) {
        if (value == null || value.trim().isEmpty() || "<unknown>".equals(value)) {
            return;
        }
        View row = LayoutInflater.from(context).inflate(R.layout.item_detail_row, container, false);
        ((TextView) row.findViewById(R.id.tvDetailLabel)).setText(label);
        ((TextView) row.findViewById(R.id.tvDetailValue)).setText(value);
        container.addView(row);
    }

    @Nullable
    private static String formatDuration(long millis) {
        if (millis <= 0) {
            return null;
        }
        long totalSeconds = millis / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }

    /** MediaStore dates are in seconds. */
    @Nullable
    private static String formatDate(long seconds) {
        if (seconds <= 0) {
            return null;
        }
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(new Date(seconds * 1000L));
    }
}
