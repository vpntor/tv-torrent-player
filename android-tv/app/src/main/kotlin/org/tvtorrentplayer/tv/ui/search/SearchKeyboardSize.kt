package org.tvtorrentplayer.tv.ui.search

import android.content.res.Resources
import org.tvtorrentplayer.tv.R

internal class SearchKeyboardSize(screenHeightDp: Int, private val density: Float, headerHeight: Int) {
    constructor(resources: Resources) : this(
        resources.configuration.screenHeightDp,
        resources.displayMetrics.density,
        resources.getDimensionPixelSize(R.dimen.search_header_height),
    )

    private fun dp(value: Int) = (value * density).toInt()

    val padding = dp(8)
    val bottomPadding = padding + dp(6)
    val margin = dp(3)

    private val available = dp(screenHeightDp) - headerHeight - padding - bottomPadding
    val height = (available / ROWS - 2 * margin).coerceIn(1, dp(40))

    private companion object {
        const val ROWS = 7
    }
}
