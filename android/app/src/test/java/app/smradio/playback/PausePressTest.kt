package app.smradio.playback

import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A pause pressed while the radio waits for the end of another app's sound: the player is silent, only the session knows. */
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
}
