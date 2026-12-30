package tvtp.node.download

import kotlinx.serialization.Serializable
import tvtp.node.util.ApiException
import tvtp.node.util.infoHashFromMagnet

@Serializable
data class DownloadRequestBody(
    val magnet: String? = null,
    val info_hash: String? = null,
    val infoHash: String? = null,
    val title: String? = null,
    val scope: String? = null,
    val season: Int? = null,
    val file_indexes: List<Int>? = null,
    val fileIndexes: List<Int>? = null,
)

fun parseDownloadCommand(body: DownloadRequestBody): DownloadCommand {
    val magnet = body.magnet?.trim().orEmpty()
    if (magnet.isEmpty()) throw ApiException(400, "BAD_REQUEST", "magnet is required", false)
    if (magnet.length > 8_000) throw ApiException(400, "BAD_REQUEST", "magnet is too long", false)

    val snake = body.info_hash?.trim().orEmpty()
    val camel = body.infoHash?.trim().orEmpty()
    if (snake.isNotEmpty() && camel.isNotEmpty() && !snake.equals(camel, ignoreCase = true)) {
        throw ApiException(400, "BAD_REQUEST", "info_hash does not match infoHash", false)
    }
    val hashField = snake.ifEmpty { camel }
    val fromMagnet = infoHashFromMagnet(magnet)
    val hash = when {
        hashField.isNotEmpty() -> checkedInfoHash(hashField)
        fromMagnet != null -> checkedInfoHash(fromMagnet)
        else -> throw ApiException(400, "BAD_REQUEST", "info_hash is required", false)
    }
    if (fromMagnet != null && !fromMagnet.equals(hash, ignoreCase = true)) {
        throw ApiException(400, "BAD_REQUEST", "info_hash does not match magnet", false)
    }

    val title = body.title?.trim().orEmpty()
    if (title.isEmpty()) throw ApiException(400, "BAD_REQUEST", "title is required", false)
    if (title.length > 500) throw ApiException(400, "BAD_REQUEST", "title is too long", false)

    val scope = when (body.scope?.trim()?.lowercase()) {
        "all" -> DownloadScope.ALL
        "season" -> DownloadScope.SEASON
        "episode" -> DownloadScope.EPISODE
        null, "" -> throw ApiException(400, "BAD_REQUEST", "scope is required", false)
        else -> throw ApiException(400, "BAD_REQUEST", "scope must be all, season, or episode", false)
    }
    val season = body.season
    if (season != null && season < 0) {
        throw ApiException(400, "BAD_REQUEST", "season must be >= 0", false)
    }
    if (scope == DownloadScope.SEASON && season == null) {
        throw ApiException(400, "BAD_REQUEST", "season is required when scope is season", false)
    }

    val snakeIndexes = body.file_indexes
    val camelIndexes = body.fileIndexes
    if (snakeIndexes != null && camelIndexes != null && snakeIndexes != camelIndexes) {
        throw ApiException(400, "BAD_REQUEST", "file_indexes does not match fileIndexes", false)
    }
    val rawIndexes = snakeIndexes ?: camelIndexes
    if (rawIndexes != null && rawIndexes.size > 10_000) {
        throw ApiException(400, "BAD_REQUEST", "fileIndexes is too long", false)
    }
    if (rawIndexes != null && rawIndexes.any { it < 0 }) {
        throw ApiException(400, "BAD_REQUEST", "fileIndexes must be >= 0", false)
    }
    val indexes = rawIndexes?.toSet() ?: emptySet()
    if (scope != DownloadScope.ALL && indexes.isEmpty()) {
        throw ApiException(400, "BAD_REQUEST", "fileIndexes is required when scope is season or episode", false)
    }
    return DownloadCommand(
        magnet = magnet,
        infoHash = hash,
        title = title,
        scope = scope,
        season = season,
        fileIndexes = indexes,
    )
}

fun parseRemoveIndexes(raw: String?): Set<Int>? {
    if (raw.isNullOrBlank()) return null
    val parts = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    if (parts.size > 10_000) throw ApiException(400, "BAD_REQUEST", "fileIndexes is too long", false)
    return parts.map { token ->
        val value = token.toIntOrNull()
        if (value == null || value < 0) {
            throw ApiException(400, "BAD_REQUEST", "fileIndexes must be non-negative integers", false)
        }
        value
    }.toSet()
}
