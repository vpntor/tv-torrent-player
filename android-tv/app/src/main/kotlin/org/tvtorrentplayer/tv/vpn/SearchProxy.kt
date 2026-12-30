package org.tvtorrentplayer.tv.vpn

import java.net.InetSocketAddress
import java.net.Proxy

fun searchProxy(
    path: RuTrackerPath,
    type: UpstreamType,
    host: String,
    port: Int,
): Proxy? {
    if (path != RuTrackerPath.PROXY) {
        return Proxy.NO_PROXY
    }
    val trimmedHost = host.trim()
    if (trimmedHost.isEmpty() || port !in 1..65535) {
        return null
    }
    val proxyType = when (type) {
        UpstreamType.SOCKS5 -> Proxy.Type.SOCKS
        UpstreamType.HTTP -> Proxy.Type.HTTP
    }
    return Proxy(proxyType, InetSocketAddress.createUnresolved(trimmedHost, port))
}

fun httpProxyAuthorizationValue(
    type: UpstreamType,
    username: String,
    password: String,
): String? {
    if (type != UpstreamType.HTTP) {
        return null
    }
    val trimmedUser = username.trim()
    val trimmedPass = password.trim()
    if (trimmedUser.isEmpty() || trimmedPass.isEmpty()) {
        return null
    }
    val token = java.util.Base64.getEncoder().encodeToString(
        "$trimmedUser:$trimmedPass".toByteArray(Charsets.UTF_8),
    )
    return "Basic $token"
}
