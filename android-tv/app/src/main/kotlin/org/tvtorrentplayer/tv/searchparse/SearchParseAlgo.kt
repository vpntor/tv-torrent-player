package org.tvtorrentplayer.tv.searchparse

import org.tvtorrentplayer.tv.search.FilmGrouping
import java.net.URI
import java.security.MessageDigest
import kotlin.math.min
import kotlin.math.round

object SearchParseAlgo {
    const val SEARCH_PARSE_VERSION = "v1"
    const val ALGO_VERSION = "v3"
    const val SKIP_LLM_MIN_CONFIDENCE = 0.85

    private val qualityRe = Regex(
        "(?i)\\b(WEB-DL|WEBRip|BluRay|BDRip|HDRip|DVDRip|HDTV|HDR|SDR|HEVC|x265|x264|" +
            "1080p|720p|2160p|4K|UHD|10bit|8bit)\\b",
    )
    private val imdbRe = Regex("(?i)\\b(tt\\d{7,8})\\b")
    private val yearRe = Regex("\\b(19\\d{2}|20\\d{2})\\b")
    private val sxxexxRe = Regex("(?i)\\b[Ss](\\d{1,2})[Ee](\\d{1,3})\\b")
    private val seasonOnlyRe = Regex("(?i)\\b[Ss](\\d{1,2})\\b(?!\\s*[Ee]\\d)")
    private val seasonWordRe = Regex(
        "(?iu)(?:сезоны|сезон|seasons|season)\\s*:?\\s*(\\d{1,2})(?:\\s*[-–—]\\s*(\\d{1,2}))?",
    )
    private val episodeWordRe = Regex(
        "(?iu)(?:серии|серия|episodes|episode|ep\\.?)\\s*:?\\s*(\\d{1,3})(?:\\s*[-–—]\\s*(\\d{1,3}))?",
    )
    private val seasonStripRe = Regex(
        "(?iu)(?:сезоны|сезон|seasons|season)\\s*:?\\s*\\d{1,2}(?:\\s*[-–—]\\s*\\d{1,2})?",
    )
    private val packWordRe = Regex("(?iu)трилоги|квадрологи|пенталоги|гексалоги|антологи|все\\s+части|все\\s+фильмы")
    private val partListRe = Regex("\\d\\s*[,.]\\s*\\d\\s*[,.]\\s*\\d")
    private val romanWord = mapOf(
        "i" to "1", "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5",
        "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10",
    )
    private val partOrdinal = mapOf(
        "первая" to "1", "первый" to "1",
        "вторая" to "2", "второй" to "2",
        "третья" to "3", "третий" to "3", "третье" to "3",
        "четвертая" to "4", "четвертый" to "4", "четвёртая" to "4", "четвёртый" to "4",
        "пятая" to "5", "пятый" to "5",
    )

    private val langHints = listOf(
        Regex("(?i)\\bдубл|\\bdub\\b") to "Dub",
        Regex("(?i)\\bmvo\\b|многоголос") to "MVO",
        Regex("(?i)\\bукр|\\bukr\\b") to "Ukr",
        Regex("(?i)\\beng\\b|англ") to "Eng",
        Regex("(?i)\\brus\\b|рус") to "Rus",
    )

    fun normalizeTitleKey(fragment: String): String = FilmGrouping.normalizeTitleKey(fragment)

    fun splitTitles(titleRaw: String): List<String> {
        val head = titleRaw.trim()
        val slashAt = titleSlashIndex(head)
        if (slashAt >= 0) {
            val a = head.substring(0, slashAt).trim()
            var b = head.substring(slashAt + 1).trim()
            b = b.split(Regex("\\s*[\\[(]"), limit = 2)[0].trim()
            if (a.isNotEmpty() && b.isNotEmpty()) return listOf(a, b)
        }
        val paren = Regex("^(.+?)\\s*\\(([^)]+)\\)\\s*").find(head)
        if (paren != null) {
            val inner = paren.groupValues[2].trim()
            if (inner.isNotEmpty() && !yearRe.matches(inner.trim())) {
                return listOf(paren.groupValues[1].trim(), inner)
            }
        }
        val bracket = Regex("^(.+?)\\s*\\[([^\\]]+)\\]\\s*").find(head)
        if (bracket != null) {
            val inner = bracket.groupValues[2].trim()
            if (inner.isNotEmpty() && Regex("[a-zA-Z\\u0400-\\u04ff]{2}").containsMatchIn(inner)) {
                return listOf(bracket.groupValues[1].trim(), inner)
            }
        }
        val base = head.split(Regex("\\s*[\\[(]"), limit = 2)[0].trim()
        return if (base.isNotEmpty()) listOf(base) else listOf("unknown")
    }

