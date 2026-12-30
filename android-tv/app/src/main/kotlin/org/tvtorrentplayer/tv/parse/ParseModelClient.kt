package org.tvtorrentplayer.tv.parse

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ParseModelClient(
    private val http: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val filmJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun complete(provider: ParseModelProvider, settings: ModelCall, prompt: String): String {
        return when (provider) {
            ParseModelProvider.OFF,
            ParseModelProvider.CURSOR_SDK,
            -> error("this client only calls OpenAI-compatible and Gemini endpoints")
            ParseModelProvider.OPENAI_COMPATIBLE -> completeOpenAi(settings, prompt)
            ParseModelProvider.GEMINI -> completeGemini(settings, prompt)
        }
    }

    fun parseFilmRows(text: String): List<LlmFilmRow> {
        if (text.isBlank()) return emptyList()
        return try {
            val sliced = runCatching { ParseJson.extractObject(text) }.getOrNull()
            if (sliced != null) {
                val parsed = runCatching { readRows(filmJson.parseToJsonElement(sliced)) }.getOrNull()
                if (parsed != null) return parsed
            }
            rowsFromBalancedObjects(text)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun rowsFromBalancedObjects(text: String): List<LlmFilmRow> {
        var index = 0
        while (index < text.length) {
            if (text[index] != '{') {
                index++
                continue
            }
            val end = balancedObjectEnd(text, index) ?: return emptyList()
            val parsed = runCatching { readRows(filmJson.parseToJsonElement(text.substring(index, end))) }.getOrNull()
            if (parsed != null && parsed.isNotEmpty()) return parsed
            index = end
        }
        return emptyList()
    }

    private fun balancedObjectEnd(text: String, start: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i + 1
                }
            }
        }
        return null
    }

    private fun readRows(element: JsonElement): List<LlmFilmRow> {
        val obj = element as? JsonObject ?: return emptyList()
        return when (val rows = obj["rows"]) {
            is JsonArray -> rows.mapNotNull { rowFrom(it) }
            is JsonObject -> listOfNotNull(rowFrom(rows))
            else -> {
                if ((rows == null || rows is JsonNull) && ("film_key" in obj || "url" in obj)) {
                    listOfNotNull(rowFrom(obj))
                } else {
                    emptyList()
                }
            }
        }
    }

    private fun rowFrom(element: JsonElement): LlmFilmRow? {
        val obj = element as? JsonObject ?: return null
        val confidence = confidenceOrLow(obj["confidence"])
        val body = JsonObject(obj.filterKeys { it != "confidence" })
        val wire = try {
            filmJson.decodeFromJsonElement(LlmFilmWire.serializer(), body)
        } catch (_: Exception) {
            return null
        }
        return LlmFilmRow(
            url = wire.url,
            filmKey = wire.filmKey,
            titles = wire.titles,
            year = wire.year,
            confidence = confidence,
        )
    }

    private fun confidenceOrLow(node: JsonElement?): Double {
        val number = (node as? JsonPrimitive)?.doubleOrNull ?: return 0.0
        return if (number.isFinite()) number else 0.0
    }

    private fun completeOpenAi(settings: ModelCall, prompt: String): String {
        val auth = ParseModelRequest.openAiAuthorization(settings.openAiBaseUrl, settings.openAiApiKey)
        if (auth is OpenAiAuth.KeyRequired) error("openai key required")
        val body = ParseModelRequest.openAiBodyForHost(settings.openAiBaseUrl, settings.openAiModel, prompt)
        val request = Request.Builder()
            .url(ParseModelRequest.openAiChatUrl(settings.openAiBaseUrl))
            .post(body.toRequestBody(JSON))
        if (auth is OpenAiAuth.Bearer) {
            request.header("Authorization", "Bearer ${auth.token}")
        }
        val text = execute(request.build())
        val env = json.decodeFromString(OpenAiEnvelope.serializer(), text)
        return env.choices.firstOrNull()?.message?.content.orEmpty().ifBlank { error("empty model reply") }
    }

    private fun completeGemini(settings: ModelCall, prompt: String): String {
        val key = settings.geminiApiKey.trim()
        if (key.isEmpty()) error("gemini key required")
        val url = ParseModelRequest.geminiUrl(settings.geminiModelId, key)
        val body = ParseModelRequest.geminiBody(prompt)
        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON))
            .build()
        val text = execute(request)
        val env = json.decodeFromString(GeminiEnvelope.serializer(), text)
        val reply = env.candidates.firstOrNull()?.content?.parts?.firstOrNull()?.text.orEmpty()
        return reply.ifBlank { error("empty model reply") }
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                diagnostic { Log.w(TAG, "model HTTP ${response.code}") }
                error("model HTTP ${response.code}")
            }
            return body
        }
    }

    data class ModelCall(
        val openAiBaseUrl: String,
        val openAiApiKey: String,
        val openAiModel: String,
        val geminiApiKey: String,
        val geminiModelId: String,
    )

    @Serializable
    private data class LlmFilmWire(
        val url: String = "",
        @SerialName("film_key") val filmKey: String = "",
        val titles: List<String> = emptyList(),
        val year: Int? = null,
        val confidence: Double = 0.0,
    )

    @Serializable
    private data class OpenAiEnvelope(val choices: List<OpenAiChoice> = emptyList())

    @Serializable
    private data class OpenAiChoice(val message: OpenAiMessage? = null)

    @Serializable
    private data class OpenAiMessage(val content: String? = null)

    @Serializable
    private data class GeminiEnvelope(val candidates: List<GeminiCandidate> = emptyList())

    @Serializable
    private data class GeminiCandidate(val content: GeminiContent? = null)

    @Serializable
    private data class GeminiContent(val parts: List<GeminiPart> = emptyList())

    @Serializable
    private data class GeminiPart(val text: String? = null)

    companion object {
        private const val TAG = "ParseModel"
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(45, TimeUnit.SECONDS)
                .callTimeout(50, TimeUnit.SECONDS)
                .build()
    }
}
