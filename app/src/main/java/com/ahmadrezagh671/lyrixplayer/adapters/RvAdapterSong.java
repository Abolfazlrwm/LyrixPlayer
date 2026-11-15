package com.ahmadrezagh671.lyrixplayer.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class RvAdapterSong extends RecyclerView.Adapter<RvAdapterSong.SongViewHolder>
        implements SelectableAdapter {

    /** Payload for "only the selected look changed": no need to reload the cover art. */
    private static final Object PAYLOAD_SELECTION = new Object();

    private List<Song> songs;

    /** Ids of the selected songs. Empty = normal mode, not empty = selection mode. */
    private final Set<Long> selectedIds = new LinkedHashSet<>();
    private SelectableAdapter.Listener selectionListener;
    private boolean selectionEnabled;

    private RvAdapterSongCallback callback;
    public interface RvAdapterSongCallback{
        void onItemClick(Song song);

        /** Long press on a row. Return true when it was handled; lists that don't care can ignore it. */
        default boolean onItemLongClick(Song song) {
            return false;
        }
    }

    public RvAdapterSong(List<Song> songs,RvAdapterSongCallback callback) {
        this.songs = songs;
        this.callback = callback;
    }

    /** Shows a new list (e.g. after the sort order changed). Ends the selection. */
    @SuppressWarnings("NotifyDataSetChanged")
    public void setSongs(List<Song> songs) {
        this.songs = songs;
        boolean wasSelecting = !selectedIds.isEmpty();
        selectedIds.clear();
        notifyDataSetChanged();
        if (wasSelecting) {
            notifySelectionChanged();
        }
    }

    // Selection: long press a song to start, tap to add / remove, until none is left
    /** Turns selection on for this list. Without it a long press goes to the callback as before. */
    @Override
    public void enableSelection(SelectableAdapter.Listener listener) {
        selectionEnabled = true;
        selectionListener = listener;
    }

    @Override
    public boolean isSelecting() {
        return !selectedIds.isEmpty();
    }

    @Override
    public int getSelectedCount() {
        return selectedIds.size();
    }

    /** The selected songs, in the order they are shown. */
    public List<Song> getSelectedSongs() {
        List<Song> result = new ArrayList<>(selectedIds.size());
        for (Song song : songs) {
            if (selectedIds.contains(song.getId())) {
                result.add(song);
            }
        }
        return result;
    }

    @Override
    public void selectAll() {
        if (!selectionEnabled || songs.isEmpty() || selectedIds.size() == songs.size()) {
            return;
        }
        for (Song song : songs) {
            selectedIds.add(song.getId());
        }
        notifyItemRangeChanged(0, songs.size(), PAYLOAD_SELECTION);
        notifySelectionChanged();
    }

    @Override
    public void clearSelection() {
        if (selectedIds.isEmpty()) {
            return;
        }
        selectedIds.clear();
        notifyItemRangeChanged(0, songs.size(), PAYLOAD_SELECTION);
        notifySelectionChanged();
    }

    private void toggleSelected(Song song, int position) {
        if (!selectedIds.remove(song.getId())) {
            selectedIds.add(song.getId());
        }
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
        notifySelectionChanged();
    }

    private void notifySelectionChanged() {
        if (selectionListener != null) {
            selectionListener.onSelectionChanged(selectedIds.size());
        }
    }

    private void bindSelection(SongViewHolder holder, Song song) {
        boolean selected = selectedIds.contains(song.getId());
        holder.viewSelectedBg.setVisibility(selected ? View.VISIBLE : View.GONE);
        holder.imageSelected.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    @NonNull
    @Override
    public SongViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_song, parent, false);

        return new SongViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull SongViewHolder holder, int position) {

        Song song = songs.get(position);

        Context context = holder.itemView.getContext();
        holder.textTitle.setText(orFallback(context, song.getTitle(), R.string.unknown_title));
        holder.textArtist.setText(orFallback(context, song.getArtist(), R.string.unknown_artist));
        holder.textDuration.setText(formatDuration(song.getDuration()));

        Glide.with(holder.itemView.getContext())
                .load(song.getAlbumArtUri())
                .placeholder(R.drawable.ic_music_note)
                .error(R.drawable.ic_music_note)
                .centerCrop()
                .into(holder.imageAlbum);

        bindSelection(holder, song);

        holder.itemView.setOnLongClickListener(v -> {
            if (selectionEnabled) {
                if (selectedIds.isEmpty()) { // a long press starts the selection (it does not end it)
                    toggleSelected(song, holder.getBindingAdapterPosition());
                }
                return true;
            }
            return callback.onItemLongClick(song);
        });
        holder.itemView.setOnClickListener(v -> {
            if (selectionEnabled && !selectedIds.isEmpty()) {
                toggleSelected(song, holder.getBindingAdapterPosition());
            } else {
                callback.onItemClick(song);
            }
        });
    }

    @Override
    public void onBindViewHolder(@NonNull SongViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            bindSelection(holder, songs.get(position)); // only the check mark changed
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public int getItemCount() {
        return songs.size();
    }

    /** Empty tags (and MediaStore's "<unknown>") are shown as "Unknown title / artist". */
    private static String orFallback(Context context, String value, int fallbackRes) {
        if (value == null || value.trim().isEmpty() || "<unknown>".equals(value)) {
            return context.getString(fallbackRes);
        }
        return value;
    }

    private String formatDuration(long durationMs) {

        long totalSeconds = durationMs / 1000;

        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;

        return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }

    static class SongViewHolder extends RecyclerView.ViewHolder {

        ImageView imageAlbum;
        ImageView imageSelected;
        View viewSelectedBg;
        TextView textTitle;
        TextView textArtist;
        TextView textDuration;

        public SongViewHolder(@NonNull View itemView) {
            super(itemView);

            imageAlbum = itemView.findViewById(R.id.ivAlbum);
            imageSelected = itemView.findViewById(R.id.ivSelected);
            viewSelectedBg = itemView.findViewById(R.id.vSelectedBg);
            textTitle = itemView.findViewById(R.id.tvSongTitle);
            textArtist = itemView.findViewById(R.id.tvSongArtist);
            textDuration = itemView.findViewById(R.id.tvSongDuration);
        }
    }
}