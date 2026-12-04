package app.smradio.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Who uses the CPU while the app is folded away (D-129): Android closes it for "excessive CPU" (04.12 10:48, paused
 * since 10:21) and the log does not say which thread. Lines of /proc/self/task/<tid>/stat are read once a minute.
 */
class ThreadCpuTest {
    // the real format: tid (name) state ppid ... utime is field 14, stime 15; a name may hold spaces and brackets
    private fun stat(tid: Int, name: String, utime: Long, stime: Long) =
        "$tid ($name) S 1 1 0 0 -1 4194368 100 0 0 0 $utime $stime 0 0 20 0 30 0 123 0 0"

    @Test fun `a stat line gives the thread name and its cpu ticks`() {
        val s = ThreadCpu.parse(stat(4321, "ExoPlayer:Playback", 120, 30))!!
        assertEquals(4321, s.tid)
        assertEquals("ExoPlayer:Playback", s.name)
        assertEquals(150L, s.ticks)
    }

    @Test fun `a name with spaces and brackets is read whole`() {
        assertEquals("Okhttp (proxy) 2", ThreadCpu.parse(stat(7, "Okhttp (proxy) 2", 1, 1))!!.name)
    }

    @Test fun `a broken line is skipped`() = assertNull(ThreadCpu.parse("garbage"))

    @Test fun `the busiest threads of the last minute come first, idle ones are left out`() {
        val before = listOf(ThreadCpu.Sample(1, "main", 100), ThreadCpu.Sample(2, "xray", 500), ThreadCpu.Sample(3, "idle", 7))
        val after = listOf(ThreadCpu.Sample(1, "main", 130), ThreadCpu.Sample(2, "xray", 900), ThreadCpu.Sample(3, "idle", 7), ThreadCpu.Sample(4, "new", 20))
        val top = ThreadCpu.top(before, after, n = 5)
        assertEquals(listOf("xray" to 400L, "main" to 30L, "new" to 20L), top)
    }

    @Test fun `the total tells whether the minute was heavy`() {
        val before = listOf(ThreadCpu.Sample(1, "a", 0))
        val after = listOf(ThreadCpu.Sample(1, "a", 150))
        // 150 ticks at 100 per second = 1.5 s of CPU in a minute: above Android's ~2 % limit
        assertTrue(ThreadCpu.heavy(ThreadCpu.total(before, after), ticksPerSecond = 100, periodMs = 60_000))
    }
}