    private fun stripEpisodeMarkers(title: String): String {
        var s = sxxexxRe.replace(title, "")
        s = seasonOnlyRe.replace(s, "")
        s = Regex("\\s+").replace(s, " ").trim()
        return s.ifEmpty { title }
    }

    fun parseSeasonEpisode(text: String): Pair<Int?, Int?> {
        val mark = parseSeasonMark(text)
        val season = if (mark.seasonEnd != null) null else mark.season
        val episode = if (mark.episodeEnd != null) null else mark.episode
        return season to episode
    }

    fun parseSeasonMark(text: String): SeasonMark {
        sxxexxRe.find(text)?.let {
            return SeasonMark(it.groupValues[1].toInt(), null, it.groupValues[2].toInt(), null)
        }
        seasonOnlyRe.find(text)?.let {
            return SeasonMark(it.groupValues[1].toInt(), null, null, null)
        }
        val sm = seasonWordRe.find(text)
        val em = episodeWordRe.find(text)
        val season = sm?.groupValues?.get(1)?.toIntOrNull()
        val seasonEnd = sm?.groupValues?.getOrNull(2)?.toIntOrNull()
        val episode = em?.groupValues?.get(1)?.toIntOrNull()
        val episodeEnd = em?.groupValues?.getOrNull(2)?.toIntOrNull()
        return SeasonMark(season, seasonEnd, episode, episodeEnd)
    }

    fun inferRowRuleFamily(
        filmKey: String,
        imdbLikeId: String? = null,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
    ): String {
        if (imdbLikeId != null) return "imdb_id"
        if (season != null || episode != null || Regex("\\|S\\d").containsMatchIn(filmKey)) {
            return "series_sxxexx"
        }
        if (filmKey.startsWith("ungrouped:")) return "ungrouped"
        if (year != null) return "title_year"
        return "ungrouped"
    }

    fun ruleFamilyForEnvelopeRow(row: Map<String, Any?>): String =
        inferRowRuleFamily(
            filmKey = row["film_key"] as? String ?: "",
            imdbLikeId = row["imdb_like_id"] as? String,
            year = row["year"] as? Int,
            season = row["season"] as? Int,
            episode = row["episode"] as? Int,
        )

    private fun rowConfidence(
        ruleFamily: String,
        year: Int?,
        dualTitles: Boolean,
        imdbLikeId: String?,
    ): Double {
        val conf = when (ruleFamily) {
            "imdb_id" -> {
                var c = 0.82 + (if (year != null) 0.08 else 0.0)
                min(round2(c), 0.90)
            }
            "title_year" -> {
                var c = 0.72 + (if (year != null) 0.1 else 0.0) + (if (dualTitles) 0.06 else 0.0)
                min(round2(c), 0.88)
            }
            "series_sxxexx" -> {
                var c = 0.77 + (if (year != null) 0.08 else 0.0) + (if (imdbLikeId != null) 0.04 else 0.0)
                min(round2(c), 0.88)
            }
            else -> {
                var c = 0.4 + (if (year != null) 0.05 else 0.0)
                min(round2(c), 0.55)
            }
        }
        return conf
    }

    fun qualityTags(text: String): List<String> {
        val seen = mutableSetOf<String>()
        val out = mutableListOf<String>()
        for (m in qualityRe.findAll(text)) {
            val t = m.value
            val key = t.lowercase()
            if (key !in seen) {
                seen.add(key)
                out.add(
                    when {
                        t.all { it.isUpperCase() || !it.isLetter() } -> t
                        t.first().isUpperCase() -> t
                        t.length <= 4 -> t.uppercase()
                        else -> t
                    },
                )
            }
        }
        return out
    }

