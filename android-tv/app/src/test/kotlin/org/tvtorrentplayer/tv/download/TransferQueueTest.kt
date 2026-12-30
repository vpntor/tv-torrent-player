package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferQueueTest {
    @Test fun aKnownCopyUsesTheTorrentAndStorageIdentityEvenIfTheForumLinkChanges() {
        val local = TransferWork("title", null, true, DownloadId("a".repeat(40)))
        val node = local.copy(download = DownloadId("a".repeat(40), "node"))
        assertTrue(local.overlaps(local.copy(url = "legacy")))
        assertFalse(local.overlaps(node))
        assertFalse(local.overlaps(local.copy(download = DownloadId("b".repeat(40)))))
        assertTrue(node.overlaps(TransferWork("title", setOf(1), deleting = false)))
    }

    @Test fun clearReservesAllUrlsTogetherAndReleasesThemOnCompletion() = runBlocking {
        val queue = TransferQueue(this)
        val stop = CompletableDeferred<Unit>()
        val a = TransferWork("a", null, true)
        val b = TransferWork("b", null, true)
        queue.submit(a.copy(indexes = setOf(1), deleting = false)) { stop.await(); TransferStart() }
        assertNull(queue.submitBatch(setOf(a, b)) { error("cannot partially reserve") })
        assertEquals(1, queue.pending.value.size)
        stop.complete(Unit)
        kotlinx.coroutines.yield()
        val clear = queue.submitBatch(setOf(a, b)) { "done" }!!
        assertNull(queue.submit(a.copy(indexes = setOf(2), deleting = false)) { error("new episode") })
        assertNull(queue.submit(b) { error("duplicate") })
        assertEquals("done", clear.await())
        assertTrue(queue.pending.value.isEmpty())
    }

    @Test fun admissionIsSynchronousAndOnlyOverlappingWorkIsBlocked() = runBlocking {
        val queue = TransferQueue(this)
        val stop = CompletableDeferred<Unit>()
        val first = TransferWork("a", setOf(4), false)
        val result = queue.submit(first) { stop.await(); TransferStart() }
        assertEquals(setOf(first), queue.pending.value)
        assertNull(queue.submit(first) { error("duplicate") })
        assertNull(queue.submit(first.copy(deleting = true)) { error("opposite command") })
        assertNull(queue.submit(first.copy(indexes = null)) { error("whole pack") })
        assertNull(queue.submit(first.copy(indexes = setOf(3, 4))) { error("season") })
        assertNotNull(queue.submit(first.copy(indexes = setOf(7))) { TransferStart() })
        assertNotNull(queue.submit(first.copy(url = "b")) { TransferStart() })
        stop.complete(Unit)
        assertNull(result!!.await().failure)
        assertTrue(queue.pending.value.isEmpty())
    }

    @Test fun failedWorkReleasesTheControlForRetry() = runBlocking {
        val queue = TransferQueue(this)
        val film = TransferWork("film", null, true)
        val result = queue.submit(film) { throw java.io.IOException() }
        assertTrue(queue.pending.value.single().covers(3))
        assertEquals(TransferFailure.FAILED, result!!.await().failure)
        assertTrue(queue.pending.value.isEmpty())
        assertNull(queue.submit(film) { TransferStart() }!!.await().failure)
    }

    @Test fun aFailedRequestIsNotRepeatedButLeavingThePageDoesNotCancelDownload() = runBlocking {
        val loading = CompletableDeferred<String?>()
        loading.complete(null)
        assertNull(transferMetadata(loading) { error("must not repeat a failed request") })
        val cancelled = CompletableDeferred<String?>()
        cancelled.cancel()
        assertEquals("fresh", transferMetadata(cancelled) { "fresh" })
        assertEquals("retry", transferMetadata(null) { "retry" })
    }
}
