package org.tvtorrentplayer.tv.poster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicBlurbTest {

    @Test
    fun descriptionLabelStopsBeforeTheNextField() {
        val html = """
            <div class="post_body">
            <span class="post-b">Режиссер</span>: Jane Example<br>
            <span class="post-b">Описание</span>: Короткое описание примерного фильма.<br>
            <span class="post-b">Возраст</span>: 16+<br>
            </div>
        """.trimIndent()
        assertEquals(
            "Короткое описание примерного фильма.",
            TopicBlurb.description(html),
        )
    }

    @Test
    fun spoilerAndMissingLabelStayEmpty() {
        val spoiler = """
            <div class="post_body">
            <div class="sp-wrap"><span class="post-b">Описание</span>: Скрытый текст.</div>
            <span class="post-b">Качество</span>: WEBRip
            </div>
        """.trimIndent()
        assertNull(TopicBlurb.description(spoiler))
        assertNull(TopicBlurb.description("<div class=\"post_body\">Нет поля</div>"))
    }

    @Test
    fun longPlotIsCutOnAWord() {
        val sentence = "слово ".repeat(80).trim()
        val html = """
            <div class="post_body"><b>Description:</b> $sentence<br></div>
        """.trimIndent()
        val text = TopicBlurb.description(html).orEmpty()
        assertTrue(text.endsWith("…"))
        assertTrue(text.length < sentence.length)
        assertEquals("слово", text.removeSuffix("…").trim().substringAfterLast(' '))
    }

    @Test
    fun runtimeIsTheDurationField() {
        val html = """
            <div class="post_body">
            <span class="post-b">Год выпуска</span>: 2021<br>
            <span class="post-b">Продолжительность</span>: 01:58:00<br>
            <span class="post-b">Описание</span>: Короткое описание.
            </div>
        """.trimIndent()
        assertEquals("01:58:00", TopicBlurb.runtime(html))
    }

    @Test
    fun missingRuntimeStaysEmpty() {
        val html = """
            <div class="post_body"><span class="post-b">Качество</span>: WEBRip</div>
        """.trimIndent()
        assertNull(TopicBlurb.runtime(html))
    }
}
