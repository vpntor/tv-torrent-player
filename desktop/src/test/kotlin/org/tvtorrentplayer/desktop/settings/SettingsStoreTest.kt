package org.tvtorrentplayer.desktop.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class SettingsStoreTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun missingFileUsesDefaults() {
        val loaded = SettingsStore(dir.resolve("settings.json")).load()
        assertEquals(8765, loaded.port)
        assertEquals(false, loaded.startNodeOnLaunch)
        assertEquals(true, loaded.closeToTray)
    }

    @Test
    fun roundTripKeepsThePortAndTheToggles() {
        val file = dir.resolve("settings.json")
        val store = SettingsStore(file)
        store.save(
            NodeDesktopSettings(
                port = 9000,
                startNodeOnLaunch = true,
                startOnLogin = true,
                closeToTray = false,
            ),
        )
        val loaded = store.load()
        assertEquals(9000, loaded.port)
        assertEquals(true, loaded.startOnLogin)
        assertEquals(false, loaded.closeToTray)
    }

    @Test
    fun corruptFileUsesDefaults() {
        val file = dir.resolve("settings.json")
        file.writeText("{")
        assertEquals(8765, SettingsStore(file).load().port)
    }

    @Test
    fun rejectedPortsStayUnchanged() {
        val current = NodeDesktopSettings(port = 8765)
        assertEquals(8765, updatePort(current, "8766").port)
        assertEquals(8765, updatePort(current, "80").port)
        assertEquals(8765, updatePort(current, "").port)
        assertEquals(9000, updatePort(current, "9000").port)
    }
}
