package app.smradio.playback

import app.smradio.data.BufferProfile
import org.junit.Assert.assertTrue
import org.junit.Test

/** DefaultLoadControl throws IllegalArgumentException when these relations are broken, which would kill the service. */
class BufferProfileTest {
    @Test fun `every profile is accepted by the load control`() {
        for (p in BufferProfile.values()) {
            assertTrue("$p start <= max", p.startMs <= p.maxMs)
            assertTrue("$p rebuffer <= max", p.rebufferMs <= p.maxMs)
            assertTrue("$p start > 0", p.startMs > 0 && p.rebufferMs > 0)
            assertTrue("$p bytes", p.maxBytes > 0)
            assertTrue("$p retries", p.retries > 0)
            assertTrue("$p stall restart", p.stallRestartMs > 0)
        }
    }

    @Test fun `bigger profiles hold more`() {
        val order = listOf(BufferProfile.FAST, BufferProfile.NORMAL, BufferProfile.ROAD)
        order.zipWithNext().forEach { (a, b) ->
            assertTrue(a.maxMs < b.maxMs)
            assertTrue(a.startMs < b.startMs)
        }
    }
}
