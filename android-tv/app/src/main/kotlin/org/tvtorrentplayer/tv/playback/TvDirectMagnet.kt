package org.tvtorrentplayer.tv.playback

import android.content.Context
import okhttp3.OkHttpClient
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetch
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetchResult
import org.tvtorrentplayer.tv.data.AppSettings
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import org.tvtorrentplayer.tv.rutracker.RuTrackerHeadersProvider
import org.tvtorrentplayer.tv.rutracker.RuTrackerHtmlParser
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class MagnetFetchMode {
    TvDirect,
    HomeNode,
}

fun magnetFetchMode(searchViaHomeNode: Boolean): MagnetFetchMode =
    if (searchViaHomeNode) MagnetFetchMode.HomeNode else MagnetFetchMode.TvDirect

fun topicIdFromReleaseUrl(url: String): String? =
    Regex("""[?&]t=(\d+)""").find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }

sealed class TvMagnetFetch {
    data class Ready(val magnet: String) : TvMagnetFetch()
    data object NeedSignIn : TvMagnetFetch()
    data object NeedClearance : TvMagnetFetch()
    data object Unavailable : TvMagnetFetch()
    data object NoMagnet : TvMagnetFetch()
}

class TvDirectMagnetFetcher(
    private val appContext: Context,
    private val headersProvider: RuTrackerHeadersProvider,
) {
    fun fetch(topicId: String, settings: AppSettings): TvMagnetFetch {
        require(topicId.all { it.isDigit() }) { "topic id must be numeric" }
        val base =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .callTimeout(40, TimeUnit.SECONDS)
                .build()
        val http =
            OfficialRuTrackerProxy.maybeWrapClient(
                base,
                officialProxyEnabled = settings.officialProxyEnabled,
                systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(appContext),
                appContext = appContext,
            )
        val client = RuTrackerHttpClient(headersProvider = headersProvider, client = http)
        val result = try {
            RuTrackerDirectFetch(client).fetchPath("viewtopic.php?t=$topicId")
        } catch (_: IOException) {
            return TvMagnetFetch.Unavailable
        }
        return when (result) {
            is RuTrackerDirectFetchResult.Ok -> {
                val magnet = RuTrackerHtmlParser.extractMagnet(result.html)?.magnetUri
                if (magnet.isNullOrBlank()) TvMagnetFetch.NoMagnet else TvMagnetFetch.Ready(magnet)
            }
            is RuTrackerDirectFetchResult.NeedSignIn -> TvMagnetFetch.NeedSignIn
            is RuTrackerDirectFetchResult.NeedClearance -> TvMagnetFetch.NeedClearance
            is RuTrackerDirectFetchResult.HttpError -> TvMagnetFetch.Unavailable
        }
    }
}
