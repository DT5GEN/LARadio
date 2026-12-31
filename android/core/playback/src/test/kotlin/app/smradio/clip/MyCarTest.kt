package app.smradio.clip

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The listener's own car in the looks of a video (D-263). */
class MyCarTest {
    private val low = MyCar("a", 1000, 420, listOf(Spot(180f, 415f), Spot(800f, 400f)))
    private val high = MyCar("b", 700, 690, listOf(Spot(120f, 640f), Spot(560f, 690f)))
    private fun scene(car: MyCar, look: ClipLook, words: Boolean = false) = ClipScene(look, words = words, theme = car.ground, mine = car)
    private fun every(car: MyCar) = MyCar.GROUNDS.flatMap { g -> ClipLook.entries.flatMap { l -> listOf(false, true).map { scene(car.copy(ground = g), l, it) } } }

    @Test fun `the lower wheel stands on the ground of the ready cars, whatever is done to it`() {
        for (car in listOf(low, high, low.copy(tilt = 5f), low.copy(tilt = -5f, mirrored = true), high.copy(size = 9f), low.copy(size = 0.6f, aside = 40f))) for (s in every(car)) {
            val p = s.place!!
            assertEquals(CarPlace.of(ClipCar.ROOX, s.look).ground, p.car.stands.maxOf { p.y(it.y) }, 0.01f)
        }
    }

    @Test fun `it never reaches the frame, and at most a third of it is beyond the edge`() {
        for (car in listOf(low, high)) for (aside in listOf(-500f, 0f, 500f)) for (size in listOf(0.6f, 1f, 1.35f)) for (s in every(car.copy(aside = aside, size = size))) {
            val p = s.place!!
            assertTrue("${s.look} ${p.top}", p.top >= (s.frame ?: s.panel)!!.bottom + 1)
            assertTrue(p.left >= -p.width / 3 - 0.01f && p.left + p.width <= ClipScene.WIDTH + p.width / 3 + 0.01f)
        }
        assertTrue(scene(high, ClipLook.TALL).place!!.width < scene(low, ClipLook.TALL).place!!.width)
    }

    @Test fun `it is made bigger only as far as there is room`() {
        for (l in ClipLook.entries) for (car in listOf(low, high)) {
            val s = scene(car, l)
            val most = CarPlace.sizes(car, l, s.above)
            assertEquals(MyCar.SIZES.start, most.start, 0f)
            assertTrue(most.endInclusive in 1f..MyCar.SIZES.endInclusive)
            assertTrue(scene(car.copy(size = most.endInclusive), l).place!!.width >= s.place!!.width)
        }
        assertEquals(1f, CarPlace.sizes(high, ClipLook.TALL, scene(high, ClipLook.TALL).above).endInclusive, 0.001f)
    }

    @Test fun `a third wheel has its shadow and its sand too`() {
        val three = low.copy(feet = low.feet + Spot(980f, 330f))
        val s = three.shape()
        assertEquals(3, s.stands.size)
        assertTrue(s.under.maxOf { it.first } > low.shape().under.maxOf { it.first } + 100)
        assertEquals(scene(low, ClipLook.COVER).place!!.top, scene(three, ClipLook.COVER).place!!.top, 0.001f)
        assertEquals(3, three.copy(mirrored = true).shape().stands.also { all -> assertTrue(all.zipWithNext().all { (a, b) -> a.x < b.x }) }.size)
    }

    @Test fun `the drawing is the same wherever it stands`() {
        assertEquals(low.drawing, low.copy(aside = 7f, ground = ClipTheme.DISCO).drawing)
        assertTrue(low.drawing != low.copy(tilt = 1f).drawing)
    }

    @Test fun `a turned picture has room for all of it, the mirror changes the sides`() {
        val t = low.copy(tilt = 5f)
        for (p in listOf(Spot(0f, 0f), Spot(1000f, 0f), Spot(1000f, 420f), Spot(0f, 420f))) t.turned(p).let { assertTrue("$it", it.x in -0.5f..t.shape().wide + 0.5f && it.y in -0.5f..t.shape().high + 0.5f) }
        assertEquals(Spot(1000f, 0f), low.copy(mirrored = true).turned(Spot(0f, 0f)))
        val m = low.copy(mirrored = true, plate = MyCar.plate(1000, 420))
        // the words on the plate are read from the left to the right in the mirror too
        assertTrue(m.turnedPlate!!.let { it[0].x < it[1].x && it[3].x < it[2].x && it[0].y < it[3].y })
        assertTrue(m.shape().stands.let { it[0].x < it[1].x })
        assertNull(low.turnedPlate)
    }

    @Test fun `what is drawn and in what order`() {
        for (s in every(low)) {
            val all = s.at(2f, FloatArray(SoundMotion.BARS) { 0.5f }, 0.8f)
            val car = all.filterIsInstance<Sprite.Car>()
            assertEquals(listOf(CarPart.SHADOW, CarPart.BODY, CarPart.SAND), car.map { it.part })
            assertTrue(all.indexOf(car.last()) < all.indexOf(Sprite.Still(Layer.PLAYER)))
            assertTrue(all.indexOf(Sprite.Still(Layer.PLAYER)) < all.indexOf(Sprite.Still(Layer.FRONT)))
            assertEquals(Sprite.Still(Layer.LINES), all.last())
            // the bass moves the speakers, not the car
            assertEquals(car, s.at(5f, FloatArray(SoundMotion.BARS), 0f).filterIsInstance<Sprite.Car>())
        }
    }

    @Test fun `up to six are kept, the last one is the one that is seen`() {
        var all = MyCars()
        assertNull(all.now)
        repeat(8) { all = all.with(low.copy(id = "$it")) }
        assertEquals(6, all.cars.size)
        assertEquals("5", all.now!!.id)
        all = all.choose("2").choose("nobody")
        assertEquals("2", all.now!!.id)
        assertEquals(1.2f, all.with(all.now!!.copy(size = 1.2f)).now!!.size, 0f)
        assertEquals("5", all.without("2").now!!.id)
        assertEquals("2", all.without("3").now!!.id)
        assertEquals(all, Json.decodeFromString<MyCars>(Json.encodeToString(all)))
    }

    @Test fun `what is kept wrong is put right`() {
        val c = low.copy(size = 8f, tilt = -40f, ground = ClipTheme.OWN, feet = listOf(Spot(-5f, 999f), Spot(3000f, 2f)), plate = listOf(Spot(1f, 1f))).sound()
        assertEquals(MyCar.SIZES.endInclusive, c.size, 0f)
        assertEquals(-5f, c.tilt, 0f)
        assertEquals(ClipTheme.SUNSET, c.ground)
        assertEquals(listOf(Spot(0f, 420f), Spot(1000f, 2f)), c.feet)
        assertNull(c.plate)
        assertNotNull(low.copy(plate = MyCar.plate(1000, 420)).sound().plate)
    }

    @Test fun `the own car is the last of the looks all the year`() {
        for (m in 1..12) assertEquals(ClipTheme.OWN, ClipTheme.order(m, 20).last())
        assertEquals(ClipTheme.OWN, ClipTheme.of("OWN"))
        assertTrue(MyCar.GROUNDS.all { it.car == null && it != ClipTheme.OWN })
        assertTrue(abs(ClipScene(ClipLook.COVER).boxScale - 1) < 0.001f)
    }
}
