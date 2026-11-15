package com.ahmadrezagh671.lyrixplayer.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.utilities.SongSearcher;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Search results. Same row as the song list; when the song was found through something the row
 * doesn't show (album, genre, file name ...) that part is added to the second line.
 */
public class SearchResultAdapter extends ListAdapter<SongSearcher.Result, SearchResultAdapter.ViewHolder>
        implements SelectableAdapter {

    public interface Callback {
        void onResultClick(int position);
    }

    private static final Object PAYLOAD_SELECTION = new Object();

    private final Callback callback;
    private final SelectionSet<Long> selection = new SelectionSet<>();

    public SearchResultAdapter(@NonNull Callback callback) {
        super(new DiffUtil.ItemCallback<SongSearcher.Result>() {
            @Override
            public boolean areItemsTheSame(@NonNull SongSearcher.Result a, @NonNull SongSearcher.Result b) {
                return a.song.getId() == b.song.getId();
            }

            @Override
            public boolean areContentsTheSame(@NonNull SongSearcher.Result a, @NonNull SongSearcher.Result b) {
                return a.matchField == b.matchField && Objects.equals(a.matchValue, b.matchValue);
            }
        });
        this.callback = callback;
    }

    // Selection: long press a result to start, tap to add / remove
    /** A new list of results (another search) ends the selection. */
    @Override
    public void submitList(@Nullable List<SongSearcher.Result> list) {
        selection.clear();
        super.submitList(list);
    }

    @Override
    public void submitList(@Nullable List<SongSearcher.Result> list, @Nullable Runnable commitCallback) {
        selection.clear();
        super.submitList(list, commitCallback);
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
        List<Long> ids = new ArrayList<>(getItemCount());
        for (int i = 0; i < getItemCount(); i++) {
            ids.add(getItem(i).song.getId());
        }
        if (selection.addAll(ids)) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_SELECTION);
        }
    }

    @Override
    public void clearSelection() {
        if (selection.clear()) {
            notifyItemRangeChanged(0, getItemCount(), PAYLOAD_SELECTION);
        }
    }

    /** The selected songs, in the order the results are shown. */
    public List<Song> getSelectedSongs() {
        List<Song> result = new ArrayList<>();
        for (int i = 0; i < getItemCount(); i++) {
            Song song = getItem(i).song;
            if (selection.contains(song.getId())) {
                result.add(song);
            }
        }
        return result;
    }

    private void toggle(Song song, int position) {
        selection.toggle(song.getId());
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
    }

    private void bindSelection(ViewHolder holder, Song song) {
        boolean selected = selection.contains(song.getId());
        holder.selectedBackground.setVisibility(selected ? View.VISIBLE : View.GONE);
        holder.selectedMark.setVisibility(selected ? View.VISIBLE : View.GONE);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.rv_item_song, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SongSearcher.Result result = getItem(position);
        Song song = result.song;
        Context context = holder.itemView.getContext();

        holder.textTitle.setText(displayText(context, song.getTitle(), R.string.unknown_title));

        String artist = displayText(context, song.getArtist(), R.string.unknown_artist);
        if (result.matchField != null && result.matchValue != null) {
            holder.textArtist.setText(context.getString(R.string.search_match_format,
                    artist,
                    context.getString(result.matchField.getLabelRes()),
                    result.matchValue));
        } else {
            holder.textArtist.setText(artist);
        }

        holder.textDuration.setText(formatDuration(song.getDuration()));

        Glide.with(context)
                .load(song.getAlbumArtUri())
                .placeholder(R.drawable.ic_album_placeholder)
                .error(R.drawable.ic_album_placeholder)
                .centerCrop()
                .into(holder.imageAlbum);

        bindSelection(holder, song);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) {
                return;
            }
            if (selection.isEnabled() && selection.isSelecting()) {
                toggle(song, pos);
            } else {
                callback.onResultClick(pos);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (!selection.isEnabled()) {
                return false;
            }
            if (!selection.isSelecting()) { // a long press starts the selection (it does not end it)
                toggle(song, holder.getBindingAdapterPosition());
            }
            return true;
        });
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            bindSelection(holder, getItem(position).song); // only the check mark changed
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    private static String displayText(Context context, String value, int fallbackRes) {
        if (value == null || value.trim().isEmpty() || "<unknown>".equals(value)) {
            return context.getString(fallbackRes);
        }
        return value;
    }

    private static String formatDuration(long durationMs) {
        long totalSeconds = durationMs / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView imageAlbum;
        final TextView textTitle;
        final TextView textArtist;
        final TextView textDuration;
        final View selectedBackground;
        final View selectedMark;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            imageAlbum = itemView.findViewById(R.id.ivAlbum);
            textTitle = itemView.findViewById(R.id.tvSongTitle);
            textArtist = itemView.findViewById(R.id.tvSongArtist);
            textDuration = itemView.findViewById(R.id.tvSongDuration);
            selectedBackground = itemView.findViewById(R.id.vSelectedBg);
            selectedMark = itemView.findViewById(R.id.ivSelected);
        }
    }
}
