package com.melodix.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pont vers `youtubedl-android` (yt-dlp + Python + QuickJS + FFmpeg embarqués).
 * Aucune erreur n'est masquée : toute défaillance d'initialisation, réseau,
 * extraction YouTube ou conversion FFmpeg est diagnostiquée et remontée.
 */
class YtDlpAndroidBridge(private val context: Context) {

    @Volatile
    private var initialized = false

    @Volatile
    private var lastUpdateCheckMs = 0L

    @Volatile
    var lastError: String? = null
        private set

    sealed interface InitResult {
        data object Ready : InitResult
        data class Failed(val reason: String) : InitResult
    }

    data class YtSearchHit(
        val videoId: String,
        val title: String,
        val uploader: String,
        val durationMs: Long,
        val thumbnailUrl: String?,
        val webpageUrl: String
    )

    sealed interface SearchResult {
        data class Success(val hits: List<YtSearchHit>) : SearchResult
        data class Failure(val reason: String) : SearchResult
    }

    sealed interface DownloadResult {
        data class Success(val file: File, val format: String) : DownloadResult
        data class Failure(val reason: String) : DownloadResult
    }

    @Synchronized
    fun ensureInitialized(): InitResult {
        if (initialized) return InitResult.Ready
        val appContext = context.applicationContext
        val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
        val requiredLibs = listOf("libpython.so", "libffmpeg.so", "libqjs.so")
        val missingLibs = requiredLibs.filter { !File(nativeDir, it).exists() }
        if (missingLibs.isNotEmpty()) {
            val msg = "Bibliothèques natives manquantes (${missingLibs.joinToString(", ")}) dans ${nativeDir.absolutePath}"
            lastError = msg
            return InitResult.Failed(msg)
        }

        try {
            YoutubeDL.getInstance().init(appContext)
        } catch (e: Exception) {
            val msg = "Initialisation yt-dlp/Python impossible : ${e.message ?: e.javaClass.simpleName}"
            lastError = msg
            return InitResult.Failed(msg)
        }

        try {
            FFmpeg.getInstance().init(appContext)
        } catch (e: Exception) {
            val msg = "Initialisation FFmpeg impossible : ${e.message ?: e.javaClass.simpleName}"
            lastError = msg
            return InitResult.Failed(msg)
        }

        val ytdlpBin = File(appContext.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
        if (!ytdlpBin.exists() || ytdlpBin.length() <= 0L) {
            val msg = "Binaire yt-dlp introuvable après initialisation (${ytdlpBin.absolutePath})"
            lastError = msg
            return InitResult.Failed(msg)
        }

        initialized = true
        lastError = null
        return InitResult.Ready
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Tente de mettre à jour le binaire yt-dlp vers la dernière version stable
     * (au plus une fois toutes les 12h, ou sur échec d'extraction si [force] = true).
     */
    @Synchronized
    fun tryUpdateYtDlp(force: Boolean = false): Boolean {
        if (ensureInitialized() !is InitResult.Ready) return false
        if (!isNetworkAvailable()) return false
        val now = System.currentTimeMillis()
        if (!force && now - lastUpdateCheckMs < UPDATE_INTERVAL_MS) return false
        lastUpdateCheckMs = now
        return try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(
                context.applicationContext,
                YoutubeDL.UpdateChannel.STABLE
            )
            status == YoutubeDL.UpdateStatus.DONE
        } catch (_: Exception) {
            false
        }
    }

    fun searchFirst(query: String): SearchResult {
        return searchMany(query, limit = 1)
    }

    /** Recherche plusieurs résultats YouTube via `ytsearchN:<requête>`. */
    fun searchMany(query: String, limit: Int = 8): SearchResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return SearchResult.Failure("Requête de recherche vide")
        }
        if (!isNetworkAvailable()) {
            val msg = "Aucune connexion Internet disponible"
            lastError = msg
            return SearchResult.Failure(msg)
        }
        val init = ensureInitialized()
        if (init is InitResult.Failed) {
            return SearchResult.Failure(init.reason)
        }

        tryUpdateYtDlp(force = false)

        val firstAttempt = executeSearch(trimmed, limit)
        if (firstAttempt is SearchResult.Success) {
            return firstAttempt
        }

        // Si l'extraction échoue, tente une mise à jour forcée de yt-dlp puis réessaie une fois.
        if (tryUpdateYtDlp(force = true)) {
            val retryAttempt = executeSearch(trimmed, limit)
            if (retryAttempt is SearchResult.Success) {
                return retryAttempt
            }
            return retryAttempt
        }

        return firstAttempt
    }

