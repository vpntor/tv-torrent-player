package org.tvtorrentplayer.tv.ui.details

import org.tvtorrentplayer.tv.search.ReleaseMember

enum class AudioRowRole {
    PLAY,
    CHOOSE,
}

data class AudioRowModel(
    val option: AudioOption,
    val role: AudioRowRole,
    val text: String,
    val checked: Boolean,
    val startsPlayback: Boolean,
)

object AudioChoiceRows {
    const val CHECKED_MARK = "[x] "
    const val OPEN_MARK = "[ ] "

    fun available(member: ReleaseMember): List<AudioOption> =
        TitleAudioOptions.fromMember(member)

    fun present(
        options: List<AudioOption>,
        series: Boolean,
        remembered: AudioOption?,
        settingsLanguage: String,
        optionLabel: (AudioOption) -> String,
        playPrefix: String,
    ): List<AudioRowModel> {
        val chosen = if (series) selected(options, remembered, settingsLanguage) else null
        return options.map { option ->
            val label = optionLabel(option).ifBlank { option.language }
            if (series) {
                val checked = chosen?.id() == option.id()
                AudioRowModel(
                    option = option,
                    role = AudioRowRole.CHOOSE,
                    text = (if (checked) CHECKED_MARK else OPEN_MARK) + label,
                    checked = checked,
                    startsPlayback = false,
                )
            } else {
                AudioRowModel(
                    option = option,
                    role = AudioRowRole.PLAY,
                    text = listOf(playPrefix, label).filter { it.isNotBlank() }.joinToString(" · "),
                    checked = false,
                    startsPlayback = true,
                )
            }
        }
    }

    private fun selected(
        options: List<AudioOption>,
        remembered: AudioOption?,
        settingsLanguage: String,
    ): AudioOption? {
        if (remembered != null) {
            options.firstOrNull { it.id() == remembered.id() }?.let { return it }
            options.firstOrNull { it.language.equals(remembered.language, ignoreCase = true) }
                ?.let { return it }
        }
        if (settingsLanguage.isBlank()) return null
        return options.firstOrNull { it.language.equals(settingsLanguage, ignoreCase = true) }
    }
}
