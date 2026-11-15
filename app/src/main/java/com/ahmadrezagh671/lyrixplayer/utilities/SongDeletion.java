package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistRepository;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What the app does after song files were deleted from the phone (same for every screen). */
public final class SongDeletion {

    private SongDeletion() {
    }

    /** Takes the songs out of the queue, the playlists and the lyrics cache, and tells the lists. */
    public static void afterDeleted(@NonNull Context context, @NonNull List<Long> songIds,
                                    @Nullable Player player) {
        Set<String> mediaIds = new HashSet<>();
        for (long id : songIds) {
            mediaIds.add(String.valueOf(id));
        }

        if (player != null) {
            // backwards, so the positions we haven't looked at yet don't move
            for (int i = player.getMediaItemCount() - 1; i >= 0; i--) {
                if (mediaIds.contains(player.getMediaItemAt(i).mediaId)) {
                    player.removeMediaItem(i); // the next song starts; an empty queue closes the player screen
                }
            }
        }

        PlaylistRepository playlists = PlaylistRepository.get(context);
        LyricsRepository lyrics = LyricsRepository.get(context);
        for (long id : songIds) {
            playlists.removeSongEverywhere(id);
            lyrics.forget(String.valueOf(id));
        }

        LibraryEvents.songsChanged(); // the lists read the library again when they come back
        int count = songIds.size();
        Toast.makeText(context,
                context.getResources().getQuantityString(R.plurals.songs_deleted, count, count),
                Toast.LENGTH_SHORT).show();
    }

    public static void reportFailed(@NonNull Context context, int count) {
        Toast.makeText(context,
                context.getResources().getQuantityString(R.plurals.songs_delete_failed, count, count),
                Toast.LENGTH_SHORT).show();
    }
}
