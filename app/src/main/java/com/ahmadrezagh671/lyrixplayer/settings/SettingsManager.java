package com.ahmadrezagh671.lyrixplayer.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.lyrics.LyricsSource;
import com.ahmadrezagh671.lyrixplayer.models.AlbumSortOption;
import com.ahmadrezagh671.lyrixplayer.models.ArtistSortOption;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;

import java.util.ArrayList;
import java.util.List;

/** App settings, stored in SharedPreferences. Add new settings here. */
public final class SettingsManager {

    private static final String PREFS = "lyrix_prefs";
    private static final String KEY_LYRICS_SOURCE_ORDER = "lyrics_source_order";
    private static final String KEY_ONLY_MUSIC = "only_music";
    private static final String KEY_WEAK_NETWORK = "weak_network_mode";
    private static final String KEY_LAST_TAB = "last_tab";
    private static final String KEY_LAST_FOLDER = "last_folder_path";
    private static final String KEY_FOLDER_SORT_OPTION = "folder_sort_option";
    private static final String KEY_FOLDER_SORT_ASCENDING = "folder_sort_ascending";
    private static final String KEY_FOLDER_PLAY_SUBFOLDERS = "folder_play_subfolders";
    private static final String KEY_ARTIST_SORT_OPTION = "artist_sort_option";
    private static final String KEY_ARTIST_SORT_ASCENDING = "artist_sort_ascending";
    private static final String KEY_ARTIST_SONGS_SORT_OPTION = "artist_songs_sort_option";
    private static final String KEY_ARTIST_SONGS_SORT_ASCENDING = "artist_songs_sort_ascending";
    private static final String KEY_ALBUM_SORT_OPTION = "album_sort_option";
    private static final String KEY_ALBUM_SORT_ASCENDING = "album_sort_ascending";
    private static final String KEY_ALBUM_SONGS_SORT_OPTION = "album_songs_sort_option";
    private static final String KEY_ALBUM_SONGS_SORT_ASCENDING = "album_songs_sort_ascending";
    private static final String KEY_SORT_OPTION = "sort_option";
    private static final String KEY_SORT_ASCENDING = "sort_ascending";

    private static SettingsManager instance;

    public static synchronized SettingsManager get(@NonNull Context context) {
        if (instance == null) {
            instance = new SettingsManager(context.getApplicationContext());
        }
        return instance;
    }

    private final SharedPreferences prefs;

    private SettingsManager(Context appContext) {
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Lyrics sources in the order they are tried (first = highest priority).
     * Always contains every known source exactly once, even if the saved value is old or damaged.
     */
    @NonNull
    public List<String> getLyricsSourceOrder() {
        List<String> order = new ArrayList<>();
        String saved = prefs.getString(KEY_LYRICS_SOURCE_ORDER, "");
        for (String id : saved.split(",")) {
            id = id.trim();
            if (LyricsSource.ORDERABLE.contains(id) && !order.contains(id)) {
                order.add(id);
            }
        }
        // sources added in a later app version go to the end
        for (String id : LyricsSource.ORDERABLE) {
            if (!order.contains(id)) {
                order.add(id);
            }
        }
        return order;
    }

    public void setLyricsSourceOrder(@NonNull List<String> order) {
        prefs.edit().putString(KEY_LYRICS_SOURCE_ORDER, TextUtils.join(",", order)).apply();
    }

    /**
     * true = the library only lists files MediaStore marks as music (no voice recordings, podcasts,
     * audiobooks...). Default false: every audio file except ringtones / notifications / alarms.
     */
    public boolean isOnlyMusic() {
        return prefs.getBoolean(KEY_ONLY_MUSIC, false);
    }

    public void setOnlyMusic(boolean enabled) {
        prefs.edit().putBoolean(KEY_ONLY_MUSIC, enabled).apply();
    }

    /** Longer timeouts for online lyrics requests (slow or unstable connection). */
    public boolean isWeakNetworkMode() {
        return prefs.getBoolean(KEY_WEAK_NETWORK, false);
    }

    public void setWeakNetworkMode(boolean enabled) {
        prefs.edit().putBoolean(KEY_WEAK_NETWORK, enabled).apply();
    }

    // Song list order (All files tab)
    @NonNull
    public SortOption getSortOption() {
        return SortOption.fromName(prefs.getString(KEY_SORT_OPTION, null));
    }

    public boolean isSortAscending() {
        return prefs.getBoolean(KEY_SORT_ASCENDING, true);
    }

    public void setSort(@NonNull SortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_SORT_OPTION, option.name())
                .putBoolean(KEY_SORT_ASCENDING, ascending)
                .apply();
    }

