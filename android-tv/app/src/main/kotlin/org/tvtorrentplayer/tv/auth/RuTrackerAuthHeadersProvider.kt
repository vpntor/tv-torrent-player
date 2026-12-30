package org.tvtorrentplayer.tv.auth

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.tvtorrentplayer.tv.cloudflare.CfClearance
import org.tvtorrentplayer.tv.cloudflare.CfClearanceStore
import org.tvtorrentplayer.tv.rutracker.RuTrackerHeadersProvider
import org.tvtorrentplayer.tv.rutracker.RuTrackerRequestHeaders

class RuTrackerAuthHeadersProvider(
    private val sessionStore: RuTrackerSessionStore,
    private val clearanceStore: CfClearanceStore,
) : RuTrackerHeadersProvider {

    override fun headers(): RuTrackerRequestHeaders = runBlocking {
        buildHeaders()
    }

    suspend fun buildHeaders(): RuTrackerRequestHeaders {
        val session = sessionStore.session.first()
        val clearance = clearanceStore.snapshot()
        return headersFor(session, clearance)
    }

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        fun headersFor(
            session: RuTrackerSession?,
            clearance: CfClearance?,
        ): RuTrackerRequestHeaders {
            val parts = mutableListOf<String>()
            session?.takeIf { it.isValid() }?.let { parts.add(it.cookieHeader) }
            clearance?.takeIf { it.isValid() }?.token?.let { parts.add("cf_clearance=$it") }
            val ua = clearance?.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT
            return RuTrackerRequestHeaders(cookie = parts.joinToString("; "), userAgent = ua)
        }
    }
}
