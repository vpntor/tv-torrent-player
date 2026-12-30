package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchLanguageChipTest {

    @Test
    fun notSelectedReturnsTheLabel() {
        assertEquals("English", SearchLanguageChip.line("English", "On", false))
    }

    @Test
    fun selectedWithBlankOnWordReturnsCheckAndLabel() {
        assertEquals("✓ English", SearchLanguageChip.line("English", "", true))
    }

    @Test
    fun selectedWithWhitespaceOnWordReturnsCheckAndLabel() {
        assertEquals("✓ English", SearchLanguageChip.line("English", "   ", true))
    }

    @Test
    fun selectedWithOnWordNamesThatItIsOn() {
        assertEquals("✓ English · On", SearchLanguageChip.line("English", "On", true))
    }
}
