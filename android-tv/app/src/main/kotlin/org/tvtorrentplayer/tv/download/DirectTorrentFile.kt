package org.tvtorrentplayer.tv.download

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal object DirectTorrentFile {
    private const val LIMIT = 8L * 1024 * 1024
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                Dns.SYSTEM.lookup(hostname).filter(::isPublic).ifEmpty { throw UnknownHostException() }
        })
        .build()

    internal fun isPublic(ip: InetAddress): Boolean {
        if (ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress ||
            ip.isSiteLocalAddress || ip.isMulticastAddress) return false
        val bytes = ip.address
        val first = bytes[0].toInt() and 255
        val second = bytes[1].toInt() and 255
        if (bytes.size == 16) return first in 0x20..0x3f
        return first in 1..223 && !(first == 100 && second in 64..127) &&
            !(first == 198 && second in 18..19)
    }

    fun fetch(url: HttpUrl): ByteArray? {
        if (url.port != HttpUrl.defaultPort(url.scheme)) return null

        if (':' in url.host || url.host.all { it.isDigit() || it == '.' }) {
            if (!isPublic(InetAddress.getByName(url.host))) return null
        }
        val request = Request.Builder().url(url).header("Accept", "application/x-bittorrent, */*").build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body ?: return null
                if (response.code != 200 || body.contentLength() > LIMIT) return null
                val source = body.source()
                if (!source.request(1) || source.buffer[0] != 'd'.code.toByte()) return null
                if (source.request(LIMIT + 1)) return null
                source.readByteArray()
            }
        } catch (_: IOException) {
            null
        }
    }
}
