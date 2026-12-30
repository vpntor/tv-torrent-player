package org.tvtorrentplayer.tv.rutracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuSectionForumTest {

    @Test
    fun tvSeriesListsForeignForumsSortedBySeeders() {
        assertEquals(
            listOf(189, 2366, 119),
            MenuSectionForum.forumIds(MenuSectionForum.Section.TV_SERIES),
        )
        assertEquals(
            "tracker.php?f=119,189,2366&o=10&s=2",
            MenuSectionForum.listingPath(MenuSectionForum.Section.TV_SERIES),
        )
    }

    @Test
    fun cartoonsUseForum4() {
        assertEquals(listOf(4), MenuSectionForum.forumIds(MenuSectionForum.Section.CARTOONS))
        assertEquals(
            "tracker.php?f=4&o=10&s=2",
            MenuSectionForum.listingPath(MenuSectionForum.Section.CARTOONS),
        )
    }

    @Test
    fun cartoonSeriesUseForum921() {
        assertEquals(listOf(921), MenuSectionForum.forumIds(MenuSectionForum.Section.CARTOON_SERIES))
        assertEquals(
            "tracker.php?f=921&o=10&s=2",
            MenuSectionForum.listingPath(MenuSectionForum.Section.CARTOON_SERIES),
        )
    }

    @Test
    fun documentariesUseParent46AndItsSubforums() {
        val ids = MenuSectionForum.forumIds(MenuSectionForum.Section.DOCUMENTARIES)
        assertEquals(46, ids.first())
        assertEquals(
            listOf(
                46, 103, 671, 2177, 656, 2538, 2159, 251, 98, 97, 851, 2178, 821,
                2076, 56, 2123, 876, 2139, 2380, 1467, 1469, 672, 249, 552, 500,
                2112, 1327, 1468, 1280, 752, 1114, 2168, 2160, 2176,
            ),
            ids,
        )
        val path = MenuSectionForum.listingPath(MenuSectionForum.Section.DOCUMENTARIES)
        val sorted = ids.sorted().joinToString(",")
        assertEquals("tracker.php?f=$sorted&o=10&s=2", path)
        assertTrue(path.contains("f=46,"))
    }

    @Test
    fun eachSectionForumIsOnTheVideoWhitelist() {
        for (section in MenuSectionForum.Section.entries) {
            val ids = MenuSectionForum.forumIds(section)
            assertTrue(ids.isNotEmpty())
            assertTrue(ids.all { VideoForumWhitelist.contains(it) })
            val path = MenuSectionForum.listingPath(section)
            assertTrue(path.startsWith("tracker.php?f="))
            assertTrue(path.endsWith("&o=10&s=2"))
            for (id in ids) {
                assertTrue(path.contains(id.toString()))
            }
        }
    }
}
