package com.ahmadrezagh671.lyrixplayer.fragments;

import com.ahmadrezagh671.lyrixplayer.utilities.LibraryRefreshable;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionController;
import java.util.Set;
import java.util.LinkedHashSet;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.PopupMenu;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterPlaylists;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterSong;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistInfo;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistRepository;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.PlaylistDialogs;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The user's own playlists. The list shows every playlist with its song count and a "New playlist"
 * button; tapping one opens its songs (play / shuffle; long press to select songs, then remove them from the playlist). The back arrow
 * or the back button goes back to the list.
 * <p>
 * Playlists live in the app's database (see {@link PlaylistRepository}); this screen reads them
 * again every time it comes back on screen, so songs added from the player show up at once.
 */
public class FragmentPlaylists extends Fragment implements LibraryRefreshable {

    private static final String STATE_PLAYLIST = "playlist_id";
    private static final long NO_ID = -1;

    private RecyclerView rvPlaylists;
    private LinearLayoutManager layoutManager;
    private SwipeRefreshLayout layoutRefresh;
    private LinearLayout layoutPlaylistHeader;
    private TextView tvPlaylistTitle;
    private TextView tvPlaylistSubtitle;
    private TextView tvPlaylistsInfo;
    private View btnNewPlaylist;
    private View ibPlay;
    private View ibShuffle;
    private TextView tvEmpty;

    /** The list shows playlists (this adapter) or the songs of one playlist (the other one). */
    private RvAdapterPlaylists playlistAdapter;
    private SelectionController selection; // long press a playlist to select several
    private SelectionController songSelection; // long press a song of the opened playlist to select several
    private RvAdapterSong songAdapter;

    private List<PlaylistInfo> playlists = new ArrayList<>();
    private boolean playlistsLoaded;
    /** The opened playlist, or null while the playlist list is showing. */
    @Nullable
    private PlaylistInfo current;
    /** Playlist to open once the playlists are read (screen recreated). */
    private long pendingId = NO_ID;
    /** The opened playlist's songs in the order of the playlist. This is also the queue. */
    private List<Song> shownSongs = new ArrayList<>();
    /** Id of the playlist {@link #shownSongs} belongs to. */
    private long shownSongsPlaylistId = NO_ID;
    /** Newest request wins: a slower, older one must not overwrite a newer one. */
    private int requestGeneration;
    /** First visible row of the playlist list, so coming back from a playlist lands where the user was. */
    private int listScrollPosition;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PlaylistRepository repository;
    private OnBackPressedCallback backCallback;

    public static FragmentPlaylists newInstance() {
        return new FragmentPlaylists();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingId = savedInstanceState.getLong(STATE_PLAYLIST, NO_ID);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (current != null) {
            outState.putLong(STATE_PLAYLIST, current.id);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_playlists, container, false);
        repository = PlaylistRepository.get(requireContext());

        rvPlaylists = view.findViewById(R.id.rvPlaylists);
        layoutRefresh = view.findViewById(R.id.layoutRefresh);
        layoutPlaylistHeader = view.findViewById(R.id.layoutPlaylistHeader);
        tvPlaylistTitle = view.findViewById(R.id.tvPlaylistTitle);
        tvPlaylistSubtitle = view.findViewById(R.id.tvPlaylistSubtitle);
        tvPlaylistsInfo = view.findViewById(R.id.tvPlaylistsInfo);
        btnNewPlaylist = view.findViewById(R.id.btnNewPlaylist);
        ibPlay = view.findViewById(R.id.ibPlay);
        ibShuffle = view.findViewById(R.id.ibShuffle);
        tvEmpty = view.findViewById(R.id.tvEmpty);

        layoutManager = new LinearLayoutManager(getContext());
        rvPlaylists.setLayoutManager(layoutManager);

        playlistAdapter = new RvAdapterPlaylists(new RvAdapterPlaylists.Listener() {
            @Override
            public void onPlaylistClick(@NonNull PlaylistInfo playlist) {
                openPlaylist(playlist);
            }

            @Override
            public void onPlaylistMore(@NonNull View anchor, @NonNull PlaylistInfo playlist) {
                showPlaylistMenu(anchor, playlist);
            }
        });
        // The queue is the playlist's whole song list, so next / previous stay inside the playlist
        songAdapter = new RvAdapterSong(shownSongs, new RvAdapterSong.RvAdapterSongCallback() {
            @Override
            public void onItemClick(Song song) {
                PlaybackConnection.get(requireContext())
                        .playSongs(shownSongs, Math.max(0, shownSongs.indexOf(song)));
            }

            @Override
            public boolean onItemLongClick(Song song) {
                return false; // a long press starts a selection (see below); "Remove from playlist" is in its menu
            }
        });
        songSelection = new SelectionController(this, songAdapter,
                SelectionController.resolverFor(songAdapter), R.string.selection_delete)
                .withRemoveFromPlaylist(this::confirmRemoveSongs);

        // a selected playlist stands for all its songs; "delete" will delete the playlists themselves
        selection = new SelectionController(this, playlistAdapter,
                callback -> collectPlaylistSongs(playlistAdapter.getSelectedPlaylists(), callback),
                R.string.selection_delete_playlists)
                .withDeleteHandler(this::confirmDeletePlaylists);

        view.findViewById(R.id.ibBack).setOnClickListener(v -> closePlaylist());
        btnNewPlaylist.setOnClickListener(v ->
                PlaylistDialogs.showCreate(requireContext(), id -> reloadPlaylists()));
        ibPlay.setOnClickListener(v -> play(false));
        ibShuffle.setOnClickListener(v -> play(true));
        // Pull down = read everything again
        layoutRefresh.setOnRefreshListener(this::reloadPlaylists);

        // back = from a playlist to the playlist list (only while this tab is the one on screen)
        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                closePlaylist();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);

