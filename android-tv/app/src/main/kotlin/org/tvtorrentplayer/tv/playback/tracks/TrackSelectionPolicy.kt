package org.tvtorrentplayer.tv.playback.tracks

import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.NormalizedRecord

class TrackSelectionPolicy {

    fun selectAudio(
        preferredLanguages: List<String>,
        record: NormalizedRecord?,
        containerAudio: List<ContainerAudioDescriptor>,
        userOverride: UserTrackOverride?,
        excludedAudioStableIds: Set<String>,
        preferredAudioType: String? = null,
    ): TrackSelectionOutcome {
        userOverride?.audioStableId?.let { id ->
            val saved = containerAudio.find { it.stableId == id }
            val explicitKind = !preferredAudioType.isNullOrBlank()
            val savedCommentary = saved != null && isCommentaryLabel(saved.label)

            if (saved != null && id !in excludedAudioStableIds && !(explicitKind && savedCommentary)) {
                return TrackSelectionOutcome(
                    audioStableId = id,
                    textStableId = userOverride.textStableId,
                    subtitlesEnabled = !userOverride.subtitlesOff,
                    fallbackNotice = null,
                )
            }
        }

        val filmLang = record?.language?.let { Iso639.toIso6391(it) }
        val metadataFlat = flattenMetadataAudio(record)
        val usableContainer = containerAudio.filter { it.stableId !in excludedAudioStableIds }
        val preferDecodableCodecs = excludedAudioStableIds.isNotEmpty()

        var fallbackNotice: FallbackNoticeSpec? = null

        for (pref in preferredLanguages) {
            if (!preferredAudioType.isNullOrBlank()) {
                val typed = containerForPreferredType(
                    metadataFlat,
                    pref,
                    preferredAudioType,
                    usableContainer,
                )
                if (typed != null) {
                    return TrackSelectionOutcome(
                        audioStableId = typed,
                        textStableId = null,
                        subtitlesEnabled = false,
                        fallbackNotice = null,
                    )
                }
            }
            val ranked = rankMetadataForLanguage(metadataFlat, pref, filmLang, preferDecodableCodecs)
            val mapped = pickContainerForMetadata(ranked, pref, usableContainer, metadataFlat, preferDecodableCodecs)
                ?: pickByContainerLanguage(pref, preferredAudioType, usableContainer)
            if (mapped != null) {
                return TrackSelectionOutcome(
                    audioStableId = mapped,
                    textStableId = null,
                    subtitlesEnabled = false,
                    fallbackNotice = null,
                )
            }
        }

        val originalMeta = metadataFlat
            .filter { it.entry.type == "original" }
            .minByOrNull { typeRank(it.entry, it.groupLanguage, filmLang) * 1000 + it.entry.index }
        if (originalMeta != null) {
            val containerId = mapSingleMetadataToContainer(originalMeta, usableContainer, metadataFlat, preferDecodableCodecs)
            if (containerId != null) {
                for (pref in preferredLanguages) {
                    val subPick = SubtitlePolicy.pickFullOrSdhInLanguage(pref, record, emptyList())
                    val hasMetaFull = metadataSubtitleTracks(record).any {
                        it.type == "full" && Iso639.languagesMatch(pref, it.language)
                    }
                    if (subPick != null || hasMetaFull) {
                        fallbackNotice = FallbackNoticeSpec(
                            kind = FallbackKind.ORIGINAL_WITH_SUBS,
                            audioLanguage = Iso639.toIso6391(originalMeta.groupLanguage),
                            audioTypeLabel = originalMeta.entry.type,
                            subtitleLanguage = pref,
                        )
                        return TrackSelectionOutcome(
                            audioStableId = containerId,
                            textStableId = subPick,
                            subtitlesEnabled = true,
                            fallbackNotice = fallbackNotice,
                        )
                    }
                }
            }
        }

        val dialoguePool = usableContainer.filter { !isCommentaryLabel(it.label) }
        val fallbackPool = dialoguePool.ifEmpty { usableContainer }
        val defaultId = fallbackPool.firstOrNull { it.isContainerDefault }?.stableId
            ?: fallbackPool.minByOrNull { it.globalOrderIndex }?.stableId
        fallbackNotice = FallbackNoticeSpec(
            kind = FallbackKind.CONTAINER_DEFAULT,
            audioLanguage = defaultId?.let { id -> usableContainer.find { it.stableId == id }?.languageTag?.let(Iso639::toIso6391) },
            audioTypeLabel = null,
            subtitleLanguage = null,
        )
        return TrackSelectionOutcome(
            audioStableId = defaultId,
            textStableId = null,
            subtitlesEnabled = false,
            fallbackNotice = fallbackNotice,
        )
    }

