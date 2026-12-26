package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** The globe of the countries: what is on the side that is seen, which country is in the middle, which way it turns. */
class GlobeMathTest {
    private val rome = Place(41.9f, 12.5f)
    private fun lines(text: String) = GlobeMath.read(text)
    private fun drawn(l: GlobeMath.Lines, lon: Float, lat: Float, r: Float = 100f): List<List<Float>> {
        val out = FloatArray(l.room)
        return out.take(GlobeMath.project(l, lon, lat, r, out)).chunked(4)
    }

    @Test fun `a point turned to the eye is in the middle`() {
        val p = GlobeMath.point(rome, rome.lon, rome.lat)
        assertEquals(0f, p.x, 1e-4f); assertEquals(0f, p.y, 1e-4f); assertEquals(1f, p.depth, 1e-4f)
    }

    @Test fun `north is up, east is right, the other side is not seen`() {
        assertTrue(GlobeMath.point(Place(30f, 0f), 0f, 0f).y < -0.4f)
        assertTrue(GlobeMath.point(Place(0f, 30f), 0f, 0f).x > 0.4f)
        assertTrue(GlobeMath.point(Place(0f, 170f), 0f, 0f).depth < 0f)
        assertTrue("over the seam of the map", GlobeMath.point(Place(0f, -175f), 175f, 0f).let { it.depth > 0.9f && it.x > 0f })
    }

    @Test fun `the lines are read in tenths of a degree`() {
        val l = lines("0,0 100,0 200,0/-1800,-161 -1798,-160")
        assertEquals("two parts and one", 3 * 4, l.room)
        assertEquals(2, drawn(l, 0f, 0f).size)
        assertEquals(1, drawn(l, 180f, 0f).size)
        assertEquals(17.36f, drawn(l, 0f, 0f)[0][2], 0.01f)
    }

    @Test fun `a line that goes behind the globe ends at its edge`() {
        val seen = drawn(lines("600,0 1200,0"), 0f, 0f).single()
        assertEquals(86.6f, seen[0], 0.1f)
        assertEquals("on the edge", 100f, hypot(seen[2], seen[3]), 0.01f)
        assertEquals("and from behind too", 100f, drawn(lines("1200,0 600,0"), 0f, 0f).single().let { hypot(it[0], it[1]) }, 0.01f)
        assertTrue(drawn(lines("1200,0 1500,0"), 0f, 0f).isEmpty())
    }

    @Test fun `a line becomes a ribbon with soft edges, all the ribbons are one piece`() {
        val out = FloatArray(16)
        // to the right, then down: four corners across at each end, from one side to the other
        assertEquals(8 * 2, GlobeMath.ribbons(floatArrayOf(0f, 0f, 10f, 0f), 4, half = 1f, soft = 0.5f, out))
        assertEquals(listOf(0f, -1.5f, 0f, -1f, 0f, 1f, 0f, 1.5f, 10f, -1.5f, 10f, -1f, 10f, 1f, 10f, 1.5f), out.toList())
        GlobeMath.ribbons(floatArrayOf(0f, 0f, 0f, 10f), 4, half = 1f, soft = 0.5f, out)
        assertEquals(listOf(1.5f, 0f, 1f, 0f, -1f, 0f, -1.5f, 0f), out.take(8).map { it + 0f })
        // a line without length has no direction and must not spoil the picture
        GlobeMath.ribbons(floatArrayOf(3f, 4f, 3f, 4f), 4, half = 1f, soft = 0.5f, out)
        assertTrue(out.all { it.isFinite() })
    }

    @Test fun `three stripes of two triangles for every ribbon`() {
        val i = GlobeMath.stripes(2).map { it.toInt() and 0xFFFF }
        assertEquals(2 * 18, i.size)
        assertEquals(listOf(0, 1, 4, 1, 5, 4), i.take(6))
        assertEquals((0..7).toSet(), i.take(18).toSet())
        assertEquals((8..15).toSet(), i.drop(18).toSet())
    }

