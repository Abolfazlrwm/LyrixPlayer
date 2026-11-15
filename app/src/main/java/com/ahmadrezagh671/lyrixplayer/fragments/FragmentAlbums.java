package com.ahmadrezagh671.lyrixplayer.fragments;

import java.util.Map;
import java.util.LinkedHashMap;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryRefreshable;
import java.util.Set;
import java.util.LinkedHashSet;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterAlbums;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterSong;
import com.ahmadrezagh671.lyrixplayer.models.Album;
import com.ahmadrezagh671.lyrixplayer.models.AlbumSortOption;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.utilities.AlbumSortSheet;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryEvents;
import com.ahmadrezagh671.lyrixplayer.utilities.PermissionUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionController;
import com.ahmadrezagh671.lyrixplayer.utilities.SortSheet;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Browse the music by album. The list shows every album with a picture and a song count; tapping
 * one opens its songs (with play / shuffle). The back arrow or the back button goes back to the
 * list. Songs inside an album and the album list each remember their own sort order.
 */
public class FragmentAlbums extends Fragment implements LibraryRefreshable {

    private static final String STATE_ALBUM = "album_key";

    private RecyclerView rvAlbums;
    private LinearLayoutManager layoutManager;
    private SwipeRefreshLayout layoutRefresh;
    private LinearLayout layoutAlbumHeader;
    private TextView tvAlbumTitle;
    private TextView tvAlbumSubtitle;
    private TextView tvSortType;
    private ImageView ivSortDirection;
    private View ibPlay;
    private View ibShuffle;
    private TextView tvEmpty;

    /** The list shows albums (this adapter) or the songs of one album (the other one). */
    private RvAdapterAlbums albumAdapter;
    private RvAdapterSong songAdapter;
    private SelectionController selection; // long press a song to select several
    private SelectionController albumSelection; // long press an album to select several

    /** Every album, in no particular order. null until the library has been read. */
    @Nullable
    private List<Album> library;
    /** The opened album, or null while the album list is showing. */
    @Nullable
    private Album current;
    /** Album to open once the library is ready (screen recreated, or the library read again). */
    @Nullable
    private String pendingKey;
    /** The opened album's songs in the order shown. This is also the queue. */
    private List<Song> shownSongs = new ArrayList<>();
    /** Key of the album {@link #shownSongs} belongs to. */
    @Nullable
    private String shownSongsKey;
    private boolean loading;
    /** The "only show music" choice the current library was read with. */
    private boolean loadedOnlyMusic;
    /** The {@link LibraryEvents} number the current library was read with. */
    private int loadedLibraryVersion;
    /** The permission prompt is shown once per screen; after that the user taps the message. */
    private boolean permissionAsked;

    private AlbumSortOption albumSort = AlbumSortOption.DEFAULT;
    private boolean albumAscending = true;
    private SortOption songSort = SortOption.TRACK;
    private boolean songAscending = true;
    /** Newest request wins: a slower, older one must not overwrite a newer one. */
    private int renderGeneration;
    /** First visible row of the album list, so coming back from an album lands where the user was. */
    private int listScrollPosition;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OnBackPressedCallback backCallback;
    private ActivityResultLauncher<String> permissionLauncher;

