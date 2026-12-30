package org.tvtorrentplayer.tv.ui.settings

import android.os.Bundle
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.tvtorrentplayer.tv.download.DeviceVolumes
import org.tvtorrentplayer.tv.download.LocalSpace
import org.tvtorrentplayer.tv.download.StorageLine
import androidx.leanback.app.GuidedStepSupportFragment
import androidx.leanback.widget.GuidanceStylist
import androidx.leanback.widget.GuidedAction
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.download.SaveTarget
import org.tvtorrentplayer.tv.download.SaveTargetChoice

class StorageGuidedFragment : GuidedStepSupportFragment() {

    private var usbMounted = false

    override fun onCreateGuidance(savedInstanceState: Bundle?) = GuidanceStylist.Guidance(
        getString(R.string.settings_storage), getString(R.string.settings_storage_desc), null, null,
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = TvApplication.from(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.volumeRevision.collect {
                    val space = DeviceVolumes.space(app)
                    guidanceStylist.descriptionView?.text = description(space)
                    if (usbMounted != (space.usb != null)) {
                        val id = actions.getOrNull(selectedActionPosition)?.id
                        usbMounted = space.usb != null
                        val fresh = mutableListOf<GuidedAction>()
                        onCreateActions(fresh, null)
                        setActions(fresh)
                        selectedActionPosition = fresh.indexOfFirst { item -> item.id == id }.coerceAtLeast(0)
                    }
                }
            }
        }
    }

    private fun description(space: LocalSpace): String {
        val selected = arguments?.getString(ARG_SELECTED)
        val node = arguments?.getLong(ARG_NODE, -1L) ?: -1L
        fun line(name: Int, bytes: Long) =
            getString(name) + " · " + getString(R.string.settings_storage_free, StorageLine.format(bytes))
        return listOfNotNull(
            space.usb?.let { line(R.string.settings_storage_usb, it) } ?: getString(R.string.storage_missing),
            line(R.string.settings_storage_tv, space.tv),
            if (selected == "home_node" && node >= 0) line(R.string.settings_storage_home, node) else null,
            getString(R.string.storage_buffer_hint),
        ).joinToString("\n")
    }

    override fun onCreateActions(actions: MutableList<GuidedAction>, savedInstanceState: Bundle?) {
        val selected = arguments?.getString(ARG_SELECTED).orEmpty()
        actions.add(choice(ACTION_AUTO, R.string.storage_auto, SaveTargetChoice.auto(selected)))
        actions.add(choice(ACTION_TV, R.string.settings_storage_tv, selected == SaveTargetChoice.storedValue(SaveTarget.TV)))
        if (usbMounted || selected == "usb") {
            actions.add(choice(ACTION_USB, R.string.settings_storage_usb, selected == SaveTargetChoice.storedValue(SaveTarget.USB)))
        }
        actions.add(
            choice(
                ACTION_NODE,
                R.string.settings_storage_home,
                selected == SaveTargetChoice.storedValue(SaveTarget.HOME_NODE),
            ),
        )
    }

    override fun onGuidedActionClicked(action: GuidedAction) {
        val stored = when (action.id) {
            ACTION_AUTO -> ""
            ACTION_USB -> SaveTargetChoice.storedValue(SaveTarget.USB)
            ACTION_NODE -> SaveTargetChoice.storedValue(SaveTarget.HOME_NODE)
            else -> SaveTargetChoice.storedValue(SaveTarget.TV)
        }
        lifecycleScope.launch {
            TvApplication.from(requireContext()).settingsRepository.setSaveTarget(stored)
            parentFragmentManager.popBackStack()
        }
    }

    private fun choice(id: Long, titleRes: Int, checked: Boolean): GuidedAction =
        GuidedAction.Builder(requireContext())
            .id(id)
            .title(getString(titleRes))
            .checkSetId(CHECK_SET)
            .checked(checked)
            .build()

    companion object {
        private const val ARG_SELECTED = "selected"
        private const val ARG_NODE = "node"
        private const val CHECK_SET = 11
        private const val ACTION_AUTO = 4L
        private const val ACTION_TV = 1L
        private const val ACTION_USB = 2L
        private const val ACTION_NODE = 3L

        fun newInstance(selected: String, nodeFree: Long?) =
            StorageGuidedFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_SELECTED, selected)
                    putLong(ARG_NODE, nodeFree ?: -1L)
                }
            }
    }
}
