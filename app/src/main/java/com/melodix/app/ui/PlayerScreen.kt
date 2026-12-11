package com.melodix.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import com.melodix.app.NowPlaying
import com.melodix.app.nextRepeatMode
import kotlinx.coroutines.delay

/**
 * Lecteur plein écran : pochette, titre, favori, barre de progression interactive, commandes,
 * aléatoire, répétition et file d'attente interactive.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    player: Player,
    now: NowPlaying,
    isFavorite: Boolean,
    queueTick: Int,
    onToggleFavorite: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var sleepRemainingMs by remember { mutableLongStateOf(0L) }

    // Minuterie de mise en veille : décrémente lorsque la lecture est active et met en pause à 0.
    LaunchedEffect(sleepRemainingMs, now.isPlaying) {
        if (sleepRemainingMs <= 0L) return@LaunchedEffect
        while (sleepRemainingMs > 0L) {
            delay(1_000)
            if (now.isPlaying) {
                sleepRemainingMs = (sleepRemainingMs - 1_000L).coerceAtLeast(0L)
                if (sleepRemainingMs == 0L) {
                    player.pause()
                }
            }
        }
    }

    // Rafraîchit la position 3 fois par seconde, uniquement pendant la lecture (économie de batterie).
    LaunchedEffect(player, now.mediaId, now.isPlaying) {
        fun refresh() {
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            if (!dragging) positionMs = player.currentPosition
        }
        refresh()
        while (now.isPlaying) {
            delay(300)
            refresh()
        }
    }

    val fraction = when {
        dragging -> dragFraction
        durationMs > 0 -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
        else -> 0f
    }
    val shownPosition = if (dragging) (dragFraction * durationMs).toLong() else positionMs

    Column(
        Modifier.fillMaxSize().padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Réduire le lecteur", modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.weight(1f))
            Text("EN LECTURE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showSleepDialog = true }) {
                Icon(
                    Icons.Rounded.Bedtime,
                    contentDescription = "Minuterie de mise en veille",
                    tint = if (sleepRemainingMs > 0L) Accent else Muted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(Modifier.weight(0.6f))
        Artwork(now.artworkUri, Modifier.fillMaxWidth().aspectRatio(1f), 26.dp)
        Spacer(Modifier.weight(0.6f))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(now.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(now.artist, fontSize = 16.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (isFavorite) Accent else Muted,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        Slider(
            value = fraction,
            onValueChange = { dragging = true; dragFraction = it },
            onValueChangeFinished = {
                val target = (dragFraction * durationMs).toLong()
                player.seekTo(target)
                positionMs = target
                dragging = false
            },
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = Accent,
                inactiveTrackColor = Panel, disabledThumbColor = Muted, disabledActiveTrackColor = Panel
            )
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(shownPosition), color = Muted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), color = Muted, fontSize = 12.sp)
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.shuffleModeEnabled = !player.shuffleModeEnabled }) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = if (now.shuffle) "Désactiver l'aléatoire" else "Activer l'aléatoire",
                    tint = if (now.shuffle) Accent else Muted
                )
            }
            IconButton(onClick = { player.seekToPrevious() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Précédent", modifier = Modifier.size(38.dp))
            }
            FilledIconButton(
                onClick = { if (player.isPlaying) player.pause() else player.play() },
                modifier = Modifier.size(74.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Ink)
            ) {
                Icon(
                    if (now.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (now.isPlaying) "Pause" else "Lecture",
                    modifier = Modifier.size(42.dp)
                )
            }
            IconButton(onClick = { player.seekToNext() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant", modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = { player.repeatMode = nextRepeatMode(player.repeatMode) }) {
                val on = now.repeatMode != Player.REPEAT_MODE_OFF
                Icon(
                    if (now.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    contentDescription = when (now.repeatMode) {
                        Player.REPEAT_MODE_ONE -> "Répéter le morceau"
                        Player.REPEAT_MODE_ALL -> "Répéter la file"
                        else -> "Répétition désactivée"
                    },
                    tint = if (on) Accent else Muted
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        TextButton(onClick = { showQueue = true }) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = Muted)
            Spacer(Modifier.width(8.dp))
            Text("File d'attente", color = Muted)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showSleepDialog) {
        val options = listOf(
            "15 min" to 15 * 60_000L,
            "30 min" to 30 * 60_000L,
            "45 min" to 45 * 60_000L,
            "60 min" to 60 * 60_000L
        )
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            containerColor = Panel,
            title = { Text("Minuterie de veille", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sleepRemainingMs > 0L) {
                        Text(
                            "Arrêt dans ${formatDuration(sleepRemainingMs)}",
                            color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    options.forEach { (label, ms) ->
                        TextButton(
                            onClick = { sleepRemainingMs = ms; showSleepDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, color = Color.White)
                        }
                    }
                    if (sleepRemainingMs > 0L) {
                        TextButton(
                            onClick = { sleepRemainingMs = 0L; showSleepDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Désactiver la minuterie", color = Color(0xFFFF8A8A))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text("Fermer", color = Muted) }
            }
        )
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = Panel) {
            val queue = remember(queueTick) { List(player.mediaItemCount) { player.getMediaItemAt(it) } }
            Text(
                "File d'attente · ${queue.size}", fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp)
            )
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(queue, key = { index, item -> "${index}_${item.mediaId}" }) { index, item ->
                    val isCurrent = index == player.currentMediaItemIndex
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { player.seekTo(index, C.TIME_UNSET); player.play() }
                            .padding(start = 22.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(item.mediaMetadata.artworkUri?.toString(), Modifier.size(44.dp), 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.mediaMetadata.title?.toString() ?: "Morceau",
                                color = if (isCurrent) Accent else Color.White,
                                fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                item.mediaMetadata.artist?.toString() ?: "",
                                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (queue.size > 1) {
                            IconButton(onClick = { player.removeMediaItem(index) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Retirer de la file", tint = Muted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
