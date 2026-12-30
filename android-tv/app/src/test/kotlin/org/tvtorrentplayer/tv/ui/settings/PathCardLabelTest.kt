package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PathCardLabelTest {

    @Test
    fun blankPathStaysTheTitle() {
        assertEquals("RuTracker path", PathCardLabel.line("RuTracker path", ""))
    }

    @Test
    fun whitespacePathStaysTheTitle() {
        assertEquals("RuTracker path", PathCardLabel.line("RuTracker path", "   "))
    }

    @Test
    fun savedPathReadsRuTrackerPathDotHomeNode() {
        assertEquals(
            "RuTracker path · home_node",
            PathCardLabel.line("RuTracker path", "home_node"),
        )
    }
}
