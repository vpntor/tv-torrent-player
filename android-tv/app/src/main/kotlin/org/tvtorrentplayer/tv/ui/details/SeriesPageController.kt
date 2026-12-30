package org.tvtorrentplayer.tv.ui.details

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.network.ApiCallResult
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.playback.TvDirectMagnetFetcher
import org.tvtorrentplayer.tv.playback.TvMagnetFetch
import org.tvtorrentplayer.tv.playback.magnetFetchMode
import org.tvtorrentplayer.tv.playback.MagnetFetchMode
import org.tvtorrentplayer.tv.playback.topicIdFromReleaseUrl
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SeriesSeason
import org.tvtorrentplayer.tv.series.EpisodeListStore
import org.tvtorrentplayer.tv.series.EpisodeRowText
import org.tvtorrentplayer.tv.series.InfoHashHex
import org.tvtorrentplayer.tv.series.SeriesCatalog
import org.tvtorrentplayer.tv.series.SeriesMetadataReader
import org.tvtorrentplayer.tv.series.StoredSlot
import org.tvtorrentplayer.tv.series.TorrentMetadata
import java.io.File

data class SeriesPage(
    val metadata: TorrentMetadata,
    val seasons: List<SeriesSeason>,
    val magnet: String,
    val releaseUrl: String,
)

class SeriesPageController(private val app: TvApplication) {
    private val nodeApi = NodeApi()
    private val episodeLists = EpisodeListStore(File(app.filesDir, "series-meta"))

    fun saved(member: ReleaseMember): SeriesPage? {
        val stored = episodeLists.read(member.url) ?: return null
        if (stored.seasons.isEmpty()) return null
        return SeriesPage(
            metadata = TorrentMetadata(
                infoHash = stored.infoHash,
                files = emptyList(),
                torrentBytes = ByteArray(0),
            ),
            seasons = stored.seasons,
            magnet = stored.magnet,
            releaseUrl = member.url,
        )
    }

    suspend fun load(member: ReleaseMember, downloadHash: String? = null): SeriesPage? {
        val magnet = if (downloadHash == null) resolveMagnet(member) ?: return null
            else downloadMagnet(downloadHash, member.url)
        val metadata = withContext(Dispatchers.IO) {
            val reader = SeriesMetadataReader(app)
            val local = (downloadHash ?: app.localLibrary.savedHash(member.url))?.let(app.localLibrary::entryWithMetadata)
            local?.let { runCatching { reader.saved(it.infoHash, File(it.torrentPath)) }.getOrNull() }
                ?: reader.read(magnet)
        } ?: return null
        val seasons = SeriesCatalog.seasons(metadata.files)
        if (member.url.isNotBlank()) {
            if (seasons.isNotEmpty()) {
                episodeLists.write(member.url, metadata.infoHash, magnet, seasons)
            } else {
                episodeLists.remove(member.url)
            }
        }
        if (seasons.isNotEmpty() && member.url.isNotBlank()) {
            val slots = SeriesCatalog.episodesInOrder(seasons).map { episode ->
                StoredSlot(
                    fileIndex = episode.fileIndex,
                    season = episode.season,
                    episode = episode.episode ?: 0,
                    label = EpisodeRowText.title(
                        episode.season,
                        episode.episode,
                        episode.episodeEnd,
                        episode.path,
                    ),
                )
            }
            app.episodeProgress.savePlan(member.url, metadata.infoHash, slots)
        }
        return SeriesPage(metadata, seasons, magnet, member.url)
    }

    internal suspend fun downloadMagnet(hash: String, url: String): String {
        app.localLibrary.catalog().firstOrNull { it.infoHash.equals(hash, true) }?.let { return it.magnet }
        episodeLists.read(url)?.takeIf { it.infoHash.equals(hash, true) }?.let { return it.magnet }
        val previous = app.continueWatchingRepository.get(url)?.magnet_uri
        if (previous != null && InfoHashHex.fromMagnet(previous) == hash) return previous
        return "magnet:?xt=urn:btih:$hash"
    }

    private suspend fun resolveMagnet(member: ReleaseMember): String? {
        app.localLibrary.savedMagnet(member.url)?.let { return it }
        val saved = app.continueWatchingRepository.get(member.url)?.magnet_uri
        if (!saved.isNullOrBlank()) return saved
        val settings = app.settingsRepository.settings.first()
        if (magnetFetchMode(settings.searchViaHomeNode) == MagnetFetchMode.HomeNode) {
            val base = app.nodeRepository.configuredBaseUrl.value ?: return null
            return when (val result = nodeApi.magnet(base, member.url, includeTorrent = false)) {
                is ApiCallResult.Ok -> result.data.magnet.takeIf { it.isNotBlank() }
                is ApiCallResult.Err -> null
            }
        }
        val topicId = topicIdFromReleaseUrl(member.url) ?: return null
        val fetched = withContext(Dispatchers.IO) {
            TvDirectMagnetFetcher(app, app.ruTrackerAuthHeadersProvider).fetch(topicId, settings)
        }
        return (fetched as? TvMagnetFetch.Ready)?.magnet
    }
}
