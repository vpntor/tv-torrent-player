package org.tvtorrentplayer.tv.ui.details

import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import org.tvtorrentplayer.tv.R

internal fun Fragment.openTitlePage(page: TitlePage) {
    if (!isAdded || isHidden || page.members.isEmpty() || parentFragmentManager.isStateSaved) return
    parentFragmentManager.commit {
        setReorderingAllowed(true)
        hide(this@openTitlePage)
        add(
            R.id.content_frame,
            ReleaseDetailsFragment.newInstance(
                members = page.members,
                initialSelectedIndex = page.selectedIndex,
                posterUrl = page.posterUrl,
                displayTitle = page.displayTitle,
                year = page.year,
                fromHistory = page.fromHistory,
                download = page.download,
            ),
            "release_details",
        )
        addToBackStack("release_details")
    }
}
