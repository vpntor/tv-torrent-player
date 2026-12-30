package org.tvtorrentplayer.tv.update

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class ReleaseUrls(private val repository: String) {
    init {
        require(repository.matches(Regex("""[a-zA-Z0-9][a-zA-Z0-9-]{0,38}/[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}""")))
    }

    private val base = "https://github.com/$repository/releases"
    val metadata = "$base/latest/download/update.json".toHttpUrl()

    fun apk(release: ReleaseInfo): HttpUrl {
        verifyUpdate(release.tag == "v${release.versionCode}" && release.versionCode > 0)
        return "$base/download/${release.tag}/tv-torrent-player.apk".toHttpUrl()
    }

    fun redirect(from: HttpUrl, location: String?, initial: HttpUrl): HttpUrl {
        val next = location?.let(from::resolve) ?: throw UpdateException(UpdateError.INVALID)
        verifyUpdate(next.isHttps && next.port == 443 && next.username.isEmpty() && next.password.isEmpty())
        verifyUpdate(next.fragment == null)
        when (next.host) {
            "github.com" -> {
                val path = next.encodedPath.removePrefix("/$repository/releases/download/")
                verifyUpdate(initial == metadata && next.query == null && path.matches(Regex("""v[1-9][0-9]*/update\.json""")))
            }
            "release-assets.githubusercontent.com", "objects.githubusercontent.com",
            "github-releases.githubusercontent.com" -> Unit
            else -> throw UpdateException(UpdateError.INVALID)
        }
        return next
    }
}

internal class ReleaseClient(repository: String, builder: OkHttpClient.Builder = updateHttpBuilder()) {
    private val urls = ReleaseUrls(repository)
    private val client = builder.followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun cancel() = client.dispatcher.cancelAll()

    private fun <T> get(initial: HttpUrl, read: (ResponseBody, String?) -> T): T {
        var url = initial
        var tag: String? = null
        repeat(6) {
            val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
                .header("Cache-Control", "no-cache").build()
            val call = client.newCall(request)
            call.timeout().timeout(if (initial == urls.metadata) 20L else 600L, TimeUnit.SECONDS)
            call.execute().use { response ->
                if (response.isRedirect) {
                    url = urls.redirect(url, response.header("Location"), initial)
                    if (url.host == "github.com") {
                        val version = url.pathSegments.dropLast(1).last()
                        verifyUpdate(tag == null || tag == version)
                        tag = version
                    }
                } else {
                    if (response.code in 500..599 || response.code == 429) throw IOException("Release unavailable")
                    if (response.code != 200) throw UpdateException(UpdateError.UNAVAILABLE)
                    return read(response.body ?: throw UpdateException(UpdateError.INVALID), tag)
                }
            }
        }
        throw UpdateException(UpdateError.INVALID)
    }

    fun latest(appId: String, installed: Long, sdk: Int): ReleaseInfo? = get(urls.metadata) { body, tag ->
        verifyUpdate(body.contentLength() <= MAX_METADATA_BYTES)
        val bytes = body.source().apply { request(MAX_METADATA_BYTES + 1L) }
        verifyUpdate(bytes.buffer.size <= MAX_METADATA_BYTES)
        ReleaseInfo.parse(bytes.readUtf8(), appId, installed, sdk)?.also {
            verifyUpdate(tag == null || it.tag == tag)
        }
    }

    fun download(
        release: ReleaseInfo,
        directory: File,
        space: () -> Long,
        inspect: (File) -> Unit,
        progress: (Int) -> Unit,
    ): File {
        val temporary = File(directory, "download.part.apk")
        val verified = File(directory, "verified.apk")
        directory.mkdirs()
        try {
            UpdatePolicy.checkSpace(space(), release.sizeBytes, downloading = true)
            get(urls.apk(release)) { body, _ ->
                verifyUpdate(body.contentLength() == -1L || body.contentLength() == release.sizeBytes)
                temporary.outputStream().use { output ->
                    copyVerified(body.byteStream(), output, release, progress)
                    output.fd.sync()
                }
            }
            inspect(temporary)
            if (!temporary.renameTo(verified)) throw IOException("Cannot retain verified update")
            return verified
        } finally {
            temporary.delete()
        }
    }
}

internal fun copyVerified(input: InputStream, output: OutputStream, release: ReleaseInfo, progress: (Int) -> Unit) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = -1
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        total += count
        verifyUpdate(total <= release.sizeBytes)
        val percent = (total * 100 / release.sizeBytes).toInt()
        if (percent != last) {
            progress(percent)
            last = percent
        }
        digest.update(buffer, 0, count)
        output.write(buffer, 0, count)
    }
    verifyUpdate(total == release.sizeBytes && digest.digest().toByteString().hex() == release.sha256)
}
