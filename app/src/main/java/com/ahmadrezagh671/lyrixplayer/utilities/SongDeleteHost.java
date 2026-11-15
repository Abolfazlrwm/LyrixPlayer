package com.ahmadrezagh671.lyrixplayer.utilities;

import androidx.annotation.NonNull;

import java.util.List;

/** Implemented by the activity that can delete songs (it owns the {@link SongDeleter}). */
public interface SongDeleteHost {

    /**
     * Asks "are you sure?" and then deletes the songs from the phone.
     *
     * @param confirmed runs when the user said yes (e.g. to end a selection); not if they cancel
     */
    void deleteSongs(@NonNull List<Long> songIds, @NonNull Runnable confirmed);
}
