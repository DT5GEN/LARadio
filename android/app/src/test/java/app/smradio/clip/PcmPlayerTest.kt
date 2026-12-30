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
    companion object { const val FRAME = 22_050L; const val AT = 5_000_000_000L }
}

/** The clock of the song outlives its sound: the voice is laid by it after the end (D-244). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, shadows = [TimedTrack::class])
class PcmPlayerTest {
    private val player = PcmPlayer(ApplicationProvider.getApplicationContext()) { false }

    @Test fun `over by itself, the place of the first word is still known`() {
        val over = CountDownLatch(1)
        var atEnd: Long? = null
        player.play(Pcm.silence(44_100, 200), null, 100, { 1f }) { atEnd = player.songUs(TimedTrack.AT); over.countDown() }
        assertTrue(over.await(10, TimeUnit.SECONDS))
        assertNotNull("asked after the end", atEnd)
        // half a second played, a tenth of it was the silence before the song
        assertEquals(400_000L, atEnd)
        assertEquals("and later", 300_000L, player.songUs(TimedTrack.AT - 100_000_000))
        assertEquals("nothing plays any more", 0L, player.heardMs)
    }

    @Test fun `stopped by the listener, it is known too`() {
        player.play(Pcm.silence(44_100, 60_000), null, 0, { 1f }) {}
        assertEquals(500_000L, player.songUs(TimedTrack.AT))
        player.stop()
        assertEquals(500_000L, player.songUs(TimedTrack.AT))
    }
}