    public static FragmentAlbums newInstance() {
        return new FragmentAlbums();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingKey = savedInstanceState.getString(STATE_ALBUM);
        }

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        loadLibrary();
                    } else {
                        PermissionUtils.onAudioPermissionDenied(this);
                    }
                }
        );
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (current != null) {
            outState.putString(STATE_ALBUM, current.getKey());
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_albums, container, false);

        rvAlbums = view.findViewById(R.id.rvAlbums);
        layoutRefresh = view.findViewById(R.id.layoutRefresh);
        layoutAlbumHeader = view.findViewById(R.id.layoutAlbumHeader);
        tvAlbumTitle = view.findViewById(R.id.tvAlbumTitle);
        tvAlbumSubtitle = view.findViewById(R.id.tvAlbumSubtitle);
        tvSortType = view.findViewById(R.id.tvSortType);
        ivSortDirection = view.findViewById(R.id.ivSortDirection);
        ibPlay = view.findViewById(R.id.ibPlay);
        ibShuffle = view.findViewById(R.id.ibShuffle);
        tvEmpty = view.findViewById(R.id.tvEmpty);

        layoutManager = new LinearLayoutManager(getContext());
        rvAlbums.setLayoutManager(layoutManager);
        albumAdapter = new RvAdapterAlbums(this::openAlbum);
        // a selected album stands for all its songs
        albumSelection = new SelectionController(this, albumAdapter, callback -> {
            Map<Long, Song> songs = new LinkedHashMap<>(); // each song once
            for (Album album : albumAdapter.getSelectedAlbums()) {
                for (Song song : album.getSongs()) {
                    songs.put(song.getId(), song);
                }
            }
            callback.onResult(new ArrayList<>(songs.values()));
        }, R.string.selection_delete);
        // The queue is the album's whole song list, so next / previous stay inside the album
        songAdapter = new RvAdapterSong(shownSongs, song ->
                PlaybackConnection.get(requireContext())
                        .playSongs(shownSongs, Math.max(0, shownSongs.indexOf(song))));
        selection = new SelectionController(this, songAdapter,
                SelectionController.resolverFor(songAdapter), R.string.selection_delete);

        SettingsManager settings = SettingsManager.get(requireContext());
        albumSort = settings.getAlbumSortOption();
        albumAscending = settings.isAlbumSortAscending();
        songSort = settings.getAlbumSongsSortOption();
        songAscending = settings.isAlbumSongsSortAscending();

        view.findViewById(R.id.ibBack).setOnClickListener(v -> closeAlbum());
        ibPlay.setOnClickListener(v -> play(false));
        ibShuffle.setOnClickListener(v -> play(true));
        view.findViewById(R.id.layoutSort).setOnClickListener(v -> showSortSheet());

        // Pull down = read the music library again (new / deleted songs)
        layoutRefresh.setOnRefreshListener(this::refresh);
        // The message in the middle doubles as a "give permission" button
        tvEmpty.setOnClickListener(v -> permissionLauncher.launch(PermissionUtils.getAudioPermission()));

        // back = from an album to the album list (only while this tab is the one on screen)
        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                closeAlbum();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);

        if (library != null) {
            render(); // view was recreated (tab swiped away and back): no need to read the disk again
        } else if (PermissionUtils.hasAudioPermission(requireContext())) {
            loadLibrary();
        } else {
            showPermissionMissing();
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
        updateBackEnabled();
        reloadIfLibraryChanged();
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
        if (library == null && !loading && rvAlbums != null
                && PermissionUtils.hasAudioPermission(requireContext())) {
            loadLibrary();
        } else if (library != null && !loading
                && (SettingsManager.get(requireContext()).isOnlyMusic() != loadedOnlyMusic
                        || LibraryEvents.version() != loadedLibraryVersion)) {
            loadLibrary(); // "Only show music" was changed, or a song was deleted
        }
    }

    @Override
    public void onPause() {
        if (backCallback != null) {
            backCallback.setEnabled(false);
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        renderGeneration++; // anything still running has nobody to show its result to
        loading = false;
        rvAlbums = null;
        layoutManager = null;
        layoutRefresh = null;
        layoutAlbumHeader = null;
        tvAlbumTitle = null;
        tvAlbumSubtitle = null;
        tvSortType = null;
        ivSortDirection = null;
        ibPlay = null;
        ibShuffle = null;
        tvEmpty = null;
        albumAdapter = null;
        songAdapter = null;
        selection = null;
        albumSelection = null;
        backCallback = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    /** Swipe-to-refresh: read the library again, or ask for the permission if it is missing. */
    private void refresh() {
        if (!PermissionUtils.hasAudioPermission(requireContext())) {
            layoutRefresh.setRefreshing(false);
            showPermissionMissing();
            permissionLauncher.launch(PermissionUtils.getAudioPermission());
            return;
        }
        loadLibrary();
    }

    private void showPermissionMissing() {
        tvEmpty.setText(R.string.permission_audio_needed_hint);
        tvEmpty.setVisibility(View.VISIBLE);
    }

    private void loadLibrary() {
        if (loading || rvAlbums == null) {
            if (layoutRefresh != null) {
                layoutRefresh.setRefreshing(loading);
            }
            return;
        }
        loading = true;
        loadedOnlyMusic = SettingsManager.get(requireContext()).isOnlyMusic();
        loadedLibraryVersion = LibraryEvents.version();
        layoutRefresh.setRefreshing(true);
        if (current != null) {
            pendingKey = current.getKey(); // refreshing: come back to the same album afterwards
        } else {
            rememberListScroll();
        }

        Context app = requireContext().getApplicationContext();
        String unknownAlbum = getString(R.string.unknown_album);
        String unknownArtist = getString(R.string.unknown_artist);

        executor.execute(() -> {
            List<Album> grouped = Album.group(FileUtils.getSongs(app), unknownAlbum, unknownArtist);
            handler.post(() -> {
                loading = false;
                if (layoutRefresh != null) {
                    layoutRefresh.setRefreshing(false);
                }
                library = grouped;
                current = Album.find(grouped, pendingKey); // null if that album is gone: show the list
                pendingKey = null;
                if (rvAlbums != null) {
                    render();
                }
            });
        });
    }

    // Showing the album list / the songs of one album
    private void render() {
        if (library == null || rvAlbums == null) {
            return;
        }
        updateModeViews();
        if (current == null) {
            renderAlbumList();
        } else {
            renderSongs();
        }
    }

    private void renderAlbumList() {
        if (rvAlbums.getAdapter() != albumAdapter) {
            rvAlbums.setAdapter(albumAdapter);
        }
        int generation = ++renderGeneration;
        List<Album> snapshot = new ArrayList<>(library);
        AlbumSortOption option = albumSort;
        boolean ascending = albumAscending;

        executor.execute(() -> {
            AlbumSortOption.sort(snapshot, option, ascending);
            handler.post(() -> {
                if (rvAlbums == null || generation != renderGeneration) {
                    return;
                }
                albumAdapter.setAlbums(snapshot);
                layoutManager.scrollToPositionWithOffset(listScrollPosition, 0);
                tvEmpty.setText(R.string.albums_empty);
                tvEmpty.setVisibility(snapshot.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void renderSongs() {
        if (rvAlbums.getAdapter() != songAdapter) {
            rvAlbums.setAdapter(songAdapter);
        }
        tvEmpty.setVisibility(View.GONE);
        String key = current.getKey();
        if (!key.equals(shownSongsKey)) {
            // another album than before: don't show (or play) the previous album's songs meanwhile
            shownSongs = new ArrayList<>();
            shownSongsKey = key;
            songAdapter.setSongs(shownSongs);
        }
        int generation = ++renderGeneration;
        List<Song> snapshot = new ArrayList<>(current.getSongs());
        SortOption option = songSort;
        boolean ascending = songAscending;

        executor.execute(() -> {
            SortOption.sort(snapshot, option, ascending);
            handler.post(() -> {
                if (rvAlbums == null || generation != renderGeneration) {
                    return;
                }
                shownSongs = snapshot;
                songAdapter.setSongs(snapshot);
                layoutManager.scrollToPositionWithOffset(0, 0);
            });
        });
    }

    /** Header with the album's name + play controls only while an album is open; the sort label matches. */
    private void updateModeViews() {
        boolean albumOpen = current != null;
        layoutAlbumHeader.setVisibility(albumOpen ? View.VISIBLE : View.GONE);
        ibPlay.setVisibility(albumOpen ? View.VISIBLE : View.GONE);
        ibShuffle.setVisibility(albumOpen ? View.VISIBLE : View.GONE);
        if (albumOpen) {
            tvAlbumTitle.setText(current.getName());
            tvAlbumSubtitle.setText(current.getDetails(requireContext()));
        }
        updateSortLabel();
        updateBackEnabled();
    }

    private void openAlbum(@NonNull Album album) {
        rememberListScroll();
        current = album;
        render();
    }

    private void closeAlbum() {
        if (current == null) {
            return;
        }
        if (songAdapter != null) {
            songAdapter.clearSelection(); // the bar must not stay when the song list goes away
        }
        current = null;
        render();
    }

    private void rememberListScroll() {
        if (current == null && layoutManager != null) {
            int position = layoutManager.findFirstVisibleItemPosition();
            if (position >= 0) {
                listScrollPosition = position;
            }
        }
    }

    private void updateBackEnabled() {
        if (backCallback != null) {
            backCallback.setEnabled(isResumed() && current != null);
        }
    }

    /** Play / shuffle button of the opened album: its songs, in the order shown, become the queue. */
    private void play(boolean shuffle) {
        if (selection != null && songAdapter != null && songAdapter.isSelecting()) {
            selection.playSelection(shuffle); // only what is selected
            return;
        }
        if (shownSongs.isEmpty()) {
            return;
        }
        PlaybackConnection.get(requireContext()).playAll(shownSongs, shuffle);
    }

    // Sort (the album list and the songs of an album are ordered separately)
    private void updateSortLabel() {
        if (tvSortType == null) {
            return;
        }
        boolean albumOpen = current != null;
        tvSortType.setText(albumOpen ? songSort.getLabelRes() : albumSort.getLabelRes());
        // arrow up = ascending, arrow down = descending
        ivSortDirection.setRotation((albumOpen ? songAscending : albumAscending) ? 180f : 0f);
    }

    private void showSortSheet() {
        if (current != null) {
            SortSheet.show(requireContext(), getLayoutInflater(), songSort, songAscending, this::setSongSort);
        } else {
            AlbumSortSheet.show(requireContext(), getLayoutInflater(), albumSort, albumAscending,
                    this::setAlbumSort);
        }
    }

    private void setAlbumSort(@NonNull AlbumSortOption option, boolean ascending) {
        if (option == albumSort && ascending == albumAscending) {
            return;
        }
        albumSort = option;
        albumAscending = ascending;
        SettingsManager.get(requireContext()).setAlbumSort(option, ascending);
        listScrollPosition = 0; // new order: start from the top
        updateSortLabel();
        if (current == null) {
            render();
        }
    }

    private void setSongSort(@NonNull SortOption option, boolean ascending) {
        if (option == songSort && ascending == songAscending) {
            return;
        }
        songSort = option;
        songAscending = ascending;
        SettingsManager.get(requireContext()).setAlbumSongsSort(option, ascending);
        updateSortLabel();
        if (current != null) {
            render();
        }
    }
}
