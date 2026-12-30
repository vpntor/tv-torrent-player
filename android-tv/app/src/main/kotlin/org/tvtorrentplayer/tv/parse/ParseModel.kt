package org.tvtorrentplayer.tv.parse

import java.net.URI

enum class ParseModelProvider {
    OFF,
    CURSOR_SDK,
    OPENAI_COMPATIBLE,
    GEMINI,
    ;

    companion object {
        fun fromStored(raw: String?): ParseModelProvider =
            entries.firstOrNull { it.name == raw } ?: OFF
    }
}

enum class GeminiAlias(val modelId: String) {
    FLASH_LITE_35("gemini-3.5-flash-lite"),
    PRO_LATEST("gemini-pro-latest"),
    FLASH_LATEST("gemini-flash-latest"),
    FLASH_LITE_LATEST("gemini-flash-lite-latest"),
    ;

    companion object {
        val DEFAULT = FLASH_LITE_35

        fun fromModelId(raw: String?): GeminiAlias =
            entries.firstOrNull { it.modelId == raw } ?: DEFAULT
    }
}

sealed class OpenAiAuth {
    data object Omit : OpenAiAuth()
    data object KeyRequired : OpenAiAuth()
    data class Bearer(val token: String) : OpenAiAuth()
}

object ParseModelRequest {
    const val OPENAI_OFFICIAL_HOST = "api.openai.com"
    const val DEFAULT_OPENAI_BASE = "https://api.openai.com/v1"
    const val GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"

    fun openAiAuthorization(baseUrl: String, apiKey: String): OpenAiAuth {
        val key = apiKey.trim()
        val host = runCatching { URI(baseUrl.trim()).host }.getOrNull()?.lowercase().orEmpty()
        if (key.isEmpty()) {
            return if (host == OPENAI_OFFICIAL_HOST) OpenAiAuth.KeyRequired else OpenAiAuth.Omit
        }
        return OpenAiAuth.Bearer(key)
    }

    fun openAiChatUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    fun openAiBodyForHost(baseUrl: String, model: String?, prompt: String): String {
        val host = runCatching { URI(baseUrl.trim()).host }.getOrNull()?.lowercase().orEmpty()
        val explicit = model?.trim().orEmpty()
        val chosen = when {
            explicit.isNotEmpty() -> explicit
            host == OPENAI_OFFICIAL_HOST -> "gpt-4o-mini"
            else -> ""
        }
        return buildString {
            append('{')
            if (chosen.isNotEmpty()) {
                append(""""model":""")
                append(jsonString(chosen))
                append(',')
            }
            append(""""messages":[{"role":"user","content":""")
            append(jsonString(prompt))
            append("}],")
            append(""""temperature":0""")
            if (host == OPENAI_OFFICIAL_HOST) {
                append(""","response_format":{"type":"json_object"}""")
            }
            append('}')
        }
    }

    fun geminiUrl(modelId: String, apiKey: String): String {
        val id = GeminiAlias.fromModelId(modelId).modelId
        return "$GEMINI_ENDPOINT/$id:generateContent?key=${apiKey.trim()}"
    }

    fun geminiBody(prompt: String): String =
        buildString {
            append("""{"contents":[{"parts":[{"text":""")
            append(jsonString(prompt))
            append("""}]}],"generationConfig":{"temperature":0,"responseMimeType":"application/json"}}""")
        }

    fun jsonString(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) out.append("\\u%04x".format(ch.code)) else out.append(ch)
            }
        }
        out.append('"')
        return out.toString()
    }
}
