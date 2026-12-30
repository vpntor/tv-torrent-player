package org.tvtorrentplayer.tv.poster

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetch
import org.tvtorrentplayer.tv.cloudflare.RuTrackerDirectFetchResult
import org.tvtorrentplayer.tv.data.SettingsRepository
import org.tvtorrentplayer.tv.playback.topicIdFromReleaseUrl
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import org.tvtorrentplayer.tv.rutracker.RuTrackerHeadersProvider
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class TopicExcerpt(
    val imageUrl: String?,
    val description: String?,
    val runtime: String? = null,
    val alternatives: List<String> = emptyList(),
)

class TopicPosterLoader internal constructor(
    private val directory: File,
    private val fetchHtml: suspend (topicId: String) -> String?,
) {
    constructor(context: Context, headers: RuTrackerHeadersProvider, settings: SettingsRepository) :
        this(File(context.filesDir, "poster-links"), TopicPages(context, headers, settings)::fetch)

    private val json = Json { ignoreUnknownKeys = true }
    private data class Recent(val excerpt: TopicExcerpt, val fetchedAt: Long?)
    private val memory = LinkedHashMap<String, Recent>(64, 0.75f, true)
    private val requests = PosterWork<TopicExcerpt>(parallelism = 3)

    suspend fun excerptForRelease(releaseUrl: String, failedUrl: String? = null): TopicExcerpt? {
        val id = topicIdFromReleaseUrl(releaseUrl)?.takeIf { it.length <= 20 } ?: return null
        val cached = recent(id)
        if (cached != null && cached.usable(failedUrl)) return cached.excerpt
        return withContext(Dispatchers.IO) {
            val file = File(directory, "$id.json")
            val saved = cached ?: fromDisk(id)
            if (saved != null && saved.usable(failedUrl)) return@withContext saved.excerpt
            requests.get(id) {
                val latest = recent(id)
                if (latest != null && latest.usable(failedUrl)) return@get latest.excerpt
                val html = fetchHtml(id) ?: return@get null
                currentCoroutineContext().ensureActive()
                val post = TopicPoster.firstPost(html) ?: return@get null
                val candidates = TopicPoster.candidates(post)
                val excerpt = TopicExcerpt(
                    candidates.firstOrNull(),
                    TopicBlurb.description(post),
                    TopicBlurb.runtime(post),
                    candidates.drop(1),
                )
                currentCoroutineContext().ensureActive()

                val result = if (excerpt.imageUrl == null) saved?.excerpt ?: excerpt else excerpt
                if (excerpt.imageUrl != null && excerpt != saved?.excerpt) write(file, excerpt)
                remember(id, result)
                result
            } ?: saved?.excerpt
        }
    }

    internal suspend fun saved(releaseUrl: String): TopicExcerpt? {
        val id = topicIdFromReleaseUrl(releaseUrl)?.takeIf { it.length <= 20 } ?: return null
        return recent(id)?.excerpt ?: withContext(Dispatchers.IO) { fromDisk(id)?.excerpt }
    }

    internal suspend fun useCover(releaseUrl: String, url: String) {
        val id = topicIdFromReleaseUrl(releaseUrl)?.takeIf { it.length <= 20 } ?: return
        val original = saved(releaseUrl) ?: return
        if (original.imageUrl == url || !PosterCache.webUrl(url)) return
        withContext(Dispatchers.IO) {
            val replacement = original.copy(imageUrl = url, alternatives = original.alternatives - url)
            write(File(directory, "$id.json"), replacement)
            remember(id, replacement)
        }
    }

    private fun Recent.usable(failedUrl: String?): Boolean =
        failedUrl == null || failedUrl != excerpt.imageUrl ||
            (fetchedAt != null && System.nanoTime() - fetchedAt in 0L until PAGE_RETRY_NS)

    private fun recent(id: String): Recent? = synchronized(memory) {
        val cached = memory[id] ?: return null
        if (cached.excerpt.imageUrl == null && cached.fetchedAt != null &&
            System.nanoTime() - cached.fetchedAt >= PAGE_RETRY_NS
        ) {
            memory.remove(id)
            return null
        }
        cached
    }

    private fun fromDisk(id: String): Recent? {
        val value = read(File(directory, "$id.json")) ?: return null
        return synchronized(memory) { memory[id] ?: remember(id, value, null) }
    }

    private fun remember(id: String, value: TopicExcerpt, fetchedAt: Long? = System.nanoTime()): Recent = synchronized(memory) {
        val record = Recent(value, fetchedAt)
        memory[id] = record
        if (memory.size > 512) memory.remove(memory.keys.first())
        record
    }

    internal suspend fun maintain() = withContext(Dispatchers.IO) {
        val files = directory.listFiles() ?: return@withContext
        val now = System.currentTimeMillis()
        files.filter { it.name.endsWith(".tmp") && now - it.lastModified() > 3_600_000L }.forEach { it.delete() }
        if (files.size > MAX_LINKS) {
            val links = files.filter { it.name.endsWith(".json") }.map { it to it.lastModified() }
            links.sortedBy { it.second }.take((links.size - MAX_LINKS).coerceAtLeast(0)).forEach { it.first.delete() }
        }
    }

    private fun read(file: File): TopicExcerpt? = try {
        if (file.length() !in 1..MAX_RECORD_BYTES) null
        else json.decodeFromString(TopicExcerpt.serializer(), file.readText())
            .takeIf { it.imageUrl?.let(PosterCache::webUrl) == true }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun write(file: File, excerpt: TopicExcerpt) {
        val bytes = json.encodeToString(TopicExcerpt.serializer(), excerpt).toByteArray()
        if (bytes.size > MAX_RECORD_BYTES) return
        try {
            directory.mkdirs()
            val temp = File.createTempFile("topic-", ".tmp", directory)
            try {
                temp.writeBytes(bytes)
                temp.renameTo(file)
            } finally {
                temp.delete()
            }
        } catch (_: IOException) {

        }
    }

    private companion object {
        const val MAX_RECORD_BYTES = 16_384L
        const val MAX_LINKS = 8192
        const val PAGE_RETRY_NS = 60_000_000_000L
    }
}

private class TopicPages(
    private val context: Context,
    private val headers: RuTrackerHeadersProvider,
    private val settings: SettingsRepository,
) {
    private val base by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS).callTimeout(35, TimeUnit.SECONDS).build()
    }
    private val direct by lazy { RuTrackerHttpClient(headersProvider = headers, client = base) }
    private val proxy by lazy {
        val http = OfficialRuTrackerProxy.maybeWrapClient(
            base, officialProxyEnabled = true, systemVpnActive = false, appContext = context,
        )
        RuTrackerHttpClient(headersProvider = headers, client = http)
    }

    suspend fun fetch(id: String): String? {
        val enabled = settings.settings.first().officialProxyEnabled
        val client = if (enabled && !OfficialRuTrackerProxy.systemVpnActive(context)) proxy else direct
        val response = posterCall { onCall -> client.fetch("viewtopic.php?t=$id", onCall) }
        val result = RuTrackerDirectFetch(client).classify(response, clearedOnce = false)
        return (result as? RuTrackerDirectFetchResult.Ok)?.html
    }
}
