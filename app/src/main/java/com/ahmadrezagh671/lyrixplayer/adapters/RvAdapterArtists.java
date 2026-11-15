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
import com.ahmadrezagh671.lyrixplayer.models.Artist;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionUi;
import com.bumptech.glide.Glide;

import java.util.ArrayList;
import java.util.List;

/**
 * The artist list: a round picture, the name and how many songs the artist has.
 * Long press an artist to select several (see {@link SelectableAdapter}).
 */
public class RvAdapterArtists extends RecyclerView.Adapter<RvAdapterArtists.ArtistViewHolder>
        implements SelectableAdapter {

    public interface Listener {
        void onArtistClick(@NonNull Artist artist);
    }

    private static final Object PAYLOAD_SELECTION = new Object();

    private final Listener listener;
    private List<Artist> artists = new ArrayList<>();
    private final SelectionSet<String> selection = new SelectionSet<>();

    public RvAdapterArtists(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** Shows a new list (after reading the library again, or after the order changed). Ends the selection. */
    @SuppressWarnings("NotifyDataSetChanged")
    public void setArtists(@NonNull List<Artist> artists) {
        selection.clear();
        this.artists = artists;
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
        List<String> keys = new ArrayList<>(artists.size());
        for (Artist artist : artists) {
            keys.add(artist.getKey());
        }
        if (selection.addAll(keys)) {
            notifyItemRangeChanged(0, artists.size(), PAYLOAD_SELECTION);
        }
    }

    @Override
    public void clearSelection() {
        if (selection.clear()) {
            notifyItemRangeChanged(0, artists.size(), PAYLOAD_SELECTION);
        }
    }

    /** The selected artists, in the order they are shown. */
    public List<Artist> getSelectedArtists() {
        List<Artist> result = new ArrayList<>();
        for (Artist artist : artists) {
            if (selection.contains(artist.getKey())) {
                result.add(artist);
            }
        }
        return result;
    }

    private void toggle(Artist artist, int position) {
        selection.toggle(artist.getKey());
        if (position != RecyclerView.NO_POSITION) {
            notifyItemChanged(position, PAYLOAD_SELECTION);
        }
    }

    @NonNull
    @Override
    public ArtistViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_artist, parent, false);
        return new ArtistViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ArtistViewHolder holder, int position) {
        Artist artist = artists.get(position);
        Context context = holder.itemView.getContext();

        holder.name.setText(artist.getName());
        int count = artist.getSongCount();
        holder.count.setText(context.getResources().getQuantityString(R.plurals.song_count, count, count));

        Glide.with(context)
                .load(artist.getCoverUri())
                .placeholder(R.drawable.ic_artist_placeholder)
                .error(R.drawable.ic_artist_placeholder)
                .fallback(R.drawable.ic_artist_placeholder)
                .centerCrop()
                .into(holder.image);

        SelectionUi.apply(holder.itemView, holder.normalBackground, selection.contains(artist.getKey()));

        holder.itemView.setOnClickListener(v -> {
            if (selection.isEnabled() && selection.isSelecting()) {
                toggle(artist, holder.getBindingAdapterPosition());
            } else {
                listener.onArtistClick(artist);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (!selection.isEnabled()) {
                return false;
            }
            if (!selection.isSelecting()) {
                toggle(artist, holder.getBindingAdapterPosition());
            }
            return true;
        });
    }

    @Override
    public void onBindViewHolder(@NonNull ArtistViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SELECTION)) {
            SelectionUi.apply(holder.itemView, holder.normalBackground,
                    selection.contains(artists.get(position).getKey()));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public int getItemCount() {
        return artists.size();
    }

    static class ArtistViewHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name;
        final TextView count;
        final Drawable normalBackground;

        ArtistViewHolder(@NonNull View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.ivArtist);
            name = itemView.findViewById(R.id.tvArtistName);
            count = itemView.findViewById(R.id.tvArtistCount);
            normalBackground = itemView.getBackground();
        }
    }
}
