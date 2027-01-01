package org.tvtorrentplayer.tv.ui.search

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.readFully
import java.net.Inet4Address
import java.util.Base64
import java.security.SecureRandom
import kotlinx.coroutines.withTimeoutOrNull

internal class PhoneSearchServer(
    address: Inet4Address,
    private val token: String,
    private val page: ByteArray,
    private val script: ByteArray,
    port: Int = 38742,
    private val submit: suspend (String) -> Boolean,
) {
    init {
        require(address.isSiteLocalAddress || address.isLoopbackAddress)
        require(token.isNotBlank())
    }

    private val host = "${address.hostAddress}:$port"
    val url = "http://$host/#$token"

    private val engine = embeddedServer(CIO, host = address.hostAddress!!, port = port) {
        routing {
            get("/") { serve(call, page, ContentType.Text.Html) }
            get("/search.js") { serve(call, script, ContentType.Application.JavaScript) }
            post("/search") { call.respond(accept(call)) }
        }
    }

    suspend fun start() {
        engine.start(wait = false)
        check(withTimeoutOrNull(4000) { engine.resolvedConnectors() }?.isNotEmpty() == true)
    }

    fun stop() {
        engine.stop(0, 1000)
    }

    private suspend fun serve(call: ApplicationCall, bytes: ByteArray, type: ContentType) {
        if (call.request.headers["Host"] != host) return call.respond(HttpStatusCode.Forbidden)
        call.response.headers.apply {
            append("Cache-Control", "no-store")
            append("Referrer-Policy", "no-referrer")
            append("X-Content-Type-Options", "nosniff")
            append("X-Frame-Options", "DENY")
            append("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; img-src data:; frame-ancestors 'none'; form-action 'none'; base-uri 'none'")
        }
        call.respondBytes(bytes, type)
    }

    private suspend fun accept(call: ApplicationCall): HttpStatusCode {
        val headers = call.request.headers
        if (headers["Host"] != host || headers["Origin"] != "http://$host" ||
            headers["X-TV-Search"] != token
        ) return HttpStatusCode.Forbidden
        val length = headers["Content-Length"]?.toIntOrNull() ?: 0
        if (length !in 1..1024 || headers["Transfer-Encoding"] != null) return HttpStatusCode.BadRequest
        val bytes = ByteArray(length)
        withTimeoutOrNull(2500) { call.receiveChannel().readFully(bytes, 0, length) }
            ?: return HttpStatusCode.RequestTimeout
        val query = bytes.decodeToString().trim()
        if (query.length !in 1..200 || query.any { it.isISOControl() || it == '\uFFFD' }) {
            return HttpStatusCode.BadRequest
        }
        return if (submit(query)) HttpStatusCode.Accepted else HttpStatusCode.Conflict
    }

    companion object {
        fun newToken(): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(24).also(SecureRandom()::nextBytes))
    }
}
