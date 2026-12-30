package org.tvtorrentplayer.tv.ui

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup
import kotlin.math.max
import org.tvtorrentplayer.tv.R

object ChipWrap {
    fun rows(widths: List<Int>, maxWidth: Int, gap: Int): List<List<Int>> {
        if (widths.isEmpty()) return emptyList()
        if (maxWidth <= 0) return listOf(widths.indices.toList())
        val out = ArrayList<List<Int>>()
        var row = ArrayList<Int>()
        var used = 0
        for (i in widths.indices) {
            val width = widths[i].coerceAtLeast(0)
            val needed = if (row.isEmpty()) width else used + gap + width
            if (row.isNotEmpty() && needed > maxWidth) {
                out.add(row)
                row = arrayListOf(i)
                used = width
            } else {
                row.add(i)
                used = needed
            }
        }
        if (row.isNotEmpty()) out.add(row)
        return out
    }
}

class ChipWrapLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {

    private val gap = (8 * resources.displayMetrics.density).toInt()
    private val contentWidthPx: Int
        get() {
            val density = resources.displayMetrics.density
            val sidebar = resources.getDimension(R.dimen.sidebar_width)
            val rowPad = 20 * density
            return (resources.displayMetrics.widthPixels - sidebar - rowPad).toInt().coerceAtLeast(1)
        }

    init {
        isFocusable = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        clipToPadding = false
        clipChildren = false
        layoutParams = LayoutParams(contentWidthPx, LayoutParams.WRAP_CONTENT)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        val specWidth = MeasureSpec.getSize(widthMeasureSpec)
        val cap = contentWidthPx
        val maxWidth = when {
            mode == MeasureSpec.UNSPECIFIED || specWidth <= 0 -> cap
            else -> specWidth.coerceAtMost(cap)
        }
        val childSpecW = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST)
        val childSpecH = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val widths = ArrayList<Int>(childCount)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) {
                widths.add(0)
                continue
            }
            measureChild(child, childSpecW, childSpecH)
            widths.add(child.measuredWidth)
        }
        val rows = ChipWrap.rows(widths, maxWidth, gap)
        var height = 0
        for ((rowIndex, row) in rows.withIndex()) {
            var rowHeight = 0
            for (childIndex in row) {
                val child = getChildAt(childIndex)
                if (child.visibility == GONE) continue
                rowHeight = max(rowHeight, child.measuredHeight)
            }
            if (rowIndex > 0) height += gap
            height += rowHeight
        }
        setMeasuredDimension(maxWidth, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxWidth = (r - l).takeIf { it > 0 } ?: contentWidthPx
        val widths = (0 until childCount).map { index ->
            val child = getChildAt(index)
            if (child.visibility == GONE) 0 else child.measuredWidth
        }
        var y = 0
        for ((rowIndex, row) in ChipWrap.rows(widths, maxWidth, gap).withIndex()) {
            var x = 0
            var rowHeight = 0
            for (childIndex in row) {
                val child = getChildAt(childIndex)
                if (child.visibility == GONE) continue
                if (x > 0) x += gap
                child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
                x += child.measuredWidth
                rowHeight = max(rowHeight, child.measuredHeight)
            }
            if (rowIndex > 0 || rowHeight > 0) y += rowHeight + gap
        }
    }
}
