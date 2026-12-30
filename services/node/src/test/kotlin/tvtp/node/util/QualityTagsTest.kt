package tvtp.node.util

import kotlin.test.Test
import kotlin.test.assertEquals

class QualityTagsTest {

    @Test
    fun blankTitleReturnsEmptyList() {
        assertEquals(emptyList(), extractQualityTags(""))
        assertEquals(emptyList(), extractQualityTags("   "))
    }

    @Test
    fun duneTitleContainsWebDl2160pAndHdr() {
        assertEquals(
            listOf("WEB-DL", "2160P", "HDR"),
            extractQualityTags("Dune: Part Two (2024) WEB-DL 2160p HDR"),
        )
    }

    @Test
    fun sameTagIsNotRepeated() {
        assertEquals(
            listOf("WEB-DL", "1080P"),
            extractQualityTags("Movie WEB-DL 1080p web-dl 1080P WEB-DL"),
        )
    }

    @Test
    fun atMostTwelveTagsAreReturned() {
        assertEquals(
            listOf(
                "WEB-DL",
                "WEBRIP",
                "BLURAY",
                "BDRIP",
                "HDRIP",
                "DVDRIP",
                "HDTV",
                "2160P",
                "1080P",
                "720P",
                "480P",
                "4K",
            ),
            extractQualityTags(
                "WEB-DL WEBRip BluRay BDRip HDRip DVDRip HDTV 2160p 1080p 720p 480p 4K UHD",
            ),
        )
    }
}
