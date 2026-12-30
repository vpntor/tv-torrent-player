package org.tvtorrentplayer.tv.parse

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.network.SearchResultItem
import org.tvtorrentplayer.tv.search.SearchFilterPipeline

class ParseModelClientTest {
    private val client = ParseModelClient(OkHttpClient())

    @Test
    fun parseFilmRows_readsJsonWrappedInProse() {
        val fenced = """
            Here is the grouping.
            ```json
            {"rows":[{"url":"http://rutracker.org/forum/viewtopic.php?t=7","film_key":"tt0133093","titles":["Матрица"],"year":1999,"confidence":0.91}]}
            ```
            Nothing else was confident enough.
        """.trimIndent()
        val fencedRow = client.parseFilmRows(fenced).single()
        assertEquals("http://rutracker.org/forum/viewtopic.php?t=7", fencedRow.url)
        assertEquals("tt0133093", fencedRow.filmKey)
        assertEquals(listOf("Матрица"), fencedRow.titles)
        assertEquals(1999, fencedRow.year)
        assertEquals(0.91, fencedRow.confidence, 0.0001)

        val prose = """
            Grouped as follows. {"rows":[{"url":"http://rutracker.org/forum/viewtopic.php?t=8","film_key":"она|2013","titles":["Она"],"year":2013,"confidence":0.8}]} Hope that helps.
        """.trimIndent()
        assertEquals("она|2013", client.parseFilmRows(prose).single().filmKey)

        val bracesInProse = """
            Note {see above}. {"rows":[{"url":"http://rutracker.org/forum/viewtopic.php?t=8","film_key":"она|2013","titles":["Она"],"year":2013,"confidence":0.8}]}
        """.trimIndent()
        assertEquals("она|2013", client.parseFilmRows(bracesInProse).single().filmKey)
    }

    @Test
    fun parseFilmRows_readsOneObjectInsteadOfRows() {
        val text = """
            Result:
            {"url":"http://rutracker.org/forum/viewtopic.php?t=9","film_key":"она|2013","titles":["Она"],"year":2013,"confidence":0.88}
        """.trimIndent()
        val row = client.parseFilmRows(text).single()
        assertEquals("она|2013", row.filmKey)
        assertEquals(listOf("Она"), row.titles)
        assertEquals(2013, row.year)
        assertEquals(0.88, row.confidence, 0.0001)

        val release = release("http://rutracker.org/forum/viewtopic.php?t=9")
        val changed = ParseRefinement.apply(listOf(release), listOf(row))
        assertEquals(1, changed)
        assertEquals("она|2013", release.filmKey)
        assertEquals(listOf("Она"), release.parseTitles)
        assertEquals(2013, release.parseYear)

        val rowsFieldIsOneObject = """
            {"rows":{"url":"http://rutracker.org/forum/viewtopic.php?t=10","film_key":"tt0133093","titles":["Матрица"],"year":1999,"confidence":0.7}}
        """.trimIndent()
        assertEquals("tt0133093", client.parseFilmRows(rowsFieldIsOneObject).single().filmKey)
    }

    @Test
    fun parseFilmRows_missingConfidenceStaysBelowTheApplyThreshold() {
        val omitted = """
            {"rows":[{"url":"http://rutracker.org/forum/viewtopic.php?t=1","film_key":"она|2013","titles":["Она"],"year":2013}]}
        """.trimIndent()
        val row = client.parseFilmRows(omitted).single()
        assertEquals("она|2013", row.filmKey)
        assertTrue(row.confidence < 0.6)

        val release = release("http://rutracker.org/forum/viewtopic.php?t=1")
        val changed = ParseRefinement.apply(listOf(release), listOf(row))
        assertEquals(0, changed)
        assertEquals("ungrouped:1", release.filmKey)
        assertTrue(release.parseTitles.isEmpty())
        assertNull(release.parseYear)

        val explicitNull = """
            {"url":"http://rutracker.org/forum/viewtopic.php?t=1","film_key":"она|2013","titles":["Она"],"year":2013,"confidence":null}
        """.trimIndent()
        assertTrue(client.parseFilmRows(explicitNull).single().confidence < 0.6)

        val notANumber = """
            {"rows":[{"url":"http://rutracker.org/forum/viewtopic.php?t=1","film_key":"она|2013","titles":["Она"],"year":2013,"confidence":"high"}]}
        """.trimIndent()
        assertTrue(client.parseFilmRows(notANumber).single().confidence < 0.6)

        val mixed = """
            {"rows":[
              {"url":"http://rutracker.org/forum/viewtopic.php?t=1","film_key":"она|2013","titles":["Она"],"year":2013},
              {"url":"http://rutracker.org/forum/viewtopic.php?t=2","film_key":"матрица|1999","titles":["Матрица"],"year":1999,"confidence":0.9}
            ]}
        """.trimIndent()
        val kept = release("http://rutracker.org/forum/viewtopic.php?t=1")
        val applied = release("http://rutracker.org/forum/viewtopic.php?t=2")
        ParseRefinement.apply(listOf(kept, applied), client.parseFilmRows(mixed))
        assertEquals("ungrouped:1", kept.filmKey)
        assertEquals("матрица|1999", applied.filmKey)
    }

    @Test
    fun parseFilmRows_badPayloadReturnsEmptyAndDoesNotThrow() {
        val payloads = listOf(
            "",
            "   ",
            "I could not decide.",
            "{",
            "```json\n{not-json}\n```",
            "null",
            "[]",
            "{\"rows\":",
            "{\"rows\":[}",
            "{}",
            "{\"note\":\"hello\"}",
            "{\"rows\":\"no\"}",
        )
        for (payload in payloads) {
            assertEquals(payload, emptyList<LlmFilmRow>(), client.parseFilmRows(payload))
        }
    }

    @Test
    fun parseFilmRows_aBrokenRowDoesNotDiscardTheRest() {
        val text = """
            {"rows":[
              {"url":"http://rutracker.org/forum/viewtopic.php?t=2","film_key":"матрица|1999","year":"nope","confidence":0.9},
              {"url":"http://rutracker.org/forum/viewtopic.php?t=3","film_key":"она|2013","year":2013,"confidence":0.8}
            ]}
        """.trimIndent()
        val row = client.parseFilmRows(text).single()
        assertEquals("http://rutracker.org/forum/viewtopic.php?t=3", row.url)
        assertEquals("она|2013", row.filmKey)
        assertEquals(0.8, row.confidence, 0.0001)
    }

    private fun release(url: String): SearchFilterPipeline.MutableRelease =
        SearchFilterPipeline.MutableRelease(
            SearchResultItem(url = url, titleRaw = "Она", seeders = 1, leechers = 0),
        ).apply { filmKey = "ungrouped:1" }
}
