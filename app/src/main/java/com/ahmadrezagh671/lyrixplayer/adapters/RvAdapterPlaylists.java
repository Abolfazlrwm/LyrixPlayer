package com.ahmadrezagh671.lyrixplayer.adapters;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.database.PlaylistInfo;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionUi;

import java.util.ArrayList;
import java.util.List;

/**
 * The playlist list: the name, the song count and a "more" button (rename / delete).
 * Long press a playlist to select several (see {@link SelectableAdapter}).
 */
public class RvAdapterPlaylists extends RecyclerView.Adapter<RvAdapterPlaylists.PlaylistViewHolder>
        implements SelectableAdapter {

    public interface Listener {
        void onPlaylistClick(@NonNull PlaylistInfo playlist);

        /** The three dots of a row were tapped; {@code anchor} is where a menu should open. */
        void onPlaylistMore(@NonNull View anchor, @NonNull PlaylistInfo playlist);
    }

    private static final Object PAYLOAD_SELECTION = new Object();

    private final Listener listener;
    private List<PlaylistInfo> playlists = new ArrayList<>();
    private final SelectionSet<Long> selection = new SelectionSet<>();

    public RvAdapterPlaylists(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** Shows a new list. Ends the selection. */
    @SuppressWarnings("NotifyDataSetChanged")
    public void setPlaylists(@NonNull List<PlaylistInfo> playlists) {
        selection.clear();
        this.playlists = playlists;
        notifyDataSetChanged();
    }

    @Override
    public void enableSelection(SelectableAdapter.Listener listener) {
        selection.enable(listener);
    }

    @Override
    public boolean isSelecting() {
        return selection.isSelecting();
    }

    @Override
    public int getSelectedCount() {
        return selection.size();
    }

    @Override
    public void selectAll() {
        List<Long> keys = new ArrayList<>(playlists.size());
        for (PlaylistInfo playlist : playlists) {
            keys.add(playlist.id);
        }
        if (selection.addAll(keys)) {
            notifyItemRangeChanged(0, playlists.size(), PAYLOAD_SELECTION);
        }
    }

    @Override
    public void clearSelection() {
        if (selection.clear()) {
            notifyItemRangeChanged(0, playlists.size(), PAYLOAD_SELECTION);
        }
    }

    /** The selected playlists, in the order they are shown. */
    public List<PlaylistInfo> getSelectedPlaylists() {
        List<PlaylistInfo> result = new ArrayList<>();
        for (PlaylistInfo playlist : playlists) {
            if (selection.contains(playlist.id)) {
                result.add(playlist);
            }
        }
        return result;
    }

    private void toggle(PlaylistInfo playlist, int position) {
        selection.toggle(playlist.id);
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
    }

    @NonNull
    @Override
    public PlaylistViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_playlist, parent, false);
        return new PlaylistViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PlaylistViewHolder holder, int position) {
        PlaylistInfo playlist = playlists.get(position);
        Context context = holder.itemView.getContext();

        holder.name.setText(playlist.name);
        holder.count.setText(context.getResources()
                .getQuantityString(R.plurals.song_count, playlist.songCount, playlist.songCount));

        SelectionUi.apply(holder.itemView, holder.normalBackground, selection.contains(playlist.id));

        holder.itemView.setOnClickListener(v -> {
            if (selection.isEnabled() && selection.isSelecting()) {
                toggle(playlist, holder.getBindingAdapterPosition());
            } else {
                listener.onPlaylistClick(playlist);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (!selection.isEnabled()) {
                return false;
            }
            if (!selection.isSelecting()) {
                toggle(playlist, holder.getBindingAdapterPosition());
            }
            return true;
        });
        holder.more.setOnClickListener(v -> listener.onPlaylistMore(v, playlist));
    }

    @Override
    public void onBindViewHolder(@NonNull PlaylistViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            SelectionUi.apply(holder.itemView, holder.normalBackground,
                    selection.contains(playlists.get(position).id));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public int getItemCount() {
        return playlists.size();
    }

    static class PlaylistViewHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView count;
        final View more;
        final Drawable normalBackground;

        PlaylistViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tvPlaylistName);
            count = itemView.findViewById(R.id.tvPlaylistCount);
            more = itemView.findViewById(R.id.ibPlaylistMore);
            normalBackground = itemView.getBackground();
        }
    }
}