    private fun executeSearch(query: String, limit: Int): SearchResult {
        return try {
            val request = YoutubeDLRequest("ytsearch$limit:$query").apply {
                addOption("--dump-single-json")
                addOption("--flat-playlist")
                addOption("--no-warnings")
                addOption("--socket-timeout", "15")
            }
            val response = YoutubeDL.getInstance().execute(request, null, null)
            val hits = parseSearchJson(response.out, query)
            if (hits.isEmpty()) {
                val msg = "Aucun résultat YouTube trouvé pour « $query »"
                lastError = msg
                SearchResult.Failure(msg)
            } else {
                lastError = null
                SearchResult.Success(hits)
            }
        } catch (e: YoutubeDLException) {
            val diagnosed = diagnoseError(e.message, "Erreur yt-dlp pendant la recherche")
            lastError = diagnosed
            SearchResult.Failure(diagnosed)
        } catch (e: Exception) {
            val diagnosed = diagnoseError(e.message, "Erreur technique pendant la recherche (${e.javaClass.simpleName})")
            lastError = diagnosed
            SearchResult.Failure(diagnosed)
        }
    }

    /**
     * Télécharge l'audio complet dans un dossier temporaire isolé, vérifie l'intégrité
     * et la durée via [reader], puis déplace atomiquement le fichier validé dans [outputDir].
     */
    fun downloadAudio(
        webpageUrl: String,
        outputDir: File,
        baseName: String,
        expectedDurationMs: Long = 0L,
        reader: MetadataReader,
        onDownloadedBeforeVerify: () -> Unit = {}
    ): DownloadResult {
        if (!isNetworkAvailable()) {
            val msg = "Aucune connexion Internet disponible"
            lastError = msg
            return DownloadResult.Failure(msg)
        }
        val init = ensureInitialized()
        if (init is InitResult.Failed) {
            return DownloadResult.Failure(init.reason)
        }

        val resolvedUrl = if (webpageUrl.startsWith("ytsearch", ignoreCase = true)) {
            val term = webpageUrl.substringAfter(":", "").trim()
            when (val search = searchFirst(term)) {
                is SearchResult.Success -> search.hits.first().webpageUrl
                is SearchResult.Failure -> return DownloadResult.Failure(search.reason)
            }
        } else {
            webpageUrl
        }

        tryUpdateYtDlp(force = false)

        val firstAttempt = executeDownloadAndVerify(
            resolvedUrl = resolvedUrl,
            outputDir = outputDir,
            baseName = baseName,
            expectedDurationMs = expectedDurationMs,
            reader = reader,
            onDownloadedBeforeVerify = onDownloadedBeforeVerify
        )
        if (firstAttempt is DownloadResult.Success) {
            return firstAttempt
        }

        // En cas d'échec yt-dlp (ex. HTTP 403 / signature YouTube), force une mise à jour et réessaie une fois.
        if (tryUpdateYtDlp(force = true)) {
            return executeDownloadAndVerify(
                resolvedUrl = resolvedUrl,
                outputDir = outputDir,
                baseName = baseName,
                expectedDurationMs = expectedDurationMs,
                reader = reader,
                onDownloadedBeforeVerify = onDownloadedBeforeVerify
            )
        }

        return firstAttempt
    }

