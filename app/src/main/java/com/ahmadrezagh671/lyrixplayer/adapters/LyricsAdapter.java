package com.ahmadrezagh671.lyrixplayer.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricLine;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricTextView;
import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;

import java.util.ArrayList;
import java.util.List;

public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.LineViewHolder> {

    public interface Listener {
        void onSeek(int index, int word);
        void onLoop(int index);
    }

    private static final Object PAYLOAD_HIGHLIGHT = new Object();
    private static final Object PAYLOAD_WORD = new Object();
    private static final float ALPHA_ACTIVE = 1f;
    private static final float ALPHA_INACTIVE = 0.35f;

    private List<LyricLine> lines = new ArrayList<>();
    private boolean synced;
    private int activeIndex = -1;
    private LyricLine.Word activeWord;
    private final Listener listener;

    public LyricsAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setLyrics(Lyrics lyrics) {
        lines = lyrics.lines;
        synced = lyrics.synced;
        activeIndex = -1;
        activeWord = null;
        notifyDataSetChanged();
    }

    public void setHighlight(Lyrics.Highlight highlight) {
        int index = highlight.lineIndex;
        if (index == activeIndex) {
            if (index >= 0 && activeWord != highlight.word) {
                activeWord = highlight.word;
                notifyItemChanged(index, PAYLOAD_WORD);
            }
            return;
        }
        int old = activeIndex;
        activeIndex = index;
        activeWord = highlight.word;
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

        holder.textLine.bind(line);
        holder.textLine.showWord(position == activeIndex ? activeWord : null);

        holder.itemView.animate().cancel();
        holder.itemView.setAlpha(targetAlpha(position));

        holder.itemView.setOnClickListener(synced ? v -> {
            int index = holder.getBindingAdapterPosition();
            if (index != RecyclerView.NO_POSITION) {
                listener.onSeek(index, holder.textLine.touchedWordIndex());
            }
        } : null);
        holder.itemView.setOnLongClickListener(synced ? v -> {
            int index = holder.getBindingAdapterPosition();
            if (index != RecyclerView.NO_POSITION) {
                listener.onLoop(index);
            }
            return true;
        } : null);
        holder.itemView.setClickable(synced);
        holder.itemView.setLongClickable(synced);
    }

    @Override
    public void onBindViewHolder(@NonNull LineViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position);
            return;
        }
        holder.textLine.showWord(position == activeIndex ? activeWord : null);
        if (payloads.contains(PAYLOAD_HIGHLIGHT)) {
            holder.itemView.animate().alpha(targetAlpha(position)).setDuration(250).start();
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
        final LyricTextView textLine;

        LineViewHolder(@NonNull View itemView) {
            super(itemView);
            textLine = itemView.findViewById(R.id.tvLine);
        }
    }
}
