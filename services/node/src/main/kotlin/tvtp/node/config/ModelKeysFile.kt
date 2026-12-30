package tvtp.node.config

import java.nio.file.Files
import java.nio.file.Path

data class ModelKeys(
    val geminiApiKey: String = "",
    val openAiApiKey: String = "",
    val openAiBaseUrl: String = "",
)

object ModelKeysFile {
    fun read(path: Path): ModelKeys {
        if (!Files.isRegularFile(path)) return ModelKeys()
        val values = LinkedHashMap<String, String>()
        for (line in Files.readAllLines(path)) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) continue
            val name = trimmed.substringBefore("=").trim()
            val value = trimmed.substringAfter("=").trim().trim('"').trim('\'')
            if (name.isNotEmpty()) values[name] = value
        }
        return ModelKeys(
            geminiApiKey = values["GEMINI_API_KEY"].orEmpty(),
            openAiApiKey = values["OPENAI_API_KEY"].orEmpty(),
            openAiBaseUrl = values["OPENAI_BASE_URL"].orEmpty(),
        )
    }
}
