package com.ahmadrezagh671.lyrixplayer;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.format.Formatter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.adapters.SourceOrderAdapter;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsRepository;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.fragments.SleepTimerBottomSheet;
import com.ahmadrezagh671.lyrixplayer.playback.SleepTimerStore;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutSettingsRoot), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.ibBack).setOnClickListener(v -> finish());

        findViewById(R.id.layoutSleepTimer).setOnClickListener(v ->
                SleepTimerBottomSheet.show(getSupportFragmentManager()));

        initSourceOrder();

        SettingsManager settings = SettingsManager.get(this);
        bindSwitchRow(R.id.layoutOnlyMusic, R.id.swOnlyMusic,
                settings.isOnlyMusic(), settings::setOnlyMusic);
        bindSwitchRow(R.id.layoutWeakNetwork, R.id.swWeakNetwork,
                settings.isWeakNetworkMode(), settings::setWeakNetworkMode);
        bindSwitchRow(R.id.layoutFolderSubfolders, R.id.swFolderSubfolders,
                settings.isFolderPlaySubfolders(), settings::setFolderPlaySubfolders);

        findViewById(R.id.layoutClearLyricsCache).setOnClickListener(v -> confirmClearLyricsCache());

        TextView tvVersion = findViewById(R.id.tvVersion);
        tvVersion.setText(getAppVersion());
    }

    /** A row with a switch: tapping anywhere on the row toggles it. */
    private void bindSwitchRow(int rowId, int switchId, boolean checked,
                               java.util.function.Consumer<Boolean> onChanged) {
        MaterialSwitch toggle = findViewById(switchId);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((button, isChecked) -> onChanged.accept(isChecked));
        findViewById(rowId).setOnClickListener(v -> toggle.toggle());
    }

    // Sleep timer row: shows the time left, updated while this screen is visible
    private final android.os.Handler timerHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            SleepTimerStore timer = new SleepTimerStore(SettingsActivity.this);
            String value;
            if (!timer.isActive()) {
                value = getString(R.string.sleep_timer_off);
            } else if (timer.getMode() == SleepTimerStore.MODE_END_OF_TRACK) {
                value = getString(R.string.sleep_timer_end_of_song);
            } else {
                value = SleepTimerStore.formatDuration(timer.remainingMs());
            }
            ((TextView) findViewById(R.id.tvSleepTimerStatus)).setText(value);
            timerHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        timerTick.run();
        refreshLyricsCacheSize();
    }

    // Lyrics cache: downloaded lyrics can be deleted (lyrics the user imported are kept)
    private void refreshLyricsCacheSize() {
        LyricsRepository.get(this).getCacheSize(bytes -> {
            if (isDestroyed()) {
                return;
            }
            TextView tv = findViewById(R.id.tvLyricsCacheSize);
            tv.setText(bytes > 0
                    ? getString(R.string.settings_clear_cache_size, Formatter.formatShortFileSize(this, bytes))
                    : getString(R.string.settings_clear_cache_empty));
        });
    }

    private void confirmClearLyricsCache() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_clear_cache_confirm_title)
                .setMessage(R.string.settings_clear_cache_confirm_message)
                .setPositiveButton(R.string.settings_clear_cache_action, (dialog, which) ->
                        LyricsRepository.get(this).clearDownloaded(freed -> {
                            if (isDestroyed()) {
                                return;
                            }
                            Toast.makeText(this, getString(R.string.settings_clear_cache_done,
                                    Formatter.formatShortFileSize(this, freed)), Toast.LENGTH_SHORT).show();
                            refreshLyricsCacheSize();
                        }))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onStop() {
        timerHandler.removeCallbacks(timerTick);
        super.onStop();
    }

    // Lyrics source order (drag to reorder)
    private void initSourceOrder() {
        SettingsManager settings = SettingsManager.get(this);
        RecyclerView recyclerView = findViewById(R.id.rvSources);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        final ItemTouchHelper[] touchHelper = new ItemTouchHelper[1];

        SourceOrderAdapter adapter = new SourceOrderAdapter(
                settings.getLyricsSourceOrder(),
                holder -> touchHelper[0].startDrag(holder),
                settings::setLyricsSourceOrder
        );

        touchHelper[0] = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {

            @Override
            public boolean isLongPressDragEnabled() {
                return false; // dragging starts from the handle only
            }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                adapter.move(viewHolder.getBindingAdapterPosition(), target.getBindingAdapterPosition());
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                // swiping is disabled
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(rv, viewHolder);
                adapter.commit(); // finger lifted
            }
        });

        touchHelper[0].attachToRecyclerView(recyclerView);
        recyclerView.setAdapter(adapter);
    }

    private String getAppVersion() {
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return version != null ? version : "";
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }
}
