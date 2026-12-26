package app.smradio.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmVolumeTest {
    @Test fun `below a quarter it may not be heard`() {
        assertTrue(AlarmVolume(1, 15).low)
        assertTrue(AlarmVolume(3, 15).low)
        assertFalse(AlarmVolume(4, 15).low)
        assertTrue(AlarmVolume(1, 7).low)
        assertFalse(AlarmVolume(2, 7).low)
    }

    @Test fun `it is raised to two thirds`() {
        assertEquals(10, AlarmVolume(1, 15).better)
        assertEquals(5, AlarmVolume(1, 7).better)
    }
}
