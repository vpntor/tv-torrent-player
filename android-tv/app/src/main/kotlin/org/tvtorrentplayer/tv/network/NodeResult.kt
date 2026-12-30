package org.tvtorrentplayer.tv.network

sealed class NodeResult {
    data class Success(val health: HealthResponse, val baseUrl: String) : NodeResult()
    data object Unreachable : NodeResult()
}
