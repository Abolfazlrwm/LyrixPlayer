package com.ahmadrezagh671.lyrixplayer.utilities;

import android.app.Activity;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.ahmadrezagh671.lyrixplayer.R;

/**
 * The bar that covers the top bar of the main screen while something is selected: a close button,
 * "N selected", select all and a menu (add to playlist / add to queue / delete). The activity owns
 * the views (it implements {@link Host}); a list screen borrows the bar while it has a selection.
 */
public final class SongSelectionBar {

    /** What the buttons do. Set by the screen that is using the bar. */
    public interface Actions {
        void onClose();

        void onSelectAll();

        void onPlay();

        void onShuffle();

        void onAddToPlaylist();

        void onAddToQueue();

        void onRemoveFromPlaylist();

        void onDelete();
    }

    /** Implemented by the activity that has the bar. */
    public interface Host {
        SongSelectionBar getSelectionBar();
    }

    private final View bar;
    private final TextView tvCount;
    private final View more;

    private Object owner;
    private Actions actions;
    @StringRes
    private int deleteTitle = R.string.selection_delete;
    private boolean canRemoveFromPlaylist;

    public SongSelectionBar(@NonNull View bar) {
        this.bar = bar;
        tvCount = bar.findViewById(R.id.tvSelectionCount);
        more = bar.findViewById(R.id.ibSelectionMore);
        bar.findViewById(R.id.ibSelectionClose).setOnClickListener(v -> {
            if (actions != null) {
                actions.onClose();
            }
        });
        bar.findViewById(R.id.ibSelectAll).setOnClickListener(v -> {
            if (actions != null) {
                actions.onSelectAll();
            }
        });
        bar.findViewById(R.id.ibSelectionShuffle).setOnClickListener(v -> {
            if (actions != null) {
                actions.onShuffle();
            }
        });
        bar.findViewById(R.id.ibSelectionPlay).setOnClickListener(v -> {
            if (actions != null) {
                actions.onPlay();
            }
        });
        more.setOnClickListener(this::showMenu);
    }

    /** The bar of the activity this fragment lives in (null if that activity has none). */
    @Nullable
    public static SongSelectionBar from(@NonNull Fragment fragment) {
        Activity activity = fragment.getActivity();
        return activity instanceof Host ? ((Host) activity).getSelectionBar() : null;
    }

    /**
     * Shows the bar for {@code owner} (a screen), or just updates the count.
     *
     * @param deleteTitle the text of the "delete" menu entry ("Delete" / "Delete playlists")
     * @param canRemoveFromPlaylist true inside an opened playlist: adds "Remove from playlist" to the menu
     */
    public void show(@NonNull Object owner, int selectedCount, @StringRes int deleteTitle,
                     boolean canRemoveFromPlaylist, @NonNull Actions actions) {
        this.owner = owner;
        this.actions = actions;
        this.deleteTitle = deleteTitle;
        this.canRemoveFromPlaylist = canRemoveFromPlaylist;
        tvCount.setText(bar.getContext().getString(R.string.selected_count, selectedCount));
        bar.setVisibility(View.VISIBLE);
    }

    /** Hides the bar, but only if {@code owner} is still the one using it. */
    public void hide(@NonNull Object owner) {
        if (this.owner != owner) {
            return;
        }
        this.owner = null;
        this.actions = null;
        bar.setVisibility(View.GONE);
    }

    private void showMenu(View anchor) {
        if (actions == null) {
            return;
        }
        PopupMenu menu = new PopupMenu(anchor.getContext(), anchor);
        menu.getMenuInflater().inflate(R.menu.selection_menu, menu.getMenu());
        menu.getMenu().findItem(R.id.menuSelectionDelete).setTitle(deleteTitle);
        menu.getMenu().findItem(R.id.menuSelectionRemoveFromPlaylist).setVisible(canRemoveFromPlaylist);
        menu.setOnMenuItemClickListener(item -> {
            if (actions == null) {
                return false;
            }
            int id = item.getItemId();
            if (id == R.id.menuSelectionAddToPlaylist) {
                actions.onAddToPlaylist();
            } else if (id == R.id.menuSelectionRemoveFromPlaylist) {
                actions.onRemoveFromPlaylist();
            } else if (id == R.id.menuSelectionAddToQueue) {
                actions.onAddToQueue();
            } else if (id == R.id.menuSelectionDelete) {
                actions.onDelete();
            } else {
                return false;
            }
            return true;
        });
        menu.show();
    }
}
