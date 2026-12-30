package org.tvtorrentplayer.tv.ui.search

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.tvtorrentplayer.tv.R

class SearchKeyboardView(context: Context) : LinearLayout(context) {

    var onKey: (SearchKey) -> Unit = {}
    var onSuggestion: (String) -> Unit = {}

    private var language: SearchInputLanguage = SearchInputLanguage.English
    private var holdingFocus = false
    private val strip = SearchSuggestionStrip(context)
    private val letterHost: LinearLayout
    private val englishKey: TextView
    private val russianKey: TextView

    init {
        orientation = VERTICAL
        id = R.id.search_keyboard
        visibility = GONE
        isFocusable = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        setBackgroundResource(R.drawable.bg_search_keyboard)
        val pad = dp(8)
        setPadding(pad, pad, pad, pad + dp(6))
        strip.onSuggestion = { text -> onSuggestion(text) }
        addView(
            strip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        englishKey = languageKey(SearchInputLanguage.English, R.id.search_lang_en)
        russianKey = languageKey(SearchInputLanguage.Russian, R.id.search_lang_ru)
        addView(languageRow())
        letterHost = LinearLayout(context).apply {
            orientation = VERTICAL
            id = R.id.search_keyboard_letters
        }
        addView(
            letterHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        addView(glyphRow(SearchInputLanguageSwitch.digits()))
        addView(actionRow())
        showLanguage(SearchInputLanguage.English)
    }

    fun keepsVisible(): Boolean = holdingFocus

    fun setSuggestions(suggestions: List<String>) {
        val stripHadFocus = strip.findFocus() != null
        if (stripHadFocus) holdingFocus = true
        try {
            val moveToKeys = strip.setSuggestions(suggestions)
            val up = if (strip.visibility == VISIBLE) R.id.search_suggestion_first else View.NO_ID
            englishKey.nextFocusUpId = up
            russianKey.nextFocusUpId = up
            if (moveToKeys) englishKey.requestFocus()
        } finally {
            holdingFocus = false
        }
    }

    private fun languageRow(): LinearLayout {
        val row = row()
        row.addView(englishKey, fixedKey(72))
        row.addView(bar())
        row.addView(russianKey, fixedKey(72))
        row.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
        return row
    }

    private fun languageKey(language: SearchInputLanguage, viewId: Int): TextView {
        return keyFace(SearchInputLanguageSwitch.code(language)).apply {
            id = viewId
            contentDescription = when (language) {
                SearchInputLanguage.English -> context.getString(R.string.search_lang_english)
                SearchInputLanguage.Russian -> context.getString(R.string.search_lang_russian)
            }
            setOnClickListener { choose(language) }
        }
    }

    private fun choose(next: SearchInputLanguage) {
        if (next == language) return
        showLanguage(next)
    }

    private fun showLanguage(next: SearchInputLanguage) {
        language = next
        englishKey.isSelected = next == SearchInputLanguage.English
        russianKey.isSelected = next == SearchInputLanguage.Russian
        letterHost.removeAllViews()
        for (letters in SearchInputLanguageSwitch.letterRows(next)) {
            letterHost.addView(glyphRow(letters))
        }
    }

    private fun glyphRow(letters: List<String>): LinearLayout {
        val row = row()
        for (letter in letters) {
            val key = SearchKey.Glyph(letter)
            row.addView(keyFace(letter).apply { setOnClickListener { onKey(key) } }, weightKey())
        }
        return row
    }

    private fun actionRow(): LinearLayout {
        val row = row()
        row.addView(
            keyFace(context.getString(R.string.search_key_space)).apply {
                setOnClickListener { onKey(SearchKey.Glyph(" ")) }
            },
            weightKey(),
        )
        row.addView(
            keyFace(context.getString(R.string.search_key_clear)).apply {
                setOnClickListener { onKey(SearchKey.Clear) }
            },
            fixedKey(148),
        )
        row.addView(
            keyFace(context.getString(R.string.search_key_delete)).apply {
                setOnClickListener { onKey(SearchKey.Backspace) }
            },
            fixedKey(112),
        )
        row.addView(
            keyFace(context.getString(R.string.search_key_submit)).apply {
                setOnClickListener { onKey(SearchKey.Submit) }
            },
            fixedKey(120),
        )
        return row
    }

    private fun keyFace(label: String): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(keyTextColors())
            setBackgroundResource(R.drawable.bg_search_key)
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            minHeight = dp(40)
            minimumWidth = 0
            includeFontPadding = false
        }
    }

    private fun keyTextColors(): ColorStateList {
        return ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_selected),
                intArrayOf(),
            ),
            intArrayOf(
                context.getColor(R.color.tv_text_on_accent),
                context.getColor(R.color.tv_text_primary),
            ),
        )
    }

    private fun row(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun bar(): TextView {
        return TextView(context).apply {
            text = "|"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(context.getColor(R.color.tv_text_secondary))
            isFocusable = false
            includeFontPadding = false
        }
    }

    private fun weightKey(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, dp(40), 1f).withKeyMargin()
    }

    private fun fixedKey(widthDp: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(dp(widthDp), dp(40)).withKeyMargin()
    }

    private fun LinearLayout.LayoutParams.withKeyMargin(): LinearLayout.LayoutParams {
        val margin = dp(3)
        setMargins(margin, margin, margin, margin)
        return this
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
