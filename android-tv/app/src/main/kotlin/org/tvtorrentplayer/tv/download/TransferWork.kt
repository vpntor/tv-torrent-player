package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal suspend fun <T> transferMetadata(loading: Deferred<T?>?, reload: suspend () -> T?): T? {
    if (loading == null) return reload()
    return try {
        loading.await()
    } catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive()
        reload()
    }
}

internal data class TransferWork(
    val url: String,
    val indexes: Set<Int>?,
    val deleting: Boolean,
    val download: DownloadId? = null,
    val fromPhone: Boolean = false,
) {
    fun covers(index: Int) = indexes == null || index in indexes
    fun overlaps(other: TransferWork): Boolean {

        val same = if (download != null && other.download != null) download == other.download else url == other.url
        return same && (indexes == null || other.indexes == null || indexes.any(other::covers))
    }
}

internal class TransferQueue(private val scope: CoroutineScope) {
    private val jobs = MutableStateFlow<Set<TransferWork>>(emptySet())
    val pending = jobs.asStateFlow()

    fun submit(work: TransferWork, action: suspend () -> TransferStart): Deferred<TransferStart>? =
        submitBatch(setOf(work)) {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                TransferStart(TransferFailure.FAILED)
            }
        }

    fun <T> submitBatch(work: Set<TransferWork>, action: suspend () -> T): Deferred<T>? {
        if (work.isEmpty() || work.any { jobs.value.any(it::overlaps) }) return null
        jobs.value += work
        return scope.async {
            try {
                action()
            } finally {
                jobs.value -= work
            }
        }
    }
}
