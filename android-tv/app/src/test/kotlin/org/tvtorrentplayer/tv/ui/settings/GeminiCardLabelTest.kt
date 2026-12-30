package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiCardLabelTest {

    @Test
    fun blankModelIdStaysTheTitle() {
        assertEquals("Gemini", GeminiCardLabel.line("Gemini", ""))
    }

    @Test
    fun whitespaceModelIdStaysTheTitle() {
        assertEquals("Gemini", GeminiCardLabel.line("Gemini", "   "))
    }

    @Test
    fun savedModelIdReadsGeminiDotModelId() {
        assertEquals(
            "Gemini · gemini-2.5-flash",
            GeminiCardLabel.line("Gemini", "gemini-2.5-flash"),
        )
    }
}
