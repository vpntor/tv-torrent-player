package org.tvtorrentplayer.tv.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.HttpCookie

private val Context.ruTrackerSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rutracker_bb_session",
)

data class RuTrackerSession(
    val token: String,
    val expiresAtEpochSec: Long,
) {
    val cookieHeader: String get() = "bb_session=$token"

    override fun toString() = "RuTrackerSession(expiresAtEpochSec=$expiresAtEpochSec)"

    fun isValid(nowEpochSec: Long = System.currentTimeMillis() / 1000): Boolean {
        return token.isNotBlank() && expiresAtEpochSec > nowEpochSec
    }
}

class RuTrackerSessionStore(context: Context) {

    private val dataStore = context.applicationContext.ruTrackerSessionDataStore

    val limitDays: Flow<Int> = dataStore.data.map { it[LIMIT_DAYS] ?: 0 }

    val session: Flow<RuTrackerSession?> = dataStore.data.map { prefs ->
        val token = prefs[KEY_TOKEN].orEmpty()
        if (token.isBlank()) return@map null

        val server = if (prefs[SERVER_EXPIRY] == true) prefs[KEY_EXPIRES] ?: Long.MAX_VALUE else Long.MAX_VALUE
        RuTrackerSession(token, minOf(server, prefs[LOCAL_EXPIRY] ?: Long.MAX_VALUE))
    }

    suspend fun setLimitDays(days: Int, now: Long = System.currentTimeMillis() / 1000) {
        require(days >= 0)
        dataStore.edit {
            if ((it[LOCAL_EXPIRY] ?: Long.MAX_VALUE) <= now) {

                it.remove(KEY_TOKEN)
                it.remove(KEY_EXPIRES)
                it.remove(SERVER_EXPIRY)
            }
            if ((it[LIMIT_DAYS] ?: 0) != days || it[KEY_TOKEN].isNullOrBlank()) {
                it[LIMIT_DAYS] = days
                if (days > 0 && !it[KEY_TOKEN].isNullOrBlank()) it[LOCAL_EXPIRY] = localExpiry(days, now)
                else it.remove(LOCAL_EXPIRY)
            }
        }
    }

    suspend fun saveFromSetCookieHeaders(setCookieHeaders: List<String>, nowEpochSec: Long = System.currentTimeMillis() / 1000) {
        val token = parseBbSession(setCookieHeaders) ?: return
        val expires = parseExpiry(setCookieHeaders, nowEpochSec)
        saveToken(token, expires)
    }

    suspend fun saveToken(token: String, expiresAtEpochSec: Long) {
        if (token.isBlank()) return
        dataStore.edit {
            it[KEY_TOKEN] = token
            it[KEY_EXPIRES] = expiresAtEpochSec
            it[SERVER_EXPIRY] = true
            val days = it[LIMIT_DAYS] ?: 0
            if (days > 0) it[LOCAL_EXPIRY] = localExpiry(days, System.currentTimeMillis() / 1000)
            else it.remove(LOCAL_EXPIRY)
        }
    }

    suspend fun clear() {
        dataStore.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_EXPIRES)
            it.remove(SERVER_EXPIRY)
            it.remove(LOCAL_EXPIRY)
        }
    }

    companion object {
        fun localExpiry(days: Int, now: Long) = if (days > 0) now + days * 86_400L else Long.MAX_VALUE
        private val LIMIT_DAYS = androidx.datastore.preferences.core.intPreferencesKey("session_limit_days")
        private val LOCAL_EXPIRY = longPreferencesKey("session_limit_expires_epoch")
        private val SERVER_EXPIRY = androidx.datastore.preferences.core.booleanPreferencesKey("server_expiry")
        private val KEY_TOKEN = stringPreferencesKey("session_token")
        private val KEY_EXPIRES = longPreferencesKey("session_expires_epoch")

        fun parseBbSession(setCookieHeaders: List<String>): String? {
            for (header in setCookieHeaders) {
                val cookies = runCatching { HttpCookie.parse(header) }.getOrDefault(emptyList())
                for (cookie in cookies) {
                    if (cookie.name != "bb_session") continue
                    val value = cookie.value?.trim().orEmpty()
                    if (value.isEmpty() || value.equals("deleted", ignoreCase = true)) continue
                    if (cookie.hasExpired()) continue
                    return value
                }
            }
            return null
        }

        fun parseExpiry(setCookieHeaders: List<String>, nowEpochSec: Long): Long {
            var best = Long.MAX_VALUE
            for (header in setCookieHeaders) {
                val cookies = runCatching { HttpCookie.parse(header) }.getOrDefault(emptyList())
                for (cookie in cookies) {
                    if (cookie.name != "bb_session") continue
                    if (cookie.maxAge > 0 && cookie.maxAge < Long.MAX_VALUE - nowEpochSec) {
                        best = nowEpochSec + cookie.maxAge
                    }
                }
            }
            return best
        }

    }
}
