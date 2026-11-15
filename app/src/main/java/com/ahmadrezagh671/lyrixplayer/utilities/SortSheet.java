package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioGroup;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;

import com.ahmadrezagh671.lyrixplayer.R;
import com.ahmadrezagh671.lyrixplayer.models.SortOption;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;

/** The "Sort by" bottom sheet, shared by every list that can be sorted. */
public final class SortSheet {

    public interface Listener {
        void onSortChosen(@NonNull SortOption option, boolean ascending);
    }

    private SortSheet() {
    }

    public static void show(@NonNull Context context, @NonNull LayoutInflater inflater,
                            @NonNull SortOption option, boolean ascending, @NonNull Listener listener) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View sheet = inflater.inflate(R.layout.bottom_sheet_sort, null);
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
    private static int radioIdFor(SortOption option) {
        switch (option) {
            case ARTIST:
                return R.id.rbArtist;
            case ALBUM:
                return R.id.rbAlbum;
            case DURATION:
                return R.id.rbDuration;
            case DATE_ADDED:
                return R.id.rbDateAdded;
            case TRACK:
                return R.id.rbTrack;
            case NAME:
            default:
                return R.id.rbName;
        }
    }

    @NonNull
    private static SortOption optionForRadio(@IdRes int id) {
        if (id == R.id.rbArtist) {
            return SortOption.ARTIST;
        } else if (id == R.id.rbAlbum) {
            return SortOption.ALBUM;
        } else if (id == R.id.rbDuration) {
            return SortOption.DURATION;
        } else if (id == R.id.rbDateAdded) {
            return SortOption.DATE_ADDED;
        } else if (id == R.id.rbTrack) {
            return SortOption.TRACK;
        }
        return SortOption.NAME;
    }
}
