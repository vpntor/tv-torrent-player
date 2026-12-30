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
import org.tvtorrentplayer.tv.parse.ParseModelRequest

class OpenAiModelGuidedFragment : GuidedStepSupportFragment() {

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_parse_openai),
            getString(R.string.settings_parse_openai_desc),
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        actions += editable(ACTION_URL, R.string.settings_openai_url, arguments?.getString(ARG_URL).orEmpty())
        val storedKey = arguments?.getString(ARG_KEY).orEmpty()
        val keyTitle = if (storedKey.isBlank()) {
            getString(R.string.settings_openai_key)
        } else {
            getString(R.string.settings_key_saved)
        }
        actions += editable(ACTION_KEY, R.string.settings_openai_key, keyTitle)
        actions += editable(ACTION_MODEL, R.string.settings_openai_model, arguments?.getString(ARG_MODEL).orEmpty())
        actions += GuidedAction.Builder(requireContext()).id(ACTION_SAVE).title(getString(R.string.guided_save)).build()
        actions += GuidedAction.Builder(requireContext()).id(ACTION_CANCEL).title(getString(R.string.guided_cancel)).build()
    }

    private fun editable(id: Long, title: Int, value: String): GuidedAction =
        GuidedAction.Builder(requireContext())
            .id(id)
            .title(value.ifBlank { getString(title) })
            .description(getString(title))
            .editable(true)
            .build()

    override fun onGuidedActionClicked(action: GuidedAction) {
        if (action.id == ACTION_CANCEL) {
            parentFragmentManager.popBackStack()
            return
        }
        if (action.id != ACTION_SAVE) return
        val url = field(ACTION_URL, ARG_URL).ifBlank { ParseModelRequest.DEFAULT_OPENAI_BASE }
        val key = secretField(ACTION_KEY, ARG_KEY)
        val model = field(ACTION_MODEL, ARG_MODEL)
        lifecycleScope.launch {
            TvApplication.from(requireContext()).settingsRepository.setOpenAi(url, key, model)
            parentFragmentManager.popBackStack()
        }
    }

    private fun field(id: Long, arg: String): String {
        val typed = findActionById(id)?.title?.toString().orEmpty().trim()
        val placeholder = findActionById(id)?.description?.toString().orEmpty()
        if (typed.isBlank() || typed == placeholder) return arguments?.getString(arg).orEmpty()
        return typed
    }

    private fun secretField(id: Long, arg: String): String {
        val typed = findActionById(id)?.title?.toString().orEmpty()
        val placeholder = findActionById(id)?.description?.toString().orEmpty()
        val saved = getString(R.string.settings_key_saved)
        if (typed.isBlank() || typed == placeholder || typed == saved) {
            return arguments?.getString(arg).orEmpty()
        }
        return typed.trim()
    }

    companion object {
        private const val ARG_URL = "url"
        private const val ARG_KEY = "key"
        private const val ARG_MODEL = "model"
        private const val ACTION_URL = 1L
        private const val ACTION_KEY = 2L
        private const val ACTION_MODEL = 3L
        private const val ACTION_SAVE = 4L
        private const val ACTION_CANCEL = 5L

        fun newInstance(url: String, apiKey: String, model: String) = OpenAiModelGuidedFragment().apply {
            arguments = bundleOf(ARG_URL to url, ARG_KEY to apiKey, ARG_MODEL to model)
        }
    }
}
