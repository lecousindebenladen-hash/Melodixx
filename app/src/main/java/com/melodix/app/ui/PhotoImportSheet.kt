package com.melodix.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.DiscoveredOnlineTrack
import com.melodix.app.data.MAX_PLAYLIST_NAME
import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.PlaylistTarget
import com.melodix.app.data.normalizePlaylistName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoImportSheet(
    tracks: List<DiscoveredOnlineTrack>,
    playlists: List<PlaylistSummary>,
    onToggleTrack: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onInstall: (PlaylistTarget) -> Unit
) {
    val selectedCount = tracks.count { it.selected }
    var askPlaylistStep by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        if (!askPlaylistStep) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Sons détectés (${tracks.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onSelectAll(selectedCount != tracks.size) }) {
                        Text(
                            if (selectedCount == tracks.size) "Tout décocher" else "Tout cocher",
                            color = Accent,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Muted)
                    }
                }
                Text(
                    "Par défaut, tous les sons sont cochés. Décoche ceux que tu ne veux pas installer.",
                    color = Muted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
            }

            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                items(tracks, key = { it.id }) { item ->
                    OnlineTrackSelectRow(item = item, onToggle = { onToggleTrack(item.id) })
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Annuler", color = Muted)
                }
                Button(
                    onClick = { askPlaylistStep = true },
                    enabled = selectedCount > 0,
                    modifier = Modifier.weight(1.4f),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Installer ($selectedCount)", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            PlaylistTargetStep(
                playlists = playlists,
                onBack = { askPlaylistStep = false },
                onConfirm = onInstall
            )
        }
    }
}

@Composable
fun OnlineTrackSelectRow(
    item: DiscoveredOnlineTrack,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = item.selected,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = Ink)
        )
        Artwork(item.artworkUrl, Modifier.size(46.dp), 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val durationText = if (item.durationMs > 0L) " · ${formatDuration(item.durationMs)}" else ""
            Text(
                "${item.artist}$durationText",
                color = Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.alreadyInstalled) {
                Text(
                    "Déjà présent dans la bibliothèque",
                    color = Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    item.sourceLabel,
                    color = Accent.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (!item.detectionNote.isNullOrBlank()) {
                Text(
                    item.detectionNote,
                    color = Color(0xFFFFB74D),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Étape partagée : choix d'une nouvelle playlist ou d'une playlist existante. */
@Composable
fun PlaylistTargetStep(
    playlists: List<PlaylistSummary>,
    onBack: () -> Unit,
    onConfirm: (PlaylistTarget) -> Unit
) {
    var createNewMode by remember { mutableStateOf(true) }
    var newPlaylistName by remember { mutableStateOf("") }
    var chosenPlaylistId by remember(playlists) { mutableStateOf(playlists.firstOrNull()?.id) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
        Text("Destination des sons", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "Choisis le nom de la nouvelle playlist à créer ou sélectionne une playlist existante.",
            color = Muted,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = createNewMode,
                onClick = { createNewMode = true },
                label = { Text("Nouvelle playlist") }
            )
            if (playlists.isNotEmpty()) {
                FilterChip(
                    selected = !createNewMode,
                    onClick = { createNewMode = false },
                    label = { Text("Playlist existante") }
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (createNewMode) {
            OutlinedTextField(
                value = newPlaylistName,
                onValueChange = { newPlaylistName = it.take(MAX_PLAYLIST_NAME) },
                singleLine = true,
                label = { Text("Nom de la playlist") },
                placeholder = { Text("Ex. Soirée, Workout…", color = Muted) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent,
                    unfocusedBorderColor = Muted
                )
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                playlists.forEach { pl ->
                    val selected = pl.id == chosenPlaylistId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { chosenPlaylistId = pl.id }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { chosenPlaylistId = pl.id },
                            colors = RadioButtonDefaults.colors(selectedColor = Accent)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(pl.name, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Retour", color = Muted)
            }
            val validTarget: PlaylistTarget? = if (createNewMode) {
                normalizePlaylistName(newPlaylistName)?.let { PlaylistTarget.NewPlaylist(it) }
            } else {
                playlists.firstOrNull { it.id == chosenPlaylistId }?.let {
                    PlaylistTarget.ExistingPlaylist(it.id, it.name)
                }
            }
            Button(
                onClick = { validTarget?.let(onConfirm) },
                enabled = validTarget != null,
                modifier = Modifier.weight(1.4f),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Valider et installer", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}
