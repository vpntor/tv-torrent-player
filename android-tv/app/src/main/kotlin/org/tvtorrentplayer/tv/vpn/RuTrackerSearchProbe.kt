package org.tvtorrentplayer.tv.vpn

import org.tvtorrentplayer.tv.diagnostic
import android.os.SystemClock
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder

class ProbeResult(
    val statusCode: Int,
    val bytes: Long,
    val latencyMs: Long,
)

class TopicProbeResult(
    val arm: String,
    val httpStatus: Int,
    val bytes: Long,
    val latencyMs: Long,
    val cfChallenge: Boolean,
    val cookieSent: Boolean,
    val uaSent: Boolean,
)

fun topicUrl(): String {
    return "https://rutracker.org/forum/viewtopic.php?t=6489937"
}

fun looksLikeChallenge(statusCode: Int, bodySample: String): Boolean {
    val sample = bodySample.take(20000).lowercase()
    if (
        sample.contains("<title>just a moment") ||
        sample.contains("cf-chl") ||
        sample.contains("challenge-platform")
    ) {
        return true
    }
    if (statusCode == 403 && (sample.trim().isEmpty() || sample.length < 500)) {
        return true
    }
    return false
}

object RuTrackerSearchProbe {
    private const val TAG = "RuTrackerSearchProbe"

    private val forumIds = intArrayOf(
        22, 7, 124, 93, 2198, 718, 352, 4, 921, 33, 9, 189, 2366, 119, 911, 2100, 46,
    )

    fun searchUrl(query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val forums = forumIds.sorted().joinToString(",")
        return "https://rutracker.org/forum/tracker.php?nm=$encoded&f=$forums"
    }

    fun probe(
        query: String,
        proxy: Proxy? = null,
        upstreamType: UpstreamType = UpstreamType.SOCKS5,
        username: String = "",
        password: String = "",
    ): ProbeResult {
        if (query.isBlank()) {
            return ProbeResult(0, 0, 0)
        }
        val started = SystemClock.elapsedRealtime()
        var connection: HttpURLConnection? = null
        try {
            val url = URL(searchUrl(query))
            connection = if (proxy == null || proxy.type() == Proxy.Type.DIRECT) {
                url.openConnection() as HttpURLConnection
            } else {
                url.openConnection(proxy) as HttpURLConnection
            }
            connection.requestMethod = "GET"
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            if (proxy != null && proxy.type() == Proxy.Type.HTTP) {
                val authorization = httpProxyAuthorizationValue(upstreamType, username, password)
                if (authorization != null) {
                    connection.setRequestProperty("Proxy-Authorization", authorization)
                }
            }
            val statusCode = connection.responseCode
            val stream = try {
                connection.inputStream
            } catch (_: IOException) {
                connection.errorStream
            }
            var bytes = 0L
            if (stream != null) {
                val buffer = ByteArray(8192)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    bytes += read
                }
                stream.close()
            }
            val latencyMs = SystemClock.elapsedRealtime() - started
            diagnostic { Log.i(TAG, "status=$statusCode bytes=$bytes latencyMs=$latencyMs") }
            return ProbeResult(statusCode, bytes, latencyMs)
        } catch (_: IOException) {
            val latencyMs = SystemClock.elapsedRealtime() - started
            diagnostic { Log.i(TAG, "status=0 bytes=0 latencyMs=$latencyMs") }
            return ProbeResult(0, 0, latencyMs)
        } finally {
            connection?.disconnect()
        }
    }
}

fun probeTopic(
    arm: String,
    proxy: Proxy?,
    upstreamType: UpstreamType,
    username: String,
    password: String,
    cookie: String,
    userAgent: String,
): TopicProbeResult {
    val started = SystemClock.elapsedRealtime()
    var connection: HttpURLConnection? = null
    var cookieSent = false
    var uaSent = false
    try {
        val url = URL(topicUrl())
        connection = if (proxy == null || proxy.type() == Proxy.Type.DIRECT) {
            url.openConnection() as HttpURLConnection
        } else {
            url.openConnection(proxy) as HttpURLConnection
        }
        connection.requestMethod = "GET"
        connection.connectTimeout = 20_000
        connection.readTimeout = 20_000
        if (proxy != null && proxy.type() == Proxy.Type.HTTP) {
            val authorization = httpProxyAuthorizationValue(upstreamType, username, password)
            if (authorization != null) {
                connection.setRequestProperty("Proxy-Authorization", authorization)
            }
        }
        if (cookie.isNotEmpty()) {
            connection.setRequestProperty("Cookie", cookie)
            cookieSent = true
        }
        if (userAgent.isNotEmpty()) {
            connection.setRequestProperty("User-Agent", userAgent)
            uaSent = true
        }
        val statusCode = connection.responseCode
        val stream = try {
            connection.inputStream
        } catch (_: IOException) {
            connection.errorStream
        }
        var bytes = 0L
        val prefix = ByteArrayOutputStream()
        if (stream != null) {
            val buffer = ByteArray(8192)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                bytes += read
                if (prefix.size() < 80_000) {
                    val room = 80_000 - prefix.size()
                    prefix.write(buffer, 0, minOf(read, room))
                }
            }
            stream.close()
        }
        val sample = prefix.toByteArray().toString(Charsets.UTF_8).take(20000)
        val latencyMs = SystemClock.elapsedRealtime() - started
        return TopicProbeResult(
            arm = arm,
            httpStatus = statusCode,
            bytes = bytes,
            latencyMs = latencyMs,
            cfChallenge = looksLikeChallenge(statusCode, sample),
            cookieSent = cookieSent,
            uaSent = uaSent,
        )
    } catch (_: IOException) {
        val latencyMs = SystemClock.elapsedRealtime() - started
        return TopicProbeResult(
            arm = arm,
            httpStatus = 0,
            bytes = 0,
            latencyMs = latencyMs,
            cfChallenge = false,
            cookieSent = cookieSent,
            uaSent = uaSent,
        )
    } finally {
        connection?.disconnect()
    }
}
