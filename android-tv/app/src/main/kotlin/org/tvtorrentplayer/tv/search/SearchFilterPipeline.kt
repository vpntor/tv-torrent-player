package org.tvtorrentplayer.tv.search

import org.tvtorrentplayer.tv.codec.CodecCapabilitiesStore
import org.tvtorrentplayer.tv.data.ReleaseQualityMode
import org.tvtorrentplayer.tv.network.SearchResultItem
import org.tvtorrentplayer.tv.playback.tracks.PlayReleaseOrder
import org.tvtorrentplayer.tv.playback.tracks.ReleaseListCodecSplit

internal object SearchFilterPipeline {

    data class FilterOutcome(
        val tiles: List<SearchTile>,
        val hiddenLargeReleases: Int,
    )

    data class MutableRelease(
        val item: SearchResultItem,
        var record: org.tvtorrentplayer.tv.network.NormalizedRecord? = item.record,
        var normalizeError: org.tvtorrentplayer.tv.network.NormalizeItemError? = null,
        var filmKey: String? = null,
        var parseTitles: List<String> = emptyList(),
        var parseYear: Int? = null,
        var parseQualityTags: List<String> = emptyList(),
    )

    fun applyPipeline(
        raw: List<MutableRelease>,
        checkedLanguages: List<String>,
        minSeeders: Int,
        codecStore: CodecCapabilitiesStore,
        quality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
    ): FilterOutcome {
        val visible = raw.filter { mr ->
            languageVisible(mr, checkedLanguages)
        }

        val withCodec = visible.map { mr ->
            val unknown = mr.normalizeError?.code in LLM_UNKNOWN_CODES
            val hasRecord = mr.record != null
            val unsupported = if (hasRecord && !unknown) {
                !codecStore.isCodecSupported(
                    mr.record?.videoCodec,
                    mr.record?.qualityTags ?: mr.item.qualityTags,
                    mr.item.titleRaw,
                )
            } else {
                false
            }
            PipelineRow(mr, unknown, unsupported)
        }

        val advertised = runCatching { codecStore.getOrProbeBlocking().mimeTypes }.getOrDefault(emptySet())
        val grouped = groupRows(withCodec, minSeeders, quality, advertised, codecStore::unsupportedVideo)
        return FilterOutcome(
            tiles = grouped.tiles.sortedByDescending { it.seeders },
            hiddenLargeReleases = grouped.hiddenLargeReleases,
        )
    }

    fun groupReleases(
        raw: List<MutableRelease>,
        minSeeders: Int,
        quality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
    ): FilterOutcome {
        val rows = raw.map { PipelineRow(it, audioUnknown = false, unsupportedCodec = false) }
        val grouped = groupRows(rows, minSeeders, quality, emptySet())
        return FilterOutcome(
            tiles = grouped.tiles.sortedByDescending { it.seeders },
            hiddenLargeReleases = grouped.hiddenLargeReleases,
        )
    }

    private fun languageVisible(mr: MutableRelease, checked: List<String>): Boolean {
        val err = mr.normalizeError?.code
        if (err in LLM_UNKNOWN_CODES) return true
        val record = mr.record
        if (record == null) return true

        val langs = record.audioTracks
            .map { it.language.lowercase() }
            .filter { it != "und" && it.isNotBlank() }
        if (langs.isEmpty()) return false

        val checkedSet = checked.map { it.lowercase() }.toSet()
        return langs.any { it in checkedSet }
    }

    private data class GroupedRows(
        val tiles: List<SearchTile>,
        val hiddenLargeReleases: Int,
    )

    private fun effectiveGroupKey(row: PipelineRow): String? {
        val fk = row.mr.filmKey
        if (FilmGrouping.isGroupedFilmKey(fk)) {
            return fk
        }
        val record = row.mr.record
        val clean = record?.cleanTitle?.trim()
        val year = record?.year
        if (!clean.isNullOrEmpty() && year != null) {
            return FilmGrouping.normalizeGroupKey(clean, year)
        }
        return null
    }

