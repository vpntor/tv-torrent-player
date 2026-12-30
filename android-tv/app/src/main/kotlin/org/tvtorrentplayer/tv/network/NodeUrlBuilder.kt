package org.tvtorrentplayer.tv.network

import java.net.URI

data class ParsedNodeAddress(
    val host: String,
    val port: Int,
    val scheme: String = "http",
) {
    fun baseUrl(): String = "$scheme://$host:$port"

    fun stored(): String {
        val prefix = if (scheme == "http") "" else "$scheme://"
        return if (port == NodeUrlBuilder.DEFAULT_PORT) "$prefix$host" else "$prefix$host:$port"
    }
}

object NodeUrlBuilder {
    internal const val DEFAULT_PORT = 8765

    fun parse(raw: String?): ParsedNodeAddress? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(if ("://" in value) value else "http://$value") }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host ?: return null
        if (uri.userInfo != null || uri.query != null || uri.fragment != null || uri.rawAuthority.endsWith(':')) return null
        val port = if (uri.port == -1) DEFAULT_PORT else uri.port
        if (port !in 1..65535) return null
        return ParsedNodeAddress(host, port, scheme)
    }

    fun buildBaseUrl(raw: String?): String? = parse(raw)?.baseUrl()
}
