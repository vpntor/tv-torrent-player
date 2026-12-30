package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.parse.ParseModelProvider

class ParseModelGuidedFragment : GuidedStepSupportFragment() {

    private val initial: String
        get() = arguments?.getString(ARG_PROVIDER).orEmpty()

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_parse_model),
            getString(R.string.settings_parse_model_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        val selected = ParseModelProvider.fromStored(initial)
        actions += choice(ACTION_OFF, R.string.settings_parse_off, selected == ParseModelProvider.OFF)
        actions += choice(ACTION_CURSOR, R.string.settings_parse_cursor, selected == ParseModelProvider.CURSOR_SDK)
        actions += choice(ACTION_OPENAI, R.string.settings_parse_openai, selected == ParseModelProvider.OPENAI_COMPATIBLE)
        actions += choice(ACTION_GEMINI, R.string.settings_parse_gemini, selected == ParseModelProvider.GEMINI)
    }

    private fun choice(id: Long, title: Int, checked: Boolean): GuidedAction =
        GuidedAction.Builder(requireContext())
            .id(id)
            .title(getString(title))
            .checkSetId(CHECK_SET)
            .checked(checked)
            .build()

    override fun onGuidedActionClicked(action: GuidedAction) {
        val provider = when (action.id) {
            ACTION_CURSOR -> ParseModelProvider.CURSOR_SDK
            ACTION_OPENAI -> ParseModelProvider.OPENAI_COMPATIBLE
            ACTION_GEMINI -> ParseModelProvider.GEMINI
            else -> ParseModelProvider.OFF
        }
        lifecycleScope.launch {
            val app = TvApplication.from(requireContext())
            val settings = app.settingsRepository.settings.first()
            app.settingsRepository.setParseModelProvider(provider)
            val fm = parentFragmentManager
            fm.popBackStack()
            if (provider != ParseModelProvider.OFF && !settings.parseKnowledgeConsentDecided) {
                fm.beginTransaction()
                    .replace(R.id.content_frame, ShareParseGuidedFragment.newInstance(settings.shareParseKnowledge))
                    .addToBackStack(null)
                    .commit()
            }
        }
    }

    companion object {
        private const val ARG_PROVIDER = "provider"
        private const val CHECK_SET = 41
        private const val ACTION_OFF = 1L
        private const val ACTION_CURSOR = 2L
        private const val ACTION_OPENAI = 3L
        private const val ACTION_GEMINI = 4L

        fun newInstance(provider: ParseModelProvider) = ParseModelGuidedFragment().apply {
            arguments = bundleOf(ARG_PROVIDER to provider.name)
        }
    }
}
