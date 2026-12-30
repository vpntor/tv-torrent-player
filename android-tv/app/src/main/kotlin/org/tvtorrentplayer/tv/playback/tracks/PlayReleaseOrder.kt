package org.tvtorrentplayer.tv.playback.tracks

import org.tvtorrentplayer.tv.data.ReleaseQualityMode
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.ReleaseQualityPick

object PlayReleaseOrder {
    fun order(
        members: List<ReleaseMember>,
        advertisedDecoders: Set<String>,
        quality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
        unsupportedVideo: (ReleaseMember) -> String? = { null },
    ): List<ReleaseMember> {
        if (members.size < 2) return members
        if (advertisedDecoders.isEmpty()) return ReleaseQualityPick.rank(members, quality)
        val split = ReleaseListCodecSplit.split(members, advertisedDecoders, unsupportedVideo)
        if (split.playable.isEmpty()) return ReleaseQualityPick.rank(members, quality)
        return ReleaseQualityPick.rank(split.playable, quality) + split.unsupported
    }

    fun startsOnUnsupported(
        members: List<ReleaseMember>,
        advertisedDecoders: Set<String>,
        quality: ReleaseQualityMode = ReleaseQualityMode.ORDINARY,
    ): Boolean {
        if (advertisedDecoders.isEmpty()) return false
        val first = order(members, advertisedDecoders, quality).firstOrNull() ?: return false
        return ReleaseListCodecSplit.isUnsupported(first, advertisedDecoders)
    }
}