    fun languageHints(text: String): List<String> {
        val out = mutableListOf<String>()
        for ((rx, label) in langHints) {
            if (rx.containsMatchIn(text) && label !in out) out.add(label)
        }
        return out
    }

    fun composeFilmKey(
        imdbLikeId: String?,
        titles: List<String>,
        year: Int?,
        season: Int?,
        episode: Int?,
        url: String,
        seasonEnd: Int? = null,
        yearLabel: String? = null,
    ): String {
        val suffix = when {
            season != null && seasonEnd != null && seasonEnd != season ->
                "|S%02d-S%02d".format(season, seasonEnd)
            season != null && episode != null -> "|S%02dE%02d".format(season, episode)
            season != null -> "|S%02d".format(season)
            else -> ""
        }
        if (imdbLikeId != null) return imdbLikeId.lowercase() + suffix
        val primary = normalizeTitleKey(titles.firstOrNull() ?: "unknown")
        val yearToken = yearLabel ?: year?.toString()
        if (yearToken != null) return "$primary|$yearToken$suffix"
        if (seasonEnd != null && season != null) return "$primary$suffix"
        val tid = topicId(url)
        if (tid != null) return "ungrouped:$tid"
        val hash = sha256(url).take(12)
        return "ungrouped:$hash"
    }

    fun parseQuery(query: String): QueryParse {
        val q = query.trim()
        var year: Int? = null
        yearRe.find(q)?.let { year = it.value.toInt() }
        val (season, episode) = parseSeasonEpisode(q)
        val qp = qualityTags(q)
        val lang = languageHints(q)
        var titlePart = yearRe.replace(q, "")
        titlePart = sxxexxRe.replace(titlePart, "")
        for (token in qp) {
            titlePart = Regex(Regex.escape(token), RegexOption.IGNORE_CASE).replace(titlePart, "")
        }
        titlePart = Regex("\\s+").replace(titlePart, " ").trim().ifEmpty { q }
        if (season != null && episode == null) {
            titlePart = seasonStripRe.replace(titlePart, "")
            titlePart = Regex("\\s+").replace(titlePart, " ").trim().ifEmpty { q }
        }
        var conf = 0.5
        if (year != null) conf += 0.35
        if (season != null) conf += 0.05
        if (qp.isNotEmpty()) conf += 0.03
        conf = min(conf, 0.90)
        return QueryParse(
            title = titlePart,
            originalTitle = null,
            year = year,
            season = season,
            episode = episode,
            qualityPrefs = qp,
            languagePrefs = lang,
            confidence = round2(conf),
            source = "algo",
        )
    }

    fun parseRow(titleRaw: String, url: String): RowParse {
        val titles = splitTitles(titleRaw)
        val primary = prepareKeyTitle(titles.firstOrNull() ?: "unknown")
        val titlesForKey = listOf(primary) + titles.drop(1).map { stripEpisodeMarkers(it) }
        val year = selectReleaseYear(titleRaw)
        val yearLabel = packYearLabel(titleRaw)
        val mark = parseSeasonMark(titleRaw)
        val season = if (mark.seasonEnd != null) null else mark.season
        val episode = if (mark.episodeEnd != null) null else mark.episode
        val imdbMatch = imdbRe.find(titleRaw)
        val imdbLikeId = imdbMatch?.value?.lowercase()
        val qt = qualityTags(titleRaw)
        val lh = languageHints(titleRaw)
        val filmKey = composeFilmKey(
            imdbLikeId,
            titlesForKey,
            year,
            mark.season,
            episode,
            url,
            seasonEnd = mark.seasonEnd,
            yearLabel = yearLabel,
        )
        val ruleFamily = inferRowRuleFamily(filmKey, imdbLikeId, year, season, episode)
        val conf = rowConfidence(ruleFamily, year, titles.size > 1, imdbLikeId)
        return RowParse(
            filmKey = filmKey,
            titles = titles,
            year = year,
            imdbLikeId = imdbLikeId,
            season = season,
            episode = episode,
            qualityTags = qt,
            languageHints = lh,
            confidence = conf,
            source = "algo",
            ruleFamily = ruleFamily,
        )
    }

