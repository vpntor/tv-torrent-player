package org.tvtorrentplayer.tv.playback.tracks

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.trackPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "tvtp_track_prefs")

class TrackPreferenceStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(releaseKey: String): UserTrackOverride? {
        val raw = context.trackPrefsDataStore.data.map { it[prefKey(releaseKey)] }.first() ?: return null
        return runCatching { json.decodeFromString(StoredTrackPref.serializer(), raw) }.getOrNull()?.toOverride()
    }

    suspend fun save(releaseKey: String, audioStableId: String, textStableId: String?, subtitlesOff: Boolean) {
        val stored = StoredTrackPref(audioStableId, textStableId, subtitlesOff)
        context.trackPrefsDataStore.edit {
            it[prefKey(releaseKey)] = json.encodeToString(stored)
        }
    }

    companion object {

        private fun prefKey(releaseKey: String) = stringPreferencesKey("track_$releaseKey")
    }

    @Serializable
    private data class StoredTrackPref(
        val audioStableId: String,
        val textStableId: String?,
        val subtitlesOff: Boolean,
    ) {
        fun toOverride() = UserTrackOverride(audioStableId, textStableId, subtitlesOff)
    }
}
