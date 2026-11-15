package com.ahmadrezagh671.lyrixplayer;

import com.ahmadrezagh671.lyrixplayer.utilities.SongDeleteFlow;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryRefreshable;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeletion;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeleteHost;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeleter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.List;
import androidx.fragment.app.Fragment;
import androidx.annotation.NonNull;
import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.viewpager2.widget.ViewPager2;

import com.ahmadrezagh671.lyrixplayer.adapters.MainPagerAdapter;
import com.ahmadrezagh671.lyrixplayer.fragments.SleepTimerBottomSheet;
import com.ahmadrezagh671.lyrixplayer.playback.SleepTimerStore;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.utilities.PlayerUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.SongSelectionBar;
import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;

import java.util.Objects;

public class MainActivity extends AppCompatActivity implements SongSelectionBar.Host, SongDeleteHost {

    private static final long PROGRESS_INTERVAL_MS = 500;
    private static final String PREFS = "lyrix_prefs";
    private static final String KEY_NOTIFICATION_ASKED = "notification_permission_asked";

    private MaterialCardView layoutPlayer;
    private ImageView ivMiniArt;
    private TextView tvMiniTitle;
    private TextView tvMiniArtist;
    private ImageButton ibMiniLyrics;
    private ImageButton ibMiniPlayPause;
    private ImageButton ibMiniNext;
    private LinearProgressIndicator miniProgress;

    private SongSelectionBar selectionBar;
    private SongDeleteFlow deleteFlow;

    private PlaybackConnection connection;
    private Player boundPlayer;
    private boolean started;
    private Uri shownArtUri;

    private ActivityResultLauncher<String> notificationPermissionLauncher;

