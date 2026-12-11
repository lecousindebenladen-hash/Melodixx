package com.melodix.app.data

import java.text.Normalizer

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** « Beyoncé » -> « beyonce » : minuscules, sans accents, pour comparer sans tenir compte de la saisie. */
fun normalizeForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace("œ", "oe").replace("Œ", "oe")
        .replace("æ", "ae").replace("Æ", "ae")
        .replace("ß", "ss")
        .lowercase()
        .trim()

data class AlbumHit(val album: String, val artist: String, val artworkPath: String?, val tracks: List<TrackEntity>)
data class ArtistHit(val name: String, val artworkPath: String?, val tracks: List<TrackEntity>)

data class SearchResults(
    val tracks: List<TrackEntity> = emptyList(),
    val albums: List<AlbumHit> = emptyList(),
    val artists: List<ArtistHit> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

/**
 * Index de recherche en mémoire. Les textes sont normalisés une seule fois à la construction,
 * si bien qu'une frappe ne coûte qu'un balayage de chaînes déjà préparées (instantané pour plusieurs milliers de morceaux).
 * Tous les mots saisis doivent être présents (ET), dans n'importe quel ordre.
 */
class SearchIndex(tracks: List<TrackEntity>, playlists: List<PlaylistSummary>) {

    private class TrackEntry(val track: TrackEntity, val title: String, val haystack: String)
    private class AlbumEntry(val hit: AlbumHit, val haystack: String)
    private class ArtistEntry(val hit: ArtistHit, val haystack: String)
    private class PlaylistEntry(val playlist: PlaylistSummary, val name: String)

    private val trackEntries = tracks.map {
        TrackEntry(it, normalizeForSearch(it.title), normalizeForSearch("${it.title} ${it.artist} ${it.album}"))
    }

    private val albumEntries = tracks
        .filter { it.album != UNKNOWN_ALBUM }
        .groupBy { it.album to it.artist }
        .map { (key, list) ->
            AlbumEntry(
                AlbumHit(key.first, key.second, list.firstNotNullOfOrNull { it.artworkPath }, list),
                normalizeForSearch("${key.first} ${key.second}")
            )
        }

    private val artistEntries = tracks
        .filter { it.artist != UNKNOWN_ARTIST }
        .groupBy { it.artist }
        .map { (name, list) ->
            ArtistEntry(ArtistHit(name, list.firstNotNullOfOrNull { it.artworkPath }, list), normalizeForSearch(name))
        }

    private val playlistEntries = playlists.map { PlaylistEntry(it, normalizeForSearch(it.name)) }

    fun search(query: String): SearchResults {
        val tokens = normalizeForSearch(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return SearchResults()

        fun matches(haystack: String) = tokens.all { it in haystack }

        // Les titres qui commencent par la saisie d'abord, puis ceux qui la contiennent, puis les correspondances artiste/album.
        val tracksFound = trackEntries
            .filter { matches(it.haystack) }
            .sortedBy {
                when {
                    it.title.startsWith(tokens[0]) -> 0
                    tokens.all { token -> token in it.title } -> 1
                    else -> 2
                }
            }
            .map { it.track }

        return SearchResults(
            tracks = tracksFound.take(MAX_TRACKS),
            albums = albumEntries.filter { matches(it.haystack) }.map { it.hit }.take(MAX_GROUPS),
            artists = artistEntries.filter { matches(it.haystack) }.map { it.hit }.take(MAX_GROUPS),
            playlists = playlistEntries.filter { matches(it.name) }.map { it.playlist }
        )
    }

    private companion object {
        const val MAX_TRACKS = 200
        const val MAX_GROUPS = 30
    }
}
