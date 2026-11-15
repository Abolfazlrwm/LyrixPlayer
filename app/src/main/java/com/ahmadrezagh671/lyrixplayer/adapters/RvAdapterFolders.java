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
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.utilities.FolderTree;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionUi;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Folders list: sub folders first (FolderTree.Node), then songs (Song).
 * Both can be selected (long press, then tap), see {@link SelectableAdapter}.
 */
public class RvAdapterFolders extends RecyclerView.Adapter<RecyclerView.ViewHolder>
        implements SelectableAdapter {

    public interface Listener {
        void onFolderClick(@NonNull FolderTree.Node folder);

        void onSongClick(@NonNull Song song);
    }

    private static final int TYPE_FOLDER = 0;
    private static final int TYPE_SONG = 1;
    private static final Object PAYLOAD_SELECTION = new Object();

    private final Listener listener;
    private List<Object> items = new ArrayList<>();
    private final SelectionSet<String> selection = new SelectionSet<>();

    public RvAdapterFolders(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** Shows another folder. Ends the selection. */
    @SuppressWarnings("NotifyDataSetChanged")
    public void setItems(@NonNull List<Object> items) {
        selection.clear();
        this.items = items;
        notifyDataSetChanged();
    }

    /** A folder and a song can have the same number, so their keys are told apart by a prefix. */
    private static String keyOf(Object item) {
        return item instanceof FolderTree.Node
                ? "d:" + ((FolderTree.Node) item).path
                : "s:" + ((Song) item).getId();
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
        List<String> keys = new ArrayList<>(items.size());
        for (Object item : items) {
            keys.add(keyOf(item));
        }
        if (selection.addAll(keys)) {
            notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
        }
    }

    @Override
    public void clearSelection() {
        if (selection.clear()) {
            notifyItemRangeChanged(0, items.size(), PAYLOAD_SELECTION);
        }
    }

    /** The selected folders ({@code FolderTree.Node}) and songs ({@code Song}), in the order they are shown. */
    public List<Object> getSelectedItems() {
        List<Object> result = new ArrayList<>();
        for (Object item : items) {
            if (selection.contains(keyOf(item))) {
                result.add(item);
            }
        }
        return result;
    }

    private void toggle(Object item, int position) {
        selection.toggle(keyOf(item));
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
    }

    /** Starts the selection on a long press; taps are handled by the caller. */
    private boolean onLongPress(Object item, RecyclerView.ViewHolder holder) {
        if (!selection.isEnabled()) {
            return false;
        }
        if (!selection.isSelecting()) {
            toggle(item, holder.getBindingAdapterPosition());
        }
        return true;
    }

    private void bindSelection(RecyclerView.ViewHolder holder, Object item) {
        boolean selected = selection.contains(keyOf(item));
        if (holder instanceof FolderHolder) {
            FolderHolder h = (FolderHolder) holder;
            SelectionUi.apply(h.itemView, h.normalBackground, selected);
        } else {
            SongHolder h = (SongHolder) holder;
            h.selectedBackground.setVisibility(selected ? View.VISIBLE : View.GONE);
            h.selectedMark.setVisibility(selected ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof FolderTree.Node ? TYPE_FOLDER : TYPE_SONG;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_FOLDER) {
            return new FolderHolder(inflater.inflate(R.layout.rv_item_folder, parent, false));
        }
        return new SongHolder(inflater.inflate(R.layout.rv_item_song, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = items.get(position);
        Context context = holder.itemView.getContext();

        if (holder instanceof FolderHolder) {
            FolderTree.Node folder = (FolderTree.Node) item;
            FolderHolder h = (FolderHolder) holder;
            h.name.setText(folder.name);
            int count = folder.getTotalSongCount();
            h.count.setText(context.getResources().getQuantityString(R.plurals.song_count, count, count));
            h.itemView.setOnClickListener(v -> {
                if (selection.isEnabled() && selection.isSelecting()) {
                    toggle(folder, holder.getBindingAdapterPosition());
                } else {
                    listener.onFolderClick(folder);
                }
            });
        } else {
            Song song = (Song) item;
            SongHolder h = (SongHolder) holder;
            h.title.setText(orFallback(context, song.getTitle(), R.string.unknown_title));
            h.artist.setText(orFallback(context, song.getArtist(), R.string.unknown_artist));
            h.duration.setText(formatDuration(song.getDuration()));
            Glide.with(context)
                    .load(song.getAlbumArtUri())
                    .placeholder(R.drawable.ic_album_placeholder)
                    .error(R.drawable.ic_album_placeholder)
                    .centerCrop()
                    .into(h.image);
            h.itemView.setOnClickListener(v -> {
                if (selection.isEnabled() && selection.isSelecting()) {
                    toggle(song, holder.getBindingAdapterPosition());
                } else {
                    listener.onSongClick(song);
                }
            });
        }
        bindSelection(holder, item);
        holder.itemView.setOnLongClickListener(v -> onLongPress(item, holder));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            bindSelection(holder, items.get(position)); // only the look changed
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    private static String orFallback(Context context, String value, int fallbackRes) {
        if (value == null || value.trim().isEmpty() || "<unknown>".equals(value)) {
            return context.getString(fallbackRes);
        }
        return value;
    }

    private static String formatDuration(long durationMs) {
        long totalSeconds = durationMs / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    static class FolderHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView count;
        final Drawable normalBackground;

        FolderHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.tvFolderName);
            count = itemView.findViewById(R.id.tvFolderCount);
            normalBackground = itemView.getBackground();
        }
    }

    static class SongHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView title;
        final TextView artist;
        final TextView duration;
        final View selectedBackground;
        final View selectedMark;

        SongHolder(@NonNull View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.ivAlbum);
            title = itemView.findViewById(R.id.tvSongTitle);
            artist = itemView.findViewById(R.id.tvSongArtist);
            duration = itemView.findViewById(R.id.tvSongDuration);
            selectedBackground = itemView.findViewById(R.id.vSelectedBg);
            selectedMark = itemView.findViewById(R.id.ivSelected);
        }
    }
}
