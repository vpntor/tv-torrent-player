package org.tvtorrentplayer.tv.ui.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.download.DownloadCatalog
import org.tvtorrentplayer.tv.download.DownloadId
import org.tvtorrentplayer.tv.download.DownloadItem
import org.tvtorrentplayer.tv.download.LibraryEntry
import org.tvtorrentplayer.tv.download.ReleaseTransfers
import org.tvtorrentplayer.tv.download.TransferMeter
import org.tvtorrentplayer.tv.download.TransferPhase

internal data class DownloadRow(val item: DownloadItem, val title: DownloadTitle, val deleting: Boolean)
internal data class DownloadList(
    val rows: List<DownloadRow>,
    val loading: Boolean,
    val nodeUnavailable: Boolean,
    val phonePreparing: Boolean = false,
)

internal class DownloadsFeed(private val app: TvApplication, private val transfers: ReleaseTransfers) {
    private data class NodeList(
        val items: List<DownloadItem> = emptyList(),
        val loading: Boolean = false,
        val unavailable: Boolean = false,
    )

    fun observe() = flow {
        val titles = DownloadTitles.read(app)
        val cache = mutableMapOf<DownloadId, Pair<DownloadItem, DownloadTitle>>()
        combine(local(), remote(), app.transferQueue.pending) { local, node, pending ->
            val rows = (local + node.items).map { item ->
                val title = cache[item.id]?.takeIf { (old, _) ->
                    old.releaseUrl == item.releaseUrl && old.title == item.title && old.sizeBytes == item.sizeBytes
                }?.second ?: titles.resolve(item).also { cache[item.id] = item to it }
                val linked = if (title.selected.url == item.releaseUrl) item else item.copy(releaseUrl = title.selected.url)
                DownloadRow(linked, title, pending.any { it.deleting && it.overlaps(linked.work) })
            }
            DownloadList(rows, node.loading, node.unavailable, pending.any { it.fromPhone })
        }.distinctUntilChanged().collect { emit(it) }
    }.flowOn(Dispatchers.IO)

    private fun local() = flow {
        val library = app.localLibrary
        val meters = mutableMapOf<DownloadId, TransferMeter>()
        var previous: List<LibraryEntry>? = null
        var rows = emptyList<DownloadItem>()
        while (true) {
            val entries = library.catalog()
            if (previous !== entries) {
                rows = DownloadCatalog.local(entries, library::onTv)
                previous = entries
                emit(rows)
            }
            val jobs = app.transferQueue.pending.value
            rows = rows.map { item ->
                if (jobs.any { it.deleting && it.overlaps(item.work) }) return@map item
                val meter = meters.getOrPut(item.id) { TransferMeter() }
                try {
                    library.progress(item.id.hash, meter)?.let { item.copy(status = it) } ?: item
                } catch (_: Exception) {
                    val failure = item.status.total.copy(phase = TransferPhase.FAILED)
                    item.copy(status = item.status.copy(total = failure))
                }
            }
            if (previous === library.catalog()) emit(rows)
            delay(1500)
        }
    }

    private fun remote() = flow {
        if (app.storageChoice != "home_node") {
            emit(NodeList())
            return@flow
        }
        emit(NodeList(loading = true))
        while (true) {
            val base = app.nodeRepository.configuredBaseUrl.value
            val result = try {
                NodeList(transfers.nodeDownloads(requireNotNull(base)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                NodeList(unavailable = true)
            }
            emit(result)
            delay(4000)
        }
    }
}
