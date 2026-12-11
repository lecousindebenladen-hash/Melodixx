package com.melodix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melodix.app.data.TrackEntity
import java.io.File

@Composable
fun HomeScreen(
    tracks: List<TrackEntity>?,
    recentlyPlayed: List<TrackEntity>,
    favorites: List<TrackEntity>,
    onlineModeEnabled: Boolean,
    photoAnalyzing: Boolean,
    onToggleOnlineMode: (Boolean) -> Unit,
    onTakePhoto: () -> Unit = {},
    onPickPhotoFromGallery: () -> Unit = {},
    onOpenYoutubeSearch: () -> Unit = {},
    onImport: () -> Unit,
    onOpenFavorites: () -> Unit,
    onPlayTrack: (List<TrackEntity>, TrackEntity) -> Unit
) {
    val library = tracks.orEmpty()
    val albumCount = library.map { it.album to it.artist }.distinct().size
    val recentAdded = library.sortedByDescending { it.addedAt }.take(12)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MusicNote, null, tint = Ink, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("melodix", fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                Spacer(Modifier.weight(1f))
                Text(
                    if (onlineModeEnabled) "EN LIGNE" else "HORS LIGNE",
                    color = if (onlineModeEnabled) Accent else Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = onlineModeEnabled,
                    onCheckedChange = onToggleOnlineMode,
                    colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Accent)
                )
            }
            Spacer(Modifier.height(32.dp))
            Text("TA MUSIQUE.\nTON UNIVERS.", fontSize = 31.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.1).sp)
            Spacer(Modifier.height(10.dp))
            Text("Toute ta collection, réunie au même endroit.", color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(26.dp))

            if (tracks != null && tracks.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(
                        Brush.linearGradient(listOf(Color(0xFF313D28), Color(0xFF1B2520), Color(0xFF1C1B24)))
                    ).padding(22.dp)
                ) {
                    Column {
                        Text("COMMENCE ICI", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Spacer(Modifier.height(12.dp))
                        Text("Ajoute tes premiers morceaux", fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
                        Spacer(Modifier.height(7.dp))
                        Text(
                            "Sélectionne les fichiers audio de ton téléphone. Ils restent à leur emplacement.",
                            color = Color(0xFFC5C7C0), fontSize = 13.sp, lineHeight = 19.sp
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = onImport,
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Importer de la musique", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }

        Column(Modifier.padding(horizontal = 22.dp)) {
            if (onlineModeEnabled) {
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel).padding(18.dp)
                ) {
                    Column {
                        Text("MODE EN LIGNE · IMPORT", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Importer depuis une photo ou YouTube", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Analyse une photo de playlist ou recherche directement un morceau sur YouTube pour l'importer en piste complète.",
                            color = Muted, fontSize = 12.sp, lineHeight = 18.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onTakePhoto,
                                enabled = !photoAnalyzing,
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoCamera, null)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (photoAnalyzing) "Analyse…" else "Photo",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            FilledTonalButton(
                                onClick = onPickPhotoFromGallery,
                                enabled = !photoAnalyzing,
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Ink, contentColor = Color.White),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Galerie", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onOpenYoutubeSearch,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Ink, contentColor = Accent),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Search, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Recherche manuelle YouTube", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        if (recentlyPlayed.isNotEmpty()) {
            TrackCarouselSection(
                title = "ÉCOUTÉS RÉCEMMENT",
                items = recentlyPlayed,
                onSelect = { track -> onPlayTrack(recentlyPlayed, track) }
            )
        }

        if (recentAdded.isNotEmpty()) {
            TrackCarouselSection(
                title = "AJOUTÉS RÉCEMMENT",
                items = recentAdded,
                onSelect = { track -> onPlayTrack(recentAdded, track) }
            )
        }

        Column(Modifier.padding(horizontal = 22.dp)) {
            Text("TON ESPACE MUSICAL", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile("Morceaux", "${library.size} au total", Icons.Rounded.Audiotrack, Modifier.weight(1f))
                QuickTile(
                    "Favoris",
                    trackCountLabel(favorites.size),
                    Icons.Rounded.Favorite,
                    Modifier.weight(1f).clickable(onClick = onOpenFavorites)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile("Albums", "$albumCount au total", Icons.Rounded.Album, Modifier.weight(1f))
                QuickTile("Hors ligne", "100 % sur ton S26", Icons.Rounded.LibraryMusic, Modifier.weight(1f))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TrackCarouselSection(
    title: String,
    items: List<TrackEntity>,
    onSelect: (TrackEntity) -> Unit
) {
    Column {
        Text(
            title,
            color = Muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(horizontal = 22.dp)
        )
        Spacer(Modifier.height(13.dp))
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { "$title-${it.id}" }) { track ->
                Column(Modifier.width(132.dp).clickable { onSelect(track) }) {
                    Artwork(track.artworkPath?.let { File(it) }, Modifier.size(132.dp), 16.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(track.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun QuickTile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(17.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(subtitle, color = Muted, fontSize = 11.sp)
    }
}
