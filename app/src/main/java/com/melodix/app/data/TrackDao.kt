package com.melodix.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentlyPlayed(limit: Int = 12): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun getAllSnapshot(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<TrackEntity>

    @Query("SELECT uri FROM tracks")
    suspend fun allUris(): List<String>

    /** Retourne -1 si le morceau existe déjà (contrainte d'unicité sur l'URI). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(track: TrackEntity): Long

    @Query("UPDATE tracks SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE tracks SET isAvailable = :available WHERE id = :id")
    suspend fun setAvailable(id: Long, available: Boolean)

    @Query("UPDATE tracks SET lastPlayedAt = :playedAt, playCount = playCount + 1 WHERE id = :id")
    suspend fun recordPlayback(id: Long, playedAt: Long)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        """
        UPDATE tracks
        SET uri = :uri, title = :title, artist = :artist, album = :album,
            durationMs = :durationMs, artworkPath = COALESCE(:artworkPath, artworkPath),
            isAvailable = 1
        WHERE id = :id
        """
    )
    suspend fun repairTrack(
        id: Long,
        uri: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        artworkPath: String?
    )

    @Query("SELECT COUNT(*) FROM tracks WHERE artworkPath = :path")
    suspend fun countUsingArtwork(path: String): Int
}
