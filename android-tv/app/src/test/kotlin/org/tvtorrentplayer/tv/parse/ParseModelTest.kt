package org.tvtorrentplayer.tv.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.data.AppSettings
import org.tvtorrentplayer.tv.network.SearchResultItem
import org.tvtorrentplayer.tv.search.SearchFilterPipeline

class ParseModelTest {

    @Test
    fun defaultSettings_leaveTheModelOff() {
        val settings = AppSettings()
        assertEquals(ParseModelProvider.OFF, settings.parseModelProvider)
        assertFalse(settings.shareParseKnowledge)
    }

    @Test
    fun geminiAliases_matchTheOfficialLatestNames() {
        assertEquals("gemini-3.5-flash-lite", GeminiAlias.FLASH_LITE_35.modelId)
        assertEquals("gemini-3.5-flash-lite", GeminiAlias.DEFAULT.modelId)
        assertEquals("gemini-3.5-flash-lite", AppSettings().geminiModelId)
        assertEquals("gemini-pro-latest", GeminiAlias.PRO_LATEST.modelId)
        assertEquals("gemini-flash-latest", GeminiAlias.FLASH_LATEST.modelId)
        assertEquals("gemini-flash-lite-latest", GeminiAlias.FLASH_LITE_LATEST.modelId)
        assertEquals(GeminiAlias.DEFAULT, GeminiAlias.fromModelId(null))
        assertEquals(GeminiAlias.DEFAULT, GeminiAlias.fromModelId("nope"))
        assertEquals(GeminiAlias.FLASH_LATEST, GeminiAlias.fromModelId("gemini-flash-latest"))
        assertTrue(
            ParseModelRequest.geminiUrl(AppSettings().geminiModelId, "key")
                .contains("/v1beta/models/gemini-3.5-flash-lite:generateContent"),
        )
    }

    @Test
    fun openAi_omitsTheKeyForAHomeServer_andRequiresItForOfficial() {
        assertTrue(
            ParseModelRequest.openAiAuthorization("http://192.168.1.20:8000/v1", "") is OpenAiAuth.Omit,
        )
        assertTrue(
            ParseModelRequest.openAiAuthorization("https://api.openai.com/v1", "") is OpenAiAuth.KeyRequired,
        )
        val bearer = ParseModelRequest.openAiAuthorization("https://api.openai.com/v1", "sk-test")
        assertTrue(bearer is OpenAiAuth.Bearer)
        val homeBody = ParseModelRequest.openAiBodyForHost("http://127.0.0.1:8000/v1", "", "hi")
        assertFalse(homeBody.contains("\"model\""))
        assertFalse(homeBody.contains("Authorization"))
        val official = ParseModelRequest.openAiBodyForHost("https://api.openai.com/v1", "", "hi")
        assertTrue(official.contains("gpt-4o-mini"))
    }

    @Test
    fun refinement_keepsABareShortNameApart_andAcceptsAYearKey() {
        assertFalse(ParseRefinement.acceptKey("она"))
        assertTrue(ParseRefinement.acceptKey("она|2013"))
        assertTrue(ParseRefinement.acceptKey("tt0133093"))
        assertTrue(ParseRefinement.acceptKey("ungrouped:42"))
        assertTrue(ParseRefinement.acceptKey("игра престолов|S01-S08"))
        assertTrue(ParseRefinement.acceptKey("чужой против хищника|2004+2007"))
        assertFalse(ParseRefinement.acceptKey("игра престолов|S01"))
        assertFalse(ParseRefinement.acceptKey("|S01-S08"))
        val release = SearchFilterPipeline.MutableRelease(
            SearchResultItem(url = "http://rutracker.org/forum/viewtopic.php?t=1", titleRaw = "Она", seeders = 1, leechers = 0),
        ).apply { filmKey = "ungrouped:1" }
        val changed = ParseRefinement.apply(
            listOf(release),
            listOf(LlmFilmRow(url = release.item.url, filmKey = "она", confidence = 0.99)),
        )
        assertEquals(0, changed)
        assertEquals("ungrouped:1", release.filmKey)
        ParseRefinement.apply(
            listOf(release),
            listOf(LlmFilmRow(url = release.item.url, filmKey = "она|2013", titles = listOf("Она"), year = 2013, confidence = 0.9)),
        )
        assertEquals("она|2013", release.filmKey)
    }

    @Test
    fun searchPrompt_teachesTheV3FilmKeyShape() {
        val prompt = ParseJson.searchPrompt(
            "космическая",
            listOf(
                "https://rutracker.org/forum/viewtopic.php?t=42" to
                    "2001 год: Космическая одиссея [1968]",
            ),
        )
        assertTrue(prompt.contains("same film_key shape"))
        assertTrue(prompt.contains("beats a year inside the title"))
        assertTrue(prompt.contains("|1968"))
        assertTrue(prompt.contains("|S01-S08"))
        assertTrue(prompt.contains("is not season 1"))
        assertTrue(prompt.contains("3D is an edition"))
        assertTrue(prompt.contains("Part words fold to a number"))
        assertTrue(prompt.contains("year+year"))
        assertTrue(prompt.contains("2004+2007"))
        assertTrue(prompt.contains("ungrouped:"))
        assertTrue(prompt.contains("tt plus 7 or 8 digits"))
        assertFalse(prompt.contains("not its left edge"))
        assertFalse(prompt.contains("only when a tt id or a year is already there"))
        assertTrue(prompt.contains("космическая"))
        assertTrue(prompt.contains("t=42"))
        assertTrue(prompt.contains("2001 год: Космическая одиссея"))
    }

    @Test
    fun knowledge_trustsThreeIdenticalSubmissions() {
        val one = KnowledgeSubmission("http://example/t", "page-v2", "sha256:aa", "{\"a\":1}", "c1")
        val two = one.copy(contributorId = "c2")
        val three = one.copy(contributorId = "c3")
        val different = one.copy(canonicalJson = "{\"a\":2}", contributorId = "c4")
        assertTrue(KnowledgeExchange.accepted(listOf(one, two)).isEmpty())
        assertEquals(1, KnowledgeExchange.accepted(listOf(one, two, three, different)).size)
        val packed = KnowledgeExchange.packInfoHashes(listOf("A".repeat(40), "zz", "B".repeat(40)))
        assertEquals(listOf("a".repeat(40), "b".repeat(40)), KnowledgeExchange.unpackInfoHashes(packed))
        val canonical = KnowledgeExchange.canonicalJson("""{"b":1,"a":2}""")
        assertTrue(canonical.indexOf("\"a\"") < canonical.indexOf("\"b\""))
    }
}
