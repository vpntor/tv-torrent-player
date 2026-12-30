package tvtp.node.http

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import tvtp.node.util.ApiException

val ApiJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

@Serializable
data class ErrorBody(val error: ErrorEnvelope)

@kotlinx.serialization.Serializable
data class ErrorEnvelope(val code: String, val message: String, val retryable: Boolean)

suspend fun ApplicationCall.respondApiVersion(status: HttpStatusCode, body: Any?) {
    response.headers.append("X-API-Version", "1")
    when (body) {
        null -> respond(status)
        is String -> respond(status, body)
        else -> respond(status, body)
    }
}

suspend fun ApplicationCall.respondError(ex: ApiException, extra: JsonElement? = null) {
    response.headers.append("X-API-Version", "1")
    val payload = buildMap<String, Any?> {
        put("error", ErrorEnvelope(ex.code, ex.message, ex.retryable))
        if (extra != null) put("captcha", extra)
    }
    respond(HttpStatusCode.fromValue(ex.httpStatus), payload)
}
