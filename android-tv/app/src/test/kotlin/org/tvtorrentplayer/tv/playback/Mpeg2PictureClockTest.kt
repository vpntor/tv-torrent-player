package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mpeg2PictureClockTest {

    @Test
    fun missingPesTimeDoesNotMoveTheAnchor() {
        val clock = Mpeg2DisplayClock()
        clock.packetStarted(132_000L)
        clock.onPicture(2)
        clock.packetStarted(0L)
        clock.onStartCode(0)
        clock.onPicture(0)
        val emitted = clock.pollEmittedTime()
        assertEquals(132_000L, emitted)
        clock.onStartCode(0)
        clock.onPicture(1)
        assertEquals(52_000L, clock.pollEmittedTime())
    }

    @Test
    fun picturesInOneGopAreFortyMillisecondsApartInDisplayOrder() {
        val clock = Mpeg2DisplayClock()
        clock.setFrameRateCode(3)
        assertEquals(40_000L, clock.frameDurationUs)

        val temporals = intArrayOf(2, 0, 1, 5, 3, 4, 8, 6, 7, 11, 9, 10, 14, 12, 13)
        clock.packetStarted(132_000L)
        val emitted = mutableListOf<Long>()
        for (temporal in temporals) {
            clock.onStartCode(0)
            clock.onPicture(temporal)
            clock.pollEmittedTime()?.let { emitted.add(it) }
        }

        clock.packetStarted(732_000L)
        clock.onStartCode(0xB3)
        clock.pollEmittedTime()?.let { emitted.add(it) }
        assertEquals(temporals.size, emitted.size)
        val display = emitted.sorted()
        for (i in 1 until display.size) {
            assertEquals(40_000L, display[i] - display[i - 1])
        }
        assertEquals(52_000L, display.first())
        assertEquals(612_000L, display.last())

        clock.packetStarted(0L)
        clock.onStartCode(0)
        clock.onPicture(2)
        clock.onStartCode(0xB3)
        assertEquals(732_000L, clock.pollEmittedTime())
        assertNull(clock.pollEmittedTime())
    }

    @Test
    fun scannerReadsASplitPictureHeader() {
        val clock = Mpeg2DisplayClock()
        val scanner = Mpeg2PictureScanner(clock)
        clock.packetStarted(132_000L)

        val first = byteArrayOf(0x00, 0x00, 0x01, 0x00, 0x00, 0x90.toByte())
        scanner.scan(first, 0, first.size)
        val split = byteArrayOf(0x00, 0x00, 0x01, 0x00, 0x00)
        scanner.scan(split, 0, split.size)
        scanner.scan(byteArrayOf(0x18), 0, 1)
        assertEquals(132_000L, clock.pollEmittedTime())
        clock.onStartCode(0xB3)
        assertEquals(52_000L, clock.pollEmittedTime())
    }
}
