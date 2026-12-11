package com.melodix.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.TrackEntity
import java.io.File

/** Une entrée du menu ⋮ d'un morceau. */
class RowAction(val label: String, val onClick: () -> Unit)

@Composable
fun TrackRow(
    track: TrackEntity,
    isCurrent: Boolean,
    isPlaying: Boolean,
    actions: List<RowAction>,
    onToggleFavorite: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val alpha = if (track.isAvailable) 1f else 0.45f

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = track.isAvailable, onClick = onClick)
            .padding(start = 22.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
            .alpha(alpha),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(track.artworkPath?.let { File(it) }, Modifier.size(52.dp), 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (isCurrent) Accent else Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (track.isAvailable) {
                    "${track.artist} · ${track.album}"
                } else {
                    "Fichier introuvable · ${track.artist}"
                },
                color = if (track.isAvailable) Muted else Color(0xFFFF8A8A),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!track.isAvailable) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = "Fichier introuvable",
                tint = Color(0xFFFF8A8A),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        } else if (isPlaying) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = "En lecture", tint = Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        if (onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (track.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (track.isFavorite) Accent else Muted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(formatDuration(track.durationMs), color = Muted, fontSize = 12.sp)
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Options", tint = Muted)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        onClick = { menuOpen = false; action.onClick() }
                    )
                }
            }
        }
    }
}
