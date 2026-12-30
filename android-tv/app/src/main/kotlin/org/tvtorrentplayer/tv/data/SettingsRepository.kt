package org.tvtorrentplayer.tv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.parse.GeminiAlias
import org.tvtorrentplayer.tv.parse.ParseModelProvider
import org.tvtorrentplayer.tv.parse.ParseModelRequest
import org.tvtorrentplayer.tv.vpn.RuTrackerPath
import org.tvtorrentplayer.tv.vpn.UpstreamType

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tvtp_settings")

data class UpdateSettings(
    val automaticChecks: Boolean = true,
    val backgroundDownload: Boolean = true,
    val installWhenIdle: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    val updateSettings = context.dataStore.data.map {
        UpdateSettings(it[CHECK_UPDATES] ?: true, it[DOWNLOAD_UPDATES] ?: true, it[INSTALL_UPDATES] ?: false)
    }

    suspend fun setUpdateSettings(settings: UpdateSettings) {
        context.dataStore.edit {
            it[CHECK_UPDATES] = settings.automaticChecks
            it[DOWNLOAD_UPDATES] = settings.backgroundDownload
            it[INSTALL_UPDATES] = settings.installWhenIdle
        }
    }

    private val defaultUiLanguage: String
        get() {
            val device = context.resources.configuration.locales[0].language
            return when (device) {
                "ru" -> "ru"
                "uk" -> "uk"
                else -> "en"
            }
        }

    suspend fun seedBuildConfigDefaultsIfNeeded() {
        context.dataStore.edit { prefs ->
            if (prefs.contains(KEY_LOCAL_DEFAULTS_SEEDED)) return@edit
            if (!prefs.contains(KEY_HOME_NODE)) {
                prefs[KEY_HOME_NODE] = BuildConfig.DEFAULT_HOME_NODE
            }
            if (!prefs.contains(KEY_SEARCH_VIA_HOME_NODE)) {
                prefs[KEY_SEARCH_VIA_HOME_NODE] = BuildConfig.DEFAULT_SEARCH_VIA_HOME_NODE
            }
            if (!prefs.contains(KEY_OFFICIAL_PROXY_ENABLED)) {
                prefs[KEY_OFFICIAL_PROXY_ENABLED] = BuildConfig.DEFAULT_OFFICIAL_PROXY
            }
            prefs[KEY_LOCAL_DEFAULTS_SEEDED] = true
        }
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val uiLanguage = prefs[KEY_UI_LANG] ?: defaultUiLanguage
        val audioRaw = prefs[KEY_AUDIO_LANGS] ?: ""
        val audioList = if (audioRaw.isEmpty()) {
            listOf(uiLanguage)
        } else {
            audioRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        AppSettings(
            minSeeders = prefs[KEY_MIN_SEEDERS] ?: 50,
            releaseQuality = ReleaseQualityMode.migrate(
                prefs[KEY_RELEASE_QUALITY],
                prefs[KEY_MAX_RELEASE_GB],
            ),
            audioLanguageCodes = audioList,
            homeNodeAddressRaw = prefs[KEY_HOME_NODE] ?: BuildConfig.DEFAULT_HOME_NODE,
            uiLanguageTag = uiLanguage,
            lastWorkingNodeBaseUrl = prefs[KEY_LAST_WORKING] ?: "",
            ruTrackerPath = RuTrackerPath.fromStored(prefs[KEY_RU_TRACKER_PATH]),
            upstreamType = runCatching {
                UpstreamType.valueOf(prefs[KEY_UPSTREAM_TYPE] ?: UpstreamType.SOCKS5.name)
            }.getOrDefault(UpstreamType.SOCKS5),
            upstreamHost = prefs[KEY_UPSTREAM_HOST] ?: "",
            upstreamPort = prefs[KEY_UPSTREAM_PORT] ?: 0,
            upstreamUsername = prefs[KEY_UPSTREAM_USERNAME] ?: "",
            upstreamPassword = prefs[KEY_UPSTREAM_PASSWORD] ?: "",
            searchViaHomeNode = prefs[KEY_SEARCH_VIA_HOME_NODE]
                ?: BuildConfig.DEFAULT_SEARCH_VIA_HOME_NODE,
            officialProxyEnabled = prefs[KEY_OFFICIAL_PROXY_ENABLED]
                ?: BuildConfig.DEFAULT_OFFICIAL_PROXY,
            parseModelProvider = ParseModelProvider.fromStored(prefs[KEY_PARSE_MODEL]),
            openAiBaseUrl = prefs[KEY_OPENAI_BASE]?.ifBlank { null } ?: ParseModelRequest.DEFAULT_OPENAI_BASE,
            openAiApiKey = prefs[KEY_OPENAI_KEY] ?: "",
            openAiModel = prefs[KEY_OPENAI_MODEL] ?: "",
            geminiApiKey = prefs[KEY_GEMINI_KEY] ?: "",
            geminiModelId = GeminiAlias.fromModelId(prefs[KEY_GEMINI_MODEL]).modelId,
            shareParseKnowledge = prefs[KEY_SHARE_PARSE] ?: false,
            parseKnowledgeConsentDecided = prefs[KEY_PARSE_CONSENT] ?: false,
            tmdbApiKey = prefs[KEY_TMDB] ?: "",
            saveTargetRaw = prefs[KEY_SAVE_TARGET] ?: "",
        )
    }

    suspend fun setMinSeeders(value: Int) {
        context.dataStore.edit { it[KEY_MIN_SEEDERS] = value.coerceIn(1, 500) }
    }

    suspend fun setReleaseQuality(mode: ReleaseQualityMode) {
        context.dataStore.edit { it[KEY_RELEASE_QUALITY] = mode.name }
    }

    suspend fun setHomeNodeAddress(raw: String) {
        context.dataStore.edit {
            if (it[KEY_HOME_NODE] != raw.trim()) it.remove(KEY_LAST_WORKING)
            it[KEY_HOME_NODE] = raw.trim()
        }
    }

    suspend fun setUiLanguage(tag: String) {
        context.dataStore.edit { it[KEY_UI_LANG] = tag }
    }

    suspend fun setAudioLanguages(codes: List<String>) {
        context.dataStore.edit {
            it[KEY_AUDIO_LANGS] = codes.joinToString(",")
        }
    }

    suspend fun setLastWorkingBaseUrl(url: String) {
        context.dataStore.edit { it[KEY_LAST_WORKING] = url }
    }

    suspend fun setRuTrackerPath(path: RuTrackerPath) {
        context.dataStore.edit { it[KEY_RU_TRACKER_PATH] = path.name }
    }

    suspend fun setSearchViaHomeNode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SEARCH_VIA_HOME_NODE] = enabled }
    }

    suspend fun setOfficialProxyEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_OFFICIAL_PROXY_ENABLED] = enabled }
    }

    suspend fun setParseModelProvider(provider: ParseModelProvider) {
        context.dataStore.edit { it[KEY_PARSE_MODEL] = provider.name }
    }

    suspend fun setOpenAi(baseUrl: String, apiKey: String, model: String) {
        val base = baseUrl.trim().ifBlank { ParseModelRequest.DEFAULT_OPENAI_BASE }
        context.dataStore.edit {
            it[KEY_OPENAI_BASE] = base
            it[KEY_OPENAI_KEY] = apiKey.trim()
            it[KEY_OPENAI_MODEL] = model.trim()
        }
    }

    suspend fun setGemini(apiKey: String, modelId: String) {
        context.dataStore.edit {
            it[KEY_GEMINI_KEY] = apiKey.trim()
            it[KEY_GEMINI_MODEL] = GeminiAlias.fromModelId(modelId).modelId
        }
    }

    suspend fun setTmdbApiKey(value: String) {
        context.dataStore.edit { it[KEY_TMDB] = value.trim() }
    }

    suspend fun setSaveTarget(stored: String) {
        context.dataStore.edit { it[KEY_SAVE_TARGET] = stored.trim() }
    }

    suspend fun setShareParseKnowledge(enabled: Boolean) {
        context.dataStore.edit {
            it[KEY_SHARE_PARSE] = enabled
            it[KEY_PARSE_CONSENT] = true
        }
    }

    suspend fun setUpstream(
        type: UpstreamType,
        host: String,
        port: Int,
        username: String,
        password: String,
    ) {
        val broken = containsLineBreak(host) || containsLineBreak(username) || containsLineBreak(password)
        val storedHost = if (broken) "" else host.trim()
        val storedUsername = if (broken) "" else username
        val storedPassword = if (broken) "" else password
        val storedPort = if (port in 0..65535) port else 0
        context.dataStore.edit {
            it[KEY_UPSTREAM_TYPE] = type.name
            it[KEY_UPSTREAM_HOST] = storedHost
            it[KEY_UPSTREAM_PORT] = storedPort
            it[KEY_UPSTREAM_USERNAME] = storedUsername
            it[KEY_UPSTREAM_PASSWORD] = storedPassword
        }
    }

    private fun containsLineBreak(value: String): Boolean {
        return value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
    }

    companion object {
        private val CHECK_UPDATES = booleanPreferencesKey("automatic_update_checks")
        private val DOWNLOAD_UPDATES = booleanPreferencesKey("background_update_download")
        private val INSTALL_UPDATES = booleanPreferencesKey("install_updates_when_idle")
        val KEY_MIN_SEEDERS = intPreferencesKey("min_seeders")
        val KEY_MAX_RELEASE_GB = intPreferencesKey("max_release_size_gb")
        val KEY_RELEASE_QUALITY = stringPreferencesKey("release_quality_mode")
        val KEY_AUDIO_LANGS = stringPreferencesKey("audio_languages")
        val KEY_HOME_NODE = stringPreferencesKey("home_node_address")
        val KEY_UI_LANG = stringPreferencesKey("ui_language")
        val KEY_LAST_WORKING = stringPreferencesKey("last_working_node_base_url")
        val KEY_RU_TRACKER_PATH = stringPreferencesKey("ru_tracker_path")
        val KEY_UPSTREAM_TYPE = stringPreferencesKey("upstream_type")
        val KEY_UPSTREAM_HOST = stringPreferencesKey("upstream_host")
        val KEY_UPSTREAM_PORT = intPreferencesKey("upstream_port")
        val KEY_UPSTREAM_USERNAME = stringPreferencesKey("upstream_username")
        val KEY_UPSTREAM_PASSWORD = stringPreferencesKey("upstream_password")
        val KEY_SEARCH_VIA_HOME_NODE = booleanPreferencesKey("search_via_home_node")
        val KEY_OFFICIAL_PROXY_ENABLED = booleanPreferencesKey("official_proxy_enabled")
        val KEY_PARSE_MODEL = stringPreferencesKey("parse_model_provider")
        val KEY_OPENAI_BASE = stringPreferencesKey("openai_base_url")
        val KEY_OPENAI_KEY = stringPreferencesKey("openai_api_key")
        val KEY_OPENAI_MODEL = stringPreferencesKey("openai_model")
        val KEY_GEMINI_KEY = stringPreferencesKey("gemini_api_key")
        val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model_id")
        val KEY_SHARE_PARSE = booleanPreferencesKey("share_parse_knowledge")
        val KEY_PARSE_CONSENT = booleanPreferencesKey("parse_knowledge_consent")
        val KEY_TMDB = stringPreferencesKey("tmdb_api_key")
        val KEY_SAVE_TARGET = stringPreferencesKey("save_target")
        val KEY_LOCAL_DEFAULTS_SEEDED = booleanPreferencesKey("local_defaults_seeded")
    }
}
