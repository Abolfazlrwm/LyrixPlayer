package com.ahmadrezagh671.lyrixplayer.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricLine;
import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;

import java.util.ArrayList;
import java.util.List;

public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.LineViewHolder> {

    public interface OnLineClickListener {
        void onLineClick(LyricLine line);
    }

    private static final Object PAYLOAD_HIGHLIGHT = new Object();
    private static final float ALPHA_ACTIVE = 1f;
    private static final float ALPHA_INACTIVE = 0.35f;

    private List<LyricLine> lines = new ArrayList<>();
    private boolean synced;
    private int activeIndex = -1;
    private final OnLineClickListener listener;

    public LyricsAdapter(OnLineClickListener listener) {
        this.listener = listener;
    }

    public void setLyrics(Lyrics lyrics) {
        lines = lyrics.lines;
        synced = lyrics.synced;
        activeIndex = -1;
        notifyDataSetChanged();
    }

    public void setActiveIndex(int index) {
        if (index == activeIndex) {
            return;
        }
        int old = activeIndex;
        activeIndex = index;
        if (old >= 0) {
            notifyItemChanged(old, PAYLOAD_HIGHLIGHT);
        }
        if (index >= 0) {
            notifyItemChanged(index, PAYLOAD_HIGHLIGHT);
        }
    }

    @NonNull
    @Override
    public LineViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.rv_item_lyric_line, parent, false);
        return new LineViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LineViewHolder holder, int position) {
        LyricLine line = lines.get(position);

        String text = line.text;
        if (text.isEmpty() && synced) {
            text = "\u266A"; // instrumental gap
        }
        holder.textLine.setText(text);

        holder.itemView.animate().cancel();
        holder.itemView.setAlpha(targetAlpha(position));

        if (synced) {
            holder.itemView.setOnClickListener(v -> listener.onLineClick(line));
        } else {
            holder.itemView.setOnClickListener(null);
            holder.itemView.setClickable(false);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull LineViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_HIGHLIGHT)) {
            holder.itemView.animate().alpha(targetAlpha(position)).setDuration(250).start();
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    private float targetAlpha(int position) {
        if (!synced) {
            return ALPHA_ACTIVE;
        }
        return position == activeIndex ? ALPHA_ACTIVE : ALPHA_INACTIVE;
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    static class LineViewHolder extends RecyclerView.ViewHolder {
        final TextView textLine;

        LineViewHolder(@NonNull View itemView) {
            super(itemView);
            textLine = itemView.findViewById(R.id.tvLine);
        }
    }
}
