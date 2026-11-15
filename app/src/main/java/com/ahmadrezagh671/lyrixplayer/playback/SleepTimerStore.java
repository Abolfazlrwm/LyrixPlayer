package com.ahmadrezagh671.lyrixplayer.playback;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.R;

import java.util.Locale;

/**
 * The sleep timer setting. The screens write it, PlaybackService (SleepTimerController) watches it
 * and does the pausing, so the timer keeps working while the app is closed.
 * <p>
 * Times are wall-clock (System.currentTimeMillis) so they stay valid if the service is restarted.
 */
public final class SleepTimerStore {

    public static final int MODE_NONE = 0;
    /** Pause when the end time is reached. */
    public static final int MODE_TIME = 1;
    /** Pause when the current song ends. */
    public static final int MODE_END_OF_TRACK = 2;

    private static final String PREFS = "lyrix_sleep_timer";
    private static final String KEY_MODE = "mode";
    private static final String KEY_END_AT = "end_at_millis";

    private final SharedPreferences prefs;

    public SleepTimerStore(@NonNull Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void startTimer(long durationMs) {
        prefs.edit()
                .putInt(KEY_MODE, MODE_TIME)
                .putLong(KEY_END_AT, System.currentTimeMillis() + durationMs)
                .apply();
    }

    public void startEndOfTrack() {
        prefs.edit()
                .putInt(KEY_MODE, MODE_END_OF_TRACK)
                .putLong(KEY_END_AT, 0)
                .apply();
    }

    public void cancel() {
        prefs.edit()
                .putInt(KEY_MODE, MODE_NONE)
                .putLong(KEY_END_AT, 0)
                .apply();
    }

    /** The saved mode, even if a time timer has already run out. */
    public int getMode() {
        return prefs.getInt(KEY_MODE, MODE_NONE);
    }

    /** Time left of a MODE_TIME timer (0 if none / finished). */
    public long remainingMs() {
        if (getMode() != MODE_TIME) {
            return 0;
        }
        return Math.max(0, prefs.getLong(KEY_END_AT, 0) - System.currentTimeMillis());
    }

    public boolean isActive() {
        int mode = getMode();
        return mode == MODE_END_OF_TRACK || (mode == MODE_TIME && remainingMs() > 0);
    }

    public void registerListener(@NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener);
    }

    public void unregisterListener(@NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    /** "Pauses in 14:32" / "Pauses at the end of this song", or null when no timer is active. */
    @Nullable
    public String statusText(@NonNull Context context) {
        if (!isActive()) {
            return null;
        }
        if (getMode() == MODE_END_OF_TRACK) {
            return context.getString(R.string.sleep_timer_pauses_end_of_song);
        }
        return context.getString(R.string.sleep_timer_pauses_in, formatDuration(remainingMs()));
    }

    /** 754000 -> "12:34", 4000000 -> "1:06:40". Rounds up so it never shows 0:00 while still running. */
    @NonNull
    public static String formatDuration(long ms) {
        long totalSeconds = (ms + 999) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }
}
