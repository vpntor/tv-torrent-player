package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchKeyboardSizeTest {
    @Test
    fun keepsPreferredSizeWhenAllRowsFit() {
        for (height in listOf(440, 540, 720)) {
            assertEquals(40, SearchKeyboardSize(height, 1f, 96).height)
        }
    }

    @Test
    fun leavesHeaderVisibleWithSuggestionsAndLargeDisplayScale() {
        for (density in listOf(1f, 1.33125f, 2f, 3f)) {
            val header = (96 * density + 0.5f).toInt()
            for (height in 320..439) {
                val keys = SearchKeyboardSize(height, density, header)
                for (language in SearchInputLanguage.entries) {
                    val rows = SearchInputLanguageSwitch.letterRows(language).size + 4
                    val board = keys.padding + keys.bottomPadding + rows * (keys.height + 2 * keys.margin)
                    assertTrue(keys.height >= 22 * density)
                    assertTrue(header + board <= height * density)
                }
            }
        }
    }

    @Test
    fun roundsDownToWholePixels() {
        assertEquals(50, SearchKeyboardSize(336, 2f, 192).height)
    }
}
