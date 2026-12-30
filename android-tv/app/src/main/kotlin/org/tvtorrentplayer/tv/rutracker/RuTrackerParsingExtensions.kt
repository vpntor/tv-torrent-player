package org.tvtorrentplayer.tv.rutracker

import org.jsoup.nodes.Element
import org.jsoup.select.Elements
import java.net.URI
import java.util.regex.Pattern
import kotlin.math.ln
import kotlin.math.pow

internal fun Element?.textInt(default: Int = 0): Int {
    return this?.text()?.toIntOrNull() ?: default
}

internal fun Element?.linkHref(): String? {
    return this?.attr("href").takeUnless { it.isNullOrBlank() }
}

internal fun Element?.requireLinkHref(): String {
    return requireNotNull(linkHref()) { "href not found" }
}

internal fun Element?.queryParamOrNull(key: String): String? {
    return linkHref()?.let { parseQueryParams(it)[key]?.firstOrNull() }
}

internal fun Element?.queryParam(key: String): String {
    return requireNotNull(queryParamOrNull(key)) { "query param $key not found" }
}

internal fun Elements?.textIntOrNull(): Int? {
    return this?.text()?.toIntOrNull()
}

internal fun Elements?.textInt(default: Int = 0): Int {
    return this?.first()?.textInt(default) ?: default
}

internal fun Elements?.queryParamOrNull(key: String): String? {
    return this?.first()?.queryParamOrNull(key)
}

internal fun Elements?.queryParam(key: String): String {
    return requireNotNull(this?.first()?.queryParamOrNull(key)) { "query param $key not found" }
}

internal fun stripTitleTags(titleWithTags: String): String {
    return titleWithTags
        .replace("\\[[^]]*]".toRegex(), "")
        .replace("  ", " ")
        .replace("[", "")
        .replace("]", "")
        .trim()
}

internal fun extractTags(titleWithTags: String): String {
    val builder = StringBuilder()
    val matcher = Pattern.compile("(\\[[^]]*])").matcher(titleWithTags)
    while (matcher.find()) {
        builder.append(matcher.group(1)).append(' ')
    }
    return builder.toString().trim()
}

internal fun formatTorrentSize(sizeBytes: Long): String {
    if (sizeBytes < 1024) {
        return "$sizeBytes B"
    }
    val exp = (ln(sizeBytes.toDouble()) / ln(1024.0)).toInt()
    val prefix = "KMGTPE"[exp - 1].toString()
    return String.format("%.1f %sB", sizeBytes / 1024.0.pow(exp.toDouble()), prefix)
}

private fun parseQueryParams(url: String): Map<String, List<String>> =
    runCatching {
            URI.create(url).query?.split("&").orEmpty().associate { part ->
                val split = part.split("=", limit = 2)
                val key = split[0]
                val value = if (split.size > 1) split[1] else ""
                key to listOf(value)
            }
        }
        .getOrDefault(emptyMap())
