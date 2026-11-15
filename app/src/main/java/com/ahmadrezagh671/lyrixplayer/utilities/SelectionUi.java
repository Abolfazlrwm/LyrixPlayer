package com.ahmadrezagh671.lyrixplayer.utilities;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/** How a selected row looks: a tinted background (the normal one comes back when it is deselected). */
public final class SelectionUi {

    private SelectionUi() {
    }

    public static void apply(@NonNull View row, @Nullable Drawable normalBackground, boolean selected) {
        if (selected) {
            row.setBackground(new ColorDrawable(MaterialColors.getColor(
                    row, com.google.android.material.R.attr.colorSecondaryContainer)));
        } else {
            row.setBackground(normalBackground);
        }
    }
}
