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
import org.tvtorrentplayer.tv.parse.GeminiAlias

class GeminiModelGuidedFragment : GuidedStepSupportFragment() {

    private var alias: GeminiAlias = GeminiAlias.DEFAULT

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_parse_gemini),
            getString(R.string.settings_parse_gemini_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        alias = GeminiAlias.fromModelId(arguments?.getString(ARG_MODEL))
        val key = arguments?.getString(ARG_KEY).orEmpty()
        val keyTitle = if (key.isBlank()) {
            getString(R.string.settings_gemini_key)
        } else {
            getString(R.string.settings_key_saved)
        }
        actions += GuidedAction.Builder(requireContext())
            .id(ACTION_KEY)
            .title(keyTitle)
            .description(getString(R.string.settings_gemini_key))
            .editable(true)
            .build()
        actions += aliasAction(ACTION_LITE_35, GeminiAlias.FLASH_LITE_35)
        actions += aliasAction(ACTION_FLASH, GeminiAlias.FLASH_LATEST)
        actions += aliasAction(ACTION_PRO, GeminiAlias.PRO_LATEST)
        actions += aliasAction(ACTION_LITE, GeminiAlias.FLASH_LITE_LATEST)
        actions += GuidedAction.Builder(requireContext()).id(ACTION_SAVE).title(getString(R.string.guided_save)).build()
    }

    private fun aliasAction(id: Long, value: GeminiAlias): GuidedAction =
        GuidedAction.Builder(requireContext())
            .id(id)
            .title(value.modelId)
            .description(getString(R.string.settings_gemini_alias))
            .checkSetId(CHECK_SET)
            .checked(alias == value)
            .build()

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_LITE_35 -> alias = GeminiAlias.FLASH_LITE_35
            ACTION_PRO -> alias = GeminiAlias.PRO_LATEST
            ACTION_FLASH -> alias = GeminiAlias.FLASH_LATEST
            ACTION_LITE -> alias = GeminiAlias.FLASH_LITE_LATEST
            ACTION_SAVE -> {
                val typed = findActionById(ACTION_KEY)?.title?.toString().orEmpty().trim()
                val placeholder = getString(R.string.settings_gemini_key)
                val saved = getString(R.string.settings_key_saved)
                val key = if (typed.isBlank() || typed == placeholder || typed == saved) {
                    arguments?.getString(ARG_KEY).orEmpty()
                } else {
                    typed
                }
                lifecycleScope.launch {
                    TvApplication.from(requireContext()).settingsRepository.setGemini(key, alias.modelId)
                    parentFragmentManager.popBackStack()
                }
            }
        }
    }

    companion object {
        private const val ARG_KEY = "key"
        private const val ARG_MODEL = "model"
        private const val CHECK_SET = 42
        private const val ACTION_KEY = 1L
        private const val ACTION_PRO = 2L
        private const val ACTION_FLASH = 3L
        private const val ACTION_LITE = 4L
        private const val ACTION_LITE_35 = 6L
        private const val ACTION_SAVE = 5L

        fun newInstance(apiKey: String, modelId: String) = GeminiModelGuidedFragment().apply {
            arguments = bundleOf(ARG_KEY to apiKey, ARG_MODEL to modelId)
        }
    }
}
