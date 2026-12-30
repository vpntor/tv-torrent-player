package org.tvtorrentplayer.tv.data

import org.tvtorrentplayer.tv.parse.GeminiAlias
import org.tvtorrentplayer.tv.parse.ParseModelProvider
import org.tvtorrentplayer.tv.parse.ParseModelRequest
import org.tvtorrentplayer.tv.vpn.RuTrackerPath
import org.tvtorrentplayer.tv.vpn.UpstreamType

data class AppSettings(
    val minSeeders: Int = 50,

    val releaseQuality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
    val audioLanguageCodes: List<String> = listOf("en"),
    val homeNodeAddressRaw: String = "",
    val uiLanguageTag: String = "en",
    val lastWorkingNodeBaseUrl: String = "",
    val ruTrackerPath: RuTrackerPath = RuTrackerPath.HOME_NODE,
    val upstreamType: UpstreamType = UpstreamType.SOCKS5,
    val upstreamHost: String = "",
    val upstreamPort: Int = 0,
    val upstreamUsername: String = "",
    val upstreamPassword: String = "",

    val searchViaHomeNode: Boolean = false,

    val officialProxyEnabled: Boolean = true,

    val parseModelProvider: ParseModelProvider = ParseModelProvider.OFF,
    val openAiBaseUrl: String = ParseModelRequest.DEFAULT_OPENAI_BASE,
    val openAiApiKey: String = "",
    val openAiModel: String = "",
    val geminiApiKey: String = "",
    val geminiModelId: String = GeminiAlias.DEFAULT.modelId,

    val shareParseKnowledge: Boolean = false,
    val parseKnowledgeConsentDecided: Boolean = false,

    val tmdbApiKey: String = "",

    val saveTargetRaw: String = "",
)