    private fun executeDownloadAndVerify(
        resolvedUrl: String,
        outputDir: File,
        baseName: String,
        expectedDurationMs: Long,
        reader: MetadataReader,
        onDownloadedBeforeVerify: () -> Unit = {}
    ): DownloadResult {
        outputDir.mkdirs()
        val stageDir = File(context.cacheDir, "ytdlp_stage/${baseName}_${System.nanoTime()}").apply {
            mkdirs()
        }
        return try {
            val outputTemplate = File(stageDir, "$baseName.%(ext)s").absolutePath
            val request = YoutubeDLRequest(resolvedUrl).apply {
                addOption("--no-playlist")
                addOption("--no-part")
                addOption("--force-overwrites")
                addOption("--no-warnings")
                addOption("--socket-timeout", "20")
                addOption("--retries", "2")
                addOption("-f", "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio/best")
                addOption("-x")
                addOption("--audio-format", "m4a")
                addOption("--audio-quality", "0")
                addOption("-o", outputTemplate)
            }

            YoutubeDL.getInstance().execute(request, null, null)

            val candidate = stageDir.listFiles()
                ?.filter {
                    it.isFile &&
                        it.nameWithoutExtension == baseName &&
                        it.extension.lowercase() in SUPPORTED_AUDIO_EXTENSIONS &&
                        it.length() > 0L
                }
                ?.maxByOrNull { it.length() }

            if (candidate == null) {
                val found = stageDir.listFiles()?.joinToString(", ") { "${it.name}(${it.length()}B)" } ?: "aucun"
                val msg = "yt-dlp/FFmpeg n'a produit aucun fichier audio exploitable (fichiers détectés : $found)"
                lastError = msg
                return DownloadResult.Failure(msg)
            }

            onDownloadedBeforeVerify()

            when (val validation = reader.validateAudioFile(candidate, expectedDurationMs)) {
                is AudioValidationResult.Invalid -> {
                    lastError = validation.reason
                    return DownloadResult.Failure(validation.reason)
                }
                is AudioValidationResult.Valid -> {
                    val ext = candidate.extension.lowercase()
                    val finalFile = moveAtomically(candidate, outputDir, "$baseName.$ext")
                    if (finalFile == null) {
                        val msg = "Impossible de déplacer le fichier audio vers le stockage permanent"
                        lastError = msg
                        return DownloadResult.Failure(msg)
                    }
                    lastError = null
                    return DownloadResult.Success(finalFile, ext)
                }
            }
        } catch (e: YoutubeDLException) {
            val diagnosed = diagnoseError(e.message, "Échec yt-dlp/FFmpeg")
            lastError = diagnosed
            DownloadResult.Failure(diagnosed)
        } catch (e: Exception) {
            val diagnosed = diagnoseError(e.message, "Erreur lors du téléchargement (${e.javaClass.simpleName})")
            lastError = diagnosed
            DownloadResult.Failure(diagnosed)
        } finally {
            stageDir.deleteRecursively()
        }
    }

    private fun moveAtomically(source: File, targetDir: File, finalName: String): File? {
        targetDir.mkdirs()
        // Nettoie d'éventuelles anciennes versions portant le même identifiant de base
        val base = finalName.substringBeforeLast('.')
        targetDir.listFiles()?.filter { it.nameWithoutExtension == base }?.forEach { it.delete() }

        val tempTarget = File(targetDir, "$finalName.tmp")
        val finalTarget = File(targetDir, finalName)
        return try {
            source.inputStream().use { input ->
                tempTarget.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            if (tempTarget.renameTo(finalTarget)) {
                finalTarget
            } else {
                tempTarget.copyTo(finalTarget, overwrite = true)
                tempTarget.delete()
                finalTarget.takeIf { it.exists() && it.length() > 0L }
            }
        } catch (_: Exception) {
            tempTarget.delete()
            null
        }
    }

    private fun parseSearchJson(rawJson: String, fallbackQuery: String): List<YtSearchHit> {
        if (rawJson.isBlank()) return emptyList()
        val root = JSONObject(rawJson)
        val entries: JSONArray = if (root.has("entries")) {
            root.optJSONArray("entries") ?: return emptyList()
        } else {
            JSONArray().apply { put(root) }
        }

        val hits = mutableListOf<YtSearchHit>()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val videoId = entry.optString("id").takeIf { it.isNotBlank() } ?: continue
            val rawTitle = entry.optString("track").takeIf { it.isNotBlank() }
                ?: entry.optString("title").takeIf { it.isNotBlank() }
                ?: fallbackQuery
            val rawArtist = entry.optString("artist").takeIf { it.isNotBlank() }
                ?: entry.optString("uploader").takeIf { it.isNotBlank() }
                ?: entry.optString("channel").takeIf { it.isNotBlank() }
                ?: UNKNOWN_ARTIST
            val durationSec = entry.optDouble("duration", 0.0)
            val durationMs = if (durationSec > 0.0) (durationSec * 1000.0).toLong() else 0L
            val thumb = extractThumbnail(entry, videoId)
            val webpage = entry.optString("webpage_url").takeIf { it.startsWith("http") }
                ?: entry.optString("url").takeIf { it.startsWith("http") }
                ?: "https://www.youtube.com/watch?v=$videoId"
            val cleanedArtist = cleanArtistName(rawArtist).ifBlank { UNKNOWN_ARTIST }
            hits += YtSearchHit(
                videoId = videoId,
                title = cleanYoutubeTitle(rawTitle, cleanedArtist),
                uploader = cleanedArtist,
                durationMs = durationMs,
                thumbnailUrl = thumb,
                webpageUrl = webpage
            )
        }
        return hits
    }

