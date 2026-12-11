package com.melodix.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.NowPlaying
import com.melodix.app.data.PlaylistEntity
import com.melodix.app.data.TrackEntity
import java.io.File

@Composable
fun PlaylistScreen(
    playlist: PlaylistEntity?,
    tracks: List<TrackEntity>?,
    now: NowPlaying,
    onBack: () -> Unit,
    onPlay: (index: Int) -> Unit,
    onShuffle: () -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onMoveTrack: (TrackEntity, Int) -> Unit,
    onRemoveTrack: (TrackEntity) -> Unit,
    onRename: (String) -> Unit,
    onExportM3u: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val list = tracks.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour") }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Options de la playlist") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Renommer") }, onClick = { menuOpen = false; renaming = true })
                    DropdownMenuItem(text = { Text("Exporter en M3U") }, onClick = { menuOpen = false; onExportM3u() })
                    DropdownMenuItem(text = { Text("Supprimer la playlist") }, onClick = { menuOpen = false; confirmDelete = true })
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Artwork(
                        list.firstOrNull { it.artworkPath != null }?.artworkPath?.let { File(it) },
                        Modifier.size(180.dp), 20.dp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        playlist?.name ?: " ", fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(trackCountLabel(list.size), color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    if (list.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onPlay(0) },
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null)
                                Spacer(Modifier.width(4.dp))
                                Text("Lecture", fontWeight = FontWeight.Bold)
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
                        }
                    } else if (tracks != null) {
                        Text(
                            "Cette playlist est vide.\nAjoute des morceaux depuis la Bibliothèque (menu ⋮ d'un morceau).",
                            color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 19.sp
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            itemsIndexed(list, key = { _, t -> t.id }) { index, track ->
                val isCurrent = now.mediaId == track.id.toString()
                val actions = buildList {
                    if (index > 0) add(RowAction("Monter dans la playlist") { onMoveTrack(track, -1) })
                    if (index < list.lastIndex) add(RowAction("Descendre dans la playlist") { onMoveTrack(track, 1) })
                    add(RowAction("Retirer de la playlist") { onRemoveTrack(track) })
                }
                TrackRow(
                    track = track,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && now.isPlaying,
                    actions = actions,
                    onToggleFavorite = { onToggleFavorite(track) },
                    onClick = { onPlayTrack(track) }
                )
            }
        }
    }

    if (renaming && playlist != null) {
        NameDialog(
            title = "Renommer la playlist", confirmLabel = "Renommer", initial = playlist.name,
            onConfirm = { renaming = false; onRename(it) },
            onDismiss = { renaming = false }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Panel,
            title = { Text("Supprimer la playlist ?", fontWeight = FontWeight.Bold) },
            text = { Text("Les morceaux restent dans ta bibliothèque.", color = Muted) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Supprimer", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler", color = Muted) } }
        )
    }
}
