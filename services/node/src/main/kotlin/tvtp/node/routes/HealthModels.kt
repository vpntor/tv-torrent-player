package tvtp.node.routes

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val api_version: String,
    val prompt_version: String,
    val rutracker: String,
    val rutracker_logged_in: Boolean,
    val llm: String,
    val vpn: String,
    val cache_records: Int,
    val uptime_s: Long,
)
