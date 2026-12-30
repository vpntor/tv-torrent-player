package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

class TmdbKeyGuidedFragment : GuidedStepSupportFragment() {

    private var typedKey: String = ""

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_tmdb),
            getString(R.string.settings_tmdb_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_INPUT)
                .title("")
                .editTitle(getString(R.string.settings_tmdb_hint))
                .editable(true)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_SAVE)
                .title(getString(R.string.guided_save))
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_CLEAR)
                .title(getString(R.string.settings_tmdb_clear))
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_CANCEL)
                .title(getString(R.string.guided_cancel))
                .build(),
        )
    }

    override fun onGuidedActionEditedAndProceed(action: GuidedAction): Long {
        if (action.id == ACTION_INPUT) {
            typedKey = action.title?.toString().orEmpty()
        }
        return GuidedAction.ACTION_ID_CURRENT
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_SAVE -> {
                val hint = getString(R.string.settings_tmdb_hint)
                val typed = typedKey.trim().ifBlank {
                    findActionById(ACTION_INPUT)?.title?.toString().orEmpty().trim()
                }
                if (typed.isEmpty() || typed == hint) {
                    parentFragmentManager.popBackStack()
                    return
                }
                lifecycleScope.launch {
                    TvApplication.from(requireContext()).settingsRepository.setTmdbApiKey(typed)
                    parentFragmentManager.popBackStack()
                }
            }
            ACTION_CLEAR -> {
                lifecycleScope.launch {
                    TvApplication.from(requireContext()).settingsRepository.setTmdbApiKey("")
                    parentFragmentManager.popBackStack()
                }
            }
            ACTION_CANCEL -> parentFragmentManager.popBackStack()
        }
    }

    companion object {
        private const val ACTION_INPUT = 1L
        private const val ACTION_SAVE = 2L
        private const val ACTION_CLEAR = 3L
        private const val ACTION_CANCEL = 4L

        fun newInstance() = TmdbKeyGuidedFragment()
    }
}
