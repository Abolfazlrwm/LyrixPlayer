package com.ahmadrezagh671.lyrixplayer.utilities;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.models.Song;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The folders that contain music, built from the file path of every song.
 * <p>
 * Top level: one node per storage ("Internal Storage", "SD card"...), under a hidden virtual root.
 * When there is only one storage, {@link #getStart()} returns it, so the user starts right inside
 * "Internal Storage". Only folders that contain music (directly or deeper) exist.
 */
public final class FolderTree {

    public static final class Node {
        @NonNull
        public final String name;
        /** Unique key: the real folder path ("" for the virtual root). */
        @NonNull
        public final String path;
        @Nullable
        public final Node parent;

        private final List<Song> songs = new ArrayList<>();
        private final Map<String, Node> children = new LinkedHashMap<>();
        private int totalSongs;

        Node(@NonNull String name, @NonNull String path, @Nullable Node parent) {
            this.name = name;
            this.path = path;
            this.parent = parent;
        }

        /** Songs directly in this folder (not sorted; do not modify). */
        @NonNull
        public List<Song> getSongs() {
            return songs;
        }

        /** Songs in this folder and in every folder below it. */
        public int getTotalSongCount() {
            return totalSongs;
        }

        public boolean hasSubfolders() {
            return !children.isEmpty();
        }

        /** Sub folders, A to Z (ignoring case and accents). */
        @NonNull
        public List<Node> getSortedChildren() {
            List<Node> list = new ArrayList<>(children.values());
            Collator collator = Collator.getInstance();
            collator.setStrength(Collator.PRIMARY);
            Collections.sort(list, (a, b) -> collator.compare(a.name, b.name));
            return list;
        }

        private int computeTotals() {
            int total = songs.size();
            for (Node child : children.values()) {
                total += child.computeTotals();
            }
            totalSongs = total;
            return total;
        }
    }

    private static final class Volume {
        final String key;
        final String label;
        final String relativePath;

        Volume(String key, String label, String relativePath) {
            this.key = key;
            this.label = label;
            this.relativePath = relativePath;
        }
    }

    private final Node root;
    private final Map<String, Node> index = new HashMap<>();

    private FolderTree(Node root) {
        this.root = root;
        index.put(root.path, root);
    }

    /**
     * @param internalLabel e.g. "Internal Storage"
     * @param sdLabel       e.g. "SD card" (a second card becomes "SD card 2")
     * @param otherLabel    for songs whose path is not under /storage
     * @param rootLabel     name of the virtual root, only visible with several storages
     */
    @NonNull
    public static FolderTree build(@NonNull List<Song> songs, @NonNull String internalLabel,
                                   @NonNull String sdLabel, @NonNull String otherLabel,
                                   @NonNull String rootLabel) {
        FolderTree tree = new FolderTree(new Node(rootLabel, "", null));
        Map<String, String> sdLabels = new HashMap<>();

        for (Song song : songs) {
            Volume volume = parseVolume(song.getPath(), internalLabel, sdLabel, otherLabel, sdLabels);

            Node node = tree.child(tree.root, volume.label, volume.key);
            String[] parts = volume.relativePath.split("/");
            String currentPath = volume.key;
            // every part except the last one (the file name) is a folder
            for (int i = 0; i < parts.length - 1; i++) {
                if (parts[i].isEmpty()) {
                    continue;
                }
                currentPath = currentPath + "/" + parts[i];
                node = tree.child(node, parts[i], currentPath);
            }
            node.songs.add(song);
        }

        tree.root.computeTotals();
        return tree;
    }

    /** Where the user starts: the only storage if there is just one, otherwise the root. */
    @NonNull
    public Node getStart() {
        if (root.children.size() == 1) {
            return root.children.values().iterator().next();
        }
        return root;
    }

    @Nullable
    public Node find(@Nullable String path) {
        return path == null ? null : index.get(path);
    }

    private Node child(Node parent, String name, String path) {
        Node existing = parent.children.get(name);
        if (existing != null) {
            return existing;
        }
        Node created = new Node(name, path, parent);
        parent.children.put(name, created);
        index.put(path, created);
        return created;
    }

    private static Volume parseVolume(@Nullable String path, String internalLabel, String sdLabel,
                                      String otherLabel, Map<String, String> sdLabels) {
        if (path == null || path.isEmpty()) {
            return new Volume("other", otherLabel, "");
        }
        if (path.startsWith("/sdcard/")) {
            return new Volume("/storage/emulated/0", internalLabel, path.substring("/sdcard".length()));
        }
        if (path.startsWith("/storage/emulated/")) {
            String rest = path.substring("/storage/emulated/".length());
            int slash = rest.indexOf('/');
            String user = slash < 0 ? rest : rest.substring(0, slash);
            String relative = slash < 0 ? "" : rest.substring(slash);
            return new Volume("/storage/emulated/" + user, internalLabel, relative);
        }
        if (path.startsWith("/storage/")) {
            String rest = path.substring("/storage/".length());
            int slash = rest.indexOf('/');
            String id = slash < 0 ? rest : rest.substring(0, slash);
            String relative = slash < 0 ? "" : rest.substring(slash);
            String key = "/storage/" + id;
            String label = sdLabels.get(key);
            if (label == null) {
                label = sdLabels.isEmpty() ? sdLabel : sdLabel + " " + (sdLabels.size() + 1);
                sdLabels.put(key, label);
            }
            return new Volume(key, label, relative);
        }
        return new Volume("other", otherLabel, path);
    }
}
