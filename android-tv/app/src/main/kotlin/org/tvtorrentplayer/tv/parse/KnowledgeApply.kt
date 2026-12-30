package org.tvtorrentplayer.tv.parse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.tvtorrentplayer.tv.search.SearchFilterPipeline

object KnowledgeApply {
    internal fun apply(
        releases: List<SearchFilterPipeline.MutableRelease>,
        submissions: List<KnowledgeSubmission>,
    ): Int {
        val byUrl = releases.associateBy { it.item.url }
        var changed = 0
        for (trusted in KnowledgeExchange.accepted(submissions)) {
            val filmKey = filmKeyOf(trusted.canonicalJson) ?: continue
            if (!ParseRefinement.acceptKey(filmKey)) continue
            val release = byUrl[trusted.url] ?: continue
            if (release.filmKey == filmKey) continue
            release.filmKey = filmKey
            changed++
        }
        return changed
    }

    private fun filmKeyOf(canonicalJson: String): String? {
        val obj = runCatching { Json.parseToJsonElement(canonicalJson) }.getOrNull() as? JsonObject
            ?: return null
        val primitive = obj["film_key"] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content.takeIf { it.isNotBlank() }
    }
}
