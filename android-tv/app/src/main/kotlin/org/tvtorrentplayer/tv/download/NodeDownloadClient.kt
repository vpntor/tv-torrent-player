package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class NodeDownloadClient(
    private val client: OkHttpClient = defaultClient(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    },
) {

    internal suspend fun start(baseUrl: String, request: NodeDownloadRequest): TransferSnapshot? =
        withContext(Dispatchers.IO) {
            val current = snapshot(baseUrl, request.infoHash)
            if (current != null && current.files.keys.containsAll(request.fileIndexes)) return@withContext current
            val wanted = (current?.files?.keys.orEmpty() + request.fileIndexes).sorted()
            val body = json.encodeToString(request.copy(fileIndexes = wanted))
            val call = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/download")
                .post(body.toRequestBody(JSON))
                .build()
            val response = bodyIfOk(call) ?: return@withContext null
            val item = json.decodeFromString<NodeTransfer>(response)
            NodeDownloads(listOf(item)).snapshot(request.infoHash)
                ?.takeIf { it.files.keys.containsAll(wanted) }
        }

    suspend fun list(baseUrl: String): String? = suspendCancellableCoroutine { result ->
        val request = Request.Builder().url(baseUrl.trimEnd('/') + "/downloads").get().build()
        val call = client.newCall(request)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resume(null)

            override fun onResponse(call: Call, response: Response) {
                val payload = try {
                    response.use { if (it.isSuccessful) it.body?.string() else null }
                } catch (_: IOException) {
                    null
                }
                result.resume(payload)
            }
        })
    }

    internal suspend fun downloads(baseUrl: String): NodeDownloads {
        val payload = list(baseUrl) ?: throw IOException("Download list unavailable")
        return json.decodeFromString<NodeDownloads>(payload)
    }

    internal suspend fun snapshot(baseUrl: String, hash: String): TransferSnapshot? =
        downloads(baseUrl).snapshot(hash)

    internal suspend fun deleteTorrent(baseUrl: String, infoHash: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!validDownloadHash(infoHash)) return@withContext false
            val url = baseUrl.trimEnd('/') + "/downloads/" + infoHash.lowercase()
            val result = bodyIfOk(Request.Builder().url(url).delete().build()) ?: return@withContext false
            val removed = json.decodeFromString<NodeRemoval>(result)
            removed.hash.equals(infoHash, true) && removed.all && removed.seeding == "stopped"
        }

    suspend fun delete(baseUrl: String, infoHash: String, fileIndexes: List<Int>): Boolean =
        withContext(Dispatchers.IO) {
            if (fileIndexes.isEmpty()) return@withContext false
            val hash = URLEncoder.encode(infoHash.lowercase(), Charsets.UTF_8.name())
            val query = fileIndexes.distinct().sorted().joinToString(",")
            val url = baseUrl.trimEnd('/') + "/downloads/$hash?fileIndexes=$query"
            val call = Request.Builder().url(url).delete().build()
            val result = bodyIfOk(call) ?: return@withContext false
            val removed = json.decodeFromString<NodeRemoval>(result)
            removed.hash.equals(infoHash, true) &&
                (removed.all || removed.indexes.containsAll(fileIndexes))
        }

    suspend fun storage(baseUrl: String): NodeStorage? = withContext(Dispatchers.IO) {
        val call = Request.Builder().url(baseUrl.trimEnd('/') + "/storage").get().build()
        val body = bodyIfOk(call) ?: return@withContext null
        try {
            json.decodeFromString(NodeStorage.serializer(), body)
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "GET /storage parse ${e.javaClass.simpleName}") }
            null
        }
    }

    private fun bodyIfOk(call: Request): String? {
        return try {
            client.newCall(call).execute().use { response ->
                if (!response.isSuccessful) {
                    diagnostic { Log.w(TAG, "${call.method} status=${response.code}") }
                    return@use null
                }
                response.body?.string()
            }
        } catch (e: IOException) {
            diagnostic { Log.w(TAG, "${call.method} ${e.javaClass.simpleName}") }
            null
        }
    }

    companion object {
        private const val TAG = "NodeDownload"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}

@Serializable
data class NodeDownloadRequest(
    val magnet: String,
    val infoHash: String,
    val title: String,
    val scope: String,
    val season: Int? = null,
    val fileIndexes: List<Int>,
)

@Serializable
data class NodeStorage(
    @SerialName("free_bytes") val freeBytes: Long = 0L,
    @SerialName("save_path") val path: String = "",
)

@Serializable
private data class NodeRemoval(
    @SerialName("info_hash") val hash: String,
    @SerialName("removed_torrent") val all: Boolean,
    @SerialName("removed_indexes") val indexes: List<Int>,
    val seeding: String? = null,
)

@Serializable
internal data class NodeDownloads(val downloads: List<NodeTransfer>) {
    fun snapshot(hash: String): TransferSnapshot? =
        downloads.firstOrNull { it.hash.equals(hash, true) }?.snapshot()
}

@Serializable
internal data class NodeTransfer(
    @SerialName("info_hash") val hash: String,
    val progress: Double,
    val seeding: String,
    val files: List<NodeFile>,
    val title: String = "",
) {

    fun snapshot(): TransferSnapshot? {
        val wanted = files.filter { it.priority > 0 }
        if (wanted.isEmpty()) return null
        val phase = when (seeding) {
            "seeding" -> TransferPhase.SAVED
            "stopped" -> TransferPhase.PAUSED
            else -> TransferPhase.DOWNLOADING
        }
        val total = TransferProgress(phase, (progress * 100).toInt().coerceIn(0, 100), upload = -1)
        val file = if (wanted.size == 1 || phase == TransferPhase.SAVED) total else TransferProgress(phase, -1)
        return TransferSnapshot(hash, SaveTarget.HOME_NODE, total, wanted.associate { it.index to file })
    }
}

@Serializable
internal data class NodeFile(val index: Int, val priority: Int)
