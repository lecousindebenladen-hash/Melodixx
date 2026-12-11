package com.melodix.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Un morceau de la bibliothèque.
 *
 * Le fichier audio reste à son emplacement d'origine : on ne stocke que son [uri] (accès persistant
 * obtenu via le sélecteur Android) et ses métadonnées. Un même fichier ne peut être ajouté qu'une fois.
 */
@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["title"]),
        Index(value = ["isFavorite"]),
        Index(value = ["lastPlayedAt"])
    ]
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** Chemin d'une pochette JPEG redimensionnée dans le stockage privé de l'application, ou null. */
    val artworkPath: String?,
    val addedAt: Long,
    val isFavorite: Boolean = false,
    val isAvailable: Boolean = true,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0
)
