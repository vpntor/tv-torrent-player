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
import org.tvtorrentplayer.tv.vpn.RuTrackerPath

class RuTrackerPathGuidedFragment : GuidedStepSupportFragment() {

    private val storedName: String
        get() {
            val raw = arguments?.getString(ARG_NAME).orEmpty()
            return when (raw) {
                RuTrackerPath.TUN2SOCKS.name, RuTrackerPath.PROXY.name -> raw
                else -> RuTrackerPath.HOME_NODE.name
            }
        }

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_rutracker_path),
            getString(R.string.settings_rutracker_path_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        addChoice(actions, ACTION_HOME_NODE, RuTrackerPath.HOME_NODE.name)
        addChoice(actions, ACTION_TUN2SOCKS, RuTrackerPath.TUN2SOCKS.name)
        addChoice(actions, ACTION_PROXY, RuTrackerPath.PROXY.name)
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val path = when (action.id) {
            ACTION_HOME_NODE -> RuTrackerPath.HOME_NODE
            ACTION_TUN2SOCKS -> RuTrackerPath.TUN2SOCKS
            ACTION_PROXY -> RuTrackerPath.PROXY
            else -> return
        }
        lifecycleScope.launch {
            TvApplication.from(requireContext()).settingsRepository.setRuTrackerPath(path)
            requireActivity().supportFragmentManager.popBackStack()
        }
    }

    private fun addChoice(actions: MutableList<GuidedAction>, id: Long, name: String) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(id)
                .title(name)
                .checkSetId(CHECK_SET)
                .checked(name == storedName)
                .build(),
        )
    }

    companion object {
        private const val ARG_NAME = "path"
        private const val CHECK_SET = 8
        private const val ACTION_HOME_NODE = 1L
        private const val ACTION_TUN2SOCKS = 2L
        private const val ACTION_PROXY = 3L

        fun newInstance(storedName: String) = RuTrackerPathGuidedFragment().apply {
            arguments = bundleOf(ARG_NAME to storedName)
        }
    }
}
