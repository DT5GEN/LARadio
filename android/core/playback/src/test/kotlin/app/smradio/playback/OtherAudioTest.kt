package app.smradio.playback

import app.smradio.playback.OtherAudio.Action
import app.smradio.playback.OtherAudio.Mode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Another app starts sound (a YouTube or Telegram video) without asking for audio focus: the radio steps back —
 * quieter or on pause — and comes back when it stops.
 */
class OtherAudioTest {
    @Test fun `quieter while another app plays, back to normal when it stops`() {
        val o = OtherAudio()
        assertEquals(Action.DUCK, o.onChange(Mode.DUCK, othersPlaying = true, playing = true, now = 0))
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, othersPlaying = true, playing = true, now = 1_000))
        assertEquals(Action.RESTORE, o.onChange(Mode.DUCK, othersPlaying = false, playing = true, now = 60_000))
    }

    @Test fun `on pause while another app plays, playing again when it stops soon`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onChange(Mode.PAUSE, true, playing = true, now = 0))
        assertEquals(Action.RESUME, o.onChange(Mode.PAUSE, false, playing = false, now = 5 * 60_000L))
    }

    @Test fun `after a long video the radio stays paused`() {
        val o = OtherAudio()
        o.onChange(Mode.PAUSE, true, playing = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, false, playing = false, now = OtherAudio.RESUME_WITHIN_MS + 1))
    }

    @Test fun `if the listener starts the radio again during the video, it is left alone`() {
        val o = OtherAudio()
        o.onChange(Mode.PAUSE, true, playing = true, now = 0)
        o.onChange(Mode.PAUSE, true, playing = false, now = 100)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, true, playing = true, now = 10_000))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, false, playing = true, now = 20_000))
    }

    @Test fun `a paused radio is not touched, and the setting "off" does nothing`() {
        assertEquals(Action.NONE, OtherAudio().onChange(Mode.PAUSE, true, playing = false, now = 0))
        assertEquals(Action.NONE, OtherAudio().onChange(Mode.OFF, true, playing = true, now = 0))
    }

    @Test fun `switching the setting off while ducked brings the volume back`() {
        val o = OtherAudio()
        o.onChange(Mode.DUCK, true, true, 0)
        assertEquals(Action.RESTORE, o.onChange(Mode.OFF, true, true, 1_000))
    }

    @Test fun `stored names read back, anything else is ducking`() {
        assertEquals(Mode.PAUSE, Mode.of("PAUSE"))
        assertEquals(Mode.DUCK, Mode.of(null))
    }
}
