package org.tvtorrentplayer.tv.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.model.NodeStatus
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.network.NodeResult
import org.tvtorrentplayer.tv.network.NodeUrlBuilder

class NodeRepository(
    private val settingsRepository: SettingsRepository,
    private val nodeApi: NodeApi = NodeApi(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _status = MutableStateFlow(NodeStatus.Unknown)
    val status: StateFlow<NodeStatus> = _status.asStateFlow()

    private val _configuredBaseUrl = MutableStateFlow<String?>(null)
    val configuredBaseUrl: StateFlow<String?> = _configuredBaseUrl.asStateFlow()

    private var healthJob: Job? = null
    private var lastHomeNodeAddressRaw: String? = null
    private var enabled = false

    fun start() {
        scope.launch {
            settingsRepository.settings.collect { settings ->
                val previous = lastHomeNodeAddressRaw
                lastHomeNodeAddressRaw = settings.homeNodeAddressRaw
                _configuredBaseUrl.value = NodeUrlBuilder.buildBaseUrl(settings.homeNodeAddressRaw)
                val wasEnabled = enabled
                enabled = settings.searchViaHomeNode || settings.saveTargetRaw == "home_node"
                if (enabled && (!wasEnabled || previous != settings.homeNodeAddressRaw)) {
                    refreshHealth()
                } else if (!enabled) {
                    healthJob?.cancel()
                    _status.value = NodeStatus.Unknown
                }
            }
        }
    }

    fun refreshHealth(): Job {
        healthJob?.cancel()
        _status.value = NodeStatus.Checking
        return scope.launch {
            val settings = settingsRepository.settings.first()
            val baseUrl = NodeUrlBuilder.buildBaseUrl(settings.homeNodeAddressRaw)
            _configuredBaseUrl.value = baseUrl
            if (baseUrl.isNullOrBlank()) {
                _status.value = NodeStatus.Unreachable
                return@launch
            }
            when (val result = nodeApi.health(baseUrl)) {
                is NodeResult.Unreachable -> {
                    _status.value = NodeStatus.Unreachable
                }
                is NodeResult.Success -> {
                    settingsRepository.setLastWorkingBaseUrl(result.baseUrl)
                    _status.value = mapHealthToStatus(result.health)
                }
            }
        }.also { healthJob = it }
    }

    private fun mapHealthToStatus(health: org.tvtorrentplayer.tv.network.HealthResponse): NodeStatus {
        val rutracker = health.rutracker
        val loggedIn = health.rutrackerLoggedIn
        if (rutracker == "unreachable") {
            return NodeStatus.RutrackerUnreachable
        }
        if (rutracker == "auth_required" || !loggedIn) {
            return NodeStatus.AuthRequired
        }
        if (rutracker == "ok" && loggedIn) {
            return if (health.status == "degraded") NodeStatus.Degraded else NodeStatus.Reachable
        }
        return NodeStatus.Unreachable
    }
}
