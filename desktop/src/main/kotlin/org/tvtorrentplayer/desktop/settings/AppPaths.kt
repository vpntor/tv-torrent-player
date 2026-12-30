package org.tvtorrentplayer.desktop.settings

import org.tvtorrentplayer.desktop.DesktopOs
import java.nio.file.Path
import kotlin.io.path.Path

object AppPaths {
    fun home(): Path = Path(System.getProperty("user.home"))

    fun settingsFile(os: DesktopOs, home: Path): Path = when (os) {
        DesktopOs.Linux -> home.resolve(".config/tvtp-node/settings.json")
        DesktopOs.Mac -> home.resolve("Library/Application Support/tvtp-node/settings.json")
        DesktopOs.Windows -> home.resolve("AppData/Roaming/tvtp-node/settings.json")
    }

    fun lockFile(os: DesktopOs, home: Path): Path = settingsFile(os, home).resolveSibling("instance.lock")
}
