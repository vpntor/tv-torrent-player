package org.tvtorrentplayer.tv.parse

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tvtorrentplayer.tv.network.SearchResultItem
import org.tvtorrentplayer.tv.search.SearchFilterPipeline

class KnowledgeApplyTest {
    private val url = "http://rutracker.org/forum/viewtopic.php?t=1"

    @Test
    fun twoVotes_doNothing() {
        val release = release("ungrouped:1")
        val changed = KnowledgeApply.apply(
            listOf(release),
            listOf(vote("она|2013", "c1"), vote("она|2013", "c2")),
        )
        assertEquals(0, changed)
        assertEquals("ungrouped:1", release.filmKey)
    }

    @Test
    fun threeMatchingVotes_setTheKey() {
        val release = release("ungrouped:1")
        val changed = KnowledgeApply.apply(
            listOf(release),
            listOf(
                vote("она|2013", "c1"),
                vote("она|2013", "c2"),
                vote("она|2013", "c3"),
            ),
        )
        assertEquals(1, changed)
        assertEquals("она|2013", release.filmKey)
    }

    @Test
    fun bareTitle_isIgnored() {
        val release = release("ungrouped:1")
        val changed = KnowledgeApply.apply(
            listOf(release),
            listOf(
                vote("она", "c1"),
                vote("она", "c2"),
                vote("она", "c3"),
            ),
        )
        assertEquals(0, changed)
        assertEquals("ungrouped:1", release.filmKey)
    }

    @Test
    fun alreadyCorrectKey_isNotCounted() {
        val release = release("она|2013")
        val changed = KnowledgeApply.apply(
            listOf(release),
            listOf(
                vote("она|2013", "c1"),
                vote("она|2013", "c2"),
                vote("она|2013", "c3"),
            ),
        )
        assertEquals(0, changed)
        assertEquals("она|2013", release.filmKey)
    }

    private fun release(filmKey: String): SearchFilterPipeline.MutableRelease =
        SearchFilterPipeline.MutableRelease(
            SearchResultItem(url = url, titleRaw = "Она", seeders = 1, leechers = 0),
        ).apply { this.filmKey = filmKey }

    private fun vote(filmKey: String, contributorId: String): KnowledgeSubmission =
        KnowledgeSubmission(
            url = url,
            promptVersion = "page-v2",
            pageHash = "sha256:aa",
            canonicalJson = """{"film_key":"$filmKey"}""",
            contributorId = contributorId,
        )
}
