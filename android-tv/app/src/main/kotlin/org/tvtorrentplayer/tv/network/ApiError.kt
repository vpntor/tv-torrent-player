package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ErrorEnvelope(
    val error: ErrorBody,
)

@Serializable
data class ErrorBody(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
)

sealed class ApiFailure(val code: String, val message: String, val retryable: Boolean) {
    data class Known(val body: ErrorBody) : ApiFailure(body.code, body.message, body.retryable)
    data object Unreachable : ApiFailure("NODE_UNREACHABLE", "", true)
    data object ParseError : ApiFailure("INTERNAL", "", false)
}
