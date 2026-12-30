package org.tvtorrentplayer.tv.poster

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.playback.topicIdFromReleaseUrl

internal class PosterResolver(private val topics: TopicPosterLoader, private val cache: PosterCache) {
    data class Image(
        val url: String,
        val hit: PosterCache.Hit,
        val lookupMs: Long,
        val fileMs: Long,
        val alternate: Boolean,
    )

    suspend fun resolve(
        release: String,
        direct: String?,
        editions: () -> List<String>,
        exclude: String? = null,
    ): Image? = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        val tried = mutableSetOf<String>()
        exclude?.let { tried.add(it) }
        var fileTime = 0L
        suspend fun attempt(url: String?, localOnly: Boolean = false, alternate: Boolean = false): Image? {
            if (url == null || url in tried || !PosterCache.webUrl(url)) return null
            val begin = System.nanoTime()
            val hit = if (localOnly) cache.local(url) else cache.load(url)
            fileTime += System.nanoTime() - begin
            if (!localOnly) tried.add(url)
            if (hit == null) return null
            if (alternate) topics.useCover(release, url)
            return Image(url, hit, (System.nanoTime() - started - fileTime) / 1_000_000, fileTime / 1_000_000, alternate)
        }

        suspend fun fromPage(page: TopicExcerpt?, sibling: Boolean = false): Image? {
            if (page == null) return null
            attempt(page.imageUrl, alternate = sibling)?.let { return it }
            for (candidate in page.alternatives) {
                attempt(candidate, alternate = true)?.let { return it }
            }
            return null
        }

        if (direct != null) {
            attempt(direct, localOnly = true)?.let { return@withContext it }
            val saved = topics.saved(release)?.imageUrl
            if (saved != direct) attempt(saved, localOnly = true)?.let { return@withContext it }
            attempt(direct)?.let { return@withContext it }
        }
        val excerpt = topics.excerptForRelease(release)
        val original = excerpt?.imageUrl
        fromPage(excerpt)?.let { return@withContext it }
        if (original != null) {
            val updated = topics.excerptForRelease(release, failedUrl = original)
            fromPage(updated)?.let { return@withContext it }
        }

        if (excerpt == null) return@withContext null
        val selected = topicIdFromReleaseUrl(release)
        val others = editions().mapNotNull { link ->
            topicIdFromReleaseUrl(link)?.takeUnless { it == selected }?.let { it to link }
        }.distinctBy { it.first }
        for ((_, other) in others.take(12)) {
            val saved = topics.saved(other)?.imageUrl
            attempt(saved, localOnly = true, alternate = true)?.let { return@withContext it }
        }

        val candidates = if (others.size <= 4) others else others.sortedByDescending { it.first.toLongOrNull() }
        for ((_, other) in candidates.take(4)) {
            fromPage(topics.excerptForRelease(other), sibling = true)?.let { return@withContext it }
        }
        null
    }
}
