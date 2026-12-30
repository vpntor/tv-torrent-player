package org.tvtorrentplayer.tv.playback

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.FilmSearchResult
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.ui.error.ErrorStateFragment
import org.tvtorrentplayer.tv.ui.playback.PlaybackActivity

class FindAnotherReleaseNavigator(
    private val activity: PlaybackActivity,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var pendingQuery: String? = null
    private var pendingCleanTitle: String? = null
    private var pendingYear: Int? = null

    fun onFindAnother(
        membersJson: String?,
        selectedIndex: Int,
        cleanTitle: String?,
        displayTitle: String?,
        year: Int?,
        memberJson: String?,
    ) {
        val members = decodeMembers(membersJson)
        if (members.size > 1) {
            openDetailsList(members, selectedIndex)
            return
        }
        val single = members.firstOrNull() ?: decodeMember(memberJson)
        val resolvedYear = year ?: single?.record?.year
        val titleOnly = FindAnotherQueryBuilder.build(
            cleanTitle,
            displayTitle,
            single?.titleRaw,
            year = null,
        )
        val query = FindAnotherQueryBuilder.build(
            cleanTitle,
            displayTitle,
            single?.titleRaw,
            resolvedYear,
        )
        if (query == null || titleOnly == null) {
            activity.startActivity(
                android.content.Intent(activity, MainActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
            activity.finish()
            return
        }
        pendingQuery = query
        pendingCleanTitle = titleOnly
        pendingYear = resolvedYear
        val app = TvApplication.from(activity)
        activity.lifecycleScope.launch {
            when (
                val result = app.searchRepository.findFilmForContinueWatching(
                    titleOnly,
                    resolvedYear,
                )
            ) {
                is FilmSearchResult.Success -> {
                    val index = result.tile.members.indexOfFirst { it.url.isNotBlank() }.coerceAtLeast(0)
                    openDetailsList(result.tile.members, index)
                }
                FilmSearchResult.NodeDown -> showMainError(R.string.error_node_unavailable, R.string.action_retry, true)
                FilmSearchResult.NothingFound -> showMainError(R.string.error_nothing_found, R.string.action_search_again, false)
                is FilmSearchResult.UpstreamError -> {
                    val (msg, retry) = when (result.code) {
                        "RUTRACKER_UNAVAILABLE" -> R.string.error_rutracker_unreachable to true
                        "RUTRACKER_AUTH_REQUIRED" -> R.string.error_sign_in_required to false
                        else -> R.string.error_playback_generic to result.retryable
                    }
                    showMainError(msg, if (retry) R.string.action_retry else R.string.action_back, retry)
                }
            }
        }
    }

    fun onMainErrorRetry() {
        val query = pendingQuery ?: return
        val app = TvApplication.from(activity)
        val titleForSearch = pendingCleanTitle ?: return
        activity.lifecycleScope.launch {
            when (
                val result = app.searchRepository.findFilmForContinueWatching(
                    titleForSearch,
                    pendingYear,
                )
            ) {
                is FilmSearchResult.Success -> {
                    val index = result.tile.members.indexOfFirst { it.url.isNotBlank() }.coerceAtLeast(0)
                    openDetailsList(result.tile.members, index)
                }
                FilmSearchResult.NodeDown -> showMainError(R.string.error_node_unavailable, R.string.action_retry, true)
                FilmSearchResult.NothingFound -> openSearch(query)
                is FilmSearchResult.UpstreamError -> showMainError(R.string.error_playback_generic, R.string.action_retry, result.retryable)
            }
        }
    }

    fun onMainErrorPrimary(isRetry: Boolean) {
        if (isRetry) {
            onMainErrorRetry()
        } else {
            pendingQuery?.let { openSearch(it) }
        }
    }

    private fun openSearch(query: String) {
        val home = android.content.Intent(activity, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_PENDING_SEARCH_QUERY, query)
        }
        activity.startActivity(home)
        activity.finish()
    }

    private fun openDetailsList(members: List<ReleaseMember>, index: Int) {
        val membersJson = json.encodeToString(ListSerializer(ReleaseMember.serializer()), members)
        val home = android.content.Intent(activity, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(PlaybackActivity.EXTRA_OPEN_DETAILS_MEMBERS, membersJson)
            putExtra(PlaybackActivity.EXTRA_OPEN_DETAILS_INDEX, index)
        }
        activity.startActivity(home)
        activity.finish()
    }

    private fun showMainError(messageRes: Int, actionRes: Int, retries: Boolean) {
        val home = android.content.Intent(activity, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_FIND_ANOTHER_ERROR_MSG, activity.getString(messageRes))
            putExtra(MainActivity.EXTRA_FIND_ANOTHER_ERROR_ACTION, activity.getString(actionRes))
            putExtra(MainActivity.EXTRA_FIND_ANOTHER_ERROR_RETRY, retries)
            pendingQuery?.let { putExtra(MainActivity.EXTRA_FIND_ANOTHER_QUERY, it) }
            pendingCleanTitle?.let { putExtra(MainActivity.EXTRA_FIND_ANOTHER_CLEAN_TITLE, it) }
            pendingYear?.let { putExtra(MainActivity.EXTRA_FIND_ANOTHER_YEAR, it) }
        }
        activity.startActivity(home)
        activity.finish()
    }

    private fun decodeMembers(raw: String?): List<ReleaseMember> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return try {
            json.decodeFromString(ListSerializer(ReleaseMember.serializer()), raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeMember(raw: String?): ReleaseMember? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString(ReleaseMember.serializer(), raw)
        } catch (_: Exception) {
            null
        }
    }
}
