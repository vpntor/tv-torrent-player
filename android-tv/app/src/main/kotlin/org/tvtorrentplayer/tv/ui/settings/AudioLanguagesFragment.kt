package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.leanback.app.VerticalGridSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.VerticalGridPresenter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.AudioLanguageCatalog

class AudioLanguagesFragment : VerticalGridSupportFragment() {

    private val supportedCodes = AudioLanguageCatalog.supportedCodes
    private var orderedSelected: MutableList<String> = mutableListOf("en")
    private lateinit var items: ArrayObjectAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val grid = VerticalGridPresenter(FocusHighlight.ZOOM_FACTOR_NONE)
        grid.numberOfColumns = 1
        grid.shadowEnabled = false
        grid.enableChildRoundedCorners(false)
        setGridPresenter(grid)
        items = ArrayObjectAdapter(AudioPresenter())
        adapter = items
        setOnItemViewClickedListener { _, item, _, _ ->
            val list = orderedSelected
            when (val row = item) {
                is LangRow -> toggle(list, row.code)
                is MoveRow -> move(list, row.code, row.up)
                else -> return@setOnItemViewClickedListener
            }
            arguments = bundleOf(ARG_CODES to list.joinToString(","))
            rebuild()
            persist(list)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val raw = arguments?.getString(ARG_CODES).orEmpty()
        orderedSelected = if (raw.isEmpty()) {
            mutableListOf("en")
        } else {
            raw.split(',').filter { it.isNotBlank() }.toMutableList()
        }
        showTitle(true)
        view.setBackgroundColor(requireContext().getColor(R.color.tv_bg))
        rebuild()
    }

    private fun toggle(list: MutableList<String>, code: String) {
        if (code in list) {
            if (list.size > 1) list.remove(code)
        } else {
            list.add(code)
        }
    }

    private fun move(list: MutableList<String>, code: String, up: Boolean) {
        val idx = list.indexOf(code)
        if (idx < 0) return
        val swap = if (up) idx - 1 else idx + 1
        if (swap in list.indices) {
            val tmp = list[swap]
            list[swap] = list[idx]
            list[idx] = tmp
        }
    }

    private fun persist(list: List<String>) {
        lifecycleScope.launch {
            TvApplication.from(requireContext()).settingsRepository.setAudioLanguages(list)
        }
    }

    private fun rebuild() {
        val list = orderedSelected
        items.clear()
        for (code in supportedCodes) {
            val selected = code in list
            val order = list.indexOf(code).takeIf { it >= 0 }?.plus(1)
            items.add(LangRow(code, labelFor(code), selected, order))
            if (selected) {
                items.add(MoveRow(code, up = true))
                items.add(MoveRow(code, up = false))
            }
        }
        title = AudioPickerHeading.line(
            getString(R.string.settings_audio_languages),
            orderedSelected.size,
        )
    }

    private fun labelFor(code: String): String {
        val res = when (code) {
            "ru" -> R.string.lang_name_ru
            "en" -> R.string.lang_name_en
            "uk" -> R.string.lang_name_uk
            "de" -> R.string.lang_name_de
            "fr" -> R.string.lang_name_fr
            "es" -> R.string.lang_name_es
            "it" -> R.string.lang_name_it
            "ja" -> R.string.lang_name_ja
            "ko" -> R.string.lang_name_ko
            "zh" -> R.string.lang_name_zh
            else -> R.string.lang_name_en
        }
        return getString(res) + " ($code)"
    }

    data class LangRow(val code: String, val label: String, val selected: Boolean, val order: Int?)
    data class MoveRow(val code: String, val up: Boolean)

    private class AudioPresenter : Presenter() {
        override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
            val tv = TextView(parent.context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                minWidth = (parent.resources.displayMetrics.widthPixels * 0.46f).toInt()
                setPadding(36, 22, 36, 22)
                textSize = 18f
                setTextColor(parent.context.getColor(R.color.tv_text_primary))
                setBackgroundResource(R.drawable.bg_button_secondary)
            }
            return ViewHolder(tv)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            val tv = viewHolder.view as TextView
            tv.text = when (item) {
                is LangRow -> {
                    val box = if (item.selected) "[x]" else "[ ]"
                    val ord = item.order?.let { "#$it " }.orEmpty()
                    "$box $ord${item.label}"
                }
                is MoveRow -> {
                    val label = if (item.up) {
                        tv.context.getString(R.string.audio_move_up)
                    } else {
                        tv.context.getString(R.string.audio_move_down)
                    }
                    "$label (${item.code})"
                }
                else -> ""
            }
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) {}
    }

    companion object {
        private const val ARG_CODES = "codes"

        fun newInstance(codes: List<String>) = AudioLanguagesFragment().apply {
            arguments = bundleOf(ARG_CODES to codes.joinToString(","))
        }
    }
}
