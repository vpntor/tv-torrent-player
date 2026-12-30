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

class MinSeedersGuidedFragment : GuidedStepSupportFragment() {

    private var value: Int
        get() = arguments?.getInt(ARG_VALUE, 50) ?: 50
        set(v) {
            arguments?.putInt(ARG_VALUE, v)
        }

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_min_seeders),
            getString(R.string.settings_min_seeders_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_VALUE)
                .title(value.toString())
                .description(getString(R.string.settings_min_seeders))
                .infoOnly(true)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_DEC)
                .title(getString(R.string.guided_decrease))
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_INC)
                .title(getString(R.string.guided_increase))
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
                .id(ACTION_CANCEL)
                .title(getString(R.string.guided_cancel))
                .build(),
        )
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_DEC -> {
                value = (value - 5).coerceAtLeast(1)
                refreshValueAction()
            }
            ACTION_INC -> {
                value = (value + 5).coerceAtMost(500)
                refreshValueAction()
            }
            ACTION_SAVE -> {
                lifecycleScope.launch {
                    TvApplication.from(requireContext()).settingsRepository.setMinSeeders(value)
                    parentFragmentManager.popBackStack()
                }
            }
            ACTION_CANCEL -> parentFragmentManager.popBackStack()
        }
    }

    private fun refreshValueAction() {
        findActionById(ACTION_VALUE)?.title = value.toString()
        notifyActionChanged(findActionPositionById(ACTION_VALUE))
    }

    companion object {
        private const val ARG_VALUE = "value"
        private const val ACTION_VALUE = 1L
        private const val ACTION_DEC = 2L
        private const val ACTION_INC = 3L
        private const val ACTION_SAVE = 4L
        private const val ACTION_CANCEL = 5L

        fun newInstance(initial: Int) = MinSeedersGuidedFragment().apply {
            arguments = bundleOf(ARG_VALUE to initial)
        }
    }
}
