package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.TvApplication
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.tvtorrentplayer.tv.playback.StorageGuard
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.series.TorrentFileMeta

enum class TransferFailure {
    USB_MISSING,
    USB_SPACE,
    LARGE_FILE,
    EMPTY,
    SPACE,
    FAILED,
}

data class TransferStart(
    val failure: TransferFailure? = null,

    val usingFreeSpace: Boolean = false,
    val nodeSnapshot: TransferSnapshot? = null,
)

class ReleaseTransfers(private val app: TvApplication) {
    private val node = NodeDownloadClient()

    private val nodeLinks by lazy { app.getSharedPreferences("node_download_urls", android.content.Context.MODE_PRIVATE) }

    internal suspend fun nodeDownloads(base: String) = withContext(Dispatchers.IO) {
        val local = app.localLibrary.catalog()
        DownloadCatalog.remote(base, node.downloads(base)) { hash ->
            nodeLinks.getString("$base/$hash", null)
                ?: local.forHash(hash).firstOrNull { it.releaseUrl.isNotBlank() }?.releaseUrl
        }
    }

    internal fun removeDownloads(items: List<DownloadItem>) =
        app.transferQueue.submitBatch(items.mapTo(mutableSetOf()) { it.work }) {
            app.awaitPlaybackCleanup()
            withContext(Dispatchers.IO) {
                DownloadCatalog.remove(items) { item ->
                    allocation.withLock {
                        val (hash, base) = item.id
                        if (base == null) {
                            app.localLibrary.deleteDownload(hash, item.status.files.keys)
                        } else if (app.storageChoice != "home_node" || app.nodeRepository.configuredBaseUrl.value != base) {
                            TransferFailure.FAILED
                        } else deleteNodeTorrent(base, hash)
                    }
                }
            }
        }

    private suspend fun deleteNodeTorrent(base: String, hash: String): TransferFailure? {
        if (!node.deleteTorrent(base, hash)) return TransferFailure.FAILED
        nodeLinks.edit().remove("$base/${hash.lowercase()}").apply()
        return null
    }

    internal suspend fun snapshot(hash: String, meter: TransferMeter, pinned: DownloadId? = null): TransferSnapshot? = withContext(Dispatchers.IO) {
        if (pinned?.node == null) app.localLibrary.progress(hash, meter)?.let { return@withContext it }
        if (app.storageChoice != "home_node") return@withContext null
        val base = app.nodeRepository.configuredBaseUrl.value ?: throw java.io.IOException()
        if (pinned != null && pinned.node != base) return@withContext null
        node.snapshot(base, hash)
    }

    fun bookmark(
        members: List<ReleaseMember>,
        title: String,
        year: Int?,
        posterUrl: String?,
        selectedIndex: Int,
    ) {
        app.bookmarkRepository.save(members, title, year, posterUrl, selectedIndex)
    }

