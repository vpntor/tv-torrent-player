package org.tvtorrentplayer.tv.poster

import android.content.Context
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class PosterCache internal constructor(
    private val dir: File,
    httpClient: OkHttpClient? = null,
    private val maxBytes: Long = MAX_BYTES,
    private val decodable: (File) -> Boolean = { true },
) {
    constructor(context: Context, httpClient: OkHttpClient? = null) : this(
        File(context.cacheDir ?: context.filesDir, "posters"),
        httpClient,
        decodable = { file ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            PosterArtwork.plausible(bounds.outWidth, bounds.outHeight)
        },
    )

    internal data class Hit(val file: File, val downloaded: Boolean, val modified: Long)
    private val client by lazy { httpClient ?: defaultClient() }
    private val work = PosterWork<Hit>(parallelism = 4)
    private val disk = Any()
    private var total: Long? = null

    suspend fun maintain() = withContext(Dispatchers.IO) {
        synchronized(disk) {
            if (total == null) {
                measure()
                trim()
            }
        }
    }

    internal suspend fun load(url: String): Hit? = withContext(Dispatchers.IO) {
        if (!webUrl(url)) return@withContext null
        val target = File(dir, fileName(url))
        cached(target)?.let { return@withContext it }
        work.get(url) {
            cached(target) ?: download(url, target)
        }
    }

    internal suspend fun local(url: String): Hit? = withContext(Dispatchers.IO) {
        if (webUrl(url)) cached(File(dir, fileName(url))) else null
    }

    private fun cached(file: File): Hit? {
        if (!hasImageHeader(file)) return null
        val now = System.currentTimeMillis()
        val last = file.lastModified()

        if (now - last >= ONE_HOUR) file.setLastModified(now)
        return Hit(file, false, file.lastModified())
    }

    internal suspend fun invalidate(hit: Hit) = withContext(Dispatchers.IO) {
        synchronized(disk) {
            val file = hit.file
            if (file.lastModified() == hit.modified) {
                val size = file.length()
                if (file.delete()) total = total?.let { (it - size).coerceAtLeast(0L) }
            }
        }
    }

    private suspend fun download(url: String, target: File): Hit? {
        val request = Request.Builder().url(url).get()
        IMAGE_HEADERS.forEach { (key, value) -> request.header(key, value) }
        dir.mkdirs()
        val temp = File.createTempFile("poster-", ".tmp", dir)
        try {
            val ok = posterCall { onCall ->
                client.newCall(request.build()).also(onCall).execute().use { response ->
                    val body = response.body ?: return@use false
                    if (!response.isSuccessful || body.contentLength() > MAX_IMAGE_BYTES) return@use false
                    if (PosterArtwork.sitePreview(response.request.url)) return@use false
                    val input = body.byteStream()
                    val buffer = ByteArray(32 * 1024)
                    var size = 0L
                    temp.outputStream().use { output ->
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            size += count
                            if (size > MAX_IMAGE_BYTES || size > maxBytes) return@posterCall false
                            output.write(buffer, 0, count)
                        }
                    }
                    true
                }
            }
            if (!ok || !hasImageHeader(temp) || !decodable(temp)) return null
            currentCoroutineContext().ensureActive()
            return synchronized(disk) {
                if (total == null) measure()
                val replaced = target.length()
                if (!temp.renameTo(target)) return@synchronized null
                total = (checkNotNull(total) + target.length() - replaced).coerceAtLeast(0L)
                trim(protect = target)
                Hit(target, true, target.lastModified())
            }
        } finally {
            temp.delete()
        }
    }

    private fun measure() {
        var bytes = 0L
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".tmp")) {
                if (now - file.lastModified() > ONE_HOUR) file.delete()
            } else if (file.isFile) {
                val size = file.length()
                if (!PosterArtwork.placeholder(file, size) || !file.delete()) bytes += size
            }
        }
        total = bytes
    }

    private fun trim(protect: File? = null) {
        if ((total ?: 0L) <= maxBytes) return

        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        val entries = files.map { Triple(it, it.lastModified(), it.length()) }.sortedBy { it.second }
        var bytes = entries.sumOf { it.third }

        val limit = if (bytes > maxBytes && maxBytes >= 50L * 1024 * 1024) maxBytes - maxBytes / 50 else maxBytes
        for ((file, _, size) in entries) {
            if (bytes <= limit) break
            if (file != protect && file.delete()) bytes -= size
        }
        total = bytes
    }

    companion object {
        private const val MAX_BYTES = 500L * 1024 * 1024
        internal const val MAX_IMAGE_BYTES = 8L * 1024 * 1024
        private const val ONE_HOUR = 3_600_000L
        private val IMAGE_HEADERS = mapOf(
            "User-Agent" to "TVTorrentPlayer/0.4",
            "Accept" to "image/webp,image/jpeg,image/png,image/gif,image/*;q=0.8",
            "Referer" to "https://rutracker.org/",
        )
        private fun defaultClient() = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        internal fun webUrl(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

        internal fun fileName(url: String): String {
            val path = url.substringBefore('?').lowercase()
            val ext = when {
                path.endsWith(".png") -> ".png"
                path.endsWith(".webp") -> ".webp"
                path.endsWith(".gif") -> ".gif"
                else -> ".jpg"
            }
            return PosterArtwork.digest(url.toByteArray(Charsets.UTF_8)) + ext
        }

        private fun hasImageHeader(file: File): Boolean {
            val size = file.length()
            if (size !in 12L..MAX_IMAGE_BYTES || PosterArtwork.placeholder(file, size)) return false
            val b = ByteArray(12)
            try {
                DataInputStream(file.inputStream()).use { it.readFully(b) }
            } catch (_: IOException) {
                return false
            }
            if (b[0] == 0xff.toByte() && b[1] == 0xd8.toByte()) return true
            if (b[0] == 0x89.toByte() && b[1] == 0x50.toByte()) return true
            if (b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte()) return true
            return String(b, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(b, 8, 4, Charsets.US_ASCII) == "WEBP"
        }
    }
}
