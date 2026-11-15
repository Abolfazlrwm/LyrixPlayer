package com.ahmadrezagh671.lyrixplayer.fragments;

import java.util.LinkedHashMap;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryRefreshable;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionController;
import java.util.Set;
import java.util.LinkedHashSet;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.adapters.RvAdapterFolders;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.LibraryEvents;
import com.ahmadrezagh671.lyrixplayer.utilities.FolderTree;
import com.ahmadrezagh671.lyrixplayer.utilities.PermissionUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.SortSheet;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Browse the music by folder. Sub folders are always listed first, then the songs of the folder
 * (in the chosen order). The path on top (Internal Storage > Music > Telegram) jumps back when a
 * part of it is tapped, and the back button goes up one folder.
 */
public class FragmentFolders extends Fragment implements LibraryRefreshable {

    private static final String STATE_PATH = "folder_path";

    private RecyclerView recyclerView;
    private SwipeRefreshLayout layoutRefresh;
    private LinearLayoutManager layoutManager;
    private RvAdapterFolders adapter;
    private SelectionController selection; // long press a folder or song to select several
    private HorizontalScrollView hsvPath;
    private LinearLayout llPath;
    private TextView tvSortType;
    private ImageView ivSortDirection;
    private TextView tvEmpty;

    /** null until the library has been read. */
    @Nullable
    private FolderTree tree;
    @Nullable
    private FolderTree.Node current;
    /** Folder to open once the tree is ready (restored after the screen was recreated). */
    @Nullable
    private String pendingPath;
    private boolean loading;
    /** The "only show music" choice the current library was read with. */
    private boolean loadedOnlyMusic;
    /** The {@link LibraryEvents} number the current library was read with. */
    private int loadedLibraryVersion;

    private SortOption sortOption = SortOption.DEFAULT;
    private boolean sortAscending = true;
    /** Newest request wins: a slower, older one must not overwrite a newer one. */
    private int renderGeneration;
    /** First visible row of every folder the user left, so going back lands where they were. */
    private final Map<String, Integer> scrollPositions = new HashMap<>();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OnBackPressedCallback backCallback;

    private ActivityResultLauncher<String> permissionLauncher;
    /** The permission prompt is shown once per screen; after that the user taps the message. */
    private boolean permissionAsked;

