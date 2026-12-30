package org.tvtorrentplayer.tv.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbTrailerClientTest {

    @Test
    fun imdbLookupReturnsTheInterfaceLanguage() {
        val urls = mutableListOf<String>()
        val client = TmdbTrailerClient { url ->
            urls += url
            when {
                url.contains("/find/") -> """{"movie_results":[{"id":603}]}"""
                url.contains("/videos") -> """
                    {"results":[
                      {"iso_639_1":"ru","key":"ruOne","site":"YouTube","type":"Trailer","official":true},
                      {"iso_639_1":"en","key":"enOne","site":"YouTube","type":"Trailer","official":true}
                    ]}
                """.trimIndent()
                else -> ""
            }
        }
        assertEquals("enOne", client.youtubeKey("secret", TrailerTarget.Imdb("tt0133093"), "en"))
        assertTrue(urls.none { it.contains("secret").not() })
        assertTrue(urls.any { it.contains("secret") })
    }

    @Test
    fun twoDifferentSearchHitsAreRefused() {
        val client = TmdbTrailerClient {
            """
            {"results":[
              {"id":1,"title":"Одиссея","release_date":"2026-01-01","original_title":"Одиссея"},
              {"id":2,"title":"Одиссея","release_date":"2026-02-01","original_title":"Одиссея"}
            ]}
            """.trimIndent()
        }
        assertNull(client.youtubeKey("secret", TrailerTarget.TitleYear("Одиссея", 2026), "ru"))
    }

    @Test
    fun oneMatchingTitleReturnsItsTrailer() {
        val client = TmdbTrailerClient { url ->
            when {
                url.contains("/search/movie") -> """
                    {"results":[
                      {"id":9,"title":"Другой","release_date":"2026-01-01","original_title":"Other"},
                      {"id":8,"title":"Одиссея","release_date":"2026-07-01","original_title":"The Odyssey"}
                    ]}
                """.trimIndent()
                url.contains("/search/tv") -> """{"results":[]}"""
                url.contains("/movie/8/videos") -> """
                    {"results":[{"iso_639_1":"ru","key":"ruTrailer","site":"YouTube","type":"Trailer","official":true}]}
                """.trimIndent()
                else -> ""
            }
        }
        assertEquals("ruTrailer", client.youtubeKey("secret", TrailerTarget.TitleYear("Одиссея", 2026), "ru"))
    }
}
