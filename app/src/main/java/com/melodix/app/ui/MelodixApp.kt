package com.melodix.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.melodix.app.NowPlaying
import com.melodix.app.data.LibraryViewModel
import com.melodix.app.data.SavedPlaybackState
import com.melodix.app.data.TrackEntity
import com.melodix.app.describePlaybackError
import com.melodix.app.nowPlaying
import com.melodix.app.playQueue
import com.melodix.app.removeFromQueue
import com.melodix.app.restoreQueue
import kotlinx.coroutines.delay

private val Tabs = listOf("Accueil", "Bibliothèque", "Recherche")

@Composable
fun MelodixApp(
    player: Player?,
    library: LibraryViewModel,
    onPickAudio: () -> Unit,
    onTakePhoto: () -> Unit = {},
    onPickPhotoFromGallery: () -> Unit = {},
    onExportPlaylist: (String, List<TrackEntity>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val tracks by library.tracks.collectAsStateWithLifecycle()
    val favorites by library.favorites.collectAsStateWithLifecycle()
    val recentlyPlayed by library.recentlyPlayed.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val importProgress by library.importProgress.collectAsStateWithLifecycle()
    val importSession by library.importSession.collectAsStateWithLifecycle()
    val onlineModeEnabled by library.onlineModeEnabled.collectAsStateWithLifecycle()
    val photoAnalyzing by library.photoAnalyzing.collectAsStateWithLifecycle()
    val discoveredPhotoTracks by library.discoveredPhotoTracks.collectAsStateWithLifecycle()
    val youtubeSearch by library.youtubeSearch.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf(Tabs.first()) }
    var librarySegment by remember { mutableIntStateOf(SEGMENT_TRACKS) }
    var openPlaylistId by remember { mutableStateOf<Long?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(NowPlaying()) }
    var queueTick by remember { mutableIntStateOf(0) }
    var restoredOnce by remember { mutableStateOf(false) }
    var showYoutubeSearch by remember { mutableStateOf(false) }
    var importSheetMinimized by remember { mutableStateOf(false) }

    // Ré-ouvre automatiquement le suivi détaillé lorsqu'une nouvelle session d'import démarre
    LaunchedEffect(importSession?.isRunning) {
        if (importSession?.isRunning == true) {
            importSheetMinimized = false
        }
    }

    // Dialogues : « ajouter ce morceau à une playlist » et « nouvelle playlist (avec ces morceaux) ».
    var trackForPlaylist by remember { mutableStateOf<TrackEntity?>(null) }
    var createWith by remember { mutableStateOf<List<Long>?>(null) }

    // Messages ponctuels du ViewModel (résultat d'import, suppression…).
    LaunchedEffect(library) {
        library.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    // Restaure la file d'attente précédente au démarrage si le service audio est vide.
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        if (!restoredOnce) {
            restoredOnce = true
            if (p.mediaItemCount == 0) {
                val (saved, restoredTracks) = library.loadSavedPlayback()
                if (restoredTracks.isNotEmpty()) {
                    p.restoreQueue(restoredTracks, saved)
                    now = p.nowPlaying()
                    queueTick++
                }
            }
        }
    }

    // Enregistre chaque morceau joué dans l'historique d'écoute récent.
    LaunchedEffect(now.mediaId, now.isPlaying) {
        val id = now.mediaId?.toLongOrNull()
        if (id != null && now.isPlaying) {
            library.recordPlayback(id)
        }
    }

    // Sauvegarde périodiquement la file d'attente et la position de lecture dans DataStore.
    LaunchedEffect(player, now.mediaId, now.isPlaying, now.shuffle, now.repeatMode, queueTick) {
        val p = player ?: return@LaunchedEffect
        fun snapshotAndSave() {
            val ids = List(p.mediaItemCount) { i -> p.getMediaItemAt(i).mediaId.toLongOrNull() }.filterNotNull()
            library.savePlaybackState(
                SavedPlaybackState(
                    queueTrackIds = ids,
                    currentTrackId = p.currentMediaItem?.mediaId?.toLongOrNull(),
                    positionMs = p.currentPosition.coerceAtLeast(0L),
                    shuffle = p.shuffleModeEnabled,
                    repeatMode = p.repeatMode
                )
            )
        }
        snapshotAndSave()
        while (now.isPlaying) {
            delay(3_000)
            snapshotAndSave()
        }
    }

    // Reflète l'état du lecteur (service) dans l'interface et gère les erreurs de lecture sans crash.
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                now = p.nowPlaying()
                queueTick++
            }

            override fun onPlayerError(error: PlaybackException) {
                val reason = describePlaybackError(error)
                val failedId = player?.currentMediaItem?.mediaId?.toLongOrNull()
                if (failedId != null) {
                    library.markTrackUnavailable(failedId, reason)
                } else {
                    library.notifyMessage("Lecture impossible : $reason")
                }
            }
        }
        now = player?.nowPlaying() ?: NowPlaying()
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    fun playFrom(list: List<TrackEntity>, track: TrackEntity) {
        val index = list.indexOfFirst { it.id == track.id }
        if (index >= 0) {
            val started = player?.playQueue(list, index) ?: false
            if (!started) {
                library.notifyMessage("Fichier audio introuvable ou illisible")
                library.verifyFiles(showAlways = false)
            }
        }
    }

    val currentTrack = remember(tracks, now.mediaId) {
        val id = now.mediaId?.toLongOrNull() ?: return@remember null
        tracks?.firstOrNull { it.id == id }
    }

    BackHandler(enabled = openPlaylistId != null) { openPlaylistId = null }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink, surface = Panel, primary = Accent,
            onBackground = Color.White, onSurface = Color.White,
            onSurfaceVariant = Muted
        )
    ) {
        Box(Modifier.fillMaxSize().background(Ink)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                importProgress?.let { (done, total) ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
                        Text("Import local en cours… $done / $total", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { if (total == 0) 0f else done / total.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                            color = Accent, trackColor = Panel
                        )
                    }
                }

                importSession?.takeIf { importSheetMinimized }?.let { session ->
                    Surface(
                        color = Panel,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 6.dp)
                            .clickable { importSheetMinimized = false }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (session.isRunning) {
                                        "Import en cours (${session.completedCount}/${session.total})"
                                    } else {
                                        "Import terminé (${session.succeededCount + session.duplicateCount} ok · ${session.failedCount} échec)"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text("Détails", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Accent)
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = {
                                    if (session.total == 0) 0f else session.completedCount / session.total.toFloat()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                color = Accent,
                                trackColor = Ink
                            )
                        }
                    }
                }

                Column(Modifier.weight(1f).fillMaxWidth()) {
                    val playlistId = openPlaylistId
                    if (playlistId != null) {
                        val playlist by remember(playlistId) { library.playlist(playlistId) }
                            .collectAsStateWithLifecycle(initialValue = null)
                        val playlistTracks by remember(playlistId) { library.playlistTracks(playlistId) }
                            .collectAsStateWithLifecycle(initialValue = null)
                        PlaylistScreen(
                            playlist = playlist,
                            tracks = playlistTracks,
                            now = now,
                            onBack = { openPlaylistId = null },
                            onPlay = { index -> player?.playQueue(playlistTracks.orEmpty(), index) },
                            onShuffle = {
                                val list = playlistTracks.orEmpty().filter { it.isAvailable }
                                if (list.isNotEmpty()) player?.playQueue(list, list.indices.random(), shuffle = true)
                            },
                            onPlayTrack = { track -> playFrom(playlistTracks.orEmpty(), track) },
                            onToggleFavorite = { track -> library.toggleFavorite(track) },
                            onMoveTrack = { track, delta -> library.moveTrackInPlaylist(playlistId, track.id, delta) },
                            onRemoveTrack = { track -> library.removeFromPlaylist(playlistId, track) },
                            onRename = { name -> library.renamePlaylist(playlistId, name) },
                            onExportM3u = { playlist?.let { p -> onExportPlaylist(p.name, playlistTracks.orEmpty()) } },
                            onDelete = { library.deletePlaylist(playlistId); openPlaylistId = null }
                        )
                    } else {
                        when (tab) {
                            "Accueil" -> HomeScreen(
                                tracks = tracks,
                                recentlyPlayed = recentlyPlayed,
                                favorites = favorites,
                                onlineModeEnabled = onlineModeEnabled,
                                photoAnalyzing = photoAnalyzing,
                                onToggleOnlineMode = { library.setOnlineMode(it) },
                                onTakePhoto = onTakePhoto,
                                onPickPhotoFromGallery = onPickPhotoFromGallery,
                                onOpenYoutubeSearch = { showYoutubeSearch = true },
                                onImport = onPickAudio,
                                onOpenFavorites = { tab = "Bibliothèque"; librarySegment = SEGMENT_FAVORITES },
                                onPlayTrack = { list, track -> playFrom(list, track) }
                            )
                            "Bibliothèque" -> LibraryScreen(
                                tracks = tracks,
                                favorites = favorites,
                                playlists = playlists,
                                segment = librarySegment,
                                onSegmentChange = { librarySegment = it },
                                now = now,
                                onImport = onPickAudio,
                                onVerifyFiles = { library.verifyFiles(showAlways = true) },
                                onPlayList = { list -> player?.playQueue(list, 0) },
                                onShuffleList = { list ->
                                    val playable = list.filter { it.isAvailable }
                                    if (playable.isNotEmpty()) player?.playQueue(playable, playable.indices.random(), shuffle = true)
                                },
                                onPlayTrack = { list, track -> playFrom(list, track) },
                                onToggleFavorite = { track -> library.toggleFavorite(track) },
                                onAddToPlaylist = { trackForPlaylist = it },
                                onRemove = { track ->
                                    player?.removeFromQueue(track.id)
                                    library.remove(track)
                                },
                                onCreatePlaylist = { createWith = emptyList() },
                                onOpenPlaylist = { openPlaylistId = it.id }
                            )
                            else -> SearchScreen(
                                tracks = tracks,
                                playlists = playlists,
                                now = now,
                                onlineModeEnabled = onlineModeEnabled,
                                onOpenYoutubeSearch = { initialQuery ->
                                    if (initialQuery.isNotBlank()) {
                                        library.updateYoutubeQuery(initialQuery)
                                        library.searchYoutube(initialQuery)
                                    }
                                    showYoutubeSearch = true
                                },
                                onPlay = { queue, index -> player?.playQueue(queue, index) },
                                onToggleFavorite = { track -> library.toggleFavorite(track) },
                                onAddToPlaylist = { trackForPlaylist = it },
                                onOpenPlaylist = { tab = "Bibliothèque"; librarySegment = SEGMENT_PLAYLISTS; openPlaylistId = it.id }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = now.hasItem) {
                    MiniPlayer(
                        now = now,
                        onOpen = { playerOpen = true },
                        onPlayPause = { player?.let { if (it.isPlaying) it.pause() else it.play() } },
                        onNext = { player?.seekToNextMediaItem() }
                    )
                }
                NavigationBar(containerColor = Ink, contentColor = Color.White) {
                    Tabs.forEach { label ->
                        NavigationBarItem(
                            selected = tab == label,
                            onClick = { tab = label; openPlaylistId = null },
                            icon = {
                                Icon(
                                    when (label) {
                                        "Accueil" -> Icons.Rounded.Home
                                        "Bibliothèque" -> Icons.Rounded.LibraryMusic
                                        else -> Icons.Rounded.Search
                                    },
                                    contentDescription = label
                                )
                            },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent, selectedTextColor = Accent,
                                indicatorColor = Panel, unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }

            // Lecteur plein écran, par-dessus le reste de l'interface.
            if (player != null) {
                AnimatedVisibility(
                    visible = playerOpen && now.hasItem,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it }
                ) {
                    Box(
                        Modifier.fillMaxSize().background(Ink)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .statusBarsPadding().navigationBarsPadding()
                    ) {
                        PlayerScreen(
                            player = player,
                            now = now,
                            isFavorite = currentTrack?.isFavorite == true,
                            queueTick = queueTick,
                            onToggleFavorite = { currentTrack?.let { library.toggleFavorite(it) } },
                            onClose = { playerOpen = false }
                        )
                    }
                }
            }
        }

        trackForPlaylist?.let { track ->
            AddToPlaylistDialog(
                playlists = playlists,
                onPick = { playlist -> library.addToPlaylist(playlist, track); trackForPlaylist = null },
                onCreateNew = { createWith = listOf(track.id); trackForPlaylist = null },
                onDismiss = { trackForPlaylist = null }
            )
        }
        createWith?.let { initialTracks ->
            NameDialog(
                title = "Nouvelle playlist", confirmLabel = "Créer",
                onConfirm = { name ->
                    createWith = null
                    library.createPlaylist(name, initialTracks) { tab = "Bibliothèque"; librarySegment = SEGMENT_PLAYLISTS }
                },
                onDismiss = { createWith = null }
            )
        }

        if (discoveredPhotoTracks.isNotEmpty()) {
            PhotoImportSheet(
                tracks = discoveredPhotoTracks,
                playlists = playlists,
                onToggleTrack = { library.toggleDiscoveredTrack(it) },
                onSelectAll = { library.setAllDiscoveredSelected(it) },
                onDismiss = { library.clearDiscoveredPhotoTracks() },
                onInstall = { target ->
                    library.installSelectedPhotoTracks(target) {
                        tab = "Bibliothèque"
                        librarySegment = SEGMENT_PLAYLISTS
                    }
                }
            )
        }

        if (showYoutubeSearch) {
            YoutubeSearchSheet(
                state = youtubeSearch,
                playlists = playlists,
                onQueryChange = { library.updateYoutubeQuery(it) },
                onSearch = { library.searchYoutube() },
                onToggleTrack = { library.toggleYoutubeResult(it) },
                onSelectAll = { library.setAllYoutubeResultsSelected(it) },
                onDismiss = {
                    showYoutubeSearch = false
                    library.clearYoutubeSearch()
                },
                onInstall = { target ->
                    showYoutubeSearch = false
                    library.installSelectedYoutubeTracks(target) {
                        tab = "Bibliothèque"
                        librarySegment = SEGMENT_PLAYLISTS
                    }
                }
            )
        }

        importSession?.takeIf { !importSheetMinimized }?.let { session ->
            ImportSessionSheet(
                session = session,
                onMinimize = { importSheetMinimized = true },
                onDismiss = { library.dismissImportSession() }
            )
        }
    }
}
