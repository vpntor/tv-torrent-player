package org.tvtorrentplayer.tv.ui.playback

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.data.LanguageNames
import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.playback.tracks.AudioTrackLabel
import org.tvtorrentplayer.tv.playback.tracks.ContainerAudioDescriptor
import org.tvtorrentplayer.tv.playback.tracks.ContainerTextDescriptor
import org.tvtorrentplayer.tv.playback.tracks.Iso639
import org.tvtorrentplayer.tv.playback.tracks.TrackStableIds
import org.tvtorrentplayer.tv.playback.tracks.isCommentaryLabel

data class TrackPickerItem(
    val stableId: String,
    val label: String,
    val section: String,
    val isAudio: Boolean,
    val isHeader: Boolean = false,
    val enabled: Boolean = true,
)

class PlaybackTrackPicker(
    private val root: View,
    private val context: Context,
    private val onSelected: (TrackPickerItem) -> Unit,
) {
    private val panel = root.findViewById<View>(R.id.playback_track_picker_panel)
    private val listHost = root.findViewById<LinearLayout>(R.id.playback_track_picker_list)
    private var items: List<TrackPickerItem> = emptyList()
    private var focusIndex = 0
    private var selectedAudio: String? = null
    private var selectedText: String? = null
    private var subsOff = true

    var visible: Boolean
        get() = panel.visibility == View.VISIBLE
        set(value) {
            panel.visibility = if (value) View.VISIBLE else View.GONE
            if (value && items.isNotEmpty()) {
                if (focusIndex !in selectableItems().indices) focusIndex = 0
                renderList()
            }
        }

    fun focusAudio(stableId: String?) {
        val index = selectableItems().indexOfFirst { it.isAudio && it.stableId == stableId }
        focusIndex = index.coerceAtLeast(0)
    }

    fun bind(
        record: NormalizedRecord?,
        containerAudio: List<ContainerAudioDescriptor>,
        containerText: List<ContainerTextDescriptor>,
        selectedAudioId: String?,
        selectedTextId: String?,
        subtitlesOff: Boolean,
        availableAudio: Set<String>,
    ) {
        val built = mutableListOf<TrackPickerItem>()
        val audioByLang = containerAudio.groupBy { AudioTrackLabel.language(it) ?: "und" }
        for ((lang, tracks) in audioByLang) {
            val header = LanguageNames.displayName(context, lang.takeIf { it != "und" })
            built += TrackPickerItem(
                "",
                header,
                context.getString(R.string.track_picker_audio_section),
                true,
                isHeader = true,
            )
            for (track in tracks) {
                val meta = findMetadataForContainer(record, track, containerAudio)
                val label = formatAudioLabel(track, meta)
                built += TrackPickerItem(track.stableId, label, header, true, enabled = track.stableId in availableAudio)
            }
        }
        val textByLang = containerText.groupBy { Iso639.toIso6391(it.languageTag) ?: "und" }
        built += TrackPickerItem(
            "",
            context.getString(R.string.track_picker_subs_section),
            "",
            false,
            isHeader = true,
        )
        built += TrackPickerItem(
            TrackStableIds.SUBS_OFF,
            context.getString(R.string.track_subs_off),
            context.getString(R.string.track_picker_subs_section),
            false,
        )
        for ((lang, tracks) in textByLang) {
            val header = LanguageNames.displayName(context, lang.takeIf { it != "und" })
            built += TrackPickerItem("", header, context.getString(R.string.track_picker_subs_section), false, isHeader = true)
            for (track in tracks) {
                val type = when {
                    track.isForced -> context.getString(R.string.track_sub_type_forced)
                    track.isSdh -> context.getString(R.string.track_sub_type_sdh)
                    else -> context.getString(R.string.track_sub_type_full)
                }
                val label = "$type — ${track.label ?: header}"
                built += TrackPickerItem(track.stableId, label, header, false)
            }
        }
        if (items == built && selectedAudio == selectedAudioId && selectedText == selectedTextId && subsOff == subtitlesOff) return
        val focusedId = selectableItems().getOrNull(focusIndex)?.stableId
        items = built
        selectedAudio = selectedAudioId
        selectedText = selectedTextId
        subsOff = subtitlesOff
        if (visible) {
            focusIndex = selectableItems().indexOfFirst { it.stableId == focusedId }.coerceAtLeast(0)
            renderList()
        }
    }

    private fun selectableItems(): List<TrackPickerItem> =
        items.filter { it.enabled && !it.isHeader && it.stableId.isNotEmpty() }

    private fun renderList() {
        listHost.removeAllViews()
        val inflater = LayoutInflater.from(context)
        items.forEach { item ->
            val row = inflater.inflate(R.layout.item_track_picker_row, listHost, false) as TextView
            if (item.isHeader) {
                row.text = item.label
                row.isFocusable = false
                row.isFocusableInTouchMode = false
                row.setTextColor(0xFFCCCCCC.toInt())
                row.textSize = 16f
                listHost.addView(row)
                return@forEach
            }
            if (!item.enabled) {
                row.text = context.getString(R.string.track_unavailable, item.label)
                row.isFocusable = false
                row.isEnabled = false
                row.setTextColor(0xFFAAAAAA.toInt())
                listHost.addView(row)
                return@forEach
            }
            val selected = when {
                item.isAudio -> item.stableId == selectedAudio
                item.stableId == TrackStableIds.SUBS_OFF -> subsOff
                else -> item.stableId == selectedText
            }
            row.text = if (selected) "✓ ${item.label}" else item.label
            if (selected) row.setTextColor(0xFFFFD54F.toInt())
            row.setOnClickListener { onSelected(item) }
            row.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) v.setBackgroundColor(0x66FFFFFF)
                else v.setBackgroundResource(android.R.color.transparent)
            }
            listHost.addView(row)
        }
        panel.post { if (visible) focusCurrent() }
    }

    fun onKeyNavigate(up: Boolean): Boolean {
        if (!visible || items.isEmpty()) return false
        val selectable = selectableItems()
        if (selectable.isEmpty()) return false
        focusIndex = (focusIndex + if (up) -1 else 1).coerceIn(0, selectable.lastIndex)
        focusCurrent()
        return true
    }

    fun onKeyOk(): Boolean {
        if (!visible) return false
        selectableItems().getOrNull(focusIndex)?.let { onSelected(it) }
        return true
    }

    private fun focusCurrent() {
        val target = selectableItems().getOrNull(focusIndex) ?: return
        var selectableRow = 0
        for (i in 0 until listHost.childCount) {
            val child = listHost.getChildAt(i) as TextView
            if (!child.isFocusable) continue
            if (selectableRow == focusIndex) {
                child.requestFocus()
                return
            }
            selectableRow++
        }
    }

    private fun findMetadataForContainer(
        record: NormalizedRecord?,
        track: ContainerAudioDescriptor,
        all: List<ContainerAudioDescriptor>,
    ): AudioTrackEntry? {
        if (record == null || isCommentaryLabel(track.label)) return null
        val lang = AudioTrackLabel.language(track)
        val group = record.audioTracks.firstOrNull { Iso639.languagesMatch(lang ?: "", it.language) }
        val nth = all.filter { AudioTrackLabel.language(it) == lang }.indexOf(track)
        return group?.tracks?.getOrNull(nth)
    }

    private fun formatAudioLabel(track: ContainerAudioDescriptor, meta: AudioTrackEntry?): String {
        val type = meta?.type?.takeUnless { it == "unknown" }?.let(::typeLabel)
        val codec = track.codecMime?.substringAfter('/')?.uppercase()
        return AudioTrackLabel.format(track, type, meta?.studio, codec)
    }

    private fun typeLabel(type: String): String = when (type) {
        "original" -> context.getString(R.string.track_audio_type_original)
        "dub" -> context.getString(R.string.track_audio_type_dub)
        "multi_voice" -> context.getString(R.string.track_audio_type_multi_voice)
        "two_voice" -> context.getString(R.string.track_audio_type_two_voice)
        "single_voice" -> context.getString(R.string.track_audio_type_single_voice)
        "author" -> context.getString(R.string.track_audio_type_author)
        else -> context.getString(R.string.track_audio_type_unknown)
    }
}