    private fun groupRows(
        rows: List<PipelineRow>,
        minSeeders: Int,
        quality: ReleaseQualityMode,
        advertised: Set<String>,
        unsupportedVideo: (ReleaseMember) -> String? = { null },
    ): GroupedRows {
        val ungrouped = mutableListOf<SearchTile>()
        val groups = linkedMapOf<String, MutableList<PipelineRow>>()

        for (row in rows) {
            val key = effectiveGroupKey(row)
            if (key == null) {
                ungrouped.add(
                    row.toTile(
                        minSeeders,
                        listOf(row.mr.toMember()),
                        groupKey = null,
                        advertised = advertised,
                        unsupportedVideo = unsupportedVideo,
                        quality = quality,
                    ),
                )
            } else {
                groups.getOrPut(key) { mutableListOf() }.add(row)
            }
        }

        val groupedTiles = groups.map { (groupKey, members) ->
            val sorted = members.sortedByDescending { it.mr.item.seeders }
            val rep = sorted.first()
            val groupMembers = sorted.map { it.mr.toMember() }
            val anyAudioUnknown = sorted.any { it.audioUnknown }
            rep.toTile(
                minSeeders,
                groupMembers,
                unsupportedCodec = sorted.any { it.unsupportedCodec },
                audioLanguagesUnknown = anyAudioUnknown,
                groupKey = groupKey,
                advertised = advertised,
                unsupportedVideo = unsupportedVideo,
                quality = quality,
            )
        }
        return GroupedRows(ungrouped + groupedTiles, 0)
    }

    private data class PipelineRow(
        val mr: MutableRelease,
        val audioUnknown: Boolean,
        val unsupportedCodec: Boolean,
    ) {
        fun toTile(
            minSeeders: Int,
            members: List<ReleaseMember>,
            unsupportedCodec: Boolean = this.unsupportedCodec,
            audioLanguagesUnknown: Boolean = this.audioUnknown,
            groupKey: String?,
            advertised: Set<String> = emptySet(),
            unsupportedVideo: (ReleaseMember) -> String?,
            quality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
        ): SearchTile {
            val item = mr.item
            val record = mr.record
            val ordered = PlayReleaseOrder.order(members, advertised, quality, unsupportedVideo)
            val rep = ordered.firstOrNull() ?: mr.toMember()
            val blocked = if (advertised.isNotEmpty()) {
                unsupportedVideo(rep) != null || ReleaseListCodecSplit.isUnsupported(rep, advertised)
            } else {
                unsupportedCodec
            }
            val chosen = ordered.firstOrNull()
            val title = chosen?.record?.cleanTitle?.trim()?.takeIf { it.isNotEmpty() }
                ?: record?.cleanTitle
                ?: mr.parseTitles.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: chosen?.titleRaw
                ?: item.titleRaw
            val year = chosen?.record?.year ?: record?.year ?: mr.parseYear
            val poster = chosen?.record?.posterUrl ?: record?.posterUrl
            val risky = rep.seeders < minSeeders
            val tileId = groupKey ?: item.url
            return SearchTile(
                id = tileId,
                displayTitle = title,
                year = year,
                posterUrl = poster,
                seeders = rep.seeders,
                leechers = rep.leechers,
                risky = risky,
                audioLanguagesUnknown = audioLanguagesUnknown,
                unsupportedCodec = blocked,
                members = ordered,
                seederFloor = minSeeders,
            )
        }
    }

    private fun MutableRelease.toMember(): ReleaseMember {
        val tags = when {
            record?.qualityTags?.isNotEmpty() == true -> record!!.qualityTags
            parseQualityTags.isNotEmpty() -> parseQualityTags
            else -> item.qualityTags
        }
        return ReleaseMember(
            url = item.url,
            titleRaw = item.titleRaw,
            sizeBytes = item.sizeBytes,
            seeders = item.seeders,
            leechers = item.leechers,
            qualityTags = tags,
            record = record,
            normalizeError = normalizeError,
            filmKey = filmKey,
        )
    }

    fun mergeItems(
        items: List<MutableRelease>,
        normalizeResults: Map<String, Pair<org.tvtorrentplayer.tv.network.NormalizedRecord?, org.tvtorrentplayer.tv.network.NormalizeItemError?>>,
    ) {
        for (mr in items) {
            normalizeResults[mr.item.url]?.let { (rec, err) ->
                if (rec != null) mr.record = rec
                mr.normalizeError = err
            }
        }
    }

    private val LLM_UNKNOWN_CODES = setOf("LLM_ERROR", "LLM_INVALID_OUTPUT")
}
