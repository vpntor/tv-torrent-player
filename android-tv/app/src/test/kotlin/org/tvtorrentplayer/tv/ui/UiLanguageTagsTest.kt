package org.tvtorrentplayer.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UiLanguageTagsTest {

    @Test
    fun onlyEnglishRussianAndUkrainianAreKept() {
        assertEquals("en", UiLanguageTags.normalize(null))
        assertEquals("en", UiLanguageTags.normalize("en-US"))
        assertEquals("ru", UiLanguageTags.normalize("ru"))
        assertEquals("uk", UiLanguageTags.normalize("uk-UA"))
        assertEquals("en", UiLanguageTags.normalize("de"))
    }
}
