package com.ahmadrezagh671.lyrixplayer.adapters;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The list of lyrics sources in the settings screen. Drag the handle to reorder. */
public class SourceOrderAdapter extends RecyclerView.Adapter<SourceOrderAdapter.SourceViewHolder> {

    public interface DragStarter {
        void startDrag(RecyclerView.ViewHolder holder);
    }

    public interface OnOrderChangedListener {
        void onOrderChanged(List<String> order);
    }

    private final List<String> sources;
    private final DragStarter dragStarter;
    private final OnOrderChangedListener orderListener;

    public SourceOrderAdapter(List<String> order, DragStarter dragStarter, OnOrderChangedListener listener) {
        this.sources = new ArrayList<>(order);
        this.dragStarter = dragStarter;
        this.orderListener = listener;
    }

    /** Called while dragging. */
    public void move(int from, int to) {
        Collections.swap(sources, from, to);
        notifyItemMoved(from, to);
    }

    /** Called when the finger is lifted: save the order and refresh the 1, 2, 3 numbers. */
    public void commit() {
        notifyItemRangeChanged(0, sources.size());
        orderListener.onOrderChanged(new ArrayList<>(sources));
    }

    @NonNull
    @Override
    public SourceViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_lyrics_source, parent, false);
        return new SourceViewHolder(view);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull SourceViewHolder holder, int position) {
        String id = sources.get(position);
        holder.tvRank.setText(String.valueOf(position + 1));
        holder.tvName.setText(LyricsSource.label(holder.itemView.getContext(), id));
        holder.tvDescription.setText(LyricsSource.description(holder.itemView.getContext(), id));

        holder.dragHandle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dragStarter.startDrag(holder);
            }
            return false;
        });
    }

    @Override
    public int getItemCount() {
        return sources.size();
    }

    static class SourceViewHolder extends RecyclerView.ViewHolder {
        final TextView tvRank;
        final TextView tvName;
        final TextView tvDescription;
        final ImageView dragHandle;

        SourceViewHolder(@NonNull View itemView) {
            super(itemView);
            tvRank = itemView.findViewById(R.id.tvRank);
            tvName = itemView.findViewById(R.id.tvSourceName);
            tvDescription = itemView.findViewById(R.id.tvSourceDescription);
            dragHandle = itemView.findViewById(R.id.ivDragHandle);
        }
    }
}
