package org.tvtorrentplayer.tv.ui.error

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.databinding.FragmentErrorStateBinding

class ErrorStateFragment : Fragment() {

    private var _binding: FragmentErrorStateBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentErrorStateBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val message = requireArguments().getString(ARG_MESSAGE).orEmpty()
        val actionLabel = requireArguments().getString(ARG_ACTION_LABEL).orEmpty()
        val hint = requireArguments().getString(ARG_HINT).orEmpty()
        val showSettings = requireArguments().getBoolean(ARG_SHOW_SETTINGS, false)

        binding.errorTitle.text = message
        binding.errorPrimaryAction.text = actionLabel
        if (hint.isNotBlank()) {
            binding.errorHint.visibility = View.VISIBLE
            binding.errorHint.text = hint
        } else {
            binding.errorHint.visibility = View.GONE
        }
        if (showSettings) {
            binding.errorSettingsAction.visibility = View.VISIBLE
            binding.errorSettingsAction.setOnClickListener {
                (activity as? MainActivity)?.let { main ->
                    main.popOverlay(notifyDismiss = true)
                    main.openSettingsTab()
                }
            }
        } else {
            binding.errorSettingsAction.visibility = View.GONE
        }

        binding.errorPrimaryAction.setOnClickListener {
            val retry = requireArguments().getBoolean(ARG_PRIMARY_RETRIES, true)

            (activity as? MainActivity)?.popOverlay(notifyDismiss = false)
            parentFragmentManager.setFragmentResult(
                resultRequestKey(),
                bundleOf(
                    RESULT_ACTION to true,
                    RESULT_PRIMARY_RETRIES to retry,
                ),
            )
            (activity as? org.tvtorrentplayer.tv.ui.playback.PlaybackActivity)?.dismissPlaybackError()
        }
        hideKeyboard(view)
        view.post {
            if (!isAdded) return@post
            hideKeyboard(view)
            _binding?.errorPrimaryAction?.requestFocus()
        }
    }

    fun resultRequestKey(): String =
        arguments?.getString(ARG_REQUEST_KEY)?.takeIf { it.isNotBlank() } ?: REQUEST_KEY

    private fun hideKeyboard(anchor: View) {
        val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(anchor.windowToken, 0)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val REQUEST_KEY = "error_state_action"
        const val RESULT_ACTION = "primary"
        const val RESULT_PRIMARY_RETRIES = "primary_retries"
        const val RESULT_DISMISSED = "dismissed"

        private const val ARG_REQUEST_KEY = "request_key"
        private const val ARG_MESSAGE = "message"
        private const val ARG_ACTION_LABEL = "action_label"
        private const val ARG_PRIMARY_RETRIES = "primary_retries"
        private const val ARG_HINT = "hint"
        private const val ARG_SHOW_SETTINGS = "show_settings"

        fun newInstance(
            message: String,
            primaryActionLabel: String,
            primaryRetriesHealth: Boolean = true,
            hint: String? = null,
            showSettings: Boolean = false,
            requestKey: String? = null,
        ): ErrorStateFragment =
            ErrorStateFragment().apply {
                arguments = bundleOf(
                    ARG_MESSAGE to message,
                    ARG_ACTION_LABEL to primaryActionLabel,
                    ARG_PRIMARY_RETRIES to primaryRetriesHealth,
                    ARG_HINT to hint.orEmpty(),
                    ARG_SHOW_SETTINGS to showSettings,
                    ARG_REQUEST_KEY to requestKey,
                )
            }

        fun unavailable(
            message: String,
            retryLabel: String,
            hint: String,
        ): ErrorStateFragment =
            newInstance(
                message = message,
                primaryActionLabel = retryLabel,
                primaryRetriesHealth = true,
                hint = hint,
                showSettings = true,
            )
    }
}
