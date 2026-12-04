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

    @Test fun `a quieter setting ducks to 10 percent`() {
        assertEquals(0.2f, Mode.DUCK.volume, 0.001f)
        assertEquals(0.1f, Mode.DUCK_QUIET.volume, 0.001f)
        assertEquals(Action.DUCK, OtherAudio().onChange(Mode.DUCK_QUIET, true, true, 0))
    }

    @Test fun `a voice message takes the audio focus and pauses the radio — it plays again when the message ends`() {
        // log 03.12 10:02: Telegram voice → "потерян аудиофокус", the message ended, the radio stayed silent
        val o = OtherAudio()
        o.onFocusLost(Mode.DUCK, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, othersPlaying = true, playing = false, now = 800))
        assertEquals(Action.RESUME, o.onChange(Mode.DUCK, othersPlaying = false, playing = false, now = 30_000))
    }

    @Test fun `with "off" a lost focus is left as Android does it`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.OFF, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.OFF, othersPlaying = false, playing = false, now = 5_000))
    }

    @Test fun `a radio the listener paused stays paused after a voice message`() {
        // log 03.12 11:11: paused by hand, then a Telegram voice message — Android still reported a focus loss
        val o = OtherAudio()
        o.onFocusLost(Mode.DUCK, wasPlaying = false, now = 4_000)
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, othersPlaying = false, playing = false, now = 25_000))
    }

    // D-128: a Telegram voice message is being RECORDED. Telegram does not ask for audio focus, so Android tells the
    // radio nothing; quieter is not enough — the music would get into the message. The radio pauses for the mic.

    @Test fun `someone records with the mic — the radio pauses even in the quieter mode, and plays again after`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onRecording(Mode.DUCK, recording = true, playing = true, now = 0))
        assertEquals(Action.RESUME, o.onRecording(Mode.DUCK, recording = false, playing = false, now = 40_000))
    }

    @Test fun `the mic does not touch the radio when the mode is off`() {
        val o = OtherAudio()
        assertEquals(Action.NONE, o.onRecording(Mode.OFF, recording = true, playing = true, now = 0))
        assertEquals(Action.NONE, o.onRecording(Mode.OFF, recording = false, playing = true, now = 1_000))
    }

    @Test fun `a radio paused by hand stays paused after the mic`() {
        val o = OtherAudio()
        assertEquals(Action.NONE, o.onRecording(Mode.DUCK, recording = true, playing = false, now = 0))
        assertEquals(Action.NONE, o.onRecording(Mode.DUCK, recording = false, playing = false, now = 30_000))
    }

    @Test fun `started again by hand while recording — left alone until the recording ends`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 0))
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 5_000))
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = false, playing = true, now = 20_000))
    }

    @Test fun `a recording longer than ten minutes does not start the radio again`() {
        val o = OtherAudio()
        o.onRecording(Mode.DUCK, recording = true, playing = true, now = 0)
        assertEquals(Action.NONE, o.onRecording(Mode.DUCK, recording = false, playing = false, now = 11 * 60_000L))
    }
}
