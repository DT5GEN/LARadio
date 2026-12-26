package app.smradio.alarm

import app.smradio.alarm.AlarmFlow.Heard
import app.smradio.alarm.AlarmFlow.Phase
import app.smradio.alarm.AlarmFlow.Scene
import app.smradio.alarm.AlarmFlow.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ring, a fifth of a second after another: what plays in every case, and that it is never silent. */
class AlarmFlowTest {
    private val songs = listOf("a", "b", "c")

    /** Plays the ring to [seconds]; [radio] sounds at these seconds, [track] tells of a recording by its name and age. */
    private class Ring(private val flow: AlarmFlow, private val radio: (Double) -> Boolean, private val track: (String, Double) -> Track = { _, s -> if (s > 0.4) Track.SOUNDS else Track.LOADING }, private val call: (Double) -> Boolean = { false }) {
        val scenes = sortedMapOf<Double, Scene>()
        /** the longest time without any sound */
        var silence = 0.0
        val played = mutableListOf<String>()

        fun play(seconds: Int): Ring {
            var song: String? = null
            var since = 0.0
            var quiet = 0.0
            for (i in 0..seconds * 5) {
                val t = i / 5.0
                val state = song?.let { track(it, t - since) } ?: Track.LOADING
                val s = flow.tick((t * 1000).toLong(), Heard(radio(t), state, call(t)))
                val changed = s.recording != song || (state == Track.ENDED || state == Track.FAILED)
                if (s.recording != null && changed) { since = t; played += s.recording!! }
                song = s.recording
                val heard = maxOf(s.tune ?: 0f, if (radio(t)) s.radio ?: 0f else 0f, if (state == Track.SOUNDS) s.recordingLoud else 0f)
                quiet = if (heard < 0.04f) quiet + 0.2 else 0.0
                silence = maxOf(silence, quiet)
                scenes[t] = s
            }
            return this
        }

        fun at(t: Double) = scenes.getValue(t)
    }

    private fun flow(radio: Boolean = true, order: List<String> = songs, gently: Boolean = false) = AlarmFlow(0, radio, order, gently)

