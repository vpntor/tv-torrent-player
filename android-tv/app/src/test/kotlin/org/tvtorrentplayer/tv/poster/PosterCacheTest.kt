package org.tvtorrentplayer.tv.poster

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PosterCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()

    @After fun close() = server.shutdown()

    private fun jpeg(size: Int = 96) = ByteArray(size) { 1 }.apply {
        this[0] = 0xff.toByte()
        this[1] = 0xd8.toByte()
    }

    private fun response(size: Int = 96) = MockResponse().setBody(Buffer().write(jpeg(size)))

    @Test fun restartWithTheSameDirectoryKeepsTwelveOldFilesAndDoesNotFetch() = runBlocking {
        val dir = folder.newFolder()
        val urls = (0 until 12).map { "https://cdn.example.net/img/$it.jpg" }
        urls.forEach { File(dir, PosterCache.fileName(it)).writeBytes(jpeg(86_283)) }
        repeat(2) {
            val cache = PosterCache(dir)
            cache.maintain()
            assertEquals(12, dir.listFiles()!!.size)
            assertEquals(1_035_396L, dir.listFiles()!!.sumOf { it.length() })
            for (url in urls) assertFalse(cache.load(url)!!.downloaded)
        }
    }

    @Test fun legacyHashAndExtensionMatchVersion154() {
        val url = "https://example.org/Film.PNG?v=3"
        val old = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("$old.png", PosterCache.fileName(url))
        assertNotEquals(PosterCache.fileName(url), PosterCache.fileName(url + "4"))
    }

    @Test fun oldestFirstLimitAppliesAtStartupAndOnNewWrites() = runBlocking {
        val dir = folder.newFolder()
        val old = File(dir, "old.jpg").apply { writeBytes(jpeg()); setLastModified(1_000L) }
        val middle = File(dir, "middle.jpg").apply { writeBytes(jpeg()); setLastModified(2_000L) }
        val recent = File(dir, "recent.jpg").apply { writeBytes(jpeg()); setLastModified(3_000L) }
        val cache = PosterCache(dir, maxBytes = 192)
        cache.maintain()
        assertFalse(old.exists())
        assertTrue(middle.exists())
        assertTrue(recent.exists())
        server.enqueue(response())
        val hit = cache.load(server.url("/film").toString())!!
        assertFalse(middle.exists())
        assertTrue(recent.exists())
        assertTrue(hit.file.isFile)
        assertEquals(192L, dir.listFiles()!!.sumOf { it.length() })
    }

    @Test fun simultaneousTilesShareOneImageAndTheNextProcessUsesDisk() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        val url = server.url("/same").toString()
        server.enqueue(response().setBodyDelay(100, TimeUnit.MILLISECONDS))
        val files = List(14) { async { cache.load(url)!!.file } }.awaitAll()
        assertEquals(1, files.distinct().size)
        assertArrayEquals(jpeg(), files[0].readBytes())
        assertFalse(PosterCache(dir).load(url)!!.downloaded)
        assertEquals(1, server.requestCount)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun unreadableCacheEntryIsReplacedAndInvalidationOnlyRemovesItsVersion() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        val url = server.url("/damaged").toString()
        val file = File(dir, PosterCache.fileName(url)).apply { writeText("not an image at all") }
        server.enqueue(response())
        val repaired = cache.load(url)!!
        assertTrue(repaired.downloaded)
        assertArrayEquals(jpeg(), file.readBytes())
        file.setLastModified(repaired.modified + 4_000L)
        cache.invalidate(repaired)
        assertTrue(file.isFile)
        cache.invalidate(cache.load(url)!!)
        assertFalse(file.exists())
    }

    @Test fun brokenHttpRepliesDoNotBecomeCachedPosters() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        server.enqueue(MockResponse().setBody("<html>login page</html>"))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("bad"))
        for (i in 0..2) {
            assertNull(cache.load(server.url("/$i").toString()))
            assertNull(cache.load(server.url("/$i").toString()))
        }
        assertNull(cache.load("file:///not-a-poster"))
        assertEquals(3, server.requestCount)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun rejectsUndecodableOrOversizeImagesAndLeavesNoTemporaryFile() = runBlocking {
        val dir = folder.newFolder()
        server.enqueue(response())
        assertNull(PosterCache(dir, decodable = { false }).load(server.url("/bad").toString()))
        server.enqueue(MockResponse().setChunkedBody(Buffer().write(jpeg(4096)), 512))
        assertNull(PosterCache(dir, maxBytes = 2048).load(server.url("/large").toString()))
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun cachedImageDoesNotWaitBehindOccupiedNetworkSlots() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        val cached = server.url("/warm").toString()
        File(dir, PosterCache.fileName(cached)).writeBytes(jpeg())
        repeat(4) { server.enqueue(response().setBodyDelay(900, TimeUnit.MILLISECONDS)) }
        val pending = List(4) { async { cache.load(server.url("/other$it").toString()) } }
        withTimeout(4_000L) {
            while (server.requestCount < 4) delay(10)
        }
        val hit = withTimeout(500) { cache.load(cached) }
        assertFalse(hit!!.downloaded)
        pending.awaitAll()
        assertEquals(4, server.requestCount)
    }

    @Test fun leavingAStalledCardClosesItsSocketAndPermitsImmediateRetry() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        val url = server.url("/slow").toString()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.enqueue(response())
        val abandoned = async { cache.load(url) }
        withTimeout(4_000) {
            while (server.requestCount == 0) delay(10)
        }
        assertTrue(dir.listFiles()!!.any { it.extension == "tmp" })
        abandoned.cancelAndJoin()
        withTimeout(2_000) {
            while (dir.listFiles()!!.isNotEmpty()) delay(10)
        }
        val result = withTimeout(2_000) { cache.load(url) }
        assertTrue(result!!.downloaded)
        assertArrayEquals(jpeg(), result.file.readBytes())
        assertEquals(2, server.requestCount)
    }

    @Test fun maintenanceLeavesActiveTemporaryFilesOutOfTheEvictionBudget() = runBlocking {
        val dir = folder.newFolder()
        val abandoned = File(dir, "abandoned.tmp").apply { writeBytes(jpeg()); setLastModified(1_000L) }
        val active = File(dir, "active.tmp").apply { writeBytes(jpeg()) }
        val cover = File(dir, "cover.jpg").apply { writeBytes(jpeg()) }
        PosterCache(dir, maxBytes = 96).maintain()
        assertFalse(abandoned.exists())
        assertTrue(active.exists())
        assertTrue(cover.exists())
    }
}
