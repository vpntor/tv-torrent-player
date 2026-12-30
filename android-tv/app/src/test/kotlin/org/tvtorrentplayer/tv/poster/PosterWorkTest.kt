package org.tvtorrentplayer.tv.poster

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class PosterWorkTest {
    @Test fun recyclingOneCardDoesNotCancelTheOtherOrDuplicateTheTransfer() = runBlocking {
        val work = PosterWork<String>(1)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            work.get("one") { started.complete(Unit); release.await(); "done" }
        }
        started.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            work.get("one") { error("duplicate task") }
        }
        first.cancelAndJoin()
        release.complete(Unit)
        assertEquals("done", second.await())
    }

    @Test fun theLastRecycledCardCancelsInFlightAndQueuedWork() = runBlocking {
        val work = PosterWork<String>(1)
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val running = async(start = CoroutineStart.UNDISPATCHED) {
            work.get("running") {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        }
        started.await()
        val queued = async(start = CoroutineStart.UNDISPATCHED) {
            work.get("queued") { error("off-screen request reached the network") }
        }
        queued.cancelAndJoin()
        running.cancelAndJoin()
        withTimeout(2000) { cancelled.await() }
        assertEquals("visible", work.get("running") { "visible" })
    }

    @Test fun networkErrorsHaveAShortCooldownInsteadOfAPermanentMiss() = runBlocking {
        var clock = 500L
        val work = PosterWork<String>(1) { clock }
        assertNull(work.get("poster") { throw java.io.IOException("offline") })
        assertNull(work.get("poster") { error("immediate retry") })
        clock += 15_000L
        assertEquals("online", work.get("poster") { "online" })
    }
}
