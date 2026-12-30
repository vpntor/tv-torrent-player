package tvtp.node.cache

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.NodeConfig
import java.nio.file.Files
import java.security.MessageDigest
class RecordCache(private val config: NodeConfig) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun loadRecord(url: String, promptVersion: String): JsonElement? {
        val path = cachePath(url, promptVersion)
        if (!Files.isRegularFile(path)) return null
        return runCatching {
            val root = json.parseToJsonElement(Files.readString(path))
            if (root !is JsonObject) return null
            if (!root.containsKey("url")) return null

            val record = root["record"] as? JsonObject ?: root
            val pv = record["prompt_version"]?.jsonPrimitive?.content
                ?: root["prompt_version"]?.jsonPrimitive?.content
            if (pv != null && pv != promptVersion) return null
            record
        }.getOrNull()
    }

    fun countRecords(): Int {
        val dir = config.cacheDir
        if (!Files.isDirectory(dir)) return 0
        return Files.list(dir).use { stream -> stream.filter { it.toString().endsWith(".json") }.count().toInt() }
    }

    private fun cachePath(url: String, promptVersion: String) =
        config.cacheDir.resolve("${sha256("$url|$promptVersion")}.json")

    private fun sha256(text: String): String {
        val dig = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return dig.joinToString("") { "%02x".format(it) }
    }
}
