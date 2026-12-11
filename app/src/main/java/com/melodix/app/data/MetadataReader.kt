package com.melodix.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

const val UNKNOWN_ARTIST = "Artiste inconnu"
const val UNKNOWN_ALBUM = "Album inconnu"

/** Métadonnées lues dans un fichier audio. */
data class TrackMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkPath: String?
)

sealed interface AudioValidationResult {
    data class Valid(val metadata: TrackMetadata) : AudioValidationResult
    data class Invalid(val reason: String) : AudioValidationResult
}

/**
 * Lit les tags d'un fichier audio (titre, artiste, album, durée, pochette intégrée)
 * et valide l'intégrité des fichiers téléchargés.
 * Toutes les méthodes sont bloquantes : à appeler hors du thread principal.
 */
class MetadataReader(private val context: Context) {

    private val artworkDir: File by lazy {
        File(context.filesDir, "artwork").also { it.mkdirs() }
    }

    /** Vérifie rapidement si le fichier pointé par [uri] existe et est accessible en lecture. */
    fun isAccessible(uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return false
            return file.exists() && file.isFile && file.canRead() && file.length() > MIN_LOCAL_AUDIO_BYTES
        }
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /** Retourne null si le fichier est illisible ou n'est pas un fichier audio exploitable. */
    fun read(uri: Uri): TrackMetadata? {
        if (!isAccessible(uri)) return null
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return null
                retriever.setDataSource(path)
            } else {
                retriever.setDataSource(context, uri)
            }
            extractMetadata(retriever) { displayName(uri) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Valide strictement un fichier audio local téléchargé avant son intégration dans la bibliothèque :
     * - Existence, taille minimale (> 16 Ko)
     * - Piste audio décodable par Android MediaMetadataRetriever
     * - Durée valide et cohérente (rejette les extraits ~30s lorsqu'un morceau complet est attendu)
     */
    fun validateAudioFile(file: File, expectedDurationMs: Long = 0L): AudioValidationResult {
        if (!file.exists() || !file.isFile) {
            return AudioValidationResult.Invalid("Le fichier téléchargé est introuvable sur le disque")
        }
        if (!file.canRead()) {
            return AudioValidationResult.Invalid("Permission de lecture refusée sur le fichier audio")
        }
        val size = file.length()
        if (size <= MIN_DOWNLOADED_AUDIO_BYTES) {
            return AudioValidationResult.Invalid("Fichier téléchargé vide ou trop court ($size octets)")
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            if (hasAudio != null && hasAudio.equals("no", ignoreCase = true)) {
                return AudioValidationResult.Invalid("Le fichier ne contient aucune piste audio")
            }
            val meta = extractMetadata(retriever) { file.nameWithoutExtension }
                ?: return AudioValidationResult.Invalid("Métadonnées audio illisibles ou format non supporté (${file.extension})")

            val durationIssue = validateTrackDuration(meta.durationMs, expectedDurationMs)
            if (durationIssue != null) {
                return AudioValidationResult.Invalid(durationIssue)
            }
            AudioValidationResult.Valid(meta)
        } catch (e: Exception) {
            AudioValidationResult.Invalid(
                "Fichier audio corrompu ou format incompatible (${file.extension}) : ${e.message ?: e.javaClass.simpleName}"
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractMetadata(
        retriever: MediaMetadataRetriever,
        fallbackTitle: () -> String
    ): TrackMetadata? {
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: return null
        if (duration <= 0L) return null

        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackTitle()
        val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }
            ?: UNKNOWN_ARTIST
        val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: UNKNOWN_ALBUM

        return TrackMetadata(title, artist, album, duration, saveArtwork(retriever.embeddedPicture))
    }

    private fun displayName(uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Morceau local"

    /**
     * Enregistre la pochette en JPEG (max. 600 px) dans le stockage privé.
     * Le nom du fichier est le hash des octets d'origine : tous les morceaux d'un même album
     * partagent ainsi un seul fichier.
     */
    private fun saveArtwork(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            val name = MessageDigest.getInstance("MD5").digest(bytes)
                .joinToString("") { "%02x".format(it) } + ".jpg"
            val file = File(artworkDir, name)
            if (!file.exists()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= MAX_ARTWORK_PX &&
                    bounds.outHeight / (sample * 2) >= MAX_ARTWORK_PX
                ) sample *= 2
                val bitmap = BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
                ) ?: return null
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                bitmap.recycle()
            }
            file.absolutePath
        }.getOrNull()
    }

    companion object {
        private const val MAX_ARTWORK_PX = 600
        private const val MIN_LOCAL_AUDIO_BYTES = 1_024L
        private const val MIN_DOWNLOADED_AUDIO_BYTES = 16_384L
        private const val MIN_VALID_DURATION_MS = 5_000L

        /**
         * Vérifie la durée d'un fichier téléchargé. Retourne null si la durée est valide,
         * ou une description explicite de l'anomalie sinon.
         */
        fun validateTrackDuration(durationMs: Long, expectedDurationMs: Long): String? {
            if (durationMs < MIN_VALID_DURATION_MS) {
                return "Durée audio invalide (${durationMs / 1000}s)"
            }
            if (expectedDurationMs >= 60_000L && durationMs < (expectedDurationMs * 65L) / 100L) {
                return "Fichier incomplet ou extrait partiel (${durationMs / 1000}s obtenues sur ${expectedDurationMs / 1000}s attendues)"
            }
            return null
        }
    }
}
