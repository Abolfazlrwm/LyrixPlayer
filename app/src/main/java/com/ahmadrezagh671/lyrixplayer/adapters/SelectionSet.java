package com.ahmadrezagh671.lyrixplayer.adapters;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** The bookkeeping every selectable list needs: which keys are selected, and who to tell. */
final class SelectionSet<K> {

    private final Set<K> keys = new LinkedHashSet<>();
    private SelectableAdapter.Listener listener;
    private boolean enabled;

    void enable(SelectableAdapter.Listener listener) {
        this.enabled = true;
        this.listener = listener;
    }

    boolean isEnabled() {
        return enabled;
    }

    boolean isSelecting() {
        return !keys.isEmpty();
    }

    int size() {
        return keys.size();
    }

    boolean contains(K key) {
        return keys.contains(key);
    }

    void toggle(K key) {
        if (!keys.remove(key)) {
            keys.add(key);
        }
        fire();
    }

    /** Returns false when nothing changed. */
    boolean addAll(Collection<K> all) {
        boolean changed = keys.addAll(all);
        if (changed) {
            fire();
        }
        return changed;
    }

    /** Returns false when nothing was selected. */
    boolean clear() {
        if (keys.isEmpty()) {
            return false;
        }
        keys.clear();
        fire();
        return true;
    }

    private void fire() {
        if (listener != null) {
            listener.onSelectionChanged(keys.size());
        }
    }
}
