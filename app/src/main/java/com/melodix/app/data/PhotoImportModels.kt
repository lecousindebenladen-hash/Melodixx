package com.melodix.app.data

/** Candidat extrait de la photo avant recherche en ligne. */
data class ParsedPhotoQuery(
    val rawLine: String,
    val title: String,
    val artist: String?
)

enum class OnlineSourceEngine(val badge: String) {
    CATALOG("Catalogue"),
    YOUTUBE("YouTube (yt-dlp)"),
    INVIDIOUS("YouTube / Invidious")
}

/** Son trouvé en ligne (via photo OCR ou recherche manuelle YouTube). */
data class DiscoveredOnlineTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUrl: String?,
    val webpageUrl: String? = null,
    val engine: OnlineSourceEngine = OnlineSourceEngine.YOUTUBE,
    val sourceLabel: String,
    val alreadyInstalled: Boolean,
    val selected: Boolean = true,
    val detectionNote: String? = null
)

/** Destination de playlist choisie par l'utilisateur après sélection des sons. */
sealed interface PlaylistTarget {
    data class NewPlaylist(val name: String) : PlaylistTarget
    data class ExistingPlaylist(val playlistId: Long, val playlistName: String) : PlaylistTarget

    fun displayLabel(): String = when (this) {
        is NewPlaylist -> "Nouvelle playlist « $name »"
        is ExistingPlaylist -> "Playlist « $playlistName »"
    }
}

/** Cycle de vie complet d'un morceau lors d'une importation en ligne. */
enum class TrackImportStatus(val label: String) {
    DETECTED("Détecté"),
    QUEUED("En attente"),
    DOWNLOADING("En téléchargement"),
    DOWNLOAD_COMPLETED("Téléchargement terminé"),
    VERIFYING("Vérification du fichier"),
    IMPORTED("Importé"),
    FAILED("Échec")
}

data class ImportItemState(
    val track: DiscoveredOnlineTrack,
    val status: TrackImportStatus = TrackImportStatus.DETECTED,
    val detail: String? = null,
    val isDuplicate: Boolean = false
)

data class ImportSessionState(
    val targetLabel: String,
    val items: List<ImportItemState>,
    val isRunning: Boolean,
    val finished: Boolean,
    val playlistError: String? = null
) {
    val total: Int get() = items.size
    val succeededCount: Int get() = items.count { it.status == TrackImportStatus.IMPORTED && !it.isDuplicate }
    val duplicateCount: Int get() = items.count { it.status == TrackImportStatus.IMPORTED && it.isDuplicate }
    val failedCount: Int get() = items.count { it.status == TrackImportStatus.FAILED }
    val completedCount: Int get() = items.count {
        it.status == TrackImportStatus.IMPORTED || it.status == TrackImportStatus.FAILED
    }

    fun summaryMessage(): String {
        val parts = mutableListOf<String>()
        if (succeededCount > 0) parts += "$succeededCount importé(s)"
        if (duplicateCount > 0) parts += "$duplicateCount déjà présent(s)"
        if (failedCount > 0) parts += "$failedCount en échec"
        val base = if (parts.isEmpty()) "Aucun morceau traité" else parts.joinToString(" · ")
        val firstErr = items.firstOrNull { it.status == TrackImportStatus.FAILED }?.detail
        return if (failedCount > 0 && !firstErr.isNullOrBlank()) "$base — $firstErr" else base
    }
}

data class YoutubeSearchState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<DiscoveredOnlineTrack> = emptyList(),
    val error: String? = null
)

/**
 * Opérations pures sur le panier de sélection YouTube.
 * Totalement indépendant des résultats de recherche courants : lancer une nouvelle
 * recherche n'altère jamais les morceaux déjà sélectionnés.
 */
object SelectionCart {
    fun toggle(
        current: List<DiscoveredOnlineTrack>,
        track: DiscoveredOnlineTrack
    ): List<DiscoveredOnlineTrack> {
        return if (current.any { it.id == track.id }) {
            current.filterNot { it.id == track.id }
        } else {
            current + track.copy(selected = true)
        }
    }

    fun addAll(
        current: List<DiscoveredOnlineTrack>,
        tracks: List<DiscoveredOnlineTrack>
    ): List<DiscoveredOnlineTrack> {
        if (tracks.isEmpty()) return current
        val existingIds = current.map { it.id }.toHashSet()
        val additions = tracks.filter { existingIds.add(it.id) }.map { it.copy(selected = true) }
        return if (additions.isEmpty()) current else current + additions
    }

    fun removeAll(
        current: List<DiscoveredOnlineTrack>,
        trackIds: Set<String>
    ): List<DiscoveredOnlineTrack> {
        if (trackIds.isEmpty() || current.isEmpty()) return current
        return current.filterNot { it.id in trackIds }
    }

    fun removeById(
        current: List<DiscoveredOnlineTrack>,
        trackId: String
    ): List<DiscoveredOnlineTrack> = current.filterNot { it.id == trackId }
}