    @Test fun `the nearest to the middle`() {
        val places = listOf("la", "it", "jp", "nz").map { COUNTRY_PLACES.getValue(it) }
        assertEquals(1, GlobeMath.nearest(places, 20f, 45f))
        assertEquals(0, GlobeMath.nearest(places, -100f, 40f))
        assertEquals("over the seam", 3, GlobeMath.nearest(places, -175f, -40f))
        assertEquals(-1, GlobeMath.nearest(emptyList(), 0f, 0f))
    }

    @Test fun `the shorter way round`() {
        assertEquals(20f, GlobeMath.way(170f, -170f), 1e-3f)
        assertEquals(-20f, GlobeMath.way(-170f, 170f), 1e-3f)
        assertEquals(-60f, GlobeMath.way(30f, -30f), 1e-3f)
        assertEquals(0f, GlobeMath.way(-180f, 180f), 1e-3f)
    }

    @Test fun `it turns to the place and stands`() {
        val t = GlobeTurn(Place(-41.3f, 174.8f))
        assertFalse(t.moving)
        t.aim(COUNTRY_PLACES.getValue("la"))
        var steps = 0
        var least = 180f
        while (t.moving && steps < 600) { t.step(1 / 60f); steps++; least = minOf(least, abs(t.lon)) }
        assertTrue("in two or three seconds: $steps", steps in 40..180)
        assertTrue("over the ocean, not over Africa: $least", least > 117f)
        assertEquals(-118.25f, t.lon, 0.01f)
        t.aim(rome); t.jump()
        assertFalse(t.moving)
        assertEquals(12.5f, t.lon, 0.01f)
    }

    @Test fun `the poles do not come into the middle`() {
        val t = GlobeTurn(Place(78f, 16f))
        assertEquals(60f, t.lat, 0.01f)
        repeat(100) { t.drag(0f, 100f, 200f) }
        assertEquals(80f, t.lat, 0.01f)
        t.drag(200f, 0f, 200f)
        assertTrue("the finger leads the surface", t.lon < 16f)
    }

    @Test fun `every country of the list has its place`() {
        assertEquals(emptyList<String>(), (listOf("la") + app.smradio.data.COUNTRIES.map { it.code.lowercase() }).filter { it !in COUNTRY_PLACES })
        assertTrue(COUNTRY_PLACES.values.all { it.lat in -90f..90f && it.lon in -180f..180f })
    }

    @Test fun `the outlines of the app are read whole`() {
        val l = lines(File("src/main/assets/globe/lines.txt").readText())
        assertTrue("points: ${l.points}", l.points in 7000..9000)
        val seen = drawn(l, 12.5f, 35f)
        assertTrue("parts: ${seen.size}", seen.size > 2000)
        assertTrue("inside the globe", seen.all { s -> hypot(s[0], s[1]) <= 100.1f && hypot(s[2], s[3]) <= 100.1f })
        assertTrue("the grid", drawn(GlobeMath.grid(), 0f, 20f).size > 200)
    }

    @Test fun `the globe gives way last`() {
        assertEquals(GlobeFit(rows = 5, globe = true), GlobeFit.of(height = 760f, typing = false, wide = false))
        assertEquals("the keyboard: three rows, the globe is smaller", GlobeFit(3, true), GlobeFit.of(440f, typing = true, wide = false))
        assertEquals("a low screen: three rows first", GlobeFit(3, true), GlobeFit.of(480f, typing = false, wide = false))
        assertEquals("very low", GlobeFit(3, false), GlobeFit.of(330f, typing = true, wide = false))
        assertEquals("on its side the globe is beside the drum", GlobeFit(5, true), GlobeFit.of(400f, typing = false, wide = true))
        assertEquals(GlobeFit(3, true), GlobeFit.of(300f, typing = false, wide = true))
        assertEquals("not lower than all of it needs", GlobeFit(3, false, beside = true), GlobeFit.of(200f, typing = false, wide = true))
        assertEquals("its keyboard", GlobeFit(3, false, beside = true), GlobeFit.of(170f, typing = true, wide = true))
    }
}
