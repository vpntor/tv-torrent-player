package org.tvtorrentplayer.desktop.tray

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import org.tvtorrentplayer.desktop.DesktopCopy
import java.awt.Dimension
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

@Composable
fun AppTray(
    copy: DesktopCopy,
    entries: List<TrayEntry>,
    onCommand: (TrayCommand) -> Unit,
    onOpen: () -> Unit,
) {
    if (!SystemTray.isSupported()) return
    val holder = remember { TrayHolder(copy.title) }
    DisposableEffect(copy.title) {
        holder.install(onOpen)
        onDispose { holder.remove() }
    }
    SideEffect {
        holder.menu(entries, onCommand)
    }
}

private class TrayHolder(private val title: String) {
    private var icon: TrayIcon? = null
    private var shown: String = ""
    private var command: (TrayCommand) -> Unit = {}

    fun install(onOpen: () -> Unit) {
        if (icon != null || !SystemTray.isSupported()) return
        val tray = SystemTray.getSystemTray()
        val image = trayImage(tray.trayIconSize)
        val popup = PopupMenu()
        val created = TrayIcon(image, title, popup)
        created.isImageAutoSize = false
        created.addActionListener { onOpen() }
        tray.add(created)
        icon = created
    }

    fun menu(entries: List<TrayEntry>, onCommand: (TrayCommand) -> Unit) {
        val popup = icon?.popupMenu ?: return
        command = onCommand
        val signature = entries.joinToString("\n") {
            "${it.dividerBefore}|${it.enabled}|${it.command}|${it.label}"
        }
        if (signature == shown) return
        popup.removeAll()
        entries.forEach { entry ->
            if (entry.dividerBefore) popup.addSeparator()
            val item = MenuItem(entry.label)
            item.isEnabled = entry.enabled
            item.addActionListener {
                if (entry.enabled) command(entry.command)
            }
            popup.add(item)
        }
        shown = signature
    }

    fun remove() {
        val current = icon ?: return
        SystemTray.getSystemTray().remove(current)
        icon = null
        shown = ""
    }
}

internal fun trayMarkName(requestedSide: Int): String = when {
    requestedSide == 24 || requestedSide < 22 -> "tray.png"
    requestedSide < 32 -> "tray-22.png"
    else -> "tray-32.png"
}

private fun trayImage(requested: Dimension): BufferedImage {
    val requestedSide = maxOf(requested.width, requested.height)
    val mark = ImageIO.read(
        checkNotNull(TrayHolder::class.java.classLoader.getResourceAsStream(trayMarkName(requestedSide))),
    )
    val canvas = maxOf(requestedSide, mark.width).coerceIn(16, 48)
    if (canvas == mark.width && canvas == mark.height) return mark
    val image = BufferedImage(canvas, canvas, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.drawImage(mark, 0, 0, null)
    graphics.dispose()
    return image
}
