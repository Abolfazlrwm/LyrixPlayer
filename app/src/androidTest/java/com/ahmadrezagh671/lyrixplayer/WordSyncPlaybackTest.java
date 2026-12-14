package com.ahmadrezagh671.lyrixplayer;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.ahmadrezagh671.lyrixplayer.lyrics.EmbeddedLyricsProvider;
import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsQuery;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsRepository;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/** Opt in only on a disposable emulator: this exercises the real Media3 playback queue. */
@RunWith(AndroidJUnit4.class)
public class WordSyncPlaybackTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();
    private final String mediaId = Long.toString(System.currentTimeMillis());
    private ActivityScenario<PlayerActivity> scenario;
    private float originalVolume;
    private int originalRepeatMode;

    @Test
    public void importSeekAndPracticeWithoutChangingRepeatMode() throws Exception {
        assumeTrue("Use a disposable emulator with lyrixPlayback=true",
                "true".equals(InstrumentationRegistry.getArguments().getString("lyrixPlayback")));
        File audio = File.createTempFile("lyrix", ".flac", context.getCacheDir());
        File lrc = File.createTempFile("lyrix", ".lrc", context.getCacheDir());
        try {
            MediaItem track = importDemo(audio, lrc);
            Intent intent = new Intent(context, PlayerActivity.class)
                    .putExtra(PlayerActivity.EXTRA_SHOW_LYRICS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            scenario = ActivityScenario.launch(intent);
            scenario.onActivity(activity -> PlaybackConnection.get(activity).runWhenReady(player -> {
                originalVolume = player.getVolume();
                originalRepeatMode = player.getRepeatMode();
                player.pause();
                player.setVolume(0);
                player.setMediaItem(track, 2650L);
                player.prepare();
            }));

            expectPosition(2650, "دو");
            await("loop button enabled before the first tap",
                    a -> a.findViewById(R.id.btnLoopLine).isEnabled());
            touch(1, "یک", false);
            expectPosition(2000, "یک");
            touch(1, "سه", false);
            expectPosition(3000, "سه");
            touch(2, "sky", false);
            expectPosition(5500, "sky");

            touch(2, "Light", true);
            expectPosition(4000, "Light");
            expectLoop(true);
            scenario.onActivity(a -> {
                player().setRepeatMode(Player.REPEAT_MODE_ALL);
                player().play();
            });
            await("second pass", a -> a.getString(R.string.lyrics_loop_pass, 2)
                    .contentEquals(((TextView) a.findViewById(R.id.tvPracticeAction)).getText()));
            scenario.onActivity(a -> {
                Player player = player();
                player.pause();
                assertTrue(player.getCurrentPosition() >= 4000 && player.getCurrentPosition() < 6000);
                assertEquals(Player.REPEAT_MODE_ALL, player.getRepeatMode());
                assertEquals(1, player.getMediaItemCount());
                assertEquals(mediaId, player.getCurrentMediaItem().mediaId);
            });

            seek(9650, "sky"); // Seeking outside the loop must not snap us back.
            expectLoop(false);
            click(R.id.btnLoopLine);
            expectLoop(true);
            expectPosition(8000, "Light");
            click(R.id.btnLoopLine);
            expectLoop(false);
            seek(6700, null);  // Ordinary LRC.
            seek(1650, null);  // Silence after an explicit end marker.
            seek(10500, null); // Instrumental gap.
            await("no loop on a gap", a -> !a.findViewById(R.id.btnLoopLine).isEnabled());

            seek(4100, "Light");
            click(R.id.btnLoopLine);
            expectLoop(true);
            click(R.id.ibLyrics);
            await("practice controls hidden", a -> !a.findViewById(R.id.lyricPractice).isShown());
            scenario.onActivity(a -> player().seekTo(750));
            click(R.id.ibLyrics);
            expectLoop(false);
            expectPosition(750, "two");
        } finally {
            if (scenario != null) {
                scenario.close();
            }
            instrumentation.runOnMainSync(() -> {
                Player player = player();
                if (player != null && player.getCurrentMediaItem() != null
                        && mediaId.equals(player.getCurrentMediaItem().mediaId)) {
                    player.pause();
                    player.setRepeatMode(originalRepeatMode);
                    player.setVolume(originalVolume);
                    player.clearMediaItems();
                }
                LyricsRepository.get(context).forget(mediaId);
            });
            audio.delete();
            lrc.delete();
        }
    }

    /** Exercise both local input paths without network access or a second copy of the timestamps. */
    private MediaItem importDemo(File audio, File lrc) throws Exception {
        try (InputStream input = instrumentation.getContext().getAssets().open("lyrix-demo.flac");
             FileOutputStream output = new FileOutputStream(audio)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) > 0) {
                output.write(buffer, 0, count);
            }
        }
        Uri uri = Uri.fromFile(audio);
        LyricsQuery query = new LyricsQuery("Light Up the Sky", "Lyrix • Word sync demo", 12000, uri);
        String raw = new EmbeddedLyricsProvider(context).fetch(query);
        assertNotNull(raw);
        try (FileOutputStream output = new FileOutputStream(lrc)) {
            output.write(raw.getBytes(StandardCharsets.UTF_8));
        }
        CountDownLatch imported = new CountDownLatch(1);
        AtomicReference<Lyrics> result = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> LyricsRepository.get(context).importFile(
                mediaId, query, Uri.fromFile(lrc), (lyrics, error) -> {
                    result.set(lyrics);
                    imported.countDown();
                }));
        assertTrue("Import timed out", imported.await(10, TimeUnit.SECONDS));
        assertNotNull(result.get());
        return new MediaItem.Builder()
                .setMediaId(mediaId)
                .setUri(uri)
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(query.title)
                        .setArtist(query.artist).setDurationMs(query.durationMs).build())
                .build();
    }

    private Player player() {
        return PlaybackConnection.get(context).getPlayer();
    }

    private void await(String expected, Predicate<PlayerActivity> ready) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        AtomicBoolean matched = new AtomicBoolean();
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity(a -> matched.set(ready.test(a)));
            if (matched.get()) {
                return;
            }
            SystemClock.sleep(40);
        }
        fail("Timed out waiting for " + expected);
    }

    private void click(int id) {
        await("enabled control", a -> a.findViewById(id).isEnabled());
        scenario.onActivity(a -> a.findViewById(id).performClick());
    }

    private void seek(long position, String word) {
        scenario.onActivity(a -> player().seekTo(position));
        expectPosition(position, word);
    }

    private void expectPosition(long target, String word) {
        await("paused position " + target + " and word " + word, activity -> {
            Player player = player();
            RecyclerView list = activity.findViewById(R.id.rvLyrics);
            return player != null && player.getPlaybackState() == Player.STATE_READY
                    && !player.getPlayWhenReady() && Math.abs(player.getCurrentPosition() - target) <= 20
                    && list.isShown() && !list.hasPendingAdapterUpdates()
                    && list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE
                    && Objects.equals(word, currentWord(list));
        });
    }

    private void expectLoop(boolean active) {
        int label = active ? R.string.lyrics_loop_done : R.string.lyrics_loop_line;
        await("loop active: " + active, a -> {
            TextView button = a.findViewById(R.id.btnLoopLine);
            return button.isShown() && a.getString(label).contentEquals(button.getText());
        });
    }

    private String currentWord(RecyclerView list) {
        String found = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            TextView row = list.getChildAt(i).findViewById(R.id.tvLine);
            if (!(row.getText() instanceof Spanned)) {
                continue;
            }
            Spanned text = (Spanned) row.getText();
            for (ForegroundColorSpan span : text.getSpans(0, text.length(), ForegroundColorSpan.class)) {
                assertNull("Only one highlighted word", found);
                found = text.toString().substring(text.getSpanStart(span), text.getSpanEnd(span));
            }
        }
        return found;
    }

    private void touch(int position, String word, boolean hold) {
        float[] screen = new float[2];
        scenario.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.rvLyrics);
            RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
            assertNotNull(holder);
            TextView text = holder.itemView.findViewById(R.id.tvLine);
            int[] location = new int[2];
            text.getLocationOnScreen(location);
            int start = text.getText().toString().indexOf(word);
            assertTrue(start >= 0);
            Layout layout = text.getLayout();
            int row = layout.getLineForOffset(start);
            screen[0] = location[0] + text.getTotalPaddingLeft() +
                    (layout.getPrimaryHorizontal(start) + layout.getPrimaryHorizontal(start + word.length())) / 2;
            screen[1] = location[1] + text.getTotalPaddingTop() +
                    (layout.getLineTop(row) + layout.getLineBottom(row)) / 2f;
        });
        long now = SystemClock.uptimeMillis();
        pointer(now, MotionEvent.ACTION_DOWN, screen);
        SystemClock.sleep(hold ? ViewConfiguration.getLongPressTimeout() + 220 : 70);
        pointer(now, MotionEvent.ACTION_UP, screen);
        instrumentation.waitForIdleSync();
    }

    private void pointer(long now, int action, float[] screen) {
        MotionEvent event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, screen[0], screen[1], 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            instrumentation.sendPointerSync(event);
        } finally {
            event.recycle();
        }
    }
}
