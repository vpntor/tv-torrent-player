package org.tvtorrentplayer.tv.rutracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class RuTrackerHtmlParserTest {

    private fun fixture(name: String): String {
        val stream =
            checkNotNull(javaClass.classLoader?.getResourceAsStream("rutracker/$name")) {
                "missing fixture $name"
            }
        return stream.readBytes().toString(StandardCharsets.UTF_8)
    }

    @Test
    fun parseSearchPage_keepsWhitelistRowsOnly() {
        val page = RuTrackerHtmlParser.parseSearchPage(fixture("search_sample.html"))
        assertEquals(1, page.currentPage)
        assertEquals(3, page.totalPages)
        assertEquals(2, page.rows.size)
        val first = page.rows.first()
        assertEquals("100001", first.topicId)
        assertEquals("7", first.forumId)
        assertEquals(42, first.seeds)
        assertEquals(2_147_483_648L, first.sizeBytes)
        assertEquals("2.0 GB", first.sizeText)
        assertEquals(1_073_741_824L, page.rows[1].sizeBytes)
        assertEquals(RuTrackerTorrentStatus.Approved, first.status)
        assertTrue(page.rows.all { VideoForumWhitelist.contains(it.forumId) })
    }

    @Test
    fun parseSearchPage_readsForumLinkOnTheAnchor() {
        val html = """
            <table>
            <tr class="tCenter hl-tr" data-topic_id="5882412">
              <td class="f-name-col"><div class="f-name"><a class="gen f" href="tracker.php?f=313">HD</a></div></td>
              <td><div class="t-title"><a data-topic_id="5882412" href="viewtopic.php?t=5882412">Начало / Inception (2010)</a></div></td>
              <td><b class="seedmed">171</b></td>
              <td class="leechmed">17</td>
            </tr>
            </table>
        """.trimIndent()
        val page = RuTrackerHtmlParser.parseSearchPage(html)
        assertEquals(1, page.rows.size)
        assertEquals("5882412", page.rows.first().topicId)
        assertEquals("313", page.rows.first().forumId)
        assertEquals(171, page.rows.first().seeds)
        assertNull(page.rows.first().sizeBytes)
    }

    @Test
    fun parseTopicPage_readsMagnetAndStats() {
        val topic = RuTrackerHtmlParser.parseTopicPage(fixture("topic_sample.html"))
        assertNotNull(topic)
        assertEquals("6489937", topic!!.topicId)
        assertEquals("2198", topic.forumId)
        assertEquals(15, topic.seeds)
        assertTrue(topic.magnetLink!!.startsWith("magnet:"))
    }

    @Test
    fun extractMagnet_returnsNullWhenLinkMissing() {
        assertNull(RuTrackerHtmlParser.extractMagnet(fixture("topic_no_magnet.html")))
    }

    @Test
    fun videoForumWhitelist_matchesReadmeSeedList() {
        val expected =
            listOf(22, 7, 124, 93, 2198, 718, 352, 4, 921, 33, 9, 189, 2366, 119, 911, 2100, 46)
        assertEquals(expected.sorted(), VideoForumWhitelist.forumIds.sorted().toList())
        val path = VideoForumWhitelist.buildSearchPath("test")
        assertTrue(path.contains("tracker.php?nm="))
        assertTrue(path.contains("f="))
        assertTrue(path.contains("313"))
        assertTrue(path.contains("2366"))
        assertTrue(VideoForumWhitelist.contains(313))
        assertTrue(!VideoForumWhitelist.contains(756))
    }
}
