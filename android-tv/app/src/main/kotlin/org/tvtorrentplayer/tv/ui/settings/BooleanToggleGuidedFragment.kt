package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

class BooleanToggleGuidedFragment : GuidedStepSupportFragment() {

    private val settingId: String
        get() = arguments?.getString(ARG_SETTING_ID).orEmpty()

    private val initial: Boolean
        get() = arguments?.getBoolean(ARG_INITIAL) ?: false

    private var selected: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = initial
    }

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        val title = arguments?.getString(ARG_TITLE).orEmpty()
        val desc = arguments?.getString(ARG_DESCRIPTION).orEmpty()
        return GuidanceStylist.Guidance(title, desc, "", null)
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_ON)
                .title(getString(R.string.settings_toggle_on))
                .checkSetId(CHECK_SET)
                .checked(selected)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_OFF)
                .title(getString(R.string.settings_toggle_off))
                .checkSetId(CHECK_SET)
                .checked(!selected)
                .build(),
        )
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_ON -> selected = true
            ACTION_OFF -> selected = false
        }
        lifecycleScope.launch {
            val repo = TvApplication.from(requireContext()).settingsRepository
            when (settingId) {
                SETTING_OFFICIAL_PROXY -> repo.setOfficialProxyEnabled(selected)
                SETTING_SEARCH_VIA_HOME_NODE -> repo.setSearchViaHomeNode(selected)
            }
            parentFragmentManager.popBackStack()
        }
    }

    companion object {
        const val SETTING_OFFICIAL_PROXY = "official_proxy"
        const val SETTING_SEARCH_VIA_HOME_NODE = "search_via_home_node"

        private const val ARG_SETTING_ID = "setting_id"
        private const val ARG_TITLE = "title"
        private const val ARG_DESCRIPTION = "description"
        private const val ARG_INITIAL = "initial"
        private const val CHECK_SET = 9
        private const val ACTION_ON = 1L
        private const val ACTION_OFF = 2L

        fun newInstance(
            settingId: String,
            title: String,
            description: String,
            enabled: Boolean,
        ) = BooleanToggleGuidedFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_SETTING_ID, settingId)
                putString(ARG_TITLE, title)
                putString(ARG_DESCRIPTION, description)
                putBoolean(ARG_INITIAL, enabled)
            }
        }
    }
}
