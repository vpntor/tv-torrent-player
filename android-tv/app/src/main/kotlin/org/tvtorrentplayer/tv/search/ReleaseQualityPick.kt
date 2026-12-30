package org.tvtorrentplayer.tv.search

import org.tvtorrentplayer.tv.data.ReleaseQualityMode
import org.tvtorrentplayer.tv.searchparse.SearchParseAlgo

object ReleaseQualityPick {

    private enum class Shape {
        PACK,
        EPISODE,
        MULTI,
        MOVIE,
    }

    private data class Row(
        val member: ReleaseMember,
        val shape: Shape,
        val tier: Int,
    )

    fun rank(members: List<ReleaseMember>, mode: ReleaseQualityMode): List<ReleaseMember> {
        if (members.size < 2) return members
        val rows = members.map { member ->
            val text = textOf(member)
            Row(member, shapeOf(text), tierOf(text, mode))
        }
        val pool = selectPool(rows).toSet()
        val rest = rows.filter { it !in pool && it.tier != CAM }
        val cams = rows.filter { it !in pool && it.tier == CAM }
        return (sortRows(pool.toList()) + sortRows(rest) + sortRows(cams)).map { it.member }
    }

    private fun selectPool(rows: List<Row>): List<Row> {
        val packs = rows.filter { it.shape == Shape.PACK && it.tier != CAM }
        if (packs.isNotEmpty()) return packs
        val episodes = rows.filter { it.shape == Shape.EPISODE && it.tier != CAM }
        if (episodes.isNotEmpty()) return episodes
        val movies = rows.filter { it.shape == Shape.MOVIE && it.tier != CAM }
        if (movies.isNotEmpty()) return movies
        val multi = rows.filter { it.shape == Shape.MULTI && it.tier != CAM }
        if (multi.isNotEmpty()) return multi
        return emptyList()
    }

    private fun sortRows(rows: List<Row>): List<Row> =
        rows.sortedWith(
            compareBy<Row> { it.tier }
                .thenByDescending { it.member.seeders }
                .thenBy { it.member.sizeBytes ?: Long.MAX_VALUE }
                .thenBy { it.member.url },
        )

    private fun textOf(member: ReleaseMember): String {
        val recordTags = member.record?.qualityTags?.joinToString(" ").orEmpty()
        return listOf(member.titleRaw, member.qualityTags.joinToString(" "), recordTags)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun shapeOf(text: String): Shape {
        if (MULTI_PHRASE.containsMatchIn(text) || seasonSpan(text)) return Shape.MULTI
        val mark = SearchParseAlgo.parseSeasonMark(text)
        if (mark.seasonEnd != null && mark.seasonEnd != mark.season) return Shape.MULTI
        if (EP_RANGE.containsMatchIn(text)) return Shape.PACK
        if (mark.episodeEnd != null && mark.episodeEnd != mark.episode) return Shape.PACK
        if (mark.episode != null) return Shape.EPISODE
        if (mark.season != null) return Shape.PACK
        return Shape.MOVIE
    }

    private fun seasonSpan(text: String): Boolean {
        val match = S_RANGE.find(text) ?: return false
        val start = match.groupValues[1].toIntOrNull() ?: return false
        val end = match.groupValues[2].toIntOrNull() ?: return false
        return end != start
    }

    private fun tierOf(text: String, mode: ReleaseQualityMode): Int {
        if (isCam(text)) return CAM
        val res = resolution(text)
        val good = isGoodSource(text)
        if (isHeavy(text)) {
            return if (mode == ReleaseQualityMode.DISC) 0 else HEAVY
        }
        return when (mode) {
            ReleaseQualityMode.LIGHTER -> when {
                res == 720 && good -> 0
                res == 720 -> 1
                res == 1080 && good -> 2
                res == 1080 -> 3
                else -> 4
            }
            ReleaseQualityMode.DISC -> when {
                res == 1080 && good -> 1
                res == 1080 -> 2
                res == 720 && good -> 3
                res == 720 -> 4
                else -> 5
            }
            ReleaseQualityMode.ORDINARY -> when {
                res == 1080 && good -> 0
                res == 1080 -> 1
                res == 720 && good -> 2
                res == 720 -> 3
                else -> 4
            }
        }
    }

    private fun resolution(text: String): Int = when {
        UHD.containsMatchIn(text) -> 2160
        P1080.containsMatchIn(text) -> 1080
        P720.containsMatchIn(text) -> 720
        else -> 0
    }

    private fun isHeavy(text: String): Boolean =
        REMUX.containsMatchIn(text) || UHD.containsMatchIn(text)

    private fun isGoodSource(text: String): Boolean =
        WEB_DL.containsMatchIn(text) || BD.containsMatchIn(text)

    private fun isCam(text: String): Boolean = CAM_PATTERNS.any { it.containsMatchIn(text) }

    private const val HEAVY = 5
    private const val CAM = 6

    private val REMUX = Regex("""(?i)\b(?:bdremux|remux)\b""")
    private val UHD = Regex("""(?i)\b(?:2160p|4k|uhd)\b""")
    private val P1080 = Regex("""(?i)\b1080p\b""")
    private val P720 = Regex("""(?i)\b720p\b""")
    private val WEB_DL = Regex("""(?i)\bweb[\s.\-]*dl(?:rip)?\b""")
    private val BD = Regex("""(?i)\bbd[\s.\-]*rip\b|\bblu[\s.\-]*ray\b|\bbluray\b""")
    private val MULTI_PHRASE = Regex("""(?iu)все\s+сезоны|all\s+seasons|complete\s+series""")
    private val S_RANGE = Regex("""(?i)\bS(\d{1,2})\s*[-–—]\s*S(\d{1,2})\b""")
    private val EP_RANGE = Regex("""(?i)\bS\d{1,2}E\d{1,3}\s*[-–—]\s*E?\d{1,3}\b""")
    private val CAM_PATTERNS = listOf(
        Regex("""(?i)\b(?:camrip|hdcam|cam)\b"""),
        Regex("""(?i)\b(?:hdts|telesync)\b"""),
        Regex("""(?i)(?<!mpeg-)\bts\b"""),
        Regex("""(?i)\b(?:telecine|tcrip|tc)\b"""),
        Regex("""(?i)\b(?:dvdscr|screener|scr)\b"""),
        Regex("""(?iu)телесинх|телесинк|экранк"""),
    )
}
