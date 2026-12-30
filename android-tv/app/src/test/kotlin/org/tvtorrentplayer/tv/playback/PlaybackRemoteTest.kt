package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRemoteTest {

    @Test
    fun okDuringPlaybackTogglesPauseAndDoesNotOpenTracks() {
        val centers = listOf(
            PlaybackRemote.KEYCODE_DPAD_CENTER,
            PlaybackRemote.KEYCODE_ENTER,
            PlaybackRemote.KEYCODE_NUMPAD_ENTER,
            PlaybackRemote.KEYCODE_BUTTON_A,
            PlaybackRemote.KEYCODE_BUTTON_SELECT,
        )
        for (key in centers) {
            assertEquals(
                PlaybackRemote.Action.TogglePlay,
                PlaybackRemote.decide(PlaybackRemote.Place.Playing, key, opensDetails = false),
            )
        }
        assertEquals(
            PlaybackRemote.Action.OpenTracks,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Playing,
                PlaybackRemote.KEYCODE_MENU,
                opensDetails = false,
            ),
        )
    }

    @Test
    fun okOnAnArmedDetailsButtonOpensDetails() {
        assertEquals(
            PlaybackRemote.Action.OpenDetails,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Playing,
                PlaybackRemote.KEYCODE_DPAD_CENTER,
                opensDetails = true,
            ),
        )
    }

    @Test
    fun okConfirmsATrackAndActivatesAStallButton() {
        val centers = listOf(
            PlaybackRemote.KEYCODE_DPAD_CENTER,
            PlaybackRemote.KEYCODE_ENTER,
            PlaybackRemote.KEYCODE_NUMPAD_ENTER,
            PlaybackRemote.KEYCODE_BUTTON_A,
            PlaybackRemote.KEYCODE_BUTTON_SELECT,
        )
        for (key in centers) {
            assertEquals(
                PlaybackRemote.Action.ConfirmTrack,
                PlaybackRemote.decide(PlaybackRemote.Place.Picker, key, opensDetails = false),
            )
            assertEquals(
                PlaybackRemote.Action.ActivateStall,
                PlaybackRemote.decide(PlaybackRemote.Place.Stall, key, opensDetails = false),
            )
        }
        assertEquals(
            PlaybackRemote.Action.Pass,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Stall,
                PlaybackRemote.KEYCODE_MENU,
                opensDetails = false,
            ),
        )
    }

    @Test
    fun mediaPlayAndPauseStayOnTheirOwnKeys() {
        assertEquals(
            PlaybackRemote.Action.Play,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Playing,
                PlaybackRemote.KEYCODE_MEDIA_PLAY,
                opensDetails = false,
            ),
        )
        assertEquals(
            PlaybackRemote.Action.Pause,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Playing,
                PlaybackRemote.KEYCODE_MEDIA_PAUSE,
                opensDetails = false,
            ),
        )
        assertEquals(
            PlaybackRemote.Action.PlayPause,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Playing,
                PlaybackRemote.KEYCODE_MEDIA_PLAY_PAUSE,
                opensDetails = false,
            ),
        )
        assertEquals(
            PlaybackRemote.Action.Pass,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Error,
                PlaybackRemote.KEYCODE_DPAD_CENTER,
                opensDetails = false,
            ),
        )
        assertEquals(
            PlaybackRemote.Action.Consume,
            PlaybackRemote.decide(
                PlaybackRemote.Place.Error,
                PlaybackRemote.KEYCODE_MEDIA_PLAY_PAUSE,
                opensDetails = false,
            ),
        )
    }

    @Test fun audioButtonTogglesThePickerAndBackClosesItWithoutExitingPlayback() {
        val audio = PlaybackRemote.KEYCODE_MEDIA_AUDIO_TRACK
        assertEquals(PlaybackRemote.Action.OpenTracks, PlaybackRemote.decide(PlaybackRemote.Place.Playing, audio, false))
        for (key in listOf(audio, PlaybackRemote.KEYCODE_BACK, PlaybackRemote.KEYCODE_MENU)) {
            assertEquals(PlaybackRemote.Action.ClosePicker, PlaybackRemote.decide(PlaybackRemote.Place.Picker, key, false))
        }
        assertEquals(PlaybackRemote.Action.Pass, PlaybackRemote.decide(PlaybackRemote.Place.Stall, audio, false))
    }
}
