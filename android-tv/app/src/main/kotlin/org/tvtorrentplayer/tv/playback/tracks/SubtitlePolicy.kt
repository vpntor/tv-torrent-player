package org.tvtorrentplayer.tv.playback.tracks

import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.SubtitleTrackEntry

data class AutoSubtitlePick(
    val textStableId: String?,
    val enabled: Boolean,
)

object SubtitlePolicy {

    fun autoSubtitleForPreferredAudio(
        preferredLanguages: List<String>,
        chosenAudioLanguage: String?,
        record: NormalizedRecord?,
        containerText: List<ContainerTextDescriptor>,
    ): AutoSubtitlePick {
        val audioInPreferred = chosenAudioLanguage != null &&
            preferredLanguages.any { Iso639.languagesMatch(it, chosenAudioLanguage) }
        return if (audioInPreferred) {
            val forced = pickForcedInLanguage(chosenAudioLanguage!!, record, containerText)
            AutoSubtitlePick(forced, forced != null)
        } else {
            for (pref in preferredLanguages) {
                val full = pickFullOrSdhInLanguage(pref, record, containerText)
                if (full != null) {
                    return AutoSubtitlePick(full, true)
                }
            }
            AutoSubtitlePick(null, false)
        }
    }

    private fun orderedSubtitleMetadata(record: NormalizedRecord?): List<SubtitleTrackEntry> =
        metadataSubtitleTracks(record).sortedBy { if (it.delivery == "embedded") 0 else 1 }

    fun pickForcedInLanguage(
        language: String,
        record: NormalizedRecord?,
        containerText: List<ContainerTextDescriptor>,
    ): String? {
        val metaForced = orderedSubtitleMetadata(record)
            .withIndex()
            .firstOrNull { (_, e) ->
                e.type == "forced" && Iso639.languagesMatch(language, e.language)
            }
        if (metaForced != null) {
            val container = matchContainerSub(metaForced.value, containerText, record)
            if (container != null) return container
        }
        return containerText
            .filter { it.isForced && Iso639.languagesMatch(language, it.languageTag) }
            .minByOrNull { it.globalOrderIndex }
            ?.stableId
    }

    fun pickFullOrSdhInLanguage(
        language: String,
        record: NormalizedRecord?,
        containerText: List<ContainerTextDescriptor>,
    ): String? {
        val meta = orderedSubtitleMetadata(record)
        val full = meta.withIndex().firstOrNull { (_, e) ->
            e.type == "full" && Iso639.languagesMatch(language, e.language)
        }
        if (full != null) {
            matchContainerSub(full.value, containerText, record)?.let { return it }
        }
        val sdh = meta.withIndex().firstOrNull { (_, e) ->
            e.type == "sdh" && Iso639.languagesMatch(language, e.language)
        }
        if (full == null && sdh != null) {
            matchContainerSub(sdh.value, containerText, record)?.let { return it }
        }
        val containerFull = containerText
            .filter { !it.isForced && !it.isSdh && Iso639.languagesMatch(language, it.languageTag) }
            .minByOrNull { it.globalOrderIndex }
        if (containerFull != null) return containerFull.stableId
        return containerText
            .filter { it.isSdh && Iso639.languagesMatch(language, it.languageTag) }
            .minByOrNull { it.globalOrderIndex }
            ?.stableId
    }

    private fun matchContainerSub(
        meta: SubtitleTrackEntry,
        containerText: List<ContainerTextDescriptor>,
        record: NormalizedRecord?,
    ): String? {
        val lang = meta.language
        val sameLang = containerText.filter { Iso639.languagesMatch(lang, it.languageTag) }
        val byType = when (meta.type) {
            "forced" -> sameLang.filter { it.isForced }
            "sdh" -> sameLang.filter { it.isSdh }
            else -> sameLang.filter { !it.isForced && !it.isSdh }
        }
        if (byType.isEmpty()) return null
        val metaOrdinal = metadataSubtitleTracks(record)
            .filter {
                Iso639.languagesMatch(lang, it.language) &&
                    (it.type ?: "full") == (meta.type ?: "full")
            }
            .indexOfFirst { it == meta }
            .takeIf { it >= 0 } ?: 0
        return byType.getOrNull(metaOrdinal)?.stableId
            ?: byType.minByOrNull { it.globalOrderIndex }?.stableId
    }

    fun resolveSubtitleAfterAudioPick(
        preferredLanguages: List<String>,
        audioStableId: String?,
        containerAudio: List<ContainerAudioDescriptor>,
        record: NormalizedRecord?,
        containerText: List<ContainerTextDescriptor>,
        userOverride: UserTrackOverride?,
    ): AutoSubtitlePick {
        if (userOverride != null) {
            if (userOverride.subtitlesOff) return AutoSubtitlePick(null, false)
            val savedId = userOverride.textStableId
            if (savedId != null && containerText.any { it.stableId == savedId }) {
                return AutoSubtitlePick(savedId, true)
            }
        }
        val audioLang = audioStableId?.let { id ->
            containerAudio.find { it.stableId == id }?.languageTag
        }
        return autoSubtitleForPreferredAudio(preferredLanguages, audioLang, record, containerText)
    }
}
