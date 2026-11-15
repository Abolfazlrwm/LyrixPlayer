package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistInfo;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistRepository;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.Set;

/**
 * Every dialog about playlists, used by the Playlists tab and by the player's song menu.
 * Pass an Activity as {@code context}: dialogs need a window.
 */
public final class PlaylistDialogs {

    /** Does what the dialog is for with the typed name, then says whether the name was accepted. */
    private interface NameSubmit {
        void submit(@NonNull String name, @NonNull PlaylistRepository.Callback<Boolean> accepted);
    }

    private PlaylistDialogs() {
    }

    /** "New playlist" dialog. {@code created} gets the id of the new playlist. */
    public static void showCreate(@NonNull Context context, @NonNull PlaylistRepository.Callback<Long> created) {
        PlaylistRepository repository = PlaylistRepository.get(context);
        showNameDialog(context, R.string.new_playlist, R.string.create, null, (name, accepted) ->
                repository.create(name, id -> {
                    accepted.onResult(id >= 0);
                    if (id >= 0) {
                        created.onResult(id);
                    }
                }));
    }

    public static void showRename(@NonNull Context context, @NonNull PlaylistInfo playlist, @NonNull Runnable renamed) {
        PlaylistRepository repository = PlaylistRepository.get(context);
        showNameDialog(context, R.string.rename_playlist, R.string.rename, playlist.name, (name, accepted) ->
                repository.rename(playlist.id, name, ok -> {
                    accepted.onResult(ok);
                    if (ok) {
                        renamed.run();
                    }
                }));
    }

    public static void confirmDelete(@NonNull Context context, @NonNull PlaylistInfo playlist, @NonNull Runnable deleted) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.delete_playlist_title)
                .setMessage(context.getString(R.string.delete_playlist_message, playlist.name))
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        PlaylistRepository.get(context).delete(playlist.id, deleted))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Lets the user pick an existing playlist for the song (a tick marks the ones that already have
     * it), or make a new one with the first entry.
     */
    public static void showAddToPlaylist(@NonNull Context context, long songId) {
        PlaylistRepository repository = PlaylistRepository.get(context);
        repository.getPlaylists(playlists ->
                repository.getPlaylistIdsContaining(songId, containing ->
                        showChooser(context, repository, songId, playlists, containing)));
    }

    /**
     * Same as above for many songs (the selection). {@code added} runs once they were added.
     * With one song it behaves exactly like {@link #showAddToPlaylist(Context, long)}.
     */
    public static void showAddToPlaylist(@NonNull Context context, @NonNull List<Long> songIds,
                                         @NonNull Runnable added) {
        if (songIds.isEmpty()) {
            return;
        }
        PlaylistRepository repository = PlaylistRepository.get(context);
        repository.getPlaylists(playlists -> showManyChooser(context, repository, songIds, playlists, added));
    }

    private static void showManyChooser(Context context, PlaylistRepository repository, List<Long> songIds,
                                        List<PlaylistInfo> playlists, Runnable added) {
        String[] items = new String[playlists.size() + 1];
        items[0] = context.getString(R.string.new_playlist_item);
        for (int i = 0; i < playlists.size(); i++) {
            items[i + 1] = playlists.get(i).name;
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.add_to_playlist)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        showNameDialog(context, R.string.new_playlist, R.string.create, null, (name, accepted) ->
                                repository.create(name, id -> {
                                    accepted.onResult(id >= 0);
                                    if (id >= 0) {
                                        addSongs(context, repository, id, PlaylistRepository.cleanName(name),
                                                songIds, added);
                                    }
                                }));
                        return;
                    }
                    PlaylistInfo playlist = playlists.get(which - 1);
                    addSongs(context, repository, playlist.id, playlist.name, songIds, added);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void addSongs(Context context, PlaylistRepository repository, long playlistId,
                                 String playlistName, List<Long> songIds, Runnable added) {
        repository.addSongs(playlistId, songIds, count -> {
            int total = songIds.size();
            if (count == 0) {
                toast(context, R.string.already_in_playlist, playlistName);
            } else if (count == total) {
                Toast.makeText(context,
                        context.getResources().getQuantityString(R.plurals.added_songs_to_playlist, count, count, playlistName),
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context,
                        context.getString(R.string.added_songs_partial, count, total - count, playlistName),
                        Toast.LENGTH_SHORT).show();
            }
            added.run();
        });
    }

    private static void showChooser(Context context, PlaylistRepository repository, long songId,
                                    List<PlaylistInfo> playlists, Set<Long> containing) {
        String[] items = new String[playlists.size() + 1];
        items[0] = context.getString(R.string.new_playlist_item);
        for (int i = 0; i < playlists.size(); i++) {
            PlaylistInfo playlist = playlists.get(i);
            items[i + 1] = containing.contains(playlist.id) ? playlist.name + "  \u2713" : playlist.name;
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.add_to_playlist)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        showNameDialog(context, R.string.new_playlist, R.string.create, null, (name, accepted) ->
                                repository.create(name, id -> {
                                    accepted.onResult(id >= 0);
                                    if (id >= 0) {
                                        addSong(context, repository, id, PlaylistRepository.cleanName(name), songId);
                                    }
                                }));
                        return;
                    }
                    PlaylistInfo playlist = playlists.get(which - 1);
                    if (containing.contains(playlist.id)) {
                        toast(context, R.string.already_in_playlist, playlist.name);
                    } else {
                        addSong(context, repository, playlist.id, playlist.name, songId);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void addSong(Context context, PlaylistRepository repository, long playlistId,
                                String playlistName, long songId) {
        repository.addSong(playlistId, songId, added ->
                toast(context, added ? R.string.added_to_playlist : R.string.already_in_playlist, playlistName));
    }

    private static void toast(Context context, @StringRes int message, String playlistName) {
        Toast.makeText(context, context.getString(message, playlistName), Toast.LENGTH_SHORT).show();
    }

    /** A dialog with one text field. It stays open (and shows the reason) until the name is accepted. */
    private static void showNameDialog(Context context, @StringRes int title, @StringRes int positiveText,
                                       @Nullable String initialName, NameSubmit submit) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_playlist_name, null);
        TextInputLayout til = view.findViewById(R.id.tilPlaylistName);
        TextInputEditText et = view.findViewById(R.id.etPlaylistName);
        if (initialName != null) {
            et.setText(initialName);
            et.setSelection(initialName.length());
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setView(view)
                // listener is set in onShow: a normal listener would close the dialog on every tap
                .setPositiveButton(positiveText, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            Runnable send = () -> {
                String name = PlaylistRepository.cleanName(et.getText() == null ? null : et.getText().toString());
                if (name.isEmpty()) {
                    til.setError(context.getString(R.string.playlist_name_empty));
                    return;
                }
                positive.setEnabled(false); // no double taps while the database answers
                submit.submit(name, accepted -> {
                    positive.setEnabled(true);
                    if (accepted) {
                        dialog.dismiss();
                    } else {
                        til.setError(context.getString(R.string.playlist_name_taken));
                    }
                });
            };

            positive.setOnClickListener(v -> send.run());
            et.setOnEditorActionListener((tv, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    send.run();
                    return true;
                }
                return false;
            });
            et.requestFocus();
        });

        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                til.setError(null); // typing again clears the old complaint
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
    }
}
