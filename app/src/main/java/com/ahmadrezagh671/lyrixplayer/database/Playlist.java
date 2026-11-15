package com.ahmadrezagh671.lyrixplayer.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A playlist the user made. Its songs are in {@link PlaylistSong}. */
@Entity(tableName = "playlists")
public class Playlist {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String name;

    public long createdAt;

    public Playlist(@NonNull String name, long createdAt) {
        this.name = name;
        this.createdAt = createdAt;
    }
}
