package com.ahmadrezagh671.lyrixplayer;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ahmadrezagh671.lyrixplayer.adapters.SearchResultAdapter;
import com.ahmadrezagh671.lyrixplayer.models.Song;
import com.ahmadrezagh671.lyrixplayer.playback.PlaybackConnection;
import com.ahmadrezagh671.lyrixplayer.utilities.SelectionController;
import com.ahmadrezagh671.lyrixplayer.utilities.SongDeleteFlow;
import com.ahmadrezagh671.lyrixplayer.utilities.SongSelectionBar;
import com.ahmadrezagh671.lyrixplayer.utilities.FileUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.PermissionUtils;
import com.ahmadrezagh671.lyrixplayer.utilities.SongSearcher;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Search over all the music on the device. Matching lives in SongSearcher; this class only
 * handles the screen: loading the library, debouncing typing, and showing the results.
 */
public class SearchActivity extends AppCompatActivity {

    /** Wait this long after the last key press before searching. */
    private static final long DEBOUNCE_MS = 150;

    private EditText etSearch;
    private View ibClear;
    private RecyclerView rvResults;
    private TextView tvEmptyState;
    private SearchResultAdapter adapter;
    private SongDeleteFlow deleteFlow;
    private SelectionController selection; // long press a result to select several

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** null until the library has been read from the device. */
    private SongSearcher searcher;
    /** Newest request wins: results of older, slower searches are dropped. */
    private int searchGeneration;
    private List<SongSearcher.Result> currentResults = new ArrayList<>();

    private final Runnable searchRunnable = this::runSearch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_search);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutSearchRoot), (v, insets) -> {
            // include the keyboard, so the result list is never hidden behind it
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        if (!PermissionUtils.hasAudioPermission(this)) {
            Toast.makeText(this, R.string.permission_audio_denied, Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        etSearch = findViewById(R.id.etSearch);
        ibClear = findViewById(R.id.ibClear);
        rvResults = findViewById(R.id.rvResults);
        tvEmptyState = findViewById(R.id.tvEmptyState);

        findViewById(R.id.ibBack).setOnClickListener(v -> finish());

        adapter = new SearchResultAdapter(this::onResultClick);
        rvResults.setLayoutManager(new LinearLayoutManager(this));
        rvResults.setAdapter(adapter);
        rvResults.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    hideKeyboard();
                }
            }
        });

        // Deleting songs: the same flow as the main screen. Afterwards the library is read again.
        deleteFlow = new SongDeleteFlow(this, () -> PlaybackConnection.get(this).getPlayer(), this::loadLibrary);
        deleteFlow.restoreState(savedInstanceState);

        // Selecting results: the bar covers the search field, play / shuffle play only the selection
        selection = new SelectionController(this, new SongSelectionBar(findViewById(R.id.layoutSelectionBar)),
                adapter, callback -> callback.onResult(adapter.getSelectedSongs()), R.string.selection_delete)
                .withDeleteHost(deleteFlow)
                .withOnSelectionStarted(this::hideKeyboard)
                .withOnPlayStarted(() -> {
                    hideKeyboard();
                    finish(); // like tapping a result: back to where the mini player shows what's playing
                });

        ibClear.setOnClickListener(v -> etSearch.setText(""));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                ibClear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                scheduleSearch(s.length() == 0);
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                return true;
            }
            return false;
        });

        showEmptyState(getString(R.string.search_loading));
        loadLibrary();
    }

    // Library + searching (heavy work stays off the main thread)
    private void loadLibrary() {
        Context app = getApplicationContext();
        executor.execute(() -> {
            List<Song> songs = FileUtils.getSongs(app);
            SongSearcher built = new SongSearcher(songs);
            handler.post(() -> {
                if (isDestroyed()) {
                    return;
                }
                searcher = built;
                runSearch(); // the user may already have typed something
            });
        });
    }

    /** Called on every text change. Empty text is handled right away, the rest is debounced. */
    private void scheduleSearch(boolean immediately) {
        handler.removeCallbacks(searchRunnable);
        if (immediately) {
            runSearch();
        } else {
            handler.postDelayed(searchRunnable, DEBOUNCE_MS);
        }
    }

    private void runSearch() {
        handler.removeCallbacks(searchRunnable);
        if (searcher == null) {
            return; // still loading, loadLibrary() calls us again when ready
        }

        String query = etSearch.getText().toString().trim();
        int generation = ++searchGeneration;

        if (query.isEmpty()) {
            showResults(new ArrayList<>(), query);
            return;
        }

        SongSearcher activeSearcher = searcher;
        executor.execute(() -> {
            List<SongSearcher.Result> results = activeSearcher.search(query);
            handler.post(() -> {
                if (!isDestroyed() && generation == searchGeneration) {
                    showResults(results, query);
                }
            });
        });
    }

    private void showResults(List<SongSearcher.Result> results, String query) {
        currentResults = results;
        adapter.submitList(results, () -> {
            if (!results.isEmpty()) {
                rvResults.scrollToPosition(0);
            }
        });

        if (!results.isEmpty()) {
            tvEmptyState.setVisibility(View.GONE);
        } else if (query.isEmpty()) {
            showEmptyState(getString(R.string.search_empty_hint));
        } else {
            showEmptyState(getString(R.string.search_no_results, query));
        }
    }

    private void showEmptyState(String message) {
        tvEmptyState.setText(message);
        tvEmptyState.setVisibility(View.VISIBLE);
    }

    /** The results become the queue, then we go back where the mini player shows what's playing. */
    private void onResultClick(int position) {
        List<Song> queue = new ArrayList<>(currentResults.size());
        for (SongSearcher.Result result : currentResults) {
            queue.add(result.song);
        }
        PlaybackConnection.get(this).playSongs(queue, position);
        hideKeyboard();
        finish();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
        etSearch.clearFocus();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (deleteFlow != null) {
            deleteFlow.saveState(outState); // a delete may be waiting for the system dialog
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }
}
