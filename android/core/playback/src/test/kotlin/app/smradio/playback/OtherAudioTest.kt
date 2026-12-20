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
        assertEquals(Action.DUCK, o.onChange(Mode.DUCK, others = 1, playing = true, now = 0))
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, others = 1, playing = true, now = 1_000))
        assertEquals(Action.RESTORE, o.onChange(Mode.DUCK, others = 0, playing = true, now = 60_000))
    }

    @Test fun `on pause while another app plays, playing again when it stops soon`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onChange(Mode.PAUSE, 1, playing = true, now = 0))
        assertEquals(Action.RESUME, o.onChange(Mode.PAUSE, 0, playing = false, now = 5 * 60_000L))
    }

    @Test fun `after a long video the radio stays paused`() {
        val o = OtherAudio()
        o.onChange(Mode.PAUSE, 1, playing = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = OtherAudio.RESUME_WITHIN_MS + 1))
    }

    @Test fun `if the listener starts the radio again during the video, it is left alone`() {
        val o = OtherAudio()
        o.onChange(Mode.PAUSE, 1, playing = true, now = 0)
        o.onChange(Mode.PAUSE, 1, playing = false, now = 100)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = true, now = 10_000))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = true, now = 20_000))
    }

    @Test fun `a paused radio is not touched, and the setting "off" does nothing`() {
        assertEquals(Action.NONE, OtherAudio().onChange(Mode.PAUSE, 1, playing = false, now = 0))
        assertEquals(Action.NONE, OtherAudio().onChange(Mode.OFF, 1, playing = true, now = 0))
    }

    @Test fun `switching the setting off while ducked brings the volume back`() {
        val o = OtherAudio()
        o.onChange(Mode.DUCK, 1, true, 0)
        assertEquals(Action.RESTORE, o.onChange(Mode.OFF, 1, true, 1_000))
    }

    @Test fun `stored names read back, anything else is a pause`() {
        assertEquals(Mode.PAUSE, Mode.of("PAUSE"))
        assertEquals(Mode.DUCK, Mode.of("DUCK"))
        assertEquals(Mode.PAUSE, Mode.of(null))
        assertEquals(Mode.PAUSE, Mode.of("SOMETHING_OLD"))
    }

    @Test fun `a quieter setting ducks to 10 percent`() {
        assertEquals(0.2f, Mode.DUCK.volume, 0.001f)
        assertEquals(0.1f, Mode.DUCK_QUIET.volume, 0.001f)
        assertEquals(Action.DUCK, OtherAudio().onChange(Mode.DUCK_QUIET, 1, true, 0))
    }

    @Test fun `a voice message takes the audio focus and pauses the radio — it plays again when the message ends`() {
        // log 03.12 10:02: Telegram voice → "потерян аудиофокус", the message ended, the radio stayed silent
        val o = OtherAudio()
        o.onFocusLost(Mode.DUCK, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, others = 1, playing = false, now = 800))
        assertEquals(Action.RESUME, o.onChange(Mode.DUCK, others = 0, playing = false, now = 30_000))
    }

    @Test fun `with "off" a lost focus is left as Android does it`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.OFF, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.OFF, others = 0, playing = false, now = 5_000))
    }

    @Test fun `a radio the listener paused stays paused after a voice message`() {
        // log 03.12 11:11: paused by hand, then a Telegram voice message — Android still reported a focus loss
        val o = OtherAudio()
        o.onFocusLost(Mode.DUCK, wasPlaying = false, now = 4_000)
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, others = 0, playing = false, now = 25_000))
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

    // D-174: two players fighting for the sound (log 20.12 15:50): another app that plays music takes the focus for good

    @Test fun `another player took the sound — the radio stays silent until the listener plays it`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 800, music = true))
        // it changes its station: a second of silence
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 5_000))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 6_000, music = true))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 60_000))
    }

    @Test fun `another player that still loads is not the end of its sound`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 800))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 3_000, music = true))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 9_000))
    }

    @Test fun `a voice message shorter than the settling time still brings the radio back`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        o.onForeignVoice(now = 100)
        assertEquals(Action.RESUME, o.onChange(Mode.PAUSE, 0, playing = false, now = 900))
    }

    @Test fun `a sound that comes long after the focus was taken has nothing to do with it`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        val late = OtherAudio.HEARD_WITHIN_MS + 1
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = late))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = late + 5_000))
    }

    @Test fun `resumed and taken again and again — the radio gives up`() {
        val o = OtherAudio()
        var resumed = 0
        var now = 0L
        var playing = true
        repeat(10) {
            o.onFocusLost(Mode.PAUSE, wasPlaying = playing, now = now)
            o.onChange(Mode.PAUSE, 1, playing = false, now = now + 800)
            playing = o.onChange(Mode.PAUSE, 0, playing = false, now = now + 2_000) == Action.RESUME
            if (playing) resumed++
            now += 2_500
        }
        assertEquals(OtherAudio.MAX_BOUNCES, resumed)
    }

    @Test fun `several voice messages with the radio between them each bring it back`() {
        val o = OtherAudio()
        for (start in listOf(0L, 60_000L, 120_000L, 180_000L, 240_000L)) {
            o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = start)
            o.onChange(Mode.PAUSE, 1, playing = false, now = start + 800)
            assertEquals(Action.RESUME, o.onChange(Mode.PAUSE, 0, playing = false, now = start + 10_000))
        }
    }

    @Test fun `a station pressed while another app sounds plays on`() {
        // log 20.12 14:46: the recording was pressed and paused a second later because of a sound that was there before
        for (mode in listOf(Mode.PAUSE, Mode.DUCK)) {
            val o = OtherAudio()
            assertEquals(Action.NONE, o.onChange(mode, 1, playing = false, now = 0))
            o.onUserPlay(others = 1)
            assertEquals(Action.NONE, o.onChange(mode, 1, playing = true, now = 1_000))
            assertEquals(Action.NONE, o.onChange(mode, 0, playing = true, now = 9_000))
        }
    }

    @Test fun `a new video is noticed although the old sound the listener agreed to still goes`() {
        // log 20.12 14:46-15:36: after one press of play the radio was deaf to every video for fifty minutes
        val o = OtherAudio()
        o.onUserPlay(others = 1)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = true, now = 1_000))
        assertEquals(Action.PAUSE, o.onChange(Mode.PAUSE, 2, playing = true, now = 60_000))
        assertEquals(Action.RESUME, o.onChange(Mode.PAUSE, 1, playing = false, now = 90_000))
    }

    @Test fun `after the sound the listener agreed to has ended, the next one counts again`() {
        val o = OtherAudio()
        o.onUserPlay(others = 1)
        o.onChange(Mode.PAUSE, 0, playing = true, now = 5_000)
        assertEquals(Action.PAUSE, o.onChange(Mode.PAUSE, 1, playing = true, now = 9_000))
    }

    @Test fun `a press of play ends the waiting - a later pause is the listener's own`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        o.onChange(Mode.PAUSE, 1, playing = false, now = 800)
        o.onUserPlay(others = 1)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 5_000))
        o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 6_000)
        o.onUserPlay(others = 0)
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = false, playing = false, now = 9_000))
    }

    @Test fun `quieter, then the focus is taken - afterwards the radio plays at full volume`() {
        val o = OtherAudio()
        assertEquals(Action.DUCK, o.onChange(Mode.DUCK, 1, playing = true, now = 0))
        o.onFocusLost(Mode.DUCK, wasPlaying = true, now = 1_000)
        o.onChange(Mode.DUCK, 1, playing = false, now = 1_800)
        assertEquals(Action.RESUME, o.onChange(Mode.DUCK, 0, playing = false, now = 9_000))
        assertEquals(Action.NONE, o.onChange(Mode.DUCK, 0, playing = true, now = 10_000))
    }
}
