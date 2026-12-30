package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsRestartFocusTest {
    @Test
    fun openingThePageDoesNotKeepFocusOnRestart() {
        assertTrue(DetailsRestartFocus.stealBackToPlay(restartFocused = true, armedByRight = false))
        assertFalse(DetailsRestartFocus.stealBackToPlay(restartFocused = false, armedByRight = false))
    }

    @Test
    fun rightFromPlayKeepsTheRestartIcon() {
        assertFalse(DetailsRestartFocus.stealBackToPlay(restartFocused = true, armedByRight = true))
    }
}
