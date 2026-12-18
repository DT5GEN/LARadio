package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hidden controls crumble into pixels (INBOX-5): the top ones fly up, the bottom ones down, left to right. */
class DustCloudTest {
    private fun cloud(up: Boolean) = DustCloud(floatArrayOf(0f, 1000f), floatArrayOf(100f, 100f), intArrayOf(1, 2), up = up, dp = 1f)

    private fun at(c: DustCloud, ms: Long): Map<Int, Triple<Float, Float, Float>> {
        val out = HashMap<Int, Triple<Float, Float, Float>>()
        c.forEach(ms) { x, y, alpha, color -> out[color] = Triple(x, y, alpha) }
        return out
    }

    @Test fun `the top controls fly up and the bottom ones fall`() {
        val top = cloud(up = true).also { it.start(0) }
        val bottom = cloud(up = false).also { it.start(0) }
        assertTrue(at(top, 500)[1]!!.second < 100f)
        assertTrue(at(bottom, 500)[1]!!.second > 100f)
    }

    @Test fun `a pixel waits for its turn in place and fully bright`() {
        val c = cloud(up = true).also { it.start(0) }
        val right = at(c, 10)[2]!!
        assertEquals(1000f, right.first, 0.01f)
        assertEquals(100f, right.second, 0.01f)
        assertEquals(1f, right.third, 0.01f)
    }

    @Test fun `the dust sweeps from left to right`() {
        val c = cloud(up = true).also { it.start(0) }
        val now = at(c, 200)
        assertTrue("the left one is on its way", now[1]!!.third < 1f)
        assertTrue("the right one still waits", now[2]!!.third > now[1]!!.third)
    }

    @Test fun `everything is gone by the end`() {
        val c = cloud(up = false).also { it.start(1_000) }
        assertTrue(c.alive(1_000 + DustCloud.TOTAL_MS - 1))
        assertFalse(c.alive(1_000 + DustCloud.TOTAL_MS))
        assertTrue(at(c, 1_000 + DustCloud.TOTAL_MS).isEmpty())
    }

    @Test fun `a cloud not yet started lives and stays in place`() {
        val c = cloud(up = true)
        assertTrue(c.alive(99_999))
        assertEquals(0f, at(c, 99_999)[1]!!.first, 0.01f)
    }
}
