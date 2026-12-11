package com.melodix.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.MAX_PLAYLIST_NAME
import com.melodix.app.data.PlaylistSummary
import com.melodix.app.data.normalizePlaylistName
import java.io.File

/** Boîte de dialogue de saisie d'un nom (création / renommage de playlist). */
@Composable
fun NameDialog(
    title: String,
    confirmLabel: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    val valid = normalizePlaylistName(text) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_PLAYLIST_NAME) },
                singleLine = true,
                placeholder = { Text("Nom de la playlist", color = Muted) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, unfocusedBorderColor = Muted
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = valid) {
                Text(confirmLabel, color = if (valid) Accent else Muted, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler", color = Muted) } }
    )
}

/** Choix de la playlist où ajouter un morceau, avec la possibilité d'en créer une nouvelle. */
@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistSummary>,
    onPick: (PlaylistSummary) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("Ajouter à une playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onCreateNew).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = Accent, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Nouvelle playlist…", color = Accent, fontWeight = FontWeight.SemiBold)
                }
                playlists.forEach { playlist ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(playlist) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(playlist.artworkPath?.let { File(it) }, Modifier.size(40.dp), 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(playlist.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(trackCountLabel(playlist.trackCount), color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler", color = Muted) } }
    )
}

fun trackCountLabel(count: Int): String = when (count) {
    0 -> "Aucun morceau"
    1 -> "1 morceau"
    else -> "$count morceaux"
}
