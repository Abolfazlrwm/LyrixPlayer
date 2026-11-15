package com.ahmadrezagh671.lyrixplayer.utilities;

import androidx.annotation.Nullable;
import androidx.activity.ComponentActivity;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import java.util.Map;
import java.util.LinkedHashMap;
import android.content.Context;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterSong;
import com.ahmadrezagh671.lyrixplayer.adapters.SelectableAdapter;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistRepository;
import com.ahmadrezagh671.lyrixplayer.models.Song;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Connects a selectable list (songs, folders, albums, artists, playlists) with the selection bar
 * and the back button. Create it in {@code onCreateView}, after the adapter:
 * <pre>selection = new SelectionController(this, adapter, resolver, R.string.selection_delete);</pre>
 * Back, the X button, leaving the tab and reloading the list all end the selection.
 * <p>
 * What "the selection" means for the actions is the screen's business: the {@link SongResolver}
 * turns the selected rows into songs (a folder / album / artist / playlist = all its songs).
 */
public final class SelectionController implements SelectableAdapter.Listener, SongSelectionBar.Actions {

    /** Gives all songs in the selection (a folder / album / artist / playlist = its songs). The callback runs on the main thread. */
    public interface SongResolver {
        void resolve(@NonNull PlaylistRepository.Callback<List<Song>> callback);
    }

    /** The screen is a fragment... */
    @Nullable
    private final Fragment fragment;
    /** ...or a whole activity (then it has its own bar). */
    @Nullable
    private final ComponentActivity activity;
    @Nullable
    private final SongSelectionBar ownBar;
    @Nullable
    private SongDeleteHost ownDeleteHost;
    @Nullable
    private Runnable onPlayStarted;
    @Nullable
    private Runnable onSelectionStarted;
    /** Takes the selected songs out of the opened playlist (the screen asks for confirmation). */
    public interface RemoveFromPlaylistHandler {
        void remove(@NonNull List<Long> songIds, @NonNull Runnable done);
    }

    /**
     * For screens where "delete" does not mean "delete the songs" (the playlist list: delete the
     * playlists). The screen asks for confirmation; {@code confirmed} ends the selection.
     */
    public interface DeleteHandler {
        void delete(@NonNull Runnable confirmed);
    }

    private final SelectableAdapter adapter;
    private final SongResolver resolver;
    private RemoveFromPlaylistHandler removeHandler;
    private DeleteHandler deleteHandler;
    @StringRes
    private final int deleteTitle;
    private final OnBackPressedCallback backCallback;
    private final OnBackPressedDispatcher dispatcher;
    private final LifecycleOwner viewOwner;

    /** For a list inside a fragment (the bar belongs to the fragment's activity). */
    public SelectionController(@NonNull Fragment fragment, @NonNull SelectableAdapter adapter,
                               @NonNull SongResolver resolver, @StringRes int deleteTitle) {
        this(fragment, null, null, adapter, resolver, deleteTitle);
    }

    /** For a list in an activity that has its own selection bar (the search screen). */
    public SelectionController(@NonNull ComponentActivity activity, @NonNull SongSelectionBar bar,
                               @NonNull SelectableAdapter adapter, @NonNull SongResolver resolver,
                               @StringRes int deleteTitle) {
        this(null, activity, bar, adapter, resolver, deleteTitle);
    }

