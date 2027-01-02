package org.tvtorrentplayer.tv.ui.downloads

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.leanback.widget.ViewHolderTask
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.databinding.DialogDeleteDownloadsBinding
import org.tvtorrentplayer.tv.databinding.FragmentDownloadsBinding
import org.tvtorrentplayer.tv.download.ReleaseTransfers
import org.tvtorrentplayer.tv.download.TransferFailure
import org.tvtorrentplayer.tv.download.TransferPhase
import org.tvtorrentplayer.tv.ui.details.openTitlePage

class DownloadsFragment : Fragment(R.layout.fragment_downloads) {
    private val transfers by lazy { ReleaseTransfers(TvApplication.from(requireContext())) }
    private val refresh = MutableStateFlow(0)
    private var binding: FragmentDownloadsBinding? = null
    private var dialog: Dialog? = null
    private var failure: Int? = null
    private var afterRemoval: Int? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentDownloadsBinding.bind(view)
        binding = ui
        val adapter = DownloadsAdapter(
            open = { openTitlePage(it.title.page) },
            remove = { confirm(listOf(it), all = false) },
        )
        val grid = ui.downloadList
        grid.itemAnimator = null
        grid.adapter = adapter
        grid.setOnKeyInterceptListener { event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyInterceptListener false
            val pos = grid.selectedPosition
            val deleting = grid.findFocus()?.id == R.id.download_delete
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (deleting) focusRow(pos) else leave()
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> focusRow(pos, delete = true)
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (pos <= 0) ui.deleteAll.requestFocus() else focusRow(pos - 1, deleting)
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> focusRow(pos + 1, deleting)
                else -> return@setOnKeyInterceptListener false
            }
            true
        }
        ui.deleteAll.setOnKeyListener { _, key, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (key) {
                KeyEvent.KEYCODE_DPAD_DOWN -> focusRow(0)
                KeyEvent.KEYCODE_DPAD_LEFT -> leave()
                else -> return@setOnKeyListener false
            }
            true
        }
        ui.deleteAll.setOnClickListener { confirm(adapter.currentList, all = true) }
        val feed = DownloadsFeed(TvApplication.from(requireContext()), transfers)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                refresh.collectLatest {

                    if (!isHidden) feed.observe().collect { render(ui, adapter, it) }
                }
            }
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) failure = null
        refresh.value++
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        binding?.downloadList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    fun focusList(): Boolean {
        val grid = binding?.downloadList ?: return false
        if (!grid.isShown || (grid.adapter?.itemCount ?: 0) == 0) return false
        grid.requestFocus()
        focusRow(grid.selectedPosition.coerceAtLeast(0))
        return grid.hasFocus()
    }

    private fun focusRow(position: Int, delete: Boolean = false) {
        val grid = binding?.downloadList ?: return
        if (position !in 0 until (grid.adapter?.itemCount ?: 0)) return
        grid.setSelectedPosition(position, ViewHolderTask { holder ->
            if (!grid.isShown || (activity as? MainActivity)?.isMainPaneOpen() != true) return@ViewHolderTask
            val row = (holder as DownloadsAdapter.Holder).binding
            (if (delete) row.downloadDelete else row.downloadOpen).requestFocus()
        })
    }

    private fun leave() {
        (activity as? MainActivity)?.leaveToSidebar()
    }

    private fun render(ui: FragmentDownloadsBinding, adapter: DownloadsAdapter, list: DownloadList) {
        val rows = list.rows
        val empty = rows.isEmpty()
        if (failure == R.string.downloads_usb_retry) {
            val missing = rows.any { row ->
                row.item.status.files.values.any { it.phase == TransferPhase.MISSING || it.phase == TransferPhase.PREPARING }
            }
            if (!missing) failure = null
        }
        val message = failure ?: when {
            list.phonePreparing -> R.string.phone_download_preparing
            list.nodeUnavailable -> R.string.error_node_unavailable
            list.loading -> R.string.downloads_node_loading
            else -> null
        }
        ui.downloadNotice.isVisible = message != null && !empty
        if (message != null) ui.downloadNotice.setText(message)
        ui.downloadEmpty.isVisible = empty
        ui.downloadEmpty.setText(message ?: R.string.downloads_empty)
        ui.downloadCount.text = if (empty) "" else rows.size.toString()
        ui.deleteAll.isVisible = !empty
        ui.downloadList.isVisible = !empty
        if (empty && !list.loading) {
            afterRemoval = null
            if (!isHidden && (activity as? MainActivity)?.isMainPaneOpen() == true) leave()
        }
        adapter.submitList(rows) {
            if (afterRemoval != null && !empty) ui.downloadList.post {

                val restore = afterRemoval ?: return@post
                if (binding === ui && adapter.itemCount > 0) {
                    afterRemoval = null
                    if (!isHidden && (activity as? MainActivity)?.isMainPaneOpen() == true) {
                        ui.downloadList.requestFocus()
                        focusRow(restore.coerceIn(0, adapter.itemCount - 1))
                    }
                }
            }
        }
    }

    private fun confirm(rows: List<DownloadRow>, all: Boolean) {
        if (rows.isEmpty() || dialog != null || rows.any { it.deleting }) return
        val selected = rows.toList()
        val content = DialogDeleteDownloadsBinding.inflate(layoutInflater)
        val prompt = Dialog(requireContext())
        dialog = prompt
        prompt.requestWindowFeature(Window.FEATURE_NO_TITLE)
        prompt.setContentView(content.root)
        prompt.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        content.confirmTitle.text = if (all) getString(R.string.downloads_delete_all_title, rows.size)
            else getString(R.string.downloads_delete_title, rows.single().title.heading)
        content.confirmMessage.text = buildString {
            append(getString(R.string.downloads_delete_message))
            if (rows.any { it.item.id.node != null }) append(" " + getString(R.string.downloads_node_warning))
        }
        content.confirmDelete.setText(if (all) R.string.downloads_delete_all else R.string.details_delete)
        content.confirmCancel.setOnClickListener { prompt.dismiss() }
        content.confirmDelete.setOnClickListener {
            prompt.dismiss()
            remove(selected)
        }
        prompt.setOnDismissListener { dialog = null }
        prompt.show()
        val width = minOf((520 * resources.displayMetrics.density).toInt(), resources.displayMetrics.widthPixels * 9 / 10)
        prompt.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        content.confirmCancel.requestFocus()
    }

    private fun remove(rows: List<DownloadRow>) {
        val index = binding?.downloadList?.selectedPosition ?: return
        val result = transfers.removeDownloads(rows.map { it.item })
        if (result == null) {
            Toast.makeText(requireContext(), R.string.downloads_busy, Toast.LENGTH_SHORT).show()
            return
        }
        failure = null
        viewLifecycleOwner.lifecycleScope.launch {
            val failures = result.await().values
            failure = when {
                failures.isEmpty() -> null
                failures.all { it == TransferFailure.USB_MISSING } -> R.string.downloads_usb_retry
                rows.size == 1 -> R.string.transfer_delete_failed
                else -> R.string.downloads_failed
            }
            afterRemoval = index
            refresh.value++
        }
    }
}
