package org.tvtorrentplayer.tv.playback.tracks

object Iso639 {

    private val threeToOne = mapOf(
        "rus" to "ru", "eng" to "en", "ukr" to "uk", "deu" to "de", "ger" to "de",
        "fra" to "fr", "fre" to "fr", "spa" to "es", "ita" to "it", "jpn" to "ja",
        "kor" to "ko", "zho" to "zh", "chi" to "zh",
    )

    fun toIso6391(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val norm = tag.lowercase().trim()
        if (norm == "und" || norm == "undefined") return null
        if (norm.length == 2) return norm
        threeToOne[norm]?.let { return it }
        val primary = norm.substringBefore('-').substringBefore('_')
        if (primary.length == 2) return primary
        return threeToOne[primary]
    }

    fun languagesMatch(preferred: String, trackTag: String?): Boolean {
        val want = toIso6391(preferred) ?: return false
        val track = toIso6391(trackTag) ?: return false
        if (track == "und") return false
        return track == want
    }

    fun fromLabel(label: String?): String? {
        if (label.isNullOrBlank()) return null
        val token = labelLanguage.find(label.lowercase())?.value ?: return null
        val t = token.lowercase()
        return when {
            t.startsWith("uk") || t.startsWith("укр") -> "uk"
            t.startsWith("ru") || t.startsWith("рус") -> "ru"
            t.startsWith("en") || t.startsWith("анг") -> "en"
            t.startsWith("de") || t.startsWith("ge") || t.startsWith("нем") || t.startsWith("нім") -> "de"
            t.startsWith("fr") || t.startsWith("фра") -> "fr"
            t.startsWith("sp") || t.startsWith("исп") || t.startsWith("ісп") -> "es"
            t.startsWith("it") || t.startsWith("ита") || t.startsWith("іта") -> "it"
            t.startsWith("ja") || t.startsWith("jp") || t.startsWith("яп") -> "ja"
            t.startsWith("ko") || t.startsWith("кор") -> "ko"
            t.startsWith("zh") || t.startsWith("ch") || t.startsWith("кит") -> "zh"
            else -> null
        }
    }

    private val labelLanguage = Regex(
        """(?<![0-9a-zа-яёіїєґ])(?:ukrainian|украинск[а-яё]*|українськ[а-яіїєґ]*|ukr|russian|русск[а-яё]*|rus|english|английск[а-яё]*|англійськ[а-яіїєґ]*|eng|german|немецк[а-яё]*|німецьк[а-яіїєґ]*|deu|ger|french|французск[а-яё]*|французьк[а-яіїєґ]*|fra|fre|spanish|испанск[а-яё]*|іспанськ[а-яіїєґ]*|spa|italian|итальянск[а-яё]*|італійськ[а-яіїєґ]*|ita|japanese|японск[а-яё]*|японськ[а-яіїєґ]*|jpn|korean|корейск[а-яё]*|корейськ[а-яіїєґ]*|kor|chinese|китайск[а-яё]*|китайськ[а-яіїєґ]*|zho|chi)(?![0-9a-zа-яёіїєґ])""",
    )
}
