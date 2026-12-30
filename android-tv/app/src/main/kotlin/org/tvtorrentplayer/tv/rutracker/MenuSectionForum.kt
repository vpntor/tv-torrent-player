package org.tvtorrentplayer.tv.rutracker

object MenuSectionForum {

    enum class Section(val key: String, val forumIds: IntArray) {

        TV_SERIES("tv_series", intArrayOf(189, 2366, 119)),

        CARTOONS("cartoons", intArrayOf(4)),

        CARTOON_SERIES("cartoon_series", intArrayOf(921)),

        DOCUMENTARIES(
            "documentaries",
            intArrayOf(
                46, 103, 671, 2177, 656, 2538, 2159, 251, 98, 97, 851, 2178, 821,
                2076, 56, 2123, 876, 2139, 2380, 1467, 1469, 672, 249, 552, 500,
                2112, 1327, 1468, 1280, 752, 1114, 2168, 2160, 2176,
            ),
        ),
    }

    fun sectionForKey(key: String): Section? = Section.entries.firstOrNull { it.key == key }

    fun forumIds(section: Section): List<Int> = section.forumIds.toList()

    fun forumFilterParam(section: Section): String =
        section.forumIds.toList().sorted().joinToString(",")

    fun listingPath(section: Section): String {
        val forums = forumFilterParam(section)
        require(forums.isNotEmpty())
        require(forums.split(',').all { id -> id.isNotEmpty() && id.all { it.isDigit() } })
        return "tracker.php?f=$forums&o=10&s=2"
    }
}
