package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureReadGateTest {

    @Test
    fun aNewerPictureReadRetiresThePreviousRange() {
        val gate = PictureReadGate()
        val first = gate.open()
        assertFalse(gate.superseded(first))
        val second = gate.open()
        assertTrue(gate.superseded(first))
        assertFalse(gate.superseded(second))
    }
}