    fun parseBatch(query: String, results: List<Map<String, String>>): Map<String, Any?> {
        val qp = parseQuery(query)
        val rowParses = results.map { parseRow(it["title_raw"] ?: "", it["url"] ?: "") }
        return buildResponse(query, results, qp, rowParses)
    }

    fun buildResponse(
        query: String,
        results: List<Map<String, String>>,
        queryParse: QueryParse,
        rowParses: List<RowParse>,
    ): Map<String, Any?> {
        val rows = results.zip(rowParses) { res, rp ->
            val row = linkedMapOf<String, Any?>(
                "url" to res["url"],
                "title_raw" to res["title_raw"],
                "film_key" to rp.filmKey,
                "titles" to rp.titles,
                "year" to rp.year,
                "imdb_like_id" to rp.imdbLikeId,
                "season" to rp.season,
                "episode" to rp.episode,
                "quality_tags" to rp.qualityTags,
                "language_hints" to rp.languageHints,
                "confidence" to rp.confidence,
                "source" to rp.source,
            )
            for (k in listOf("size_bytes", "seeders", "leechers")) {
                res[k]?.let { row[k] = it }
            }
            row
        }
        val filmsMap = linkedMapOf<String, MutableMap<String, Any?>>()
        for (row in rows) {
            val fk = row["film_key"] as String
            if (fk !in filmsMap) {
                filmsMap[fk] = mutableMapOf(
                    "film_key" to fk,
                    "titles" to (row["titles"] as List<*>).toMutableList(),
                    "year" to row["year"],
                    "imdb_like_id" to row["imdb_like_id"],
                )
            } else {
                val ent = filmsMap[fk]!!
                @Suppress("UNCHECKED_CAST")
                val tl = ent["titles"] as MutableList<String>
                for (t in row["titles"] as List<String>) {
                    if (t !in tl) tl.add(t)
                }
                if (ent["year"] == null && row["year"] != null) ent["year"] = row["year"]
                if (ent["imdb_like_id"] == null && row["imdb_like_id"] != null) {
                    ent["imdb_like_id"] = row["imdb_like_id"]
                }
            }
        }
        return mapOf(
            "search_parse_version" to SEARCH_PARSE_VERSION,
            "query" to queryParse.toMap(),
            "films" to filmsMap.values.map { it.toMap() },
            "rows" to rows,
            "errors" to emptyList<Any>(),
        )
    }

    private fun titleSlashIndex(head: String): Int {
        var depth = 0
        for (i in head.indices) {
            when (head[i]) {
                '(', '[' -> depth++
                ')', ']' -> if (depth > 0) depth--
                '/' -> if (depth == 0 && !isFractionSlash(head, i)) return i
            }
        }
        return -1
    }

    private fun isFractionSlash(head: String, index: Int): Boolean {
        var prev = index - 1
        while (prev >= 0 && head[prev].isWhitespace()) prev--
        var next = index + 1
        while (next < head.length && head[next].isWhitespace()) next++
        return prev >= 0 && next < head.length && head[prev].isDigit() && head[next].isDigit()
    }

    private fun prepareKeyTitle(title: String): String {
        var s = stripEpisodeMarkers(title)
        s = Regex("(?iu)(?<!\\p{L})в\\s+3\\s*[dд](?!\\p{L})").replace(s, " ")
        s = Regex("(?iu)(?<!\\p{L})3\\s*[dд](?!\\p{L})").replace(s, " ")
        s = Regex("(?<!\\d\\.)\\b(\\d+)\\.0\\b").replace(s) { it.groupValues[1] }
        s = Regex("(?iu)(?<!\\p{L})часть\\s+([ivx]+)(?!\\p{L})").replace(s) { match ->
            val word = romanWord[match.groupValues[1].lowercase()]
            if (word == null) match.value else "часть $word"
        }
        s = Regex("(?iu)(?<!\\p{L})часть\\s+([а-яё]+)(?!\\p{L})").replace(s) { match ->
            val word = partOrdinal[match.groupValues[1].lowercase()]
            if (word == null) match.value else "часть $word"
        }
        s = Regex("(?iu)\\b(ii|iii|iv|vi|vii|viii|ix)\\b").replace(s) { match ->
            romanWord[match.value.lowercase()] ?: match.value
        }
        return s
    }