    // Folders tab
    @NonNull
    public SortOption getFolderSortOption() {
        return SortOption.fromName(prefs.getString(KEY_FOLDER_SORT_OPTION, null));
    }

    public boolean isFolderSortAscending() {
        return prefs.getBoolean(KEY_FOLDER_SORT_ASCENDING, true);
    }

    public void setFolderSort(@NonNull SortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_FOLDER_SORT_OPTION, option.name())
                .putBoolean(KEY_FOLDER_SORT_ASCENDING, ascending)
                .apply();
    }

    /** Play / shuffle in the Folders tab also plays the songs of subfolders. */
    public boolean isFolderPlaySubfolders() {
        return prefs.getBoolean(KEY_FOLDER_PLAY_SUBFOLDERS, true);
    }

    public void setFolderPlaySubfolders(boolean enabled) {
        prefs.edit().putBoolean(KEY_FOLDER_PLAY_SUBFOLDERS, enabled).apply();
    }

    // Artists tab
    /** Order of the artist list. */
    @NonNull
    public ArtistSortOption getArtistSortOption() {
        return ArtistSortOption.fromName(prefs.getString(KEY_ARTIST_SORT_OPTION, null));
    }

    public boolean isArtistSortAscending() {
        return prefs.getBoolean(KEY_ARTIST_SORT_ASCENDING, true);
    }

    public void setArtistSort(@NonNull ArtistSortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_ARTIST_SORT_OPTION, option.name())
                .putBoolean(KEY_ARTIST_SORT_ASCENDING, ascending)
                .apply();
    }

    /** Order of the songs inside an opened artist. */
    @NonNull
    public SortOption getArtistSongsSortOption() {
        return SortOption.fromName(prefs.getString(KEY_ARTIST_SONGS_SORT_OPTION, null));
    }

    public boolean isArtistSongsSortAscending() {
        return prefs.getBoolean(KEY_ARTIST_SONGS_SORT_ASCENDING, true);
    }

    public void setArtistSongsSort(@NonNull SortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_ARTIST_SONGS_SORT_OPTION, option.name())
                .putBoolean(KEY_ARTIST_SONGS_SORT_ASCENDING, ascending)
                .apply();
    }

    // Albums tab
    /** Order of the album list. */
    @NonNull
    public AlbumSortOption getAlbumSortOption() {
        return AlbumSortOption.fromName(prefs.getString(KEY_ALBUM_SORT_OPTION, null));
    }

    public boolean isAlbumSortAscending() {
        return prefs.getBoolean(KEY_ALBUM_SORT_ASCENDING, true);
    }

    public void setAlbumSort(@NonNull AlbumSortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_ALBUM_SORT_OPTION, option.name())
                .putBoolean(KEY_ALBUM_SORT_ASCENDING, ascending)
                .apply();
    }

    /** Order of the songs inside an opened album. Track order unless the user picked another one. */
    @NonNull
    public SortOption getAlbumSongsSortOption() {
        return SortOption.fromName(prefs.getString(KEY_ALBUM_SONGS_SORT_OPTION, SortOption.TRACK.name()));
    }

    public boolean isAlbumSongsSortAscending() {
        return prefs.getBoolean(KEY_ALBUM_SONGS_SORT_ASCENDING, true);
    }

    public void setAlbumSongsSort(@NonNull SortOption option, boolean ascending) {
        prefs.edit()
                .putString(KEY_ALBUM_SONGS_SORT_OPTION, option.name())
                .putBoolean(KEY_ALBUM_SONGS_SORT_ASCENDING, ascending)
                .apply();
    }

    // Where the user was (restored when the app is opened again)
    public int getLastTab() {
        return prefs.getInt(KEY_LAST_TAB, 0);
    }

    public void setLastTab(int position) {
        prefs.edit().putInt(KEY_LAST_TAB, position).apply();
    }

    /** Path key of the folder open in the Folders tab, or null. */
    @Nullable
    public String getLastFolderPath() {
        return prefs.getString(KEY_LAST_FOLDER, null);
    }

    public void setLastFolderPath(@Nullable String path) {
        prefs.edit().putString(KEY_LAST_FOLDER, path).apply();
    }
}
