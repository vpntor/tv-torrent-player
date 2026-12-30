package org.tvtorrentplayer.tv.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    @SerialName("api_version") val apiVersion: String? = null,
    @SerialName("prompt_version") val promptVersion: String? = null,
    val rutracker: String,
    @SerialName("rutracker_logged_in") val rutrackerLoggedIn: Boolean,
    val llm: String? = null,
    val vpn: String? = null,
)
