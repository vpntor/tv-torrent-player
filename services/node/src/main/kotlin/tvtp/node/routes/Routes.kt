package tvtp.node.routes

import flow.network.dto.topic.TorrentDto
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import io.ktor.client.request.get
import tvtp.node.NodeServices
import tvtp.node.config.ModelKeysFile
import tvtp.node.http.ApiJson
import tvtp.node.http.ErrorEnvelope
import tvtp.node.http.respondApiVersion
import tvtp.node.session.RuTrackerProbe
import tvtp.node.util.ApiException
import tvtp.node.util.extractQualityTags
import tvtp.node.util.infoHashFromMagnet
import tvtp.node.util.parseSizeBytes
import tvtp.node.util.topicIdFromUrl
import tvtp.node.util.topicUrl
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import io.ktor.server.application.Application as KtorApplication

fun KtorApplication.configureTvtpRoutes(services: NodeServices) {
  routing {
        get("/health") {
            withTimeout(3_000) {
                handleHealth(services)
            }
        }
        get("/model-keys") {
            val keys = if (System.getenv("NODE_SHARE_MODEL_KEYS") == "1") {
                ModelKeysFile.read(services.config.projectRoot.resolve("services/normalizer/.env"))
            } else {
                tvtp.node.config.ModelKeys()
            }
            call.respondApiVersion(HttpStatusCode.OK, ModelKeysResponse(
                geminiApiKey = keys.geminiApiKey,
                openAiApiKey = keys.openAiApiKey,
                openAiBaseUrl = keys.openAiBaseUrl,
            ))
        }
        post("/search") {
            withTimeout(20_000) {
                handleSearch(services)
            }
        }
        post("/normalize") {
            handleNormalize(services)
        }
        post("/parse-search") {
            withTimeout(30_000) {
                handleParseSearch(services)
            }
        }
        post("/parse_search") {
            withTimeout(30_000) {
                handleParseSearch(services)
            }
        }
        post("/magnet") {
            withTimeout(15_000) {
                handleMagnet(services)
            }
        }
        post("/login") {
            withTimeout(40_000) {
                handleLogin(services)
            }
        }
        registerDownloadRoutes(services)
    }
}

@Serializable
data class ModelKeysResponse(
    @SerialName("gemini_api_key") val geminiApiKey: String = "",
    @SerialName("openai_api_key") val openAiApiKey: String = "",
    @SerialName("openai_base_url") val openAiBaseUrl: String = "",
)

@Serializable
data class SearchRequest(val query: String? = null, val page: Int? = 1)

@Serializable
data class SearchResultItem(
    val url: String,
    val title_raw: String,
    val forum_id: Int,
    val size_bytes: Long?,
    val seeders: Int,
    val leechers: Int,
    val quality_tags: List<String>,
    val record: JsonElement? = null,
)

@Serializable
data class SearchResponse(
    val query: String,
    val page: Int,
    val total_pages: Int,
    val fetched_at: String,
    val results: List<SearchResultItem>,

    val items: List<SearchResultItem>,
)

@Serializable
data class MagnetRequest(val url: String? = null, val include_torrent: Boolean? = false)

@Serializable
data class LoginRequest(
    val username: String? = null,
    val password: String? = null,
    val captcha: LoginCaptcha? = null,
)

@Serializable
data class LoginOkResponse(val status: String, val logged_in_as: String)

@Serializable
data class LoginCaptcha(
    val sid: String,
    val code: String,
    val code_field: String? = null,
)

private data class NormalizerHealthSnapshot(val llm: String, val cacheRecords: Int, val promptVersion: String?)

