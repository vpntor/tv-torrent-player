package org.tvtorrentplayer.tv.ui.details

import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.rutracker.formatTorrentSize
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.searchparse.SearchParseAlgo
import java.util.Locale

object ReleaseDetailsModel {

    data class Page(
        val title: String,
    )

    data class Facts(
        val quality: String,
        val video: String,
        val audio: String,
    )

    private val shortTitles = LinkedHashMap<String, String>(64, 0.75f, true)

    fun couchTitle(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        synchronized(shortTitles) { shortTitles[trimmed] }?.let { return it }
        val title = fromRaw(trimmed).title
        synchronized(shortTitles) {
            shortTitles[trimmed] = title
            if (shortTitles.size > 256) shortTitles.remove(shortTitles.keys.first())
        }
        return title
    }

    fun fromRaw(titleRaw: String, url: String = ""): Page {
        val parsed = SearchParseAlgo.parseRow(titleRaw, url)
        val name = parsed.titles.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: titleRaw.trim()
        return Page(formatLikeTile(name, parsed.year))
    }

    fun heading(
        member: ReleaseMember,
        displayTitle: String? = null,
        year: Int? = null,
    ): String {
        val preferred = displayTitle?.trim()?.takeIf { it.isNotEmpty() }
        if (preferred != null) {
            val parsedYear = year ?: SearchParseAlgo.parseRow(member.titleRaw, member.url).year
            return formatLikeTile(preferred, year ?: member.record?.year ?: parsedYear)
        }
        val recordTitle = member.record?.cleanTitle?.trim()?.takeIf { it.isNotEmpty() }
        if (recordTitle != null) {
            val parsedYear = year ?: SearchParseAlgo.parseRow(member.titleRaw, member.url).year
            return formatLikeTile(recordTitle, year ?: member.record?.year ?: parsedYear)
        }
        return fromRaw(member.titleRaw, member.url).title
    }

    fun facts(member: ReleaseMember): Facts {
        val parsed = ReleaseTitleFacts.parse(member.titleRaw)
        val record = member.record
        return Facts(
            quality = record?.qualityTags?.takeIf { it.isNotEmpty() }?.joinToString(", ")
                ?: parsed.quality,
            video = record?.videoCodec?.trim()?.takeIf { it.isNotEmpty() } ?: parsed.video,
            audio = audioFromRecord(record) ?: parsed.audio,
        )
    }

    fun releaseDistinction(member: ReleaseMember): String {
        val facts = facts(member)
        return listOf(facts.quality, facts.video, facts.audio)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "—" }
    }

    fun playButtonDetail(member: ReleaseMember): String {
        val lead = cardLead(member)
        val size = sizeLabel(member)
        return listOfNotNull(lead.takeIf { it.isNotBlank() }, size).joinToString(" · ")
    }

    fun cardLead(member: ReleaseMember): String = cardLead(facts(member))

    fun cardLead(facts: Facts): String =
        facts.quality.ifBlank { facts.video }.ifBlank { facts.audio }

    fun cardCodecs(member: ReleaseMember): String = cardCodecs(facts(member))

    fun cardCodecs(facts: Facts): String {
        val lead = cardLead(facts)
        val parts = ArrayList<String>()
        if (facts.video.isNotBlank()) parts.add(facts.video)
        parts.addAll(audioCodecsIn(facts.audio))
        return parts
            .filter { it.isNotBlank() && it != lead && !lead.contains(it) }
            .distinct()
            .joinToString(" · ")
    }

    private fun audioCodecsIn(audio: String): List<String> {
        if (audio.isBlank()) return emptyList()
        val found = AUDIO_CODECS.filter { audio.contains(it) }
        return found.filter { token -> found.none { other -> other != token && other.contains(token) } }
    }

    fun cardMetaLine(seedersAndLeechers: String, lead: String, codecs: String, size: String): String =
        listOf(seedersAndLeechers, size, lead, codecs)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    fun sizeLabel(bytes: Long): String =
        if (bytes < 1024L * 1024 * 1024) formatTorrentSize(bytes)
        else gigabytes(bytes.toDouble() / (1024.0 * 1024.0 * 1024.0))

    fun sizeLabel(member: ReleaseMember): String? {
        member.sizeBytes?.takeIf { it > 0L }?.let { return sizeLabel(it) }
        return member.record?.fileSizeGb?.takeIf { it > 0.0 }?.let(::gigabytes)
    }

    private fun gigabytes(gb: Double) = String.format(Locale.getDefault(), "%.2f GB", gb)

    fun seriesChip(titleRaw: String): String? {
        val mark = SearchParseAlgo.parseSeasonMark(titleRaw)
        val season = mark.season ?: return null
        val seasonEnd = mark.seasonEnd
        val episode = if (mark.episodeEnd != null) null else mark.episode
        return when {
            seasonEnd != null && seasonEnd != season ->
                "S%02d-S%02d".format(season, seasonEnd)
            episode != null -> "S%02dE%02d".format(season, episode)
            else -> "S%02d".format(season)
        }
    }

    fun expectsEpisodeList(titleRaw: String): Boolean = seriesChip(titleRaw) != null

    fun releaseCountToShow(memberCount: Int): Int? = memberCount.takeIf { it > 1 }

    fun marksChosenRelease(index: Int, selectedIndex: Int, memberCount: Int): Boolean =
        releaseCountToShow(memberCount) != null && index == selectedIndex

    private val AUDIO_CODECS = listOf(
        "DTS-HD MA",
        "DTS-HD",
        "TrueHD",
        "E-AC-3",
        "AC-3",
        "DTS",
        "AAC",
        "FLAC",
        "MP3",
        "LPCM",
    )

    private fun audioFromRecord(record: NormalizedRecord?): String? {
        if (record == null) return null
        val info = record.audioInfo?.trim()?.takeIf { it.isNotEmpty() }
        if (info != null) return info
        if (record.audioTracks.isEmpty()) return null
        val line = record.audioTracks.joinToString("; ") { group ->
            val tracks = group.tracks.joinToString { it.description ?: it.type }
            "${group.language}: $tracks"
        }
        return line.ifBlank { null }
    }

    private fun formatLikeTile(name: String, year: Int?): String {
        if (year == null) return name
        val suffix = " ($year)"
        return if (name.endsWith(suffix)) name else name + suffix
    }
}
