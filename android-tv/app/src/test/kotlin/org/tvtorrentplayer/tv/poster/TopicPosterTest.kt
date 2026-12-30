package org.tvtorrentplayer.tv.poster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopicPosterTest {

    @Test
    fun rightAlignedPictureIsTheFilmImage() {
        val html = """
            <table><tr><td><div class="post_body">
            <var class="postImg" title="https://cdn.example/smile-not-used.jpg"></var>
            <var class="postImg postImgAligned img-right" title="https://example.org/posters/film.jpg"></var>
            </div></td></tr></table>
        """.trimIndent()
        assertEquals("https://example.org/posters/film.jpg", TopicPoster.imageUrl(html))
    }

    @Test
    fun spoilerScreenshotIsNotTheFilmImage() {
        val html = """
            <div class="post_body">
            <div class="sp-wrap"><var class="postImg postImgAligned img-right" title="https://example.org/shot.jpg"></var></div>
            <var class="postImg" title="https://example.org/posters/film.png"></var>
            </div>
        """.trimIndent()
        assertEquals("https://example.org/posters/film.png", TopicPoster.imageUrl(html))
    }

    @Test
    fun smiliesAndAPageWithNoPictureStayEmpty() {
        val smilies = """
            <div class="post_body">
            <var class="postImg" title="https://rutracker.org/forum/images/smilies/smile.gif"></var>
            </div>
        """.trimIndent()
        assertNull(TopicPoster.imageUrl(smilies))
        assertNull(TopicPoster.imageUrl("<div class=\"post_body\">No picture</div>"))
        assertNull(TopicPoster.imageUrl(""))
    }

    @Test
    fun protocolRelativePosterBecomesHttps() {
        val html = """
            <tbody id="post_1"><tr><td><div class="post_body">
            <var class="postImg postImgAligned img-right" title="//cdn.example/p.webp"></var>
            </div></td></tr></tbody>
        """.trimIndent()
        assertEquals("https://cdn.example/p.webp", TopicPoster.imageUrl(html))
    }
}
