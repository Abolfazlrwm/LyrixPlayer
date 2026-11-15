package com.ahmadrezagh671.lyrixplayer.playback;

import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.Set;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * App-wide bridge to the {@link PlaybackService}.
 * <p>
 * The UI never touches ExoPlayer directly. It talks to a {@link MediaController}, which is a
 * {@link Player} that forwards everything to the player living in the service.
 * Every screen (MainActivity mini player, PlayerActivity, fragments) shares this one connection.
 * <p>
 * All methods must be called on the main thread.
 */
public final class PlaybackConnection {

    private static final String TAG = "PlaybackConnection";

    public interface Callback {
        void onReady(@NonNull Player player);
    }

    private static PlaybackConnection instance;

    public static synchronized PlaybackConnection get(@NonNull Context context) {
        if (instance == null) {
            instance = new PlaybackConnection(context.getApplicationContext());
        }
        return instance;
    }

    private final Context appContext;
    private final List<Callback> pending = new ArrayList<>();
    private final Random random = new Random();

    @Nullable
    private ListenableFuture<MediaController> controllerFuture;
    @Nullable
    private MediaController controller;

    private PlaybackConnection(Context appContext) {
        this.appContext = appContext;
    }

    /** Starts connecting to the service (does nothing if already connected / connecting). */
    public void connect() {
        if (controllerFuture != null) {
            return;
        }

        SessionToken token = new SessionToken(
                appContext,
                new ComponentName(appContext, PlaybackService.class)
        );

        ListenableFuture<MediaController> future =
                new MediaController.Builder(appContext, token).buildAsync();
        controllerFuture = future;

        future.addListener(() -> {
            try {
                controller = future.get();
            } catch (Exception e) {
                Log.e(TAG, "Could not connect to PlaybackService", e);
                controllerFuture = null;
                pending.clear();
                return;
            }
            List<Callback> callbacks = new ArrayList<>(pending);
            pending.clear();
            for (Callback callback : callbacks) {
                callback.onReady(controller);
            }
        }, ContextCompat.getMainExecutor(appContext));
    }

    /** Disconnects. The service (and the music) keeps going if something is playing. */
    public void release() {
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
        }
        controllerFuture = null;
        controller = null;
        pending.clear();
    }

    @Nullable
    public Player getPlayer() {
        return controller;
    }

    /** Runs the callback right away if connected, otherwise as soon as the connection is ready. */
    public void runWhenReady(@NonNull Callback callback) {
        if (controller != null) {
            callback.onReady(controller);
            return;
        }
        pending.add(callback);
        connect();
    }

    /** Plays [songs] starting at [index]. The whole list becomes the queue (next / previous work). */
    public void playSongs(@NonNull List<Song> songs, int index) {
        start(songs, index, null);
    }

    /** Plays the whole list from the first song (shuffle = false) or from a random one (true). */
    public void playAll(@NonNull List<Song> songs, boolean shuffle) {
        if (songs.isEmpty()) {
            return;
        }
        int index = shuffle ? random.nextInt(songs.size()) : 0;
        start(songs, index, shuffle);
    }

    /** What {@link #addToQueue} did. */
    public interface QueueResultListener {
        /**
         * @param added   songs that were put in the queue
         * @param skipped songs that were already in the queue (they are not added twice)
         * @param started true if there was no queue: the songs were started instead of added
         */
        void onResult(int added, int skipped, boolean started);
    }

    /**
     * Adds the songs at the end of the queue, without interrupting what is playing. Songs that are
     * already in the queue are skipped. If nothing is queued, they are played instead.
     */
    public void addToQueue(@NonNull List<Song> songs, @NonNull QueueResultListener listener) {
        if (songs.isEmpty()) {
            listener.onResult(0, 0, false);
            return;
        }
        runWhenReady(player -> {
            if (player.getMediaItemCount() == 0) {
                player.setMediaItems(toMediaItems(songs));
                player.prepare();
                player.play();
                listener.onResult(songs.size(), 0, true);
                return;
            }

            Set<String> queued = new HashSet<>();
            for (int i = 0; i < player.getMediaItemCount(); i++) {
                queued.add(player.getMediaItemAt(i).mediaId);
            }
            List<Song> fresh = new ArrayList<>();
            for (Song song : songs) {
                if (queued.add(String.valueOf(song.getId()))) { // also drops duplicates within the list
                    fresh.add(song);
                }
            }
            if (!fresh.isEmpty()) {
                player.addMediaItems(toMediaItems(fresh));
            }
            listener.onResult(fresh.size(), songs.size() - fresh.size(), false);
        });
    }

    private void start(@NonNull List<Song> songs, int index, @Nullable Boolean shuffle) {
        if (songs.isEmpty() || index < 0 || index >= songs.size()) {
            return;
        }

        runWhenReady(player -> {
            if (shuffle != null) {
                player.setShuffleModeEnabled(shuffle);
            }

            if (isSamePlaylist(player, songs)) {
                // Queue is already loaded: don't rebuild it, just jump (tapping the song that is
                // already playing doesn't restart it).
                if (player.getCurrentMediaItemIndex() != index) {
                    player.seekTo(index, C.TIME_UNSET);
                } else if (player.getPlaybackState() == Player.STATE_ENDED) {
                    player.seekToDefaultPosition();
                }
            } else {
                player.setMediaItems(toMediaItems(songs), index, C.TIME_UNSET);
            }

            player.prepare();
            player.play();
        });
    }

    private static boolean isSamePlaylist(Player player, List<Song> songs) {
        if (player.getMediaItemCount() != songs.size()) {
            return false;
        }
        for (int i = 0; i < songs.size(); i++) {
            String id = String.valueOf(songs.get(i).getId());
            if (!id.equals(player.getMediaItemAt(i).mediaId)) {
                return false;
            }
        }
        return true;
    }

    private static List<MediaItem> toMediaItems(List<Song> songs) {
        List<MediaItem> items = new ArrayList<>(songs.size());
        for (Song song : songs) {
            items.add(toMediaItem(song));
        }
        return items;
    }

    /** Title / artist / artwork go in the metadata: the UI and the notification both read it. */
    public static MediaItem toMediaItem(Song song) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .setTitle(song.getTitle())
                .setArtist(song.getArtist())
                .setArtworkUri(song.getAlbumArtUri())
                .setDurationMs(song.getDuration())
                .build();

        return new MediaItem.Builder()
                .setMediaId(String.valueOf(song.getId()))
                .setUri(song.getUri())
                .setMediaMetadata(metadata)
                // survives the trip between the service and the UI (used to read embedded lyrics)
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder()
                        .setMediaUri(song.getUri())
                        .build())
                .build();
    }
}
