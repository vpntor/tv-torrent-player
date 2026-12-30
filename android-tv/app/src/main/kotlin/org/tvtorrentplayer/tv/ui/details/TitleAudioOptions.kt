package org.tvtorrentplayer.tv.ui.details

import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.AudioTrackGroup
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.playback.tracks.Iso639
import org.tvtorrentplayer.tv.search.ReleaseMember

data class AudioOption(
    val language: String,
    val kind: String?,
) {
    fun id(): String = "$language|${kind.orEmpty()}"
}

object TitleAudioKeys {

    fun of(filmKey: String?, infoHash: String?, releaseUrl: String): List<String> {
        val keys = LinkedHashSet<String>()
        filmKey?.trim()?.takeIf { it.isNotEmpty() }?.let { keys += "film:$it" }
        infoHash?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { keys += "hash:$it" }
        releaseUrl.trim().takeIf { it.isNotEmpty() }?.let { keys += "url:$it" }
        if (keys.isEmpty()) keys += "url:unknown"
        return keys.toList()
    }
}

object TitleAudioPlayback {

    fun languages(settings: List<String>, chosen: String?): List<String> {
        val base = settings.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("en") }
        val lang = chosen?.trim().orEmpty()
        if (lang.isEmpty()) return base
        return listOf(lang) + base.filter { !it.equals(lang, ignoreCase = true) }
    }

    fun pick(oneShot: AudioOption?, remembered: AudioOption?, episode: Boolean): AudioOption? {
        usable(oneShot)?.let { return it }
        if (!episode) return null
        return usable(remembered)
    }

    private fun usable(option: AudioOption?): AudioOption? =
        option?.takeIf { it.language.isNotBlank() || !it.kind.isNullOrBlank() }
}

object TitleAudioOptions {

    fun fromMembers(members: List<ReleaseMember>): List<AudioOption> {
        val out = LinkedHashSet<AudioOption>()
        for (member in members) {
            out += fromMember(member)
        }
        return out.toList()
    }

    fun playbackRecord(titleRaw: String, parsed: NormalizedRecord?): NormalizedRecord? {
        if (parsed != null && parsed.audioTracks.isNotEmpty()) return parsed
        val options = fromTitle(titleRaw).filter { it.language.isNotBlank() }
        if (options.isEmpty()) return parsed
        var next = 1
        val groups = options.groupBy { it.language }.map { (language, rows) ->
            AudioTrackGroup(
                language = language,
                tracks = rows.map { row ->
                    AudioTrackEntry(
                        index = next++,
                        language = language,
                        type = row.kind ?: "unknown",
                    )
                },
            )
        }
        return parsed?.copy(audioTracks = groups)
            ?: NormalizedRecord(url = "", audioTracks = groups)
    }

    fun fromMember(member: ReleaseMember): List<AudioOption> {
        val out = LinkedHashSet<AudioOption>()
        out += fromTitle(member.titleRaw)
        out += fromRecord(member.record)
        return out.toList()
    }

    fun fromTitle(titleRaw: String): List<AudioOption> {
        if (titleRaw.isBlank()) return emptyList()
        val kinds = kindRegex.findAll(titleRaw).map { match ->
            Mark(match.range.first, match.range.last + 1, kindOf(match.value))
        }.toList()
        val languages = languageRegex.findAll(titleRaw).mapNotNull { match ->
            val code = languageOf(match.value) ?: return@mapNotNull null
            Mark(match.range.first, match.range.last + 1, code)
        }.filterNot { isSubtitleLanguage(titleRaw, it.start) }.toList()
        val used = HashSet<Int>()
        val options = ArrayList<AudioOption>()
        for ((index, kind) in kinds.withIndex()) {
            val nextKind = kinds.getOrNull(index + 1)?.start
            val language = nearestLanguage(kind, nextKind, languages, used)
                ?: defaultLanguage(kind.label)
            options += AudioOption(language, kind.label)
        }
        if (options.isEmpty()) {
            for (language in languages) {
                options += AudioOption(language.label, null)
            }
        }
        return options.distinct()
    }

    fun fromRecord(record: NormalizedRecord?): List<AudioOption> {
        if (record == null) return emptyList()
        val options = ArrayList<AudioOption>()
        for (group in record.audioTracks) {
            val language = Iso639.toIso6391(group.language).orEmpty()
            if (language.isEmpty()) continue
            if (group.tracks.isEmpty()) {
                options += AudioOption(language, null)
                continue
            }
            for (track in group.tracks) {
                options += AudioOption(language, normalizeType(track.type))
            }
        }
        return options.distinct()
    }

