package org.tvtorrentplayer.tv.ui.browse

object SidebarFocus {

    enum class Pane {
        Sidebar,
        Main,
    }

    enum class Key {
        Up,
        Down,
        Left,
        Right,
        Select,
    }

    enum class Arrival {
        SidebarWalk,
        TitleOpened,
        TitleClosed,
    }

    enum class TitleControl {
        Play,
        Trailer,
        Audio,
        Episode,
    }

    fun paneAfter(arrival: Arrival): Pane = when (arrival) {
        Arrival.SidebarWalk -> Pane.Sidebar
        Arrival.TitleOpened -> Pane.Main
        Arrival.TitleClosed -> Pane.Sidebar
    }

    fun titleControl(
        playShown: Boolean,
        trailerShown: Boolean,
        audioShown: Boolean,
        episodeShown: Boolean,
    ): TitleControl? = when {
        playShown -> TitleControl.Play
        episodeShown -> TitleControl.Episode
        trailerShown -> TitleControl.Trailer
        audioShown -> TitleControl.Audio
        else -> null
    }

    fun nextPane(pane: Pane, key: Key): Pane = when (pane) {
        Pane.Sidebar -> when (key) {
            Key.Up, Key.Down, Key.Left -> Pane.Sidebar
            Key.Right, Key.Select -> Pane.Main
        }
        Pane.Main -> when (key) {
            Key.Left -> Pane.Sidebar
            Key.Up, Key.Down, Key.Right, Key.Select -> Pane.Main
        }
    }

    fun allowsContentFocus(pane: Pane): Boolean = pane == Pane.Main

    fun keyForFocusDirection(direction: Int): Key? = when (direction) {
        FOCUS_LEFT -> Key.Left
        FOCUS_UP -> Key.Up
        FOCUS_RIGHT -> Key.Right
        FOCUS_DOWN -> Key.Down
        else -> null
    }

    fun keyForKeyCode(keyCode: Int): Key? = when (keyCode) {
        KEYCODE_DPAD_UP -> Key.Up
        KEYCODE_DPAD_DOWN -> Key.Down
        KEYCODE_DPAD_LEFT -> Key.Left
        KEYCODE_DPAD_RIGHT -> Key.Right
        KEYCODE_DPAD_CENTER, KEYCODE_ENTER -> Key.Select
        else -> null
    }

    private const val FOCUS_LEFT = 17
    private const val FOCUS_UP = 33
    private const val FOCUS_RIGHT = 66
    private const val FOCUS_DOWN = 130
    private const val KEYCODE_DPAD_UP = 19
    private const val KEYCODE_DPAD_DOWN = 20
    private const val KEYCODE_DPAD_LEFT = 21
    private const val KEYCODE_DPAD_RIGHT = 22
    private const val KEYCODE_DPAD_CENTER = 23
    private const val KEYCODE_ENTER = 66
}
