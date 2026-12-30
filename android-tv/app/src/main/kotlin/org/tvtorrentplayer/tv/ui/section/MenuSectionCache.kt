package org.tvtorrentplayer.tv.ui.section

import java.io.File

class MenuSectionCache(private val root: File) {

    data class Snapshot(
        val forumIds: String,
        val html: String,
        val fetchedAtMs: Long,
    )

    data class Meta(
        val forumIds: String,
        val fetchedAtMs: Long,
    )

    fun readMeta(key: String): Meta? {
        if (!safeKey(key)) return null
        val metaFile = File(root, "$key.meta")
        if (!metaFile.isFile) return null
        val lines = metaFile.readLines()
        if (lines.size < 2) return null
        val forumIds = lines[0].trim()
        val fetchedAt = lines[1].trim().toLongOrNull() ?: return null
        if (!forumIdsOk(forumIds)) return null
        return Meta(forumIds, fetchedAt)
    }

    fun read(key: String): Snapshot? {
        val meta = readMeta(key) ?: return null
        val htmlFile = File(root, "$key.html")
        if (!htmlFile.isFile) return null
        val html = htmlFile.readText()
        if (html.isBlank()) return null
        return Snapshot(meta.forumIds, html, meta.fetchedAtMs)
    }

    fun readParsed(key: String, fetchedAtMs: Long): String? {
        if (!safeKey(key) || fetchedAtMs <= 0L) return null
        val file = File(root, "$key.list")
        if (!file.isFile) return null
        val text = file.readText()
        val split = text.indexOf('\n')
        if (split <= 0) return null
        val stamp = text.substring(0, split).trim().toLongOrNull() ?: return null
        if (stamp != fetchedAtMs) return null
        val body = text.substring(split + 1)
        if (body.isBlank()) return null
        return body
    }

    fun writeParsed(key: String, fetchedAtMs: Long, body: String) {
        if (!safeKey(key) || fetchedAtMs <= 0L || body.isBlank()) return
        root.mkdirs()
        val dest = File(root, "$key.list")
        val tmp = File(root, "$key.list.tmp")
        val text = "$fetchedAtMs\n$body"
        tmp.writeText(text)
        if (!tmp.renameTo(dest)) {
            dest.writeText(text)
            tmp.delete()
        }
    }

    fun write(key: String, forumIds: String, html: String, fetchedAtMs: Long) {
        if (!safeKey(key) || !forumIdsOk(forumIds) || html.isBlank() || fetchedAtMs <= 0L) return
        root.mkdirs()
        val htmlFile = File(root, "$key.html")
        val metaFile = File(root, "$key.meta")
        val htmlTmp = File(root, "$key.html.tmp")
        val metaTmp = File(root, "$key.meta.tmp")
        htmlTmp.writeText(html)
        metaTmp.writeText("$forumIds\n$fetchedAtMs\n")
        if (!htmlTmp.renameTo(htmlFile)) {
            htmlFile.writeText(html)
            htmlTmp.delete()
        }
        if (!metaTmp.renameTo(metaFile)) {
            metaFile.writeText("$forumIds\n$fetchedAtMs\n")
            metaTmp.delete()
        }
    }

    private fun safeKey(key: String): Boolean = key.matches(KEY)

    private fun forumIdsOk(forumIds: String): Boolean {
        if (forumIds.isEmpty()) return false
        return forumIds.split(',').all { id -> id.isNotEmpty() && id.all { it.isDigit() } }
    }

    private companion object {
        val KEY: Regex = Regex("[a-z0-9_]+")
    }
}
