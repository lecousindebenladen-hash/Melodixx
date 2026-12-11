package com.melodix.app.data

import com.melodix.app.ui.formatDuration

/** Génère un contenu M3U / M3U8 lisible et portable pour une playlist locale. */
object M3uExporter {
    fun buildPlaylist(name: String, tracks: List<TrackEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#PLAYLIST:${name.replace("\r", "").replace("\n", " ")}")
        for (track in tracks) {
            val seconds = (track.durationMs.coerceAtLeast(0L) / 1000L).toInt()
            val cleanArtist = track.artist.replace(",", " -").replace("\n", " ")
            val cleanTitle = track.title.replace("\n", " ")
            sb.appendLine("#EXTINF:$seconds,$cleanArtist - $cleanTitle")
            sb.appendLine(track.uri)
        }
        return sb.toString()
    }

    fun suggestedFileName(playlistName: String): String {
        val base = playlistName.trim()
            .replace(Regex("[\\/:*?\"<>|]+"), "_")
            .replace(Regex("\\s+"), "_")
            .take(40)
            .ifBlank { "playlist" }
        return "$base.m3u"
    }

    fun summaryLine(track: TrackEntity): String =
        "${track.title} · ${track.artist} (${formatDuration(track.durationMs)})"
}
