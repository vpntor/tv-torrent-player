package org.tvtorrentplayer.desktop.tray

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.DesktopText

class TrayMenuTest {
    @Test
    fun closeHidesWhenTheTrayOptionIsOn() {
        assertEquals(CloseAction.HideToTray, closeAction(true))
        assertEquals(CloseAction.Quit, closeAction(false))
    }

    @Test
    fun aFreePortOffersStart() {
        val entries = trayEntries(owned = false, portTaken = false)
        assertEquals(
            listOf(TrayCommand.Label, TrayCommand.Label, TrayCommand.OpenDownloads, TrayCommand.Start, TrayCommand.Quit),
            entries.map { it.command },
        )
        assertEquals(DesktopText.title, entries[0].label)
        assertEquals(DesktopText.statusStopped, entries[1].label)
        assertEquals(DesktopText.openDownloads, entries[2].label)
        assertTrue(entries[2].dividerBefore)
        assertTrue(entries.first { it.command == TrayCommand.Start }.enabled)
    }

    @Test
    fun aPortHeldByAnotherProcessCannotBeStartedOrStopped() {
        val entries = trayEntries(owned = false, portTaken = true)
        assertEquals(
            listOf(TrayCommand.Label, TrayCommand.Label, TrayCommand.OpenDownloads, TrayCommand.Start, TrayCommand.Quit),
            entries.map { it.command },
        )
        assertFalse(entries.first { it.command == TrayCommand.Start }.enabled)
        assertEquals(DesktopText.statusPortTaken, statusLine(owned = false, portTaken = true, port = 8765))
    }

    @Test
    fun anOwnedNodeOffersStop() {
        val entries = trayEntries(owned = true, portTaken = true)
        assertEquals(
            listOf(TrayCommand.Label, TrayCommand.Label, TrayCommand.OpenDownloads, TrayCommand.Stop, TrayCommand.Quit),
            entries.map { it.command },
        )
        assertEquals(DesktopText.statusRunning, entries[1].label)
        assertEquals(DesktopText.statusRunning, statusLine(owned = true, portTaken = true, port = 8765))
    }

    @Test
    fun theNormalizerPortIsReserved() {
        assertEquals(DesktopText.statusReserved, statusLine(owned = false, portTaken = false, port = 8766))
    }
}
