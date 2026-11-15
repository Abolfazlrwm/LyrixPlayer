package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioGroup;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.AlbumSortOption;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;

/** The "Sort by" bottom sheet of the album list (same behaviour as {@link SortSheet}). */
public final class AlbumSortSheet {

    public interface Listener {
        void onSortChosen(@NonNull AlbumSortOption option, boolean ascending);
    }

    private AlbumSortSheet() {
    }

    public static void show(@NonNull Context context, @NonNull LayoutInflater inflater,
                            @NonNull AlbumSortOption option, boolean ascending, @NonNull Listener listener) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheet = inflater.inflate(R.layout.bottom_sheet_album_sort, null);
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
    private static int radioIdFor(AlbumSortOption option) {
        switch (option) {
            case ARTIST:
                return R.id.rbArtist;
            case YEAR:
                return R.id.rbYear;
            case SONG_COUNT:
                return R.id.rbSongCount;
            case NAME:
            default:
                return R.id.rbName;
        }
    }

    @NonNull
    private static AlbumSortOption optionForRadio(@IdRes int id) {
        if (id == R.id.rbArtist) {
            return AlbumSortOption.ARTIST;
        } else if (id == R.id.rbYear) {
            return AlbumSortOption.YEAR;
        } else if (id == R.id.rbSongCount) {
            return AlbumSortOption.SONG_COUNT;
        }
        return AlbumSortOption.NAME;
    }
}
