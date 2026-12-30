package org.tvtorrentplayer.tv.parse

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.jsoup.Jsoup
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.network.ApiCallResult
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.network.NodeUrlBuilder
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import java.util.concurrent.TimeUnit

object PageKnowledge {
    private const val TAG = "PageKnowledge"
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private const val PAGE_PROMPT_VERSION = "page-v2"

    suspend fun learn(app: TvApplication, releaseUrl: String) = withContext(Dispatchers.IO) {
        if (releaseUrl.isBlank()) return@withContext
        val settings = app.settingsRepository.settings.first()
        if (settings.parseModelProvider == ParseModelProvider.OFF) return@withContext
        val store = ParseKnowledgeStore(app)
        if (store.hasUrl(releaseUrl)) return@withContext
        try {
            when (settings.parseModelProvider) {
                ParseModelProvider.CURSOR_SDK -> learnViaHomeNode(app, releaseUrl, store)
                ParseModelProvider.OPENAI_COMPATIBLE,
                ParseModelProvider.GEMINI,
                -> learnOnTv(app, settings, releaseUrl, store)
                ParseModelProvider.OFF -> Unit
            }
        } catch (t: Throwable) {
            diagnostic { Log.w(TAG, "page learn skipped: ${t.javaClass.simpleName}") }
        }
    }

    private suspend fun learnViaHomeNode(app: TvApplication, releaseUrl: String, store: ParseKnowledgeStore) {
        val base = nodeBase(app) ?: return
        when (val result = NodeApi().normalize(base, listOf(releaseUrl), forceRefresh = false)) {
            is ApiCallResult.Ok -> {
                val record = result.data.items.firstOrNull()?.record ?: return
                val raw = json.encodeToString(record)
                val canonical = runCatching { KnowledgeExchange.canonicalJson(raw) }.getOrDefault(raw)
                store.upsert(
                    KnowledgeSubmission(
                        url = releaseUrl,
                        promptVersion = record.promptVersion ?: PAGE_PROMPT_VERSION,
                        pageHash = KnowledgeExchange.pageHash(canonical),
                        canonicalJson = canonical,
                        contributorId = store.contributorId(),
                    ),
                )
            }
            is ApiCallResult.Err -> diagnostic { Log.w(TAG, "normalize ${result.failure.code}") }
        }
    }

    private fun learnOnTv(
        app: TvApplication,
        settings: org.tvtorrentplayer.tv.data.AppSettings,
        releaseUrl: String,
        store: ParseKnowledgeStore,
    ) {
        val topicId = Regex("[?&]t=(\\d+)").find(releaseUrl)?.groupValues?.getOrNull(1) ?: return
        val baseClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        val http = OfficialRuTrackerProxy.maybeWrapClient(
            baseClient,
            officialProxyEnabled = settings.officialProxyEnabled,
            systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(app),
            appContext = app,
        )
        val html = RuTrackerHttpClient(
            headersProvider = app.ruTrackerAuthHeadersProvider,
            client = http,
        ).fetchTopicHtml(topicId)
        val doc = Jsoup.parse(html)
        val title = doc.selectFirst("#topic-title")?.text().orEmpty()
        val post = doc.selectFirst(".post_body")?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (post.isBlank()) return
        val prompt = ParseJson.pagePrompt(releaseUrl, title, post)
        val reply = ParseModelClient().complete(
            settings.parseModelProvider,
            ParseModelClient.ModelCall(
                openAiBaseUrl = settings.openAiBaseUrl,
                openAiApiKey = settings.openAiApiKey,
                openAiModel = settings.openAiModel,
                geminiApiKey = settings.geminiApiKey,
                geminiModelId = settings.geminiModelId,
            ),
            prompt,
        )
        val raw = ParseJson.extractObject(reply)
        val canonical = KnowledgeExchange.canonicalJson(raw)
        store.upsert(
            KnowledgeSubmission(
                url = releaseUrl,
                promptVersion = PAGE_PROMPT_VERSION,
                pageHash = KnowledgeExchange.pageHash(post),
                canonicalJson = canonical,
                contributorId = store.contributorId(),
            ),
        )
    }

    private suspend fun nodeBase(app: TvApplication): String? {
        val settings = app.settingsRepository.settings.first()
        return app.nodeRepository.configuredBaseUrl.value
            ?: settings.lastWorkingNodeBaseUrl.takeIf { it.isNotBlank() }
            ?: NodeUrlBuilder.parse(settings.homeNodeAddressRaw)?.baseUrl()
    }
}
