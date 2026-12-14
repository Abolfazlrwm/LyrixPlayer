package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.os.SystemClock;
import android.text.Layout;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.ahmadrezagh671.lyrixplayer.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

/** Use Android's actual text layout instead of assuming character widths or a reading direction. */
@RunWith(AndroidJUnit4.class)
public class LyricTextViewTest {

    @Test
    public void persianReadingOrderDoesNotReverseTheSeekTarget() {
        checkTouch("[00:00]یک <00:01>دو <00:02>سه", "یک", 0, false);
    }

    @Test
    public void tapsOnAWrappedLineIncludeVerticalPadding() {
        checkTouch("[00:00]One two three four five six seven <00:02>sky", "sky", 1, true);
    }

    @Test
    public void rowPaddingSeeksToTheLineNotTheNearestWord() {
        checkTouch("[00:00]Light <00:01>up", null, -1, false);
    }

    private static void checkTouch(String raw, String target, int expectedWord, boolean wrapped) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ContextThemeWrapper context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    R.style.Theme_LyrixPlayer);
            LyricTextView row = (LyricTextView) LayoutInflater.from(context)
                    .inflate(R.layout.rv_item_lyric_line, null);
            Lyrics lyrics = LrcParser.parse(raw);
            assertNotNull(lyrics);
            row.bind(lyrics.lines.get(0));
            row.setClickable(true);
            int width = (int) (260 * context.getResources().getDisplayMetrics().density);
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, width, row.getMeasuredHeight());

            Layout layout = row.getLayout();
            int start = target == null ? 0 : row.getText().toString().indexOf(target);
            int line = layout.getLineForOffset(start);
            if (wrapped) {
                assertTrue(line > 0);
            }
            float x = target == null ? 1 : row.getTotalPaddingLeft() +
                    (layout.getPrimaryHorizontal(start) + layout.getPrimaryHorizontal(start + target.length())) / 2;
            float y = row.getTotalPaddingTop() + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f;
            touch(row, MotionEvent.ACTION_DOWN, x, y);
            assertEquals(expectedWord, row.touchedWordIndex());
            touch(row, MotionEvent.ACTION_CANCEL, x, y);
            assertEquals(-1, row.touchedWordIndex());
        });
    }

    private static void touch(View row, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        try {
            row.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }
}