    private final Handler handler = new Handler(Looper.getMainLooper());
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
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying()) {
                askNotificationPermissionOnce();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutMain), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> { /* nothing to do: playback works either way */ }
        );

        selectionBar = new SongSelectionBar(findViewById(R.id.layoutSelectionBar));

        deleteFlow = new SongDeleteFlow(this,
                () -> boundPlayer != null ? boundPlayer : connection.getPlayer(),
                this::refreshLists);
        deleteFlow.restoreState(savedInstanceState);

        connection = PlaybackConnection.get(this);
        initMiniPlayer();

        initTabs();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        deleteFlow.saveState(outState); // a delete may be waiting for the system dialog
    }

    @Override
    public void deleteSongs(@NonNull List<Long> songIds, @NonNull Runnable confirmed) {
        deleteFlow.deleteSongs(songIds, confirmed);
    }

    /** Lists that are on screen read the library again now; the others when they come back. */
    private void refreshLists() {
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof LibraryRefreshable) {
                ((LibraryRefreshable) fragment).onLibraryChanged();
            }
        }
    }

    /** The bar the song lists show while songs are selected. */
    @Override
    public SongSelectionBar getSelectionBar() {
        return selectionBar;
    }

    // Tabs + pages. Pages are defined in MainPagerAdapter.
    private void initTabs() {
        TabLayout tabLayout = findViewById(R.id.tabMain);
        ViewPager2 viewPager = findViewById(R.id.vpMain);

        MainPagerAdapter pagerAdapter = new MainPagerAdapter(this);
        viewPager.setAdapter(pagerAdapter);

        new TabLayoutMediator(tabLayout, viewPager,
                (tab, position) -> tab.setText(pagerAdapter.getTitleRes(position))
        ).attach();

        // open on the tab the user was on last time, and remember changes
        SettingsManager settings = SettingsManager.get(this);
        int lastTab = settings.getLastTab();
        if (lastTab > 0 && lastTab < pagerAdapter.getItemCount()) {
            viewPager.setCurrentItem(lastTab, false);
        }
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                settings.setLastTab(position);
            }
        });
    }

    private void initMiniPlayer() {
        layoutPlayer = findViewById(R.id.layoutPlayer);
        ivMiniArt = findViewById(R.id.ivMiniArt);
        tvMiniTitle = findViewById(R.id.tvMiniTitle);
        tvMiniArtist = findViewById(R.id.tvMiniArtist);
        ibMiniLyrics = findViewById(R.id.ibMiniLyrics);
        ibMiniPlayPause = findViewById(R.id.ibMiniPlayPause);
        ibMiniNext = findViewById(R.id.ibMiniNext);
        miniProgress = findViewById(R.id.pbMini);

        layoutPlayer.setOnClickListener(v -> openFullPlayer(false));
        ibMiniLyrics.setOnClickListener(v -> openFullPlayer(true));

        ibMiniPlayPause.setOnClickListener(v -> {
            if (boundPlayer != null) {
                PlayerUtils.togglePlayPause(boundPlayer);
            }
        });
        findViewById(R.id.ibMoreOptions).setOnClickListener(this::showMoreMenu);
        findViewById(R.id.ibSearch).setOnClickListener(v ->
                startActivity(new Intent(this, SearchActivity.class)));

        ibMiniNext.setOnClickListener(v -> {
            if (boundPlayer != null) {
                boundPlayer.seekToNext();
            }
        });
    }

    // 3-dot menu. Add new entries in res/menu/main_menu.xml and handle them below.
    private void showMoreMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenuInflater().inflate(R.menu.main_menu, menu.getMenu());
        // show the remaining time right in the menu while a timer is running
        String timerStatus = new SleepTimerStore(this).statusText(this);
        if (timerStatus != null) {
            menu.getMenu().findItem(R.id.menuSleepTimer)
                    .setTitle(getString(R.string.menu_sleep_timer) + " \u00b7 " + timerStatus);
        }
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menuSleepTimer) {
                SleepTimerBottomSheet.show(getSupportFragmentManager());
                return true;
            } else if (id == R.id.menuSettings) {
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void openFullPlayer(boolean showLyrics) {
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_SHOW_LYRICS, showLyrics);
        startActivity(intent);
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
        if (boundPlayer != null) {
            boundPlayer.removeListener(playerListener);
            boundPlayer = null;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        // Leaving the app for good: drop our connection. The service keeps playing on its own.
        if (isFinishing()) {
            connection.release();
        }
        super.onDestroy();
    }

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
    }

    private void bindItem(Player player) {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null) {
            layoutPlayer.setVisibility(View.GONE);
            return;
        }
        layoutPlayer.setVisibility(View.VISIBLE);

        MediaMetadata metadata = item.mediaMetadata;
        tvMiniTitle.setText(PlayerUtils.displayTitle(this, metadata));
        tvMiniArtist.setText(PlayerUtils.displayArtist(this, metadata));

        if (!Objects.equals(shownArtUri, metadata.artworkUri)) {
            shownArtUri = metadata.artworkUri;
            Glide.with(this)
                    .load(metadata.artworkUri)
                    .placeholder(R.drawable.ic_album_placeholder)
                    .error(R.drawable.ic_album_placeholder)
                    .centerCrop()
                    .into(ivMiniArt);
        }
        updateProgress();
    }

    private void bindPlayState(Player player) {
        boolean showPause = PlayerUtils.isShowingPause(player);
        ibMiniPlayPause.setImageResource(showPause ? R.drawable.ic_pause : R.drawable.ic_play);
        ibMiniPlayPause.setContentDescription(getString(showPause ? R.string.cd_pause : R.string.cd_play));

        handler.removeCallbacks(progressTick);
        updateProgress();
        if (player.isPlaying()) {
            handler.postDelayed(progressTick, PROGRESS_INTERVAL_MS);
        }
    }

    private void updateProgress() {
        if (boundPlayer == null) {
            return;
        }
        long duration = boundPlayer.getDuration();
        long position = boundPlayer.getCurrentPosition();
        if (duration <= 0) {
            miniProgress.setProgress(0);
            return;
        }
        miniProgress.setProgress((int) (position * miniProgress.getMax() / duration));
    }

    // Android 13+: notification permission, needed to SEE the media notification.
    // Asked once, the first time music starts (by then the audio permission is already settled).

    private void askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)) {
            return;
        }
        prefs.edit().putBoolean(KEY_NOTIFICATION_ASKED, true).apply();
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
    }
}
