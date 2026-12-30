package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SearchTile
import java.io.File

class NewFilmsListTest {

    @Test
    fun parsedCardsRoundTripWithoutTheForumHtml() {
        val ready = NewFilmsResult.Ready(
            year = 2026,
            tiles = listOf(sampleTile()),
            hiddenLargeReleases = 2,
            fetchedAtMs = 1_000L,
        )
        val again = NewFilmsList.decode(2026, 1_000L, NewFilmsList.encode(ready))
        assertEquals("Проект «Конец света»", again?.tiles?.single()?.displayTitle)
        assertEquals(2, again?.hiddenLargeReleases)
        assertEquals(1_000L, again?.fetchedAtMs)
        assertEquals("topic-1", again?.tiles?.single()?.members?.single()?.url)
    }

    @Test
    fun aParsedListIsKeptOnlyForTheSameFetch() {
        val dir = File.createTempFile("new-films-list", "").apply {
            delete()
            mkdirs()
        }
        val cache = NewFilmsCache(dir)
        cache.writeParsed(2026, 1_000L, """{"hiddenLargeReleases":0,"tiles":[]}""")
        assertEquals(
            """{"hiddenLargeReleases":0,"tiles":[]}""",
            NewFilmsCache(dir).readParsed(2026, 1_000L),
        )
        assertNull(NewFilmsCache(dir).readParsed(2026, 2_000L))
        assertNull(NewFilmsList.decode(2026, 0L, "{}"))
    }

    private fun sampleTile(): SearchTile {
        val member = ReleaseMember(
            url = "topic-1",
            titleRaw = "Проект «Конец света» (2026) WEB-DL",
            sizeBytes = 100L,
            seeders = 12,
            leechers = 1,
            qualityTags = listOf("WEB-DL"),
            record = null,
            normalizeError = null,
        )
        return SearchTile(
            id = "film-1",
            displayTitle = "Проект «Конец света»",
            year = 2026,
            posterUrl = null,
            seeders = 12,
            leechers = 1,
            risky = false,
            audioLanguagesUnknown = false,
            unsupportedCodec = false,
            members = listOf(member),
        )
    }
}
