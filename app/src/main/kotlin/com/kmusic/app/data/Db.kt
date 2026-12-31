package com.kmusic.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "likes")
data class Like(@PrimaryKey val key: String, val at: Long)

@Entity(tableName = "plays")
data class Play(@PrimaryKey val key: String, val at: Long, val count: Int)

@Entity(tableName = "playlists")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long)

@Entity(
    tableName = "playlist_tracks", primaryKeys = ["playlistId", "key"], indices = [Index("key")],
    foreignKeys = [ForeignKey(Playlist::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE)],
)
data class PlaylistTrack(val playlistId: Long, val key: String, val at: Long)

data class PlaylistInfo(val id: Long, val name: String, val count: Int, val artwork: String?)

@Dao
interface MusicDao {
    @Upsert suspend fun save(track: Track)
    @Upsert suspend fun save(tracks: List<Track>)

    @Query("SELECT t.* FROM tracks t JOIN likes l ON l.`key` = t.`key` ORDER BY l.at DESC")
    fun liked(): Flow<List<Track>>

    @Query("SELECT `key` FROM likes") fun likedKeys(): Flow<List<String>>
    @Upsert suspend fun like(like: Like)
    @Query("DELETE FROM likes WHERE `key` = :key") suspend fun unlike(key: String)

    @Query("SELECT t.* FROM tracks t JOIN plays p ON p.`key` = t.`key` ORDER BY p.at DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Track>>

    @Query("SELECT count FROM plays WHERE `key` = :key") suspend fun playCount(key: String): Int?
    @Upsert suspend fun play(play: Play)
    @Query("DELETE FROM plays") suspend fun clearPlays()

    @Transaction
    suspend fun recordPlay(track: Track, at: Long) {
        save(track)
        play(Play(track.key, at, (playCount(track.key) ?: 0) + 1))
    }

    /** The genre played most; recommendations are built from it. */
    @Query(
        "SELECT t.genre FROM tracks t JOIN plays p ON p.`key` = t.`key` WHERE t.source = 'AUDIUS' AND t.genre != '' " +
            "GROUP BY t.genre ORDER BY SUM(p.count) DESC LIMIT 1",
    )
    fun topGenre(): Flow<String?>

    @Query("SELECT * FROM tracks WHERE source = 'LOCAL' ORDER BY title COLLATE NOCASE") fun local(): Flow<List<Track>>
    @Query("SELECT `key` FROM tracks WHERE source = 'YOUTUBE'") suspend fun videoKeys(): List<String>
    @Query("DELETE FROM tracks WHERE `key` = :key") suspend fun deleteTrack(key: String)

    @Query(
        "SELECT p.id, p.name, (SELECT COUNT(*) FROM playlist_tracks x WHERE x.playlistId = p.id) AS count, " +
            "(SELECT t.artwork FROM playlist_tracks x JOIN tracks t ON t.`key` = x.`key` " +
            "WHERE x.playlistId = p.id AND t.artwork != '' ORDER BY x.at LIMIT 1) AS artwork " +
            "FROM playlists p ORDER BY p.createdAt DESC",
    )
    fun playlists(): Flow<List<PlaylistInfo>>

    @Upsert suspend fun savePlaylist(playlist: Playlist): Long
    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)

    @Query("SELECT t.* FROM tracks t JOIN playlist_tracks x ON x.`key` = t.`key` WHERE x.playlistId = :id ORDER BY x.at")
    fun playlistTracks(id: Long): Flow<List<Track>>

    @Upsert suspend fun addToPlaylist(row: PlaylistTrack)
    @Query("DELETE FROM playlist_tracks WHERE playlistId = :id AND `key` = :key")
    suspend fun removeFromPlaylist(id: Long, key: String)

    /** Metadata nobody refers to any more; run at start so the database stays small. */
    @Query(
        "DELETE FROM tracks WHERE source != 'LOCAL' AND `key` NOT IN (SELECT `key` FROM likes) " +
            "AND `key` NOT IN (SELECT `key` FROM playlist_tracks) AND `key` NOT IN (SELECT `key` FROM plays)",
    )
    suspend fun prune()

    @Query("DELETE FROM plays WHERE `key` NOT IN (SELECT `key` FROM plays ORDER BY at DESC LIMIT 200)")
    suspend fun trimPlays()
}

@Database(
    entities = [Track::class, Like::class, Play::class, Playlist::class, PlaylistTrack::class],
    version = 1, exportSchema = false,
)
abstract class MusicDb : RoomDatabase() {
    abstract fun dao(): MusicDao
}
