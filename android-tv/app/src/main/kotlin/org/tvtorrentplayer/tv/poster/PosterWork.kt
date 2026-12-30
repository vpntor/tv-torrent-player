package org.tvtorrentplayer.tv.poster

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class PosterWork<T : Any>(
    parallelism: Int,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private class Request<T>(val work: Deferred<T?>, var users: Int = 0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(parallelism)
    private val requests = mutableMapOf<String, Request<T>>()
    private val failedAt = LinkedHashMap<String, Long>()

    suspend fun get(key: String, fetch: suspend () -> T?): T? {
        currentCoroutineContext().ensureActive()
        val request = synchronized(requests) {
            val failed = failedAt[key]
            if (failed != null && clock() - failed in 0L until 15_000L) return null
            failedAt.remove(key)
            requests.getOrPut(key) {
                Request(scope.async(start = CoroutineStart.LAZY) {
                    val value = slots.withPermit {
                        try {
                            fetch()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: IOException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (value == null) synchronized(requests) {
                        failedAt[key] = clock()
                        if (failedAt.size > 128) failedAt.remove(failedAt.keys.first())
                    }
                    value
                })
            }.also { it.users++ }
        }
        try {
            return request.work.await()
        } finally {
            synchronized(requests) {
                if (--request.users == 0) {
                    requests.remove(key)
                    if (!request.work.isCompleted) request.work.cancel()
                }
            }
        }
    }
}

internal suspend fun <T> posterCall(block: ((Call) -> Unit) -> T): T =
    suspendCancellableCoroutine { continuation ->
        try {
            val result = block { call -> continuation.invokeOnCancellation { call.cancel() } }
            continuation.resume(result)
        } catch (error: Exception) {
            continuation.resumeWithException(error)
        }
    }
