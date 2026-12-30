package org.tvtorrentplayer.tv.rutracker

data class RuTrackerSearchRow(
    val topicId: String,
    val title: String,
    val tags: String,
    val forumId: String,
    val forumName: String,
    val sizeText: String?,
    val sizeBytes: Long? = null,
    val seeds: Int?,
    val leeches: Int?,
    val authorId: String?,
    val authorName: String,
    val status: RuTrackerTorrentStatus?,
)

enum class RuTrackerTorrentStatus {
    Duplicate,
    NotApproved,
    Checking,
    Approved,
    NeedEdit,
    Closed,
    NoDescription,
    Consumed,
}

data class RuTrackerSearchPage(
    val currentPage: Int,
    val totalPages: Int,
    val rows: List<RuTrackerSearchRow>,
)

data class RuTrackerTopic(
    val topicId: String,
    val title: String,
    val tags: String,
    val forumId: String?,
    val forumName: String?,
    val seeds: Int?,
    val leeches: Int?,
    val sizeText: String?,
    val magnetLink: String?,
)

data class RuTrackerMagnet(
    val topicId: String,
    val magnetUri: String,
)
