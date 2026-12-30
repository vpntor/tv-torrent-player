package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.text.InputType
import androidx.core.os.bundleOf
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.vpn.UpstreamType

class UpstreamGuidedFragment : GuidedStepSupportFragment() {

    private var typeInput: UpstreamType = UpstreamType.SOCKS5
    private var hostInput: String = ""
    private var portInput: String = ""
    private var usernameInput: String = ""
    private var passwordInput: String = ""
    private var passwordEdited: Boolean = false

    override fun onCreateGuidance(savedInstanceState: Bundle?): GuidanceStylist.Guidance {
        return GuidanceStylist.Guidance(
            getString(R.string.settings_upstream),
            "",
            null,
            null,
        )
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        val storedType = runCatching {
            UpstreamType.valueOf(arguments?.getString(ARG_TYPE).orEmpty())
        }.getOrDefault(UpstreamType.SOCKS5)
        typeInput = storedType
        hostInput = arguments?.getString(ARG_HOST).orEmpty()
        val storedPort = arguments?.getInt(ARG_PORT) ?: 0
        portInput = if (storedPort == 0) "" else storedPort.toString()
        usernameInput = arguments?.getString(ARG_USERNAME).orEmpty()
        val passwordSet = arguments?.getBoolean(ARG_PASSWORD_SET) ?: false

        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_SOCKS5)
                .title(UpstreamType.SOCKS5.name)
                .checkSetId(CHECK_SET_TYPE)
                .checked(storedType == UpstreamType.SOCKS5)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_HTTP)
                .title(UpstreamType.HTTP.name)
                .checkSetId(CHECK_SET_TYPE)
                .checked(storedType == UpstreamType.HTTP)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_HOST)
                .title("Host")
                .editTitle(hostInput)
                .editable(true)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_PORT)
                .title("Port")
                .editTitle(portInput)
                .editable(true)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_USERNAME)
                .title("Username")
                .editTitle(usernameInput)
                .editable(true)
                .build(),
        )
        actions.add(
            GuidedAction.Builder(requireContext())
                .id(ACTION_PASSWORD)
                .title(getString(R.string.settings_upstream_password))
                .editTitle("")
                .description(
                    if (passwordSet) {
                        getString(R.string.settings_upstream_password_set)
                    } else {
                        getString(R.string.settings_upstream_not_set)
                    },
                )
                .editable(true)
                .inputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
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
        when (action.id) {
            ACTION_HOST -> hostInput = editedText(action)
            ACTION_PORT -> portInput = editedText(action)
            ACTION_USERNAME -> usernameInput = editedText(action)
            ACTION_PASSWORD -> {
                val label = getString(R.string.settings_upstream_password)
                val typed = action.editTitle?.toString().orEmpty()
                passwordInput = typed
                passwordEdited = true
                action.title = label
                action.editTitle = ""
                action.description = if (passwordInput.isNotEmpty()) {
                    getString(R.string.settings_upstream_password_set)
                } else {
                    getString(R.string.settings_upstream_not_set)
                }
                notifyActionChanged(findActionPositionById(ACTION_PASSWORD))
            }
        }
        return GuidedAction.ACTION_ID_CURRENT
    }

    private fun editedText(action: GuidedAction): String {
        val edited = action.editTitle
        if (edited != null) return edited.toString()
        return action.title?.toString().orEmpty()
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        when (action.id) {
            ACTION_SOCKS5 -> typeInput = UpstreamType.SOCKS5
            ACTION_HTTP -> typeInput = UpstreamType.HTTP
            ACTION_SAVE -> save()
            ACTION_CANCEL -> requireActivity().supportFragmentManager.popBackStack()
        }
    }

    private fun save() {
        val host = hostInput
        val portText = portInput
        val username = usernameInput
        val type = typeInput
        val edited = passwordEdited
        val typedPassword = passwordInput
        lifecycleScope.launch {
            val repo = TvApplication.from(requireContext()).settingsRepository
            val password = if (edited) typedPassword else repo.settings.first().upstreamPassword
            val port = portText.toIntOrNull() ?: 0
            repo.setUpstream(type, host, port, username, password)
            requireActivity().supportFragmentManager.popBackStack()
        }
    }

    companion object {
        private const val ARG_TYPE = "type"
        private const val ARG_HOST = "host"
        private const val ARG_PORT = "port"
        private const val ARG_USERNAME = "username"
        private const val ARG_PASSWORD_SET = "password_set"
        private const val CHECK_SET_TYPE = 9
        private const val ACTION_SOCKS5 = 1L
        private const val ACTION_HTTP = 2L
        private const val ACTION_HOST = 3L
        private const val ACTION_PORT = 4L
        private const val ACTION_USERNAME = 5L
        private const val ACTION_PASSWORD = 6L
        private const val ACTION_SAVE = 7L
        private const val ACTION_CANCEL = 8L

        fun newInstance(
            typeName: String,
            host: String,
            port: Int,
            username: String,
            passwordSet: Boolean,
        ) = UpstreamGuidedFragment().apply {
            arguments = bundleOf(
                ARG_TYPE to typeName,
                ARG_HOST to host,
                ARG_PORT to port,
                ARG_USERNAME to username,
                ARG_PASSWORD_SET to passwordSet,
            )
        }
    }
}
