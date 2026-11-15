package com.ahmadrezagh671.lyrixplayer.fragments;

import com.ahmadrezagh671.lyrixplayer.utilities.LibraryRefreshable;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterSong;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryEvents;
import com.ahmadrezagh671.lyrixplayer.utilities.PermissionUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionController;
import com.ahmadrezagh671.lyrixplayer.utilities.SortSheet;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FragmentAllFiles extends Fragment implements LibraryRefreshable {

    private RecyclerView recyclerView;
    private SwipeRefreshLayout layoutRefresh;
    private TextView tvEmpty;
    private TextView tvSortType;
    private ImageView ivSortDirection;
    private RvAdapterSong adapter;
    private SelectionController selection; // long press a song to select several

    /** Everything on the device, in no particular order. null until it has been read. */
    @Nullable
    private List<Song> library;
    /** What the list shows right now: the library in the chosen order. This is also the queue. */
    private List<Song> songs = new ArrayList<>();

    private SortOption sortOption = SortOption.DEFAULT;
    private boolean sortAscending = true;
    /** Newest request wins: a slower, older load / sort must not overwrite a newer one. */
    private int requestGeneration;
    /** A read of the music library is running. */
    private boolean loading;
    /** The "only show music" choice the current library was read with. */
    private boolean loadedOnlyMusic;
    /** The {@link LibraryEvents} number the current library was read with. */
    private int loadedLibraryVersion;
    /** The permission prompt is shown once per screen; after that the user taps the message. */
    private boolean permissionAsked;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ActivityResultLauncher<String> permissionLauncher;

    public FragmentAllFiles() {
    }

    public static FragmentAllFiles newInstance() {
        return new FragmentAllFiles();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        loadSongs();
                    } else {
                        PermissionUtils.onAudioPermissionDenied(this);
                    }
                }
        );
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.fragment_all_files, container, false);

        recyclerView = view.findViewById(R.id.rvSongs);
        layoutRefresh = view.findViewById(R.id.layoutRefresh);
        tvEmpty = view.findViewById(R.id.tvEmpty);
        tvSortType = view.findViewById(R.id.tvSortType);
        ivSortDirection = view.findViewById(R.id.ivSortDirection);

        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));

        adapter = new RvAdapterSong(songs, song ->
                // The whole list becomes the queue, so next / previous work
                PlaybackConnection.get(requireContext()).playSongs(songs, songs.indexOf(song)));
        recyclerView.setAdapter(adapter);
        selection = new SelectionController(this, adapter,
                SelectionController.resolverFor(adapter), R.string.selection_delete);

        view.findViewById(R.id.ibPlay).setOnClickListener(v -> play(false));
        view.findViewById(R.id.ibShuffle).setOnClickListener(v -> play(true));

        // Sort: the order the user picked last time is restored
        SettingsManager settings = SettingsManager.get(requireContext());
        sortOption = settings.getSortOption();
        sortAscending = settings.isSortAscending();
        updateSortLabel();
        view.findViewById(R.id.layoutSort).setOnClickListener(v -> showSortSheet());

        // Pull down = read the music library again (new / deleted songs)
        layoutRefresh.setOnRefreshListener(this::refresh);
        // The message in the middle doubles as a "give permission" button
        tvEmpty.setOnClickListener(v -> permissionLauncher.launch(PermissionUtils.getAudioPermission()));

        if (library != null) {
            applySort(); // view was recreated (tab swiped away and back): no need to read the disk again
        } else if (PermissionUtils.hasAudioPermission(requireContext())) {
            loadSongs();
        } else {
            updateEmptyState();
            if (!permissionAsked) {
                permissionAsked = true;
                permissionLauncher.launch(PermissionUtils.getAudioPermission());
            }
        }

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadIfLibraryChanged();
    }

    /** Play / shuffle: the selected songs while something is selected, otherwise all songs. */
    private void play(boolean shuffle) {
        if (selection != null && adapter != null && adapter.isSelecting()) {
            selection.playSelection(shuffle);
            return;
        }
        PlaybackConnection.get(requireContext()).playAll(songs, shuffle);
    }

    /** Songs were deleted from inside the app: read the library again right away. */
    @Override
    public void onLibraryChanged() {
        if (isResumed() && getView() != null) {
            reloadIfLibraryChanged();
        }
    }

    /** Reads the library when it is missing (permission given later), or when it changed. */
    private void reloadIfLibraryChanged() {
        // Permission may have been given in the system settings while the app was in the background
        if (library == null && !loading && recyclerView != null
                && PermissionUtils.hasAudioPermission(requireContext())) {
            loadSongs();
        } else if (library != null && !loading
                && (SettingsManager.get(requireContext()).isOnlyMusic() != loadedOnlyMusic
                        || LibraryEvents.version() != loadedLibraryVersion)) {
            loadSongs(); // "Only show music" was changed, or a song was deleted
        }
    }

    @Override
    public void onDestroyView() {
        requestGeneration++; // anything still running has nobody to show its result to
        loading = false;
        recyclerView = null;
        layoutRefresh = null;
        tvEmpty = null;
        adapter = null;
        selection = null;
        tvSortType = null;
        ivSortDirection = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    // Loading + ordering (both off the main thread)
    /** Swipe-to-refresh: read the library again, or ask for the permission if it is missing. */
    private void refresh() {
        if (!PermissionUtils.hasAudioPermission(requireContext())) {
            layoutRefresh.setRefreshing(false);
            updateEmptyState();
            permissionLauncher.launch(PermissionUtils.getAudioPermission());
            return;
        }
        loadSongs();
    }

    private void loadSongs() {
        if (recyclerView == null || getContext() == null) {
            return;
        }
        loading = true;
        loadedOnlyMusic = SettingsManager.get(requireContext()).isOnlyMusic();
        loadedLibraryVersion = LibraryEvents.version();
        layoutRefresh.setRefreshing(true);
        Context app = requireContext().getApplicationContext();
        int generation = ++requestGeneration;
        SortOption option = sortOption;
        boolean ascending = sortAscending;

        executor.execute(() -> {
            List<Song> loaded = FileUtils.getSongs(app);
            List<Song> sorted = new ArrayList<>(loaded);
            SortOption.sort(sorted, option, ascending);
            handler.post(() -> {
                if (recyclerView == null) {
                    return;
                }
                loading = false;
                layoutRefresh.setRefreshing(false);
                library = loaded;
                if (generation == requestGeneration) {
                    show(sorted, false); // keep the scroll position when refreshing
                } else {
                    applySort(); // the user changed the order while we were loading
                }
            });
        });
    }

    /** Re-orders the library by the current choice and shows it. */
    private void applySort() {
        if (library == null || recyclerView == null) {
            return;
        }
        int generation = ++requestGeneration;
        List<Song> snapshot = new ArrayList<>(library);
        SortOption option = sortOption;
        boolean ascending = sortAscending;

        executor.execute(() -> {
            SortOption.sort(snapshot, option, ascending);
            handler.post(() -> {
                if (recyclerView != null && generation == requestGeneration) {
                    show(snapshot, true);
                }
            });
        });
    }

    private void show(List<Song> sorted, boolean scrollToTop) {
        songs = sorted;
        adapter.setSongs(sorted);
        if (scrollToTop) {
            recyclerView.scrollToPosition(0);
        }
        updateEmptyState();
    }

    /** Permission missing, or nothing found. Hidden when there are songs. */
    private void updateEmptyState() {
        if (tvEmpty == null) {
            return;
        }
        if (!PermissionUtils.hasAudioPermission(requireContext())) {
            tvEmpty.setText(R.string.permission_audio_needed_hint);
            tvEmpty.setVisibility(View.VISIBLE);
        } else if (library != null && songs.isEmpty()) {
            tvEmpty.setText(R.string.library_empty);
            tvEmpty.setVisibility(View.VISIBLE);
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private void updateSortLabel() {
        if (tvSortType == null) {
            return;
        }
        tvSortType.setText(sortOption.getLabelRes());
        // arrow up = ascending, arrow down = descending
        ivSortDirection.setRotation(sortAscending ? 180f : 0f);
    }

    private void setSort(SortOption option, boolean ascending) {
        if (option == sortOption && ascending == sortAscending) {
            return;
        }
        sortOption = option;
        sortAscending = ascending;
        SettingsManager.get(requireContext()).setSort(option, ascending);
        updateSortLabel();
        applySort();
    }

    private void showSortSheet() {
        SortSheet.show(requireContext(), getLayoutInflater(), sortOption, sortAscending, this::setSort);
    }
}
