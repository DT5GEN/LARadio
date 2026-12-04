package app.smradio.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the screen stays on and when it gets brighter (D-125). */
class ScreenPolicyTest {
    private val policy = ScreenPolicy()
    private val min = 60_000L

    private fun state(
        playing: Boolean = true,
        charging: Boolean = false,
        landscape: Boolean = false,
        idleMs: Long = 0,
        hour: Int = 14,
        boost: Boolean = false,
    ) = ScreenPolicy.State(playing, charging, landscape, idleMs, hour, boost)

    @Test fun `portrait on battery — the system decides`() {
        assertFalse(policy.decide(state()).keepOn)
    }

    @Test fun `nothing plays — the system decides, even on the charger`() {
        assertFalse(policy.decide(state(playing = false, charging = true)).keepOn)
        assertFalse(policy.decide(state(playing = false, landscape = true)).keepOn)
    }

    @Test fun `playing on the charger — never goes dark, however long untouched`() {
        assertTrue(policy.decide(state(charging = true, idleMs = 600 * min)).keepOn)
    }

    @Test fun `playing in landscape — stays on for 20 minutes after the last touch, then the system decides`() {
        assertTrue(policy.decide(state(landscape = true, idleMs = 19 * min)).keepOn)
        assertFalse(policy.decide(state(landscape = true, idleMs = 20 * min)).keepOn)
    }

    @Test fun `no extra brightness unless asked for in the hidden menu`() {
        assertNull(policy.decide(state(charging = true)).brightness)
    }

    @Test fun `brighter on the charger in the daytime`() {
        assertEquals(ScreenPolicy.DAY_BRIGHTNESS, policy.decide(state(charging = true, boost = true, hour = 14)).brightness)
    }

    @Test fun `at night the brightness stays the system's`() {
        assertNull(policy.decide(state(charging = true, boost = true, hour = 23)).brightness)
        assertNull(policy.decide(state(charging = true, boost = true, hour = 5)).brightness)
    }

    @Test fun `no extra brightness on battery or when nothing plays`() {
        assertNull(policy.decide(state(landscape = true, boost = true)).brightness)
        assertNull(policy.decide(state(playing = false, charging = true, boost = true)).brightness)
    }

    @Test fun `a change of state is reported once, not every check`() {
        val p = ScreenPolicy()
        assertTrue(p.changed(p.decide(state(charging = true))))
        assertFalse(p.changed(p.decide(state(charging = true))))
        assertTrue(p.changed(p.decide(state())))
    }
}
