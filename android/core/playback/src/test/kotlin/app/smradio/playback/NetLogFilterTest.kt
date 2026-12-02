package app.smradio.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The network log: the system re-sends "capabilities changed" every few seconds only because its speed guess moves. */
class NetLogFilterTest {
    private val a = "Wi-Fi, проверена, безлимит, ↓69518 кбит/с ↑10801 кбит/с"

    @Test fun `the first state is logged`() = assertTrue(NetLogFilter().shouldLog(a))

    @Test fun `a new speed guess alone is not logged`() {
        val f = NetLogFilter()
        f.shouldLog(a)
        assertFalse(f.shouldLog("Wi-Fi, проверена, безлимит, ↓2237 кбит/с ↑7914 кбит/с"))
        assertFalse(f.shouldLog(a))
    }

    @Test fun `a real change is logged`() {
        val f = NetLogFilter()
        f.shouldLog(a)
        assertTrue(f.shouldLog("Wi-Fi, НЕ проверена, безлимит, ↓69518 кбит/с ↑10801 кбит/с"))
        assertTrue(f.shouldLog("мобильная, проверена, лимитная, ↓9000 кбит/с ↑2000 кбит/с"))
    }
}
