package org.tvtorrentplayer.desktop.node

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.DesktopText
import org.tvtorrentplayer.desktop.tray.TrayCommand
import org.tvtorrentplayer.desktop.tray.statusLine
import org.tvtorrentplayer.desktop.tray.trayEntries

class PortProbeTest {

    @Test
    fun anOutOfRangePortDoesNotConnect() {
        var calls = 0
        assertFalse(PortProbe.taken(0) { calls += 1; true })
        assertFalse(PortProbe.taken(70000) { calls += 1; true })
        assertEquals(0, calls)
    }

    @Test
    fun aListeningPortDisablesStart() {
        val taken = PortProbe.taken(8765) { true }
        val start = trayEntries(owned = false, portTaken = taken).first { it.command == TrayCommand.Start }
        assertFalse(start.enabled)
        assertEquals(DesktopText.statusPortTaken, statusLine(owned = false, portTaken = taken, port = 8765))
    }

    @Test
    fun aFreePortLeavesStartEnabled() {
        val taken = PortProbe.taken(8765) { false }
        val start = trayEntries(owned = false, portTaken = taken).first { it.command == TrayCommand.Start }
        assertTrue(start.enabled)
        assertEquals(DesktopText.statusStopped, statusLine(owned = false, portTaken = taken, port = 8765))
    }
}
