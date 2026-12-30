package tvtp.node.routes

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchResponseTest {

    @Test
    fun decodesQueryAndPage() {
        val req = Json.decodeFromString<SearchRequest>("""{"query":"dune","page":2}""")
        assertEquals("dune", req.query)
        assertEquals(2, req.page)
    }

    @Test
    fun missingPageDecodesAsOne() {
        val req = Json.decodeFromString<SearchRequest>("""{"query":"dune"}""")
        assertEquals(1, req.page)
    }

    @Test
    fun encodedResponseKeepsTheResultInResultsAndItems() {
        val item = SearchResultItem(
            url = "https://rutracker.org/forum/viewtopic.php?t=1",
            title_raw = "Dune",
            forum_id = 1950,
            size_bytes = 1_000L,
            seeders = 4,
            leechers = 1,
            quality_tags = listOf("1080p"),
        )
        val response = SearchResponse(
            query = "dune",
            page = 2,
            total_pages = 3,
            fetched_at = "2024-01-01T00:00:00Z",
            results = listOf(item),
            items = listOf(item),
        )
        val encoded = Json.encodeToString(response)
        val root = Json.parseToJsonElement(encoded).jsonObject
        val results = root.getValue("results").jsonArray
        val items = root.getValue("items").jsonArray
        assertEquals(results, items)
        val decoded = Json.decodeFromString<SearchResponse>(encoded)
        assertEquals(listOf(item), decoded.results)
        assertEquals(listOf(item), decoded.items)
    }
}
