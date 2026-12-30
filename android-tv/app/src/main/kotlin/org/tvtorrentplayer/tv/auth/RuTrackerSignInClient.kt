package org.tvtorrentplayer.tv.auth

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpFetch
import org.tvtorrentplayer.tv.vpn.looksLikeChallenge
import java.util.concurrent.TimeUnit

class RuTrackerSignInClient(
    private val baseUrl: String = RuTrackerHttpClient.DEFAULT_FORUM_BASE,
    client: OkHttpClient? = null,
) {
    private val client: OkHttpClient =
        client
            ?: OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .build()

    private val decoder = RuTrackerHttpClient(client = this.client)
    private val formCharset = java.nio.charset.Charset.forName("windows-1251")

    fun fetchCaptcha(url: String, cookieHeader: String, userAgent: String): ByteArray? {
        val builder = Request.Builder().url(url).get()
        val uri = builder.build().url
        if (!uri.isHttps || uri.host !in setOf("rutracker.org", "static.rutracker.cc", "captcha.rutracker.org") ||
            uri.port != 443 || !uri.encodedPath.contains("/captcha/")) return null
        if (userAgent.isNotBlank()) builder.header("User-Agent", userAgent)
        if (uri.host == "rutracker.org" && cookieHeader.isNotBlank()) builder.header("Cookie", cookieHeader)
        client.newCall(builder.build()).execute().use { response ->
            val data = response.body ?: return null
            if (!response.isSuccessful || data.contentLength() > 256_000) return null
            if (data.source().request(256_001)) return null
            return data.bytes()
        }
    }

    fun fetchLoginPage(cookieHeader: String = "", userAgent: String = "") =
        fetchPage("login.php", cookieHeader, userAgent)

    fun verify(cookieHeader: String, userAgent: String): Boolean {
        val fetch = fetchPage("index.php", cookieHeader, userAgent)
        return fetch.isSuccessful && !looksLikeChallenge(fetch.statusCode, fetch.body) &&
            RuTrackerLoginParser.loggedInUsername(fetch.body) != null
    }

    fun confirmLogin(
        response: RuTrackerHttpFetch,
        clearance: String,
        userAgent: String,
    ): RuTrackerLoginAttemptResult {
        if (looksLikeChallenge(response.statusCode, response.body)) return RuTrackerLoginAttemptResult.Failure("cloudflare")
        if (response.statusCode !in 200..399) return RuTrackerLoginAttemptResult.Failure("network")
        val token = RuTrackerSessionStore.parseBbSession(response.setCookieHeaders)
        val parsed = RuTrackerLoginParser.interpretLoginResponse(response.body, hasSession = token != null)
        if (token == null || parsed is RuTrackerLoginAttemptResult.WrongCredentials) return parsed

        if (response.statusCode < 300 && parsed !is RuTrackerLoginAttemptResult.Failure) return parsed
        val cookies = listOf("bb_session=$token", clearance).filter { it.isNotBlank() }.joinToString("; ")
        val check = fetchPage("index.php", cookies, userAgent)
        if (looksLikeChallenge(check.statusCode, check.body)) return RuTrackerLoginAttemptResult.Failure("cloudflare")
        if (!check.isSuccessful) return RuTrackerLoginAttemptResult.Failure("network")
        val name = RuTrackerLoginParser.loggedInUsername(check.body)
            ?: return (parsed as? RuTrackerLoginAttemptResult.CaptchaRequired)
                ?: RuTrackerLoginAttemptResult.Failure("unconfirmed")
        return RuTrackerLoginAttemptResult.Success(name)
    }

    private fun fetchPage(path: String, cookieHeader: String, userAgent: String): RuTrackerHttpFetch {
        val url = baseUrl.trimEnd('/') + "/" + path
        val builder = Request.Builder().url(url).get().header("Accept", "text/html,*/*")
        if (userAgent.isNotBlank()) builder.header("User-Agent", userAgent)
        if (cookieHeader.isNotBlank()) builder.header("Cookie", cookieHeader)
        client.newCall(builder.build()).execute().use { response ->
            val body = decoder.decodeHtmlBody(response.body)
            val cookies = response.headers("Set-Cookie")
            return RuTrackerHttpFetch(response.code, body, cookies)
        }
    }

    fun submitLogin(
        username: String,
        loginSecret: String,
        captcha: RuTrackerCaptcha?,
        captchaValue: String?,
        cookieHeader: String = "",
        userAgent: String = "",
    ): RuTrackerHttpFetch {
        val url = baseUrl.trimEnd('/') + "/login.php"
        require(formCharset.newEncoder().canEncode(username) && formCharset.newEncoder().canEncode(loginSecret))
        val form =
            FormBody.Builder(formCharset)
                .add("login_username", username)
                .add("login_password", loginSecret)
                .add("login", "Вход")
        if (captcha != null && !captchaValue.isNullOrBlank()) {
            form.add("cap_sid", captcha.sid)
            form.add(captcha.codeField, captchaValue)
        }
        val builder =
            Request.Builder()
                .url(url)
                .post(form.build())
                .header("Referer", url)
                .header("Accept", "text/html,*/*")
        if (userAgent.isNotBlank()) builder.header("User-Agent", userAgent)
        if (cookieHeader.isNotBlank()) builder.header("Cookie", cookieHeader)
        client.newCall(builder.build()).execute().use { response ->
            val body = decoder.decodeHtmlBody(response.body)
            val cookies = response.headers("Set-Cookie")
            return RuTrackerHttpFetch(response.code, body, cookies)
        }
    }
}
