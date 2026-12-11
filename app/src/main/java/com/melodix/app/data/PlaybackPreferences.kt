package com.melodix.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.playbackDataStore by preferencesDataStore(name = "melodix_playback_state")

data class SavedPlaybackState(
    val queueTrackIds: List<Long> = emptyList(),
    val currentTrackId: Long? = null,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val onlineModeEnabled: Boolean = false
)

/**
 * Persiste l'état de lecture (file d'attente, morceau courant, position, aléatoire, répétition)
 * afin de le restaurer instantanément après fermeture de l'appli ou redémarrage du Galaxy S26.
 */
class PlaybackPreferences(private val context: Context) {
    private object Keys {
        val QUEUE_IDS = stringPreferencesKey("queue_ids")
        val CURRENT_TRACK_ID = longPreferencesKey("current_track_id")
        val POSITION_MS = longPreferencesKey("position_ms")
        val SHUFFLE = booleanPreferencesKey("shuffle")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val ONLINE_MODE = booleanPreferencesKey("online_mode")
    }

    suspend fun load(): SavedPlaybackState {
        val prefs = context.playbackDataStore.data.first()
        val rawIds = prefs[Keys.QUEUE_IDS].orEmpty()
        val ids = if (rawIds.isBlank()) {
            emptyList()
        } else {
            rawIds.split(",").mapNotNull { it.toLongOrNull() }
        }
        return SavedPlaybackState(
            queueTrackIds = ids,
            currentTrackId = prefs[Keys.CURRENT_TRACK_ID],
            positionMs = (prefs[Keys.POSITION_MS] ?: 0L).coerceAtLeast(0L),
            shuffle = prefs[Keys.SHUFFLE] ?: false,
            repeatMode = prefs[Keys.REPEAT_MODE] ?: Player.REPEAT_MODE_OFF,
            onlineModeEnabled = prefs[Keys.ONLINE_MODE] ?: false
        )
    }

    suspend fun save(state: SavedPlaybackState) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.QUEUE_IDS] = state.queueTrackIds.joinToString(",")
            if (state.currentTrackId != null) {
                prefs[Keys.CURRENT_TRACK_ID] = state.currentTrackId
            } else {
                prefs.remove(Keys.CURRENT_TRACK_ID)
            }
            prefs[Keys.POSITION_MS] = state.positionMs.coerceAtLeast(0L)
            prefs[Keys.SHUFFLE] = state.shuffle
            prefs[Keys.REPEAT_MODE] = state.repeatMode
            prefs[Keys.ONLINE_MODE] = state.onlineModeEnabled
        }
    }

    fun observeOnlineMode(): Flow<Boolean> =
        context.playbackDataStore.data.map { it[Keys.ONLINE_MODE] ?: false }

    suspend fun setOnlineMode(enabled: Boolean) {
        context.playbackDataStore.edit { it[Keys.ONLINE_MODE] = enabled }
    }
}
