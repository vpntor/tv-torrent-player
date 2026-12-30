package org.tvtorrentplayer.tv.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioPickerHeadingTest {

    @Test
    fun zeroSelectedLeavesTheTitle() {
        assertEquals("Audio languages", AudioPickerHeading.line("Audio languages", 0))
    }

    @Test
    fun negativeSelectedLeavesTheTitle() {
        assertEquals("Audio languages", AudioPickerHeading.line("Audio languages", -1))
    }

    @Test
    fun oneSelectedAppendsTheNumber() {
        assertEquals("Audio languages · 1", AudioPickerHeading.line("Audio languages", 1))
    }
}
