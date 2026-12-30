package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.parse.ParseKnowledgeStore

class ShareParseGuidedFragment : GuidedStepSupportFragment() {

    private val initial: Boolean
        get() = arguments?.getBoolean(ARG_ON) ?: false

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_share_parse),
            getString(R.string.settings_share_parse_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions += GuidedAction.Builder(requireContext())
            .id(ACTION_ON)
            .title(getString(R.string.settings_toggle_on))
            .checkSetId(CHECK_SET)
            .checked(initial)
            .build()
        actions += GuidedAction.Builder(requireContext())
            .id(ACTION_OFF)
            .title(getString(R.string.settings_toggle_off))
            .checkSetId(CHECK_SET)
            .checked(!initial)
            .build()
        actions += GuidedAction.Builder(requireContext())
            .id(ACTION_RESET)
            .title(getString(R.string.settings_share_parse_reset))
            .description(getString(R.string.settings_share_parse_reset_desc))
            .build()
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val app = TvApplication.from(requireContext())
        lifecycleScope.launch {
            when (action.id) {
                ACTION_ON -> app.settingsRepository.setShareParseKnowledge(true)
                ACTION_OFF -> app.settingsRepository.setShareParseKnowledge(false)
                ACTION_RESET -> {
                    ParseKnowledgeStore(requireContext()).clearSubmissions()
                    app.knowledgeSwarm.resetFiles()
                }
            }
            parentFragmentManager.popBackStack()
        }
    }

    companion object {
        private const val ARG_ON = "on"
        private const val CHECK_SET = 43
        private const val ACTION_ON = 1L
        private const val ACTION_OFF = 2L
        private const val ACTION_RESET = 3L

        fun newInstance(enabled: Boolean) = ShareParseGuidedFragment().apply {
            arguments = bundleOf(ARG_ON to enabled)
        }
    }
}
