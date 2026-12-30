package org.tvtorrentplayer.tv.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerPickTest {

    @Test
    fun englishInterfaceKeepsTheEnglishTrailer() {
        val key = TrailerPick.youtubeKey(
            listOf(
                clip("ru", "ruTrailer", official = true),
                clip("en", "enFan", official = false),
                clip("en", "enOfficial", official = true),
            ),
            "en",
        )
        assertEquals("enOfficial", key)
    }

    @Test
    fun missingTargetLanguageFallsBackToEnglish() {
        assertEquals(
            "enOfficial",
            TrailerPick.youtubeKey(
                listOf(clip("en", "enOfficial", official = true)),
                "ru",
            ),
        )
    }

    @Test
    fun ukrainianUsesItsOwnTrailerBeforeEnglish() {
        assertEquals(
            "ukOfficial",
            TrailerPick.youtubeKey(
                listOf(
                    clip("en", "enOfficial", official = true),
                    clip("uk", "ukOfficial", official = false),
                ),
                "uk",
            ),
        )
    }

    @Test
    fun noTrailerAtAllStaysEmpty() {
        assertNull(
            TrailerPick.youtubeKey(
                listOf(clip("de", "deOfficial", official = true)),
                "ru",
            ),
        )
    }

    @Test
    fun teaserIsNotATrailer() {
        assertNull(
            TrailerPick.youtubeKey(
                listOf(clip("en", "teaser", official = true, type = "Teaser")),
                "en",
            ),
        )
    }

    private fun clip(language: String, key: String, official: Boolean, type: String = "Trailer") =
        TrailerClip("YouTube", type, language, key, official)
}
