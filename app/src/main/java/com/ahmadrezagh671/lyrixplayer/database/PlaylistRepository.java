package com.ahmadrezagh671.lyrixplayer.database;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The one place the screens use to read and change playlists. Every call runs on a background
 * thread and gives its answer back on the main thread, so a screen can update itself directly.
 */
public final class PlaylistRepository {

    public static final int MAX_NAME_LENGTH = 60;

    /** Receives the answer, always on the main thread. */
    public interface Callback<T> {
        void onResult(T result);
    }

    private static PlaylistRepository instance;

    private final PlaylistDao dao;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PlaylistRepository(@NonNull Context context) {
        dao = LyrixDatabase.get(context).playlistDao();
    }

    public static synchronized PlaylistRepository get(@NonNull Context context) {
        if (instance == null) {
            instance = new PlaylistRepository(context);
        }
        return instance;
    }

    /** Trims the name and squeezes spaces: " My   mix " becomes "My mix". */
    @NonNull
    public static String cleanName(@Nullable String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ");
    }

    public void getPlaylists(@NonNull Callback<List<PlaylistInfo>> callback) {
        executor.execute(() -> post(callback, dao.getAll()));
    }

    /** Makes a playlist. The answer is its id, or -1 when the name is empty or already used. */
    public void create(@NonNull String name, @NonNull Callback<Long> callback) {
        executor.execute(() -> {
            String clean = cleanName(name);
            long id = -1;
            if (!clean.isEmpty() && dao.countWithName(clean, 0) == 0) {
                id = dao.insertPlaylist(new Playlist(clean, System.currentTimeMillis()));
            }
            post(callback, id);
        });
    }

    /** The answer is false when the new name is empty or used by another playlist. */
    public void rename(long playlistId, @NonNull String name, @NonNull Callback<Boolean> callback) {
        executor.execute(() -> {
            String clean = cleanName(name);
            boolean renamed = !clean.isEmpty() && dao.countWithName(clean, playlistId) == 0;
            if (renamed) {
                dao.rename(playlistId, clean);
            }
            post(callback, renamed);
        });
    }

    public void delete(long playlistId, @NonNull Runnable done) {
        executor.execute(() -> {
            dao.delete(playlistId);
            handler.post(done);
        });
    }

    public void deletePlaylists(@NonNull List<Long> playlistIds, @NonNull Runnable done) {
        executor.execute(() -> {
            for (long playlistId : playlistIds) {
                dao.delete(playlistId);
            }
            handler.post(done);
        });
    }

    /** The answer is false when the song was already in the playlist. */
    public void addSong(long playlistId, long songId, @NonNull Callback<Boolean> callback) {
        executor.execute(() -> {
            long row = dao.insertSong(new PlaylistSong(playlistId, songId, System.currentTimeMillis()));
            post(callback, row != -1);
        });
    }

    /** Adds several songs at once. The answer is how many were new (the rest were already in the playlist). */
    public void addSongs(long playlistId, @NonNull List<Long> songIds, @NonNull Callback<Integer> callback) {
        executor.execute(() -> {
            int added = 0;
            long now = System.currentTimeMillis();
            for (long songId : songIds) {
                // same moment for all would sort by songId; the order of the list is kept instead
                if (dao.insertSong(new PlaylistSong(playlistId, songId, now++)) != -1) {
                    added++;
                }
            }
            post(callback, added);
        });
    }

    public void removeSong(long playlistId, long songId, @NonNull Runnable done) {
        executor.execute(() -> {
            dao.removeSong(playlistId, songId);
            handler.post(done);
        });
    }

    /** Takes several songs out of one playlist (they stay on the phone). */
    public void removeSongs(long playlistId, @NonNull List<Long> songIds, @NonNull Runnable done) {
        executor.execute(() -> {
            for (long songId : songIds) {
                dao.removeSong(playlistId, songId);
            }
            handler.post(done);
        });
    }

    /** Call this when a song was deleted from the phone. */
    public void removeSongEverywhere(long songId) {
        executor.execute(() -> dao.removeSongEverywhere(songId));
    }

    public void getSongIds(long playlistId, @NonNull Callback<List<Long>> callback) {
        executor.execute(() -> post(callback, dao.getSongIds(playlistId)));
    }

    /** Ids of the playlists this song is already in. */
    public void getPlaylistIdsContaining(long songId, @NonNull Callback<Set<Long>> callback) {
        executor.execute(() -> post(callback, new HashSet<>(dao.getPlaylistIdsContaining(songId))));
    }

    private <T> void post(Callback<T> callback, T result) {
        handler.post(() -> callback.onResult(result));
    }
}
