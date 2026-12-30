package tvtp.node

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import tvtp.node.cache.RecordCache
import tvtp.node.config.VideoForumWhitelist
import tvtp.node.download.DownloadEngine
import tvtp.node.download.SeedingDownloadEngine
import tvtp.node.http.ApiJson
import tvtp.node.rutracker.RuTrackerFacade
import tvtp.node.session.SessionHeaders
import java.time.Instant

class NodeServices(val config: NodeConfig) {
    val sessionHeaders = SessionHeaders(config)
    val rutracker = RuTrackerFacade(sessionHeaders, config)
    val recordCache = RecordCache(config)
    val forumWhitelist = VideoForumWhitelist(config)
    val downloads: DownloadEngine = SeedingDownloadEngine(config.downloadDir)

    private val startedAt = Instant.now()

    lateinit var promptVersion: String

    val normalizerClient: HttpClient = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 130_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 130_000
        }
    }

    fun uptimeSeconds(): Long = java.time.Duration.between(startedAt, Instant.now()).seconds

    suspend fun refreshPromptVersionFromNormalizer() {
        promptVersion = config.promptVersion
        runCatching {
            val url = "${config.normalizerUrl.trimEnd('/')}/health"
            val resp = normalizerClient.get(url)
            val body = resp.bodyAsText()
            val root = ApiJson.parseToJsonElement(body)
            val pv = (root as? JsonObject)?.get("prompt_version")
            if (pv is JsonPrimitive) promptVersion = pv.content
        }
    }

    fun close() {
        try {
            downloads.close()
        } finally {
            rutracker.close()
            normalizerClient.close()
        }
    }
}
