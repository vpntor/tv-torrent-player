package org.tvtorrentplayer.tv.download

enum class SaveTarget {
    TV,
    USB,
    HOME_NODE,
}

object SaveTargetChoice {

    fun resolve(stored: String?, usbMounted: Boolean): SaveTarget = when (stored?.trim()) {
        "tv" -> SaveTarget.TV
        "usb" -> SaveTarget.USB
        "home_node" -> SaveTarget.HOME_NODE
        else -> if (usbMounted) SaveTarget.USB else SaveTarget.TV
    }

    fun playback(stored: String?, usbMounted: Boolean, tvWindowFits: Boolean = true): SaveTarget =
        when (val target = resolve(stored, usbMounted)) {
            SaveTarget.HOME_NODE -> if (usbMounted && !tvWindowFits) SaveTarget.USB else SaveTarget.TV
            else -> target
        }

    fun auto(stored: String?) = stored !in listOf("tv", "usb", "home_node")

    fun storedValue(target: SaveTarget): String = when (target) {
        SaveTarget.TV -> "tv"
        SaveTarget.USB -> "usb"
        SaveTarget.HOME_NODE -> "home_node"
    }
}
