package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tvtorrentplayer.tv.rutracker.RuTrackerHtmlParser

class TvDirectMagnetTest {

    @Test
    fun topicIdComesFromReleaseUrl() {
        assertEquals(
            "5882412",
            topicIdFromReleaseUrl("https://rutracker.org/forum/viewtopic.php?t=5882412"),
        )
        assertNull(topicIdFromReleaseUrl("https://rutracker.org/forum/tracker.php?nm=Inception"))
    }

    @Test
    fun topicPageYieldsMagnet() {
        val html = """
            <a id="topic-title" href="viewtopic.php?t=5882412">Начало</a>
            <a class="magnet-link" href="magnet:?xt=urn:btih:DEADBEEF">m</a>
        """.trimIndent()
        val magnet = RuTrackerHtmlParser.extractMagnet(html)
        assertEquals("5882412", magnet?.topicId)
        assertEquals("magnet:?xt=urn:btih:DEADBEEF", magnet?.magnetUri)
    }

    @Test
    fun homeNodeOffUsesTvFetch() {
        assertEquals(MagnetFetchMode.TvDirect, magnetFetchMode(searchViaHomeNode = false))
        assertEquals(MagnetFetchMode.HomeNode, magnetFetchMode(searchViaHomeNode = true))
    }
}
