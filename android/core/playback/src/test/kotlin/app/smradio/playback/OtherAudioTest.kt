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

    @Test fun `another player took the sound — the radio stays silent, if that is the choice`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 800, music = true, afterMusic = false))
        // it changes its station: a second of silence
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 5_000))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 6_000, music = true, afterMusic = false))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 60_000))
    }

    @Test fun `another player that still loads is not the end of its sound`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 800))
        assertEquals(Action.NONE, o.onChange(Mode.PAUSE, 1, playing = false, now = 3_000, music = true, afterMusic = false))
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

    // D-196: YouTube takes the focus for good and calls its sound music, just as a player does (log 23.12)

    /** The radio with another app beside it: what the watcher does, second by second. */
    private class Stage(val mode: Mode = Mode.PAUSE, val afterMusic: Boolean = true) {
        val o = OtherAudio()
        var playing = true
        var sounds = false
        var music = true
        var now = 0L
        val resumed = mutableListOf<Long>()

        private fun look() {
            when (o.onChange(mode, if (sounds) 1 else 0, playing, now, music = sounds && music, afterMusic = afterMusic)) {
                Action.RESUME -> { playing = true; resumed += now }
                Action.PAUSE -> playing = false
                else -> Unit
            }
        }

        /** the time goes on to [at]; the watcher looks again when it was asked to */
        fun until(at: Long) {
            while (true) {
                val next = o.checkAt?.takeIf { it <= at } ?: break
                now = maxOf(now, next)
                look()
            }
            now = at
        }

        fun start(at: Long, music: Boolean = true, focus: Boolean = true) {
            until(at)
            this.music = music
            if (focus) { o.onFocusLost(mode, playing, now); playing = false }
            sounds = true
            look()
        }

        fun stop(at: Long) { until(at); sounds = false; look() }
    }

    private fun at(h: Int, m: Int, s: Double) = ((h * 60 + m) * 60_000L + (s * 1000).toLong())

    @Test fun `the radio plays again five seconds after the video - log 23-12, 01-28-40`() {
        val r = Stage()
        r.start(at(1, 28, 40.098))
        r.stop(at(1, 28, 43.914))
        r.until(at(1, 28, 48.913))
        assertEquals(false, r.playing)
        r.until(at(1, 28, 48.914))
        assertEquals(true, r.playing)
    }

    @Test fun `one video after another - log 23-12, from 00-50-55 to 01-05-06`() {
        val r = Stage()
        for ((from, to) in listOf(
            at(0, 50, 55.970) to at(0, 53, 48.266), at(0, 53, 53.790) to at(0, 54, 0.366), at(0, 54, 28.198) to at(0, 54, 34.385),
            at(0, 55, 0.632) to at(1, 1, 0.808), at(1, 1, 13.807) to at(1, 5, 6.374),
        )) {
            r.start(from)
            assertEquals("silent under the video", false, r.playing)
            r.stop(to)
        }
        r.until(at(1, 6, 0.0))
        assertEquals(true, r.playing)
        assertEquals("after each of them", 5, r.resumed.size)
        assertEquals(at(1, 5, 11.374), r.resumed.last())
    }

    @Test fun `a player that changes its song keeps the sound`() {
        val r = Stage()
        r.start(0)
        var t = 60_000L
        for (gap in listOf(1_000L, 2_000L, 3_000L, 1_500L, 4_000L, 4_900L)) {
            r.stop(t)
            r.start(t + gap)
            t += 60_000
        }
        assertEquals(emptyList<Long>(), r.resumed)
        r.stop(t)
        r.until(t + 5_000)
        assertEquals("the waiting went on", listOf(t + 5_000), r.resumed)
    }

    @Test fun `music longer than ten minutes - the radio stays silent and says why`() {
        val r = Stage()
        r.start(0)
        r.stop(11 * 60_000L)
        r.until(12 * 60_000L)
        assertEquals(false, r.playing)
        assertEquals(OtherAudio.Refusal.TOO_LATE, r.o.takeRefusal())
        assertEquals("said once", null, r.o.takeRefusal())
    }

    @Test fun `two radios do not fight - after three quick takings it gives up`() {
        val r = Stage()
        var t = 0L
        repeat(10) {
            r.start(t)
            r.stop(t + 2_000)
            r.until(t + 7_000)
            t += 8_000
        }
        assertEquals(OtherAudio.MAX_BOUNCES, r.resumed.size)
        assertEquals(OtherAudio.Refusal.TAKEN_AGAIN, r.o.takeRefusal())
    }

    @Test fun `play or pause by the listener while it waits ends the waiting`() {
        val played = Stage()
        played.start(0)
        played.stop(10_000)
        played.until(12_000)
        played.o.onUserPlay(others = 0)
        played.until(60_000)
        assertEquals(emptyList<Long>(), played.resumed)
        val paused = Stage()
        paused.start(0)
        paused.o.onUserPause()
        paused.stop(10_000)
        paused.until(60_000)
        assertEquals(emptyList<Long>(), paused.resumed)
    }

    @Test fun `with "press to go on" nothing comes back after music, after a video of Telegram it does`() {
        val r = Stage(afterMusic = false)
        r.start(0)
        assertEquals(OtherAudio.Refusal.PRESS_ONLY, r.o.takeRefusal())
        r.stop(10_000)
        r.until(60_000)
        assertEquals(false, r.playing)
        val telegram = Stage(afterMusic = false)
        telegram.start(0, music = false, focus = false)
        telegram.stop(10_000)
        assertEquals("at once", listOf(10_000L), telegram.resumed)
    }

    @Test fun `music that did not ask for the focus is waited for in the same way`() {
        val r = Stage()
        r.start(0, focus = false)
        assertEquals(false, r.playing)
        r.stop(10_000)
        assertEquals(false, r.playing)
        r.until(15_000)
        assertEquals(listOf(15_000L), r.resumed)
    }

    @Test fun `switched to "leave alone" while it waits - it does not come back`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        o.onChange(Mode.PAUSE, 1, playing = false, now = 800, music = true)
        o.onChange(Mode.PAUSE, 0, playing = false, now = 10_000)
        assertEquals(Action.NONE, o.onChange(Mode.OFF, 0, playing = false, now = 15_000))
        assertEquals(null, o.checkAt)
    }

    // D-198: whenever the waiting ends without the radio, the log says why (log 23.12)

    @Test fun `after YouTube the radio plays again - log 23-12, 23-16-40 and 23-17-01`() {
        val r = Stage()
        r.start(at(23, 16, 40.455))
        r.stop(at(23, 16, 48.019))
        r.start(at(23, 17, 1.352))
        r.stop(at(23, 17, 5.779))
        r.until(at(23, 18, 0.0))
        assertEquals(listOf(at(23, 16, 53.019), at(23, 17, 10.779)), r.resumed)
        assertEquals(null, r.o.takeRefusal())
    }

    @Test fun `the focus was taken without a sound - the next sound ends the waiting and it says so, log 23-12, 13-08-40`() {
        val r = Stage()
        r.o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = at(13, 8, 40.358))
        r.playing = false
        r.start(at(13, 14, 3.048), music = false, focus = false)
        assertEquals(OtherAudio.Refusal.NOT_HEARD, r.o.takeRefusal())
        r.stop(at(13, 14, 20.0))
        r.until(at(13, 30, 0.0))
        assertEquals(false, r.playing)
        assertEquals("said once", null, r.o.takeRefusal())
    }

    @Test fun `switched to "leave alone" while it waits - it says why it stays silent`() {
        val o = OtherAudio()
        o.onFocusLost(Mode.PAUSE, wasPlaying = true, now = 0)
        o.onChange(Mode.PAUSE, 1, playing = false, now = 800)
        assertEquals(Action.NONE, o.onChange(Mode.OFF, 0, playing = false, now = 15_000))
        assertEquals(OtherAudio.Refusal.LEFT_ALONE, o.takeRefusal())
    }

    @Test fun `after a long recording with the mic it says why it stays silent`() {
        val o = OtherAudio()
        o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 0)
        o.onRecording(Mode.PAUSE, recording = false, playing = false, now = 11 * 60_000L)
        assertEquals(OtherAudio.Refusal.TOO_LATE, o.takeRefusal())
        o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 12 * 60_000L)
        o.onRecording(Mode.OFF, recording = false, playing = false, now = 13 * 60_000L)
        assertEquals(OtherAudio.Refusal.LEFT_ALONE, o.takeRefusal())
    }

    @Test fun `it is known whether the radio waits for anything - a press then ends the waiting`() {
        val o = OtherAudio()
        assertEquals(false, o.expecting)
        o.onChange(Mode.PAUSE, 1, playing = true, now = 0)
        assertEquals("a sound that did not ask for the focus", true, o.expecting)
        o.onUserPause()
        assertEquals(false, o.expecting)
        o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 1_000)
        assertEquals("the mic", true, o.expecting)
        o.onUserPlay(others = 0)
        assertEquals(false, o.expecting)
    }

    // D-214: the recording began in the two seconds between a broken stream and the next try (log 25.12, build 733)

    @Test fun `a recording that begins while the radio reconnects pauses it - log 25-12, 21-35-07`() {
        val o = OtherAudio()
        // 21:35:05.5 ENDED, the next try in 2 s; 21:35:07.3 the recording; the sound would be back at 21:35:10.0
        val gathering = OtherAudio.wantsToPlay(playWhenReady = true, suppressed = false, loaded = false, retrying = true)
        assertEquals(Action.PAUSE, o.onRecording(Mode.PAUSE, recording = true, playing = gathering, now = at(21, 35, 7.3)))
        assertEquals(Action.RESUME, o.onRecording(Mode.PAUSE, recording = false, playing = false, now = at(21, 36, 28.9)))
    }

    @Test fun `a radio that loads or waits for its next try wants to play, a silenced or finished one does not`() {
        assertEquals("sounds or loads", true, OtherAudio.wantsToPlay(true, suppressed = false, loaded = true, retrying = false))
        assertEquals("the next try is counted down", true, OtherAudio.wantsToPlay(true, suppressed = false, loaded = false, retrying = true))
        assertEquals("on pause", false, OtherAudio.wantsToPlay(false, suppressed = false, loaded = true, retrying = false))
        assertEquals("a recording played to its end, a dead station", false, OtherAudio.wantsToPlay(true, suppressed = false, loaded = false, retrying = false))
        assertEquals("Android silenced it and will bring it back", false, OtherAudio.wantsToPlay(true, suppressed = true, loaded = true, retrying = false))
    }

    @Test fun `the sound comes although the recording goes on - looked at again, every mode`() {
        for (mode in Mode.entries) {
            val o = OtherAudio()
            assertEquals(Action.NONE, o.onRecording(mode, recording = true, playing = false, now = 0))
            val expected = if (mode == Mode.OFF) Action.NONE else Action.PAUSE
            assertEquals("$mode", expected, o.onRecording(mode, recording = true, playing = true, now = 2_700))
        }
    }

    @Test fun `a video that begins while the radio reconnects, every mode`() {
        for ((mode, first, last) in listOf(
            Triple(Mode.PAUSE, Action.PAUSE, Action.RESUME), Triple(Mode.DUCK, Action.DUCK, Action.RESTORE),
            Triple(Mode.DUCK_QUIET, Action.DUCK, Action.RESTORE), Triple(Mode.OFF, Action.NONE, Action.NONE),
        )) {
            val o = OtherAudio()
            assertEquals("$mode", first, o.onChange(mode, 1, playing = true, now = 0))
            assertEquals("$mode: the sound is back, nothing twice", Action.NONE, o.onChange(mode, 1, playing = first != Action.PAUSE, now = 2_700))
            assertEquals("$mode", last, o.onChange(mode, 0, playing = first != Action.PAUSE, now = 30_000))
        }
    }

    @Test fun `play pressed during a recording is the listener's choice, whatever the radio did before`() {
        val o = OtherAudio()
        // on pause by hand, so the recording did not pause it
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = true, playing = false, now = 0))
        o.onUserPlay(others = 0)
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 5_000))
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = false, playing = true, now = 20_000))
        assertEquals("the next recording counts again", Action.PAUSE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 60_000))
    }

    @Test fun `play pressed before the recording was noticed counts too`() {
        val o = OtherAudio()
        o.onUserPlay(others = 0, recording = true)
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 200))
    }

    @Test fun `a recording of eleven minutes begun while reconnecting - silent, and it says why`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onRecording(Mode.PAUSE, recording = true, playing = true, now = 0))
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = false, playing = false, now = 11 * 60_000L))
        assertEquals(OtherAudio.Refusal.TOO_LATE, o.takeRefusal())
    }

    @Test fun `a video ends while a recording goes on - the radio waits for the end of the recording`() {
        val o = OtherAudio()
        assertEquals(Action.PAUSE, o.onChange(Mode.PAUSE, 1, playing = true, now = 0))
        assertEquals(Action.NONE, o.onRecording(Mode.PAUSE, recording = true, playing = false, now = 5_000))
        assertEquals("not into the message", Action.NONE, o.onChange(Mode.PAUSE, 0, playing = false, now = 6_000))
        assertEquals(Action.RESUME, o.onRecording(Mode.PAUSE, recording = false, playing = false, now = 20_000))
        assertEquals("once", Action.NONE, o.onChange(Mode.PAUSE, 0, playing = true, now = 21_000))
    }
}
