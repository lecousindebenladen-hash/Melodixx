package com.melodix.app.data

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val metadataReader = MetadataReader(application)
    private val repository = LibraryRepository(MelodixDatabase.get(application), metadataReader)
    private val photoRecognizer = PhotoTrackRecognizer(application)
    private val playbackPrefs = PlaybackPreferences(application)
    private val onlineImporter = OnlinePhotoImporter(application, MelodixDatabase.get(application), metadataReader)

    /** null tant que la base n'a pas répondu (évite d'afficher « bibliothèque vide » une fraction de seconde). */
    val tracks: StateFlow<List<TrackEntity>?> = repository.tracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val favorites: StateFlow<List<TrackEntity>> = repository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentlyPlayed: StateFlow<List<TrackEntity>> = repository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun playlist(id: Long): Flow<PlaylistEntity?> = repository.playlist(id)
    fun playlistTracks(id: Long): Flow<List<TrackEntity>> = repository.playlistTracks(id)

    /** Progression de l'import local en cours (terminés, total), ou null si aucun import. */
    private val _importProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val importProgress: StateFlow<Pair<Int, Int>?> = _importProgress.asStateFlow()

    /** État détaillé de la session d'importation en ligne (photo ou recherche manuelle). */
    private val _importSession = MutableStateFlow<ImportSessionState?>(null)
    val importSession: StateFlow<ImportSessionState?> = _importSession.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    /** Messages ponctuels à afficher à l'utilisateur. */
    val messages = _messages.receiveAsFlow()

    init {
        // Vérifie silencieusement l'intégrité des fichiers locaux au démarrage.
        viewModelScope.launch {
            val report = repository.verifyLocalFiles()
            if (report.unavailable > 0) {
                _messages.send(report.summary())
            }
        }
    }

    fun verifyFiles(showAlways: Boolean = true) {
        viewModelScope.launch {
            val report = repository.verifyLocalFiles()
            if (showAlways || report.unavailable > 0 || report.restored > 0) {
                _messages.send(report.summary())
            }
        }
    }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty() || _importProgress.value != null) return
        viewModelScope.launch {
            _importProgress.value = 0 to uris.size
            val result = try {
                repository.import(uris) { done, total -> _importProgress.value = done to total }
            } finally {
                _importProgress.value = null
            }
            _messages.send(result.summary())
        }
    }

    fun toggleFavorite(track: TrackEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(track)
        }
    }

    fun recordPlayback(trackId: Long) {
        viewModelScope.launch {
            repository.recordPlayback(trackId)
        }
    }

    fun markTrackUnavailable(trackId: Long, reason: String? = null) {
        viewModelScope.launch {
            repository.markAvailable(trackId, false)
            val msg = if (!reason.isNullOrBlank()) {
                "Lecture impossible : $reason"
            } else {
                "Fichier audio introuvable ou illisible sur l'appareil"
            }
            _messages.send(msg)
        }
    }

    fun notifyMessage(message: String) {
        viewModelScope.launch { _messages.send(message) }
    }

    suspend fun loadSavedPlayback(): Pair<SavedPlaybackState, List<TrackEntity>> {
        val state = playbackPrefs.load()
        val tracks = repository.tracksByIdsOrdered(state.queueTrackIds)
        return state to tracks
    }

    fun savePlaybackState(state: SavedPlaybackState) {
        viewModelScope.launch {
            playbackPrefs.save(state)
        }
    }

    fun remove(track: TrackEntity) {
        viewModelScope.launch {
            repository.remove(track)
            _messages.send("Retiré de la bibliothèque (le fichier n'est pas supprimé)")
        }
    }

    /** Crée une playlist, y ajoute éventuellement des morceaux, puis appelle [onCreated] avec son id. */
    fun createPlaylist(name: String, trackIds: List<Long> = emptyList(), onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.createPlaylist(name, trackIds)
            if (id == null) {
                _messages.send("Le nom de la playlist est vide")
            } else {
                _messages.send("Playlist « ${normalizePlaylistName(name)} » créée")
                onCreated(id)
            }
        }
    }

    fun addToPlaylist(playlist: PlaylistSummary, track: TrackEntity) {
        viewModelScope.launch {
            val added = repository.addToPlaylist(playlist.id, listOf(track.id))
            _messages.send(if (added > 0) "Ajouté à « ${playlist.name} »" else "Déjà dans « ${playlist.name} »")
        }
    }

    fun moveTrackInPlaylist(playlistId: Long, trackId: Long, delta: Int) {
        viewModelScope.launch {
            repository.moveTrackInPlaylist(playlistId, trackId, delta)
        }
    }

    fun removeFromPlaylist(playlistId: Long, track: TrackEntity) {
        viewModelScope.launch { repository.removeFromPlaylist(playlistId, track.id) }
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch {
            if (!repository.renamePlaylist(id, name)) _messages.send("Le nom de la playlist est vide")
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(id)
            _messages.send("Playlist supprimée")
        }
    }

    val onlineModeEnabled: StateFlow<Boolean> = playbackPrefs.observeOnlineMode()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _photoAnalyzing = MutableStateFlow(false)
    val photoAnalyzing: StateFlow<Boolean> = _photoAnalyzing.asStateFlow()

    private val _discoveredPhotoTracks = MutableStateFlow<List<DiscoveredOnlineTrack>>(emptyList())
    val discoveredPhotoTracks: StateFlow<List<DiscoveredOnlineTrack>> = _discoveredPhotoTracks.asStateFlow()

    private val _youtubeSearch = MutableStateFlow(YoutubeSearchState())
    val youtubeSearch: StateFlow<YoutubeSearchState> = _youtubeSearch.asStateFlow()

    /** Panier persistant des morceaux sélectionnés sur YouTube, conservé entre les recherches. */
    private val _selectedYoutubeTracks = MutableStateFlow<List<DiscoveredOnlineTrack>>(emptyList())
    val selectedYoutubeTracks: StateFlow<List<DiscoveredOnlineTrack>> = _selectedYoutubeTracks.asStateFlow()

    fun setOnlineMode(enabled: Boolean) {
        viewModelScope.launch {
            playbackPrefs.setOnlineMode(enabled)
            _messages.send(if (enabled) "Mode en ligne activé" else "Mode hors ligne activé")
        }
    }

    fun analyzePhotoForTracks(imageUri: Uri) {
        if (!onlineModeEnabled.value) {
            viewModelScope.launch { _messages.send("Active d'abord le mode en ligne pour analyser une photo") }
            return
        }
        if (_photoAnalyzing.value) return
        viewModelScope.launch {
            _photoAnalyzing.value = true
            try {
                val lines = photoRecognizer.recognizeLines(imageUri)
                val queries = PhotoTrackRecognizer.parseQueries(lines)
                if (queries.isEmpty()) {
                    _messages.send("Aucun titre ou artiste détecté sur cette photo")
                    _discoveredPhotoTracks.value = emptyList()
                } else {
                    val matches = onlineImporter.findMatches(queries)
                    _discoveredPhotoTracks.value = matches
                    _messages.send("${matches.size} son(s) détecté(s) depuis la photo")
                }
            } catch (e: Exception) {
                _messages.send("Erreur lors de l'analyse de la photo : ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _photoAnalyzing.value = false
            }
        }
    }

    fun toggleDiscoveredTrack(trackId: String) {
        _discoveredPhotoTracks.value = _discoveredPhotoTracks.value.map {
            if (it.id == trackId) it.copy(selected = !it.selected) else it
        }
    }

    fun setAllDiscoveredSelected(selected: Boolean) {
        _discoveredPhotoTracks.value = _discoveredPhotoTracks.value.map { it.copy(selected = selected) }
    }

    fun clearDiscoveredPhotoTracks() {
        _discoveredPhotoTracks.value = emptyList()
    }

    fun updateYoutubeQuery(query: String) {
        _youtubeSearch.value = _youtubeSearch.value.copy(query = query)
    }

    fun searchYoutube(query: String = _youtubeSearch.value.query) {
        if (!onlineModeEnabled.value) {
            viewModelScope.launch { _messages.send("Active d'abord le mode en ligne pour rechercher sur YouTube") }
            return
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _youtubeSearch.value = _youtubeSearch.value.copy(error = "Saisis un titre ou un artiste")
            return
        }
        if (_youtubeSearch.value.isSearching) return
        viewModelScope.launch {
            _youtubeSearch.value = _youtubeSearch.value.copy(
                query = trimmed,
                isSearching = true,
                error = null
            )
            when (val outcome = onlineImporter.searchYoutubeManual(trimmed)) {
                is OnlinePhotoImporter.ManualSearchOutcome.Success -> {
                    // Met uniquement à jour les résultats de recherche : la sélection persistante reste intacte.
                    _youtubeSearch.value = _youtubeSearch.value.copy(
                        isSearching = false,
                        results = outcome.tracks,
                        error = if (outcome.tracks.isEmpty()) "Aucun résultat trouvé" else null
                    )
                }
                is OnlinePhotoImporter.ManualSearchOutcome.Failure -> {
                    _youtubeSearch.value = _youtubeSearch.value.copy(
                        isSearching = false,
                        results = emptyList(),
                        error = outcome.reason
                    )
                }
            }
        }
    }

    fun toggleYoutubeTrackInCart(track: DiscoveredOnlineTrack) {
        _selectedYoutubeTracks.value = SelectionCart.toggle(_selectedYoutubeTracks.value, track)
    }

    fun removeYoutubeTrackFromCart(trackId: String) {
        _selectedYoutubeTracks.value = SelectionCart.removeById(_selectedYoutubeTracks.value, trackId)
    }

    fun setAllCurrentYoutubeResultsSelected(selected: Boolean) {
        val currentResults = _youtubeSearch.value.results
        if (currentResults.isEmpty()) return
        _selectedYoutubeTracks.value = if (selected) {
            SelectionCart.addAll(_selectedYoutubeTracks.value, currentResults)
        } else {
            SelectionCart.removeAll(_selectedYoutubeTracks.value, currentResults.map { it.id }.toSet())
        }
    }

    fun clearYoutubeSelectionCart() {
        _selectedYoutubeTracks.value = emptyList()
    }

    fun installSelectedPhotoTracks(target: PlaylistTarget, onComplete: () -> Unit = {}) {
        val selected = _discoveredPhotoTracks.value.filter { it.selected }
        installOnlineTracks(
            selected = selected,
            target = target,
            clearPhotoTracks = true,
            onComplete = onComplete
        )
    }

    fun installSelectedYoutubeTracks(target: PlaylistTarget, onComplete: () -> Unit = {}) {
        val selected = _selectedYoutubeTracks.value
        installOnlineTracks(
            selected = selected,
            target = target,
            clearYoutubeSelection = true,
            onComplete = onComplete
        )
    }

    /** Pipeline centralisé d'installation utilisé par l'import photo et la recherche manuelle YouTube. */
    fun installOnlineTracks(
        selected: List<DiscoveredOnlineTrack>,
        target: PlaylistTarget,
        clearPhotoTracks: Boolean = false,
        clearYoutubeSelection: Boolean = false,
        onComplete: () -> Unit = {}
    ) {
        if (selected.isEmpty()) {
            viewModelScope.launch { _messages.send("Coche au moins un morceau à installer") }
            return
        }
        if (_importSession.value?.isRunning == true || _importProgress.value != null) {
            viewModelScope.launch { _messages.send("Une importation est déjà en cours") }
            return
        }
        if (clearPhotoTracks) _discoveredPhotoTracks.value = emptyList()
        if (clearYoutubeSelection) _selectedYoutubeTracks.value = emptyList()

        viewModelScope.launch {
            val finalState = try {
                onlineImporter.installSelectedTracks(selected, target) { state ->
                    _importSession.value = state
                }
            } catch (e: Exception) {
                val errState = ImportSessionState(
                    targetLabel = target.displayLabel(),
                    items = selected.map {
                        ImportItemState(
                            track = it,
                            status = TrackImportStatus.FAILED,
                            detail = e.message ?: e.javaClass.simpleName
                        )
                    },
                    isRunning = false,
                    finished = true
                )
                _importSession.value = errState
                errState
            }
            _messages.send(finalState.summaryMessage())
            if (finalState.succeededCount > 0 || finalState.duplicateCount > 0) {
                onComplete()
            }
        }
    }

    fun dismissImportSession() {
        if (_importSession.value?.isRunning != true) {
            _importSession.value = null
        }
    }
}
