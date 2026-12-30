package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.*
import org.junit.Test

class TransferUiTest {
    @Test fun activeAndSavedItemsNeverOfferDownloadOrAnImplicitCancel() {
        assertEquals(TransferAction.DOWNLOAD, TransferUi.action(saved = false, busy = false))
        assertEquals(TransferAction.DELETE, TransferUi.action(saved = true, busy = false))
        assertEquals(TransferAction.BUSY, TransferUi.action(saved = false, busy = true))
        assertEquals(TransferAction.BUSY, TransferUi.action(saved = true, busy = true))
    }

    @Test fun bulkButtonsOnlyAddFilesWhenThePreviousTransfersHaveSettled() {
        val active = EpisodeTransferUi(TransferAction.DELETE, "", 0)
        val busy = active.copy(action = TransferAction.BUSY)
        val saved = active.copy(complete = true)
        assertFalse(TransferUi.canAddRemaining(listOf(busy, null)))
        assertFalse(TransferUi.canAddRemaining(listOf(active, null)))
        assertFalse(TransferUi.canAddRemaining(listOf(saved, saved)))
        assertTrue(TransferUi.canAddRemaining(listOf(saved, null)))
        assertTrue(TransferUi.canAddRemaining(listOf(null, null)))
    }

    @Test fun upFromTransferSlotGoesToTheVisibleSeasonAction() {
        val start = EpisodeListFocus.Place(1, EpisodeListFocus.Column.Delete)
        val to = EpisodeListFocus.after(start, 3, false, EpisodeListFocus.Key.Up, seasonDownloadAbove = true)
        assertEquals(EpisodeListFocus.Place(1, EpisodeListFocus.Column.SeasonDownload), to)
    }
}
