package org.tvtorrentplayer.tv.ui.search

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.RelativeLayout
import androidx.leanback.widget.SearchBar
import androidx.leanback.widget.SearchEditText
import org.tvtorrentplayer.tv.R

class PinnedSearchBar(context: Context, attrs: AttributeSet?) : SearchBar(context, attrs) {
    private lateinit var editor: SearchEditText
    private var selectionStart = -1
    private var selectionEnd = -1

    override fun onFinishInflate() {
        super.onFinishInflate()

        findViewById<View>(androidx.leanback.R.id.lb_search_bar_speech_orb).visibility = GONE
        val field = findViewById<View>(androidx.leanback.R.id.lb_search_bar_items)
        field.layoutParams = (field.layoutParams as RelativeLayout.LayoutParams).apply {
            removeRule(RelativeLayout.END_OF)
            marginStart = 0
            width = RelativeLayout.LayoutParams.MATCH_PARENT
        }
        field.setBackgroundResource(R.drawable.bg_search_field)
        editor = findViewById(androidx.leanback.R.id.lb_search_text_editor)
        editor.showSoftInputOnFocus = false

        val endPadding = (24 * resources.displayMetrics.density).toInt()
        editor.setPaddingRelative(editor.paddingStart, editor.paddingTop, endPadding, editor.paddingBottom)
        editor.defaultFocusHighlightEnabled = false

        editor.setOnKeyboardDismissListener(null)
        editor.isCursorVisible = false
        editor.setTextColor(context.getColor(R.color.tv_text_primary))
        editor.setHintTextColor(context.getColor(R.color.tv_text_secondary))
        editor.foreground = SearchCaret(editor)

        editor.setOnFocusChangeListener { _, focused ->
            field.isActivated = focused
            if (focused) {
                if (selectionStart in 0..editor.length() && selectionEnd in 0..editor.length()) {
                    editor.setSelection(selectionStart, selectionEnd)
                }
            } else {
                selectionStart = editor.selectionStart
                selectionEnd = editor.selectionEnd
            }
            editor.setTextColor(context.getColor(R.color.tv_text_primary))
            editor.setHintTextColor(context.getColor(R.color.tv_text_secondary))
        }
    }

    fun placeCursor(position: Int) {
        selectionStart = position.coerceIn(0, editor.length())
        selectionEnd = selectionStart
        editor.setSelection(selectionEnd)
        editor.post {
            val offset = editor.selectionEnd
            if (offset >= 0 && editor.isShown) editor.bringPointIntoView(offset)
        }
    }

    override fun setVisibility(visibility: Int) {
        super.setVisibility(if (visibility == GONE) VISIBLE else visibility)
    }
}

private class SearchCaret(private val editor: SearchEditText) : Drawable() {
    private val paint = Paint().apply { color = editor.context.getColor(R.color.tv_accent) }
    private val width = 2f * editor.resources.displayMetrics.density

    override fun draw(canvas: Canvas) {
        val layout = editor.layout ?: return
        val cursor = editor.selectionEnd.coerceIn(0, layout.text.length)
        val left = editor.scrollX + editor.totalPaddingLeft.toFloat()
        val right = editor.scrollX + editor.width - editor.totalPaddingRight - width
        if (right < left) return
        val x = editor.totalPaddingLeft + layout.getPrimaryHorizontal(cursor)
        val start = (x - width / 2).coerceIn(left, right)
        val y = editor.baseline - layout.getLineBaseline(0)
        canvas.drawRect(start, y.toFloat(), start + width, (y + layout.getLineBottom(0)).toFloat(), paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
