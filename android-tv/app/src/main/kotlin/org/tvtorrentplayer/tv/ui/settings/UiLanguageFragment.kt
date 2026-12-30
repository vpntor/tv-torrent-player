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
import org.tvtorrentplayer.tv.ui.UiLanguageTags
import org.tvtorrentplayer.tv.ui.UiLocale

class UiLanguageFragment : VerticalGridSupportFragment() {

    private lateinit var items: ArrayObjectAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val grid = VerticalGridPresenter(FocusHighlight.ZOOM_FACTOR_NONE)
        grid.numberOfColumns = 1
        grid.shadowEnabled = false
        grid.enableChildRoundedCorners(false)
        setGridPresenter(grid)
        items = ArrayObjectAdapter(LangPresenter())
        adapter = items
        setOnItemViewClickedListener { _, item, _, _ ->
            val opt = item as? LangOption ?: return@setOnItemViewClickedListener
            if (opt.tag == UiLocale.read(requireContext())) return@setOnItemViewClickedListener
            lifecycleScope.launch {
                val app = TvApplication.from(requireContext())
                app.settingsRepository.setUiLanguage(opt.tag)
                app.applyLocale(opt.tag)
                val host = activity
                if (host != null && !host.isFinishing) host.recreate()
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showTitle(true)
        view.setBackgroundColor(requireContext().getColor(R.color.tv_bg))
        val tag = UiLanguageTags.normalize(UiLocale.read(requireContext()))
        val english = getString(R.string.settings_language_en)
        val russian = getString(R.string.settings_language_ru)
        val ukrainian = getString(R.string.settings_language_uk)
        items.clear()
        items.add(LangOption(UiLanguageTags.ENGLISH, english, tag == UiLanguageTags.ENGLISH))
        items.add(LangOption(UiLanguageTags.RUSSIAN, russian, tag == UiLanguageTags.RUSSIAN))
        items.add(LangOption(UiLanguageTags.UKRAINIAN, ukrainian, tag == UiLanguageTags.UKRAINIAN))
        val selectedLabel = when (tag) {
            UiLanguageTags.RUSSIAN -> russian
            UiLanguageTags.UKRAINIAN -> ukrainian
            else -> english
        }
        title = UiLanguageHeading.line(getString(R.string.settings_ui_language), selectedLabel)
    }

    data class LangOption(val tag: String, val label: String, val selected: Boolean)

    private class LangPresenter : Presenter() {
        override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
            val tv = TextView(parent.context).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                minWidth = (parent.resources.displayMetrics.widthPixels * 0.46f).toInt()
                setPadding(36, 24, 36, 24)
                textSize = 20f
                setTextColor(parent.context.getColor(R.color.tv_text_primary))
                setBackgroundResource(R.drawable.bg_button_secondary)
            }
            return ViewHolder(tv)
        }

        override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
            val opt = item as LangOption
            val prefix = if (opt.selected) "[x] " else "[ ] "
            (viewHolder.view as TextView).text = prefix + opt.label
        }

        override fun onUnbindViewHolder(viewHolder: ViewHolder) {}
    }

    companion object {
        private const val ARG_TAG = "tag"

        fun newInstance(tag: String) = UiLanguageFragment().apply {
            arguments = bundleOf(ARG_TAG to tag)
        }
    }
}
