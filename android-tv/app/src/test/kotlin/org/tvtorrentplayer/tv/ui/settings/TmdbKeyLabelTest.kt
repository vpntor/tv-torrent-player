package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class TmdbKeyLabelTest {

    @Test
    fun savedStateFollowsTheTitle() {
        assertEquals("TMDB · Saved", TmdbKeyLabel.line("TMDB", "Saved"))
    }

    @Test
    fun blankStateStaysTheTitle() {
        assertEquals("TMDB", TmdbKeyLabel.line("TMDB", " "))
    }
}
