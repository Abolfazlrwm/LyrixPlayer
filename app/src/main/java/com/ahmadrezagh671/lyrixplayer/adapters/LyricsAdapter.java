package com.ahmadrezagh671.lyrixplayer.adapters;

import android.text.Spannable;
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricLine;
import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.LineViewHolder> {

    public interface OnLineClickListener {
        void onLineClick(LyricLine line);
    }

    private static final Object PAYLOAD_HIGHLIGHT = new Object();
    private static final Object PAYLOAD_WORD = new Object();
    private static final float ALPHA_ACTIVE = 1f;
    private static final float ALPHA_INACTIVE = 0.35f;

    private List<LyricLine> lines = new ArrayList<>();
    private boolean synced;
    private int activeIndex = -1;
    private LyricLine.Word activeWord;
    private final OnLineClickListener listener;

    public LyricsAdapter(OnLineClickListener listener) {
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

        String text = line.text;
        if (text.isEmpty() && synced) {
            text = "\u266A"; // instrumental gap
        }
        holder.textLine.setText(text, line.hasWordTiming()
                ? TextView.BufferType.SPANNABLE : TextView.BufferType.NORMAL);
        holder.showWord(position == activeIndex ? activeWord : null);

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
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position);
            return;
        }
        holder.showWord(position == activeIndex ? activeWord : null);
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
        final TextView textLine;
        private final ForegroundColorSpan accent;
        private final UnderlineSpan underline = new UnderlineSpan();

        LineViewHolder(@NonNull View itemView) {
            super(itemView);
            textLine = itemView.findViewById(R.id.tvLine);
            accent = new ForegroundColorSpan(MaterialColors.getColor(
                    itemView, com.google.android.material.R.attr.colorPrimary));
        }

        /** Move the same two spans without replacing text or restarting the line fade. */
        void showWord(@Nullable LyricLine.Word word) {
            if (!(textLine.getText() instanceof Spannable)) {
                return;
            }
            Spannable text = (Spannable) textLine.getText();
            if (word == null) {
                text.removeSpan(accent);
                text.removeSpan(underline);
            } else {
                text.setSpan(accent, word.start, word.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(underline, word.start, word.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }
}
