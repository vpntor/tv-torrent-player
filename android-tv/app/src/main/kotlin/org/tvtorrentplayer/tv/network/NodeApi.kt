package org.tvtorrentplayer.tv.network

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class NodeApi(
    private val healthClient: OkHttpClient = clientHealth(),
    private val searchClient: OkHttpClient = clientSearch(),
    private val parseSearchClient: OkHttpClient = clientParseSearch(),
    private val normalizeClient: OkHttpClient = clientNormalize(),
    private val magnetClient: OkHttpClient = clientMagnet(),
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {
    suspend fun modelKeys(baseUrl: String): ModelKeysResponse? = withContext(Dispatchers.IO) {
        val url = baseUrl.trimEnd('/') + "/model-keys"
        val request = Request.Builder().url(url).get().build()
        try {
            healthClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    diagnostic { Log.w(TAG, "GET /model-keys status=${response.code}") }
                    return@withContext null
                }
                val body = response.body?.string() ?: return@withContext null
                json.decodeFromString(ModelKeysResponse.serializer(), body)
            }
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "GET /model-keys failed: ${e.javaClass.simpleName}") }
            null
        }
    }

    suspend fun health(baseUrl: String): NodeResult = withContext(Dispatchers.IO) {
        val url = baseUrl.trimEnd('/') + "/health"
        val request = Request.Builder().url(url).get().build()
        try {
            healthClient.newCall(request).execute().use { response ->
                val apiVersion = response.header("X-API-Version")
                if (apiVersion != "1") {
                    diagnostic { Log.w(TAG, "Unexpected or missing X-API-Version: $apiVersion") }
                }
                if (!response.isSuccessful) {
                    return@withContext NodeResult.Unreachable
                }
                val body = response.body?.string() ?: return@withContext NodeResult.Unreachable
                val health = try {
                    json.decodeFromString(HealthResponse.serializer(), body)
                } catch (e: Exception) {
                    diagnostic { Log.w(TAG, "Failed to parse /health", e) }
                    return@withContext NodeResult.Unreachable
                }
                diagnostic { Log.i(TAG, "GET /health ok ${baseUrl.trimEnd('/')} status=${health.status}") }
                NodeResult.Success(health, baseUrl.trimEnd('/'))
            }
        } catch (e: IOException) {
            diagnostic { Log.w(TAG, "Health check failed: ${e.javaClass.simpleName}") }
            NodeResult.Unreachable
        }
    }

    suspend fun search(baseUrl: String, query: String, page: Int): ApiCallResult<SearchResponse> =
        withContext(Dispatchers.IO) {
            postJson(
                client = searchClient,
                baseUrl = baseUrl,
                path = "/search",
                bodyJson = json.encodeToString(SearchRequest(query = query, page = page)),
            ) { body ->
                json.decodeFromString(SearchResponse.serializer(), body)
            }
        }

    suspend fun magnet(
        baseUrl: String,
        url: String,
        includeTorrent: Boolean = false,
    ): ApiCallResult<MagnetResponse> = withContext(Dispatchers.IO) {
        postJson(
            client = magnetClient,
            baseUrl = baseUrl,
            path = "/magnet",
            bodyJson = json.encodeToString(MagnetRequest(url = url, includeTorrent = includeTorrent)),
        ) { body ->
            json.decodeFromString(MagnetResponse.serializer(), body)
        }
    }

    suspend fun parseSearch(
        baseUrl: String,
        query: String,
        results: List<ParseSearchResultInput>,
        forceRefresh: Boolean = false,
        longTimeout: Boolean = false,
    ): ApiCallResult<ParseSearchResponse> = withContext(Dispatchers.IO) {
        postJson(
            client = if (longTimeout) normalizeClient else parseSearchClient,
            baseUrl = baseUrl,
            path = "/parse-search",
            bodyJson = json.encodeToString(
                ParseSearchRequest(query = query, results = results, forceRefresh = forceRefresh),
            ),
        ) { body ->
            json.decodeFromString(ParseSearchResponse.serializer(), body)
        }
    }

    suspend fun normalize(
        baseUrl: String,
        urls: List<String>,
        forceRefresh: Boolean,
    ): ApiCallResult<NormalizeResponse> = withContext(Dispatchers.IO) {
        postJson(
            client = normalizeClient,
            baseUrl = baseUrl,
            path = "/normalize",
            bodyJson = json.encodeToString(NormalizeRequest(urls = urls, forceRefresh = forceRefresh)),
        ) { body ->
            json.decodeFromString(NormalizeResponse.serializer(), body)
        }
    }

    private inline fun <T> postJson(
        client: OkHttpClient,
        baseUrl: String,
        path: String,
        bodyJson: String,
        parse: (String) -> T,
    ): ApiCallResult<T> {
        val url = baseUrl.trimEnd('/') + path
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(mediaType))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val failure = parseError(body) ?: ApiFailure.ParseError
                    ApiCallResult.Err(failure)
                } else {
                    ApiCallResult.Ok(parse(body))
                }
            }
        } catch (_: IOException) {
            ApiCallResult.Err(ApiFailure.Unreachable)
        } catch (e: Exception) {
            diagnostic { Log.w(TAG, "Parse error: ${e.javaClass.simpleName}") }
            ApiCallResult.Err(ApiFailure.ParseError)
        }
    }

    private fun parseError(body: String): ApiFailure? {
        if (body.isBlank()) return ApiFailure.Unreachable
        return try {
            val env = json.decodeFromString(ErrorEnvelope.serializer(), body)
            ApiFailure.Known(env.error)
        } catch (_: Exception) {
            ApiFailure.ParseError
        }
    }

    companion object {
        private const val TAG = "NodeApi"

        fun defaultClient(): OkHttpClient = clientHealth()

        fun clientHealth(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .build()

        fun clientSearch(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .build()

        fun clientParseSearch(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()

        fun clientNormalize(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(110, TimeUnit.SECONDS)
                .writeTimeout(110, TimeUnit.SECONDS)
                .callTimeout(110, TimeUnit.SECONDS)
                .build()

        fun clientMagnet(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
    }
}

@Serializable
data class ModelKeysResponse(
    @SerialName("gemini_api_key") val geminiApiKey: String = "",
    @SerialName("openai_api_key") val openAiApiKey: String = "",
    @SerialName("openai_base_url") val openAiBaseUrl: String = "",
)
