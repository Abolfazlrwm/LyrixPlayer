package com.ahmadrezagh671.lyrixplayer.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;

import com.ahmadrezagh671.lyrixplayer.MainActivity;
import com.ahmadrezagh671.lyrixplayer.PlayerActivity;
import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackStateStore;
import com.bumptech.glide.Glide;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home screen widget: faded cover on a dark background, title / artist, previous - play/pause -
 * next, shuffle, repeat and a lyrics shortcut.
 * <p>
 * The widget never talks to the player. It draws what PlaybackStateStore holds, and
 * PlaybackService calls {@link #refresh} whenever that changes. Button taps go to
 * {@link WidgetActionReceiver}.
 */
public class PlayerWidgetProvider extends AppWidgetProvider {

    private static final int COLOR_BASE = 0xFF16161A;
    private static final int COLOR_ACTIVE = 0xFFFFFFFF;
    private static final int COLOR_INACTIVE = 0xFF7D7D85;
    private static final int COLOR_ON_PLAY_BUTTON = 0xFF16161A;
    private static final float CORNER_DP = 24f;
    /** Cover opacity over the dark background. */
    private static final int COVER_ALPHA = 128; // 50 %
    /** Below this height the widget is one row: use the compact layout. */
    private static final int COMPACT_BELOW_HEIGHT_DP = 90;
    /** One-row widget: below these widths the less important buttons are hidden. */
    private static final int HIDE_SHUFFLE_REPEAT_BELOW_WIDTH_DP = 300;
    private static final int HIDE_LYRICS_BELOW_WIDTH_DP = 220;
    private static final int MAX_BITMAP_SIDE_PX = 800; // RemoteViews has a memory limit

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    // the last background is reused while only play / shuffle / repeat change
    private static String cachedKey;
    private static Bitmap cachedBackground;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        // after a reboot / when added: the saved "playing" can be stale, so double check it
        refresh(context, true);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int appWidgetId, Bundle newOptions) {
        refresh(context, false); // resized: redraw the background for the new size
    }

    /** Redraws every widget on the home screen. Safe to call from any thread. */
    public static void refresh(@NonNull Context context, boolean verifyPlaying) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                doRefresh(app, verifyPlaying);
            } catch (Exception ignored) {
                // a widget must never crash the app
            }
        });
    }

    private static void doRefresh(Context context, boolean verifyPlaying) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, PlayerWidgetProvider.class));
        if (ids.length == 0) {
            return;
        }

        PlaybackStateStore.NowPlaying now = new PlaybackStateStore(context).loadNowPlaying();
        boolean playing = now.playing;
        if (verifyPlaying && playing) {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            playing = audio != null && audio.isMusicActive();
        }

        boolean landscape = context.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;

        for (int id : ids) {
            // The launcher reports two sizes: MIN_* is the widget's size with the phone upright,
            // MAX_* its size when the phone is on its side. Use the one that matches right now.
            Bundle options = manager.getAppWidgetOptions(id);
            int widthDp = options.getInt(landscape
                    ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                    : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int heightDp = options.getInt(landscape
                    ? AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                    : AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            if (widthDp <= 0) { // the launcher didn't say: fall back to the other value, then to the default size
                widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
            }
            if (heightDp <= 0) {
                heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
            }

            boolean compact = heightDp < COMPACT_BELOW_HEIGHT_DP;
            RemoteViews views = new RemoteViews(context.getPackageName(),
                    compact ? R.layout.widget_player_compact : R.layout.widget_player);
            if (compact) {
                int shuffleRepeat = widthDp >= HIDE_SHUFFLE_REPEAT_BELOW_WIDTH_DP ? View.VISIBLE : View.GONE;
                views.setViewVisibility(R.id.ibWidgetShuffle, shuffleRepeat);
                views.setViewVisibility(R.id.ibWidgetRepeat, shuffleRepeat);
                views.setViewVisibility(R.id.ibWidgetLyrics,
                        widthDp >= HIDE_LYRICS_BELOW_WIDTH_DP ? View.VISIBLE : View.GONE);
            }
            views.setImageViewBitmap(R.id.ivWidgetBackground,
                    background(context, now.artUri, widthDp, heightDp));

            String title = now.hasSong
                    ? (TextUtils.isEmpty(now.title) ? context.getString(R.string.unknown_title) : now.title)
                    : context.getString(R.string.widget_nothing_playing);
            String artist = !now.hasSong ? ""
                    : (TextUtils.isEmpty(now.artist) || "<unknown>".equals(now.artist)
                    ? context.getString(R.string.unknown_artist) : now.artist);
            views.setTextViewText(R.id.tvWidgetTitle, title);
            views.setTextViewText(R.id.tvWidgetArtist, artist);

            // play / pause (dark icon on the white circle)
            views.setImageViewResource(R.id.ibWidgetPlayPause,
                    playing ? R.drawable.ic_pause : R.drawable.ic_play);
            views.setContentDescription(R.id.ibWidgetPlayPause,
                    context.getString(playing ? R.string.cd_pause : R.string.cd_play));
            tint(views, R.id.ibWidgetPlayPause, COLOR_ON_PLAY_BUTTON);

            tint(views, R.id.ibWidgetPrevious, COLOR_ACTIVE);
            tint(views, R.id.ibWidgetNext, COLOR_ACTIVE);
            tint(views, R.id.ibWidgetLyrics, COLOR_ACTIVE);

            // shuffle / repeat: bright when on, dim when off
            tint(views, R.id.ibWidgetShuffle, now.shuffle ? COLOR_ACTIVE : COLOR_INACTIVE);
            views.setImageViewResource(R.id.ibWidgetRepeat,
                    now.repeatMode == Player.REPEAT_MODE_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
            tint(views, R.id.ibWidgetRepeat,
                    now.repeatMode == Player.REPEAT_MODE_OFF ? COLOR_INACTIVE : COLOR_ACTIVE);

            if (now.hasSong) {
                action(context, views, R.id.ibWidgetPlayPause, WidgetActionReceiver.ACTION_PLAY_PAUSE);
                action(context, views, R.id.ibWidgetPrevious, WidgetActionReceiver.ACTION_PREVIOUS);
                action(context, views, R.id.ibWidgetNext, WidgetActionReceiver.ACTION_NEXT);
                action(context, views, R.id.ibWidgetShuffle, WidgetActionReceiver.ACTION_SHUFFLE);
                action(context, views, R.id.ibWidgetRepeat, WidgetActionReceiver.ACTION_REPEAT);
                views.setOnClickPendingIntent(R.id.ibWidgetLyrics, openPlayer(context, true));
                views.setOnClickPendingIntent(R.id.layoutWidgetInfo, openPlayer(context, false));
            } else {
                // nothing to control yet: every tap just opens the app
                PendingIntent openApp = openMain(context);
                for (int button : new int[]{R.id.ibWidgetPlayPause, R.id.ibWidgetPrevious, R.id.ibWidgetNext,
                        R.id.ibWidgetShuffle, R.id.ibWidgetRepeat, R.id.ibWidgetLyrics, R.id.layoutWidgetInfo}) {
                    views.setOnClickPendingIntent(button, openApp);
                }
            }
            views.setOnClickPendingIntent(R.id.layoutWidgetRoot,
                    now.hasSong ? openPlayer(context, false) : openMain(context));

            manager.updateAppWidget(id, views);
        }
    }

    private static void tint(RemoteViews views, @IdRes int viewId, int color) {
        views.setInt(viewId, "setColorFilter", color);
    }

    private static void action(Context context, RemoteViews views, @IdRes int viewId, String action) {
        Intent intent = new Intent(context, WidgetActionReceiver.class).setAction(action);
        views.setOnClickPendingIntent(viewId, PendingIntent.getBroadcast(
                context, action.hashCode(), intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private static PendingIntent openPlayer(Context context, boolean showLyrics) {
        Intent intent = new Intent(context, PlayerActivity.class)
                .putExtra(PlayerActivity.EXTRA_SHOW_LYRICS, showLyrics)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, showLyrics ? 101 : 100, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent openMain(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 102, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // Background: dark base + cover at 50 % + a darker fade towards the buttons, rounded corners
    private static synchronized Bitmap background(Context context, String artUri, int widthDp, int heightDp) {
        String key = artUri + "|" + widthDp + "x" + heightDp;
        if (key.equals(cachedKey) && cachedBackground != null) {
            return cachedBackground;
        }

        float density = context.getResources().getDisplayMetrics().density;
        float scale = Math.min(1f, MAX_BITMAP_SIDE_PX / (Math.max(widthDp, heightDp) * density));
        int w = Math.max(1, Math.round(widthDp * density * scale));
        int h = Math.max(1, Math.round(heightDp * density * scale));
        float radius = Math.min(CORNER_DP * density * scale, h / 2f); // a 1-row widget gets a pill shape

        Bitmap cover = loadCover(context, artUri, Math.max(w, h));

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 1. dark rounded base
        paint.setColor(COLOR_BASE);
        canvas.drawRoundRect(new RectF(0, 0, w, h), radius, radius, paint);

        // from here on only paint inside the rounded base (keeps the corners clean)
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));

        // 2. cover, center-cropped, half opacity
        if (cover != null) {
            float coverRatio = (float) cover.getWidth() / cover.getHeight();
            float targetRatio = (float) w / h;
            Rect src;
            if (coverRatio > targetRatio) {
                int cropW = Math.round(cover.getHeight() * targetRatio);
                int left = (cover.getWidth() - cropW) / 2;
                src = new Rect(left, 0, left + cropW, cover.getHeight());
            } else {
                int cropH = Math.round(cover.getWidth() / targetRatio);
                int top = (cover.getHeight() - cropH) / 2;
                src = new Rect(0, top, cover.getWidth(), top + cropH);
            }
            paint.setAlpha(COVER_ALPHA);
            canvas.drawBitmap(cover, src, new Rect(0, 0, w, h), paint);
            paint.setAlpha(255);
        }

        // 3. fade: light at the top, darker at the bottom so the buttons stay readable
        paint.setShader(new LinearGradient(0, 0, 0, h, 0x33000000, 0xCC000000, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);

        cachedKey = key;
        cachedBackground = out;
        return out;
    }

    @Nullable
    private static Bitmap loadCover(Context context, String artUri, int sidePx) {
        if (TextUtils.isEmpty(artUri)) {
            return null;
        }
        try {
            return Glide.with(context)
                    .asBitmap()
                    .load(Uri.parse(artUri))
                    .override(sidePx, sidePx)
                    .submit()
                    .get();
        } catch (Exception e) {
            return null; // song has no cover
        }
    }
}
