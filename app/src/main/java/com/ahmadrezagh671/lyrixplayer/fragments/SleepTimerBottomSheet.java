package com.ahmadrezagh671.lyrixplayer.fragments;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.playback.SleepTimerStore;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/**
 * Set / see / cancel the sleep timer. Used by the main menu and by the settings screen.
 * The timer itself runs in PlaybackService (see SleepTimerController).
 */
public class SleepTimerBottomSheet extends BottomSheetDialogFragment {

    private static final String TAG = "sleep_timer";
    private static final int[] PRESET_MINUTES = {5, 10, 15, 30, 45, 60, 90};
    private static final int MAX_CUSTOM_MINUTES = 999;

    private SleepTimerStore store;
    private View cardActive;
    private TextView tvActiveStatus;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    public static void show(@NonNull FragmentManager fragmentManager) {
        if (fragmentManager.findFragmentByTag(TAG) == null) {
            new SleepTimerBottomSheet().show(fragmentManager, TAG);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.bottom_sheet_sleep_timer, container, false);
        store = new SleepTimerStore(requireContext());

        cardActive = view.findViewById(R.id.layoutActive);
        tvActiveStatus = view.findViewById(R.id.tvActiveStatus);

        view.findViewById(R.id.btnCancelTimer).setOnClickListener(v -> {
            store.cancel();
            Toast.makeText(requireContext(), R.string.sleep_timer_cancelled_toast, Toast.LENGTH_SHORT).show();
            dismiss();
        });

        // presets + "end of song"
        ChipGroup chips = view.findViewById(R.id.cgTimer);
        for (int minutes : PRESET_MINUTES) {
            addChip(inflater, chips, getString(R.string.sleep_timer_minutes, minutes),
                    v -> startTimer(minutes));
        }
        addChip(inflater, chips, getString(R.string.sleep_timer_end_of_song), v -> {
            store.startEndOfTrack();
            Toast.makeText(requireContext(), R.string.sleep_timer_set_end_toast, Toast.LENGTH_SHORT).show();
            dismiss();
        });

        // custom minutes
        TextInputLayout til = view.findViewById(R.id.tilCustom);
        TextInputEditText et = view.findViewById(R.id.etCustom);
        Runnable startCustom = () -> {
            int minutes = parseMinutes(et.getText() == null ? "" : et.getText().toString());
            if (minutes <= 0) {
                til.setError(getString(R.string.sleep_timer_invalid));
                return;
            }
            til.setError(null);
            hideKeyboard(et);
            startTimer(minutes);
        };
        view.findViewById(R.id.btnStartCustom).setOnClickListener(v -> startCustom.run());
        et.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                startCustom.run();
                return true;
            }
            return false;
        });

        updateStatus();
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        tick.run(); // keeps the countdown moving while the sheet is open
    }

    @Override
    public void onStop() {
        handler.removeCallbacks(tick);
        super.onStop();
    }

    private void addChip(LayoutInflater inflater, ChipGroup group, String text, View.OnClickListener click) {
        Chip chip = (Chip) inflater.inflate(R.layout.chip_sleep_option, group, false);
        chip.setText(text);
        chip.setOnClickListener(click);
        group.addView(chip);
    }

    private void startTimer(int minutes) {
        long durationMs = minutes * 60_000L;
        store.startTimer(durationMs);
        Toast.makeText(requireContext(),
                getString(R.string.sleep_timer_set_toast, SleepTimerStore.formatDuration(durationMs)),
                Toast.LENGTH_SHORT).show();
        dismiss();
    }

    private void updateStatus() {
        if (store == null || cardActive == null) {
            return;
        }
        String status = store.statusText(requireContext());
        cardActive.setVisibility(status == null ? View.GONE : View.VISIBLE);
        if (status != null) {
            tvActiveStatus.setText(status);
        }
    }

    /** @return 1..999, or 0 if the text is not a valid number of minutes */
    private static int parseMinutes(String text) {
        try {
            int minutes = Integer.parseInt(text.trim());
            return minutes >= 1 && minutes <= MAX_CUSTOM_MINUTES ? minutes : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }
}
