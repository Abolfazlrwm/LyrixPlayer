package com.ahmadrezagh671.lyrixplayer.adapters;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.fragments.FragmentAlbums;
import com.ahmadrezagh671.lyrixplayer.fragments.FragmentAllFiles;
import com.ahmadrezagh671.lyrixplayer.fragments.FragmentArtists;
import com.ahmadrezagh671.lyrixplayer.fragments.FragmentFolders;
import com.ahmadrezagh671.lyrixplayer.fragments.FragmentPlaylists;

/**
 * Pages of the main screen (one per tab).
 *
 * To add a page: add its PAGE_ number, its title in TITLES (same position) and return its fragment
 * from createFragment().
 */
public class MainPagerAdapter extends FragmentStateAdapter {

    public static final int PAGE_ALL_FILES = 0;
    public static final int PAGE_FOLDERS = 1;
    public static final int PAGE_ARTISTS = 2;
    public static final int PAGE_ALBUMS = 3;
    public static final int PAGE_PLAYLISTS = 4;

    @StringRes
    private static final int[] TITLES = {
            R.string.tab_all_files,
            R.string.tab_folders,
            R.string.tab_artists,
            R.string.tab_albums,
            R.string.tab_playlists
    };

    public MainPagerAdapter(@NonNull FragmentActivity activity) {
        super(activity);
    }

    @StringRes
    public int getTitleRes(int position) {
        return TITLES[position];
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        if (position == PAGE_ALL_FILES) {
            return FragmentAllFiles.newInstance();
        }
        if (position == PAGE_FOLDERS) {
            return FragmentFolders.newInstance();
        }
        if (position == PAGE_ARTISTS) {
            return FragmentArtists.newInstance();
        }
        if (position == PAGE_ALBUMS) {
            return FragmentAlbums.newInstance();
        }
        if (position == PAGE_PLAYLISTS) {
            return FragmentPlaylists.newInstance();
        }
        throw new IllegalArgumentException("No page at position " + position);
    }

    @Override
    public int getItemCount() {
        return TITLES.length;
    }
}
