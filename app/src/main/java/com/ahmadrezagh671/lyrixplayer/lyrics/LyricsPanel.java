package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.LyricsAdapter;
import com.ahmadrezagh671.lyrixplayer.utilities.PlayerUtils;
import com.google.android.material.button.MaterialButton;

import java.util.Locale;

/** Owns the visible lyrics and their single playback-clock callback, never the playback queue. */
public final class LyricsPanel implements LyricsAdapter.Listener {
    private static final long USER_SCROLL_PAUSE_MS = 3000;
    private final RecyclerView list;
    private final LinearLayoutManager layout;
    private final LyricsAdapter adapter = new LyricsAdapter(this);
    private final View practice;
    private final TextView action;
    private final TextView range;
    private final MaterialButton toggle;
    private final Runnable tick = () -> sync(false);
    private Lyrics lyrics;
    private Player player;
    private int activeLine = -1;
    private long lastUserScrollMs;
    private Lyrics.Phrase loop;
    private int pass;

    public LyricsPanel(RecyclerView list, View practice) {
        this.list = list;
        this.practice = practice;
        action = practice.findViewById(R.id.tvPracticeAction);
        range = practice.findViewById(R.id.tvPracticeRange);
        toggle = practice.findViewById(R.id.btnLoopLine);
        toggle.setOnClickListener(v -> {
            if (loop != null) {
                stopLoop();
            } else {
                onLoop(activeLine);
            }
        });
        layout = new LinearLayoutManager(list.getContext());
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        list.setAdapter(adapter);
        // Let the first and last lines reach the center, too.
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int half = (b - t) / 2;
            if (list.getPaddingTop() != half) {
                list.setPadding(0, half, 0, half);
            }
        });
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    lastUserScrollMs = SystemClock.uptimeMillis();
                }
            }
        });
    }

    public void setLyrics(Lyrics value) {
        setPlayer(null);
        lyrics = value;
        adapter.setLyrics(value);
        activeLine = -1;
        lastUserScrollMs = 0;
        layout.scrollToPositionWithOffset(0, 0);
    }

    /** Disconnect when hidden, loading a different source, or leaving the foreground. */
    public void setPlayer(@Nullable Player value) {
        if (player == value) {
            return;
        }
        list.removeCallbacks(tick);
        player = value;
        activeLine = -1;
        loop = null;
        boolean visible = player != null && lyrics != null && lyrics.synced;
        practice.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            list.post(() -> sync(true));
        }
    }

    @Override
    public void onSeek(int index, int word) {
        if (canSeek()) {
            lastUserScrollMs = 0;
            player.seekTo(lyrics.seekTimeMs(index, word));
        }
    }

    @Override
    public void onLoop(int index) {
        if (!canSeek()) {
            return;
        }
        Lyrics.Phrase phrase = lyrics.phraseAt(index, player.getDuration());
        if (phrase == null) {
            Toast.makeText(list.getContext(), R.string.lyrics_loop_unavailable,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (loop != null && loop.startMs == phrase.startMs) {
            stopLoop();
            return;
        }
        loop = phrase;
        pass = 1;
        lastUserScrollMs = 0;
        player.seekTo(phrase.startMs); // Preserve the user's play/pause state.
        sync(true); // A seek to the current position need not emit a discontinuity.
    }

    public void stopLoop() {
        if (loop != null) {
            loop = null;
            updateControls();
            sync(false);
        }
    }

    private boolean canSeek() {
        return player != null && player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM);
    }

    /** A discontinuity outside the phrase is a user seek, not a reason to snap them back. */
    public void sync(boolean jump) {
        list.removeCallbacks(tick);
        if (player == null || lyrics == null || !lyrics.synced) {
            return;
        }
        long now = player.getCurrentPosition();
        boolean wasLooping = loop != null;
        if (loop != null && !loop.contains(now)) {
            if (!jump && player.isPlaying() && now >= loop.endMs && canSeek()) {
                pass++;
                player.seekTo(loop.startMs);
                return; // The position discontinuity reschedules from the actual player clock.
            }
            loop = null;
        }
        Lyrics.Highlight highlight = lyrics.highlightAt(now);
        adapter.setHighlight(highlight);
        long next = highlight.nextChangeMs;
        if (loop != null && (next < 0 || loop.endMs < next)) {
            next = loop.endMs;
        }
        if (player.isPlaying() && next >= 0) {
            double speed = player.getPlaybackParameters().speed;
            long delay = (long) Math.ceil((next - now) / speed);
            list.postDelayed(tick, Math.max(16L, delay));
        }

        // A word change is only a payload update, not a request to scroll.
        boolean sameLine = activeLine == highlight.lineIndex;
        if (!jump && sameLine && wasLooping == (loop != null)) {
            return;
        }
        activeLine = highlight.lineIndex;
        updateControls();
        if (sameLine && activeLine >= 0) {
            return; // No vertical jump on a new loop pass or a tap in the active line.
        }
        if (jump) {
            int index = activeLine;
            layout.scrollToPositionWithOffset(Math.max(0, index), 0);
            list.post(() -> {
                if (player != null && index >= 0 && index == activeLine) {
                    center(index);
                }
            });
        } else if (activeLine >= 0 && SystemClock.uptimeMillis() - lastUserScrollMs >= USER_SCROLL_PAUSE_MS) {
            center(activeLine);
        }
    }

    public void updateControls() {
        if (player == null || lyrics == null || !lyrics.synced) {
            return;
        }
        long duration = player.getDuration();
        if (loop != null && (!canSeek() || (duration > 0 && loop.endMs >= duration))) {
            loop = null;
        }
        Lyrics.Phrase phrase = loop != null ? loop : lyrics.phraseAt(activeLine, duration);
        if (loop != null) {
            action.setText(list.getContext().getString(R.string.lyrics_loop_pass, pass));
        } else {
            boolean timedWords = activeLine >= 0 && lyrics.lines.get(activeLine).hasWordTiming();
            action.setText(timedWords ? R.string.lyrics_tap_word : R.string.lyrics_tap_line);
        }
        if (phrase != null) {
            range.setText(list.getContext().getString(R.string.lyrics_loop_range,
                    time(phrase.startMs), time(phrase.endMs)));
        } else {
            range.setText(R.string.lyrics_line_hint);
        }
        toggle.setEnabled(loop != null || (phrase != null && canSeek()));
        toggle.setText(loop != null ? R.string.lyrics_loop_done : R.string.lyrics_loop_line);
        toggle.setIconResource(loop != null ? R.drawable.ic_close : R.drawable.ic_repeat);
    }

    private static String time(long ms) {
        return String.format(Locale.getDefault(), "%s.%d", PlayerUtils.formatTime(ms), (ms / 100) % 10);
    }

    private void center(int index) {
        LinearSmoothScroller scroller = new LinearSmoothScroller(list.getContext()) {
            @Override
            public int calculateDtToFit(int start, int end, int boxStart, int boxEnd, int snap) {
                return (boxStart + (boxEnd - boxStart) / 2) - (start + (end - start) / 2);
            }

            @Override
            protected float calculateSpeedPerPixel(DisplayMetrics metrics) {
                return 100f / metrics.densityDpi;
            }
        };
        scroller.setTargetPosition(index);
        layout.startSmoothScroll(scroller);
    }
}
