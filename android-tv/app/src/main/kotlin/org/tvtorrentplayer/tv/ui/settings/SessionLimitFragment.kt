package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.text.InputType
import androidx.core.os.bundleOf
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

class SessionLimitFragment : GuidedStepSupportFragment() {
    override fun onCreateGuidance(savedInstanceState: Bundle?) = GuidanceStylist.Guidance(
        getString(R.string.session_limit), getString(R.string.session_limit_hint), null, null,
    )

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        val days = requireArguments().getInt("days").toString()
        actions += GuidedAction.Builder(requireContext()).id(NUMBER)
            .title(days).editTitle(days).editable(true).editInputType(InputType.TYPE_CLASS_NUMBER)
            .description(getString(R.string.session_days)).build()
        actions += GuidedAction.Builder(requireContext()).id(SAVE).title(getString(R.string.guided_save)).build()
        actions += GuidedAction.Builder(requireContext()).id(RESET).title(getString(R.string.session_unlimited)).build()
        actions += GuidedAction.Builder(requireContext()).id(CANCEL).title(getString(R.string.guided_cancel)).build()
    }

    override fun onGuidedActionEditedAndProceed(action: GuidedAction): Long {
        if (action.id == NUMBER) {
            val value = action.editTitle?.toString().orEmpty().trim()
            action.title = value
            action.description = getString(R.string.session_days)
        }
        return GuidedAction.ACTION_ID_NEXT
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        if (action.id == CANCEL) return parentFragmentManager.popBackStack()
        if (action.id != SAVE && action.id != RESET) return
        val input = findActionById(NUMBER) ?: return
        val value = if (action.id == RESET) 0 else input.title?.toString()?.trim()?.toIntOrNull()
        if (value == null || value < 0) {
            input.description = getString(R.string.session_limit_invalid)
            notifyActionChanged(findActionPositionById(NUMBER))
            setSelectedActionPosition(findActionPositionById(NUMBER))
            return
        }
        lifecycleScope.launch {
            TvApplication.from(requireContext()).ruTrackerSessionStore.setLimitDays(value)
            parentFragmentManager.popBackStack()
        }
    }

    companion object {
        private const val NUMBER = 1L
        private const val SAVE = 2L
        private const val RESET = 3L
        private const val CANCEL = 4L
        fun newInstance(days: Int) = SessionLimitFragment().apply { arguments = bundleOf("days" to days) }
    }
}
