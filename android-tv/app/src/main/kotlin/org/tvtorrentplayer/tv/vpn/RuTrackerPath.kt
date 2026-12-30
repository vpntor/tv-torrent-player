package org.tvtorrentplayer.tv.vpn

enum class RuTrackerPath {
    HOME_NODE,
    TUN2SOCKS,
    PROXY,
    ;

    companion object {

        fun fromStored(raw: String?): RuTrackerPath {
            val key = raw?.trim()?.uppercase().orEmpty()
            return when (key) {
                "", "HOME_NODE" -> HOME_NODE
                "TUN2SOCKS" -> TUN2SOCKS
                "PROXY" -> PROXY
                else -> runCatching { valueOf(key) }.getOrDefault(HOME_NODE)
            }
        }
    }
}
