package org.tvtorrentplayer.desktop.tray

import org.tvtorrentplayer.desktop.DesktopCopy
import org.tvtorrentplayer.desktop.DesktopText
import org.tvtorrentplayer.desktop.settings.isUserPort

enum class TrayCommand {
    Label,
    OpenDownloads,
    Start,
    Stop,
    Quit,
}

data class TrayEntry(
    val label: String,
    val command: TrayCommand,
    val enabled: Boolean,
    val dividerBefore: Boolean = false,
)

enum class CloseAction {
    HideToTray,
    Quit,
}

fun closeAction(closeToTray: Boolean): CloseAction =
    if (closeToTray) CloseAction.HideToTray else CloseAction.Quit

fun trayEntries(
    owned: Boolean,
    portTaken: Boolean,
    port: Int = 8765,
    copy: DesktopCopy = DesktopText.english,
): List<TrayEntry> {
    val node = if (owned) {
        TrayEntry(copy.stop, TrayCommand.Stop, enabled = true)
    } else {
        TrayEntry(copy.start, TrayCommand.Start, enabled = !portTaken)
    }
    return listOf(
        TrayEntry(copy.title, TrayCommand.Label, enabled = false),
        TrayEntry(statusLine(owned, portTaken, port, copy), TrayCommand.Label, enabled = false),
        TrayEntry(copy.openDownloads, TrayCommand.OpenDownloads, enabled = true, dividerBefore = true),
        node,
        TrayEntry(copy.quit, TrayCommand.Quit, enabled = true),
    )
}

fun statusLine(owned: Boolean, portTaken: Boolean, port: Int, copy: DesktopCopy = DesktopText.english): String = when {
    !isUserPort(port) -> copy.statusReserved
    owned -> copy.statusRunning
    portTaken -> copy.statusPortTaken
    else -> copy.statusStopped
}