private suspend fun io.ktor.server.routing.RoutingContext.handleHealth(services: NodeServices) {
    val (vpn, probe, norm) = coroutineScope {
        val vpnJob = async(Dispatchers.IO) { vpnStatus(services) }
        val probeJob = async(Dispatchers.IO) { RuTrackerProbe.probeState(services.config) }
        val normJob = async {
            var llm = "unavailable"
            var cacheRecords = services.recordCache.countRecords()
            var promptVersion: String? = null
            runCatching {
                withTimeout(1_500) {
                    val resp = services.normalizerClient.get("${services.config.normalizerUrl.trimEnd('/')}/health")
                    if (resp.status.value in 200..299) {
                        val body = resp.bodyAsText()
                        val root = Json.parseToJsonElement(body).jsonObject
                        val keyOk = root["api_key_configured"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() == true
                        llm = if (!keyOk) "not_configured" else "ok"
                        root["cache_records"]?.jsonPrimitive?.content?.toIntOrNull()?.let { cacheRecords = it }
                        promptVersion = root["prompt_version"]?.jsonPrimitive?.content
                    }
                }
            }
            NormalizerHealthSnapshot(llm, cacheRecords, promptVersion)
        }
        Triple(vpnJob.await(), probeJob.await(), normJob.await())
    }
    norm.promptVersion?.let { services.promptVersion = it }
    val llm = norm.llm
    val cacheRecords = norm.cacheRecords
    val loggedIn = probe.loggedIn
    val rutracker = when {
        loggedIn -> "ok"
        vpn == "down" -> "unreachable"
        !probe.headersAvailable -> "unreachable"
        probe.cfChallenge -> "unreachable"
        !services.sessionHeaders.hasRtSession() -> "auth_required"
        probe.loginForm -> "auth_required"
        else -> "auth_required"
    }
    call.respondApiVersion(
        HttpStatusCode.OK,
        HealthResponse(
            status = healthStatus(vpn, llm, rutracker),
            api_version = "1",
            prompt_version = services.promptVersion,
            rutracker = rutracker,
            rutracker_logged_in = loggedIn,
            llm = llm,
            vpn = vpn,
            cache_records = cacheRecords,
            uptime_s = services.uptimeSeconds(),
        ),
    )
}

private fun vpnStatus(services: NodeServices): String {
    val script = services.config.vpnDir.resolve("veepn.sh")
    if (!script.toFile().isFile) return "unknown"
    val proc = ProcessBuilder(script.toString(), "status")
        .directory(services.config.projectRoot.toFile())
        .redirectErrorStream(true)
        .start()
    val ok = proc.waitFor(2, TimeUnit.SECONDS)
    if (!ok) {
        proc.destroyForcibly()
        return "unknown"
    }
    val out = proc.inputStream.bufferedReader().readText().lowercase()
    return vpnWord(out, proc.exitValue())
}

private suspend fun io.ktor.server.routing.RoutingContext.handleSearch(services: NodeServices) {
    val req = call.receive<SearchRequest>()
    val query = req.query?.trim().orEmpty()
    if (query.isEmpty()) throw ApiException(400, "BAD_REQUEST", "query is required", false)
    val page = searchPage(req.page)
    val forumFilter = services.forumWhitelist.commaSeparatedFilter()
    val pageDto = services.rutracker.search(query, forumFilter, page)
    val now = OffsetDateTime.now(ZoneId.systemDefault()).toString()
    val items = pageDto.torrents
        .mapNotNull { it as? TorrentDto }
        .filter { t ->
            val fid = t.category?.id?.toIntOrNull() ?: return@filter false
            services.forumWhitelist.isAllowed(fid)
        }
        .map { t ->
            val fid = t.category?.id?.toIntOrNull() ?: 0
            val url = topicUrl(t.id)
            SearchResultItem(
                url = url,
                title_raw = t.title,
                forum_id = fid,
                size_bytes = parseSizeBytes(t.size),
                seeders = t.seeds ?: 0,
                leechers = t.leeches ?: 0,
                quality_tags = extractQualityTags(t.title),
                record = services.recordCache.loadRecord(url, services.promptVersion),
            )
        }
        .sortedByDescending { it.seeders }
    call.respondApiVersion(
        HttpStatusCode.OK,
        SearchResponse(query, page, pageDto.pages, now, items, items),
    )
}

private suspend fun io.ktor.server.routing.RoutingContext.handleNormalize(services: NodeServices) {
    val bodyText = call.receiveText()
    val upstream = "${services.config.normalizerUrl.trimEnd('/')}/normalize"
    val resp = runCatching {
        services.normalizerClient.post(upstream) {
            headers.append("Content-Type", "application/json")
            setBody(bodyText)
        }
    }.getOrElse {
        throw ApiException(502, "RUTRACKER_UNAVAILABLE", "Normalizer unreachable", true)
    }
    call.response.headers.append("X-API-Version", resp.headers["X-API-Version"] ?: "1")
    resp.headers["X-Cache"]?.let { call.response.headers.append("X-Cache", it) }
    call.respondText(resp.bodyAsText(), ContentType.Application.Json, HttpStatusCode.fromValue(resp.status.value))
}

private suspend fun io.ktor.server.routing.RoutingContext.handleParseSearch(services: NodeServices) {
    val bodyText = call.receiveText()
    val upstream = "${services.config.normalizerUrl.trimEnd('/')}/parse-search"
    val resp = runCatching {
        services.normalizerClient.post(upstream) {
            headers.append("Content-Type", "application/json")
            setBody(bodyText)
        }
    }.getOrElse {
        throw ApiException(502, "RUTRACKER_UNAVAILABLE", "Normalizer unreachable", true)
    }
    call.response.headers.append("X-API-Version", resp.headers["X-API-Version"] ?: "1")
    resp.headers["X-Cache"]?.let { call.response.headers.append("X-Cache", it) }
    call.respondText(resp.bodyAsText(), ContentType.Application.Json, HttpStatusCode.fromValue(resp.status.value))
}

private suspend fun io.ktor.server.routing.RoutingContext.handleMagnet(services: NodeServices) {
    val req = call.receive<MagnetRequest>()
    val url = req.url?.trim().orEmpty()
    if (url.isEmpty()) throw ApiException(400, "BAD_REQUEST", "url is required", false)
    val topicId = topicIdFromUrl(url) ?: throw ApiException(400, "BAD_REQUEST", "invalid topic url", false)
    val torrent = services.rutracker.torrent(topicId)
    val forumId = torrent.category?.id?.toIntOrNull()
    if (forumId == null || !services.forumWhitelist.isAllowed(forumId)) {
        throw ApiException(404, "RELEASE_NOT_FOUND", "Release not in video whitelist", false)
    }
    val magnet = torrent.magnetLink ?: throw ApiException(404, "RELEASE_NOT_FOUND", "Magnet not found", false)
    val torrentB64 = if (req.include_torrent == true) {
        Base64.getEncoder().encodeToString(services.rutracker.torrentFile(topicId).bytes)
    } else {
        null
    }
    val now = OffsetDateTime.now(ZoneId.systemDefault()).toString()
    call.respondApiVersion(
        HttpStatusCode.OK,
        MagnetResponse(
            url = topicUrl(topicId),
            magnet = magnet,
            info_hash = infoHashFromMagnet(magnet),
            torrent_base64 = torrentB64,
            seeders = torrent.seeds ?: 0,
            leechers = torrent.leeches ?: 0,
            fetched_at = now,
        ),
    )
}

private suspend fun io.ktor.server.routing.RoutingContext.handleLogin(services: NodeServices) {
    val req = call.receive<LoginRequest>()
    val script = services.config.vpnDir.resolve("node_login_cli.py")
    if (!script.toFile().isFile) {
        throw ApiException(503, "UNAVAILABLE", "Optional login service is unavailable", false)
    }
    val venvPython = services.config.projectRoot.resolve("services/normalizer/.venv/bin/python")
    val python = if (venvPython.toFile().canExecute()) venvPython else Path("/usr/bin/python3")
    val stdinJson = ApiJson.encodeToString(req)
    val pb = ProcessBuilder(python.toString(), script.toString())
        .directory(services.config.projectRoot.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD)
    pb.environment()["PYTHONPATH"] = services.config.projectRoot.resolve("services").toString()
    val proc = pb.start()
    proc.outputStream.use { it.write(stdinJson.toByteArray(Charsets.UTF_8)) }
    val finished = proc.waitFor(45, TimeUnit.SECONDS)
    if (!finished) {
        proc.destroyForcibly()
        throw ApiException(504, "UPSTREAM_TIMEOUT", "Login timed out", true)
    }
    val out = proc.inputStream.bufferedReader().readText()
    val root = Json.parseToJsonElement(out).jsonObject
    val http = root["http_status"]?.jsonPrimitive?.content?.toIntOrNull() ?: 500
    call.response.headers.append("X-API-Version", "1")
    if (http == 200) {
        services.rutracker.invalidate()
        call.respond(
            HttpStatusCode.OK,
            LoginOkResponse(
                status = root["status"]?.jsonPrimitive?.content ?: "ok",
                logged_in_as = root["logged_in_as"]?.jsonPrimitive?.content ?: "",
            ),
        )
        return
    }
    if (http == 428) {
        call.respond(
            HttpStatusCode(428, "Precondition Required"),
            buildJsonObject {
                put(
                    "error",
                    Json.encodeToJsonElement(
                        ErrorEnvelope.serializer(),
                        ErrorEnvelope(
                            root["code"]?.jsonPrimitive?.content ?: "CAPTCHA_REQUIRED",
                            root["message"]?.jsonPrimitive?.content ?: "Captcha required",
                            true,
                        ),
                    ),
                )
                root["captcha"]?.let { put("captcha", it) }
            },
        )
        return
    }
    call.respond(
        HttpStatusCode.fromValue(http),
        mapOf(
            "error" to ErrorEnvelope(
                root["code"]?.jsonPrimitive?.content ?: "INTERNAL",
                root["message"]?.jsonPrimitive?.content ?: "Login failed",
                root["retryable"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false,
            ),
        ),
    )
}
