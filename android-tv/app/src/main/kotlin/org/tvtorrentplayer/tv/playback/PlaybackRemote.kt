package org.tvtorrentplayer.tv.playback

object PlaybackRemote {
    const val KEYCODE_BACK = 4
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23
    const val KEYCODE_ENTER = 66
    const val KEYCODE_MENU = 82
    const val KEYCODE_MEDIA_PLAY_PAUSE = 85
    const val KEYCODE_MEDIA_REWIND = 89
    const val KEYCODE_MEDIA_FAST_FORWARD = 90
    const val KEYCODE_BUTTON_A = 96
    const val KEYCODE_BUTTON_SELECT = 109
    const val KEYCODE_MEDIA_PLAY = 126
    const val KEYCODE_MEDIA_PAUSE = 127
    const val KEYCODE_NUMPAD_ENTER = 160
    const val KEYCODE_MEDIA_AUDIO_TRACK = 222

    enum class Place { Picker, Stall, Error, Playing }

    enum class Action {
        Pass,
        Consume,
        ClosePicker,
        PickerUp,
        PickerDown,
        ConfirmTrack,
        ActivateStall,
        TransportUp,
        TransportDown,
        OpenDetails,
        TogglePlay,
        Play,
        Pause,
        PlayPause,
        SeekForward,
        SeekBack,
        OpenTracks,
    }

    fun isCenter(keyCode: Int): Boolean = keyCode == KEYCODE_DPAD_CENTER ||
        keyCode == KEYCODE_ENTER ||
        keyCode == KEYCODE_NUMPAD_ENTER ||
        keyCode == KEYCODE_BUTTON_A ||
        keyCode == KEYCODE_BUTTON_SELECT

    fun decide(place: Place, keyCode: Int, opensDetails: Boolean): Action {
        if (place == Place.Picker) {
            return when (keyCode) {
                KEYCODE_BACK, KEYCODE_MEDIA_AUDIO_TRACK, KEYCODE_MENU -> Action.ClosePicker
                KEYCODE_DPAD_UP -> Action.PickerUp
                KEYCODE_DPAD_DOWN -> Action.PickerDown
                else -> if (isCenter(keyCode)) Action.ConfirmTrack else Action.Consume
            }
        }
        if (place == Place.Stall) {
            return if (isCenter(keyCode)) Action.ActivateStall else Action.Pass
        }
        if (place == Place.Error) {
            return if (isMediaTransport(keyCode)) Action.Consume else Action.Pass
        }
        return when {
            keyCode == KEYCODE_DPAD_UP -> Action.TransportUp
            keyCode == KEYCODE_DPAD_DOWN -> Action.TransportDown
            isCenter(keyCode) && opensDetails -> Action.OpenDetails
            isCenter(keyCode) -> Action.TogglePlay
            keyCode == KEYCODE_MEDIA_PLAY -> Action.Play
            keyCode == KEYCODE_MEDIA_PAUSE -> Action.Pause
            keyCode == KEYCODE_MEDIA_PLAY_PAUSE -> Action.PlayPause
            keyCode == KEYCODE_DPAD_RIGHT || keyCode == KEYCODE_MEDIA_FAST_FORWARD -> Action.SeekForward
            keyCode == KEYCODE_DPAD_LEFT || keyCode == KEYCODE_MEDIA_REWIND -> Action.SeekBack
            keyCode == KEYCODE_MENU || keyCode == KEYCODE_MEDIA_AUDIO_TRACK -> Action.OpenTracks
            else -> Action.Pass
        }
    }

    private fun isMediaTransport(keyCode: Int): Boolean =
        keyCode == KEYCODE_MEDIA_PLAY ||
            keyCode == KEYCODE_MEDIA_PAUSE ||
            keyCode == KEYCODE_MEDIA_PLAY_PAUSE ||
            keyCode == KEYCODE_MEDIA_FAST_FORWARD ||
            keyCode == KEYCODE_MEDIA_REWIND
}
