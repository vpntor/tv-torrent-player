package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.CancellationException
import java.io.File

private val infoHashPattern = Regex("[0-9a-fA-F]{40}")
internal fun validDownloadHash(hash: String) = hash.matches(infoHashPattern)

private const val DOWNLOAD_PREFIX = "tvtp://download/"
internal fun downloadUrl(hash: String) = DOWNLOAD_PREFIX + hash.lowercase()
internal fun isDownloadUrl(url: String) = url.startsWith(DOWNLOAD_PREFIX)
internal fun LibraryEntry.matchesRelease(url: String) = url.isNotBlank() &&
    (url == releaseUrl || url == downloadUrl(infoHash))

internal data class DownloadId(val hash: String, val node: String? = null)

internal data class DownloadItem(
    val id: DownloadId,
    val title: String,
    val releaseUrl: String,
    val sizeBytes: Long?,
    val status: TransferSnapshot,
) {
    val work get() = TransferWork(releaseUrl, null, deleting = true, download = id)
}

internal object DownloadCatalog {

    fun local(entries: List<LibraryEntry>, onTv: (File) -> Boolean): List<DownloadItem> =
        entries.asReversed().groupBy { it.infoHash.lowercase() }.map { (hash, copies) ->
            val status = TransferSnapshot.combine(copies.map { entry ->
                val target = if (onTv(File(entry.savePath))) SaveTarget.TV else SaveTarget.USB
                TransferSnapshot.pending(hash, target, entry.files.map { it.index })
            })
            val files = copies.flatMap { it.files }
            DownloadItem(
                DownloadId(hash),
                copies.firstNotNullOfOrNull { it.title.takeIf(String::isNotBlank) }
                    ?: files.firstOrNull()?.relativePath?.substringAfterLast('/') ?: hash.take(8),
                copies.firstNotNullOfOrNull { it.releaseUrl.takeIf(String::isNotBlank) } ?: downloadUrl(hash),
                files.sumOf { if (it.storeBytes > 0L) it.storeBytes else it.sizeBytes }.takeIf { it > 0L },
                status,
            )
        }

    fun remote(base: String, response: NodeDownloads, release: (String) -> String?): List<DownloadItem> =
        response.downloads.asReversed().filter { validDownloadHash(it.hash) }.distinctBy { it.hash.lowercase() }
            .map { item ->
                val hash = item.hash.lowercase()
                val status = item.snapshot() ?: TransferSnapshot.pending(
                    hash, SaveTarget.HOME_NODE, emptyList(),
                    if (item.seeding == "stopped") TransferPhase.PAUSED else TransferPhase.PREPARING,
                )
                DownloadItem(DownloadId(hash, base), item.title.ifBlank { hash.take(8) },
                    release(hash)?.takeIf(String::isNotBlank) ?: downloadUrl(hash), null, status)
            }

    suspend fun remove(
        items: List<DownloadItem>,
        delete: suspend (DownloadItem) -> TransferFailure?,
    ): Map<DownloadId, TransferFailure> {
        val failures = mutableMapOf<DownloadId, TransferFailure>()
        for (item in items.distinctBy { it.id }) {
            val failure = try {
                delete(item)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TransferFailure.FAILED
            }
            if (failure != null) failures[item.id] = failure
        }
        return failures
    }
}
