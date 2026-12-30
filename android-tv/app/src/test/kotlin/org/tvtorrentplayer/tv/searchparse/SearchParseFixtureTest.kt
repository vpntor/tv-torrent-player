package org.tvtorrentplayer.tv.searchparse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SearchParseFixtureTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun algoVersionIsV2() {
        assertEquals("v3", SearchParseAlgo.ALGO_VERSION)
    }

    @Test
    fun allFixturesMatchExpected() {
        val root = repoRoot()
        val fixturesDir = root.resolve("services/searchparse/tests/fixtures")
        for (file in fixturesDir.listFiles()?.sortedBy { it.name } ?: emptyList()) {
            if (!file.name.endsWith(".json")) continue
            val fx = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            val inp = fx["input"]?.jsonObject ?: JsonObject(emptyMap())
            val expected = fx["expected"]?.jsonObject ?: JsonObject(emptyMap())
            val results = inp["results"]?.jsonArray
            if (results != null) {
                for (i in results.indices) {
                    val r = results[i].jsonObject
                    val parsed = SearchParseAlgo.parseRow(
                        r.str("title_raw"),
                        r.str("url"),
                    )
                    val er = expected["rows"]?.jsonArray?.getOrNull(i)?.jsonObject ?: continue
                    if (er.containsKey("film_key")) {
                        assertEquals("${file.name} film_key row $i", er.str("film_key"), parsed.filmKey)
                    }
                    for (key in listOf("year", "season", "episode")) {
                        er[key]?.jsonPrimitive?.intOrNull?.let { exp ->
                            assertEquals("${file.name} $key row $i", exp, parsedField(parsed, key))
                        }
                    }
                    er.strOrNull("imdb_like_id")?.let { exp ->
                        assertEquals("${file.name} imdb_like_id row $i", exp, parsed.imdbLikeId)
                    }
                }
            }
            val query = inp.strOrNull("query").orEmpty()
            if (query.isNotEmpty()) {
                val parsed = SearchParseAlgo.parseQuery(query)
                val eq = expected["query"]?.jsonObject ?: continue
                for ((key, el) in eq) {
                    val expectedVal = (el as? JsonPrimitive)?.let {
                        when {
                            it.isString -> it.content
                            else -> it.intOrNull
                        }
                    }
                    val actual = when (key) {
                        "title" -> parsed.title
                        "year" -> parsed.year
                        "season" -> parsed.season
                        "episode" -> parsed.episode
                        else -> null
                    }
                    assertEquals("${file.name} query.$key", expectedVal, actual)
                }
            }
        }
    }

    private fun parsedField(parsed: RowParse, key: String): Any? = when (key) {
        "year" -> parsed.year
        "imdb_like_id" -> parsed.imdbLikeId
        "season" -> parsed.season
        "episode" -> parsed.episode
        else -> null
    }

    private fun JsonObject.str(key: String): String =
        this[key]!!.jsonPrimitive.content

    private fun JsonObject.strOrNull(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            if (dir.resolve("services/searchparse/algo.py").isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(System.getProperty("user.dir")).absoluteFile.parentFile?.parentFile
            ?: File(System.getProperty("user.dir")).absoluteFile
    }
}
