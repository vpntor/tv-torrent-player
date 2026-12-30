package tvtp.node.session

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.NodeConfig
import java.nio.file.Files

class SessionHeaders(private val config: NodeConfig) {
    private val json = Json { ignoreUnknownKeys = true }

    fun rutrackerCookieToken(): String? {
        val merged = mergedCookieHeader() ?: return null
        return merged.ifBlank { null }
    }

    fun userAgent(): String? {
        val cf = loadCfSession() ?: return null
        return cf.userAgent
    }

    fun mergedCookieHeader(): String? {
        val cf = loadCfSession()
        val rt = loadRtSession()
        val parts = mutableListOf<String>()
        cf?.cookies?.let { parts.add(cookieHeaderFromList(it)) }
        rt?.cookieHeader?.let { if (it.isNotBlank()) parts.add(it) }
        rt?.extraCookies?.forEach { ec ->
            val n = ec.name
            val v = ec.value
            if (!n.isNullOrBlank() && v != null) parts.add("$n=$v")
        }
        val merged = mergeCookieParts(parts)
        return merged.ifBlank { null }
    }

    fun rutrackerLoggedInAs(): String? = loadRtSession()?.loggedInAs

    fun hasCfSession(): Boolean = loadCfSession() != null

    fun hasRtSession(): Boolean = loadRtSession() != null

    private fun loadCfSession(): CfSession? {
        val path = config.vpnDir.resolve("cf_clearance")
        if (!Files.isRegularFile(path)) return null
        return runCatching {
            val root = json.parseToJsonElement(Files.readString(path)).jsonObject
            val ua = root["user_agent"]?.jsonPrimitive?.contentOrNull ?: return null
            val cookies = root["cookies"]?.jsonArray?.mapNotNull(::parseCookieEntry).orEmpty()
            if (cookies.isEmpty()) return null
            CfSession(ua, cookies)
        }.getOrNull()
    }

    private fun loadRtSession(): RtSession? {
        val path = config.vpnDir.resolve("rutracker_session")
        if (!Files.isRegularFile(path)) return null
        return runCatching {
            val root = json.parseToJsonElement(Files.readString(path)).jsonObject
            val cookie = root["cookie_header"]?.jsonPrimitive?.contentOrNull ?: return null
            val loggedIn = root["logged_in_as"]?.jsonPrimitive?.contentOrNull ?: return null
            val extras = root["extra_cookies"]?.jsonArray?.mapNotNull { el ->
                val o = el.jsonObject
                val n = o["name"]?.jsonPrimitive?.contentOrNull
                val v = o["value"]?.jsonPrimitive?.contentOrNull
                if (n.isNullOrBlank() || v == null) null else ExtraCookie(n, v)
            }.orEmpty()
            RtSession(cookie, loggedIn, extras)
        }.getOrNull()
    }

    private fun parseCookieEntry(el: JsonElement): CookieEntry? {
        val o = el.jsonObject
        val n = o["name"]?.jsonPrimitive?.contentOrNull
        val v = o["value"]?.jsonPrimitive?.contentOrNull
        if (n.isNullOrBlank() || v == null) return null
        return CookieEntry(n, v)
    }

    private fun cookieHeaderFromList(cookies: List<CookieEntry>): String =
        cookies.joinToString("; ") { "${it.name}=${it.value}" }

    private fun mergeCookieParts(parts: List<String>): String {
        val seen = linkedMapOf<String, String>()
        for (seg in parts) {
            for (part in seg.split(";")) {
                val p = part.trim()
                if (p.isEmpty() || "=" !in p) continue
                val (name, value) = p.split("=", limit = 2)
                val n = name.trim()
                if (n.isNotEmpty()) seen[n] = value.trim()
            }
        }
        return seen.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private data class CfSession(val userAgent: String, val cookies: List<CookieEntry>)
    private data class RtSession(val cookieHeader: String, val loggedInAs: String, val extraCookies: List<ExtraCookie>)
    private data class CookieEntry(val name: String, val value: String)
    private data class ExtraCookie(val name: String, val value: String)
}
