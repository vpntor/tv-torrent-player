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
import org.tvtorrentplayer.tv.data.ReleaseQualityMode

class ReleaseQualityGuidedFragment : GuidedStepSupportFragment() {

    private val stored: ReleaseQualityMode
        get() = ReleaseQualityMode.fromStored(arguments?.getString(ARG_MODE))
            ?: ReleaseQualityMode.ORDINARY

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_quality),
            getString(R.string.settings_quality_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        addChoice(actions, ACTION_ORDINARY, ReleaseQualityMode.ORDINARY, R.string.settings_quality_ordinary)
        addChoice(actions, ACTION_LIGHTER, ReleaseQualityMode.LIGHTER, R.string.settings_quality_lighter)
        addChoice(actions, ACTION_DISC, ReleaseQualityMode.DISC, R.string.settings_quality_disc)
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val mode = when (action.id) {
            ACTION_ORDINARY -> ReleaseQualityMode.ORDINARY
            ACTION_LIGHTER -> ReleaseQualityMode.LIGHTER
            ACTION_DISC -> ReleaseQualityMode.DISC
            else -> return
        }
        lifecycleScope.launch {
            TvApplication.from(requireContext()).settingsRepository.setReleaseQuality(mode)
            parentFragmentManager.popBackStack()
        }
    }

    private fun addChoice(
        actions: MutableList<GuidedAction>,
        id: Long,
        mode: ReleaseQualityMode,
        label: Int,
    ) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(id)
                .title(getString(label))
                .checkSetId(CHECK_SET)
                .checked(mode == stored)
                .build(),
        )
    }

    companion object {
        private const val ARG_MODE = "mode"
        private const val CHECK_SET = 9
        private const val ACTION_ORDINARY = 1L
        private const val ACTION_LIGHTER = 2L
        private const val ACTION_DISC = 3L

        fun newInstance(storedName: String) = ReleaseQualityGuidedFragment().apply {
            arguments = bundleOf(ARG_MODE to storedName)
        }
    }
}