    fun rankMetadataForLanguage(
        metadata: List<MappedMetadataAudio>,
        language: String,
        filmLang: String?,
        preferDecodableCodecs: Boolean = false,
    ): List<MappedMetadataAudio> {
        return metadata
            .filter { Iso639.languagesMatch(language, it.groupLanguage) || Iso639.languagesMatch(language, it.entry.language) }
            .sortedWith(
                compareBy<MappedMetadataAudio> { typeRank(it.entry, it.groupLanguage, filmLang) }
                    .thenByDescending { it.entry.default == true }
                    .thenByDescending { parseChannelCount(it.entry.channels) }
                    .thenBy { if (preferDecodableCodecs) codecPreferScore(it.entry.codec) else 0 }
                    .thenBy { it.entry.index },
            )
    }

    private fun containerForPreferredType(
        metadata: List<MappedMetadataAudio>,
        language: String,
        preferredAudioType: String,
        containerAudio: List<ContainerAudioDescriptor>,
    ): String? {
        val langMeta = metadata.filter {
            Iso639.languagesMatch(language, it.groupLanguage) ||
                Iso639.languagesMatch(language, it.entry.language)
        }
        val chosenIndex = langMeta.indexOfFirst { it.entry.type == preferredAudioType }
        if (chosenIndex < 0) return null
        val dialogue = containerAudio.filter { !isCommentaryLabel(it.label) }
        val langContainers = dialogue
            .filter { Iso639.languagesMatch(language, it.languageTag) }
            .sortedBy { it.globalOrderIndex }
        if (langContainers.size == langMeta.size) {
            return langContainers.getOrNull(chosenIndex)?.stableId
        }
        val und = dialogue
            .filter { Iso639.toIso6391(it.languageTag) == null }
            .sortedBy { it.globalOrderIndex }
        if (und.size == metadata.size) {
            val global = metadata.indexOf(langMeta[chosenIndex])
            return und.getOrNull(global)?.stableId
        }
        return null
    }

    private fun pickByContainerLanguage(
        language: String,
        preferredAudioType: String?,
        containerAudio: List<ContainerAudioDescriptor>,
    ): String? {
        val matches = containerAudio
            .filter {
                Iso639.languagesMatch(language, containerLanguage(it)) &&
                    !isCommentaryLabel(it.label)
            }
            .sortedBy { it.globalOrderIndex }
        if (matches.isEmpty()) return null
        if (!preferredAudioType.isNullOrBlank() && matches.size > 1) {
            matches.firstOrNull { labelMatchesType(it.label, preferredAudioType) }?.let { return it.stableId }
        }
        return matches.first().stableId
    }

    private fun containerLanguage(track: ContainerAudioDescriptor): String? =
        Iso639.toIso6391(track.languageTag) ?: Iso639.fromLabel(track.label)

