package org.tvtorrentplayer.tv.ui.newfilms

import org.junit.Assert.assertEquals
import org.junit.Test

class NewFilmsStatusCountTest {

    @Test
    fun zeroCountLeavesTheStatus() {
        assertEquals(
            "No releases larger than 8 GB are hidden",
            NewFilmsStatusCount.line("No releases larger than 8 GB are hidden", 0),
        )
    }

    @Test
    fun negativeCountLeavesTheStatus() {
        assertEquals(
            "No releases larger than 8 GB are hidden",
            NewFilmsStatusCount.line("No releases larger than 8 GB are hidden", -1),
        )
    }

    @Test
    fun positiveCountAppendsTheNumber() {
        assertEquals(
            "No releases larger than 8 GB are hidden · 40",
            NewFilmsStatusCount.line("No releases larger than 8 GB are hidden", 40),
        )
    }
}
