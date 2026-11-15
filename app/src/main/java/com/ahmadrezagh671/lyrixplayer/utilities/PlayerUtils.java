package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;

import androidx.annotation.NonNull;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;

import com.ahmadrezagh671.lyrixplayer.R;

import java.util.Locale;

public class PlayerUtils {

    private PlayerUtils() {
    }

    /** True when the button should show "pause" (music is playing or about to play). */
    public static boolean isShowingPause(@NonNull Player player) {
        int state = player.getPlaybackState();
        return player.getPlayWhenReady()
                && state != Player.STATE_ENDED
                && state != Player.STATE_IDLE;
    }

    public static void togglePlayPause(@NonNull Player player) {
        if (isShowingPause(player)) {
            player.pause();
            return;
        }
        int state = player.getPlaybackState();
        if (state == Player.STATE_IDLE) {
            player.prepare();
        } else if (state == Player.STATE_ENDED) {
            player.seekToDefaultPosition();
        }
        player.play();
    }

    /** The audio file of a media item, if known. */
    @Nullable
    public static Uri getSongUri(@NonNull MediaItem item) {
        if (item.localConfiguration != null) {
            return item.localConfiguration.uri;
        }
        return item.requestMetadata.mediaUri;
    }

    public static String displayTitle(@NonNull Context context, @NonNull MediaMetadata metadata) {
        CharSequence title = metadata.title;
        if (title == null || title.toString().trim().isEmpty()) {
            return context.getString(R.string.unknown_title);
        }
        return title.toString();
    }

    public static String displayArtist(@NonNull Context context, @NonNull MediaMetadata metadata) {
        CharSequence artist = metadata.artist;
        // MediaStore uses "<unknown>" when a file has no artist tag
        if (artist == null
                || artist.toString().trim().isEmpty()
                || "<unknown>".equals(artist.toString())) {
            return context.getString(R.string.unknown_artist);
        }
        return artist.toString();
    }

    /** 3:05 or 1:02:03 */
    public static String formatTime(long ms) {
        if (ms < 0) {
            ms = 0;
        }
        long totalSeconds = ms / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        if (hours > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }
}
