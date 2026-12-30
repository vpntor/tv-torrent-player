package org.tvtorrentplayer.tv.cloudflare

import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpFetch
import org.tvtorrentplayer.tv.vpn.looksLikeChallenge

sealed class RuTrackerDirectFetchResult {
    data class Ok(val html: String) : RuTrackerDirectFetchResult()
    data object NeedClearance : RuTrackerDirectFetchResult()
    data object NeedSignIn : RuTrackerDirectFetchResult()
    data class HttpError(val status: Int, val body: String) : RuTrackerDirectFetchResult()
}

class RuTrackerDirectFetch(
    private val client: RuTrackerHttpClient,
) {

    fun fetchSearchHtml(query: String, clearedOnce: Boolean = false): RuTrackerDirectFetchResult {
        val path = org.tvtorrentplayer.tv.rutracker.VideoForumWhitelist.buildSearchPath(query)
        return fetchPath(path, clearedOnce)
    }

    fun fetchPath(relativePath: String, clearedOnce: Boolean = false): RuTrackerDirectFetchResult {
        val fetch = client.fetch(relativePath)
        return classify(fetch, clearedOnce)
    }

    internal fun classify(fetch: RuTrackerHttpFetch, clearedOnce: Boolean): RuTrackerDirectFetchResult {
        if (fetch.isSuccessful && org.tvtorrentplayer.tv.auth.RuTrackerLoginParser.looksAuthRequired(fetch.body)) {
            return RuTrackerDirectFetchResult.NeedSignIn
        }
        if (fetch.isSuccessful && !clearedOnce && looksLikeChallenge(fetch.statusCode, fetch.body)) {
            return RuTrackerDirectFetchResult.NeedClearance
        }
        if (fetch.isSuccessful) {
            return RuTrackerDirectFetchResult.Ok(fetch.body)
        }
        if (fetch.statusCode == 403) {
            return if (clearedOnce || !needsClearance(fetch)) {
                RuTrackerDirectFetchResult.HttpError(fetch.statusCode, fetch.body)
            } else {
                RuTrackerDirectFetchResult.NeedClearance
            }
        }
        if (needsClearance(fetch)) {
            return RuTrackerDirectFetchResult.NeedClearance
        }
        return RuTrackerDirectFetchResult.HttpError(fetch.statusCode, fetch.body)
    }

    private fun needsClearance(fetch: RuTrackerHttpFetch): Boolean {
        return looksLikeChallenge(fetch.statusCode, fetch.body)
    }
}

internal enum class EmptySearchHtml {
    NothingFound,
    Auth,
    Clearance,
    Unavailable,
}

internal fun classifyEmptySearchHtml(html: String): EmptySearchHtml {
    if (html.contains("hl-tr")) return EmptySearchHtml.NothingFound
    if (html.contains("id=\"tor-tbl\"") && html.contains("Не найдено")) return EmptySearchHtml.NothingFound
    if (
        org.tvtorrentplayer.tv.auth.RuTrackerLoginParser.looksAuthRequired(html) ||
        html.contains("login_username")
    ) {
        return EmptySearchHtml.Auth
    }
    if (looksLikeChallenge(200, html)) return EmptySearchHtml.Clearance
    return EmptySearchHtml.Unavailable
}
