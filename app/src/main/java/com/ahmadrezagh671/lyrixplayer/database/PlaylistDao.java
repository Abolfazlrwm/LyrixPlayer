package com.ahmadrezagh671.lyrixplayer.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

/** All database work for playlists. Room does not allow these on the main thread. */
@Dao
public interface PlaylistDao {

    @Insert
    long insertPlaylist(Playlist playlist);

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    void rename(long id, String name);

    @Query("DELETE FROM playlists WHERE id = :id")
    void delete(long id);

    /** How many OTHER playlists already use this name (ignoring upper / lower case). */
    @Query("SELECT COUNT(*) FROM playlists WHERE name = :name COLLATE NOCASE AND id != :exceptId")
    int countWithName(String name, long exceptId);

    @Query("SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt, COUNT(ps.songId) AS songCount "
            + "FROM playlists p LEFT JOIN playlist_songs ps ON ps.playlistId = p.id "
            + "GROUP BY p.id ORDER BY p.name COLLATE NOCASE ASC")
    List<PlaylistInfo> getAll();

    /** Adds the song; returns -1 (and changes nothing) when it is already in the playlist. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertSong(PlaylistSong song);

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    void removeSong(long playlistId, long songId);

    /** For a song that was deleted from the phone. */
    @Query("DELETE FROM playlist_songs WHERE songId = :songId")
    void removeSongEverywhere(long songId);

    /** Song ids of a playlist, in the order they were added. */
    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :playlistId ORDER BY addedAt ASC, songId ASC")
    List<Long> getSongIds(long playlistId);

    @Query("SELECT playlistId FROM playlist_songs WHERE songId = :songId")
    List<Long> getPlaylistIdsContaining(long songId);
}
