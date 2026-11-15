package com.ahmadrezagh671.lyrixplayer.database;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/**
 * One song inside one playlist. The song is only remembered by its MediaStore id: the file itself
 * stays where it is. A song can be in a playlist only once (the two ids together are the key), and
 * deleting a playlist deletes these rows too.
 */
@Entity(
        tableName = "playlist_songs",
        primaryKeys = {"playlistId", "songId"},
        foreignKeys = @ForeignKey(
                entity = Playlist.class,
                parentColumns = "id",
                childColumns = "playlistId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = @Index("songId")
)
public class PlaylistSong {

    public long playlistId;

    public long songId;

    public long addedAt;

    public PlaylistSong(long playlistId, long songId, long addedAt) {
        this.playlistId = playlistId;
        this.songId = songId;
        this.addedAt = addedAt;
    }
}
