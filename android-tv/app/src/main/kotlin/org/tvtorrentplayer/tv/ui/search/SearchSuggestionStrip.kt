package org.tvtorrentplayer.tv.ui.search

import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.tvtorrentplayer.tv.R

class SearchSuggestionStrip(context: Context) : HorizontalScrollView(context) {

    var onSuggestion: (String) -> Unit = {}

    private val row: LinearLayout
    private val keys = SearchKeyboardSize(resources)
    private var shown: List<String> = emptyList()

    init {
        id = R.id.search_suggestion_strip
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        overScrollMode = OVER_SCROLL_NEVER
        visibility = GONE
        row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun setSuggestions(suggestions: List<String>): Boolean {
        if (suggestions == shown) return false
        val focusedText = (findFocus() as? TextView)?.text?.toString()
        val hadFocus = findFocus() != null
        shown = suggestions.toList()
        row.removeAllViews()
        if (suggestions.isEmpty()) {
            visibility = GONE
            return hadFocus
        }
        visibility = VISIBLE
        row.addView(label())
        suggestions.forEachIndexed { index, text ->
            row.addView(chip(text, first = index == 0))
        }
        if (hadFocus) {
            val match = (0 until row.childCount)
                .map { row.getChildAt(it) }
                .firstOrNull { view ->
                    view is TextView && view.isFocusable && view.text.toString() == focusedText
                }
            (match ?: row.findViewById(R.id.search_suggestion_first) ?: row.getChildAt(0)).requestFocus()
        }
        return false
    }

    private fun label(): TextView {
        return TextView(context).apply {
            text = context.getString(R.string.search_suggestions_strip)
            gravity = Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(context.getColor(R.color.tv_text_secondary))
            isFocusable = false
            isFocusableInTouchMode = false
            includeFontPadding = false
            setPadding(dp(4), 0, dp(8), 0)
        }
    }

    private fun chip(text: String, first: Boolean): TextView {
        return TextView(context).apply {
            this.text = text
            if (first) id = R.id.search_suggestion_first
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(chipTextColors())
            setBackgroundResource(R.drawable.bg_search_key)
            contentDescription = context.getString(R.string.search_suggestion, text)
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            minHeight = keys.height
            minWidth = dp(48)
            maxWidth = dp(280)
            minimumWidth = 0
            ellipsize = TextUtils.TruncateAt.END
            setSingleLine(true)
            includeFontPadding = false
            setPadding(dp(14), 0, dp(14), 0)
            nextFocusDownId = R.id.search_lang_en
            nextFocusUpId = androidx.leanback.R.id.lb_search_text_editor
            setOnClickListener { onSuggestion(text) }
            setOnFocusChangeListener { view, hasFocus ->
                if (!hasFocus) return@setOnFocusChangeListener
                val left = (view.left - dp(8)).coerceAtLeast(0)
                smoothScrollTo(left, 0)
            }
        }.also { chip ->
            chip.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                keys.height,
            ).apply {
                setMargins(keys.margin, keys.margin, keys.margin, keys.margin)
            }
        }
    }

    private fun chipTextColors(): ColorStateList {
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

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
