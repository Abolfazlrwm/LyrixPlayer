package com.ahmadrezagh671.lyrixplayer.database;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * The app's own database (today: the playlists). One instance for the whole app.
 * <p>
 * Schema files are exported to {@code app/schemas/} (see build.gradle.kts) and must be committed.
 * When you change an entity: raise {@code version}, write a {@code Migration} and add it with
 * {@code .addMigrations(...)} below, otherwise users' playlists are lost (or the app crashes).
 */
@Database(
        entities = {Playlist.class, PlaylistSong.class},
        version = 1,
        exportSchema = true
)
public abstract class LyrixDatabase extends RoomDatabase {

    private static final String NAME = "lyrix.db";

    private static volatile LyrixDatabase instance;

    public abstract PlaylistDao playlistDao();

    @NonNull
    public static LyrixDatabase get(@NonNull Context context) {
        if (instance == null) {
            synchronized (LyrixDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(), LyrixDatabase.class, NAME)
                            .build();
                }
            }
        }
        return instance;
    }
}
