package app.smradio.playback

import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is pressed in the session is heard even when nothing changes in the player: a pause while the radio waits for the end of another app's sound, a play while Android has silenced it for a while. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PausePressTest {
    @Test fun `every way to press pause is heard, play is not`() {
        val real = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        var pressed = 0
        val p = TrackMetadataPlayer(real, onPause = { pressed++ })
        p.pause()
        assertEquals(1, pressed)
        p.playWhenReady = false
        assertEquals(2, pressed)
        p.playWhenReady = true
        p.play()
        assertEquals(2, pressed)
        real.release()
    }

    @Test fun `every way to press play is heard before the player acts on it`() {
        val real = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        val wanted = mutableListOf<Boolean>()
        val p = TrackMetadataPlayer(real, onPlay = { wanted += real.playWhenReady })
        p.play()
        p.play()
        p.pause()
        p.playWhenReady = true
        p.playWhenReady = false
        assertEquals(listOf(false, true, false), wanted)
        real.release()
    }
}
