package org.tvtorrentplayer.desktop

enum class DesktopOs {
    Linux,
    Windows,
    Mac,
    ;

    companion object {
        fun fromOsName(name: String): DesktopOs {
            val n = name.lowercase()
            return when {
                n.contains("win") -> Windows
                n.contains("mac") -> Mac
                else -> Linux
            }
        }

        fun current(): DesktopOs = fromOsName(System.getProperty("os.name").orEmpty())
    }
}