    fun supportsLanguage(member: ReleaseMember, language: String): Boolean {
        if (language.isBlank()) return false
        return fromMember(member).any { it.language.equals(language, ignoreCase = true) }
    }

    fun memberIndex(
        members: List<ReleaseMember>,
        language: String,
        currentIndex: Int,
        playable: (ReleaseMember) -> Boolean = { true },
    ): Int {
        if (members.isEmpty()) return 0
        val current = currentIndex.coerceIn(members.indices)
        if (language.isBlank()) return current
        if (playable(members[current]) && supportsLanguage(members[current], language)) return current
        val found = members.indices.firstOrNull { index ->
            playable(members[index]) && supportsLanguage(members[index], language)
        }
        return found ?: current
    }

    private fun nearestLanguage(
        kind: Mark,
        nextKindStart: Int?,
        languages: List<Mark>,
        used: MutableSet<Int>,
    ): String? {
        val after = languages.filter { language ->
            language.start >= kind.end &&
                language.start - kind.end <= 24 &&
                (nextKindStart == null || language.start < nextKindStart) &&
                language.start !in used
        }
        val before = languages.filter { language ->
            language.end <= kind.start &&
                kind.start - language.end <= 12 &&
                language.start !in used
        }
        val hit = after.minByOrNull { it.start } ?: before.minByOrNull { kind.start - it.end }
        if (hit != null) used += hit.start
        return hit?.label
    }

    private fun defaultLanguage(kind: String): String = when (kind) {
        "dub", "multi_voice", "two_voice", "author", "single_voice" -> "ru"
        else -> ""
    }

    private fun isSubtitleLanguage(title: String, langStart: Int): Boolean {
        val sub = subRegex.findAll(title).lastOrNull { it.range.first < langStart } ?: return false
        val kindBetween = kindRegex.findAll(title).any { match ->
            match.range.first > sub.range.last && match.range.first < langStart
        }
        return !kindBetween
    }

    fun normalizeType(type: String?): String? = when (type?.lowercase()?.trim()) {
        "dub" -> "dub"
        "mvo", "multi_voice" -> "multi_voice"
        "dvo", "two_voice" -> "two_voice"
        "single_voice", "vo" -> "single_voice"
        "avo", "author" -> "author"
        "original" -> "original"
        else -> null
    }

    private fun kindOf(token: String): String {
        val t = token.lowercase()
        return when {
            t.startsWith("dub") || t.startsWith("дубл") || t.startsWith("дубль") -> "dub"
            t.startsWith("mvo") || t.startsWith("много") || t.startsWith("багато") -> "multi_voice"
            t.startsWith("dvo") || t.startsWith("двух") || t.startsWith("двох") -> "two_voice"
            t.startsWith("avo") || t.startsWith("автор") -> "author"
            else -> "original"
        }
    }

    private fun languageOf(token: String): String? {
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

    private data class Mark(val start: Int, val end: Int, val label: String)

    private val kindRegex = Regex(
        """(?i)\bdub\b|дубляж\w*|дублир\w*|дубльов\w*|\bmvo\b|многоголос\w*|багатоголос\w*|\bdvo\b|двухголос\w*|двохголос\w*|\bavo\b|авторск\w*|авторськ\w*|\boriginal\b|оригинал\w*|оригінал\w*""",
    )

    private val languageRegex = Regex(
        """(?i)ukrainian|украинск\w*|українськ\w*|\bukr\b|\buk\b|russian|русск\w*|\brus\b|\bru\b|english|английск\w*|англійськ\w*|\beng\b|\ben\b|german|немецк\w*|німецьк\w*|\bdeu\b|\bger\b|french|французск\w*|французьк\w*|\bfra\b|\bfre\b|spanish|испанск\w*|іспанськ\w*|\bspa\b|italian|итальянск\w*|італійськ\w*|\bita\b|japanese|японск\w*|японськ\w*|\bjpn\b|korean|корейск\w*|корейськ\w*|\bkor\b|chinese|китайск\w*|китайськ\w*|\bzho\b|\bchi\b""",
    )

    private val subRegex = Regex("""(?i)\bsub(?:s|titles)?\b|субтитр\w*""")
}