    private SelectionController(@Nullable Fragment fragment, @Nullable ComponentActivity activity,
                                @Nullable SongSelectionBar ownBar, @NonNull SelectableAdapter adapter,
                                @NonNull SongResolver resolver, @StringRes int deleteTitle) {
        this.fragment = fragment;
        this.activity = activity;
        this.ownBar = ownBar;
        this.adapter = adapter;
        this.resolver = resolver;
        this.deleteTitle = deleteTitle;
        ComponentActivity host = fragment != null ? fragment.requireActivity() : activity;
        this.dispatcher = host.getOnBackPressedDispatcher();
        this.viewOwner = fragment != null ? fragment.getViewLifecycleOwner() : activity;

        adapter.enableSelection(this);

        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                SelectionController.this.adapter.clearSelection();
            }
        };
        dispatcher.addCallback(viewOwner, backCallback);

        viewOwner.getLifecycle().addObserver((LifecycleEventObserver) (source, event) -> {
            if (event == Lifecycle.Event.ON_PAUSE) {
                adapter.clearSelection(); // another tab / screen is taking over
            } else if (event == Lifecycle.Event.ON_DESTROY) {
                SongSelectionBar bar = bar();
                if (bar != null) {
                    bar.hide(this);
                }
            }
        });
    }

    /** Where this screen finds the bar, the context and the thing that can delete songs. */
    private Context context() {
        return fragment != null ? fragment.requireContext() : activity;
    }

    @Nullable
    private SongSelectionBar bar() {
        return fragment != null ? SongSelectionBar.from(fragment) : ownBar;
    }

    @Nullable
    private SongDeleteHost deleteHost() {
        if (ownDeleteHost != null) {
            return ownDeleteHost;
        }
        android.app.Activity owner = fragment != null ? fragment.getActivity() : activity;
        return owner instanceof SongDeleteHost ? (SongDeleteHost) owner : null;
    }

    /** For an activity that is not itself a {@link SongDeleteHost}. */
    public SelectionController withDeleteHost(@NonNull SongDeleteHost host) {
        this.ownDeleteHost = host;
        return this;
    }

    /** Runs after "play" / "shuffle" started the selected songs (the search screen closes itself). */
    public SelectionController withOnPlayStarted(@NonNull Runnable callback) {
        this.onPlayStarted = callback;
        return this;
    }

    /** Runs when a selection begins (the search screen hides the keyboard). */
    public SelectionController withOnSelectionStarted(@NonNull Runnable callback) {
        this.onSelectionStarted = callback;
        return this;
    }

    /** Replaces "delete the songs" by something else (see {@link DeleteHandler}). */
    public SelectionController withDeleteHandler(@NonNull DeleteHandler handler) {
        this.deleteHandler = handler;
        return this;
    }

    /** Only for the song list inside a playlist: adds "Remove from playlist" to the menu. */
    public SelectionController withRemoveFromPlaylist(@NonNull RemoveFromPlaylistHandler handler) {
        this.removeHandler = handler;
        return this;
    }

    /** Every song once, in the order given (a song can be in two selected albums, say). */
    public static List<Song> distinct(@NonNull List<Song> songs) {
        Map<Long, Song> unique = new LinkedHashMap<>();
        for (Song song : songs) {
            unique.putIfAbsent(song.getId(), song);
        }
        return new ArrayList<>(unique.values());
    }

    private static List<Long> idsOf(@NonNull List<Song> songs) {
        List<Long> ids = new ArrayList<>(songs.size());
        for (Song song : songs) {
            ids.add(song.getId());
        }
        return ids;
    }

    /** For a list of songs: the selection is the selected songs. */
    public static SongResolver resolverFor(@NonNull RvAdapterSong adapter) {
        return callback -> callback.onResult(adapter.getSelectedSongs());
    }

    /**
     * Plays only the selected songs: they become the queue (the selection is the playlist).
     * The screens' own play / shuffle buttons call this while something is selected.
     */
    public void playSelection(boolean shuffle) {
        Context context = context();
        resolver.resolve(songs -> {
            List<Song> queue = distinct(songs);
            if (queue.isEmpty()) {
                Toast.makeText(context, R.string.selection_no_songs, Toast.LENGTH_SHORT).show();
                return;
            }
            PlaybackConnection.get(context).playAll(queue, shuffle);
            adapter.clearSelection();
            if (onPlayStarted != null) {
                onPlayStarted.run();
            }
        });
    }

    @Override
    public void onSelectionChanged(int count) {
        SongSelectionBar bar = bar();
        if (count > 0) {
            if (!backCallback.isEnabled()) {
                if (onSelectionStarted != null) {
                    onSelectionStarted.run();
                }
                backCallback.setEnabled(true);
                // Registered again so it is asked BEFORE the screen's own back handling
                // ("close album", "folder up"...): the first back press only ends the selection.
                backCallback.remove();
                dispatcher.addCallback(viewOwner, backCallback);
            }
            if (bar != null) {
                bar.show(this, count, deleteTitle, removeHandler != null, this);
            }
        } else {
            backCallback.setEnabled(false);
            if (bar != null) {
                bar.hide(this);
            }
        }
    }

    @Override
    public void onClose() {
        adapter.clearSelection();
    }

    @Override
    public void onSelectAll() {
        adapter.selectAll();
    }

    @Override
    public void onPlay() {
        playSelection(false);
    }

    @Override
    public void onShuffle() {
        playSelection(true);
    }

    @Override
    public void onAddToPlaylist() {
        Context context = context();
        resolver.resolve(songs -> {
            List<Long> ids = idsOf(distinct(songs)); // no song twice
            if (ids.isEmpty()) {
                Toast.makeText(context, R.string.selection_no_songs, Toast.LENGTH_SHORT).show();
                return;
            }
            // the selection stays if the user cancels the dialog; it ends once the songs were added
            PlaylistDialogs.showAddToPlaylist(context, ids, adapter::clearSelection);
        });
    }

    @Override
    public void onRemoveFromPlaylist() {
        if (removeHandler == null) {
            return;
        }
        resolver.resolve(songs -> {
            List<Long> ids = idsOf(distinct(songs));
            if (ids.isEmpty()) {
                return;
            }
            // the confirmation is the screen's; the selection ends once the songs are out
            removeHandler.remove(ids, adapter::clearSelection);
        });
    }

    @Override
    public void onDelete() {
        if (deleteHandler != null) {
            deleteHandler.delete(adapter::clearSelection);
            return;
        }
        SongDeleteHost host = deleteHost();
        if (host == null) {
            return;
        }
        Context context = context();
        resolver.resolve(songs -> {
            List<Long> ids = idsOf(distinct(songs)); // no song twice
            if (ids.isEmpty()) {
                Toast.makeText(context, R.string.selection_no_songs, Toast.LENGTH_SHORT).show();
                return;
            }
            // the selection ends once the user confirmed
            host.deleteSongs(ids, adapter::clearSelection);
        });
    }

    @Override
    public void onAddToQueue() {
        Context context = context();
        resolver.resolve(songs -> {
            List<Song> queue = distinct(songs);
            if (queue.isEmpty()) {
                Toast.makeText(context, R.string.selection_no_songs, Toast.LENGTH_SHORT).show();
                return;
            }
            PlaybackConnection.get(context).addToQueue(queue, (added, skipped, started) -> {
                String message;
                if (started) {
                    message = context.getResources().getQuantityString(R.plurals.queue_started, added, added);
                } else if (added == 0) {
                    message = context.getString(R.string.queue_already_in);
                } else if (skipped > 0) {
                    message = context.getString(R.string.queue_added_partial, added, skipped);
                } else {
                    message = context.getResources().getQuantityString(R.plurals.queue_added, added, added);
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                adapter.clearSelection();
            });
        });
    }
}
