package com.ahmadrezagh671.lyrixplayer.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import com.ahmadrezagh671.lyrixplayer.utilities.PlayerUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Remembers what was playing (queue, current song, position, shuffle / repeat) so the app can pick
 * up where it left off after it was closed.
 * <p>
 * The queue is saved as song ids only (it can hold thousands of songs); the songs themselves are
 * looked up again when restoring, so songs deleted in the meantime are simply skipped.
 */
public final class PlaybackStateStore {

    static final class State {
        final List<Long> ids;
        final long currentId;
        final long positionMs;
        final boolean shuffle;
        final int repeatMode;

        State(List<Long> ids, long currentId, long positionMs, boolean shuffle, int repeatMode) {
            this.ids = ids;
            this.currentId = currentId;
            this.positionMs = positionMs;
            this.shuffle = shuffle;
            this.repeatMode = repeatMode;
        }
    }

    private static final String PREFS = "lyrix_playback_state";
    private static final String KEY_QUEUE = "queue_ids";
    private static final String KEY_CURRENT_ID = "current_id";
    private static final String KEY_POSITION = "position_ms";
    private static final String KEY_SHUFFLE = "shuffle";
    private static final String KEY_REPEAT = "repeat_mode";
    private static final String KEY_TITLE = "title";
    private static final String KEY_ARTIST = "artist";
    private static final String KEY_ART_URI = "art_uri";
    private static final String KEY_PLAYING = "playing";

    private final SharedPreferences prefs;

    public PlaybackStateStore(@NonNull Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Saves the list of songs. Call when the queue changes. An empty queue is never saved. */
    void saveQueue(@NonNull Player player) {
        int count = player.getMediaItemCount();
        if (count == 0) {
            return;
        }
        List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(player.getMediaItemAt(i).mediaId);
        }
        prefs.edit().putString(KEY_QUEUE, TextUtils.join(",", ids)).apply();
    }

    /** Saves the current song, position and modes. Cheap: call it often. */
    void saveProgress(@NonNull Player player) {
        MediaItem current = player.getCurrentMediaItem();
        if (current == null) {
            return;
        }
        // a finished song is remembered as "start of that song"
        long position = player.getPlaybackState() == Player.STATE_ENDED
                ? 0 : Math.max(0, player.getCurrentPosition());

        // title / artist / cover / playing are only for the home screen widget
        CharSequence title = current.mediaMetadata.title;
        CharSequence artist = current.mediaMetadata.artist;

        prefs.edit()
                .putString(KEY_TITLE, title == null ? "" : title.toString())
                .putString(KEY_ARTIST, artist == null ? "" : artist.toString())
                .putString(KEY_ART_URI, current.mediaMetadata.artworkUri == null
                        ? "" : current.mediaMetadata.artworkUri.toString())
                .putBoolean(KEY_PLAYING, PlayerUtils.isShowingPause(player))
                .putString(KEY_CURRENT_ID, current.mediaId)
                .putLong(KEY_POSITION, position)
                .putBoolean(KEY_SHUFFLE, player.getShuffleModeEnabled())
                .putInt(KEY_REPEAT, player.getRepeatMode())
                .apply();
    }

    /** @return the saved state, or null if nothing (usable) was saved yet. */
    @Nullable
    State load() {
        String queue = prefs.getString(KEY_QUEUE, null);
        if (TextUtils.isEmpty(queue)) {
            return null;
        }
        List<Long> ids = new ArrayList<>();
        for (String part : queue.split(",")) {
            try {
                ids.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
                // damaged entry: skip it
            }
        }
        if (ids.isEmpty()) {
            return null;
        }

        long currentId = -1;
        try {
            currentId = Long.parseLong(prefs.getString(KEY_CURRENT_ID, "-1"));
        } catch (NumberFormatException ignored) {
        }

        return new State(
                ids,
                currentId,
                prefs.getLong(KEY_POSITION, 0),
                prefs.getBoolean(KEY_SHUFFLE, false),
                prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        );
    }

    /** The service is gone: whatever was playing is not playing any more. */
    public void markStopped() {
        prefs.edit().putBoolean(KEY_PLAYING, false).apply();
    }

    /** What the home screen widget shows. Small and cheap to read. */
    public static final class NowPlaying {
        public final boolean hasSong;
        @NonNull
        public final String title;
        @NonNull
        public final String artist;
        @NonNull
        public final String artUri;
        public final boolean playing;
        public final boolean shuffle;
        public final int repeatMode;

        NowPlaying(boolean hasSong, @NonNull String title, @NonNull String artist,
                   @NonNull String artUri, boolean playing, boolean shuffle, int repeatMode) {
            this.hasSong = hasSong;
            this.title = title;
            this.artist = artist;
            this.artUri = artUri;
            this.playing = playing;
            this.shuffle = shuffle;
            this.repeatMode = repeatMode;
        }
    }

    @NonNull
    public NowPlaying loadNowPlaying() {
        return new NowPlaying(
                prefs.contains(KEY_CURRENT_ID),
                prefs.getString(KEY_TITLE, ""),
                prefs.getString(KEY_ARTIST, ""),
                prefs.getString(KEY_ART_URI, ""),
                prefs.getBoolean(KEY_PLAYING, false),
                prefs.getBoolean(KEY_SHUFFLE, false),
                prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        );
    }
}
