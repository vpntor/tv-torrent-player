package org.tvtorrentplayer.tv.download

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test

class NodeDownloadsTest {
    @Test fun aStalledNodePollCanBeCancelledBeforeTheNextRefresh() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val node = NodeDownloadClient()
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val pending = launch(start = CoroutineStart.UNDISPATCHED) { node.downloads(base) }
            assertNotNull(server.takeRequest(3, java.util.concurrent.TimeUnit.SECONDS))
            withTimeout(2000) { pending.cancelAndJoin() }
            server.enqueue(MockResponse().setBody(body))
            assertEquals("title", node.downloads(base).downloads.single().title)
        }
    }

    @Test fun removingAReleaseRequiresTheNodeToConfirmItWasStoppedAndRemoved() = runBlocking {
        val hash = "ab".repeat(20)
        MockWebServer().use { server ->
            val node = NodeDownloadClient()
            val base = server.url("/").toString()
            fun reply(id: String, all: Boolean, state: String) = server.enqueue(MockResponse().setBody(
                """{"info_hash":"$id","removed_torrent":$all,"removed_indexes":[1],"seeding":"$state"}"""))
            reply("wrong", true, "stopped")
            reply(hash, false, "stopped")
            reply(hash, true, "seeding")
            reply(hash, true, "stopped")
            assertFalse(node.deleteTorrent(base, "../"))
            repeat(3) { assertFalse(node.deleteTorrent(base, hash)) }
            assertTrue(node.deleteTorrent(base, hash.uppercase()))
            assertEquals(4, server.requestCount)
            repeat(4) {
                val call = server.takeRequest()
                assertEquals("DELETE", call.method)
                assertEquals("/downloads/$hash", call.path)
            }
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val body = """{"downloads":[{"info_hash":"abcd","title":"title","progress":0.625,"seeding":"downloading",
        "files":[{"index":0,"priority":0},{"index":5,"priority":4},{"index":6,"priority":4}]}]}"""

    @Test fun addingAnEpisodePreservesEarlierPrioritiesAndRepeatedClicksDoNotPost() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val node = NodeDownloadClient()
            val all = json.decodeFromString<NodeDownloads>(body).downloads.single()
            val current = all.copy(files = all.files.dropLast(1))
            val request = NodeDownloadRequest("test", "abcd", "title", "episode", 1, listOf(6))
            server.enqueue(MockResponse().setBody(json.encodeToString(NodeDownloads.serializer(), NodeDownloads(listOf(current)))))
            server.enqueue(MockResponse().setBody(json.encodeToString(NodeTransfer.serializer(), all)))
            assertEquals(setOf(5, 6), node.start(base, request)?.files?.keys)
            assertEquals("/downloads", server.takeRequest().path)
            val post = server.takeRequest()
            assertEquals("/download", post.path)
            assertEquals(listOf(5, 6), json.decodeFromString<NodeDownloadRequest>(post.body.readUtf8()).fileIndexes)
            server.enqueue(MockResponse().setBody(body))
            server.enqueue(MockResponse().setBody("{}"))
            assertEquals(setOf(5, 6), node.start(base, request)?.files?.keys)
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun deletingRequiresConfirmationForTheSelectedFiles() = runBlocking {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val node = NodeDownloadClient()
            fun reply(hash: String, indexes: String) = server.enqueue(MockResponse().setBody(
                """{"info_hash":"$hash","removed_torrent":false,"removed_indexes":[$indexes]}"""))
            reply("wrong", "5")
            reply("abcd", "5")
            reply("abcd", "6,5")
            assertFalse(node.delete(base, "abcd", emptyList()))
            assertFalse(node.delete(base, "abcd", listOf(5)))
            assertFalse(node.delete(base, "abcd", listOf(5, 6)))
            assertTrue(node.delete(base, "abcd", listOf(5, 6)))
            val first = server.takeRequest()
            assertEquals("DELETE", first.method)
            assertEquals("/downloads/abcd?fileIndexes=5", first.path)
        }
    }

    @Test fun doesNotAssignTheOverallNodeProgressToEveryEpisode() {
        val list = json.decodeFromString<NodeDownloads>(body)
        val snap = list.snapshot("ABCD")!!
        assertEquals(setOf(5, 6), snap.files.keys)
        assertEquals(62, snap.total.percent)
        assertEquals(-1, snap.files.getValue(5).percent)
        assertNull(list.snapshot("different"))
        val one = list.downloads.single().copy(files = listOf(NodeFile(5, 4)))
        assertEquals(62, NodeDownloads(listOf(one)).snapshot("abcd")!!.files.getValue(5).percent)
        val done = one.copy(progress = 1.0, seeding = "seeding")
        assertEquals(TransferPhase.SAVED, NodeDownloads(listOf(done)).snapshot("abcd")!!.total.phase)
    }
}
