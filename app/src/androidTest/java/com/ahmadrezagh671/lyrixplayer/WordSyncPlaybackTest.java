package com.ahmadrezagh671.lyrixplayer;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.Layout;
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

import com.ahmadrezagh671.lyrixplayer.lyrics.Lyrics;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsQuery;
import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsRepository;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/** End-to-end check for the disposable API 34 emulator, using only generated media. */
@RunWith(AndroidJUnit4.class)
public class WordSyncPlaybackTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();
    private final String title = "Light Up the Sky";
    private final String artist = "Lyrix • Word sync demo";
    private final String id = "679001234";
    private final long length = 12000L;

    private Uri asset(String name) throws IOException {
        File target = new File(context.getCacheDir(), name);
        try (InputStream input = instrumentation.getContext().getAssets().open(name);
             FileOutputStream output = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) > 0) {
                output.write(buffer, 0, count);
            }
        }
        return Uri.fromFile(target);
    }

    private void capture(String name) throws IOException {
        instrumentation.waitForIdleSync();
        Bitmap bitmap = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(bitmap);
        File path = new File(context.getExternalFilesDir(null), name + ".png");
        try (FileOutputStream output = new FileOutputStream(path)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        }
        bitmap.recycle();
    }

    private String currentWord(ActivityScenario<PlayerActivity> scenario) {
        AtomicReference<String> found = new AtomicReference<>();
        scenario.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.rvLyrics);
            for (int index = 0; index < list.getChildCount(); index++) {
                TextView row = list.getChildAt(index).findViewById(R.id.tvLine);
                if (!(row.getText() instanceof Spanned)) {
                    continue;
                }
                Spanned text = (Spanned) row.getText();
                for (ForegroundColorSpan span : text.getSpans(0, text.length(), ForegroundColorSpan.class)) {
                    int start = text.getSpanStart(span);
                    int end = text.getSpanEnd(span);
                    assertNull("Only one highlighted word", found.get());
                    found.set(text.toString().substring(start, end));
                }
            }
        });
        return found.get();
    }

    private void touch(ActivityScenario<PlayerActivity> scenario, int position, String word, boolean hold) {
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
        SystemClock.sleep(600);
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

    private void assertPosition(ActivityScenario<PlayerActivity> scenario, long target) {
        scenario.onActivity(activity -> {
            Player player = PlaybackConnection.get(activity).getPlayer();
            assertFalse(player.isPlaying());
            assertEquals(target, player.getCurrentPosition(), 20);
        });
    }

    private void assertLoop(ActivityScenario<PlayerActivity> scenario, boolean active) {
        scenario.onActivity(activity -> {
            TextView toggle = activity.findViewById(R.id.btnLoopLine);
            assertEquals(activity.getString(active ? R.string.lyrics_loop_done : R.string.lyrics_loop_line),
                    toggle.getText().toString());
        });
    }

    private void filmLoop() throws IOException {
        long start = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - start < 4800L) {
            long time = SystemClock.elapsedRealtime() - start;
            Bitmap screenshot = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(screenshot);
            Bitmap small = Bitmap.createScaledBitmap(screenshot, 450, 950, true);
            File frame = new File(context.getExternalFilesDir(null), String.format(Locale.US, "loop-%05d.png", time));
            try (FileOutputStream output = new FileOutputStream(frame)) {
                small.compress(Bitmap.CompressFormat.PNG, 100, output);
            }
            screenshot.recycle();
            small.recycle();
            SystemClock.sleep(50);
        }
    }

    private void seek(ActivityScenario<PlayerActivity> scenario, long position) {
        scenario.onActivity(activity -> PlaybackConnection.get(activity).getPlayer().seekTo(position));
        SystemClock.sleep(900);
    }

    @Test
    public void importSeekAndPlay() throws Exception {
        Uri audio = asset("demo.wav");
        Uri file = asset("karaoke.lrc");
        CountDownLatch imported = new CountDownLatch(1);
        AtomicReference<Lyrics> result = new AtomicReference<>();
        LyricsQuery query = new LyricsQuery(title, artist, length, audio);
        instrumentation.runOnMainSync(() -> LyricsRepository.get(context).importFile(
                id, query, file, (lyrics, error) -> {
                    result.set(lyrics);
                    imported.countDown();
                }));
        assertTrue(imported.await(10, TimeUnit.SECONDS));
        assertNotNull(result.get());
        Intent intent = new Intent(context, PlayerActivity.class)
                .putExtra(PlayerActivity.EXTRA_SHOW_LYRICS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityScenario<PlayerActivity> scenario = ActivityScenario.launch(intent)) {
            MediaItem song = new MediaItem.Builder()
                    .setMediaId(id)
                    .setUri(audio)
                    .setRequestMetadata(new MediaItem.RequestMetadata.Builder().setMediaUri(audio).build())
                    .setMediaMetadata(new MediaMetadata.Builder()
                            .setTitle(title).setArtist(artist).setDurationMs(length).build())
                    .build();
            scenario.onActivity(activity -> PlaybackConnection.get(activity).runWhenReady(player -> {
                player.addListener(new Player.Listener() {
                    @Override
                    public void onPlayWhenReadyChanged(boolean ready, int reason) {
                        android.util.Log.i("PracticeCheck", "playWhenReady=" + ready + " reason=" + reason
                                + " position=" + player.getCurrentPosition());
                    }

                    @Override
                    public void onPlayerError(androidx.media3.common.PlaybackException error) {
                        android.util.Log.e("PracticeCheck", "Playback error", error);
                    }
                });
                player.setMediaItem(song, 2650L);
                player.prepare();
            }));
            SystemClock.sleep(2400);
            capture("persian");
            scenario.onActivity(activity -> {
                View toggle = activity.findViewById(R.id.btnLoopLine);
                assertTrue("Loop line available before any input", toggle.isEnabled());
            });
            assertEquals("دو", currentWord(scenario));
            touch(scenario, 1, "یک", false);
            capture("first");
            assertPosition(scenario, 2000L);
            assertEquals("یک", currentWord(scenario));
            touch(scenario, 1, "سه", false);
            assertPosition(scenario, 3000L);
            assertEquals("سه", currentWord(scenario));
            touch(scenario, 2, "sky", false);
            capture("tapped");
            assertPosition(scenario, 5500L);
            assertEquals("sky", currentWord(scenario));
            touch(scenario, 2, "Light", true);
            capture("holding");
            assertLoop(scenario, true);
            assertPosition(scenario, 4000L);
            assertEquals("Light", currentWord(scenario));
            scenario.onActivity(activity -> {
                Player player = PlaybackConnection.get(activity).getPlayer();
                player.setRepeatMode(Player.REPEAT_MODE_ALL);
                player.play();
            });
            filmLoop();
            capture("playing");
            scenario.onActivity(activity -> {
                Player player = PlaybackConnection.get(activity).getPlayer();
                player.pause();
                TextView label = activity.findViewById(R.id.tvPracticeAction);
                String message = label.getText().toString();
                assertTrue(message, message.contains("Pass 2") || message.contains("Pass 3"));
                assertEquals(Player.REPEAT_MODE_ALL, player.getRepeatMode());
                assertEquals(1, player.getMediaItemCount());
                assertTrue(player.getCurrentPosition() >= 4000 && player.getCurrentPosition() < 6000);
                player.setRepeatMode(Player.REPEAT_MODE_OFF);
            });
            assertLoop(scenario, true);
            seek(scenario, 9650L);
            assertLoop(scenario, false);
            capture("chorus");
            assertEquals("sky", currentWord(scenario));
            scenario.onActivity(activity -> activity.findViewById(R.id.btnLoopLine).performClick());
            SystemClock.sleep(400);
            assertLoop(scenario, true);
            assertPosition(scenario, 8000L);
            scenario.onActivity(activity -> activity.findViewById(R.id.btnLoopLine).performClick());
            assertLoop(scenario, false);
            seek(scenario, 6700L);
            assertNull(currentWord(scenario));
            seek(scenario, 1650L);
            assertNull(currentWord(scenario));
            seek(scenario, 10500L);
            scenario.onActivity(activity -> {
                View toggle = activity.findViewById(R.id.btnLoopLine);
                assertFalse("Do not loop instrumental gaps", toggle.isEnabled());
            });
            seek(scenario, 4100L);
            scenario.onActivity(activity -> activity.findViewById(R.id.btnLoopLine).performClick());
            SystemClock.sleep(400);
            assertLoop(scenario, true);
            scenario.onActivity(activity -> activity.findViewById(R.id.ibLyrics).performClick());
            scenario.onActivity(activity -> {
                View bar = activity.findViewById(R.id.lyricPractice);
                assertEquals(View.GONE, bar.getVisibility());
            });
            seek(scenario, 750L);
            scenario.onActivity(activity -> activity.findViewById(R.id.ibLyrics).performClick());
            SystemClock.sleep(1000);
            assertLoop(scenario, false);
            assertEquals("two", currentWord(scenario));
        }
    }
}
