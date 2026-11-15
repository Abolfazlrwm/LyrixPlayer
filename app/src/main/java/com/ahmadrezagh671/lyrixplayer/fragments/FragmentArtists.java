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
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterArtists;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterSong;
import com.ahmadrezagh671.lyrixplayer.models.Artist;
import com.ahmadrezagh671.lyrixplayer.models.ArtistSortOption;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.utilities.ArtistSortSheet;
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
 * Browse the music by artist. The list shows every artist with a picture and a song count; tapping
 * one opens its songs (with play / shuffle). The back arrow or the back button goes back to the
 * list. Songs inside an artist and the artist list each remember their own sort order.
 */
public class FragmentArtists extends Fragment implements LibraryRefreshable {

    private static final String STATE_ARTIST = "artist_key";

    private RecyclerView rvArtists;
    private LinearLayoutManager layoutManager;
    private SwipeRefreshLayout layoutRefresh;
    private LinearLayout layoutArtistHeader;
    private TextView tvArtistTitle;
    private TextView tvArtistSongCount;
    private TextView tvSortType;
    private ImageView ivSortDirection;
    private View ibPlay;
    private View ibShuffle;
    private TextView tvEmpty;

    /** The list shows artists (this adapter) or the songs of one artist (the other one). */
    private RvAdapterArtists artistAdapter;
    private RvAdapterSong songAdapter;
    private SelectionController selection; // long press a song to select several
    private SelectionController artistSelection; // long press an artist to select several

    /** Every artist, in no particular order. null until the library has been read. */
    @Nullable
    private List<Artist> library;
    /** The opened artist, or null while the artist list is showing. */
    @Nullable
    private Artist current;
    /** Artist to open once the library is ready (screen recreated, or the library read again). */
    @Nullable
    private String pendingKey;
    /** The opened artist's songs in the order shown. This is also the queue. */
    private List<Song> shownSongs = new ArrayList<>();
    /** Key of the artist {@link #shownSongs} belongs to. */
    @Nullable
    private String shownSongsKey;
    private boolean loading;
    /** The "only show music" choice the current library was read with. */
    private boolean loadedOnlyMusic;
    /** The {@link LibraryEvents} number the current library was read with. */
    private int loadedLibraryVersion;
    /** The permission prompt is shown once per screen; after that the user taps the message. */
    private boolean permissionAsked;

    private ArtistSortOption artistSort = ArtistSortOption.DEFAULT;
    private boolean artistAscending = true;
    private SortOption songSort = SortOption.DEFAULT;
    private boolean songAscending = true;
    /** Newest request wins: a slower, older one must not overwrite a newer one. */
    private int renderGeneration;
    /** First visible row of the artist list, so coming back from an artist lands where the user was. */
    private int listScrollPosition;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OnBackPressedCallback backCallback;
    private ActivityResultLauncher<String> permissionLauncher;

    public static FragmentArtists newInstance() {
        return new FragmentArtists();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingKey = savedInstanceState.getString(STATE_ARTIST);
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
            outState.putString(STATE_ARTIST, current.getKey());
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_artists, container, false);

        rvArtists = view.findViewById(R.id.rvArtists);
        layoutRefresh = view.findViewById(R.id.layoutRefresh);
        layoutArtistHeader = view.findViewById(R.id.layoutArtistHeader);
        tvArtistTitle = view.findViewById(R.id.tvArtistTitle);
        tvArtistSongCount = view.findViewById(R.id.tvArtistSongCount);
        tvSortType = view.findViewById(R.id.tvSortType);
        ivSortDirection = view.findViewById(R.id.ivSortDirection);
        ibPlay = view.findViewById(R.id.ibPlay);
        ibShuffle = view.findViewById(R.id.ibShuffle);
        tvEmpty = view.findViewById(R.id.tvEmpty);

        layoutManager = new LinearLayoutManager(getContext());
        rvArtists.setLayoutManager(layoutManager);
        artistAdapter = new RvAdapterArtists(this::openArtist);
        // a selected artist stands for all of the artist's songs
        artistSelection = new SelectionController(this, artistAdapter, callback -> {
            Map<Long, Song> songs = new LinkedHashMap<>(); // each song once
            for (Artist artist : artistAdapter.getSelectedArtists()) {
                for (Song song : artist.getSongs()) {
                    songs.put(song.getId(), song);
                }
            }
            callback.onResult(new ArrayList<>(songs.values()));
        }, R.string.selection_delete);
        // The queue is the artist's whole song list, so next / previous stay inside the artist
        songAdapter = new RvAdapterSong(shownSongs, song ->
                PlaybackConnection.get(requireContext())
                        .playSongs(shownSongs, Math.max(0, shownSongs.indexOf(song))));
        selection = new SelectionController(this, songAdapter,
                SelectionController.resolverFor(songAdapter), R.string.selection_delete);

        SettingsManager settings = SettingsManager.get(requireContext());
        artistSort = settings.getArtistSortOption();
        artistAscending = settings.isArtistSortAscending();
        songSort = settings.getArtistSongsSortOption();
        songAscending = settings.isArtistSongsSortAscending();

        view.findViewById(R.id.ibBack).setOnClickListener(v -> closeArtist());
        ibPlay.setOnClickListener(v -> play(false));
        ibShuffle.setOnClickListener(v -> play(true));
        view.findViewById(R.id.layoutSort).setOnClickListener(v -> showSortSheet());

