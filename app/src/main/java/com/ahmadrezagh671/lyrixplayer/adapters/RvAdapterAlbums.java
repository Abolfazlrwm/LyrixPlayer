package com.ahmadrezagh671.lyrixplayer.adapters;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Album;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionUi;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/**
 * The album list: the cover, the album name and "Artist - 12 songs".
 * Long press an album to select several (see {@link SelectableAdapter}).
 */
public class RvAdapterAlbums extends RecyclerView.Adapter<RvAdapterAlbums.AlbumViewHolder>
        implements SelectableAdapter {

    public interface Listener {
        void onAlbumClick(@NonNull Album album);
    }

    private static final Object PAYLOAD_SELECTION = new Object();

    private final Listener listener;
    private List<Album> albums = new ArrayList<>();
    private final SelectionSet<String> selection = new SelectionSet<>();

    public RvAdapterAlbums(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** Shows a new list (after reading the library again, or after the order changed). Ends the selection. */
    @SuppressWarnings("NotifyDataSetChanged")
    public void setAlbums(@NonNull List<Album> albums) {
        selection.clear();
        this.albums = albums;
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
        List<String> keys = new ArrayList<>(albums.size());
        for (Album album : albums) {
            keys.add(album.getKey());
        }
        if (selection.addAll(keys)) {
            notifyItemRangeChanged(0, albums.size(), PAYLOAD_SELECTION);
        }
    }

    @Override
    public void clearSelection() {
        if (selection.clear()) {
            notifyItemRangeChanged(0, albums.size(), PAYLOAD_SELECTION);
        }
    }

    /** The selected albums, in the order they are shown. */
    public List<Album> getSelectedAlbums() {
        List<Album> result = new ArrayList<>();
        for (Album album : albums) {
            if (selection.contains(album.getKey())) {
                result.add(album);
            }
        }
        return result;
    }

    private void toggle(Album album, int position) {
        selection.toggle(album.getKey());
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
    }

    @NonNull
    @Override
    public AlbumViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_album, parent, false);
        return new AlbumViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull AlbumViewHolder holder, int position) {
        Album album = albums.get(position);
        Context context = holder.itemView.getContext();

        holder.name.setText(album.getName());
        holder.details.setText(album.getDetails(context));

        Glide.with(context)
                .load(album.getCoverUri())
                .placeholder(R.drawable.ic_album_placeholder)
                .error(R.drawable.ic_album_placeholder)
                .fallback(R.drawable.ic_album_placeholder)
                .centerCrop()
                .into(holder.cover);

        SelectionUi.apply(holder.itemView, holder.normalBackground, selection.contains(album.getKey()));

        holder.itemView.setOnClickListener(v -> {
            if (selection.isEnabled() && selection.isSelecting()) {
                toggle(album, holder.getBindingAdapterPosition());
            } else {
                listener.onAlbumClick(album);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (!selection.isEnabled()) {
                return false;
            }
            if (!selection.isSelecting()) { // a long press starts the selection (it does not end it)
                toggle(album, holder.getBindingAdapterPosition());
            }
            return true;
        });
    }

    @Override
    public void onBindViewHolder(@NonNull AlbumViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            SelectionUi.apply(holder.itemView, holder.normalBackground,
                    selection.contains(albums.get(position).getKey())); // only the look changed
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public int getItemCount() {
        return albums.size();
    }

    static class AlbumViewHolder extends RecyclerView.ViewHolder {
        final ImageView cover;
        final TextView name;
        final TextView details;
        final Drawable normalBackground;

        AlbumViewHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.ivAlbumCover);
            name = itemView.findViewById(R.id.tvAlbumName);
            details = itemView.findViewById(R.id.tvAlbumDetails);
            normalBackground = itemView.getBackground();
        }
    }
}
