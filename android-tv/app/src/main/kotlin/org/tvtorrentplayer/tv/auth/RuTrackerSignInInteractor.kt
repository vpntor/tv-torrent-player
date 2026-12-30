package org.tvtorrentplayer.tv.auth

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.tvtorrentplayer.tv.data.SettingsRepository
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import java.util.concurrent.TimeUnit

class RuTrackerSignInInteractor(
    private val signInClient: RuTrackerSignInClient,
    private val sessionStore: RuTrackerSessionStore,
    private val headersProvider: RuTrackerAuthHeadersProvider,
    private val settingsRepository: SettingsRepository? = null,
    private val appContext: Context? = null,
) {

    private suspend fun loginHeaders(): org.tvtorrentplayer.tv.rutracker.RuTrackerRequestHeaders {
        val hdr = headersProvider.buildHeaders()
        return hdr.copy(cookie = hdr.cookie.split("; ").filter { it.startsWith("cf_clearance=") }.joinToString("; "))
    }

    suspend fun captchaImage(captcha: RuTrackerCaptcha): ByteArray? = withContext(Dispatchers.IO) {
        val hdr = loginHeaders()
        clientForCurrentSettings().fetchCaptcha(captcha.imageUrl, hdr.cookie, hdr.userAgent)
    }

    suspend fun loadLoginPage(): RuTrackerLoginPage {
        val hdr = loginHeaders()
        val client = clientForCurrentSettings()
        val fetch = withContext(Dispatchers.IO) {
            client.fetchLoginPage(hdr.cookie, hdr.userAgent)
        }
        if (org.tvtorrentplayer.tv.vpn.looksLikeChallenge(fetch.statusCode, fetch.body)) return RuTrackerLoginPage.Challenge
        if (!fetch.isSuccessful) return RuTrackerLoginPage.Unavailable
        return RuTrackerLoginParser.parseLoginForm(fetch.body)
    }

    suspend fun signIn(
        username: String,
        loginSecret: String,
        captcha: RuTrackerCaptcha?,
        captchaValue: String?,
    ): RuTrackerLoginAttemptResult {
        val charset = java.nio.charset.Charset.forName("windows-1251")
        if (!charset.newEncoder().canEncode(username) || !charset.newEncoder().canEncode(loginSecret)) {
            return RuTrackerLoginAttemptResult.Failure("encoding")
        }
        val hdr = loginHeaders()
        val client = clientForCurrentSettings()
        val fetch = withContext(Dispatchers.IO) {
            client.submitLogin(
                username = username,
                loginSecret = loginSecret,
                captcha = captcha,
                captchaValue = captchaValue,
                cookieHeader = hdr.cookie,
                userAgent = hdr.userAgent,
            )
        }
        val result = withContext(Dispatchers.IO) { client.confirmLogin(fetch, hdr.cookie, hdr.userAgent) }
        if (result is RuTrackerLoginAttemptResult.Success) {
            sessionStore.saveFromSetCookieHeaders(fetch.setCookieHeaders)
        }
        return result
    }

    suspend fun acceptBrowserSession(token: String, clearance: String?, userAgent: String): Boolean =
        withContext(Dispatchers.IO) {
            if (token.isBlank() || token.equals("deleted", true)) return@withContext false
            val cookie = "bb_session=$token" + if (clearance.isNullOrBlank()) "" else "; cf_clearance=$clearance"
            if (!clientForCurrentSettings().verify(cookie, userAgent)) return@withContext false
            sessionStore.saveToken(token, Long.MAX_VALUE)
            true
        }

    private suspend fun clientForCurrentSettings(): RuTrackerSignInClient {
        val settings = settingsRepository?.settings?.first()
        val ctx = appContext
        if (settings == null || ctx == null) {
            return signInClient
        }
        val base =
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .build()
        val wrapped =
            OfficialRuTrackerProxy.maybeWrapClient(
                base,
                officialProxyEnabled = settings.officialProxyEnabled,
                systemVpnActive = OfficialRuTrackerProxy.systemVpnActive(ctx),
                appContext = ctx,
            )
        return RuTrackerSignInClient(client = wrapped)
    }
}
