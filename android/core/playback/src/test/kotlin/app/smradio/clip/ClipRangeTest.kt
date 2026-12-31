package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipRangeTest {
    @Test fun `half a minute from a third of the song`() {
        assertEquals(ClipRange(80_000, 30_000), ClipRange.first(240_000))
        assertEquals(110_000, ClipRange.first(240_000).endMs)
    }

    @Test fun `the piece is always whole and inside the song`() {
        assertEquals(ClipRange(180_000, 60_000), ClipRange.at(240_000, 60_000, 239_000))
        assertEquals(ClipRange(0, 15_000), ClipRange.at(240_000, 15_000, -5))
        assertEquals("a third would leave too little", ClipRange(10_000, 30_000), ClipRange.first(40_000))
    }

    @Test fun `a song shorter than the piece goes entire`() {
        assertEquals(ClipRange(0, 20_000), ClipRange.at(20_000, 30_000, 12_000))
        assertEquals(ClipRange(0, 0), ClipRange.first(0))
    }

    private val lines = listOf(10_000L to "one", 20_000L to "two", 30_000L to "three")

    @Test fun `the line that is sung at the beginning`() {
        assertEquals("two", ClipRange.lineAt(ClipRange(22_000, 15_000), lines))
        assertEquals("before the first words the first of them", "one", ClipRange.lineAt(ClipRange(0, 15_000), lines))
        assertEquals("the old line is over in a moment", "three", ClipRange.lineAt(ClipRange(29_600, 15_000), lines))
        assertEquals("three", ClipRange.lineAt(ClipRange(60_000, 15_000), lines))
        assertNull(ClipRange.lineAt(ClipRange(0, 5_000), lines))
        assertNull(ClipRange.lineAt(ClipRange(0, 5_000), emptyList<Pair<Long, String>>()))
    }

    @Test fun `from line to line, a moment before the words`() {
        fun to(start: Long, forward: Boolean) = ClipRange.toLine(ClipRange(start, 15_000), 60_000, lines, forward)
        assertEquals(9_800L, to(0, true))
        assertEquals(19_800L, to(9_800, true))
        assertEquals("the beginning of the line that is sung", 19_800L, to(24_000, false))
        assertEquals(9_800L, to(19_800, false))
        assertNull(to(9_800, false))
        assertNull(to(29_800, true))
        assertNull("no room for the piece after it", ClipRange.toLine(ClipRange(19_800, 15_000), 40_000, lines, true))
        assertEquals("the words it was put before", "two", ClipRange.lineAt(ClipRange(19_800, 15_000), lines))
        assertEquals("a short line before does not matter", "two", ClipRange.lineAt(ClipRange(19_800, 15_000), listOf(19_500L to "hey", 20_000L to "two")))
    }

    @Test fun `a recording from the middle of a song looks further in the text`() {
        assertEquals("three", ClipRange.lineAt(ClipRange(1_000, 15_000), lines, shiftMs = 30_000))
    }

    @Test fun `each edge is moved by itself`() {
        val r = ClipRange(60_000, 30_000)
        assertEquals(ClipRange(40_000, 50_000), r.from(40_000, 180_000))
        assertEquals("never shorter than five seconds", ClipRange(85_000, 5_000), r.from(120_000, 180_000))
        assertEquals(ClipRange(0, 90_000), r.from(-7, 180_000))
        assertEquals(ClipRange(60_000, 106_000), r.until(166_000, 180_000))
        assertEquals(ClipRange(60_000, 5_000), r.until(10_000, 180_000))
        assertEquals("not over the end of the song", ClipRange(60_000, 120_000), r.until(999_000, 180_000))
        assertEquals("a song shorter than that stays whole", ClipRange(0, 3_000), ClipRange(0, 3_000).until(1_000, 3_000))
    }

    @Test fun `ten minutes of a broadcast of hours, the edge just stops`() {
        val hour = 3_600_000L
        assertEquals(ClipRange(0, 600_000), ClipRange.whole(hour))
        assertEquals(ClipRange(0, 200_000), ClipRange.whole(200_000))
        val r = ClipRange(1_000_000, 500_000)
        assertEquals(ClipRange(900_000, 600_000), r.from(0, hour))
        assertEquals(ClipRange(1_000_000, 600_000), r.until(hour, hour))
    }

    @Test fun `as long as the video`() {
        assertEquals(ClipRange(60_000, 90_000), ClipRange.at(180_000, 90_000, 60_000))
        assertEquals("moved earlier to be whole", ClipRange(30_000, 150_000), ClipRange.at(180_000, 150_000, 60_000))
        assertEquals("a video longer than the song ends with it", ClipRange(0, 180_000), ClipRange.at(180_000, 240_000, 60_000))
    }

    @Test fun `never longer than the video, the edge just stops`() {
        val r = ClipRange(60_000, 20_000)
        assertEquals(r, r.until(95_000, 180_000, most = 20_000))
        assertEquals("the end stays", r, r.from(40_000, 180_000, most = 20_000))
        assertEquals("shorter it may be", ClipRange(60_000, 12_000), r.until(72_000, 180_000, most = 20_000))
        assertEquals("no more than a finger wants", ClipRange(65_000, 15_000), r.from(65_000, 180_000, most = 20_000))
        val short = ClipRange(60_000, 3_000)
        assertEquals("three seconds of a video, the five do not count", short, short.until(61_000, 180_000, most = 3_000))
        assertEquals(short, short.from(10_000, 180_000, most = 3_000))
        assertEquals(r, ClipGrip.END.moved(r, 180_000, 9_000, most = 20_000))
        assertTrue("it is felt", ClipGrip.END.stuck(r, 180_000, 9_000, most = 20_000))
        assertFalse(ClipGrip.END.stuck(r, 180_000, -9_000, most = 20_000))
        assertEquals("moved whole", ClipRange(69_000, 20_000), ClipGrip.ALL.moved(r, 180_000, 9_000, most = 20_000))
    }

    @Test fun `on the track the nearer edge is taken, outside the piece as well`() {
        fun at(x: Float) = ClipGrip.of(x, 100f, 200f)
        for (x in listOf(-28f, 30f, 100f, 149f)) assertEquals("$x", ClipGrip.START, at(x))
        for (x in listOf(151f, 200f, 290f, 328f)) assertEquals("$x", ClipGrip.END, at(x))
        assertEquals("a tiny piece as well", ClipGrip.END, ClipGrip.of(3.1f, 0f, 6f))
    }

    @Test fun `what is taken goes as far as the finger, and no further than it may`() {
        val piece = ClipRange(100_000, 30_000)
        assertEquals(ClipRange(90_000, 40_000), ClipGrip.START.moved(piece, 300_000, -10_000))
        assertEquals("the other edge stays, five seconds are left", ClipRange(125_000, 5_000), ClipGrip.START.moved(piece, 300_000, 60_000))
        assertEquals(ClipRange(100_000, 40_000), ClipGrip.END.moved(piece, 300_000, 10_000))
        assertEquals("the end of the song", ClipRange(100_000, 200_000), ClipGrip.END.moved(piece, 300_000, 900_000))
        assertEquals("ten minutes", ClipRange(100_000, 600_000), ClipGrip.END.moved(piece, 3_600_000, 900_000))
        for (by in listOf(-900_000L, -3_333L, 7_777L, 900_000L)) assertEquals("as long as it was", 30_000L, ClipGrip.ALL.moved(piece, 300_000, by).lengthMs)
        assertEquals(0L, ClipGrip.ALL.moved(piece, 300_000, -900_000).startMs)
        assertEquals(300_000L, ClipGrip.ALL.moved(piece, 300_000, 900_000).endMs)
        assertEquals("five seconds of ten minutes", ClipRange(300_000, 5_000), ClipGrip.ALL.moved(ClipRange(595_000, 5_000), 600_000, -295_000))
        assertTrue(ClipGrip.ALL.stuck(piece, 300_000, 900_000)); assertFalse(ClipGrip.ALL.stuck(piece, 300_000, 9_000))
        assertTrue(ClipGrip.START.stuck(piece, 300_000, 26_000)); assertTrue(ClipGrip.END.stuck(piece, 300_000, -26_000))
    }

    @Test fun `the handle of the whole piece is big enough and stays on the screen`() {
        assertEquals("in the middle", 150f, ClipGrip.handle(100f, 200f, 300f))
        assertEquals("not beyond the beginning", ClipGrip.HANDLE / 2 - ClipGrip.AROUND, ClipGrip.handle(-20f, -14f, 300f))
        assertEquals("nor the end", 300 + ClipGrip.AROUND - ClipGrip.HANDLE / 2, ClipGrip.handle(318f, 324f, 300f))
        assertTrue(ClipGrip.arrows(100f, 200f)); assertFalse(ClipGrip.arrows(100f, 106f))
        assertTrue(ClipGrip.HANDLE >= 40)
    }

    @Test fun `how big and how long it will be`() {
        assertEquals(4_000_000, ClipCost.bits(60_000, own = false))
        assertEquals(2_500_000, ClipCost.bits(61_000, own = false))
        assertEquals(5_000_000, ClipCost.bits(180_000, own = true))
        val mb = ClipCost.bytes(180_000, own = true) / 1_000_000
        assertTrue("$mb", mb in 112..125)
        // measured on a phone: 191 seconds of the pier, the disco and the snow
        val feast = ClipCost.bytes(191_000, own = false, festive = true) / 1_000_000
        for (real in listOf(70, 79, 76)) assertTrue("$feast, was $real", feast in real - 8..real + 8)
        for ((ms, own) in listOf(15_000L to false, 15_000L to true, 180_000L to true)) assertEquals("$ms $own: enough as it is", ClipCost.bytes(ms, own), ClipCost.bytes(ms, own, festive = true))
        assertTrue("the raw one needs more", ClipCost.filming(180_000) > ClipCost.bytes(180_000, own = true) * 2)
    }
}
