package com.ahmadrezagh671.lyrixplayer.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Does the actual sleep timer work inside PlaybackService: watches SleepTimerStore, fades the
 * volume out during the last seconds, then pauses.
 */
final class SleepTimerController implements SharedPreferences.OnSharedPreferenceChangeListener {

    /** Volume fades out over the last part of a time timer. */
    private static final long FADE_MS = 10_000;

    private final SleepTimerStore store;
    private final ExoPlayer player;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = this::tick;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            // "end of song" timer: the player has paused itself, the timer is done
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                    && store.getMode() == SleepTimerStore.MODE_END_OF_TRACK) {
                store.cancel();
            }
        }
    };

    SleepTimerController(@NonNull Context context, @NonNull ExoPlayer player) {
        this.store = new SleepTimerStore(context);
        this.player = player;
    }

    void start() {
        // an "end of song" timer from an earlier session must not catch the user by surprise
        if (store.getMode() == SleepTimerStore.MODE_END_OF_TRACK) {
            store.cancel();
        }
        player.addListener(playerListener);
        store.registerListener(this); // this object keeps the listener alive
        apply();
    }

    void release() {
        store.unregisterListener(this);
        handler.removeCallbacksAndMessages(null);
        player.removeListener(playerListener);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        apply();
    }

    /** Called whenever the setting changes (and once at start). */
    private void apply() {
        handler.removeCallbacks(tick);

        switch (store.getMode()) {
            case SleepTimerStore.MODE_END_OF_TRACK:
                player.setVolume(1f);
                player.setPauseAtEndOfMediaItems(true);
                break;

            case SleepTimerStore.MODE_TIME:
                player.setPauseAtEndOfMediaItems(false);
                tick();
                break;

            default:
                player.setPauseAtEndOfMediaItems(false);
                player.setVolume(1f); // cancelled in the middle of a fade
                break;
        }
    }

    private void tick() {
        long remaining = store.remainingMs();
        if (remaining <= 0) {
            player.pause();
            player.setVolume(1f);
            store.cancel(); // triggers apply() -> back to the idle state
            return;
        }

        if (remaining < FADE_MS) {
            player.setVolume(remaining / (float) FADE_MS);
            handler.postDelayed(tick, 200);
        } else {
            player.setVolume(1f);
            // wake up again in a second, or when the fade should start (whichever is first)
            handler.postDelayed(tick, Math.min(1000, remaining - FADE_MS + 1));
        }
    }
}
