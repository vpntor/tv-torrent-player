package org.tvtorrentplayer.desktop.settings

import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readText

class SettingsStore(private val file: Path) {
    fun load(): NodeDesktopSettings {
        if (!Files.isRegularFile(file)) return NodeDesktopSettings()
        return try {
            json.decodeFromString(NodeDesktopSettings.serializer(), file.readText())
        } catch (_: Exception) {
            NodeDesktopSettings()
        }
    }

    fun save(settings: NodeDesktopSettings) {
        Files.createDirectories(file.parent)
        Files.writeString(file, json.encodeToString(NodeDesktopSettings.serializer(), settings))
    }

    private companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }
    }
}
