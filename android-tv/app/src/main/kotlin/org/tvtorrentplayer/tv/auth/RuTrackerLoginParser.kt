package org.tvtorrentplayer.tv.auth

import org.jsoup.Jsoup
import java.net.URI

sealed class RuTrackerLoginPage {
    data class CaptchaPresent(val captcha: RuTrackerCaptcha) : RuTrackerLoginPage()
    data object Ready : RuTrackerLoginPage()
    data object Challenge : RuTrackerLoginPage()
    data object Unavailable : RuTrackerLoginPage()
}

sealed class RuTrackerLoginAttemptResult {
    data class Success(val username: String) : RuTrackerLoginAttemptResult()
    data class WrongCredentials(val captcha: RuTrackerCaptcha?) : RuTrackerLoginAttemptResult()
    data class CaptchaRequired(val captcha: RuTrackerCaptcha) : RuTrackerLoginAttemptResult()
    data class Failure(val reason: String) : RuTrackerLoginAttemptResult()
}

object RuTrackerLoginParser {

    private val wrongCredentials = listOf(
        "неверный пароль", "неверное имя пользователя или пароль",
        "неверный логин или пароль", "неверное имя или пароль",
    )

    fun parseLoginForm(html: String): RuTrackerLoginPage {
        parseCaptcha(html)?.let { return RuTrackerLoginPage.CaptchaPresent(it) }
        val doc = Jsoup.parse(html)
        if (doc.select("input[name=cap_sid], input[name^=cap_code_]").isNotEmpty()) {
            return RuTrackerLoginPage.Unavailable
        }
        return if (doc.selectFirst("input[name=login_username]") != null) RuTrackerLoginPage.Ready
        else RuTrackerLoginPage.Unavailable
    }

    fun interpretLoginResponse(html: String, hasSession: Boolean): RuTrackerLoginAttemptResult {
        if (hasSession) loggedInUsername(html)?.let { return RuTrackerLoginAttemptResult.Success(it) }
        val doc = Jsoup.parse(html)
        val text = doc.text()
        if (wrongCredentials.any { text.contains(it, ignoreCase = true) }) {
            return RuTrackerLoginAttemptResult.WrongCredentials(parseCaptcha(html))
        }
        parseCaptcha(html)?.let {
            return RuTrackerLoginAttemptResult.CaptchaRequired(it)
        }
        if (doc.select("#login-form, .login-form, input[name=login_username]").isNotEmpty()) {
            return RuTrackerLoginAttemptResult.Failure("login_form")
        }
        return RuTrackerLoginAttemptResult.Failure("unknown")
    }

    fun looksAuthRequired(html: String): Boolean {
        val doc = Jsoup.parse(html)
        if (doc.select("#logged-in-username").isNotEmpty()) return false
        return doc.select("#login-form, .login-form, input[name=login_username]").isNotEmpty()
    }

    fun parseCaptcha(html: String): RuTrackerCaptcha? {
        val doc = Jsoup.parse(html)
        val sid = doc.select("input[name=cap_sid]").attr("value")
        val code = doc.select("input[name^=cap_code_]").attr("name")
        val src = doc.select("img[src*=/captcha/]").attr("src")
        if (sid.isBlank() || code.isBlank() || src.isBlank()) return null
        val resolved = runCatching {
            URI("https://rutracker.org/forum/login.php").resolve(src).toString()
        }.getOrNull() ?: return null
        return RuTrackerCaptcha(sid, code, resolved)
    }

    fun loggedInUsername(html: String): String? {
        val doc = Jsoup.parse(html)
        val el = doc.selectFirst("#logged-in-username")
        return el?.text()?.trim()?.takeIf { it.isNotEmpty() }
    }
}
