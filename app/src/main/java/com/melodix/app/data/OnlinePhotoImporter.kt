package com.melodix.app.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Moteur centralisé de recherche et d'importation audio en ligne.
 * Utilisé à l'identique par :
 * - la reconnaissance photographique (OCR -> correspondances -> téléchargement)
 * - la recherche manuelle YouTube (requête -> sélection multiple -> téléchargement)
 *
 * Règles strictes :
 * - N'utilise jamais `previewUrl` (extraits ~30s d'iTunes) pour l'audio.
 * - Télécharge uniquement des pistes complètes via yt-dlp + FFmpeg dans un dossier temporaire isolé.
 * - Valide format, piste audio et durée avant d'ajouter à Room et à la playlist.
 * - Remonte chaque étape d'état et la véritable raison d'erreur pour chaque morceau.
 */
class OnlinePhotoImporter(
    private val context: Context,
    private val db: MelodixDatabase,
    private val reader: MetadataReader
) {
    private val ytDlp = YtDlpAndroidBridge(context)

    private val importedAudioDir: File by lazy {
        File(context.filesDir, "imported_audio").also { it.mkdirs() }
    }

    sealed interface ManualSearchOutcome {
        data class Success(val tracks: List<DiscoveredOnlineTrack>) : ManualSearchOutcome
        data class Failure(val reason: String) : ManualSearchOutcome
    }

    suspend fun findMatches(queries: List<ParsedPhotoQuery>): List<DiscoveredOnlineTrack> =
        withContext(Dispatchers.IO) {
            val existingKeys = availableLibraryKeys()
            val discovered = mutableListOf<DiscoveredOnlineTrack>()
            val seenIds = mutableSetOf<String>()

            for ((index, query) in queries.withIndex()) {
                val term = listOfNotNull(query.title, query.artist).joinToString(" ").trim()
                if (term.isEmpty()) continue

                // 1. Métadonnées propres (titre/artiste/album/pochette) depuis le catalogue — jamais pour l'audio.
                val catalogHit = searchItunesMetadata(term, query.title, query.artist)

                // 2. Recherche YouTube complète via yt-dlp Android, avec diagnostic en cas d'échec.
                var ytError: String? = null
                val ytHit = when (val res = ytDlp.searchFirst(term)) {
                    is YtDlpAndroidBridge.SearchResult.Success -> res.hits.firstOrNull()
                    is YtDlpAndroidBridge.SearchResult.Failure -> {
                        ytError = res.reason
                        searchInvidiousMany(term, limit = 1).firstOrNull()
                    }
                }

                val candidate: DiscoveredOnlineTrack? = when {
                    ytHit != null -> {
                        val title = catalogHit?.title ?: ytHit.title
                        val artist = catalogHit?.artist ?: ytHit.uploader
                        val album = catalogHit?.album ?: "YouTube"
                        val durationMs = if (ytHit.durationMs > 0L) ytHit.durationMs else (catalogHit?.durationMs ?: 0L)
                        val artworkUrl = catalogHit?.artworkUrl ?: ytHit.thumbnailUrl
                        DiscoveredOnlineTrack(
                            id = "yt_${ytHit.videoId}",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            artworkUrl = artworkUrl,
                            webpageUrl = ytHit.webpageUrl,
                            engine = if (ytError == null) OnlineSourceEngine.YOUTUBE else OnlineSourceEngine.INVIDIOUS,
                            sourceLabel = if (catalogHit != null) "YouTube + Catalogue" else "YouTube (yt-dlp)",
                            alreadyInstalled = trackKey(title, artist) in existingKeys,
                            selected = true,
                            detectionNote = ytError
                        )
                    }
                    catalogHit != null -> {
                        DiscoveredOnlineTrack(
                            id = "cat_${catalogHit.trackId}",
                            title = catalogHit.title,
                            artist = catalogHit.artist,
                            album = catalogHit.album,
                            durationMs = catalogHit.durationMs,
                            artworkUrl = catalogHit.artworkUrl,
                            webpageUrl = "ytsearch1:$term",
                            engine = OnlineSourceEngine.CATALOG,
                            sourceLabel = "Catalogue (téléchargement YouTube complet)",
                            alreadyInstalled = trackKey(catalogHit.title, catalogHit.artist) in existingKeys,
                            selected = true,
                            detectionNote = ytError
                        )
                    }
                    else -> {
                        val fallbackArtist = query.artist ?: UNKNOWN_ARTIST
                        DiscoveredOnlineTrack(
                            id = "raw_${index}_${term.hashCode()}",
                            title = query.title,
                            artist = fallbackArtist,
                            album = "YouTube",
                            durationMs = 0L,
                            artworkUrl = null,
                            webpageUrl = "ytsearch1:$term",
                            engine = OnlineSourceEngine.YOUTUBE,
                            sourceLabel = "Recherche YouTube directe",
                            alreadyInstalled = trackKey(query.title, fallbackArtist) in existingKeys,
                            selected = true,
                            detectionNote = ytError
                        )
                    }
                }

                if (candidate != null && seenIds.add(candidate.id)) {
                    discovered += candidate
                }
            }
            discovered
        }

    /** Recherche manuelle sur YouTube (retourne jusqu'à [limit] résultats sélectionnables). */
    suspend fun searchYoutubeManual(query: String, limit: Int = 10): ManualSearchOutcome =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext ManualSearchOutcome.Failure("Saisis un titre ou un artiste à rechercher")
            }
            val existingKeys = availableLibraryKeys()

            when (val ytRes = ytDlp.searchMany(trimmed, limit = limit)) {
                is YtDlpAndroidBridge.SearchResult.Success -> {
                    val tracks = ytRes.hits.distinctBy { it.videoId }.map { hit ->
                        DiscoveredOnlineTrack(
                            id = "yt_${hit.videoId}",
                            title = hit.title,
                            artist = hit.uploader,
                            album = "YouTube",
                            durationMs = hit.durationMs,
                            artworkUrl = hit.thumbnailUrl,
                            webpageUrl = hit.webpageUrl,
                            engine = OnlineSourceEngine.YOUTUBE,
                            sourceLabel = "YouTube (yt-dlp)",
                            alreadyInstalled = trackKey(hit.title, hit.uploader) in existingKeys,
                            selected = false
                        )
                    }
                    ManualSearchOutcome.Success(tracks)
                }
                is YtDlpAndroidBridge.SearchResult.Failure -> {
                    val invHits = searchInvidiousMany(trimmed, limit = limit)
                    if (invHits.isNotEmpty()) {
                        val tracks = invHits.distinctBy { it.videoId }.map { hit ->
                            DiscoveredOnlineTrack(
                                id = "yt_${hit.videoId}",
                                title = hit.title,
                                artist = hit.uploader,
                                album = "YouTube",
                                durationMs = hit.durationMs,
                                artworkUrl = hit.thumbnailUrl,
                                webpageUrl = hit.webpageUrl,
                                engine = OnlineSourceEngine.INVIDIOUS,
                                sourceLabel = "YouTube / Invidious",
                                alreadyInstalled = trackKey(hit.title, hit.uploader) in existingKeys,
                                selected = false,
                                detectionNote = ytRes.reason
                            )
                        }
                        ManualSearchOutcome.Success(tracks)
                    } else {
                        ManualSearchOutcome.Failure(ytRes.reason)
                    }
                }
            }
        }

    /**
     * Pipeline centralisé d'installation utilisé autant par l'import photo que par la recherche manuelle.
     * Émet les transitions d'état pour chaque morceau et n'interrompt jamais la série si un morceau échoue.
     */
    suspend fun installSelectedTracks(
        selectedTracks: List<DiscoveredOnlineTrack>,
        target: PlaylistTarget,
        onStateUpdate: (ImportSessionState) -> Unit
    ): ImportSessionState = withContext(Dispatchers.IO) {
        val currentItems = selectedTracks.map {
            ImportItemState(track = it, status = TrackImportStatus.QUEUED)
        }.toMutableList()

        fun emitState(isRunning: Boolean, finished: Boolean, playlistError: String? = null): ImportSessionState {
            val snapshot = ImportSessionState(
                targetLabel = target.displayLabel(),
                items = currentItems.toList(),
                isRunning = isRunning,
                finished = finished,
                playlistError = playlistError
            )
            onStateUpdate(snapshot)
            return snapshot
        }

        fun updateItem(
            index: Int,
            status: TrackImportStatus,
            detail: String? = null,
            isDuplicate: Boolean = false
        ) {
            currentItems[index] = currentItems[index].copy(
                status = status,
                detail = detail,
                isDuplicate = isDuplicate
            )
            emitState(isRunning = true, finished = false)
        }

        emitState(isRunning = true, finished = false)

        val allTracksSnapshot = db.trackDao().getAllSnapshot().toMutableList()
        val trackIdsForPlaylist = mutableListOf<Long>()

        for ((index, item) in selectedTracks.withIndex()) {
            val key = trackKey(item.title, item.artist)
            val existingByKey = allTracksSnapshot.firstOrNull { trackKey(it.title, it.artist) == key }
            val existingAccessible = existingByKey != null &&
                existingByKey.isAvailable &&
                reader.isAccessible(Uri.parse(existingByKey.uri))

            if (existingAccessible && existingByKey != null) {
                trackIdsForPlaylist += existingByKey.id
                updateItem(
                    index = index,
                    status = TrackImportStatus.IMPORTED,
                    detail = "Déjà présent dans la bibliothèque (ajouté à la playlist)",
                    isDuplicate = true
                )
                continue
            }

            val webUrl = item.webpageUrl?.takeIf { it.isNotBlank() }
            if (webUrl == null) {
                updateItem(
                    index = index,
                    status = TrackImportStatus.FAILED,
                    detail = "Aucune URL source exploitable pour ce morceau"
                )
                continue
            }

            updateItem(index, TrackImportStatus.DOWNLOADING, "Téléchargement audio complet via yt-dlp…")

            val safeBaseName = sha256Short("${item.id}|${item.title}|${item.artist}")
            val downloadResult = ytDlp.downloadAudio(
                webpageUrl = webUrl,
                outputDir = importedAudioDir,
                baseName = safeBaseName,
                expectedDurationMs = item.durationMs,
                reader = reader,
                onDownloadedBeforeVerify = {
                    updateItem(index, TrackImportStatus.DOWNLOAD_COMPLETED, "Fichier récupéré, préparation de la vérification…")
                    updateItem(index, TrackImportStatus.VERIFYING, "Contrôle du format audio et de la durée…")
                }
            )

            when (downloadResult) {
                is YtDlpAndroidBridge.DownloadResult.Failure -> {
                    updateItem(index, TrackImportStatus.FAILED, downloadResult.reason)
                }
                is YtDlpAndroidBridge.DownloadResult.Success -> {
                    val savedFile = downloadResult.file
                    val fileUri = Uri.fromFile(savedFile)
                    val meta = reader.read(fileUri)
                    if (meta == null) {
                        savedFile.delete()
                        updateItem(
                            index = index,
                            status = TrackImportStatus.FAILED,
                            detail = "Le fichier déplacé (${savedFile.name}) est illisible par Android"
                        )
                        continue
                    }

                    val uriStr = fileUri.toString()
                    val existingByUri = allTracksSnapshot.firstOrNull { it.uri == uriStr }
                    val resolvedTitle = meta.title.takeIf { it.isNotBlank() && it != savedFile.nameWithoutExtension } ?: item.title
                    val resolvedArtist = meta.artist.takeIf { it.isNotBlank() && it != UNKNOWN_ARTIST } ?: item.artist
                    val resolvedAlbum = meta.album.takeIf { it.isNotBlank() && it != UNKNOWN_ALBUM } ?: item.album
                    val artworkPath = meta.artworkPath ?: item.artworkUrl?.let { downloadArtwork(it) }

                    val targetTrackToRepair = existingByUri ?: existingByKey
                    val trackId: Long = if (targetTrackToRepair != null) {
                        db.trackDao().repairTrack(
                            id = targetTrackToRepair.id,
                            uri = uriStr,
                            title = resolvedTitle,
                            artist = resolvedArtist,
                            album = resolvedAlbum,
                            durationMs = meta.durationMs,
                            artworkPath = artworkPath
                        )
                        targetTrackToRepair.id
                    } else {
                        val newTrack = TrackEntity(
                            uri = uriStr,
                            title = resolvedTitle,
                            artist = resolvedArtist,
                            album = resolvedAlbum,
                            durationMs = meta.durationMs,
                            artworkPath = artworkPath,
                            addedAt = System.currentTimeMillis()
                        )
                        val insertedId = db.trackDao().insert(newTrack)
                        if (insertedId == -1L) {
                            db.trackDao().getAllSnapshot().firstOrNull { it.uri == uriStr }?.id ?: -1L
                        } else {
                            allTracksSnapshot += newTrack.copy(id = insertedId)
                            insertedId
                        }
                    }

                    if (trackId <= 0L) {
                        updateItem(index, TrackImportStatus.FAILED, "Erreur d'enregistrement dans la base locale")
                    } else {
                        trackIdsForPlaylist += trackId
                        val secs = (meta.durationMs / 1000L).toInt()
                        val minStr = "%d:%02d".format(secs / 60, secs % 60)
                        updateItem(
                            index = index,
                            status = TrackImportStatus.IMPORTED,
                            detail = "$minStr · ${downloadResult.format.uppercase()}"
                        )
                    }
                }
            }
        }

        var playlistError: String? = null
        if (trackIdsForPlaylist.isNotEmpty()) {
            try {
                db.withTransaction {
                    when (target) {
                        is PlaylistTarget.NewPlaylist -> {
                            val cleanName = normalizePlaylistName(target.name)
                                ?: throw IllegalArgumentException("Nom de playlist invalide")
                            val playlistId = db.playlistDao().insertPlaylist(
                                PlaylistEntity(name = cleanName, createdAt = System.currentTimeMillis())
                            )
                            var pos = 0
                            val now = System.currentTimeMillis()
                            for (tid in trackIdsForPlaylist.distinct()) {
                                if (db.playlistDao().insertEntry(PlaylistTrackEntity(playlistId, tid, pos, now)) != -1L) {
                                    pos++
                                }
                            }
                        }
                        is PlaylistTarget.ExistingPlaylist -> {
                            var pos = db.playlistDao().maxPosition(target.playlistId) + 1
                            val now = System.currentTimeMillis()
                            for (tid in trackIdsForPlaylist.distinct()) {
                                if (db.playlistDao().insertEntry(PlaylistTrackEntity(target.playlistId, tid, pos, now)) != -1L) {
                                    pos++
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                playlistError = "Morceaux importés mais erreur playlist : ${e.message ?: e.javaClass.simpleName}"
            }
        }

        emitState(isRunning = false, finished = true, playlistError = playlistError)
    }

    private suspend fun availableLibraryKeys(): Set<String> {
        return db.trackDao().getAllSnapshot()
            .filter { it.isAvailable && reader.isAccessible(Uri.parse(it.uri)) }
            .map { trackKey(it.title, it.artist) }
            .toHashSet()
    }

    private data class RemoteMetadataHit(
        val trackId: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val artworkUrl: String?
    )

    private fun searchItunesMetadata(
        term: String,
        fallbackTitle: String,
        fallbackArtist: String?
    ): RemoteMetadataHit? {
        return runCatching {
            val encoded = URLEncoder.encode(term, "UTF-8")
            val url = URL("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=1")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
            }
            try {
                conn.inputStream.bufferedReader().use { br ->
                    val root = JSONObject(br.readText())
                    val results = root.optJSONArray("results") ?: return@runCatching null
                    if (results.length() == 0) return@runCatching null
                    val item = results.getJSONObject(0)
                    val trackId = item.optLong("trackId", term.hashCode().toLong()).toString()
                    val title = item.optString("trackName").takeIf { it.isNotBlank() } ?: fallbackTitle
                    val artist = item.optString("artistName").takeIf { it.isNotBlank() } ?: (fallbackArtist ?: UNKNOWN_ARTIST)
                    val album = item.optString("collectionName").takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM
                    val durationMs = item.optLong("trackTimeMillis", 0L)
                    val artworkUrl = item.optString("artworkUrl100").takeIf { it.isNotBlank() }
                        ?.replace("100x100bb", "600x600bb")
                    RemoteMetadataHit(
                        trackId = trackId,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        artworkUrl = artworkUrl
                    )
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /** Fallback HTTPS sur des instances publiques Invidious uniquement pour la recherche. */
    private fun searchInvidiousMany(term: String, limit: Int): List<YtDlpAndroidBridge.YtSearchHit> {
        val instances = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://yewtu.be"
        )
        val encoded = URLEncoder.encode(term, "UTF-8")
        for (base in instances) {
            val hits = runCatching {
                val url = URL("$base/api/v1/search?q=$encoded&type=video")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 6_000
                    requestMethod = "GET"
                }
                try {
                    conn.inputStream.bufferedReader().use { br ->
                        val arr = JSONArray(br.readText())
                        val out = mutableListOf<YtDlpAndroidBridge.YtSearchHit>()
                        for (i in 0 until minOf(arr.length(), limit)) {
                            val item = arr.optJSONObject(i) ?: continue
                            val videoId = item.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                            val rawTitle = item.optString("title").takeIf { it.isNotBlank() } ?: term
                            val author = item.optString("author").takeIf { it.isNotBlank() } ?: UNKNOWN_ARTIST
                            val lengthSec = item.optLong("lengthSeconds", 0L)
                            val thumbs = item.optJSONArray("videoThumbnails")
                            val thumbUrl = if (thumbs != null && thumbs.length() > 0) {
                                thumbs.getJSONObject(0).optString("url").takeIf { it.startsWith("http") }
                            } else {
                                "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                            }
                            val cleanedArtist = YtDlpAndroidBridge.cleanArtistName(author).ifBlank { UNKNOWN_ARTIST }
                            out += YtDlpAndroidBridge.YtSearchHit(
                                videoId = videoId,
                                title = YtDlpAndroidBridge.cleanYoutubeTitle(rawTitle, cleanedArtist),
                                uploader = cleanedArtist,
                                durationMs = lengthSec * 1000L,
                                thumbnailUrl = thumbUrl,
                                webpageUrl = "https://www.youtube.com/watch?v=$videoId"
                            )
                        }
                        out
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (!hits.isNullOrEmpty()) return hits
        }
        return emptyList()
    }

    private fun downloadArtwork(urlString: String): String? {
        return runCatching {
            val artDir = File(context.filesDir, "artwork").also { it.mkdirs() }
            val hash = MessageDigest.getInstance("MD5")
                .digest(urlString.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val target = File(artDir, "online_$hash.jpg")
            if (!target.exists()) {
                val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                }
                try {
                    conn.inputStream.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                } finally {
                    conn.disconnect()
                }
            }
            target.absolutePath
        }.getOrNull()
    }

    private fun sha256Short(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(24)

    companion object {
        fun trackKey(title: String, artist: String): String =
            "${normalizeForSearch(title)}::${normalizeForSearch(artist)}"
    }
}
