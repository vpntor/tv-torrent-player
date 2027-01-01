package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchInputLanguageTest {

    @Test
    fun toggleSwitchesBetweenEnglishAndRussian() {
        assertEquals(
            SearchInputLanguage.Russian,
            SearchInputLanguageSwitch.toggle(SearchInputLanguage.English),
        )
        assertEquals(
            SearchInputLanguage.English,
            SearchInputLanguageSwitch.toggle(SearchInputLanguage.Russian),
        )
    }

    @Test
    fun codeIsTheKeyboardLabel() {
        assertEquals("EN", SearchInputLanguageSwitch.code(SearchInputLanguage.English))
        assertEquals("RU", SearchInputLanguageSwitch.code(SearchInputLanguage.Russian))
    }

    @Test
    fun englishRowsAreQwerty() {
        val rows = SearchInputLanguageSwitch.letterRows(SearchInputLanguage.English)
        assertEquals("qwertyuiop", rows[0].joinToString(""))
        assertEquals("asdfghjkl", rows[1].joinToString(""))
        assertEquals("zxcvbnm", rows[2].joinToString(""))
        assertEquals(26, rows.flatten().size)
    }

    @Test
    fun russianRowsAreJcuken() {
        val rows = SearchInputLanguageSwitch.letterRows(SearchInputLanguage.Russian)
        assertEquals("йцукенгшщзхъ", rows[0].joinToString(""))
        assertEquals("фывапролджэ", rows[1].joinToString(""))
        assertEquals("ячсмитьбюё", rows[2].joinToString(""))
        assertEquals(33, rows.flatten().size)
    }

    @Test
    fun letterRowsDoNotShareCharacters() {
        val english = SearchInputLanguageSwitch.letterRows(SearchInputLanguage.English).flatten().toSet()
        val russian = SearchInputLanguageSwitch.letterRows(SearchInputLanguage.Russian).flatten().toSet()
        assertTrue(english.none { it in russian })
        assertTrue("q" in english)
        assertTrue("й" in russian)
        assertTrue("ё" in russian)
    }

    @Test
    fun insertionAtTheFirstPositionPrependsText() {
        val edit = SearchInputLanguageSwitch.apply("squirel", 0, 0, SearchKey.Glyph("1"))
        assertEquals(SearchFieldEdit("1squirel", 1), edit)
    }

    @Test
    fun missingSelectionDefaultsToTheEnd() {
        val edit = SearchInputLanguageSwitch.apply("abcd", -1, -1, SearchKey.Glyph("e"))
        assertEquals(SearchFieldEdit("abcde", 5), edit)
    }

    @Test
    fun glyphInsertsAtTheCursor() {
        val edit = SearchInputLanguageSwitch.apply("ма", 1, 1, SearchKey.Glyph("й"))
        assertEquals(SearchFieldEdit("мйа", 2), edit)
    }

    @Test
    fun glyphReplacesASelection() {
        val edit = SearchInputLanguageSwitch.apply("qwer", 1, 3, SearchKey.Glyph("й"))
        assertEquals(SearchFieldEdit("qйr", 2), edit)
    }

    @Test
    fun backspaceDeletesTheCharacterBeforeTheCursor() {
        val edit = SearchInputLanguageSwitch.apply("йц", 2, 2, SearchKey.Backspace)
        assertEquals(SearchFieldEdit("й", 1), edit)
    }

    @Test
    fun backspaceDeletesASelection() {
        val edit = SearchInputLanguageSwitch.apply("йцу", 0, 2, SearchKey.Backspace)
        assertEquals(SearchFieldEdit("у", 0), edit)
    }

    @Test
    fun backspaceAtTheStartLeavesTextIntact() {
        val edit = SearchInputLanguageSwitch.apply("squirel", 0, 0, SearchKey.Backspace)
        assertEquals(SearchFieldEdit("squirel", 0), edit)
    }

    @Test
    fun backspaceDoesNotSplitSurrogatePairs() {
        val edit = SearchInputLanguageSwitch.apply("a🎬b", 3, 3, SearchKey.Backspace)
        assertEquals(SearchFieldEdit("ab", 1), edit)
    }

    @Test
    fun reversedSelectionIsReplacedAtItsLeftBoundary() {
        val edit = SearchInputLanguageSwitch.apply("abcd", 3, 1, SearchKey.Glyph("Ж"))
        assertEquals(SearchFieldEdit("aЖd", 2), edit)
    }

    @Test
    fun clearEmptiesTheField() {
        val edit = SearchInputLanguageSwitch.apply("squirel", 0, 0, SearchKey.Clear)
        assertEquals(SearchFieldEdit("", 0), edit)
    }

    @Test
    fun submitIsNotAnEdit() {
        assertNull(SearchInputLanguageSwitch.apply("й", 1, 1, SearchKey.Submit))
    }
}
