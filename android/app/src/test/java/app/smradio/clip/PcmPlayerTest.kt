package app.smradio.clip

import android.media.AudioTimestamp
import android.media.AudioTrack
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioTrack
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A player that says where it is, as the one of a phone does. */
@Implements(AudioTrack::class)
class TimedTrack : ShadowAudioTrack() {
    @Implementation fun getTimestamp(stamp: AudioTimestamp): Boolean {
        stamp.framePosition = FRAME; stamp.nanoTime = AT
        return true
    }
    @Implementation fun write(from: ShortArray, offset: Int, size: Int): Int { for (i in 0 until size) heard += from[offset + i]; return size }
    companion object { const val FRAME = 22_050L; const val AT = 5_000_000_000L; val heard: MutableList<Short> = java.util.Collections.synchronizedList(ArrayList()) }
}

/** The clock of the song outlives its sound: the voice is laid by it after the end (D-244). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, shadows = [TimedTrack::class])
class PcmPlayerTest {
    private val player = PcmPlayer(ApplicationProvider.getApplicationContext()) { false }

    @Test fun `over by itself, the place of the first word is still known`() {
        val over = CountDownLatch(1)
        var atEnd: Long? = null
        player.play(Pcm.silence(44_100, 200), null, 100, { 1f }, null) { atEnd = player.songUs(TimedTrack.AT); over.countDown() }
        assertTrue(over.await(10, TimeUnit.SECONDS))
        assertNotNull("asked after the end", atEnd)
        // half a second played, a tenth of it was the silence before the song
        assertEquals(400_000L, atEnd)
        assertEquals("and later", 300_000L, player.songUs(TimedTrack.AT - 100_000_000))
        assertEquals("nothing plays any more", 0L, player.heardMs)
    }

    @Test fun `filmed without headphones, what was really played is kept, the same in both ears`() {
        val rate = 44_100
        val song = Pcm(rate, ShortArray(rate) { if (it % 2 == 0) 8_000 else 4_000 })   // half a second
        val heard = TimedTrack.heard.apply { clear() }
        val keep = java.nio.ShortBuffer.allocate(rate * 2)
        val over = CountDownLatch(1)
        player.play(song, null, 100, { ms -> if (ms < 250) 1f else 0.5f }, keep) { over.countDown() }
        assertTrue(over.await(10, TimeUnit.SECONDS))
        assertEquals("the silence before the song too", 0, keep.get(4_000).toInt())
        assertEquals("one channel of the two", 6_000f, keep.get(4_410 + 5_000).toFloat(), 2f)
        assertEquals("by the slider of that moment", 6_000f * VolumeLine.gain(0.5f), keep.get(4_410 + 20_000).toFloat(), 5f)
        for (f in 0 until heard.size / 2 step 97) { assertEquals(heard[f * 2], heard[f * 2 + 1]); assertEquals("$f", heard[f * 2], keep.get(f)) }
        assertTrue(heard.size > rate)
    }

    @Test fun `the microphone is drowned, first the highs go, then all of it is softer`() {
        val rate = 44_100
        fun loud(hz: Int, times: Int): Double {
            val song = Pcm(rate, ShortArray(rate) { (kotlin.math.sin(2 * Math.PI * hz * (it / 2) / rate) * 10_000).toInt().toShort() })
            val keep = java.nio.ShortBuffer.allocate(rate)
            val over = CountDownLatch(1)
            var told = false
            player.play(song, null, 0, { ms -> if (ms > 0 && !told) { told = true; repeat(times) { player.softer() } }; 1f }, keep) { over.countDown() }
            assertTrue(over.await(10, TimeUnit.SECONDS))
            return (rate / 4 until rate / 2 - 100).maxOf { kotlin.math.abs(keep.get(it).toInt()) } / 10_000.0
        }
        assertEquals("a new song begins as it is", 1.0, loud(10_000, 0), 0.02)
        assertTrue("the highs", loud(10_000, 1) < 0.2)
        assertTrue("words and tune stay", loud(300, 1) > 0.9)
        assertTrue("again: all of it", loud(300, 4) < 0.6)
    }

    @Test fun `stopped by the listener, it is known too`() {
        player.play(Pcm.silence(44_100, 60_000), null, 0, { 1f }, null) {}
        assertEquals(500_000L, player.songUs(TimedTrack.AT))
        player.stop()
        assertEquals(500_000L, player.songUs(TimedTrack.AT))
    }
}
