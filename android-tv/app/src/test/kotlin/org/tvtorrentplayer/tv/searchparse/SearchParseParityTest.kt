package org.tvtorrentplayer.tv.searchparse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchParseParityTest {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Test
    fun writeKotlinParityOutput() {
        val root = repoRoot()
        val fixturesDir = root.resolve("services/searchparse/tests/fixtures")
        val corpusFile = root.resolve("services/searchparse/tests/parity.json")
        assertTrue("parity.json missing at ${corpusFile.path}", corpusFile.isFile)

        val rowBuilder = mutableListOf<JsonElement>()
        val seenQueries = linkedSetOf<String>()

        for (file in fixturesDir.listFiles()?.sortedBy { it.name } ?: emptyList()) {
            if (!file.name.endsWith(".json")) continue
            val fx = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            val inp = fx["input"]?.jsonObject ?: JsonObject(emptyMap())
            inp["query"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }?.let { seenQueries.add(it) }
            for (r in inp["results"]?.jsonArray ?: JsonArray(emptyList())) {
                val ro = r.jsonObject
                rowBuilder.add(rowJson(ro["title_raw"]!!.jsonPrimitive.content, ro["url"]!!.jsonPrimitive.content))
            }
        }

        val corpus = json.parseToJsonElement(corpusFile.readText(Charsets.UTF_8)).jsonObject
        for (r in corpus["rows"]!!.jsonArray) {
            val ro = r.jsonObject
            rowBuilder.add(
                rowJson(
                    ro["title_raw"]!!.jsonPrimitive.content,
                    ro["url"]!!.jsonPrimitive.content,
                ),
            )
        }
        for (q in corpus["queries"]!!.jsonArray) {
            seenQueries.add((q as JsonPrimitive).content)
        }

        val queryBuilder = mutableListOf<JsonElement>()
        for (q in seenQueries) {
            val p = SearchParseAlgo.parseQuery(q)
            queryBuilder.add(
                JsonObject(
                    mapOf(
                        "query" to JsonPrimitive(q),
                        "title" to JsonPrimitive(p.title),
                        "year" to (p.year?.let { JsonPrimitive(it) } ?: JsonNull),
                        "season" to (p.season?.let { JsonPrimitive(it) } ?: JsonNull),
                        "episode" to (p.episode?.let { JsonPrimitive(it) } ?: JsonNull),
                    ),
                ),
            )
        }

        val payload = JsonObject(
            mapOf(
                "rows" to JsonArray(rowBuilder),
                "queries" to JsonArray(queryBuilder),
            ),
        )

        val outDir = androidTvRoot().resolve("app/build/tvsearch-parity")
        outDir.mkdirs()
        val outFile = outDir.resolve("kotlin-output.json")
        outFile.writeText(json.encodeToString(JsonObject.serializer(), payload), Charsets.UTF_8)
        assertTrue(outFile.isFile)
    }

    private fun rowJson(titleRaw: String, url: String): JsonObject {
        val p = SearchParseAlgo.parseRow(titleRaw, url)
        return JsonObject(
            mapOf(
                "title_raw" to JsonPrimitive(titleRaw),
                "url" to JsonPrimitive(url),
                "film_key" to JsonPrimitive(p.filmKey),
                "year" to (p.year?.let { JsonPrimitive(it) } ?: JsonNull),
                "season" to (p.season?.let { JsonPrimitive(it) } ?: JsonNull),
                "episode" to (p.episode?.let { JsonPrimitive(it) } ?: JsonNull),
                "imdb_like_id" to (p.imdbLikeId?.let { JsonPrimitive(it) } ?: JsonNull),
            ),
        )
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            if (dir.resolve("services/searchparse/algo.py").isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(System.getProperty("user.dir")).absoluteFile.parentFile?.parentFile
            ?: File(System.getProperty("user.dir")).absoluteFile
    }

    private fun androidTvRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            if (dir.resolve("app/build.gradle.kts").isFile) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(System.getProperty("user.dir")).absoluteFile
    }
}
