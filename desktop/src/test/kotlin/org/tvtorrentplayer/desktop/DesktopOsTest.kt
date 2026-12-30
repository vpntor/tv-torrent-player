package org.tvtorrentplayer.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DesktopOsTest {
    @Test
    fun mapsTheThreeNames() {
        assertEquals(DesktopOs.Linux, DesktopOs.fromOsName("Linux"))
        assertEquals(DesktopOs.Windows, DesktopOs.fromOsName("Windows 11"))
        assertEquals(DesktopOs.Mac, DesktopOs.fromOsName("Mac OS X"))
    }
}
