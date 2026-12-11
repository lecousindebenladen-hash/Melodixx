package com.melodix.app.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class ImportResult(val added: Int, val duplicates: Int, val failed: Int, val details: String? = null) {
    /** Message lisible pour l'utilisateur. */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (added > 0) parts += if (added == 1) "1 morceau ajouté" else "$added morceaux ajoutés"
        if (duplicates > 0) parts += if (duplicates == 1) "1 déjà présent" else "$duplicates déjà présents"
        if (failed > 0) parts += if (failed == 1) "1 fichier illisible" else "$failed fichiers illisibles"
        val summary = if (parts.isEmpty()) "Aucun fichier à importer" else parts.joinToString(" · ")
        return if (failed > 0 && !details.isNullOrBlank()) "$summary. Détail : $details" else summary
    }
}

data class IntegrityReport(val checked: Int, val unavailable: Int, val restored: Int) {
    fun summary(): String = when {
        checked == 0 -> "Aucun morceau à vérifier"
        unavailable == 0 && restored == 0 -> "Tous les fichiers locaux sont accessibles ($checked)"
        else -> {
            val parts = mutableListOf<String>()
            if (unavailable > 0) parts += if (unavailable == 1) "1 fichier introuvable" else "$unavailable fichiers introuvables"
            if (restored > 0) parts += if (restored == 1) "1 fichier retrouvé" else "$restored fichiers retrouvés"
            parts.joinToString(" · ")
        }
    }
}

/** Source unique de vérité pour la bibliothèque musicale locale. */
class LibraryRepository(
    private val db: MelodixDatabase,
    private val reader: MetadataReader
) {
    private val dao = db.trackDao()
    private val playlistDao = db.playlistDao()

    val tracks: Flow<List<TrackEntity>> = dao.observeAll()
    val favorites: Flow<List<TrackEntity>> = dao.observeFavorites()
    val recentlyPlayed: Flow<List<TrackEntity>> = dao.observeRecentlyPlayed(12)
    val playlists: Flow<List<PlaylistSummary>> = playlistDao.observeSummaries()

    fun playlist(id: Long): Flow<PlaylistEntity?> = playlistDao.observePlaylist(id)
    fun playlistTracks(id: Long): Flow<List<TrackEntity>> = playlistDao.observeTracks(id)

    /** Crée une playlist (éventuellement avec des morceaux) ; retourne son id, ou null si le nom est invalide. */
    suspend fun createPlaylist(rawName: String, trackIds: List<Long> = emptyList()): Long? {
        val name = normalizePlaylistName(rawName) ?: return null
        return withContext(Dispatchers.IO) {
            db.withTransaction {
                val id = playlistDao.insertPlaylist(PlaylistEntity(name = name, createdAt = System.currentTimeMillis()))
                addEntries(id, trackIds)
                id
            }
        }
    }

    /** Ajoute des morceaux à la fin de la playlist ; retourne le nombre réellement ajouté (hors doublons). */
    suspend fun addToPlaylist(playlistId: Long, trackIds: List<Long>): Int =
        withContext(Dispatchers.IO) { db.withTransaction { addEntries(playlistId, trackIds) } }

    private suspend fun addEntries(playlistId: Long, trackIds: List<Long>): Int {
        var position = playlistDao.maxPosition(playlistId) + 1
        var added = 0
        val now = System.currentTimeMillis()
        for (trackId in trackIds) {
            if (playlistDao.insertEntry(PlaylistTrackEntity(playlistId, trackId, position, now)) != -1L) {
                added++
                position++
            }
        }
        return added
    }

    /** Déplace un morceau d'un cran dans une playlist (delta = -1 pour monter, +1 pour descendre). */
    suspend fun moveTrackInPlaylist(playlistId: Long, trackId: Long, delta: Int): Boolean =
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val ordered = playlistDao.getOrderedTrackIds(playlistId).toMutableList()
                val index = ordered.indexOf(trackId)
                val target = index + delta
                if (index < 0 || target !in ordered.indices) return@withTransaction false
                val item = ordered.removeAt(index)
                ordered.add(target, item)
                ordered.forEachIndexed { pos, id ->
                    playlistDao.updatePosition(playlistId, id, pos)
                }
                true
            }
        }

    suspend fun renamePlaylist(id: Long, rawName: String): Boolean {
        val name = normalizePlaylistName(rawName) ?: return false
        withContext(Dispatchers.IO) { playlistDao.rename(id, name) }
        return true
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) { playlistDao.delete(id) }

    suspend fun removeFromPlaylist(playlistId: Long, trackId: Long) =
        withContext(Dispatchers.IO) { playlistDao.removeTrack(playlistId, trackId) }

    suspend fun toggleFavorite(track: TrackEntity) =
        withContext(Dispatchers.IO) { dao.setFavorite(track.id, !track.isFavorite) }

    suspend fun setFavorite(trackId: Long, favorite: Boolean) =
        withContext(Dispatchers.IO) { dao.setFavorite(trackId, favorite) }

    suspend fun markAvailable(trackId: Long, available: Boolean) =
        withContext(Dispatchers.IO) { dao.setAvailable(trackId, available) }

    suspend fun recordPlayback(trackId: Long) =
        withContext(Dispatchers.IO) { dao.recordPlayback(trackId, System.currentTimeMillis()) }

    suspend fun tracksByIdsOrdered(ids: List<Long>): List<TrackEntity> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext emptyList()
            val byId = dao.getByIds(ids).associateBy { it.id }
            ids.mapNotNull { byId[it] }.filter { it.isAvailable }
        }

    /** Vérifie silencieusement l'accessibilité de tous les fichiers locaux référencés en base. */
    suspend fun verifyLocalFiles(): IntegrityReport =
        withContext(Dispatchers.IO) {
            val all = dao.getAllSnapshot()
            var unavailable = 0
            var restored = 0
            for (track in all) {
                val accessible = reader.isAccessible(Uri.parse(track.uri))
                if (accessible != track.isAvailable) {
                    dao.setAvailable(track.id, accessible)
                    if (accessible) restored++ else unavailable++
                } else if (!accessible) {
                    unavailable++
                }
            }
            IntegrityReport(all.size, unavailable, restored)
        }

    suspend fun import(uris: List<Uri>, onProgress: (done: Int, total: Int) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            val known = dao.allUris().toHashSet()
            var added = 0
            var duplicates = 0
            var failed = 0
            uris.forEachIndexed { index, uri ->
                val key = uri.toString()
                if (key in known) {
                    duplicates++
                } else {
                    val meta = reader.read(uri)
                    if (meta == null) {
                        failed++
                    } else {
                        val rowId = dao.insert(
                            TrackEntity(
                                uri = key,
                                title = meta.title,
                                artist = meta.artist,
                                album = meta.album,
                                durationMs = meta.durationMs,
                                artworkPath = meta.artworkPath,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                        if (rowId == -1L) duplicates++ else { added++; known += key }
                    }
                }
                onProgress(index + 1, uris.size)
            }
            ImportResult(added, duplicates, failed)
        }

    /** Retire le morceau de la bibliothèque. Le fichier audio d'origine n'est jamais supprimé. */
    suspend fun remove(track: TrackEntity) = withContext(Dispatchers.IO) {
        dao.delete(track.id)
        val art = track.artworkPath
        if (art != null && dao.countUsingArtwork(art) == 0) File(art).delete()
    }

    companion object {
        fun create(context: Context): LibraryRepository {
            val app = context.applicationContext
            return LibraryRepository(MelodixDatabase.get(app), MetadataReader(app))
        }
    }
}
