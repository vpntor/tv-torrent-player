package org.tvtorrentplayer.tv.trailer

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object TmdbTrailerHttp {
    private val client = OkHttpClient.Builder()
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun fetch(url: String): String = runCatching {
        client.newCall(
            Request.Builder().url(url).header("Accept", "application/json").build(),
        ).execute().use { response ->
            response.body?.string().orEmpty()
        }
    }.getOrDefault("")
}
