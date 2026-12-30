package org.tvtorrentplayer.tv.poster

import java.io.File
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PosterResolverTest {
    @get:Rule val folder = TemporaryFolder()

    private val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte()) + ByteArray(96)
    private fun edition(id: Int) = "https://example.org/forum/viewtopic.php?t=$id"
    private fun page(url: String?, plot: String) = """
        <div class="post_body">
        <var class="postImg" title="${url.orEmpty()}"></var>
        <b>Описание:</b> $plot<br><b>Продолжительность:</b> 1:23:$plot<br>
        </div>
    """.trimIndent()

    @Test fun deadLinkUsesSiblingOnlyForArtAndSurvivesOfflineRestart() = runBlocking {
        val files = folder.newFolder()
        val links = folder.newFolder()
        val server = MockWebServer()
        val bad = server.url("/old").toString()
        val good = server.url("/ok").toString()
        val pages = Collections.synchronizedList(mutableListOf<String>())
        try {
            server.enqueue(MockResponse().setBody("<html>expired link</html>"))
            server.enqueue(MockResponse().setBody(Buffer().write(jpeg)))
            val topics = TopicPosterLoader(links) { id ->
                pages.add(id)
                page(if (id == "3") good else bad, id)
            }
            val result = PosterResolver(topics, PosterCache(files)).resolve(
                edition(1), null, { listOf(edition(1), edition(1) + "&start=0", edition(2), edition(2), edition(3)) },
            )!!
            assertEquals(listOf("1", "2", "3"), pages)
            assertTrue(result.alternate)
            assertTrue(result.hit.downloaded)
            assertEquals(2, server.requestCount)
            assertEquals(good, result.url)
            assertEquals(TopicExcerpt(good, "1", "1:23:1"), topics.excerptForRelease(edition(1)))
            assertEquals(TopicExcerpt(good, "3", "1:23:3"), topics.excerptForRelease(edition(3)))
        } finally {
            server.shutdown()
        }
        val offline = TopicPosterLoader(links) { error("offline topic request") }
        val resolver = PosterResolver(offline, PosterCache(files))
        for (oldDirect in listOf(null, bad)) {
            val image = resolver.resolve(edition(1), oldDirect, { error("offline parsed editions again") })!!
            assertFalse(image.hit.downloaded)
            assertEquals(good, image.url)
            assertArrayEquals(jpeg, image.hit.file.readBytes())
        }
        assertEquals("1", offline.excerptForRelease(edition(1))?.description)
    }

    @Test fun missingPageDoesNotTriggerAWholeGroupOfLookups() = runBlocking {
        val pages = mutableListOf<String>()
        val topics = TopicPosterLoader(folder.newFolder()) { pages.add(it); null }
        val resolver = PosterResolver(topics, PosterCache(folder.newFolder()))
        repeat(3) { assertNull(resolver.resolve(edition(1), null, { error("unnecessary fallback") })) }
        assertEquals(listOf("1"), pages)
    }

    @Test fun directDiskHitNeedsNoTopicLookup() = runBlocking {
        val dir = folder.newFolder()
        val link = "https://cdn.example.org/art.jpg"
        File(dir, PosterCache.fileName(link)).writeBytes(jpeg)
        val topics = TopicPosterLoader(folder.newFolder()) { error("requested a direct topic") }
        val resolver = PosterResolver(topics, PosterCache(dir))
        val result = resolver.resolve(edition(1), link, { error("unnecessary fallback") })!!
        assertFalse(result.hit.downloaded)
        assertFalse(result.alternate)
    }

    @Test fun cachedSiblingIsPreferredToNetworkAndMissingPictureDoesNotLosePlot() = runBlocking {
        val dir = folder.newFolder()
        val links = folder.newFolder()
        val link = "https://cdn.example.org/alternate.jpg"
        File(dir, PosterCache.fileName(link)).writeBytes(jpeg)
        TopicPosterLoader(links) { page(link, "33") }.excerptForRelease(edition(33))
        val topics = TopicPosterLoader(links) { id ->
            check(id == "10")
            page(null, "10")
        }
        val image = PosterResolver(topics, PosterCache(dir)).resolve(
            edition(10), null, { listOf(edition(22), edition(33)) },
        )!!
        assertTrue(image.alternate)
        assertFalse(image.hit.downloaded)
        assertEquals(TopicExcerpt(link, "10", "1:23:10"), topics.saved(edition(10)))
    }

    @Test fun missingArtIsTemporaryAndAlternateLookupsAreBounded() = runBlocking {
        val links = folder.newFolder()
        val pages = mutableListOf<String>()
        val topics = TopicPosterLoader(links) { id -> pages.add(id); page(null, id) }
        val resolver = PosterResolver(topics, PosterCache(folder.newFolder()))
        repeat(2) {
            assertNull(resolver.resolve(edition(1), null, { (1..80).map(::edition) }))
        }
        assertEquals(listOf("1", "80", "79", "78", "77"), pages)
        assertTrue(links.listFiles()!!.isEmpty())
        val restored = TopicPosterLoader(links) { id -> page("https://cdn.example.org/back.jpg", id) }
        assertNotNull(restored.excerptForRelease(edition(1))?.imageUrl)
    }

    @Test fun aBadNewFileCanBeExcludedFromDecoderRetry() = runBlocking {
        val dir = folder.newFolder()
        val links = folder.newFolder()
        val bad = "https://cdn.example.org/invalid.jpg"
        val good = "https://cdn.example.org/sibling.jpg"
        val topics = TopicPosterLoader(links) { id -> page(if (id == "2") good else bad, id) }
        File(dir, PosterCache.fileName(bad)).writeBytes(jpeg)
        File(dir, PosterCache.fileName(good)).writeBytes(jpeg)
        val image = PosterResolver(topics, PosterCache(dir)).resolve(edition(1), null, { listOf(edition(2)) }, bad)!!
        assertEquals(good, image.url)
        assertTrue(image.alternate)
    }
}
