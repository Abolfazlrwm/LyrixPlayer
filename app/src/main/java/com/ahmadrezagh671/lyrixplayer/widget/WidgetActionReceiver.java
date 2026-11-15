package com.ahmadrezagh671.lyrixplayer.widget;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.ahmadrezagh671.lyrixplayer.playback.PlaybackService;
import com.ahmadrezagh671.lyrixplayer.utilities.PlayerUtils;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles the widget buttons: connects to the playback service (starting it if needed), runs the
 * command, disconnects.
 */
public class WidgetActionReceiver extends BroadcastReceiver {

    public static final String ACTION_PLAY_PAUSE = "com.ahmadrezagh671.lyrixplayer.widget.PLAY_PAUSE";
    public static final String ACTION_PREVIOUS = "com.ahmadrezagh671.lyrixplayer.widget.PREVIOUS";
    public static final String ACTION_NEXT = "com.ahmadrezagh671.lyrixplayer.widget.NEXT";
    public static final String ACTION_SHUFFLE = "com.ahmadrezagh671.lyrixplayer.widget.SHUFFLE";
    public static final String ACTION_REPEAT = "com.ahmadrezagh671.lyrixplayer.widget.REPEAT";

    /** If the service was not running it restores the last queue first; wait for that this long. */
    private static final long WAIT_FOR_QUEUE_MS = 5000;
    /** Let the command reach the service before disconnecting. */
    private static final long RELEASE_DELAY_MS = 500;

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) {
            return;
        }
        Context app = context.getApplicationContext();
        PendingResult result = goAsync();
        Handler handler = new Handler(Looper.getMainLooper());

        // Starting the playback service from a widget tap while the app is in the background can be
        // refused by Android (12+). That must never crash the app: the widget simply does nothing.
        // finish() may be reached from several places (timeout, error, success): only the first counts.
        AtomicBoolean finished = new AtomicBoolean(false);
        ListenableFuture<MediaController> future;
        try {
            SessionToken token = new SessionToken(app, new ComponentName(app, PlaybackService.class));
            future = new MediaController.Builder(app, token).buildAsync();
        } catch (RuntimeException e) {
            result.finish();
            return;
        }

        Runnable finish = () -> {
            if (finished.compareAndSet(false, true)) {
                MediaController.releaseFuture(future);
                result.finish();
            }
        };

        future.addListener(() -> {
            MediaController controller;
            try {
                controller = future.get();
            } catch (Exception e) {
                finish.run();
                return;
            }
            whenQueueLoaded(controller, handler, () -> {
                try {
                    perform(controller, action);
                } catch (RuntimeException ignored) {
                    // e.g. the service was stopped by the system in the meantime
                }
                handler.postDelayed(finish, RELEASE_DELAY_MS);
            }, finish);
        }, ContextCompat.getMainExecutor(app));
    }

    private static void perform(@NonNull Player player, @NonNull String action) {
        switch (action) {
            case ACTION_PLAY_PAUSE:
                PlayerUtils.togglePlayPause(player);
                break;
            case ACTION_NEXT:
                player.seekToNext();
                break;
            case ACTION_PREVIOUS:
                player.seekToPrevious();
                break;
            case ACTION_SHUFFLE:
                player.setShuffleModeEnabled(!player.getShuffleModeEnabled());
                break;
            case ACTION_REPEAT:
                // off -> all -> one -> off
                int next;
                switch (player.getRepeatMode()) {
                    case Player.REPEAT_MODE_OFF:
                        next = Player.REPEAT_MODE_ALL;
                        break;
                    case Player.REPEAT_MODE_ALL:
                        next = Player.REPEAT_MODE_ONE;
                        break;
                    default:
                        next = Player.REPEAT_MODE_OFF;
                        break;
                }
                player.setRepeatMode(next);
                break;
            default:
                break;
        }
    }

    /** Runs [ready] once the player has a queue (right away if it does), or [timeout] if it never gets one. */
    private static void whenQueueLoaded(@NonNull Player player, @NonNull Handler handler,
                                        @NonNull Runnable ready, @NonNull Runnable timeout) {
        if (player.getMediaItemCount() > 0) {
            ready.run();
            return;
        }
        final boolean[] done = {false};
        Player.Listener listener = new Player.Listener() {
            @Override
            public void onTimelineChanged(@NonNull androidx.media3.common.Timeline timeline, int reason) {
                if (!done[0] && player.getMediaItemCount() > 0) {
                    done[0] = true;
                    player.removeListener(this);
                    ready.run();
                }
            }
        };
        player.addListener(listener);
        handler.postDelayed(() -> {
            if (!done[0]) {
                done[0] = true;
                player.removeListener(listener);
                timeout.run();
            }
        }, WAIT_FOR_QUEUE_MS);
    }
}
