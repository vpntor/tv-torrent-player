package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import org.tvtorrentplayer.tv.R

class KeyEntryChoiceFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_key_entry_choice, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<TextView>(R.id.key_entry_title).text =
            arguments?.getString(ARG_SCREEN_TITLE).orEmpty()
        view.findViewById<View>(R.id.key_entry_qr).setOnClickListener { openQr() }
        view.findViewById<View>(R.id.key_entry_manual).setOnClickListener { openManual() }
        view.findViewById<View>(R.id.key_entry_qr).requestFocus()
    }

    private fun openQr() {
        val target = arguments?.getString(ARG_TARGET).orEmpty()
        val page = if (target == PhoneKeyFragment.TARGET_OPENAI) {
            PhoneKeyFragment.newInstance(
                modelId = arguments?.getString(ARG_MODEL).orEmpty(),
                target = PhoneKeyFragment.TARGET_OPENAI,
                baseUrl = arguments?.getString(ARG_URL).orEmpty(),
                title = getString(R.string.phone_key_title_openai),
            )
        } else {
            PhoneKeyFragment.newInstance(
                arguments?.getString(ARG_MODEL).orEmpty(),
                title = getString(R.string.phone_key_title),
            )
        }
        parentFragmentManager.beginTransaction()
            .replace(R.id.content_frame, page)
            .addToBackStack("phone_key")
            .commit()
    }

    private fun openManual() {
        val target = arguments?.getString(ARG_TARGET).orEmpty()
        val page: Fragment = if (target == PhoneKeyFragment.TARGET_OPENAI) {
            OpenAiModelGuidedFragment.newInstance(
                arguments?.getString(ARG_URL).orEmpty(),
                arguments?.getString(ARG_KEY).orEmpty(),
                arguments?.getString(ARG_MODEL).orEmpty(),
            )
        } else {
            GeminiModelGuidedFragment.newInstance(
                arguments?.getString(ARG_KEY).orEmpty(),
                arguments?.getString(ARG_MODEL).orEmpty(),
            )
        }
        parentFragmentManager.beginTransaction()
            .replace(R.id.content_frame, page)
            .addToBackStack("key_manual")
            .commit()
    }

    companion object {
        private const val ARG_TARGET = "target"
        private const val ARG_KEY = "key"
        private const val ARG_MODEL = "model"
        private const val ARG_URL = "url"
        private const val ARG_SCREEN_TITLE = "screen_title"

        fun gemini(apiKey: String, modelId: String, title: String) = page(
            target = PhoneKeyFragment.TARGET_GEMINI,
            apiKey = apiKey,
            modelId = modelId,
            baseUrl = "",
            title = title,
        )

        fun openai(baseUrl: String, apiKey: String, model: String, title: String) = page(
            target = PhoneKeyFragment.TARGET_OPENAI,
            apiKey = apiKey,
            modelId = model,
            baseUrl = baseUrl,
            title = title,
        )

        private fun page(
            target: String,
            apiKey: String,
            modelId: String,
            baseUrl: String,
            title: String,
        ) = KeyEntryChoiceFragment().apply {
            arguments = bundleOf(
                ARG_TARGET to target,
                ARG_KEY to apiKey,
                ARG_MODEL to modelId,
                ARG_URL to baseUrl,
                ARG_SCREEN_TITLE to title,
            )
        }
    }
}
