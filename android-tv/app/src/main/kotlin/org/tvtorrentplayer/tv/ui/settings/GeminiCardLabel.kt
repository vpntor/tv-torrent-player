package org.tvtorrentplayer.tv.ui.settings

object GeminiCardLabel {

    fun line(title: String, modelId: String): String {
        if (modelId.isBlank()) return title
        return "$title · $modelId"
    }
}
