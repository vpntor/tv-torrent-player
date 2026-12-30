package tvtp.node.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import tvtp.node.NodeServices
import tvtp.node.download.DownloadRequestBody
import tvtp.node.download.FileView
import tvtp.node.download.RemoveResult
import tvtp.node.download.TorrentView
import tvtp.node.download.checkedInfoHash
import tvtp.node.download.parseDownloadCommand
import tvtp.node.download.parseRemoveIndexes
import tvtp.node.download.wireName
import tvtp.node.http.respondApiVersion

fun Route.registerDownloadRoutes(services: NodeServices) {
    post("/download") {
        withTimeout(15_000) {
            val body = call.receive<DownloadRequestBody>()
            val view = services.downloads.startOrResume(parseDownloadCommand(body))
            call.respondApiVersion(HttpStatusCode.OK, view.toResponse())
        }
    }
    get("/downloads") {
        withTimeout(5_000) {
            val items = services.downloads.list().map { it.toResponse() }
            call.respondApiVersion(HttpStatusCode.OK, DownloadsResponse(items))
        }
    }
    delete("/downloads/{infoHash}") {
        withTimeout(10_000) {
            val hash = checkedInfoHash(call.parameters["infoHash"].orEmpty())
            val query = call.request.queryParameters["fileIndexes"]
                ?: call.request.queryParameters["file_indexes"]
            val result = services.downloads.remove(hash, parseRemoveIndexes(query))
            call.respondApiVersion(HttpStatusCode.OK, result.toResponse())
        }
    }
    get("/storage") {
        withTimeout(3_000) {
            val storage = services.downloads.storage()
            call.respondApiVersion(
                HttpStatusCode.OK,
                StorageResponse(free_bytes = storage.freeBytes, save_path = storage.savePath),
            )
        }
    }
}

@Serializable
data class DownloadFileResponse(
    val index: Int,
    val priority: Int,
)

@Serializable
data class DownloadItemResponse(
    val info_hash: String,
    val title: String,
    val progress: Double,
    val save_path: String,
    val seeding: String,
    val scope: String,
    val season: Int? = null,
    val files: List<DownloadFileResponse>,
)

@Serializable
data class DownloadsResponse(
    val downloads: List<DownloadItemResponse>,
)

@Serializable
data class DeleteDownloadResponse(
    val info_hash: String,
    val removed_torrent: Boolean,
    val removed_indexes: List<Int>,
    val seeding: String,
)

@Serializable
data class StorageResponse(
    val free_bytes: Long,
    val save_path: String,
)

fun TorrentView.toResponse(): DownloadItemResponse = DownloadItemResponse(
    info_hash = infoHash,
    title = title,
    progress = progress,
    save_path = savePath,
    seeding = seeding,
    scope = scope.wireName(),
    season = season,
    files = files.map { it.toResponse() },
)

fun RemoveResult.toResponse(): DeleteDownloadResponse = DeleteDownloadResponse(
    info_hash = infoHash,
    removed_torrent = removedTorrent,
    removed_indexes = removedIndexes,
    seeding = seeding,
)

private fun FileView.toResponse(): DownloadFileResponse = DownloadFileResponse(
    index = index,
    priority = priority,
)