    fun selectReleaseYear(text: String): Int? {
        val singles = yearRe.findAll(text).filter { !isRangeEndpoint(text, it.range.first, it.range.last + 1) }.toList()
        val inBrackets = singles.filter { isInsideBrackets(text, it.range.first) }
        val chosen = inBrackets.firstOrNull() ?: singles.firstOrNull()
        return chosen?.value?.toInt()
    }

    fun packYearLabel(text: String): String? {
        val years = yearRe.findAll(text)
            .filter { !isRangeEndpoint(text, it.range.first, it.range.last + 1) && isInsideBrackets(text, it.range.first) }
            .map { it.value.toInt() }
            .distinct()
            .toList()
        if (years.size < 2 || years.max() - years.min() <= 1) return null
        if (!looksLikePack(text, years.size)) return null
        return years.joinToString("+")
    }

    private fun looksLikePack(text: String, yearCount: Int): Boolean {
        if (packWordRe.containsMatchIn(text)) return true
        val head = text.substringBefore('[')
        if (partListRe.containsMatchIn(head)) return true
        return yearCount >= 2 && titleSegments(text).size >= 3
    }

    private fun titleSegments(text: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var depth = 0
        for (i in text.indices) {
            when (text[i]) {
                '(', '[' -> depth++
                ')', ']' -> if (depth > 0) depth--
                '/' -> if (depth == 0 && !isFractionSlash(text, i)) {
                    parts.add(text.substring(start, i))
                    start = i + 1
                }
            }
        }
        parts.add(text.substring(start))
        return parts.map { it.trim() }.filter { segment ->
            val letters = segment.count { it.isLetter() }
            letters >= 3 && !seasonWordRe.containsMatchIn(segment) && !episodeWordRe.containsMatchIn(segment)
        }
    }

    private fun isInsideBrackets(text: String, index: Int): Boolean {
        var depth = 0
        for (i in 0 until index.coerceAtMost(text.length)) {
            when (text[i]) {
                '[' -> depth++
                ']' -> if (depth > 0) depth--
            }
        }
        return depth > 0
    }

    private fun isRangeEndpoint(text: String, start: Int, end: Int): Boolean {
        val before = text.substring((start - 8).coerceAtLeast(0), start)
        val after = text.substring(end, (end + 8).coerceAtMost(text.length))
        if (Regex("(19|20)\\d{2}\\s*[-–—]\\s*$").containsMatchIn(before)) return true
        if (Regex("^\\s*[-–—]\\s*(19|20)\\d{2}").containsMatchIn(after)) return true
        return false
    }

    private fun topicId(url: String): String? {
        val query = try {
            URI(url).rawQuery ?: return null
        } catch (_: Exception) {
            return null
        }
        for (part in query.split('&')) {
            val kv = part.split('=', limit = 2)
            if (kv[0] == "t" && kv.size == 2) {
                val v = kv[1].trim()
                return v.ifEmpty { null }
            }
        }
        return null
    }

    private fun sha256(s: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun round2(x: Double): Double = round(x * 100.0) / 100.0
}

data class SeasonMark(
    val season: Int?,
    val seasonEnd: Int?,
    val episode: Int?,
    val episodeEnd: Int?,
)

data class QueryParse(
    val title: String,
    val originalTitle: String?,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val qualityPrefs: List<String>,
    val languagePrefs: List<String>,
    val confidence: Double,
    val source: String,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "title" to title,
        "original_title" to originalTitle,
        "year" to year,
        "season" to season,
        "episode" to episode,
        "quality_prefs" to qualityPrefs,
        "language_prefs" to languagePrefs,
        "confidence" to confidence,
        "source" to source,
    )
}

data class RowParse(
    val filmKey: String,
    val titles: List<String>,
    val year: Int?,
    val imdbLikeId: String?,
    val season: Int?,
    val episode: Int?,
    val qualityTags: List<String>,
    val languageHints: List<String>,
    val confidence: Double,
    val source: String,
    val ruleFamily: String,
)
