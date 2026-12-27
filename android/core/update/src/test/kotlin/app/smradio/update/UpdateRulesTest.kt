package app.smradio.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** When it is looked for, when it may not be installed, how a download goes on, and whether the file is the right one. */
class UpdateRulesTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour

    @Test fun `once a day`() {
        assertTrue("never yet", UpdateTime.due(now, 0))
        assertFalse(UpdateTime.due(now, now - 23 * hour))
        assertTrue(UpdateTime.due(now, now - 24 * hour))
        assertTrue("the clock was set back", UpdateTime.due(now, now + hour))
    }

    @Test fun `LATER keeps the sign still for a day`() {
        assertTrue(UpdateTime.quiet(now, now - hour))
        assertFalse(UpdateTime.quiet(now, now - 24 * hour))
        assertFalse("not pressed", UpdateTime.quiet(now, 0))
        assertFalse("the clock was set back", UpdateTime.quiet(now, now + hour))
    }

    // ---- not now: the app closes while it is installed

    private fun hold(rec: Boolean = false, show: Boolean = false, nextShow: Long? = null, nextAlarm: Long? = null, ringing: Boolean = false) =
        InstallHold.of(now, rec, show, ringing, nextShow, nextAlarm)

    @Test fun `a recording is not cut`() {
        assertEquals(InstallHold.RECORDING, hold(rec = true))
        assertEquals(InstallHold.RECORDING, hold(show = true))
    }

    @Test fun `nor what begins within ten minutes`() {
        val m = 60_000L
        assertEquals(InstallHold.SHOW_SOON, hold(nextShow = now + 9 * m))
        assertEquals(InstallHold.ALARM_SOON, hold(nextAlarm = now + 9 * m))
        assertEquals(InstallHold.ALARM_SOON, hold(ringing = true))
        assertNull(hold(nextShow = now + 10 * m, nextAlarm = now + 11 * m))
        assertEquals("due a moment ago, about to begin", InstallHold.ALARM_SOON, hold(nextAlarm = now - 1000))
        assertNull(hold())
    }

    // ---- the download

    @Test fun `it goes on from where it broke off`() {
        assertEquals(0L, Resume.from(have = 0, whole = 100))
        assertEquals(40L, Resume.from(have = 40, whole = 100))
        assertEquals("more than there is: from the start", 0L, Resume.from(have = 101, whole = 100))
        assertEquals("all is here", 100L, Resume.from(have = 100, whole = 100))
    }

    @Test fun `the answer says from where it is`() {
        assertEquals(40L, Resume.accepted(code = 206, range = "bytes 40-99/100", asked = 40, whole = 100))
        assertEquals("the server knows no parts", 0L, Resume.accepted(code = 200, range = null, asked = 40, whole = 100))
        assertNull("another part", Resume.accepted(code = 206, range = "bytes 0-99/100", asked = 40, whole = 100))
        assertNull("another file", Resume.accepted(code = 206, range = "bytes 40-98/99", asked = 40, whole = 100))
        assertNull(Resume.accepted(code = 206, range = null, asked = 40, whole = 100))
        assertNull(Resume.accepted(code = 404, range = null, asked = 0, whole = 100))
    }

    @Test fun `percents`() {
        assertEquals(0, Resume.percent(0, 100))
        assertEquals(99, Resume.percent(999, 1000))
        assertEquals(100, Resume.percent(1000, 1000))
        assertEquals(0, Resume.percent(5, 0))
    }

    // ---- the file

    private val mine = Installed("app.smradio", 829, setOf("key"))
    private fun check(size: Long = 3, sha: String = "s", pkg: String? = "app.smradio", code: Long = 900, signers: Set<String> = setOf("key")) =
        FileCheck.of(UpdateFile("u", 3, "s"), expected = 900, size, { sha }, { pkg?.let { Installed(it, code, signers) } }, mine)

    @Test fun `the right file passes`() = assertNull(check())

    @Test fun `any other does not`() {
        assertEquals(FileCheck.DAMAGED, check(size = 2))
        assertEquals(FileCheck.DAMAGED, check(sha = "other"))
        assertEquals("not an app at all", FileCheck.DAMAGED, check(pkg = null))
        assertEquals(FileCheck.OTHER_APP, check(pkg = "com.evil"))
        assertEquals(FileCheck.OTHER_KEY, check(signers = setOf("other")))
        assertEquals(FileCheck.OTHER_KEY, check(signers = setOf("key", "other")))
        assertEquals("no signature could be read", FileCheck.OTHER_KEY, check(signers = emptySet()))
        assertEquals("not newer", FileCheck.OLDER, check(code = 829))
        assertEquals("not what was promised", FileCheck.OLDER, check(code = 901))
    }

    @Test fun `the sum of a file`() {
        val f = File.createTempFile("sum", null).apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", FileCheck.sha256(f))
    }

    // ---- the movement of the sign

    @Test fun `twelve seconds - the arrow goes in, the disk sways and stands`() {
        val steps = SignMoves.cycle
        assertEquals("begins with the arrow over the disk", 0, steps.first().at)
        assertEquals(SignMoves.OVER, steps.first().arrow)
        assertTrue("in steps down", steps.mapNotNull { it.arrow }.zipWithNext().all { (a, b) -> b == a + 1 })
        val gone = steps.first { it.arrow == null }
        assertTrue("about 1.1 s: ${gone.at}", gone.at in 1_000..1_200)
        val sways = steps.filter { it.at >= gone.at }
        assertTrue("about 1.2 s", sways.last().at - gone.at in 1_000..1_300)
        val far = sways.map { it.sway }.filter { it != 0 }
        assertEquals("three times there and back", 6, far.size)
        assertTrue("less and less", far.map { kotlin.math.abs(it) }.zipWithNext().all { (a, b) -> b <= a } && kotlin.math.abs(far.first()) > kotlin.math.abs(far.last()))
        assertEquals("then it stands", 0, steps.last().sway)
        assertNull(steps.last().arrow)
        assertEquals(12_000, SignMoves.CYCLE_MS)
    }

    @Test fun `few frames, none of them alike`() {
        assertTrue(SignMoves.cycle.size < 20)
        assertTrue(SignMoves.cycle.zipWithNext().all { (a, b) -> b.at > a.at && (a.arrow != b.arrow || a.sway != b.sway) })
    }
}
