package tvtp.node

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import org.slf4j.event.Level
import tvtp.node.http.ApiJson
import tvtp.node.http.ErrorEnvelope
import tvtp.node.http.respondApiVersion
import tvtp.node.routes.configureTvtpRoutes
import tvtp.node.util.ApiException

fun main() {
    val config = NodeConfig.load()
    val services = NodeServices(config)
    runBlocking { services.refreshPromptVersionFromNormalizer() }
    services.forumWhitelist.loadFromFile()

    Runtime.getRuntime().addShutdownHook(Thread {
        services.close()
    })

    embeddedServer(Netty, host = config.bindHost, port = config.port) {
        module(services)
    }.start(wait = true)
}

fun Application.module(services: NodeServices) {
    install(ContentNegotiation) {
        json(ApiJson)
    }
    install(CallLogging) {
        level = Level.INFO
        filter { call ->
            val path = call.request.path()
            path != "/login" && path != "/model-keys"
        }
    }
    install(StatusPages) {
        exception<ApiException> { call, cause ->
            call.respondApiVersion(HttpStatusCode.fromValue(cause.httpStatus), mapOf("error" to ErrorEnvelope(cause.code, cause.message, cause.retryable)))
        }
        exception<TimeoutCancellationException> { call, _ ->
            call.respondApiVersion(
                HttpStatusCode.GatewayTimeout,
                mapOf("error" to ErrorEnvelope("UPSTREAM_TIMEOUT", "Request timed out", true)),
            )
        }
        exception<Throwable> { call, cause ->
            call.respondApiVersion(HttpStatusCode.InternalServerError, mapOf("error" to ErrorEnvelope("INTERNAL", "Internal error", true)))
        }
    }
    configureTvtpRoutes(services)
}
