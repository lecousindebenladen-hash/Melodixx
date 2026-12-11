package com.melodix.app.data

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * Analyse une photographie / capture d'écran via ML Kit OCR pour en extraire des couples (titre, artiste).
 */
class PhotoTrackRecognizer(private val context: Context) {

    suspend fun recognizeLines(imageUri: Uri): List<String> {
        val image = InputImage.fromFilePath(context, imageUri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val visionText = recognizer.process(image).await()
            visionText.text
                .lines()
                .map { it.trim() }
                .filter { it.length >= 2 }
        } finally {
            recognizer.close()
        }
    }

    companion object {
        private val SEPARATORS = listOf(" - ", " – ", " — ", " · ", " | ", " by ")

        /** Transforme les lignes OCR brutes en requêtes structurées (titre, artiste optionnel). */
        fun parseQueries(lines: List<String>): List<ParsedPhotoQuery> {
            val cleaned = lines
                .map { line ->
                    line.replace(Regex("^\\s*\\d+[.)\\-:]?\\s*"), "").trim()
                }
                .filter { line ->
                    line.length >= 2 &&
                        !line.equals("playlist", ignoreCase = true) &&
                        !line.equals("songs", ignoreCase = true) &&
                        !line.equals("tracks", ignoreCase = true)
                }

            val results = mutableListOf<ParsedPhotoQuery>()
            var i = 0
            while (i < cleaned.size) {
                val current = cleaned[i]
                val sep = SEPARATORS.firstOrNull { current.contains(it, ignoreCase = true) }
                if (sep != null) {
                    val parts = current.split(sep, limit = 2)
                    val left = parts.getOrNull(0)?.trim().orEmpty()
                    val right = parts.getOrNull(1)?.trim().orEmpty()
                    if (left.isNotEmpty() && right.isNotEmpty()) {
                        results += ParsedPhotoQuery(
                            rawLine = current,
                            title = left,
                            artist = right
                        )
                        i++
                        continue
                    }
                }

                // Si deux lignes consécutives forment probablement un titre puis un artiste court
                val next = cleaned.getOrNull(i + 1)
                val nextHasSep = next != null && SEPARATORS.any { next.contains(it, ignoreCase = true) }
                if (next != null && !nextHasSep && current.length <= 45 && next.length <= 35 && !next.matches(Regex("\\d+:\\d{2}"))) {
                    results += ParsedPhotoQuery(
                        rawLine = "$current — $next",
                        title = current,
                        artist = next
                    )
                    i += 2
                } else {
                    if (!current.matches(Regex("\\d+:\\d{2}"))) {
                        results += ParsedPhotoQuery(
                            rawLine = current,
                            title = current,
                            artist = null
                        )
                    }
                    i++
                }
            }
            return results.distinctBy { "${normalizeForSearch(it.title)}|${normalizeForSearch(it.artist.orEmpty())}" }
        }
    }
}