    private fun extractThumbnail(entry: JSONObject, videoId: String): String {
        val direct = entry.optString("thumbnail").takeIf { it.startsWith("http") }
        if (direct != null) return direct
        val thumbs = entry.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            for (i in thumbs.length() - 1 downTo 0) {
                val url = thumbs.optJSONObject(i)?.optString("url")
                if (!url.isNullOrBlank() && url.startsWith("http")) return url
            }
        }
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    companion object {
        private const val UPDATE_INTERVAL_MS = 12L * 60L * 60L * 1000L
        private val SUPPORTED_AUDIO_EXTENSIONS = setOf("m4a", "mp3", "aac", "ogg", "opus", "flac", "wav")
        private val ANSI_REGEX = Regex("\u001B\\[[;\\d]*m")

        fun cleanYoutubeTitle(rawTitle: String, artist: String): String {
            var cleaned = rawTitle
                .replace(Regex("\\((?i)(clip officiel|official video|official audio|audio officiel|lyrics|paroles|visualizer|hd|4k)\\)"), "")
                .replace(Regex("\\[(?i)(clip officiel|official video|official audio|audio officiel|lyrics|paroles|visualizer|hd|4k)]"), "")
                .trim()
            val artistPrefix = "${artist.trim()} - "
            if (artist.isNotBlank() && cleaned.startsWith(artistPrefix, ignoreCase = true)) {
                cleaned = cleaned.substring(artistPrefix.length).trim()
            }
            return cleaned.ifBlank { rawTitle.trim() }
        }

        fun cleanArtistName(rawArtist: String): String =
            rawArtist.replace(Regex("(?i)\\s*-\\s*topic$"), "").trim()

        /** Extrait un message d'erreur compréhensible depuis stderr/exception yt-dlp. */
        fun diagnoseError(rawError: String?, fallback: String): String {
            val cleaned = rawError
                ?.replace(ANSI_REGEX, "")
                ?.lines()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val coreLine = cleaned.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
                ?: cleaned.lastOrNull()
                ?: return fallback

            val lower = coreLine.lowercase()
            return when {
                "403" in lower || "forbidden" in lower ->
                    "Accès refusé par YouTube (HTTP 403) : $coreLine"
                "private video" in lower ->
                    "Vidéo privée sur YouTube"
                "video unavailable" in lower || "not available" in lower && "country" !in lower ->
                    "Vidéo indisponible sur YouTube ($coreLine)"
                "sign in" in lower || "confirm your age" in lower || "cookies" in lower || "login" in lower ->
                    "Contenu YouTube restreint (connexion ou vérification d'âge requise)"
                "copyright" in lower ->
                    "Contenu bloqué pour raisons de droits d'auteur"
                "country" in lower || "geo" in lower ->
                    "Contenu non disponible dans votre pays"
                "ffmpeg" in lower || "ffprobe" in lower || "postprocessing" in lower || "conversion" in lower ->
                    "Échec de conversion FFmpeg : $coreLine"
                "unable to resolve" in lower || "timed out" in lower || "network is unreachable" in lower || "connection" in lower || "ssl" in lower ->
                    "Erreur réseau : $coreLine"
                "requested format" in lower || "no video formats" in lower ->
                    "Aucun flux audio compatible trouvé ($coreLine)"
                else -> coreLine
            }
        }
    }
}
