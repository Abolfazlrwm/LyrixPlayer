package com.ahmadrezagh671.lyrixplayer.utilities;

import android.os.Bundle;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;

import com.ahmadrezagh671.lyrixplayer.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.function.Supplier;

/**
 * Everything "delete these songs from the phone" needs on one screen: our own "are you sure",
 * the system's delete ({@link SongDeleter}) and the clean up afterwards ({@link SongDeletion}).
 * Create it in {@code onCreate()}; call {@link #saveState} / {@link #restoreState} like the deleter.
 */
public final class SongDeleteFlow implements SongDeleteHost {

    private final ComponentActivity activity;
    private final SongDeleter deleter;

    /**
     * @param player       the player to take deleted songs out of (may return null if not connected)
     * @param afterDeleted runs once files were deleted and the app is cleaned up: refresh the screen here
     */
    public SongDeleteFlow(@NonNull ComponentActivity activity, @NonNull Supplier<Player> player,
                          @NonNull Runnable afterDeleted) {
        this.activity = activity;
        this.deleter = new SongDeleter(activity, new SongDeleter.Listener() {
            @Override
            public void onDeleted(@NonNull List<Long> songIds) {
                SongDeletion.afterDeleted(activity, songIds, player.get());
                afterDeleted.run();
            }

            @Override
            public void onFailed(int count) {
                SongDeletion.reportFailed(activity, count);
            }
        });
    }

    public void saveState(@NonNull Bundle out) {
        deleter.saveState(out);
    }

    public void restoreState(@Nullable Bundle saved) {
        deleter.restoreState(saved);
    }

    /** Our own "are you sure" first; on Android 11+ the system then asks once more before it deletes. */
    @Override
    public void deleteSongs(@NonNull List<Long> songIds, @NonNull Runnable confirmed) {
        int count = songIds.size();
        new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getResources().getQuantityString(R.plurals.delete_songs_title, count, count))
                .setMessage(activity.getResources().getQuantityString(R.plurals.delete_songs_message, count))
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    confirmed.run();
                    deleter.delete(songIds);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
