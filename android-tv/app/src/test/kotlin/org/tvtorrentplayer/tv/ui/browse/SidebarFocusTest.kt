package org.tvtorrentplayer.tv.ui.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidebarFocusTest {

    @Test
    fun upAndDownStayInTheSidebar() {
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, SidebarFocus.Key.Up),
        )
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, SidebarFocus.Key.Down),
        )
    }

    @Test
    fun leftOnTheSidebarStays() {
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, SidebarFocus.Key.Left),
        )
    }

    @Test
    fun rightAndSelectEnterTheMainPane() {
        assertEquals(
            SidebarFocus.Pane.Main,
            SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, SidebarFocus.Key.Right),
        )
        assertEquals(
            SidebarFocus.Pane.Main,
            SidebarFocus.nextPane(SidebarFocus.Pane.Sidebar, SidebarFocus.Key.Select),
        )
    }

    @Test
    fun leftFromTheMainPaneReturnsToTheSidebar() {
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.nextPane(SidebarFocus.Pane.Main, SidebarFocus.Key.Left),
        )
    }

    @Test
    fun mainPaneKeepsUpDownRightAndSelect() {
        assertEquals(SidebarFocus.Pane.Main, SidebarFocus.nextPane(SidebarFocus.Pane.Main, SidebarFocus.Key.Up))
        assertEquals(SidebarFocus.Pane.Main, SidebarFocus.nextPane(SidebarFocus.Pane.Main, SidebarFocus.Key.Down))
        assertEquals(SidebarFocus.Pane.Main, SidebarFocus.nextPane(SidebarFocus.Pane.Main, SidebarFocus.Key.Right))
        assertEquals(SidebarFocus.Pane.Main, SidebarFocus.nextPane(SidebarFocus.Pane.Main, SidebarFocus.Key.Select))
    }

    @Test
    fun contentTakesFocusOnlyAfterEntering() {
        assertFalse(SidebarFocus.allowsContentFocus(SidebarFocus.Pane.Sidebar))
        assertTrue(SidebarFocus.allowsContentFocus(SidebarFocus.Pane.Main))
    }

    @Test
    fun walkingTheSidebarDoesNotEnterATitle() {
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.paneAfter(SidebarFocus.Arrival.SidebarWalk),
        )
    }

    @Test
    fun openingATitleEntersThePage() {
        assertEquals(
            SidebarFocus.Pane.Main,
            SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleOpened),
        )
    }

    @Test
    fun backFromATitleReturnsToTheSidebar() {
        assertEquals(
            SidebarFocus.Pane.Sidebar,
            SidebarFocus.paneAfter(SidebarFocus.Arrival.TitleClosed),
        )
    }

    @Test
    fun titleControlPrefersPlayThenEpisodeThenTrailerThenAudio() {
        assertEquals(
            SidebarFocus.TitleControl.Play,
            SidebarFocus.titleControl(playShown = true, trailerShown = true, audioShown = true, episodeShown = true),
        )
        assertEquals(
            SidebarFocus.TitleControl.Episode,
            SidebarFocus.titleControl(playShown = false, trailerShown = true, audioShown = true, episodeShown = true),
        )
        assertEquals(
            SidebarFocus.TitleControl.Trailer,
            SidebarFocus.titleControl(playShown = false, trailerShown = true, audioShown = true, episodeShown = false),
        )
        assertEquals(
            SidebarFocus.TitleControl.Audio,
            SidebarFocus.titleControl(playShown = false, trailerShown = false, audioShown = true, episodeShown = false),
        )
        assertNull(
            SidebarFocus.titleControl(playShown = false, trailerShown = false, audioShown = false, episodeShown = false),
        )
    }

    @Test
    fun dpadCenterIsSelectAndFocusRightIsNot() {
        assertEquals(SidebarFocus.Key.Select, SidebarFocus.keyForKeyCode(23))
        assertEquals(SidebarFocus.Key.Select, SidebarFocus.keyForKeyCode(66))
        assertEquals(SidebarFocus.Key.Right, SidebarFocus.keyForKeyCode(22))
        assertEquals(SidebarFocus.Key.Right, SidebarFocus.keyForFocusDirection(66))
        assertEquals(SidebarFocus.Key.Left, SidebarFocus.keyForFocusDirection(17))
        assertEquals(SidebarFocus.Key.Up, SidebarFocus.keyForFocusDirection(33))
        assertEquals(SidebarFocus.Key.Down, SidebarFocus.keyForFocusDirection(130))
        assertNull(SidebarFocus.keyForKeyCode(4))
        assertNull(SidebarFocus.keyForFocusDirection(2))
    }
}