    public static FragmentFolders newInstance() {
        return new FragmentFolders();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // same screen recreated -> that state; fresh start -> the folder from the last time
        pendingPath = savedInstanceState != null
                ? savedInstanceState.getString(STATE_PATH)
                : SettingsManager.get(requireContext()).getLastFolderPath();

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        loadLibrary();
                    } else {
                        PermissionUtils.onAudioPermissionDenied(this);
                    }
                }
        );
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (current != null) {
            outState.putString(STATE_PATH, current.path);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_folders, container, false);

        hsvPath = view.findViewById(R.id.hsvPath);
        llPath = view.findViewById(R.id.layoutPath);
        tvSortType = view.findViewById(R.id.tvSortType);
        ivSortDirection = view.findViewById(R.id.ivSortDirection);
        tvEmpty = view.findViewById(R.id.tvEmpty);
        recyclerView = view.findViewById(R.id.rvFolders);
        layoutRefresh = view.findViewById(R.id.layoutRefresh);

        // Pull down = read the music library again (new / deleted songs)
        layoutRefresh.setOnRefreshListener(this::refresh);
        // The message in the middle doubles as a "give permission" button
        tvEmpty.setOnClickListener(v -> permissionLauncher.launch(PermissionUtils.getAudioPermission()));

        layoutManager = new LinearLayoutManager(getContext());
        recyclerView.setLayoutManager(layoutManager);
        adapter = new RvAdapterFolders(new RvAdapterFolders.Listener() {
            @Override
            public void onFolderClick(@NonNull FolderTree.Node folder) {
                navigateTo(folder);
            }

            @Override
            public void onSongClick(@NonNull Song song) {
                play(false, song);
            }
        });
        recyclerView.setAdapter(adapter);
        // a selected folder stands for every song inside it, sub folders included
        selection = new SelectionController(this, adapter, callback -> {
            Map<Long, Song> songs = new LinkedHashMap<>(); // each song once
            for (Object item : adapter.getSelectedItems()) {
                if (item instanceof Song) {
                    songs.put(((Song) item).getId(), (Song) item);
                } else {
                    collectSongs((FolderTree.Node) item, songs);
                }
            }
            callback.onResult(new ArrayList<>(songs.values()));
        }, R.string.selection_delete);

        view.findViewById(R.id.ibPlay).setOnClickListener(v -> play(false, null));
        view.findViewById(R.id.ibShuffle).setOnClickListener(v -> play(true, null));

        SettingsManager settings = SettingsManager.get(requireContext());
        sortOption = settings.getFolderSortOption();
        sortAscending = settings.isFolderSortAscending();
        updateSortLabel();
        view.findViewById(R.id.layoutSort).setOnClickListener(v ->
                SortSheet.show(requireContext(), getLayoutInflater(), sortOption, sortAscending, this::setSort));

        // back = up one folder (only while this tab is the one on screen)
        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (canGoUp()) {
                    navigateTo(current.parent);
                }
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);

        if (tree != null) {
            render();
        } else if (PermissionUtils.hasAudioPermission(requireContext())) {
            loadLibrary();
        } else {
            showPermissionMissing();
            if (!permissionAsked) {
                permissionAsked = true;
                permissionLauncher.launch(PermissionUtils.getAudioPermission());
            }
        }
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateBackEnabled();
        reloadIfLibraryChanged();
    }

    /** Songs were deleted from inside the app: read the library again right away. */
    @Override
    public void onLibraryChanged() {
        if (isResumed() && getView() != null) {
            reloadIfLibraryChanged();
        }
    }

    /** Reads the library when it is missing (permission given later), or when it changed. */
    private void reloadIfLibraryChanged() {
        // Permission may have been given in the system settings while the app was in the background
        if (tree == null && !loading && recyclerView != null
                && PermissionUtils.hasAudioPermission(requireContext())) {
            loadLibrary();
        } else if (tree != null && !loading
                && (SettingsManager.get(requireContext()).isOnlyMusic() != loadedOnlyMusic
                        || LibraryEvents.version() != loadedLibraryVersion)) {
            loadLibrary(); // "Only show music" was changed, or a song was deleted
        }
    }

    @Override
    public void onPause() {
        if (backCallback != null) {
            backCallback.setEnabled(false);
        }
        super.onPause();
    }

    private static void collectSongs(FolderTree.Node folder, Map<Long, Song> songs) {
        for (Song song : folder.getSongs()) {
            songs.put(song.getId(), song);
        }
        for (FolderTree.Node child : folder.getSortedChildren()) {
            collectSongs(child, songs);
        }
    }

    @Override
    public void onDestroyView() {
        renderGeneration++;
        loading = false;
        recyclerView = null;
        layoutRefresh = null;
        layoutManager = null;
        adapter = null;
        selection = null;
        hsvPath = null;
        llPath = null;
        tvSortType = null;
        ivSortDirection = null;
        tvEmpty = null;
        backCallback = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    /** Swipe-to-refresh: read the library again, or ask for the permission if it is missing. */
    private void refresh() {
        if (!PermissionUtils.hasAudioPermission(requireContext())) {
            layoutRefresh.setRefreshing(false);
            showPermissionMissing();
            permissionLauncher.launch(PermissionUtils.getAudioPermission());
            return;
        }
        loadLibrary();
    }

    private void showPermissionMissing() {
        tvEmpty.setText(R.string.permission_audio_needed_hint);
        tvEmpty.setVisibility(View.VISIBLE);
    }

    private void loadLibrary() {
        if (loading || recyclerView == null) {
            if (layoutRefresh != null) {
                layoutRefresh.setRefreshing(loading);
            }
            return;
        }
        loading = true;
        loadedOnlyMusic = SettingsManager.get(requireContext()).isOnlyMusic();
        loadedLibraryVersion = LibraryEvents.version();
        layoutRefresh.setRefreshing(true);
        if (current != null) {
            // refreshing: come back to the same folder and scroll position afterwards
            rememberScroll();
            pendingPath = current.path;
        }
        Context app = requireContext().getApplicationContext();
        String internal = getString(R.string.storage_internal);
        String sd = getString(R.string.storage_sd);
        String other = getString(R.string.storage_other);
        String rootLabel = getString(R.string.storage_root);

        executor.execute(() -> {
            List<Song> songs = FileUtils.getSongs(app);
            FolderTree built = FolderTree.build(songs, internal, sd, other, rootLabel);
            handler.post(() -> {
                loading = false;
                if (layoutRefresh != null) {
                    layoutRefresh.setRefreshing(false);
                }
                tree = built;
                FolderTree.Node restored = built.find(pendingPath);
                current = restored != null ? restored : built.getStart();
                pendingPath = null;
                if (recyclerView != null) {
                    render();
                }
            });
        });
    }

    // Showing the current folder
    private void render() {
        if (tree == null || current == null || recyclerView == null) {
            return;
        }
        buildBreadcrumb();
        updateBackEnabled();
        SettingsManager.get(requireContext()).setLastFolderPath(current.path);

        int generation = ++renderGeneration;
        FolderTree.Node node = current;
        SortOption option = sortOption;
        boolean ascending = sortAscending;

        executor.execute(() -> {
            List<Object> items = buildItems(node, option, ascending);
            handler.post(() -> {
                if (recyclerView == null || generation != renderGeneration) {
                    return;
                }
                adapter.setItems(items);
                tvEmpty.setText(R.string.folders_empty);
                tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                Integer position = scrollPositions.get(node.path);
                layoutManager.scrollToPositionWithOffset(position == null ? 0 : position, 0);
            });
        });
    }

    /** Sub folders first (A to Z), then the songs in the chosen order. */
    @NonNull
    private static List<Object> buildItems(FolderTree.Node node, SortOption option, boolean ascending) {
        List<Object> items = new ArrayList<>();

        List<FolderTree.Node> folders = node.getSortedChildren();
        if (option == SortOption.NAME && !ascending) {
            Collections.reverse(folders);
        }
        items.addAll(folders);

        List<Song> songs = new ArrayList<>(node.getSongs());
        SortOption.sort(songs, option, ascending);
        items.addAll(songs);
        return items;
    }

    private void navigateTo(@NonNull FolderTree.Node node) {
        if (node == current) {
            return;
        }
        rememberScroll();
        current = node;
        render();
    }

    private boolean canGoUp() {
        return tree != null && current != null && current.parent != null && current != tree.getStart();
    }

    private void updateBackEnabled() {
        if (backCallback != null) {
            backCallback.setEnabled(isResumed() && canGoUp());
        }
    }

    private void rememberScroll() {
        if (current != null && layoutManager != null) {
            int position = layoutManager.findFirstVisibleItemPosition();
            if (position >= 0) {
                scrollPositions.put(current.path, position);
            }
        }
    }

    // Path on top: Internal Storage > Music > Telegram
    private void buildBreadcrumb() {
        if (tree == null || current == null || llPath == null) {
            return;
        }
        List<FolderTree.Node> chain = new ArrayList<>();
        for (FolderTree.Node n = current; n != null; n = n.parent) {
            chain.add(0, n);
            if (n == tree.getStart()) {
                break;
            }
        }

        llPath.removeAllViews();
        for (int i = 0; i < chain.size(); i++) {
            FolderTree.Node node = chain.get(i);
            boolean last = i == chain.size() - 1;
            if (i > 0) {
                llPath.addView(createSeparator());
            }
            llPath.addView(createCrumb(node, last));
        }
        hsvPath.post(() -> {
            if (hsvPath != null) {
                hsvPath.fullScroll(View.FOCUS_RIGHT); // the current folder is always visible
            }
        });
    }

    private TextView createCrumb(FolderTree.Node node, boolean isCurrent) {
        Context context = requireContext();
        TextView tv = new TextView(context);
        tv.setText(node.name);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(dp(220));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setMinHeight(dp(36));
        tv.setPadding(dp(8), 0, dp(8), 0);
        tv.setTextColor(MaterialColors.getColor(context,
                isCurrent ? com.google.android.material.R.attr.colorOnSurface
                        : com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.GRAY));
        if (isCurrent) {
            tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        } else {
            TypedValue ripple = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            tv.setBackgroundResource(ripple.resourceId);
            tv.setOnClickListener(v -> navigateTo(node));
        }
        return tv;
    }

    private TextView createSeparator() {
        Context context = requireContext();
        TextView tv = new TextView(context);
        tv.setText("\u203A");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setTextColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY));
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * Play button / shuffle button / tapping a song. The queue is this folder's songs plus (unless
     * turned off in settings) the songs of every folder below it. A folder with no songs of its own
     * always uses its subfolders, whatever the setting says.
     *
     * @param startSong the tapped song, or null for play / shuffle
     */
    private void play(boolean shuffle, @Nullable Song startSong) {
        if (startSong == null && selection != null && adapter != null && adapter.isSelecting()) {
            selection.playSelection(shuffle); // only what is selected
            return;
        }
        if (current == null) {
            return;
        }
        Context app = requireContext().getApplicationContext();
        FolderTree.Node node = current;
        SortOption option = sortOption;
        boolean ascending = sortAscending;
        boolean includeSubfolders = SettingsManager.get(app).isFolderPlaySubfolders()
                || node.getSongs().isEmpty();

        executor.execute(() -> {
            List<Song> queue = new ArrayList<>();
            collect(node, includeSubfolders, option, ascending, queue);
            if (queue.isEmpty()) {
                return;
            }
            handler.post(() -> {
                PlaybackConnection connection = PlaybackConnection.get(app);
                if (startSong != null) {
                    connection.playSongs(queue, Math.max(0, queue.indexOf(startSong)));
                } else {
                    connection.playAll(queue, shuffle);
                }
            });
        });
    }

    /** This folder's songs first, then (if wanted) every sub folder in turn, A to Z. */
    private static void collect(FolderTree.Node node, boolean includeSubfolders, SortOption option,
                                boolean ascending, List<Song> out) {
        List<Song> songs = new ArrayList<>(node.getSongs());
        SortOption.sort(songs, option, ascending);
        out.addAll(songs);

        if (includeSubfolders) {
            for (FolderTree.Node child : node.getSortedChildren()) {
                collect(child, true, option, ascending, out);
            }
        }
    }

    private void updateSortLabel() {
        if (tvSortType == null) {
            return;
        }
        tvSortType.setText(sortOption.getLabelRes());
        ivSortDirection.setRotation(sortAscending ? 180f : 0f); // arrow up = ascending
    }

    private void setSort(@NonNull SortOption option, boolean ascending) {
        if (option == sortOption && ascending == sortAscending) {
            return;
        }
        sortOption = option;
        sortAscending = ascending;
        SettingsManager.get(requireContext()).setFolderSort(option, ascending);
        updateSortLabel();
        if (current != null) {
            scrollPositions.remove(current.path); // new order: start from the top
        }
        render();
    }
}
