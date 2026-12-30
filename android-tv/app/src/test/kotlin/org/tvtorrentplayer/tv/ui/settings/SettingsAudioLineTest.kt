package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsAudioLineTest {

    @Test
    fun emptyReturnsEmpty() {
        assertEquals("", SettingsAudioLine.line(emptyList()))
    }

    @Test
    fun blanksReturnEmpty() {
        assertEquals("", SettingsAudioLine.line(listOf("", "   ")))
    }

    @Test
    fun singleEnglishStaysEnglish() {
        assertEquals("English", SettingsAudioLine.line(listOf("English")))
    }

    @Test
    fun trimsAndJoinsInOrder() {
        assertEquals(
            "Russian, English",
            SettingsAudioLine.line(listOf(" Russian ", "English")),
        )
    }
}
