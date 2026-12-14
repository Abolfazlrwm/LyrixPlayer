package com.ahmadrezagh671.lyrixplayer;

import java.util.List;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeletion;
import android.os.Bundle;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import android.content.Intent;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.adapters.LyricsAdapter;
import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsQuery;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsRepository;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsSource;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistRepository;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.utilities.PlaylistDialogs;
import com.ahmadrezagh671.lyrixplayer.fragments.SleepTimerBottomSheet;
import com.ahmadrezagh671.lyrixplayer.playback.SleepTimerStore;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeleter;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDetailsDialog;
import com.ahmadrezagh671.lyrixplayer.utilities.PlayerUtils;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

/**
 * Full screen player. Opened from the mini player in MainActivity.
 * It controls the same player (through the same PlaybackConnection), so nothing restarts.
 */
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_SHOW_LYRICS = "show_lyrics";
    private static final String STATE_LYRICS_VISIBLE = "lyrics_visible";
    private static final long PROGRESS_INTERVAL_MS = 250;
    /** After the user scrolls the lyrics by hand, don't auto-scroll for this long. */
    private static final long USER_SCROLL_PAUSE_MS = 3000;

    private static final int LYRICS_LOADING = 0;
    private static final int LYRICS_CONTENT = 1;
    private static final int LYRICS_MESSAGE = 2;

    private ImageView ivArtwork;
    private View layoutLyrics;
    private RecyclerView rvLyrics;
    private View progressLyrics;
    private View layoutLyricsMessage;
    private TextView tvLyricsMessage;
    private View btnRetryLyrics;
    private View btnImportLyrics;
    private TextView tvTopTitle;
    private TextView tvTitle;
    private TextView tvArtist;
    private TextView tvCurrentTime;
    private TextView tvDuration;
    private SeekBar seekBar;
    private FloatingActionButton fabPlayPause;
    private ImageButton ibLyrics;
    private ImageButton ibMore;
    private ImageButton ibLyricsSource;
    private ImageButton ibShuffle;
    private ImageButton ibRepeat;

    private PlaybackConnection connection;
    private Player boundPlayer;
    private boolean started;
    private boolean userSeeking;
    private boolean lyricsVisible;
    private MediaItem shownItem;

    private LyricsRepository lyricsRepository;
    private SongDeleter songDeleter;
    private LyricsAdapter lyricsAdapter;
    private LinearLayoutManager lyricsLayoutManager;
    private ActivityResultLauncher<String[]> importLyricsLauncher;
    private Lyrics lyrics;
    private String lyricsRequestedFor;
    private int activeLine = -1;
    private long lastUserScrollMs;

    /**
     * How long to wait for the saved queue to come back when this screen is opened while the
     * playback service was not running (widget tap after the app was closed). The service restores
     * the last queue in the background, so for a moment the player is empty.
     */
    private static final long RESTORE_WAIT_MS = 4000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable leaveIfStillEmpty = () -> {
        if (started && (boundPlayer == null || boundPlayer.getCurrentMediaItem() == null)) {
            leave();
        }
    };
    private final Runnable lyricsTick = () -> syncLyricsPosition(false);
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            if (boundPlayer != null && boundPlayer.isPlaying()) {
                handler.postDelayed(this, PROGRESS_INTERVAL_MS);
            }
        }
    };

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(Player player, Player.Events events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED)) {
                bindItem(player);
            }
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                bindPlayState(player);
            }
            boolean seek = events.contains(Player.EVENT_POSITION_DISCONTINUITY);
            if (seek) {
                updateProgress(); // The regular progress tick is stopped while paused.
            }
            if (seek || events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                syncLyricsPosition(seek);
            }
            if (events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
                    || events.contains(Player.EVENT_REPEAT_MODE_CHANGED)) {
                bindModes(player);
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            Toast.makeText(PlayerActivity.this, R.string.playback_error, Toast.LENGTH_SHORT).show();
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_player);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutPlayerRoot), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        connection = PlaybackConnection.get(this);
        lyricsRepository = LyricsRepository.get(this);

        importLyricsLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onLyricsFilePicked
        );

        // must be created here: it registers for results, which has to happen before the screen starts
        songDeleter = new SongDeleter(this, new SongDeleter.Listener() {
            @Override
            public void onDeleted(@NonNull List<Long> songIds) {
                SongDeletion.afterDeleted(PlayerActivity.this, songIds, boundPlayer);
            }

            @Override
            public void onFailed(int count) {
                SongDeletion.reportFailed(PlayerActivity.this, count);
            }
        });

        songDeleter.restoreState(savedInstanceState);

        findViews();
        initLyricsList();
        initClicks();

        boolean showLyrics = savedInstanceState != null
                ? savedInstanceState.getBoolean(STATE_LYRICS_VISIBLE)
                : getIntent().getBooleanExtra(EXTRA_SHOW_LYRICS, false);
        setLyricsVisible(showLyrics, false);
    }

    private void findViews() {
        ivArtwork = findViewById(R.id.ivArtwork);
        layoutLyrics = findViewById(R.id.layoutLyrics);
        rvLyrics = findViewById(R.id.rvLyrics);
        progressLyrics = findViewById(R.id.pbLyrics);
        layoutLyricsMessage = findViewById(R.id.layoutLyricsMessage);
        tvLyricsMessage = findViewById(R.id.tvLyricsMessage);
        btnRetryLyrics = findViewById(R.id.btnRetryLyrics);
        btnImportLyrics = findViewById(R.id.btnImportLyrics);
        tvTopTitle = findViewById(R.id.tvTopTitle);
        tvTitle = findViewById(R.id.tvTitle);
        tvArtist = findViewById(R.id.tvArtist);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvDuration = findViewById(R.id.tvDuration);
        seekBar = findViewById(R.id.sbProgress);
        fabPlayPause = findViewById(R.id.fabPlayPause);
        ibLyrics = findViewById(R.id.ibLyrics);
        ibMore = findViewById(R.id.ibMore);
        ibLyricsSource = findViewById(R.id.ibLyricsSource);
        ibShuffle = findViewById(R.id.ibShuffle);
        ibRepeat = findViewById(R.id.ibRepeat);
    }

    /**
     * Closes this screen. If there is no screen below it (opened from the widget or a
     * notification while the app was closed), open the main screen first so the app
     * doesn't just disappear.
     */
    private void leave() {
        if (isTaskRoot()) {
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    private void initClicks() {
        findViewById(R.id.ibCollapse).setOnClickListener(v -> leave());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leave();
            }
        });

        ibLyrics.setOnClickListener(v -> setLyricsVisible(!lyricsVisible, true));
        ibLyricsSource.setOnClickListener(v -> showSourceDialog());
        ibMore.setOnClickListener(this::showSongMenu);
        btnRetryLyrics.setOnClickListener(v -> loadLyricsIfNeeded(true));
        btnImportLyrics.setOnClickListener(v -> importLyricsLauncher.launch(new String[]{"*/*"}));

        fabPlayPause.setOnClickListener(v -> {
            if (boundPlayer != null) {
                PlayerUtils.togglePlayPause(boundPlayer);
            }
        });
        findViewById(R.id.ibNext).setOnClickListener(v -> {
            if (boundPlayer != null) {
                boundPlayer.seekToNext();
            }
        });
        findViewById(R.id.ibPrevious).setOnClickListener(v -> {
            if (boundPlayer != null) {
                // restarts the song if it's past the first few seconds, otherwise goes back
                boundPlayer.seekToPrevious();
            }
        });
        ibShuffle.setOnClickListener(v -> {
            if (boundPlayer != null) {
                boundPlayer.setShuffleModeEnabled(!boundPlayer.getShuffleModeEnabled());
            }
        });
        ibRepeat.setOnClickListener(v -> {
            if (boundPlayer == null) {
                return;
            }
            // off -> repeat all -> repeat one -> off
            switch (boundPlayer.getRepeatMode()) {
                case Player.REPEAT_MODE_OFF:
                    boundPlayer.setRepeatMode(Player.REPEAT_MODE_ALL);
                    break;
                case Player.REPEAT_MODE_ALL:
                    boundPlayer.setRepeatMode(Player.REPEAT_MODE_ONE);
                    break;
                default:
                    boundPlayer.setRepeatMode(Player.REPEAT_MODE_OFF);
                    break;
            }
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    tvCurrentTime.setText(PlayerUtils.formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                userSeeking = false;
                if (boundPlayer != null) {
                    boundPlayer.seekTo(bar.getProgress());
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_LYRICS_VISIBLE, lyricsVisible);
        songDeleter.saveState(outState);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        connection.runWhenReady(player -> {
            if (started) {
                bindPlayer(player);
            }
        });
    }

    @Override
    protected void onStop() {
        started = false;
        handler.removeCallbacks(progressTick);
        handler.removeCallbacks(lyricsTick);
        handler.removeCallbacks(leaveIfStillEmpty);
        if (boundPlayer != null) {
            boundPlayer.removeListener(playerListener);
            boundPlayer = null;
        }
        super.onStop();
    }

    // Binding player state to the UI
    private void bindPlayer(Player player) {
        if (boundPlayer != player) {
            if (boundPlayer != null) {
                boundPlayer.removeListener(playerListener);
            }
            boundPlayer = player;
            player.addListener(playerListener);
        }
        bindItem(player);
        bindPlayState(player);
        bindModes(player);
        syncLyricsPosition(true);
    }

    private void bindItem(Player player) {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null) {
            if (shownItem != null) {
                leave(); // the queue was cleared while we were showing a song
            } else {
                // Nothing yet: the service may still be restoring the last queue. Give it a moment;
                // the player's timeline event calls this method again as soon as songs arrive.
                handler.removeCallbacks(leaveIfStillEmpty);
                handler.postDelayed(leaveIfStillEmpty, RESTORE_WAIT_MS);
            }
            return;
        }
        handler.removeCallbacks(leaveIfStillEmpty);

        MediaMetadata metadata = item.mediaMetadata;
        tvTitle.setText(PlayerUtils.displayTitle(this, metadata));
        tvArtist.setText(PlayerUtils.displayArtist(this, metadata));

        boolean songChanged = shownItem == null || !item.mediaId.equals(shownItem.mediaId);
        if (songChanged) {
            Glide.with(this)
                    .load(metadata.artworkUri)
                    .placeholder(R.drawable.ic_album_placeholder)
                    .error(R.drawable.ic_album_placeholder)
                    .centerCrop()
                    .into(ivArtwork);
        }
        shownItem = item;
        if (songChanged) {
            // new song: forget the old lyrics, load the new ones if the panel is open
            lyrics = null;
            lyricsRequestedFor = null;
            activeLine = -1;
            updateTopTitle();
            loadLyricsIfNeeded(false);
        }

        updateProgress();
    }

    private void bindPlayState(Player player) {
        boolean showPause = PlayerUtils.isShowingPause(player);
        fabPlayPause.setImageResource(showPause ? R.drawable.ic_pause : R.drawable.ic_play);
        fabPlayPause.setContentDescription(getString(showPause ? R.string.cd_pause : R.string.cd_play));

        handler.removeCallbacks(progressTick);
        updateProgress();
        if (player.isPlaying()) {
            handler.postDelayed(progressTick, PROGRESS_INTERVAL_MS);
        }
    }

    private void bindModes(Player player) {
        ibShuffle.setSelected(player.getShuffleModeEnabled());

        int repeat = player.getRepeatMode();
        ibRepeat.setSelected(repeat != Player.REPEAT_MODE_OFF);
        ibRepeat.setImageResource(
                repeat == Player.REPEAT_MODE_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
    }

    private void updateProgress() {
        if (boundPlayer == null) {
            return;
        }
        long duration = boundPlayer.getDuration();
        if (duration == C.TIME_UNSET || duration < 0) {
            duration = 0;
        }
        int max = (int) duration;
        if (seekBar.getMax() != max) {
            seekBar.setMax(max);
            tvDuration.setText(PlayerUtils.formatTime(duration));
        }

        if (!userSeeking) {
            long position = Math.min(boundPlayer.getCurrentPosition(), duration);
            seekBar.setProgress((int) position);
            tvCurrentTime.setText(PlayerUtils.formatTime(position));
        }
    }

    /** Toggles between the artwork and the lyrics panel. */
    private void setLyricsVisible(boolean visible, boolean animate) {
        lyricsVisible = visible;
        ibLyrics.setSelected(visible);

        if (animate) {
            Fade fade = new Fade();
            fade.setDuration(200);
            TransitionManager.beginDelayedTransition(findViewById(R.id.layoutPlayerRoot), fade);
        }
        layoutLyrics.setVisibility(visible ? View.VISIBLE : View.GONE);
        ibLyricsSource.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        ivArtwork.setVisibility(visible ? View.INVISIBLE : View.VISIBLE);

        updateTopTitle();

        // lyrics are only downloaded when the panel is actually opened
        loadLyricsIfNeeded(false);
        syncLyricsPosition(true);
    }

    /**
     * Top bar text: where the lyrics on screen come from (LRCLIB, lyrics.ovh, music file, imported file).
     * Whenever no lyrics are showing (panel closed, loading, not found) it shows the app name.
     */
    private void updateTopTitle() {
        if (lyricsVisible && lyrics != null) {
            tvTopTitle.setText(getString(R.string.lyrics_source_format,
                    LyricsSource.label(this, lyrics.source)));
        } else {
            tvTopTitle.setText(R.string.app_name);
        }
    }

    private void initLyricsList() {
        lyricsLayoutManager = new LinearLayoutManager(this);
        rvLyrics.setLayoutManager(lyricsLayoutManager);
        rvLyrics.setItemAnimator(null);

        lyricsAdapter = new LyricsAdapter(line -> {
            if (boundPlayer != null && line.timeMs >= 0) {
                lastUserScrollMs = 0;
                boundPlayer.seekTo(line.timeMs);
            }
        });
        rvLyrics.setAdapter(lyricsAdapter);

        // half-screen padding at top and bottom so the first / last line can sit in the center
        rvLyrics.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int half = (b - t) / 2;
            if (rvLyrics.getPaddingTop() != half) {
                rvLyrics.setPadding(0, half, 0, half);
            }
        });

        // if the user scrolls by hand, leave them alone for a few seconds
        rvLyrics.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    lastUserScrollMs = SystemClock.uptimeMillis();
                }
            }
        });
    }

    private void showLyricsState(int state) {
        if (state != LYRICS_CONTENT) {
            handler.removeCallbacks(lyricsTick);
        }
        progressLyrics.setVisibility(state == LYRICS_LOADING ? View.VISIBLE : View.GONE);
        rvLyrics.setVisibility(state == LYRICS_CONTENT ? View.VISIBLE : View.GONE);
        layoutLyricsMessage.setVisibility(state == LYRICS_MESSAGE ? View.VISIBLE : View.GONE);
    }

    /** Loads lyrics for the current song if the panel is open and they aren't loaded yet. */
    private void loadLyricsIfNeeded(boolean force) {
        if (!lyricsVisible || shownItem == null) {
            return;
        }
        String mediaId = shownItem.mediaId;
        if (!force && mediaId.equals(lyricsRequestedFor)) {
            return;
        }
        lyricsRequestedFor = mediaId;
        lyrics = null;
        activeLine = -1;
        updateTopTitle();
        showLyricsState(LYRICS_LOADING);

        lyricsRepository.load(mediaId, buildLyricsQuery(shownItem), (result, networkError) -> {
            // ignore answers for a song we've already moved away from
            if (isDestroyed() || !mediaId.equals(lyricsRequestedFor)) {
                return;
            }
            onLyricsLoaded(result, networkError);
        });
    }

    private void onLyricsLoaded(@Nullable Lyrics result, boolean networkError) {
        if (result == null) {
            lyrics = null;
            tvLyricsMessage.setText(networkError
                    ? R.string.lyrics_network_error
                    : R.string.lyrics_not_found);
            btnRetryLyrics.setVisibility(networkError ? View.VISIBLE : View.GONE);
            showLyricsState(LYRICS_MESSAGE);
            updateTopTitle();
            return;
        }

        lyrics = result;
        activeLine = -1;
        lyricsAdapter.setLyrics(result);
        lyricsLayoutManager.scrollToPositionWithOffset(0, 0);
        showLyricsState(LYRICS_CONTENT);
        updateTopTitle();
        rvLyrics.post(() -> syncLyricsPosition(true));
    }

    private void onLyricsFilePicked(@Nullable Uri uri) {
        if (uri == null || shownItem == null) {
            return;
        }
        String mediaId = shownItem.mediaId;
        Lyrics previous = lyrics; // kept on screen if the file turns out to be unusable
        lyricsRequestedFor = mediaId;
        lyrics = null;
        updateTopTitle();
        showLyricsState(LYRICS_LOADING);

        lyricsRepository.importFile(mediaId, buildLyricsQuery(shownItem), uri, (result, networkError) -> {
            if (isDestroyed() || !mediaId.equals(lyricsRequestedFor)) {
                return;
            }
            if (result == null) {
                Toast.makeText(this, R.string.lyrics_import_invalid, Toast.LENGTH_SHORT).show();
                restorePreviousLyrics(previous, false);
                return;
            }
            onLyricsLoaded(result, false);
        });
    }

    /** Puts the lyrics that were showing before a failed import / source change back (or "not found" if there were none). */
    private void restorePreviousLyrics(@Nullable Lyrics previous, boolean networkError) {
        if (previous == null) {
            onLyricsLoaded(null, networkError);
            return;
        }
        lyrics = previous;
        activeLine = -1;
        showLyricsState(LYRICS_CONTENT);
        updateTopTitle();
        rvLyrics.post(() -> syncLyricsPosition(true));
    }

    // Change where the lyrics of THIS song come from
    /** Title, artist, length and file of a song: everything the lyrics sources need. */
    private LyricsQuery buildLyricsQuery(MediaItem item) {
        MediaMetadata metadata = item.mediaMetadata;
        String title = metadata.title != null ? metadata.title.toString() : "";
        String artist = metadata.artist != null ? metadata.artist.toString() : "";
        if ("<unknown>".equals(artist)) {
            artist = "";
        }
        long duration = metadata.durationMs != null ? metadata.durationMs : 0;
        return new LyricsQuery(title, artist, duration, PlayerUtils.getSongUri(item));
    }

    private static final String CHOICE_AUTO = "auto";

    private void showSourceDialog() {
        if (shownItem == null) {
            return;
        }

        // Automatic, then every orderable source, then "import a file"
        java.util.List<String> ids = new java.util.ArrayList<>();
        ids.add(CHOICE_AUTO);
        ids.addAll(LyricsSource.ORDERABLE);
        ids.add(LyricsSource.LOCAL);

        String[] labels = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (CHOICE_AUTO.equals(id)) {
                labels[i] = getString(R.string.lyrics_source_auto);
            } else if (LyricsSource.LOCAL.equals(id)) {
                labels[i] = getString(R.string.lyrics_import);
            } else {
                labels[i] = LyricsSource.label(this, id);
            }
        }

        // tick the source the current lyrics came from
        int checked = -1;
        if (lyrics != null && lyrics.source != null && !LyricsSource.LOCAL.equals(lyrics.source)) {
            checked = ids.indexOf(lyrics.source);
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.lyrics_choose_source)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    onSourceChosen(ids.get(which));
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // Song menu (the three dots): add to playlist, details, delete
    private void showSongMenu(View anchor) {
        MediaItem item = shownItem;
        long songId = songIdOf(item);
        if (item == null || songId < 0) {
            return;
        }
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.inflate(R.menu.player_song_menu);
        // show the remaining time right in the menu while a timer is running
        String timerStatus = new SleepTimerStore(this).statusText(this);
        if (timerStatus != null) {
            menu.getMenu().findItem(R.id.menuSleepTimer)
                    .setTitle(getString(R.string.menu_sleep_timer) + " \u00b7 " + timerStatus);
        }
        menu.setOnMenuItemClickListener(menuItem -> {
            int id = menuItem.getItemId();
            if (id == R.id.menuAddToPlaylist) {
                PlaylistDialogs.showAddToPlaylist(this, songId);
                return true;
            } else if (id == R.id.menuSleepTimer) {
                SleepTimerBottomSheet.show(getSupportFragmentManager());
                return true;
            } else if (id == R.id.menuSongDetails) {
                SongDetailsDialog.show(this, songId);
                return true;
            } else if (id == R.id.menuDeleteSong) {
                confirmDeleteSong(item, songId);
                return true;
            }
            return false;
        });
        menu.show();
    }

    /** Our own "are you sure" first; on Android 11+ the system then asks once more before it deletes. */
    private void confirmDeleteSong(MediaItem item, long songId) {
        CharSequence title = item.mediaMetadata.title;
        String name = title == null || title.toString().trim().isEmpty()
                ? getString(R.string.unknown_title) : title.toString();
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_song_title)
                .setMessage(getString(R.string.delete_song_message, name))
                .setPositiveButton(R.string.delete, (dialog, which) -> songDeleter.delete(songId))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** MediaStore id of the song, or -1. (The queue uses the id as the media id.) */
    private static long songIdOf(@Nullable MediaItem item) {
        if (item == null) {
            return -1;
        }
        try {
            return Long.parseLong(item.mediaId);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void onSourceChosen(String choice) {
        if (shownItem == null) {
            return;
        }
        String mediaId = shownItem.mediaId;

        if (CHOICE_AUTO.equals(choice)) {
            // forget what is stored, search again using the order from Settings
            lyricsRepository.forget(mediaId);
            loadLyricsIfNeeded(true);
            return;
        }
        if (LyricsSource.LOCAL.equals(choice)) {
            importLyricsLauncher.launch(new String[]{"*/*"});
            return;
        }

        // a specific source
        Lyrics previous = lyrics; // kept on screen if the chosen source has nothing
        lyricsRequestedFor = mediaId;
        lyrics = null;
        updateTopTitle();
        showLyricsState(LYRICS_LOADING);

        lyricsRepository.loadFromSource(mediaId, choice, buildLyricsQuery(shownItem),
                (result, networkError) -> {
                    if (isDestroyed() || !mediaId.equals(lyricsRequestedFor)) {
                        return;
                    }
                    if (result != null) {
                        onLyricsLoaded(result, false);
                        return;
                    }

                    Toast.makeText(this,
                            networkError
                                    ? getString(R.string.lyrics_network_error)
                                    : getString(R.string.lyrics_source_not_found,
                                            LyricsSource.label(this, choice)),
                            Toast.LENGTH_SHORT).show();

                    restorePreviousLyrics(previous, networkError);
                });
    }

    /** Follow cue boundaries independently of the slower seek bar refresh. */
    private void syncLyricsPosition(boolean jump) {
        handler.removeCallbacks(lyricsTick);
        if (!lyricsVisible || lyrics == null || !lyrics.synced || boundPlayer == null) {
            return;
        }
        long positionMs = boundPlayer.getCurrentPosition();
        Lyrics.Highlight highlight = lyrics.highlightAt(positionMs);
        lyricsAdapter.setHighlight(highlight);

        if (boundPlayer.isPlaying() && highlight.nextChangeMs >= 0) {
            // Read the player clock again at each boundary so late callbacks never accumulate drift.
            double speed = boundPlayer.getPlaybackParameters().speed;
            long delay = (long) Math.ceil((highlight.nextChangeMs - positionMs) / speed);
            handler.postDelayed(lyricsTick, Math.max(16L, delay));
        }

        // A new word in the same line must not recenter the list.
        int index = highlight.lineIndex;
        if (index == activeLine && !jump) {
            return;
        }
        activeLine = index;
        if (index < 0) {
            if (jump) {
                lyricsLayoutManager.scrollToPositionWithOffset(0, 0);
            }
            return;
        }
        boolean userIsBrowsing =
                SystemClock.uptimeMillis() - lastUserScrollMs < USER_SCROLL_PAUSE_MS;
        if (jump) {
            // first show / seek: place it right away, then fine-tune to the exact center
            lyricsLayoutManager.scrollToPositionWithOffset(index, 0);
            rvLyrics.post(() -> scrollLineToCenter(index));
        } else if (!userIsBrowsing) {
            scrollLineToCenter(index);
        }
    }

    private void scrollLineToCenter(int position) {
        LinearSmoothScroller scroller = new LinearSmoothScroller(this) {
            @Override
            public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd,
                                        int snapPreference) {
                return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2);
            }

            @Override
            protected float calculateSpeedPerPixel(DisplayMetrics displayMetrics) {
                return 100f / displayMetrics.densityDpi;
            }
        };
        scroller.setTargetPosition(position);
        lyricsLayoutManager.startSmoothScroll(scroller);
    }
}
