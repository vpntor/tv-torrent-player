package org.tvtorrentplayer.tv.network

sealed class ApiCallResult<out T> {
    data class Ok<T>(val data: T) : ApiCallResult<T>()
    data class Err(val failure: ApiFailure) : ApiCallResult<Nothing>()
}
