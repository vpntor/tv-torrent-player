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
import org.tvtorrentplayer.tv.network.NodeUrlBuilder

class HomeNodeGuidedFragment : GuidedStepSupportFragment() {

    private val initialRaw: String
        get() = arguments?.getString(ARG_RAW).orEmpty()

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_home_node),
            getString(R.string.settings_home_node_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_INPUT)
                .title(initialRaw.ifEmpty { getString(R.string.settings_home_node) })
                .editTitle(initialRaw)
                .description(getString(R.string.settings_home_node_hint))
                .editInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI)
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
                .id(ACTION_CANCEL)
                .title(getString(R.string.guided_cancel))
                .build(),
        )
    }

    override fun onGuidedActionEditedAndProceed(action: GuidedAction): Long {
        if (action.id == ACTION_INPUT) {
            val value = action.editTitle?.toString().orEmpty().trim()
            action.title = value.ifEmpty { getString(R.string.settings_home_node) }
            action.description = getString(R.string.settings_home_node_hint)
        }
        return GuidedAction.ACTION_ID_NEXT
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_SAVE -> {

                val raw = findActionById(ACTION_INPUT)?.editTitle?.toString().orEmpty().trim()
                val address = NodeUrlBuilder.parse(raw)
                if (raw.isNotEmpty() && address == null) {
                    findActionById(ACTION_INPUT)?.let { input ->
                        input.description = getString(R.string.settings_home_node_invalid)
                        notifyActionChanged(findActionPositionById(ACTION_INPUT))
                        setSelectedActionPosition(findActionPositionById(ACTION_INPUT))
                    }
                    return
                }
                lifecycleScope.launch {
                    val repo = TvApplication.from(requireContext()).settingsRepository

                    repo.setHomeNodeAddress(address?.stored().orEmpty())
                    requireActivity().supportFragmentManager.popBackStack()
                }
            }
            ACTION_CANCEL -> requireActivity().supportFragmentManager.popBackStack()
        }
    }

    companion object {
        private const val ARG_RAW = "raw"
        private const val ACTION_INPUT = 1L
        private const val ACTION_SAVE = 2L
        private const val ACTION_CANCEL = 3L

        fun newInstance(raw: String) = HomeNodeGuidedFragment().apply {
            arguments = bundleOf(ARG_RAW to raw)
        }
    }
}