    suspend fun download(
        magnet: String,
        infoHash: String,
        title: String,
        torrentBytes: ByteArray,
        files: List<TorrentFileMeta>,
        episodeFiles: List<DownloadScopeMap.FileInRelease>,
        kind: DownloadScopeKind,
        season: Int?,
        episodeFileIndex: Int?,
        resumeByte: Long = 0L,
        preferredFileIndex: Int = -1,
        releaseUrl: String = "",
    ): TransferStart {
        val indexes = DownloadScopeMap.indexes(
            kind = kind,
            season = season,
            episodeFileIndex = episodeFileIndex,
            episodes = episodeFiles,
            releaseFileIndexes = files.map { it.index },
        )
        if (indexes.isEmpty()) return TransferStart(TransferFailure.EMPTY)
        val stored = app.settingsRepository.settings.first().saveTargetRaw
        return withContext(Dispatchers.IO) {
            allocation.withLock {
                try {
                    val destination = DeviceVolumes.destination(app, stored, playback = false)
                    when (destination.target) {
                        SaveTarget.HOME_NODE -> postToNode(magnet, infoHash, title, kind, season, indexes, releaseUrl)
                        SaveTarget.TV, SaveTarget.USB -> saveLocal(
                            destination, magnet, infoHash, title, torrentBytes, files, indexes,
                            resumeByte, preferredFileIndex, releaseUrl,
                        )
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    TransferStart(TransferFailure.FAILED)
                }
            }
        }
    }

    internal suspend fun delete(
        infoHash: String,
        files: List<TorrentFileMeta>,
        episodeFiles: List<DownloadScopeMap.FileInRelease>,
        kind: DownloadScopeKind,
        season: Int?,
        episodeFileIndex: Int?,
        pinned: DownloadId? = null,
    ): TransferFailure? {

        app.awaitPlaybackCleanup()
        return withContext(Dispatchers.IO) {
            allocation.withLock {
                val local = if (pinned?.node != null) emptySet() else app.localLibrary.savedIndexes(infoHash)
                val indexes = DownloadScopeMap.indexes(
                    kind, season, episodeFileIndex, episodeFiles,
                    local.toList().ifEmpty { files.map { it.index } },
                )
                if (local.isNotEmpty()) return@withLock app.localLibrary.deleteScope(infoHash, indexes)
                if (app.storageChoice != "home_node") return@withLock TransferFailure.EMPTY
                val base = app.nodeRepository.configuredBaseUrl.value ?: return@withLock TransferFailure.FAILED
                if (pinned != null && pinned.node != base) return@withLock TransferFailure.EMPTY
                if (kind == DownloadScopeKind.ALL) return@withLock deleteNodeTorrent(base, infoHash)
                if (indexes.isEmpty()) return@withLock TransferFailure.EMPTY
                if (node.delete(base, infoHash, indexes)) null else TransferFailure.FAILED
            }
        }
    }

    private suspend fun postToNode(
        magnet: String,
        infoHash: String,
        title: String,
        kind: DownloadScopeKind,
        season: Int?,
        indexes: List<Int>,
        releaseUrl: String,
    ): TransferStart {
        val base = app.nodeRepository.configuredBaseUrl.value ?: return TransferStart(TransferFailure.FAILED)
        val saved = node.start(
            base,
            NodeDownloadRequest(
                magnet = magnet,
                infoHash = infoHash.lowercase(),
                title = title,
                scope = DownloadScopeMap.scopeName(kind),
                season = if (kind == DownloadScopeKind.SEASON) season else null,
                fileIndexes = indexes,
            ),
        )
        if (saved == null) return TransferStart(TransferFailure.FAILED)
        if (releaseUrl.isNotBlank()) nodeLinks.edit().putString("$base/${infoHash.lowercase()}", releaseUrl).apply()
        return TransferStart(nodeSnapshot = saved)
    }

    private suspend fun saveLocal(
        destination: MediaDestination,
        magnet: String,
        infoHash: String,
        title: String,
        torrentBytes: ByteArray,
        files: List<TorrentFileMeta>,
        indexes: List<Int>,
        resumeByte: Long,
        preferredFileIndex: Int,
        releaseUrl: String,
    ): TransferStart {

        val allocated = app.localLibrary.savedIndexes(infoHash)
        val pending = indexes.filterNot { it in allocated }
        if (pending.isEmpty()) return TransferStart()
        val external = destination.target == SaveTarget.USB
        val volume = destination.root ?: return TransferStart(TransferFailure.USB_MISSING)
        val previous = app.localLibrary.allocation(infoHash, volume)
        val root = previous?.root ?: volume
        if (!DeviceVolumes.writable(root)) {
            return TransferStart(if (external) TransferFailure.USB_MISSING else TransferFailure.FAILED)
        }
        val existing = previous?.files.orEmpty()
        val wanted = pending.mapNotNull { index -> files.firstOrNull { it.index == index } }
        val needed = wanted.sumOf { it.sizeBytes.coerceAtLeast(0L) }

        val parts = existing.firstOrNull()?.partBytes ?: if (!external) 0L else {
            DeviceVolumes.partBytes(
                app, root, files.maxOfOrNull { it.sizeBytes } ?: 0L, files.sumOf { it.sizeBytes },
                com.frostwire.jlibtorrent.TorrentInfo(torrentBytes).swig().v2(),
            ) ?: return TransferStart(TransferFailure.LARGE_FILE)
        }
        val free = app.localLibrary.unreserved(root)
        if (external && !StorageGuard.fitsUsb(needed, free)) return TransferStart(TransferFailure.USB_SPACE)
        val allowance = if (needed > 0L) {
            PlaybackDownload.allowance(free, StorageGuard.downloadReserve(free, external), needed)
        } else {
            null
        }
        if (allowance != null && !allowance.accepted) return TransferStart(TransferFailure.SPACE)

        if (allowance?.partial == true && root != DeviceVolumes.tvRoot(app)) return TransferStart(TransferFailure.SPACE)
        val saved = app.localLibrary.enqueue(
            root,
            magnet,
            infoHash,
            title,
            torrentBytes,
            wanted,
            storeBytes = if (allowance?.partial == true) allowance.storeBytes else 0L,
            resumeByte = resumeByte.coerceAtLeast(0L),
            preferredFileIndex = preferredFileIndex,
            releaseUrl = releaseUrl,
            partBytes = parts,
        )
        return if (saved) {
            TransferStart(usingFreeSpace = allowance?.partial == true)
        } else {
            TransferStart(TransferFailure.FAILED)
        }
    }

    companion object {
        private val allocation = Mutex()
    }
}
