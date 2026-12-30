package org.tvtorrentplayer.tv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.recentDataStore: DataStore<Preferences> by preferencesDataStore(name = "tvtp_recent")

class RecentSearchesRepository(private val context: Context) {

    val recentQueries: Flow<List<String>> = context.recentDataStore.data.map { prefs ->
        prefs[KEY_RECENT]?.split(DELIM)?.filter { it.isNotBlank() } ?: emptyList()
    }

    suspend fun addQuery(query: String) {
        if (query.trim().isEmpty()) return
        context.recentDataStore.edit { prefs ->
            val existing = prefs[KEY_RECENT]?.split(DELIM)?.filter { it.isNotBlank() } ?: emptyList()
            prefs[KEY_RECENT] = queriesAfterAdd(existing, query).joinToString(DELIM)
        }
    }

    suspend fun clear() {
        context.recentDataStore.edit { prefs ->
            val existing = prefs[KEY_RECENT]?.split(DELIM)?.filter { it.isNotBlank() } ?: emptyList()
            val next = withoutQueries(existing)
            if (next.isEmpty()) {
                prefs.remove(KEY_RECENT)
            } else {
                prefs[KEY_RECENT] = next.joinToString(DELIM)
            }
        }
    }

    fun prefixMatches(prefix: String, recent: List<String>): List<String> {
        val p = prefix.trim().lowercase()
        if (p.isEmpty()) return recent.take(10)
        return recent.filter { it.lowercase().startsWith(p) }.take(10)
    }

    companion object {
        private const val MAX_RECENT = 20
        private const val DELIM = "\u001f"
        private val KEY_RECENT = stringPreferencesKey("recent_queries")

        fun withoutQueries(existing: List<String>): List<String> = existing.take(0)

        fun queriesAfterAdd(existing: List<String>, query: String): List<String> {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return existing
            return (listOf(trimmed) + existing.filter { !it.equals(trimmed, ignoreCase = true) })
                .take(MAX_RECENT)
        }
    }
}
