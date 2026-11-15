package com.ahmadrezagh671.lyrixplayer.utilities;

/**
 * Tells the lists that the music on the phone changed (a song was deleted from inside the app).
 * Every list remembers the number it was loaded with; when it comes back on screen and the number
 * is different, it reads the library again.
 */
public final class LibraryEvents {

    private static volatile int version;

    private LibraryEvents() {
    }

    public static int version() {
        return version;
    }

    public static void songsChanged() {
        version++;
    }
}
