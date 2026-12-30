package org.tvtorrentplayer.tv.rutracker

/**
 * Video forum identifiers for `tracker.php?nm=&f=`.
 * Adapted from Flow search scope; help/suggestion forums are not included.
 */
object VideoForumWhitelist {

    val forumIds: IntArray =
        intArrayOf(
            22,
            7,
            124,
            93,
            2198,
            718,
            352,
            4,
            921,
            33,
            9,
            189,
            2366,
            119,
            911,
            2100,
            46,
        )

    val searchForumIds: IntArray = intArrayOf(
        4, 7, 9, 22, 26, 32, 33, 44, 46, 56, 65, 67, 69, 73, 77, 79, 80, 81, 84, 86, 91, 93, 94, 96,
        97, 98, 100, 101, 103, 104, 106, 110, 119, 121, 124, 125, 140, 149, 166, 173, 175, 181, 184,
        185, 186, 187, 188, 189, 190, 191, 193, 194, 195, 208, 209, 212, 235, 242, 249, 251, 252, 254,
        265, 266, 267, 271, 272, 273, 312, 313, 325, 352, 372, 376, 387, 404, 484, 489, 498, 500, 504,
        505, 507, 514, 521, 531, 534, 535, 536, 539, 549, 552, 572, 594, 599, 607, 625, 653, 656, 665,
        671, 672, 694, 704, 705, 709, 717, 718, 721, 752, 771, 772, 775, 781, 789, 809, 812, 815, 816,
        819, 820, 821, 822, 825, 842, 851, 876, 877, 905, 906, 911, 913, 914, 915, 920, 921, 930, 931,
        932, 934, 941, 990, 1102, 1105, 1106, 1114, 1120, 1144, 1147, 1171, 1213, 1214, 1235, 1242,
        1247, 1248, 1277, 1280, 1288, 1301, 1327, 1359, 1385, 1386, 1387, 1389, 1390, 1391, 1408, 1417,
        1449, 1454, 1457, 1459, 1460, 1463, 1467, 1468, 1469, 1498, 1531, 1535, 1537, 1539, 1543, 1574,
        1576, 1577, 1640, 1642, 1666, 1669, 1670, 1690, 1692, 1803, 1900, 1939, 1940, 1949, 1950, 2076,
        2090, 2091, 2092, 2093, 2097, 2100, 2101, 2102, 2109, 2112, 2123, 2139, 2159, 2160, 2168, 2172,
        2176, 2177, 2178, 2183, 2198, 2199, 2200, 2201, 2220, 2221, 2258, 2339, 2343, 2344, 2365, 2366,
        2369, 2370, 2373, 2374, 2380, 2393, 2396, 2398, 2404, 2405, 2406, 2412, 2459, 2484, 2491, 2538,
        2540, 2544,
    )

    private val idSet: Set<Int> = searchForumIds.toSet()

    fun contains(forumId: Int): Boolean = idSet.contains(forumId)

    fun contains(forumId: String): Boolean = forumId.toIntOrNull()?.let(::contains) == true

    fun forumFilterParam(): String = searchForumIds.sorted().joinToString(",")

    fun buildSearchPath(query: String): String {
        val encoded = java.net.URLEncoder.encode(query, Charsets.UTF_8.name())
        return "tracker.php?nm=$encoded&f=${forumFilterParam()}&o=10&s=2"
    }
}
