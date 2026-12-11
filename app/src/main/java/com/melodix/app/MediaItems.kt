package com.melodix.app

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.melodix.app.data.SavedPlaybackState
import com.melodix.app.data.TrackEntity
import java.io.File
import java.net.URI

/** Vérifie instantanément qu'un fichier local `file://` existe et n'est pas vide avant envoi à ExoPlayer. */
fun TrackEntity.hasValidFileIfLocalScheme(): Boolean {
    if (!uri.startsWith("file:", ignoreCase = true)) return true
    val path = runCatching { URI(uri).path }.getOrNull()?.takeIf { it.isNotBlank() } ?: return false
    val file = File(path)
    return file.exists() && file.isFile && file.canRead() && file.length() > 1_024L
}

/** Convertit un morceau de la bibliothèque en élément de lecture Media3. L'id du morceau sert de mediaId. */
fun TrackEntity.toMediaItem(): MediaItem {
    val validArtwork = artworkPath?.let { path ->
        File(path).takeIf { it.exists() && it.isFile }?.let { Uri.fromFile(it) }
    }
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(Uri.parse(uri))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(validArtwork)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build()
        )
        .build()
}

/**
 * Remplace la file d'attente par les morceaux disponibles et valides de [tracks] et lance la lecture à [startIndex].
 * Retourne false si aucun morceau lisible n'est disponible.
 */
fun Player.playQueue(tracks: List<TrackEntity>, startIndex: Int, shuffle: Boolean = false): Boolean {
    val playable = tracks.filter { it.isAvailable && it.hasValidFileIfLocalScheme() }
    if (playable.isEmpty()) return false
    val targetTrack = tracks.getOrNull(startIndex)
    val resolvedIndex = targetTrack?.let { t -> playable.indexOfFirst { it.id == t.id } }
        ?.takeIf { it >= 0 } ?: 0

    return runCatching {
        shuffleModeEnabled = shuffle
        setMediaItems(playable.map { it.toMediaItem() }, resolvedIndex, C.TIME_UNSET)
        prepare()
        play()
        true
    }.getOrDefault(false)
}

/** Restaure silencieusement la file d'attente sauvegardée sans lancer automatiquement le son. */
fun Player.restoreQueue(tracks: List<TrackEntity>, saved: SavedPlaybackState) {
    val playable = tracks.filter { it.isAvailable && it.hasValidFileIfLocalScheme() }
    if (playable.isEmpty() || mediaItemCount > 0) return
    val startIndex = saved.currentTrackId?.let { id ->
        playable.indexOfFirst { it.id == id }
    }?.takeIf { it >= 0 } ?: 0

    runCatching {
        shuffleModeEnabled = saved.shuffle
        repeatMode = saved.repeatMode
        setMediaItems(playable.map { it.toMediaItem() }, startIndex, saved.positionMs.coerceAtLeast(0L))
        prepare()
    }
}

/** Retire de la file d'attente courante le morceau portant cet id (s'il y est). */
fun Player.removeFromQueue(trackId: Long) {
    val id = trackId.toString()
    for (i in mediaItemCount - 1 downTo 0) {
        if (getMediaItemAt(i).mediaId == id) removeMediaItem(i)
    }
}

fun describePlaybackError(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Fichier introuvable sur l'appareil"
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Permission d'accès au fichier expirée ou refusée"
    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> "Fichier audio tronqué ou corrompu"
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Fichier audio corrompu ou incomplet"
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Format de conteneur audio non supporté"
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Codec audio non supporté ou décodage impossible"
    PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
    PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "Sortie audio indisponible"
    else -> error.message?.takeIf { it.isNotBlank() } ?: "Erreur de lecture audio (${error.errorCodeName})"
}

/** Instantané de ce qui est en cours de lecture, pour l'interface. */
data class NowPlaying(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
) {
    val hasItem: Boolean get() = mediaId != null
}

fun Player.nowPlaying(): NowPlaying {
    val item = currentMediaItem ?: return NowPlaying(shuffle = shuffleModeEnabled, repeatMode = repeatMode)
    val meta = item.mediaMetadata
    return NowPlaying(
        mediaId = item.mediaId,
        title = meta.title?.toString() ?: "Morceau en lecture",
        artist = meta.artist?.toString() ?: "",
        artworkUri = meta.artworkUri?.toString(),
        isPlaying = isPlaying,
        shuffle = shuffleModeEnabled,
        repeatMode = repeatMode
    )
}

/** Cycle du bouton répétition : désactivée -> toute la file -> un seul morceau -> désactivée. */
fun nextRepeatMode(mode: Int): Int = when (mode) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
    else -> Player.REPEAT_MODE_OFF
}
