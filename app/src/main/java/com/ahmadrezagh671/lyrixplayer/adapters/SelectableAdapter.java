package com.ahmadrezagh671.lyrixplayer.adapters;

/** A list whose rows can be selected (long press to start, tap to add / remove). */
public interface SelectableAdapter {

    /** Tells the screen how many rows are selected (0 = the selection ended). */
    interface Listener {
        void onSelectionChanged(int count);
    }

    /** Turns selection on. Without it the list behaves as before. */
    void enableSelection(Listener listener);

    boolean isSelecting();

    int getSelectedCount();

    void selectAll();

    void clearSelection();
}