        if (playlistsLoaded) {
            render(); // view was recreated (tab swiped away and back): show the last state at once
        }
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateBackEnabled();
        // Songs may have been added from the player, so always read the playlists again
        reloadPlaylists();
    }

    @Override
    public void onPause() {
        if (backCallback != null) {
            backCallback.setEnabled(false);
        }
        super.onPause();
    }

    /**
     * The songs of the given playlists, each song once, in the playlists' order. The database
     * answers one playlist at a time; then the songs are looked up on the phone.
     */
    private void collectPlaylistSongs(List<PlaylistInfo> selected, PlaylistRepository.Callback<List<Song>> done) {
        if (selected.isEmpty()) {
            done.onResult(new ArrayList<>());
            return;
        }
        PlaylistRepository repository = PlaylistRepository.get(requireContext());
        Context app = requireContext().getApplicationContext();
        Set<Long> all = new LinkedHashSet<>();
        int[] waiting = {selected.size()};
        for (PlaylistInfo playlist : selected) {
            repository.getSongIds(playlist.id, ids -> {
                all.addAll(ids);
                if (--waiting[0] == 0) {
                    executor.execute(() -> {
                        List<Song> songs = resolveSongs(app, new ArrayList<>(all));
                        handler.post(() -> done.onResult(songs));
                    });
                }
            });
        }
    }

    /** Songs were deleted from inside the app: read the playlists again right away. */
    @Override
    public void onLibraryChanged() {
        if (getView() != null) {
            reloadPlaylists();
        }
    }

    @Override
    public void onDestroyView() {
        requestGeneration++; // anything still running has nobody to show its result to
        rvPlaylists = null;
        layoutManager = null;
        layoutRefresh = null;
        layoutPlaylistHeader = null;
        tvPlaylistTitle = null;
        tvPlaylistSubtitle = null;
        tvPlaylistsInfo = null;
        btnNewPlaylist = null;
        ibPlay = null;
        ibShuffle = null;
        tvEmpty = null;
        playlistAdapter = null;
        selection = null;
        songSelection = null;
        songAdapter = null;
        backCallback = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void reloadPlaylists() {
        if (repository == null) {
            return;
        }
        repository.getPlaylists(result -> {
            if (rvPlaylists == null) {
                return;
            }
            layoutRefresh.setRefreshing(false);
            playlists = result;
            playlistsLoaded = true;

            // keep the opened playlist (its name / count may have changed); it's gone if it was deleted
            long wantedId = pendingId != NO_ID ? pendingId : current != null ? current.id : NO_ID;
            pendingId = NO_ID;
            current = findById(wantedId);

            render();
        });
    }

    @Nullable
    private PlaylistInfo findById(long id) {
        for (PlaylistInfo playlist : playlists) {
            if (playlist.id == id) {
                return playlist;
            }
        }
        return null;
    }

    // Showing the playlist list / the songs of one playlist
    private void render() {
        if (rvPlaylists == null) {
            return;
        }
        updateModeViews();
        if (current == null) {
            renderPlaylistList();
        } else {
            renderSongs();
        }
    }

    private void renderPlaylistList() {
        requestGeneration++; // a song list still being read must not appear in the playlist list
        if (rvPlaylists.getAdapter() != playlistAdapter) {
            rvPlaylists.setAdapter(playlistAdapter);
        }
        playlistAdapter.setPlaylists(playlists);
        layoutManager.scrollToPositionWithOffset(listScrollPosition, 0);

        int count = playlists.size();
        tvPlaylistsInfo.setText(getResources().getQuantityString(R.plurals.playlist_count, count, count));
        tvEmpty.setText(R.string.playlists_empty);
        tvEmpty.setVisibility(playlists.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderSongs() {
        if (rvPlaylists.getAdapter() != songAdapter) {
            rvPlaylists.setAdapter(songAdapter);
        }
        tvEmpty.setVisibility(View.GONE);
        long playlistId = current.id;
        if (playlistId != shownSongsPlaylistId) {
            // another playlist than before: don't show (or play) the previous playlist's songs meanwhile
            shownSongs = new ArrayList<>();
            shownSongsPlaylistId = playlistId;
            songAdapter.setSongs(shownSongs);
        }
        int generation = ++requestGeneration;
        Context app = requireContext().getApplicationContext();

        repository.getSongIds(playlistId, ids -> {
            if (rvPlaylists == null || generation != requestGeneration) {
                return;
            }
            executor.execute(() -> {
                List<Song> resolved = resolveSongs(app, ids);
                handler.post(() -> {
                    if (rvPlaylists == null || generation != requestGeneration) {
                        return;
                    }
                    shownSongs = resolved;
                    songAdapter.setSongs(resolved);
                    tvPlaylistSubtitle.setText(getResources()
                            .getQuantityString(R.plurals.song_count, resolved.size(), resolved.size()));
                    tvEmpty.setText(R.string.playlist_empty);
                    tvEmpty.setVisibility(resolved.isEmpty() ? View.VISIBLE : View.GONE);
                });
            });
        });
    }

    /** Playlist ids -> songs, in the playlist's order. Songs that are no longer on the phone are skipped. */
    @NonNull
    private static List<Song> resolveSongs(Context context, List<Long> ids) {
        Map<Long, Song> byId = new HashMap<>();
        try {
            for (Song song : FileUtils.getSongsByIds(context, ids)) {
                byId.put(song.getId(), song);
            }
        } catch (RuntimeException e) {
            // no permission / MediaStore trouble: show an empty playlist instead of crashing
        }
        List<Song> songs = new ArrayList<>();
        for (long id : ids) {
            Song song = byId.get(id);
            if (song != null) {
                songs.add(song);
            }
        }
        return songs;
    }

    /** Back / name / count + play controls share one row while a playlist is open; "New playlist" only in the list. */
    private void updateModeViews() {
        boolean playlistOpen = current != null;
        layoutPlaylistHeader.setVisibility(playlistOpen ? View.VISIBLE : View.GONE);
        ibPlay.setVisibility(playlistOpen ? View.VISIBLE : View.GONE);
        ibShuffle.setVisibility(playlistOpen ? View.VISIBLE : View.GONE);
        btnNewPlaylist.setVisibility(playlistOpen ? View.GONE : View.VISIBLE);
        tvPlaylistsInfo.setVisibility(playlistOpen ? View.GONE : View.VISIBLE);
        if (playlistOpen) {
            tvPlaylistTitle.setText(current.name);
            // the real count (songs missing from the phone don't count) is set once the songs are read
            tvPlaylistSubtitle.setText(getResources()
                    .getQuantityString(R.plurals.song_count, current.songCount, current.songCount));
        }
        updateBackEnabled();
    }

    private void openPlaylist(@NonNull PlaylistInfo playlist) {
        rememberListScroll();
        current = playlist;
        render();
    }

    private void closePlaylist() {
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

    /** Play / shuffle button of the opened playlist: its songs, in order, become the queue. */
    private void play(boolean shuffle) {
        if (songSelection != null && songAdapter != null && songAdapter.isSelecting()) {
            songSelection.playSelection(shuffle); // only what is selected
            return;
        }
        if (shownSongs.isEmpty()) {
            return;
        }
        PlaybackConnection.get(requireContext()).playAll(shownSongs, shuffle);
    }

    /** Rename / delete, from a row's three dots or from the header's three dots. */
    private void showPlaylistMenu(@NonNull View anchor, @NonNull PlaylistInfo playlist) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.inflate(R.menu.playlist_menu);
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menuRenamePlaylist) {
                PlaylistDialogs.showRename(requireContext(), playlist, this::reloadPlaylists);
                return true;
            } else if (id == R.id.menuDeletePlaylist) {
                PlaylistDialogs.confirmDelete(requireContext(), playlist, () -> {
                    if (current != null && current.id == playlist.id) {
                        current = null; // we were inside the playlist that was just deleted
                    }
                    reloadPlaylists();
                });
                return true;
            }
            return false;
        });
        menu.show();
    }

    /** "Delete playlists" for the selected playlists. Their songs stay on the phone. */
    private void confirmDeletePlaylists(@NonNull Runnable confirmed) {
        List<PlaylistInfo> selected = playlistAdapter.getSelectedPlaylists();
        if (selected.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>(selected.size());
        for (PlaylistInfo playlist : selected) {
            ids.add(playlist.id);
        }
        int count = ids.size();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getResources().getQuantityString(R.plurals.delete_playlists_title, count, count))
                .setMessage(getResources().getQuantityString(R.plurals.delete_playlists_message, count))
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    confirmed.run();
                    repository.deletePlaylists(ids, this::reloadPlaylists);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** "Remove from playlist" for the selected songs. Only takes them out of the playlist, not off the phone. */
    private void confirmRemoveSongs(@NonNull List<Long> songIds, @NonNull Runnable done) {
        PlaylistInfo playlist = current;
        if (playlist == null) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.remove_from_playlist_title)
                .setMessage(getResources().getQuantityString(R.plurals.remove_from_playlist_message,
                        songIds.size(), songIds.size(), playlist.name))
                .setPositiveButton(R.string.remove, (dialog, which) ->
                        repository.removeSongs(playlist.id, songIds, () -> {
                            done.run();
                            reloadPlaylists();
                        }))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
