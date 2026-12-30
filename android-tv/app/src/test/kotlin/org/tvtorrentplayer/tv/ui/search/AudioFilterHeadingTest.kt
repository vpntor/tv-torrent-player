package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFilterHeadingTest {

    @Test
    fun noSelectionReturnsTheHeader() {
        assertEquals("Audio languages", AudioFilterHeading.line("Audio languages", emptyList()))
    }

    @Test
    fun trimmedLabelsFollowTheHeader() {
        assertEquals(
            "Audio languages · Russian, English",
            AudioFilterHeading.line("Audio languages", listOf(" Russian ", "English")),
        )
    }

    @Test
    fun blankLabelsReturnTheHeader() {
        assertEquals(
            "Audio languages",
            AudioFilterHeading.line("Audio languages", listOf(" ", "")),
        )
    }
}
