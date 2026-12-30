package org.tvtorrentplayer.tv.ui.search

enum class SearchInputLanguage {
    English,
    Russian,
}

sealed class SearchKey {
    data class Glyph(val value: String) : SearchKey()
    data object Backspace : SearchKey()
    data object Clear : SearchKey()
    data object Submit : SearchKey()
}

data class SearchFieldEdit(val text: String, val cursor: Int)

object SearchInputLanguageSwitch {

    fun toggle(current: SearchInputLanguage): SearchInputLanguage = when (current) {
        SearchInputLanguage.English -> SearchInputLanguage.Russian
        SearchInputLanguage.Russian -> SearchInputLanguage.English
    }

    fun code(language: SearchInputLanguage): String = when (language) {
        SearchInputLanguage.English -> "EN"
        SearchInputLanguage.Russian -> "RU"
    }

    fun letterRows(language: SearchInputLanguage): List<List<String>> = when (language) {
        SearchInputLanguage.English -> listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
        )
        SearchInputLanguage.Russian -> listOf(
            listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ъ"),
            listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
            listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ё"),
        )
    }

    fun digits(): List<String> = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    fun apply(
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
        key: SearchKey,
    ): SearchFieldEdit? {
        val from = selectionStart.coerceIn(0, text.length)
        val to = selectionEnd.coerceIn(0, text.length)
        val start = minOf(from, to)
        val end = maxOf(from, to)
        return when (key) {
            SearchKey.Submit -> null
            SearchKey.Clear -> SearchFieldEdit("", 0)
            SearchKey.Backspace -> when {
                start != end -> SearchFieldEdit(text.removeRange(start, end), start)
                text.isEmpty() -> SearchFieldEdit("", 0)

                start == 0 -> SearchFieldEdit(text.dropLast(1), text.length - 1)
                else -> SearchFieldEdit(text.removeRange(start - 1, start), start - 1)
            }
            is SearchKey.Glyph -> {

                val parkedAtStart = start == 0 && end == 0 && text.isNotEmpty()
                val insertAt = if (parkedAtStart) text.length else start
                val replaceEnd = if (parkedAtStart) text.length else end
                val next = text.substring(0, insertAt) + key.value + text.substring(replaceEnd)
                SearchFieldEdit(next, insertAt + key.value.length)
            }
        }
    }
}
