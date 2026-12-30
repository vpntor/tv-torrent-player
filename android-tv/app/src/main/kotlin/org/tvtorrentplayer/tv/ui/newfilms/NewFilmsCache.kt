package org.tvtorrentplayer.tv.ui.newfilms

import java.io.File

class NewFilmsCache(private val root: File) {

    data class Snapshot(
        val forumId: String,
        val html: String,
        val fetchedAtMs: Long,

        val singleYear: Boolean = true,
    )

    data class Meta(
        val forumId: String,
        val fetchedAtMs: Long,
        val singleYear: Boolean,
    )

    fun readMeta(year: Int): Meta? {
        if (year !in 1900..2100) return null
        val metaFile = File(root, "$year.meta")
        if (!metaFile.isFile) return null
        val lines = metaFile.readLines()
        if (lines.size < 2) return null
        val forumId = lines[0].trim()
        val fetchedAt = lines[1].trim().toLongOrNull() ?: return null
        if (forumId.isEmpty() || !forumId.all { it.isDigit() }) return null
        val singleYear = lines.getOrNull(2)?.trim() != "range"
        return Meta(forumId, fetchedAt, singleYear)
    }

    fun read(year: Int): Snapshot? {
        val meta = readMeta(year) ?: return null
        val htmlFile = File(root, "$year.html")
        if (!htmlFile.isFile) return null
        val html = htmlFile.readText()
        if (html.isBlank()) return null
        return Snapshot(meta.forumId, html, meta.fetchedAtMs, meta.singleYear)
    }

    fun readParsed(year: Int, fetchedAtMs: Long): String? {
        if (year !in 1900..2100 || fetchedAtMs <= 0L) return null
        val file = File(root, "$year.list")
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

    fun writeParsed(year: Int, fetchedAtMs: Long, body: String) {
        if (year !in 1900..2100 || fetchedAtMs <= 0L || body.isBlank()) return
        root.mkdirs()
        val dest = File(root, "$year.list")
        val tmp = File(root, "$year.list.tmp")
        val text = "$fetchedAtMs\n$body"
        tmp.writeText(text)
        if (!tmp.renameTo(dest)) {
            dest.writeText(text)
            tmp.delete()
        }
    }

    fun write(year: Int, forumId: String, html: String, fetchedAtMs: Long, singleYear: Boolean = true) {
        if (year !in 1900..2100 || forumId.isEmpty() || !forumId.all { it.isDigit() } || html.isBlank()) return
        root.mkdirs()
        val htmlFile = File(root, "$year.html")
        val metaFile = File(root, "$year.meta")
        val htmlTmp = File(root, "$year.html.tmp")
        val metaTmp = File(root, "$year.meta.tmp")
        htmlTmp.writeText(html)
        val kind = if (singleYear) "single" else "range"
        metaTmp.writeText("$forumId\n$fetchedAtMs\n$kind\n")
        if (!htmlTmp.renameTo(htmlFile)) {
            htmlFile.writeText(html)
            htmlTmp.delete()
        }
        if (!metaTmp.renameTo(metaFile)) {
            metaFile.writeText("$forumId\n$fetchedAtMs\n$kind\n")
            metaTmp.delete()
        }
    }
}

object NewFilmsFreshness {
    const val LISTING_MS: Long = 30L * 60L * 1000L

    fun needsNetwork(fetchedAtMs: Long, nowMs: Long): Boolean {
        if (fetchedAtMs <= 0L) return true
        return nowMs - fetchedAtMs >= LISTING_MS
    }
}
