package com.ahmadrezagh671.lyrixplayer.playback;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.CommandButton;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.SessionResult;

import com.ahmadrezagh671.lyrixplayer.MainActivity;
import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.widget.PlayerWidgetProvider;

import androidx.media3.common.MediaItem;

import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Owns the ExoPlayer and the MediaSession.
 * <p>
 * Because the player lives in a service (not in an Activity), music keeps playing when the app is
 * in the background, and Media3 automatically gives us the media notification, lock screen
 * controls, Bluetooth / headset buttons and audio focus handling.
 * <p>
 * Besides previous / play / next, the notification has a shuffle and a repeat button. They are
 * "custom session commands": the notification asks the session, the session changes the player,
 * and the buttons are redrawn whenever shuffle or repeat changes (from anywhere: the app, the
 * widget, headset...).
 */
@OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService {

    private static final String ACTION_TOGGLE_SHUFFLE = "com.ahmadrezagh671.lyrixplayer.action.TOGGLE_SHUFFLE";
    private static final String ACTION_CYCLE_REPEAT = "com.ahmadrezagh671.lyrixplayer.action.CYCLE_REPEAT";
    private static final SessionCommand SHUFFLE_COMMAND = new SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY);
    private static final SessionCommand REPEAT_COMMAND = new SessionCommand(ACTION_CYCLE_REPEAT, Bundle.EMPTY);

    /** While music plays, the position is saved this often. */
    private static final long SAVE_INTERVAL_MS = 5000;

    private MediaSession mediaSession;
    private PlaybackStateStore stateStore;
    private SleepTimerController sleepTimer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final Runnable saveTick = new Runnable() {
        @Override
        public void run() {
            if (mediaSession == null) {
                return;
            }
            Player player = mediaSession.getPlayer();
            stateStore.saveProgress(player);
            if (player.isPlaying()) {
                handler.postDelayed(this, SAVE_INTERVAL_MS);
            }
        }
    };

    /** Lets controllers (the notification, the lock screen) use our shuffle / repeat commands. */
    private final MediaSession.Callback sessionCallback = new MediaSession.Callback() {
        @Override
        public MediaSession.ConnectionResult onConnect(MediaSession session,
                                                       MediaSession.ControllerInfo controller) {
            SessionCommands commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(SHUFFLE_COMMAND)
                    .add(REPEAT_COMMAND)
                    .build();
            return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .build();
        }

        @Override
        public ListenableFuture<SessionResult> onCustomCommand(MediaSession session,
                                                               MediaSession.ControllerInfo controller,
                                                               SessionCommand customCommand,
                                                               Bundle args) {
            Player player = session.getPlayer();
            if (ACTION_TOGGLE_SHUFFLE.equals(customCommand.customAction)) {
                player.setShuffleModeEnabled(!player.getShuffleModeEnabled());
            } else if (ACTION_CYCLE_REPEAT.equals(customCommand.customAction)) {
                // same order as the player screen and the widget: off -> all -> one -> off
                switch (player.getRepeatMode()) {
                    case Player.REPEAT_MODE_OFF:
                        player.setRepeatMode(Player.REPEAT_MODE_ALL);
                        break;
                    case Player.REPEAT_MODE_ALL:
                        player.setRepeatMode(Player.REPEAT_MODE_ONE);
                        break;
                    default:
                        player.setRepeatMode(Player.REPEAT_MODE_OFF);
                        break;
                }
            } else {
                return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED));
            }
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        }
    };

    /** Keeps the saved state up to date (queue, song, position, shuffle / repeat). */
    private final Player.Listener saveListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                stateStore.saveQueue(player);
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY, // seeking
                    Player.EVENT_IS_PLAYING_CHANGED,     // pause / play
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED)) {
                stateStore.saveProgress(player);
            }
            // home screen widget: everything that changes what it shows (not seeking / ticks)
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED)) {
                PlayerWidgetProvider.refresh(getApplicationContext(), false);
            }
            if (events.containsAny(
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED)) {
                updateNotificationButtons();
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                handler.removeCallbacks(saveTick);
                if (player.isPlaying()) {
                    handler.postDelayed(saveTick, SAVE_INTERVAL_MS);
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        ExoPlayer player = new ExoPlayer.Builder(this)
                // true = ExoPlayer handles audio focus (pauses for calls, ducks for notifications...)
                .setAudioAttributes(audioAttributes, true)
                // pause when headphones are unplugged
                .setHandleAudioBecomingNoisy(true)
                // keep CPU awake while playing local files with the screen off
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build();

        // Tapping the notification opens the app
        Intent openApp = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent sessionActivity = PendingIntent.getActivity(
                this,
                0,
                openApp,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        mediaSession = new MediaSession.Builder(this, player)
                .setCallback(sessionCallback)
                .setSessionActivity(sessionActivity)
                // cover art for the notification / lock screen (the default loader can't read it on Android 10+)
                .setBitmapLoader(new ArtworkBitmapLoader(this))
                .build();

        stateStore = new PlaybackStateStore(this);
        player.addListener(saveListener);
        restoreLastSession(player); // sets shuffle / repeat from the last session, buttons follow via the listener
        updateNotificationButtons();

        sleepTimer = new SleepTimerController(this, player);
        sleepTimer.start();
    }

    /** (Re)draws the shuffle and repeat buttons so they show the current state. */
    private void updateNotificationButtons() {
        if (mediaSession == null) {
            return;
        }
        Player player = mediaSession.getPlayer();

        boolean shuffle = player.getShuffleModeEnabled();
        CommandButton shuffleButton = new CommandButton.Builder(
                shuffle ? CommandButton.ICON_SHUFFLE_ON : CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(getString(shuffle
                        ? R.string.notification_shuffle_off : R.string.notification_shuffle_on))
                .setSessionCommand(SHUFFLE_COMMAND)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build();

        int icon;
        int nameRes;
        switch (player.getRepeatMode()) {
            case Player.REPEAT_MODE_ALL:
                icon = CommandButton.ICON_REPEAT_ALL;
                nameRes = R.string.notification_repeat_one; // what a tap does next
                break;
            case Player.REPEAT_MODE_ONE:
                icon = CommandButton.ICON_REPEAT_ONE;
                nameRes = R.string.notification_repeat_off;
                break;
            default:
                icon = CommandButton.ICON_REPEAT_OFF;
                nameRes = R.string.notification_repeat_all;
                break;
        }
        CommandButton repeatButton = new CommandButton.Builder(icon)
                .setDisplayName(getString(nameRes))
                .setSessionCommand(REPEAT_COMMAND)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build();

        mediaSession.setMediaButtonPreferences(ImmutableList.of(shuffleButton, repeatButton));
    }

    /**
     * Puts back what was playing when the app was closed: same queue, same song, same position,
     * but paused. Skipped if something is already loaded (the user started music first).
     */
    private void restoreLastSession(Player player) {
        PlaybackStateStore.State state = stateStore.load();
        if (state == null) {
            return;
        }

        executor.execute(() -> {
            List<Song> library;
            try {
                library = FileUtils.getSongs(getApplicationContext());
            } catch (Exception e) {
                return; // e.g. no audio permission yet: nothing to restore
            }
            Map<Long, Song> byId = new HashMap<>(library.size() * 2);
            for (Song song : library) {
                byId.put(song.getId(), song);
            }

            List<MediaItem> items = new ArrayList<>(state.ids.size());
            int index = 0;
            boolean currentFound = false;
            for (long id : state.ids) {
                Song song = byId.get(id);
                if (song == null) {
                    continue; // deleted since
                }
                if (id == state.currentId) {
                    index = items.size();
                    currentFound = true;
                }
                items.add(PlaybackConnection.toMediaItem(song));
            }
            if (items.isEmpty()) {
                return;
            }

            int startIndex = index;
            long startPosition = currentFound ? state.positionMs : 0;
            handler.post(() -> {
                if (mediaSession == null || player.getMediaItemCount() > 0) {
                    return;
                }
                player.setRepeatMode(state.repeatMode);
                player.setShuffleModeEnabled(state.shuffle);
                player.setMediaItems(items, startIndex, startPosition);
                player.setPlayWhenReady(false); // restored, but paused
                player.prepare();
            });
        });
    }

    @Nullable
    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    /**
     * User swiped the app away from recents: keep playing if music is playing,
     * otherwise shut the service down.
     */
    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        if (mediaSession == null) {
            stopSelf();
            return;
        }
        Player player = mediaSession.getPlayer();
        stateStore.saveProgress(player);
        if (!player.getPlayWhenReady() || player.getMediaItemCount() == 0) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        if (sleepTimer != null) {
            sleepTimer.release();
        }
        if (mediaSession != null) {
            stateStore.saveProgress(mediaSession.getPlayer()); // last known position
            stateStore.markStopped();
            PlayerWidgetProvider.refresh(getApplicationContext(), false); // widget shows "paused"
            mediaSession.getPlayer().release();
            mediaSession.release();
            mediaSession = null;
        }
        super.onDestroy();
    }
}
