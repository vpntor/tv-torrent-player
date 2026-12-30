package org.tvtorrentplayer.tv.rutracker

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.IOException
import java.net.Proxy
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

data class RuTrackerRequestHeaders(
    val cookie: String = "",
    val userAgent: String = "",
)

fun interface RuTrackerHeadersProvider {
    fun headers(): RuTrackerRequestHeaders
}

fun interface RuTrackerProxyProvider {
    fun proxy(): Proxy?
}

fun interface RuTrackerOkHttpClientProvider {
    fun client(base: OkHttpClient): OkHttpClient
}

class RuTrackerHttpException(
    val httpStatus: Int,
    val body: String,
    message: String = "HTTP $httpStatus",
) : IOException(message)

data class RuTrackerHttpFetch(
    val statusCode: Int,
    val body: String,
    val setCookieHeaders: List<String> = emptyList(),
) {
    val isSuccessful: Boolean get() = statusCode in 200..299
}

class RuTrackerHttpClient(
    private val baseUrl: String = DEFAULT_FORUM_BASE,
    private val headersProvider: RuTrackerHeadersProvider = RuTrackerHeadersProvider {
        RuTrackerRequestHeaders()
    },
    private val proxyProvider: RuTrackerProxyProvider = RuTrackerProxyProvider { null },
    private val okHttpClientProvider: RuTrackerOkHttpClientProvider? = null,
    client: OkHttpClient? = null,
) {
    private val baseHttpClient: OkHttpClient =
        client
            ?: OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()

    private val httpClient: OkHttpClient =
        okHttpClientProvider?.client(baseHttpClient) ?: baseHttpClient

    fun fetchSearchHtml(query: String): String {
        val path = VideoForumWhitelist.buildSearchPath(query)
        return get(path)
    }

    fun fetch(relativePath: String, onCall: (Call) -> Unit = {}): RuTrackerHttpFetch {
        val url = baseUrl.trimEnd('/') + "/" + relativePath.trimStart('/')
        val headers = headersProvider.headers()
        val builder =
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", "text/html,*/*")
        if (headers.userAgent.isNotBlank()) {
            builder.header("User-Agent", headers.userAgent)
        }
        if (headers.cookie.isNotBlank()) {
            builder.header("Cookie", headers.cookie)
        }
        val callClient = clientForProxy(proxyProvider.proxy())
        callClient.newCall(builder.build()).also(onCall).execute().use { response ->
            val body = decodeHtmlBody(response.body)
            return RuTrackerHttpFetch(response.code, body, response.headers("Set-Cookie"))
        }
    }

    fun fetchTopicHtml(topicId: String): String {
        require(topicId.all { it.isDigit() }) { "topic id must be numeric" }
        return get("viewtopic.php?t=$topicId")
    }

    fun fetchMagnet(topicId: String): RuTrackerMagnet? {
        val html = fetchTopicHtml(topicId)
        return RuTrackerHtmlParser.extractMagnet(html)
    }

    private fun get(relativePath: String): String {
        val url = baseUrl.trimEnd('/') + "/" + relativePath.trimStart('/')
        val headers = headersProvider.headers()
        val builder =
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", "text/html,*/*")
        if (headers.userAgent.isNotBlank()) {
            builder.header("User-Agent", headers.userAgent)
        }
        if (headers.cookie.isNotBlank()) {
            builder.header("Cookie", headers.cookie)
        }
        val callClient = clientForProxy(proxyProvider.proxy())
        callClient.newCall(builder.build()).execute().use { response ->
            val body = decodeHtmlBody(response.body)
            if (!response.isSuccessful) {
                throw RuTrackerHttpException(response.code, body)
            }
            return body
        }
    }

    internal fun decodeHtmlBody(body: ResponseBody?): String {
        if (body == null) return ""
        val bytes = body.bytes()
        if (bytes.isEmpty()) return ""
        val declared = body.contentType()?.charset()
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val meta =
            Regex("""charset\s*=\s*["']?([\w-]+)""", RegexOption.IGNORE_CASE)
                .find(head)
                ?.groupValues
                ?.getOrNull(1)
        val name = meta ?: declared?.name() ?: "windows-1251"
        val charset =
            runCatching { Charset.forName(name) }.getOrElse {
                Charset.forName("windows-1251")
            }
        return String(bytes, charset)
    }

    private fun clientForProxy(proxy: Proxy?): OkHttpClient {
        if (proxy == null) {
            return httpClient
        }
        return httpClient.newBuilder().proxy(proxy).build()
    }

    companion object {
        const val DEFAULT_FORUM_BASE = "https://rutracker.org/forum/"
    }
}
