package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FindAnotherQueryBuilderTest {

    @Test
    fun buildsTitleAndYear() {
        assertEquals("Matrix 1999", FindAnotherQueryBuilder.build("Matrix", null, null, 1999))
    }

    @Test
    fun titleOnlyWhenYearNull() {
        assertEquals("Matrix", FindAnotherQueryBuilder.build("Matrix", null, null, null))
    }

    @Test
    fun fallsBackToDisplayTitle() {
        assertEquals("Raw title 2001", FindAnotherQueryBuilder.build(null, "Raw title", null, 2001))
    }

    @Test
    fun nullWhenNoTitle() {
        assertNull(FindAnotherQueryBuilder.build(null, null, null, null))
    }
}