    @Test fun `the tune first, then the radio in two seconds`() {
        val r = Ring(flow(), radio = { it > 3 }).play(60)
        assertEquals(1f, r.at(14.8).tune!!, 0f)
        assertEquals("connected, not heard yet", 0f, r.at(14.8).radio!!, 0f)
        assertEquals(0.5f, r.at(16.0).tune!!, 0.11f)
        assertEquals(0.5f, r.at(16.0).radio!!, 0.11f)
        assertNull(r.at(18.0).tune)
        assertEquals(1f, r.at(18.0).radio!!, 0f)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `a radio that is slow is waited for with the tune`() {
        val r = Ring(flow(), radio = { it > 30 }).play(60)
        assertEquals(1f, r.at(29.8).tune!!, 0f)
        assertEquals(Phase.RADIO, r.at(31.0).phase)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `no radio in 45 seconds - the recordings, and the radio is not tried again`() {
        val r = Ring(flow(), radio = { it > 46 }).play(100)
        assertEquals(Phase.WAITING, r.at(44.8).phase)
        assertEquals("a", r.at(45.0).recording)
        assertEquals("the tune goes on until the song is heard", 1f, r.at(45.4).tune!!, 0f)
        assertNull(r.at(50.0).tune)
        assertNull("it sounds now, but it is too late", r.at(60.0).radio)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `the radio falls silent - the tune is back, then the recordings`() {
        val r = Ring(flow(), radio = { it > 3 && it < 60 }).play(120)
        assertNull("a hitch", r.at(60.6).tune)
        assertTrue(r.at(63.0).tune!! > 0.8f)
        assertEquals(Phase.RADIO, r.at(78.0).phase)
        assertEquals(Phase.RECORDINGS, r.at(80.0).phase)
        assertTrue("silent for ${r.silence}", r.silence < 1.5)
    }

    @Test fun `the radio comes back in time and stays`() {
        val r = Ring(flow(), radio = { it > 3 && it !in 60.0..72.0 }).play(120)
        assertEquals(Phase.RADIO, r.at(110.0).phase)
        assertNull("the tune has left again", r.at(80.0).tune)
    }

    @Test fun `the songs go one after another and round`() {
        val r = Ring(flow(), radio = { false }, track = { _, s -> if (s < 0.4) Track.LOADING else if (s < 20) Track.SOUNDS else Track.ENDED }).play(150)
        assertEquals(listOf("a", "b", "c", "a", "b"), r.played.take(5))
        assertTrue(r.silence < 1)
    }

    @Test fun `the only song is opened anew when it is over`() {
        val r = Ring(flow(order = listOf("a")), radio = { false }, track = { _, s -> if (s < 0.4) Track.LOADING else if (s < 10) Track.SOUNDS else Track.ENDED }).play(80)
        assertEquals("a", r.at(80.0).recording)
        assertTrue("opened ${r.at(80.0).turn} times", r.at(80.0).turn in 3..4)
    }

    @Test fun `a file that does not open gives way to the next`() {
        val r = Ring(flow(), radio = { false }, track = { id, s -> if (id == "a") Track.FAILED else if (s > 0.4) Track.SOUNDS else Track.LOADING }).play(70)
        assertEquals("b", r.at(60.0).recording)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `a file that only loads is left after a while`() {
        val r = Ring(flow(), radio = { false }, track = { id, s -> if (id != "a" && s > 0.4) Track.SOUNDS else Track.LOADING }).play(70)
        assertEquals("a", r.at(52.8).recording)
        assertEquals("b", r.at(54.0).recording)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `none of the files opens - the tune, for good`() {
        val r = Ring(flow(), radio = { false }, track = { _, _ -> Track.FAILED }).play(600)
        assertEquals(Phase.TUNE, r.at(50.0).phase)
        assertEquals(1f, r.at(600.0).tune!!, 0f)
        assertEquals(0.0, r.silence, 0.01)
    }

    @Test fun `the files break in the middle of the ring`() {
        val r = Ring(flow(), radio = { false }, track = { _, s -> if (s in 0.4..9.0) Track.SOUNDS else if (s < 0.4) Track.LOADING else Track.FAILED }).play(300)
        assertTrue("silent for ${r.silence}", r.silence < 1.5)
    }

    @Test fun `no recordings - the tune over and over`() {
        val r = Ring(flow(order = emptyList()), radio = { false }).play(300)
        assertEquals(Phase.TUNE, r.at(46.0).phase)
        assertNull(r.at(300.0).recording)
        assertEquals(1f, r.at(300.0).tune!!, 0f)
        val lost = Ring(flow(order = emptyList()), radio = { it in 3.0..60.0 }).play(120)
        assertEquals(1f, lost.at(100.0).tune!!, 0f)
    }

    @Test fun `without a station the recordings after the tune, after a crash the tune alone`() {
        assertEquals("a", Ring(flow(radio = false), radio = { false }).play(20).at(16.0).recording)
        val crash = Ring(flow(radio = false, order = emptyList()), radio = { true }).play(100)
        assertEquals(1f, crash.at(100.0).tune!!, 0f)
        assertNull(crash.at(100.0).radio)
    }

    @Test fun `it grows for half a minute`() {
        val r = Ring(flow(gently = true), radio = { false }).play(40)
        assertEquals(0.1f, r.at(0.0).tune!!, 0.001f)
        assertEquals(0.55f, r.at(15.0).tune!!, 0.01f)
        assertEquals(1f, r.at(30.0).tune!!, 0f)
    }

    @Test fun `in a phone call it is quiet and goes on after it`() {
        val r = Ring(flow(), radio = { it > 3 }, call = { it in 20.0..40.0 }).play(60)
        assertEquals(AlarmFlow.IN_CALL, r.at(30.0).radio!!, 0.001f)
        assertEquals(1f, r.at(41.0).radio!!, 0f)
    }

    @Test fun `a call from before the ring keeps it quiet for a minute, then it grows as usual`() {
        val r = Ring(flow(gently = true), radio = { false }, call = { true }).play(100)
        assertEquals(AlarmFlow.IN_CALL, r.at(59.8).loudest(), 0.001f)
        assertEquals("not at once", 0.1f, r.at(60.0).loudest(), 0.01f)
        assertEquals(0.55f, r.at(75.0).loudest(), 0.01f)
        assertEquals(1f, r.at(90.0).loudest(), 0f)
        assertTrue(r.at(59.8).quiet)
        assertFalse(r.at(60.0).quiet)
        assertEquals("one that does not grow", 1f, Ring(flow(), radio = { false }, call = { true }).play(61).at(60.0).loudest(), 0f)
    }

    @Test fun `after a call from before the ring it grows too`() {
        val r = Ring(flow(gently = true), radio = { false }, call = { it < 40 }).play(80)
        assertEquals(0.1f, r.at(40.0).loudest(), 0.01f)
        assertEquals(1f, r.at(70.0).loudest(), 0f)
    }

    @Test fun `a call that begins while it rings keeps it quiet to its end`() {
        assertEquals(AlarmFlow.IN_CALL, Ring(flow(), radio = { it > 3 }, call = { it > 20 }).play(300).at(299.8).loudest(), 0.001f)
        val second = Ring(flow(), radio = { it > 3 }, call = { it < 10 || it > 20 }).play(300)
        assertEquals("another one", AlarmFlow.IN_CALL, second.at(299.8).loudest(), 0.001f)
    }

    private fun Scene.loudest() = maxOf(tune ?: 0f, radio ?: 0f, recordingLoud)

    @Test fun `the tune is made without silence at its beginning and without a click at its seam`() {
        val s = AlarmTune.samples()
        assertEquals(AlarmTune.RATE * AlarmTune.SECONDS, s.size)
        assertTrue(s.take(AlarmTune.RATE / 10).maxOf { it.toInt() } > 10_000)
        assertTrue("it dies out: ${s.last()}", kotlin.math.abs(s.last().toInt()) < 900 && s.first().toInt() == 0)
        val longest = s.toList().chunked(AlarmTune.RATE / 10).map { p -> p.maxOf { kotlin.math.abs(it.toInt()) } }
            .fold(0 to 0) { (now, most), loud -> (if (loud < 300) now + 1 else 0).let { it to maxOf(most, it) } }.second
        assertTrue("silent for $longest tenths", longest <= 10)
        assertTrue("not too loud to be clean", s.count { it.toInt() >= 32_000 || it.toInt() <= -32_000 } == 0)
    }
}
