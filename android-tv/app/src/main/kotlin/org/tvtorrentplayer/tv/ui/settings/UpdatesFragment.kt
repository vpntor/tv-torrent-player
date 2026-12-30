package org.tvtorrentplayer.tv.ui.settings

import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.leanback.widget.GuidedActionsStylist
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.UpdateSettings
import org.tvtorrentplayer.tv.update.Phase
import org.tvtorrentplayer.tv.update.UpdateState
import org.tvtorrentplayer.tv.update.UpdateError
import org.tvtorrentplayer.tv.update.installedLabel
import org.tvtorrentplayer.tv.update.message

class UpdatesFragment : GuidedStepSupportFragment() {
    private val controller get() = TvApplication.from(requireContext()).updates

    override fun onCreateActionsStylist() = object : GuidedActionsStylist() {
        override fun onBindViewHolder(holder: ViewHolder, action: GuidedAction) {
            super.onBindViewHolder(holder, action)
            holder.itemView.setBackgroundResource(R.drawable.bg_button_secondary)
            holder.titleView?.maxLines = 2
            holder.checkmarkView?.imageTintList = requireContext().getColorStateList(R.color.tv_accent)
        }
    }

    override fun onCreateGuidance(savedInstanceState: Bundle?) = GuidanceStylist.Guidance(
        getString(R.string.update_title), description(controller.state.value), null, null,
    )

    private fun description(state: UpdateState): String {
        val status = state.error?.let { getString(it.message) } ?: when (state.phase) {
            Phase.DISABLED -> getString(R.string.update_disabled)
            Phase.IDLE -> getString(R.string.update_hint)
            Phase.CHECKING -> getString(R.string.update_checking)
            Phase.CURRENT -> getString(R.string.update_current)
            Phase.AVAILABLE -> getString(R.string.update_can_download)
            Phase.DOWNLOADING -> getString(R.string.update_progress, state.progress)
            Phase.WAITING -> getString(R.string.update_wait)
            Phase.READY -> getString(R.string.update_ready)
            Phase.INSTALLING -> getString(R.string.update_installing)
            Phase.ERROR -> getString(R.string.update_failed)
        }
        return listOfNotNull(
            getString(R.string.update_installed, installedLabel),
            state.release?.let { getString(R.string.update_available, it.label) },
            status,
            state.release?.notesFor(resources.configuration.locales[0].language)
                ?.takeIf { state.error == null && it.isNotBlank() && state.phase == Phase.READY },
        ).joinToString("\n\n")
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        guidanceStylist.descriptionView?.apply {
            maxLines = 12
            setTextColor(requireContext().getColor(R.color.tv_text_primary))
        }
        guidanceStylist.titleView?.setTextColor(requireContext().getColor(R.color.tv_accent))
        view.findViewById<View>(androidx.leanback.R.id.guidance_container)
            ?.setBackgroundResource(R.color.tv_bg_elevated)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var previous: Triple<Phase, UpdateError?, UpdateSettings>? = null
                combine(controller.state, controller.options) { state, settings -> state to settings }
                    .collect { (state, settings) ->
                        guidanceStylist.descriptionView?.text = description(state)
                        val key = Triple(state.phase, state.error, settings)
                        if (key == previous) return@collect
                        previous = key
                        val selected = actions.getOrNull(selectedActionPosition)?.id
                        val fresh = mutableListOf<GuidedAction>()
                        onCreateActions(fresh, null)
                        setActions(fresh)
                        selectedActionPosition = fresh.indexOfFirst { it.id == selected }.coerceAtLeast(0)
                    }
            }
        }
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        fun row(id: Long, title: Int, value: Boolean? = null) {
            val builder = GuidedAction.Builder(requireContext()).id(id).title(getString(title))
            if (value != null) builder.checkSetId(GuidedAction.CHECKBOX_CHECK_SET_ID).checked(value)
            actions.add(builder.build())
        }
        val state = controller.state.value
        val settings = controller.options.value
        when (state.phase) {
            Phase.DISABLED, Phase.INSTALLING -> {
                row(BACK, R.string.update_back)
                return
            }
            Phase.CHECKING, Phase.DOWNLOADING, Phase.WAITING -> row(CANCEL, R.string.guided_cancel)
            Phase.ERROR -> row(CHECK, R.string.action_retry)
            Phase.READY, Phase.AVAILABLE -> {
                if (state.phase == Phase.READY) row(INSTALL, if (state.error == null) R.string.update_now else R.string.action_retry)
                else row(DOWNLOAD, R.string.update_download)
                row(LATER, R.string.update_later)
                row(CHECK, R.string.update_check)
            }
            else -> row(CHECK, R.string.update_check)
        }
        row(AUTO_CHECK, R.string.update_auto_check, settings.automaticChecks)
        row(AUTO_DOWNLOAD, R.string.update_auto_download, settings.backgroundDownload)
        if (Build.VERSION.SDK_INT >= 31) row(AUTO_INSTALL, R.string.update_auto_install, settings.installWhenIdle)
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val options = controller.options.value
        when (action.id) {
            CHECK -> controller.check()
            CANCEL -> controller.cancel()
            INSTALL -> controller.updateNow()
            DOWNLOAD -> controller.download()
            BACK -> parentFragmentManager.popBackStack()
            LATER -> {
                controller.later()
                parentFragmentManager.popBackStack()
            }
            AUTO_CHECK -> controller.changeOptions(options.copy(automaticChecks = !options.automaticChecks))
            AUTO_DOWNLOAD -> controller.changeOptions(options.copy(backgroundDownload = !options.backgroundDownload))
            AUTO_INSTALL -> controller.changeOptions(options.copy(installWhenIdle = !options.installWhenIdle))
        }
    }

    private companion object {
        const val CHECK = 1L
        const val DOWNLOAD = 2L
        const val INSTALL = 3L
        const val LATER = 4L
        const val CANCEL = 5L
        const val AUTO_CHECK = 6L
        const val AUTO_DOWNLOAD = 7L
        const val AUTO_INSTALL = 8L
        const val BACK = 9L
    }
}