        // Pull down = read the music library again (new / deleted songs)
        layoutRefresh.setOnRefreshListener(this::refresh);
        // The message in the middle doubles as a "give permission" button
        tvEmpty.setOnClickListener(v -> permissionLauncher.launch(PermissionUtils.getAudioPermission()));

        // back = from an artist to the artist list (only while this tab is the one on screen)
        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                closeArtist();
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
        if (library == null && !loading && rvArtists != null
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
        rvArtists = null;
        layoutManager = null;
        layoutRefresh = null;
        layoutArtistHeader = null;
        tvArtistTitle = null;
        tvArtistSongCount = null;
        tvSortType = null;
        ivSortDirection = null;
        ibPlay = null;
        ibShuffle = null;
        tvEmpty = null;
        artistAdapter = null;
        songAdapter = null;
        selection = null;
        artistSelection = null;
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
        if (loading || rvArtists == null) {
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
            pendingKey = current.getKey(); // refreshing: come back to the same artist afterwards
        } else {
            rememberListScroll();
        }

        Context app = requireContext().getApplicationContext();
        String unknownName = getString(R.string.unknown_artist);

        executor.execute(() -> {
            List<Artist> grouped = Artist.group(FileUtils.getSongs(app), unknownName);
            handler.post(() -> {
                loading = false;
                if (layoutRefresh != null) {
                    layoutRefresh.setRefreshing(false);
                }
                library = grouped;
                current = Artist.find(grouped, pendingKey); // null if that artist is gone: show the list
                pendingKey = null;
                if (rvArtists != null) {
                    render();
                }
            });
        });
    }

    // Showing the artist list / the songs of one artist
    private void render() {
        if (library == null || rvArtists == null) {
            return;
        }
        updateModeViews();
        if (current == null) {
            renderArtistList();
        } else {
            renderSongs();
        }
    }

    private void renderArtistList() {
        if (rvArtists.getAdapter() != artistAdapter) {
            rvArtists.setAdapter(artistAdapter);
        }
        int generation = ++renderGeneration;
        List<Artist> snapshot = new ArrayList<>(library);
        ArtistSortOption option = artistSort;
        boolean ascending = artistAscending;

        executor.execute(() -> {
            ArtistSortOption.sort(snapshot, option, ascending);
            handler.post(() -> {
                if (rvArtists == null || generation != renderGeneration) {
                    return;
                }
                artistAdapter.setArtists(snapshot);
                layoutManager.scrollToPositionWithOffset(listScrollPosition, 0);
                tvEmpty.setText(R.string.artists_empty);
                tvEmpty.setVisibility(snapshot.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void renderSongs() {
        if (rvArtists.getAdapter() != songAdapter) {
            rvArtists.setAdapter(songAdapter);
        }
        tvEmpty.setVisibility(View.GONE);
        String key = current.getKey();
        if (!key.equals(shownSongsKey)) {
            // another artist than before: don't show (or play) the previous artist's songs meanwhile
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
                if (rvArtists == null || generation != renderGeneration) {
                    return;
                }
                shownSongs = snapshot;
                songAdapter.setSongs(snapshot);
                layoutManager.scrollToPositionWithOffset(0, 0);
            });
        });
    }

    /** Header with the artist's name + play controls only while an artist is open; the sort label matches. */
    private void updateModeViews() {
        boolean artistOpen = current != null;
        layoutArtistHeader.setVisibility(artistOpen ? View.VISIBLE : View.GONE);
        ibPlay.setVisibility(artistOpen ? View.VISIBLE : View.GONE);
        ibShuffle.setVisibility(artistOpen ? View.VISIBLE : View.GONE);
        if (artistOpen) {
            tvArtistTitle.setText(current.getName());
            int count = current.getSongCount();
            tvArtistSongCount.setText(
                    getResources().getQuantityString(R.plurals.song_count, count, count));
        }
        updateSortLabel();
        updateBackEnabled();
    }

    private void openArtist(@NonNull Artist artist) {
        rememberListScroll();
        current = artist;
        render();
    }

    private void closeArtist() {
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

    /** Play / shuffle button of the opened artist: its songs, in the order shown, become the queue. */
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

    // Sort (the artist list and the songs of an artist are ordered separately)
    private void updateSortLabel() {
        if (tvSortType == null) {
            return;
        }
        boolean artistOpen = current != null;
        tvSortType.setText(artistOpen ? songSort.getLabelRes() : artistSort.getLabelRes());
        // arrow up = ascending, arrow down = descending
        ivSortDirection.setRotation((artistOpen ? songAscending : artistAscending) ? 180f : 0f);
    }

    private void showSortSheet() {
        if (current != null) {
            SortSheet.show(requireContext(), getLayoutInflater(), songSort, songAscending, this::setSongSort);
        } else {
            ArtistSortSheet.show(requireContext(), getLayoutInflater(), artistSort, artistAscending,
                    this::setArtistSort);
        }
    }

    private void setArtistSort(@NonNull ArtistSortOption option, boolean ascending) {
        if (option == artistSort && ascending == artistAscending) {
            return;
        }
        artistSort = option;
        artistAscending = ascending;
        SettingsManager.get(requireContext()).setArtistSort(option, ascending);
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
        SettingsManager.get(requireContext()).setArtistSongsSort(option, ascending);
        updateSortLabel();
        if (current != null) {
            render();
        }
    }
}
