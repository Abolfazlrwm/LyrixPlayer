package com.ahmadrezagh671.lyrixplayer;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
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
                for (UnderlineSpan span : text.getSpans(0, text.length(), UnderlineSpan.class)) {
                    int start = text.getSpanStart(span);
                    int end = text.getSpanEnd(span);
                    assertEquals(1, text.getSpans(start, end, ForegroundColorSpan.class).length);
                    assertNull("Only one highlighted word", found.get());
                    found.set(text.toString().substring(start, end));
                }
            }
        });
        return found.get();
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
                player.setMediaItem(song, 2650L);
                player.prepare();
            }));
            SystemClock.sleep(2400);
            capture("persian");
            assertEquals("دو", currentWord(scenario));
            seek(scenario, 9650L);
            capture("chorus");
            assertEquals("sky", currentWord(scenario));
            seek(scenario, 6700L);
            assertNull(currentWord(scenario));
            seek(scenario, 1650L);
            assertNull(currentWord(scenario));
            seek(scenario, 4100L);
            capture("english");
            assertEquals("Light", currentWord(scenario));
            scenario.onActivity(activity -> PlaybackConnection.get(activity).getPlayer().play());
            long timeout = SystemClock.elapsedRealtime() + 5000;
            boolean advanced = false;
            while (SystemClock.elapsedRealtime() < timeout) {
                SystemClock.sleep(60);
                if ("up".equals(currentWord(scenario)) || "the".equals(currentWord(scenario))) {
                    advanced = true;
                    break;
                }
            }
            assertTrue("Word advanced without seek", advanced);
            scenario.onActivity(activity -> PlaybackConnection.get(activity).getPlayer().pause());
            seek(scenario, 5700L);
            capture("final-word");
            assertEquals("sky", currentWord(scenario));
            scenario.onActivity(activity -> activity.findViewById(R.id.ibLyrics).performClick());
            seek(scenario, 750L);
            scenario.onActivity(activity -> activity.findViewById(R.id.ibLyrics).performClick());
            SystemClock.sleep(1200);
            assertEquals("two", currentWord(scenario));
        }
    }
}
