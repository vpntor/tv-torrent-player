package org.tvtorrentplayer.desktop.autostart

import org.tvtorrentplayer.desktop.DesktopOs
import java.nio.file.Files
import java.nio.file.Path

data class AutostartSpec(
    val relativePath: String,
    val content: String?,
)

object AutostartPlan {
    fun spec(os: DesktopOs, exePath: String, enabled: Boolean): AutostartSpec? {
        val relative = relativePath(os)
        if (!enabled) return AutostartSpec(relative, null)
        val content = content(os, exePath) ?: return null
        return AutostartSpec(relative, content)
    }

    private fun relativePath(os: DesktopOs): String = when (os) {
        DesktopOs.Linux -> ".config/autostart/tvtp-node.desktop"
        DesktopOs.Mac -> "Library/LaunchAgents/org.tvtorrentplayer.node.plist"
        DesktopOs.Windows -> "AppData/Roaming/Microsoft/Windows/Start Menu/Programs/Startup/TV Torrent Player Node.cmd"
    }

    private fun content(os: DesktopOs, exePath: String): String? {
        if (!safePath(exePath)) return null
        return when (os) {
            DesktopOs.Linux -> linux(exePath)
            DesktopOs.Mac -> mac(exePath)
            DesktopOs.Windows -> windows(exePath)
        }
    }

    private fun safePath(exePath: String): Boolean {
        if (exePath.isBlank()) return false
        if (exePath.any { it == '\n' || it == '\r' || it == '"' || it == '&' || it == '|' || it == '<' || it == '>' }) {
            return false
        }
        return true
    }

    private fun linux(exePath: String): String {
        val lines = mutableListOf(
            "[Desktop Entry]",
            "Type=Application",
            "Name=TV Torrent Player Node",
            "Comment=Home node for TV Torrent Player",
            "Exec=\"$exePath\"",
        )
        linuxIcon(exePath)?.let { lines.add("Icon=$it") }
        lines.add("Terminal=false")
        lines.add("X-GNOME-Autostart-enabled=true")
        return lines.joinToString("\n") + "\n"
    }

    private fun linuxIcon(exePath: String): String? {
        if (!safePath(exePath)) return null
        val exe = Path.of(exePath)
        val bin = exe.parent ?: return null
        if (bin.fileName?.toString() != "bin") return null
        val root = bin.parent ?: return null
        val name = exe.fileName?.toString() ?: return null
        return root.resolve("lib").resolve("$name.png").toString()
    }

    private fun mac(exePath: String): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
        <plist version="1.0">
        <dict>
          <key>Label</key>
          <string>org.tvtorrentplayer.node</string>
          <key>RunAtLoad</key>
          <true/>
          <key>ProgramArguments</key>
          <array>
            <string>$exePath</string>
          </array>
        </dict>
        </plist>
    """.trimIndent() + "\n"

    private fun windows(exePath: String): String = """
        @echo off
        start "" "$exePath"
    """.trimIndent() + "\n"
}

object AutostartWriter {
    fun apply(home: Path, spec: AutostartSpec) {
        val target = home.resolve(spec.relativePath)
        val content = spec.content
        if (content == null) {
            Files.deleteIfExists(target)
            return
        }
        Files.createDirectories(target.parent)
        Files.writeString(target, content)
    }
}
