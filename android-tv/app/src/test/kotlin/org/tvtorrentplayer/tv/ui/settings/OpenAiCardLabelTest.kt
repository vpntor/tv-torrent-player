package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenAiCardLabelTest {

    @Test
    fun blankUrlStaysTheTitle() {
        assertEquals("OpenAI-compatible", OpenAiCardLabel.line("OpenAI-compatible", ""))
    }

    @Test
    fun whitespaceUrlStaysTheTitle() {
        assertEquals("OpenAI-compatible", OpenAiCardLabel.line("OpenAI-compatible", "   "))
    }

    @Test
    fun savedUrlReadsOpenAiCompatibleDotUrl() {
        assertEquals(
            "OpenAI-compatible · https://api.openai.com/v1",
            OpenAiCardLabel.line("OpenAI-compatible", "https://api.openai.com/v1"),
        )
    }
}
