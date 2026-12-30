package tvtp.node.rutracker

import flow.network.api.NetworkApi
import flow.network.api.RuTrackerApiFactory
import flow.network.dto.search.SearchSortOrderDto
import flow.network.dto.search.SearchSortTypeDto
import flow.network.model.FlowProxyError
import flow.network.model.Forbidden
import flow.network.model.NoConnection
import flow.network.model.NotFound
import flow.network.model.Unauthorized
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import org.slf4j.LoggerFactory
import tvtp.node.NodeConfig
import tvtp.node.session.RuTrackerProbe
import tvtp.node.session.SessionHeaders
import tvtp.node.util.ApiException
import java.util.concurrent.atomic.AtomicReference

class RuTrackerFacade(
    private val session: SessionHeaders,
    private val config: NodeConfig,
) {
    private val log = LoggerFactory.getLogger(RuTrackerFacade::class.java)
    private val apiRef = AtomicReference<NetworkApi?>(null)
    private val clientRef = AtomicReference<HttpClient?>(null)

    fun invalidate() {
        clientRef.getAndSet(null)?.close()
        apiRef.set(null)
    }

    fun networkApi(): NetworkApi = apiRef.updateAndGet { existing ->
        existing ?: RuTrackerApiFactory.create(httpClient())
    }!!

    private fun httpClient(): HttpClient = clientRef.updateAndGet { existing ->
        existing ?: buildClient()
    }!!

    private fun buildClient(): HttpClient {
        val ua = session.userAgent()
        return HttpClient(CIO) {
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 25_000
            }
            install(Logging) {
                level = LogLevel.NONE
                logger = object : Logger {
                    override fun log(message: String) {

                    }
                }
            }
            defaultRequest {
                url("https://rutracker.org/forum/")
                ua?.let { headers.append("User-Agent", it) }
            }
        }
    }

    fun cookieToken(): String {
        if (!session.hasCfSession()) {
            throw ApiException(502, "RUTRACKER_UNAVAILABLE", "Cloudflare session missing or blocked", true)
        }
        if (!session.hasRtSession()) {
            throw ApiException(503, "RUTRACKER_AUTH_REQUIRED", "RuTracker session missing", false)
        }
        val token = session.rutrackerCookieToken()
        if (token.isNullOrBlank()) {
            throw ApiException(503, "RUTRACKER_AUTH_REQUIRED", "RuTracker session missing", false)
        }
        return token
    }

    suspend fun search(query: String, forumFilter: String, page: Int) =
        try {
            networkApi().getSearchPage(
                token = cookieToken(),
                searchQuery = query,
                categories = forumFilter,
                author = null,
                authorId = null,
                sortType = SearchSortTypeDto.Seeds,
                sortOrder = SearchSortOrderDto.Descending,
                period = null,
                page = page,
            )
        } catch (e: ApiException) {
            throw e
        } catch (e: Throwable) {
            throw mapFlowError(e)
        }

    suspend fun torrent(topicId: String) =
        try {
            networkApi().getTorrent(cookieToken(), topicId)
        } catch (e: ApiException) {
            throw e
        } catch (e: Throwable) {
            throw mapFlowError(e)
        }

    suspend fun torrentFile(topicId: String) =
        try {
            networkApi().download(cookieToken(), topicId)
        } catch (e: ApiException) {
            throw e
        } catch (e: Throwable) {
            throw mapFlowError(e)
        }

    suspend fun forumTree() =
        try {
            networkApi().getForum()
        } catch (e: ApiException) {
            throw e
        } catch (e: Throwable) {
            throw mapFlowError(e)
        }

    private fun mapFlowError(e: Throwable): ApiException = when (e) {
        is Unauthorized -> mapUnauthorized()
        is NotFound -> ApiException(404, "RELEASE_NOT_FOUND", "Release not found", false)
        is Forbidden -> ApiException(404, "RELEASE_NOT_FOUND", "Release not available", false)
        is NoConnection -> ApiException(502, "RUTRACKER_UNAVAILABLE", "RuTracker unreachable", true)
        is FlowProxyError -> ApiException(502, "RUTRACKER_UNAVAILABLE", "RuTracker error", true)
        else -> {
            log.debug("RuTracker call failed: {}", e.javaClass.simpleName)
            ApiException(502, "RUTRACKER_UNAVAILABLE", "RuTracker unreachable", true)
        }
    }

    private fun mapUnauthorized(): ApiException {
        if (!session.hasCfSession()) {
            return ApiException(502, "RUTRACKER_UNAVAILABLE", "Cloudflare session missing or blocked", true)
        }
        if (!session.hasRtSession()) {
            return ApiException(503, "RUTRACKER_AUTH_REQUIRED", "RuTracker session missing", false)
        }
        val probe = RuTrackerProbe.probeState(config)
        when {
            probe.cfChallenge ->
                return ApiException(502, "RUTRACKER_UNAVAILABLE", "Cloudflare session expired or blocked", true)
            probe.loggedIn ->
                return ApiException(502, "RUTRACKER_UNAVAILABLE", "RuTracker blocked", true)
            probe.loginForm ->
                return ApiException(503, "RUTRACKER_AUTH_REQUIRED", "RuTracker sign-in required", false)
        }
        return ApiException(503, "RUTRACKER_AUTH_REQUIRED", "RuTracker sign-in required", false)
    }

    fun close() {
        invalidate()
    }
}
