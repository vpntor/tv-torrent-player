package org.tvtorrentplayer.tv.ui

object UiLanguageTags {
    const val ENGLISH = "en"
    const val RUSSIAN = "ru"
    const val UKRAINIAN = "uk"

    val choices: List<String> = listOf(ENGLISH, RUSSIAN, UKRAINIAN)

    fun normalize(tag: String?): String {
        val primary = tag?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
        return when (primary) {
            RUSSIAN, "rus" -> RUSSIAN
            UKRAINIAN, "ukr" -> UKRAINIAN
            else -> ENGLISH
        }
    }
}
