package org.tvtorrentplayer.tv.poster

import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PosterArtworkTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun weedOutRatingIconsAndSeparatorsWithoutLosingSmallCoversOrLandscapeArt() {
        assertFalse(PosterArtwork.plausible(61, 60))
        assertFalse(PosterArtwork.plausible(1000, 110))
        assertFalse(PosterArtwork.plausible(-1, -1))
        assertTrue(PosterArtwork.plausible(100, 150))
        assertTrue(PosterArtwork.plausible(240, 240))
        assertTrue(PosterArtwork.plausible(500, 400))
        assertTrue(PosterArtwork.plausible(1280, 720))
    }

    @Test fun redirectedSocialPreviewIsNotAPoster() {
        assertTrue(PosterArtwork.sitePreview("https://radikal.ru/og/radikal-og-v2.jpg".toHttpUrl()))
        assertTrue(PosterArtwork.sitePreview("https://www.radikal.ru/og/other.jpg".toHttpUrl()))
        assertFalse(PosterArtwork.sitePreview("https://s09.radikal.ru/img/poster.png".toHttpUrl()))
        assertFalse(PosterArtwork.sitePreview("https://example.org/og/poster.jpg".toHttpUrl()))
    }

    @Test fun exactLengthIsNeverEnoughToDeleteAUserImage() = runBlocking {
        val dir = folder.newFolder()
        val cache = PosterCache(dir)
        for (length in listOf(5613, 7739, 177028)) {
            val file = File(dir, PosterCache.fileName("https://cdn.example/$length.jpg"))
            val bytes = byteArrayOf(0xff.toByte(), 0xd8.toByte()) + ByteArray(length - 2)
            file.writeBytes(bytes)
        }
        cache.maintain()
        assertEquals(3, dir.listFiles()!!.size)
        for (length in listOf(5613, 7739, 177028)) {
            assertNotNull(cache.local("https://cdn.example/$length.jpg"))
        }
    }

    @Test fun rightAlignedCandidatesBeatOtherImagesAndNeverUseSpoilerScreenshots() {
        val post = TopicPoster.firstPost("""
            <div class="post_body">
            <var class="postImg" title="//cdn.example/other.jpg"></var>
            <img class="postImg postImgAligned img-right" width="60" src="//cdn.example/badge.png">
            <img class="postImg postImgAligned img-right" data-src="//cdn.example/main.jpg">
            <var class="postImg" title="//cdn.example/main.jpg"></var>
            <div class="sp-wrap"><var class="postImg" title="//cdn.example/shot.jpg"></var></div>
            </div>
        """)!!
        assertEquals(listOf("https://cdn.example/main.jpg", "https://cdn.example/other.jpg"), TopicPoster.candidates(post))
    }

    @Test fun oldRatingIconIsReplacedByThePosterOnTheSamePageEvenWithoutOtherEditions() = runBlocking {
        val files = folder.newFolder()
        val links = folder.newFolder()
        val server = MockWebServer()
        val badge = server.url("/age.png").toString()
        val poster = server.url("/film.jpg").toString()
        val release = "https://example.org/forum/viewtopic.php?t=12"
        val html = """<div class="post_body">
            <var class="postImg postImgAligned img-right" title="$badge"></var>
            <var class="postImg" title="$poster"></var><b>Описание:</b> Научное кино
            </div>"""
        try {
            val old = TopicPosterLoader(links) { html.replace("class=\"postImg\"", "class=\"old\"") }
            assertEquals(badge, old.excerptForRelease(release)?.imageUrl)
            val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte()) + ByteArray(140)
            server.enqueue(MockResponse().setBody(Buffer().write(jpeg.copyOf(48))))
            server.enqueue(MockResponse().setBody(Buffer().write(jpeg)))
            val cache = PosterCache(files, decodable = { it.length() > 48 })
            val topics = TopicPosterLoader(links) { html }
            val image = PosterResolver(topics, cache).resolve(release, null, { error("unrelated edition") })!!
            assertEquals(2, server.requestCount)
            assertEquals(poster, image.url)
            assertTrue(image.alternate)
            assertEquals(1, files.listFiles()!!.size)
            assertEquals("Научное кино", topics.saved(release)?.description)
        } finally {
            server.shutdown()
        }
        val offline = TopicPosterLoader(links) { error("unnecessary topic request") }
        assertEquals(poster, offline.saved(release)?.imageUrl)
        assertEquals(poster, PosterResolver(offline, PosterCache(files)).resolve(release, null, { emptyList() })?.url)
    }
}
