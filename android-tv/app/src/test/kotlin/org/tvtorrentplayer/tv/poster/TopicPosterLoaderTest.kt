package org.tvtorrentplayer.tv.poster

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TopicPosterLoaderTest {
    @get:Rule val folder = TemporaryFolder()

    private val release = "https://example.org/forum/viewtopic.php?t=402"
    private fun html(url: String) = """
        <div class="post_body">
        <div class="sp-wrap"><var class="postImg" title="https://cdn.example/screenshot.png"></var></div>
        <var class="postImg postImgAligned img-right" title="$url"></var>
        <b>Описание:</b> Короткий сюжет.<br><b>Продолжительность:</b> 01:24:43<br>
        </div>
    """.trimIndent()

    @Test fun offlineRestartResolvesTopicAndImageWithoutEitherNetworkRequest() = runBlocking {
        val files = folder.newFolder()
        val links = folder.newFolder()
        val server = MockWebServer()
        val poster = server.url("/art.jpg").toString()
        val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte()) + ByteArray(128)
        try {
            server.enqueue(MockResponse().setBody(Buffer().write(jpeg)))
            val topics = TopicPosterLoader(links) { html(poster) }
            val first = topics.excerptForRelease(release)!!
            assertEquals(TopicExcerpt(poster, "Короткий сюжет.", "01:24:43"), first)
            assertTrue(PosterCache(files).load(first.imageUrl!!)!!.downloaded)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
        val cold = TopicPosterLoader(links) { error("requested a topic while offline") }
        val disk = PosterCache(files)
        disk.maintain()
        val restored = cold.excerptForRelease("$release&start=0")!!
        assertEquals(poster, restored.imageUrl)
        val hit = disk.load(restored.imageUrl!!)!!
        assertFalse(hit.downloaded)
        assertArrayEquals(jpeg, hit.file.readBytes())
        assertEquals("Короткий сюжет.", restored.description)
        assertEquals("01:24:43", restored.runtime)
    }

    @Test fun concurrentRequestsForCardsAndDetailsShareOnePage() = runBlocking {
        val calls = AtomicInteger()
        val links = folder.newFolder()
        val service = TopicPosterLoader(links) {
            calls.incrementAndGet()
            delay(60)
            html("https://cdn.example/$it.png")
        }
        val answers = List(18) { async { service.excerptForRelease(release) } }.awaitAll()
        assertEquals(1, calls.get())
        assertEquals("https://cdn.example/402.png", answers.distinct().single()?.imageUrl)
        assertEquals("https://cdn.example/403.png", service.excerptForRelease(release.replace("402", "403"))?.imageUrl)
        assertEquals(2, calls.get())
        assertEquals(2, links.listFiles()!!.size)
    }

    @Test fun failedImageCanRefreshAnExpiredUrlWithoutDiscardingAGoodMappingOnFailure() = runBlocking {
        val dir = folder.newFolder()
        val old = "https://cdn.example/old.jpg"
        val new = "https://cdn.example/new.jpg"
        TopicPosterLoader(dir) { html(old) }.excerptForRelease(release)
        val failed = TopicPosterLoader(dir) { null }
        assertEquals(old, failed.excerptForRelease(release, old)?.imageUrl)
        val refresh = TopicPosterLoader(dir) { html(new) }
        assertEquals(new, refresh.excerptForRelease(release, old)?.imageUrl)
        assertEquals(new, TopicPosterLoader(dir) { error("lost new link") }.excerptForRelease(release)?.imageUrl)
    }

    @Test fun corruptedLinkIsRepairedAndNoHtmlOrAuthMaterialIsPersisted() = runBlocking {
        val dir = folder.newFolder()
        val record = File(dir, "402.json").apply { writeText("{broken") }
        val loader = TopicPosterLoader(dir) { "<body>private-string</body>" + html("https://cdn.example/cover") }
        assertEquals("https://cdn.example/cover", loader.excerptForRelease(release)?.imageUrl)
        assertFalse(record.readText().contains("private-string"))
        assertFalse(record.readText().contains("post_body"))
        assertEquals(listOf(record), dir.listFiles()!!.toList())
    }

    @Test fun errorPagesAndMissingIdsAreNotStored() = runBlocking {
        val dir = folder.newFolder()
        val calls = AtomicInteger()
        val loader = TopicPosterLoader(dir) { calls.incrementAndGet(); "<html>offline</html>" }
        assertNull(loader.excerptForRelease("bad-id"))
        assertNull(loader.excerptForRelease(release))
        assertNull(loader.excerptForRelease(release))
        assertEquals(1, calls.get())
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
