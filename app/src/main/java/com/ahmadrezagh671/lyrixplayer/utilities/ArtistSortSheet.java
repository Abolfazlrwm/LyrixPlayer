package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioGroup;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.ArtistSortOption;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;

/** The "Sort by" bottom sheet of the artist list (same behaviour as {@link SortSheet}). */
public final class ArtistSortSheet {

    public interface Listener {
        void onSortChosen(@NonNull ArtistSortOption option, boolean ascending);
    }

    private ArtistSortSheet() {
    }

    public static void show(@NonNull Context context, @NonNull LayoutInflater inflater,
                            @NonNull ArtistSortOption option, boolean ascending, @NonNull Listener listener) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheet = inflater.inflate(R.layout.bottom_sheet_artist_sort, null);
        dialog.setContentView(sheet);

        RadioGroup group = sheet.findViewById(R.id.rgSort);
        MaterialButtonToggleGroup direction = sheet.findViewById(R.id.tglDirection);

        group.check(radioIdFor(option));
        direction.check(ascending ? R.id.btnAscending : R.id.btnDescending);

        // choosing what to sort by is the main action: apply it and close the sheet
        group.setOnCheckedChangeListener((g, checkedId) -> {
            listener.onSortChosen(optionForRadio(checkedId),
                    direction.getCheckedButtonId() != R.id.btnDescending);
            dialog.dismiss();
        });
        // direction is applied live, the sheet stays open
        direction.addOnButtonCheckedListener((toggle, checkedId, isChecked) -> {
            if (isChecked) {
                listener.onSortChosen(optionForRadio(group.getCheckedRadioButtonId()),
                        checkedId == R.id.btnAscending);
            }
        });

        dialog.show();
    }

    @IdRes
    private static int radioIdFor(ArtistSortOption option) {
        return option == ArtistSortOption.SONG_COUNT ? R.id.rbSongCount : R.id.rbName;
    }

    @NonNull
    private static ArtistSortOption optionForRadio(@IdRes int id) {
        return id == R.id.rbSongCount ? ArtistSortOption.SONG_COUNT : ArtistSortOption.NAME;
    }
}
