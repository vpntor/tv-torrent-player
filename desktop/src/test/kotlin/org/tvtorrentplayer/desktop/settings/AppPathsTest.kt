package org.tvtorrentplayer.desktop.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.DesktopOs
import kotlin.io.path.Path

class AppPathsTest {
    @Test
    fun eachSystemHasItsOwnSettingsFile() {
        val home = Path("/test/user")
        assertEquals(
            Path("/test/user/.config/tvtp-node/settings.json"),
            AppPaths.settingsFile(DesktopOs.Linux, home),
        )
        assertEquals(
            Path("/test/user/Library/Application Support/tvtp-node/settings.json"),
            AppPaths.settingsFile(DesktopOs.Mac, home),
        )
        assertEquals(
            Path("/test/user/AppData/Roaming/tvtp-node/settings.json"),
            AppPaths.settingsFile(DesktopOs.Windows, home),
        )
    }
}
