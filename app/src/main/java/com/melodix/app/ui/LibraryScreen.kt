package com.melodix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.NowPlaying
import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.TrackEntity
import java.io.File

const val SEGMENT_TRACKS = 0
const val SEGMENT_FAVORITES = 1
const val SEGMENT_PLAYLISTS = 2

@Composable
fun LibraryScreen(
    tracks: List<TrackEntity>?,
    favorites: List<TrackEntity>,
    playlists: List<PlaylistSummary>,
    segment: Int,
    onSegmentChange: (Int) -> Unit,
    now: NowPlaying,
    onImport: () -> Unit,
    onVerifyFiles: () -> Unit,
    onPlayList: (List<TrackEntity>) -> Unit,
    onShuffleList: (List<TrackEntity>) -> Unit,
    onPlayTrack: (List<TrackEntity>, TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onRemove: (TrackEntity) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (PlaylistSummary) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 22.dp, end = 12.dp, top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bibliothèque", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        tracks == null -> " "
                        tracks.isEmpty() -> "Ta collection personnelle"
                        else -> trackCountLabel(tracks.size)
                    },
                    color = Muted
                )
            }
            IconButton(onClick = onVerifyFiles) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Vérifier les fichiers locaux", tint = Muted)
            }
            FilledTonalIconButton(
                onClick = onCreatePlaylist,
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Panel, contentColor = Accent)
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Nouvelle playlist")
            }
        }
        Spacer(Modifier.height(16.dp))
        SegmentPicker(segment, onSegmentChange)
        Spacer(Modifier.height(8.dp))

        when (segment) {
            SEGMENT_PLAYLISTS -> PlaylistList(playlists, onCreatePlaylist, onOpenPlaylist)
            SEGMENT_FAVORITES -> {
                if (favorites.isEmpty()) {
                    EmptyFavorites()
                } else {
                    TrackCollectionView(
                        list = favorites,
                        now = now,
                        showImportButton = false,
                        onImport = onImport,
                        onPlayAll = { onPlayList(favorites) },
                        onShuffle = { onShuffleList(favorites) },
                        onPlayTrack = { onPlayTrack(favorites, it) },
                        onToggleFavorite = onToggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        onRemove = onRemove
                    )
                }
            }
            else -> {
                when {
                    tracks == null -> Unit
                    tracks.isEmpty() -> EmptyLibrary(onImport)
                    else -> TrackCollectionView(
                        list = tracks,
                        now = now,
                        showImportButton = true,
                        onImport = onImport,
                        onPlayAll = { onPlayList(tracks) },
                        onShuffle = { onShuffleList(tracks) },
                        onPlayTrack = { onPlayTrack(tracks, it) },
                        onToggleFavorite = onToggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        onRemove = onRemove
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCollectionView(
    list: List<TrackEntity>,
    now: NowPlaying,
    showImportButton: Boolean,
    onImport: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onRemove: (TrackEntity) -> Unit
) {
    Row(
        Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onPlayAll,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(4.dp))
            Text("Tout lire", fontWeight = FontWeight.Bold)
        }
        FilledTonalButton(
            onClick = onShuffle,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Panel, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Shuffle, null)
            Spacer(Modifier.width(4.dp))
            Text("Aléatoire", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        if (showImportButton) {
            TextButton(onClick = onImport) { Text("Ajouter", color = Accent, fontWeight = FontWeight.Bold) }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(list, key = { it.id }) { track ->
            val isCurrent = now.mediaId == track.id.toString()
            TrackRow(
                track = track,
                isCurrent = isCurrent,
                isPlaying = isCurrent && now.isPlaying,
                actions = listOf(
                    RowAction(if (track.isFavorite) "Retirer des favoris" else "Ajouter aux favoris") {
                        onToggleFavorite(track)
                    },
                    RowAction("Ajouter à une playlist") { onAddToPlaylist(track) },
                    RowAction("Retirer de la bibliothèque") { onRemove(track) }
                ),
                onToggleFavorite = { onToggleFavorite(track) },
                onClick = { onPlayTrack(track) }
            )
        }
    }
}

@Composable
private fun SegmentPicker(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(horizontal = 22.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(3.dp)
    ) {
        listOf("Morceaux", "Favoris", "Playlists").forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) Ink else Panel)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) Accent else Muted
                )
            }
        }
    }
}

@Composable
private fun PlaylistList(
    playlists: List<PlaylistSummary>,
    onCreate: () -> Unit,
    onOpen: (PlaylistSummary) -> Unit
) {
    if (playlists.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = Muted, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text("Aucune playlist", fontWeight = FontWeight.SemiBold)
                Text("Regroupe tes morceaux comme tu veux.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onCreate,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Créer une playlist", fontWeight = FontWeight.Bold) }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(playlist) }
                        .padding(start = 22.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Artwork(playlist.artworkPath?.let { File(it) }, Modifier.size(56.dp), 12.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(trackCountLabel(playlist.trackCount), color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun EmptyFavorites() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.FavoriteBorder, null, tint = Muted, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Aucun favori", fontWeight = FontWeight.SemiBold)
            Text("Touche le cœur d'un morceau pour le retrouver ici.", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = Muted, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Ta bibliothèque est vide", fontWeight = FontWeight.SemiBold)
            Text("Importe des fichiers pour commencer.", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onImport) { Text("Importer des morceaux") }
        }
    }
}
