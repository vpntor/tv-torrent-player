package org.tvtorrentplayer.tv.data.bookmarks

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

class BookmarkStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): List<Bookmark> {
        if (!file.isFile) return emptyList()
        return try {
            json.decodeFromString(ListSerializer(Bookmark.serializer()), file.readText())
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun write(items: List<Bookmark>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(Bookmark.serializer()), items))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }
}