    private fun labelMatchesType(label: String?, type: String): Boolean {
        if (label.isNullOrBlank()) return false
        val text = label.lowercase()
        return when (type) {
            "dub" -> text.contains("dub") || text.contains("дубл")
            "multi_voice" -> text.contains("mvo") || text.contains("многоголос") || text.contains("багатоголос")
            "two_voice" -> text.contains("dvo") || text.contains("двухголос") || text.contains("двохголос")
            "author" -> text.contains("avo") || text.contains("автор")
            "original" -> text.contains("original") || text.contains("оригинал") || text.contains("оригінал")
            "single_voice" -> text.contains(" vo") || text.startsWith("vo")
            else -> false
        }
    }

    private fun typeRank(entry: AudioTrackEntry, groupLang: String, filmLang: String?): Int = when (entry.type) {
        "original" -> if (filmLang != null && Iso639.languagesMatch(filmLang, groupLang)) 0 else 50
        "dub" -> 1
        "multi_voice" -> 2
        "two_voice" -> 3
        "single_voice" -> 4
        "author" -> 5
        else -> 6
    }

    private fun pickContainerForMetadata(
        ranked: List<MappedMetadataAudio>,
        language: String,
        containerAudio: List<ContainerAudioDescriptor>,
        allMetadata: List<MappedMetadataAudio>,
        preferDecodableCodecs: Boolean,
    ): String? {
        if (ranked.isEmpty()) return null
        val dialogue = containerAudio.filter { !isCommentaryLabel(it.label) }
        val langContainers = dialogue
            .filter { Iso639.languagesMatch(language, it.languageTag) }
            .sortedWith(
                compareBy<ContainerAudioDescriptor> { it.globalOrderIndex }
                    .thenBy { if (preferDecodableCodecs) codecPreferScore(it.codecMime) else 0 },
            )
        if (langContainers.isEmpty()) {
            val undContainers = dialogue.filter { Iso639.toIso6391(it.languageTag) == null }
            if (undContainers.size == ranked.size) {
                val meta = ranked.first()
                val idx = ranked.indexOf(meta)
                return undContainers.getOrNull(idx)?.stableId
            }
            return tryMatchByGlobalIndex(ranked.first(), containerAudio, allMetadata)
        }
        for (meta in ranked) {
            val studio = meta.entry.studio
            if (!studio.isNullOrBlank()) {
                val byStudio = langContainers.firstOrNull { c ->
                    c.label?.contains(studio, ignoreCase = true) == true
                }
                if (byStudio != null) return byStudio.stableId
            }
            val nth = ranked.filter {
                Iso639.languagesMatch(language, it.groupLanguage)
            }.indexOf(meta)
            langContainers.getOrNull(nth)?.let { return it.stableId }
        }
        return tryMatchByGlobalIndex(ranked.first(), containerAudio, allMetadata)
    }

    private fun mapSingleMetadataToContainer(
        meta: MappedMetadataAudio,
        containerAudio: List<ContainerAudioDescriptor>,
        allMetadata: List<MappedMetadataAudio>,
        preferDecodableCodecs: Boolean,
    ): String? {
        val lang = Iso639.toIso6391(meta.groupLanguage) ?: Iso639.toIso6391(meta.entry.language)
        if (lang != null) {
            return pickContainerForMetadata(listOf(meta), lang, containerAudio, allMetadata, preferDecodableCodecs)
        }
        return tryMatchByGlobalIndex(meta, containerAudio, allMetadata)
    }

    private fun tryMatchByGlobalIndex(
        meta: MappedMetadataAudio,
        containerAudio: List<ContainerAudioDescriptor>,
        allMetadata: List<MappedMetadataAudio>,
    ): String? {
        val dialogue = containerAudio.filter { !isCommentaryLabel(it.label) }
        if (dialogue.size != allMetadata.size) return null
        val idx = allMetadata.indexOf(meta)
        if (idx < 0) return null
        val chosen = dialogue.getOrNull(idx) ?: return null
        if (isCommentaryLabel(chosen.label)) return null
        return chosen.stableId
    }

    companion object {
        const val FALLBACK_NOTICE_MS = 4000L
    }
}
