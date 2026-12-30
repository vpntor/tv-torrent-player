package org.tvtorrentplayer.desktop.autostart

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.tvtorrentplayer.desktop.DesktopOs
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

class AutostartPlanTest {
    @TempDir
    lateinit var home: Path

    @Test
    fun linuxWritesADesktopEntryAndRemovesItWhenDisabled() {
        val on = AutostartPlan.spec(DesktopOs.Linux, "/opt/tvtp-node/bin/tvtp-node", enabled = true)!!
        AutostartWriter.apply(home, on)
        val file = home.resolve(on.relativePath)
        val text = file.readText()
        assertTrue(text.contains("Exec=\"/opt/tvtp-node/bin/tvtp-node\""))
        assertTrue(text.contains("Icon=/opt/tvtp-node/lib/tvtp-node.png"))
        AutostartWriter.apply(home, AutostartPlan.spec(DesktopOs.Linux, "/opt/tvtp-node/bin/tvtp-node", enabled = false)!!)
        assertFalse(file.exists())
    }

    @Test
    fun macAndWindowsNameTheirOwnFiles() {
        val mac = AutostartPlan.spec(DesktopOs.Mac, "/Applications/TV Torrent Player Node.app", enabled = true)!!
        assertTrue(mac.relativePath.endsWith("org.tvtorrentplayer.node.plist"))
        assertTrue(mac.content!!.contains("<string>/Applications/TV Torrent Player Node.app</string>"))
        val windows = AutostartPlan.spec(DesktopOs.Windows, "C:\\Program Files\\tvtp-node\\tvtp-node.exe", enabled = true)!!
        assertTrue(windows.relativePath.endsWith("TV Torrent Player Node.cmd"))
        assertTrue(windows.content!!.contains("\"C:\\Program Files\\tvtp-node\\tvtp-node.exe\""))
    }

    @Test
    fun aPathThatCouldBreakTheFileIsRefused() {
        assertNull(AutostartPlan.spec(DesktopOs.Linux, "/tmp/bad\"app", enabled = true))
        assertNull(AutostartPlan.spec(DesktopOs.Windows, "C:\\a&b.exe", enabled = true))
        assertNull(AutostartPlan.spec(DesktopOs.Mac, "", enabled = true))
    }
}
