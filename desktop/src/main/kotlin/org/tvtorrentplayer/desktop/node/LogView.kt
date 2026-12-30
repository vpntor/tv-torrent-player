package org.tvtorrentplayer.desktop.node

object LogView {
    private val blocked = Regex(
        "cookie|clearance|password|secret|authorization|bearer|api[-_]?key|\\bkey\\b",
        RegexOption.IGNORE_CASE,
    )

    fun visible(lines: List<String>): List<String> = lines.filter { line ->
        !blocked.containsMatchIn(line)
    }
}
