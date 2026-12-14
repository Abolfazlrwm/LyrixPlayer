package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Region;
import android.text.Layout;
import android.text.Spannable;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.google.android.material.color.MaterialColors;

/** Draw and hit-test using the same shaped text, including wrapped and right-to-left runs. */
public final class LyricTextView extends AppCompatTextView {
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path selection = new Path();
    private final Region bounds = new Region();
    private final Region hit = new Region();
    private final ForegroundColorSpan foreground;
    private LyricLine line;
    private LyricLine.Word current;
    private int touchedWord = -1;

    public LyricTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        background.setColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary));
        background.setPathEffect(new CornerPathEffect(7 * dp));
        background.setStyle(Paint.Style.FILL_AND_STROKE);
        background.setStrokeWidth(2 * dp);
        foreground = new ForegroundColorSpan(MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorOnPrimary));
    }

    public void bind(LyricLine line) {
        this.line = line;
        current = null;
        touchedWord = -1;
        String text = line.text.isEmpty() && line.timeMs >= 0 ? "\u266A" : line.text;
        setText(text, line.hasWordTiming() ? BufferType.SPANNABLE : BufferType.NORMAL);
    }

    public void showWord(@Nullable LyricLine.Word word) {
        if (word == current) {
            return;
        }
        current = word;
        Spannable text = (Spannable) getText();
        if (word == null) {
            text.removeSpan(foreground);
        } else {
            text.setSpan(foreground, word.start, word.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (current != null && getLayout() != null) {
            getLayout().getSelectionPath(current.start, current.end, selection);
            int save = canvas.save();
            canvas.translate(getTotalPaddingLeft(), getTotalPaddingTop());
            canvas.drawPath(selection, background);
            canvas.restoreToCount(save);
        }
        super.onDraw(canvas);
    }

    /** Only touch supplies a word. Keyboard and accessibility clicks still seek to the line. */
    public int touchedWordIndex() {
        return touchedWord;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Let Android decide whether this gesture is a click, long press or a scroll.
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchedWord = wordAt(event.getX(), event.getY());
        } else if (action == MotionEvent.ACTION_CANCEL) {
            touchedWord = -1;
        }
        boolean handled = super.onTouchEvent(event);
        if (action == MotionEvent.ACTION_UP) {
            // View can post performClick() to the UI queue. Clear after, not before, that click.
            post(() -> touchedWord = -1);
        }
        return handled;
    }

    @Override
    public boolean performClick() {
        boolean handled = super.performClick();
        touchedWord = -1;
        return handled;
    }

    private int wordAt(float x, float y) {
        Layout layout = getLayout();
        if (layout == null || line == null || !line.hasWordTiming()) {
            return -1;
        }
        int px = (int) (x + getScrollX() - getTotalPaddingLeft());
        int py = (int) (y + getScrollY() - getTotalPaddingTop());
        bounds.set(0, 0, layout.getWidth(), layout.getHeight());
        if (!bounds.contains(px, py)) {
            return -1;
        }
        // getOffsetForHorizontal gives a caret, not a glyph: the right half of the last
        // character can resolve to whitespace. Test the actual selection geometry instead.
        int row = layout.getLineForVertical(py);
        int first = layout.getLineStart(row);
        int last = layout.getLineEnd(row);
        for (int i = 0; i < line.words.size(); i++) {
            LyricLine.Word word = line.words.get(i);
            if (word.end <= first || word.start >= last) {
                continue;
            }
            layout.getSelectionPath(word.start, word.end, selection);
            if (hit.setPath(selection, bounds) && hit.contains(px, py)) {
                return i;
            }
        }
        return -1;
    }
}
