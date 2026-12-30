package org.tvtorrentplayer.tv.vpn

enum class UpstreamType {
    SOCKS5,
    HTTP,
}

class UpstreamEndpoint(
    val type: UpstreamType = UpstreamType.SOCKS5,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
) {
    override fun toString(): String {
        return "UpstreamEndpoint(type=$type, host=$host, port=$port)"
    }
}
