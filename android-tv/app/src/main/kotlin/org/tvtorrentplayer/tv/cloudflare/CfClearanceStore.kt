package org.tvtorrentplayer.tv.cloudflare

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.cfClearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rutracker_cf_clearance",
)

data class CfClearance(
    val token: String,
    val userAgent: String,
    val expiresAtEpochSec: Long,
) {
    fun isValid(nowEpochSec: Long = System.currentTimeMillis() / 1000): Boolean {
        return token.isNotBlank() && userAgent.isNotBlank() && expiresAtEpochSec > nowEpochSec
    }
}

class CfClearanceStore(context: Context) {

    private val dataStore = context.applicationContext.cfClearanceDataStore

    suspend fun snapshot(): CfClearance? {
        val prefs = dataStore.data.first()
        val token = prefs[KEY_TOKEN].orEmpty()
        val ua = prefs[KEY_USER_AGENT].orEmpty()
        if (token.isBlank() || ua.isBlank()) return null
        return CfClearance(token, ua, prefs[KEY_EXPIRES] ?: 0L)
    }

    suspend fun save(token: String, userAgent: String, expiresAtEpochSec: Long) {
        if (token.isBlank() || userAgent.isBlank()) return
        dataStore.edit {
            it[KEY_TOKEN] = token
            it[KEY_USER_AGENT] = userAgent
            it[KEY_EXPIRES] = expiresAtEpochSec
        }
    }

    suspend fun clear() {
        dataStore.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_USER_AGENT)
            it.remove(KEY_EXPIRES)
        }
    }

    companion object {
        private val KEY_TOKEN = stringPreferencesKey("cf_token")
        private val KEY_USER_AGENT = stringPreferencesKey("cf_user_agent")
        private val KEY_EXPIRES = longPreferencesKey("cf_expires_epoch")

        fun parseCfClearance(cookieHeader: String?): String? {
            if (cookieHeader.isNullOrBlank()) return null
            for (part in cookieHeader.split(";")) {
                val trimmed = part.trim()
                if (trimmed.startsWith("cf_clearance=")) {
                    return trimmed.removePrefix("cf_clearance=").trim().takeIf { it.isNotEmpty() }
                }
            }
            return null
        }

        const val DEFAULT_TTL_SEC = 30L * 24 * 60 * 60
    }
}
