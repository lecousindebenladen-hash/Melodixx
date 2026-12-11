package com.melodix.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

const val MAX_PLAYLIST_NAME = 60

/** Nettoie un nom de playlist saisi par l'utilisateur. Retourne null s'il est vide. */
fun normalizePlaylistName(raw: String): String? =
    raw.trim().take(MAX_PLAYLIST_NAME).trim().takeIf { it.isNotEmpty() }

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

/**
 * Association playlist <-> morceau. Un morceau n'apparaît qu'une fois par playlist ; [position] donne l'ordre.
 * Supprimer une playlist ou un morceau de la bibliothèque supprime automatiquement les associations (CASCADE).
 */
@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TrackEntity::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index(value = ["trackId"])]
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val trackId: Long,
    val position: Int,
    val addedAt: Long
)

/** Ligne de la liste des playlists : nom, nombre de morceaux et pochette du premier morceau qui en a une. */
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val trackCount: Int,
    val artworkPath: String?
)
