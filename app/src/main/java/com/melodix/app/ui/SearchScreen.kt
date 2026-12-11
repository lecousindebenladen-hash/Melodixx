package com.melodix.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.NowPlaying
import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.SearchIndex
import com.melodix.app.data.TrackEntity
import java.io.File

/** Recherche dans la bibliothèque locale (morceaux, albums, artistes, playlists). Fonctionne hors ligne. */
@Composable
fun SearchScreen(
    tracks: List<TrackEntity>?,
    playlists: List<PlaylistSummary>,
    now: NowPlaying,
    onlineModeEnabled: Boolean = false,
    onOpenYoutubeSearch: (initialQuery: String) -> Unit = {},
    onPlay: (queue: List<TrackEntity>, index: Int) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val index = remember(tracks, playlists) { SearchIndex(tracks.orEmpty(), playlists) }
    val results = remember(index, query) { index.search(query) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp)) {
            Text("Recherche", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Titre, artiste, album, playlist…", color = Muted, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Muted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Effacer", tint = Muted)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, unfocusedBorderColor = Panel,
                    focusedContainerColor = Panel, unfocusedContainerColor = Panel
                )
            )
            if (onlineModeEnabled) {
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = { onOpenYoutubeSearch(query) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Panel, contentColor = Accent),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (query.isBlank()) "Rechercher et importer depuis YouTube"
                        else "Rechercher « ${query.trim()} » sur YouTube",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            query.isBlank() -> Hint(
                if (tracks.isNullOrEmpty()) "Ta bibliothèque est vide. Importe des morceaux pour pouvoir les rechercher."
                else "Retrouve instantanément tes morceaux, albums, artistes et playlists. Les accents et les majuscules n'ont pas d'importance."
            )
            results.isEmpty -> Hint("Aucun résultat pour « ${query.trim()} » dans ta bibliothèque.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                item(key = "scope") {
                    Text(
                        "DANS TA BIBLIOTHÈQUE", color = Accent, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp)
                    )
                }
                if (results.tracks.isNotEmpty()) {
                    item(key = "h-tracks") { SectionHeader("Morceaux") }
                    itemsIndexed(results.tracks, key = { _, t -> "t${t.id}" }) { i, track ->
                        val isCurrent = now.mediaId == track.id.toString()
                        TrackRow(
                            track = track,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && now.isPlaying,
                            actions = listOf(
                                RowAction(if (track.isFavorite) "Retirer des favoris" else "Ajouter aux favoris") {
                                    onToggleFavorite(track)
                                },
                                RowAction("Ajouter à une playlist") { onAddToPlaylist(track) }
                            ),
                            onToggleFavorite = { onToggleFavorite(track) },
                            onClick = { keyboard?.hide(); onPlay(results.tracks, i) }
                        )
                    }
                }
                if (results.artists.isNotEmpty()) {
                    item(key = "h-artists") { SectionHeader("Artistes") }
                    items(results.artists, key = { "a${it.name}" }) { artist ->
                        SimpleRow(
                            artwork = artist.artworkPath?.let { File(it) },
                            title = artist.name,
                            subtitle = trackCountLabel(artist.tracks.size),
                            onClick = { keyboard?.hide(); onPlay(artist.tracks, 0) }
                        )
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item(key = "h-albums") { SectionHeader("Albums") }
                    items(results.albums, key = { "b${it.album}|${it.artist}" }) { album ->
                        SimpleRow(
                            artwork = album.artworkPath?.let { File(it) },
                            title = album.album,
                            subtitle = "${album.artist} · ${trackCountLabel(album.tracks.size)}",
                            onClick = { keyboard?.hide(); onPlay(album.tracks, 0) }
                        )
                    }
                }
                if (results.playlists.isNotEmpty()) {
                    item(key = "h-playlists") { SectionHeader("Playlists") }
                    items(results.playlists, key = { "p${it.id}" }) { playlist ->
                        SimpleRow(
                            artwork = playlist.artworkPath?.let { File(it) },
                            title = playlist.name,
                            subtitle = trackCountLabel(playlist.trackCount),
                            onClick = { keyboard?.hide(); onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text, color = Muted, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
    )
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 4.dp)
    )
}

@Composable
private fun SimpleRow(artwork: Any?, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(artwork, Modifier.size(52.dp), 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
