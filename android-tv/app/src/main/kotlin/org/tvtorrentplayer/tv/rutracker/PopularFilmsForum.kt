package org.tvtorrentplayer.tv.rutracker

object PopularFilmsForum {

    fun listingPath(): String {
        return "tracker.php?f=${VideoForumWhitelist.forumFilterParam()}&o=10&s=2"
    }
}
