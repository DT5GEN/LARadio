package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The log says when the sound stutters again and again, not only that it did once (a recording, 21.12). */
class UnderrunWatchTest {
    private val watch = UnderrunWatch()

    @Test fun `one gap now and then is not a stutter`() {
        assertNull(watch.onUnderrun(0))
        assertNull(watch.onUnderrun(60_000))
        assertNull(watch.onUnderrun(120_000))
    }

    @Test fun `three gaps in half a minute are`() {
        assertNull(watch.onUnderrun(0))
        assertNull(watch.onUnderrun(5_000))
        assertEquals(3, watch.onUnderrun(10_000))
    }

    @Test fun `a long stutter is said once a minute with the number of gaps`() {
        val said = (0..70).mapNotNull { watch.onUnderrun(it * 1_000L) }
        assertEquals(listOf(3, 60), said)
    }

    @Test fun `another recording starts from nothing`() {
        watch.onUnderrun(0)
        watch.onUnderrun(1_000)
        watch.reset()
        assertNull(watch.onUnderrun(2_000))
    }
}
