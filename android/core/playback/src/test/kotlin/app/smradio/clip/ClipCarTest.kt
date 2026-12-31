package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The looks with a car (D-259). */
class ClipCarTest {
    private val still = FloatArray(SoundMotion.BARS)
    private val full = FloatArray(SoundMotion.BARS) { 1f }
    private val cars = ClipTheme.entries.filter { it.car != null }
    private inline fun <reified T : Sprite> List<Sprite>.those() = filterIsInstance<T>()
    private fun scenes() = cars.flatMap { t -> ClipLook.entries.flatMap { l -> listOf(false, true).map { ClipScene(l, words = it, theme = t) } } }
    private fun ClipScene.name() = "$theme $look $words"
    private fun List<Sprite>.part(p: CarPart) = those<Sprite.Car>().filter { it.part == p }

    @Test fun `three cars, each on its own ground`() {
        assertEquals(listOf(ClipTheme.DRIFT, ClipTheme.ROOX, ClipTheme.DELICA), cars)
        assertEquals(listOf(ClipTheme.DISCO, ClipTheme.PIER, ClipTheme.SNOW), cars.map { it.ground })
        assertEquals(ClipTheme.NIGHT, ClipTheme.NIGHT.ground)
    }

    @Test fun `the car stands where it was drawn`() {
        fun seen(t: ClipTheme, l: ClipLook) = ClipScene(l, theme = t).place!!.let { listOf(it.width, it.left + it.width / 2, it.ground, it.boxScale, it.boxLeft, it.boxBase) }
        fun check(t: ClipTheme, l: ClipLook, vararg want: Float) = seen(t, l).zip(want.toList()).forEach { (a, b) -> assertEquals("$t $l", b, a, 0.05f) }
        check(ClipTheme.DRIFT, ClipLook.TALL, 92f, 55f, 176.5f, 0.44f, 2.5f, 190f)
        check(ClipTheme.ROOX, ClipLook.TALL, 62f, 72f, 187.5f, 0.6f, 3.5f, 187.5f)
        check(ClipTheme.DELICA, ClipLook.TALL, 50f, 74f, 187.5f, 0.6f, 6f, 187.5f)
        check(ClipTheme.DRIFT, ClipLook.WIDE, 101f, 54f, 159f, 0.62f, 4f, 186f)
        check(ClipTheme.ROOX, ClipLook.WIDE, 76f, 67f, 178f, 0.68f, 3f, 178f)
        check(ClipTheme.DELICA, ClipLook.WIDE, 64f, 70f, 180f, 0.68f, 4f, 180f)
        for (t in cars) assertEquals(0.62f, ClipScene(ClipLook.COVER, theme = t).boxScale)
        assertTrue("lower, so that the rabbit is seen", ClipScene(ClipLook.COVER, theme = ClipTheme.DRIFT).boxY > ClipScene(ClipLook.COVER, theme = ClipTheme.ROOX).boxY + 10)
        assertNull(ClipScene(ClipLook.COVER, theme = ClipTheme.DISCO).place)
    }

    @Test fun `neither the car nor its snow nor the dust goes over the frame, the words or the edge`() {
        for (s in scenes()) for (k in 0..240) {
            val inside = s.frame ?: s.panel!!
            val p = s.place!!
            val all = s.at(k * 0.27f, full, 1f, nod = 1f)
            for (c in all.those<Sprite.Car>()) {
                val high = if (c.part == CarPart.SNOW) p.snowTop else 0f
                assertTrue("${s.name()} ${c.part} at ${c.y + high}", c.y + high > inside.bottom + 0.6f)
                assertTrue("${s.name()} ${c.x}", c.x > 0 && c.x + p.width < 108)
            }
            val from = all.indexOfFirst { it is Sprite.Car }
            for (d in all.subList(from, all.indexOf(Sprite.Still(Layer.PLAYER))).those<Sprite.Piece>()) assertTrue("${s.name()} ${d.bit} ${d.y}", d.y - 1.8f * d.wide > inside.bottom + 0.6f)
        }
    }

    @Test fun `the player is before the car, and what falls before both`() {
        for (s in scenes()) {
            val all = s.at(3f, full, 1f)
            val car = all.indexOfLast { it is Sprite.Car }
            val player = all.indexOf(Sprite.Still(Layer.PLAYER))
            assertTrue(s.name(), all.indexOf(Sprite.Still(Layer.BODY)) < all.indexOfFirst { it is Sprite.Car } && car < player)
            assertTrue(s.name(), player < all.indexOfFirst { it is Sprite.Cone } && all.indexOf(Sprite.Still(Layer.FRONT)) < all.indexOfLast { it is Sprite.Piece })
            assertTrue("no Santa, no paper: ${s.name()}", all.those<Sprite.Piece>().none { it.bit in setOf(Bit.BODY, Bit.MITT, Bit.HAT, Bit.PAPER) })
            assertTrue("no snowman: ${s.name()}", s.before.isEmpty())
            assertEquals(Sprite.Still(Layer.LINES), all.last())
        }
        assertTrue(ClipScene(ClipLook.COVER, theme = ClipTheme.PIER).at(3f, full, 1f).none { it is Sprite.Car || it == Sprite.Still(Layer.PLAYER) })
    }

    @Test fun `only the body goes down with the bass, the wheels stay`() {
        for (s in scenes()) {
            val calm = s.at(2f, full, 0f, nod = 0f); val beat = s.at(2f, full, 1f, nod = 1f)
            assertEquals(calm.part(CarPart.WHEELS), beat.part(CarPart.WHEELS))
            val by = beat.part(CarPart.BODY).single().y - calm.part(CarPart.BODY).single().y
            if (s.theme == ClipTheme.DRIFT) assertEquals("its wheels are in the snow", 0f, by) else assertTrue("${s.name()} $by", by in 0.15f..0.5f)
            // the snow lies on the roof
            assertEquals(by, beat.part(CarPart.SNOW)[0].y - calm.part(CarPart.SNOW)[0].y, 0.001f)
        }
    }

    @Test fun `the head lamps shine more on the bass`() {
        for (s in scenes()) {
            fun lamps(bass: Float) = s.at(2f, full, bass).let { all -> all.subList(all.indexOfFirst { it is Sprite.Car }, all.indexOf(Sprite.Still(Layer.PLAYER))) }.those<Sprite.Piece>().filter { it.bit == Bit.GLOW }
            assertEquals(s.theme.car!!.lamps.size, lamps(0f).size)
            lamps(0f).zip(lamps(1f)).forEach { (a, b) -> assertTrue(b.shown > a.shown + 0.3f && b.wide > a.wide) }
        }
    }

    @Test fun `the drifting cars slide from side to side, softly, and throw up the snow`() {
        for (look in ClipLook.entries) {
            val s = ClipScene(look, theme = ClipTheme.DRIFT)
            val x = (0..240).map { s.at(it / 60f, still, 0f).part(CarPart.BODY).single().x }
            assertTrue(x.max() - x.min() > 4f)
            x.zipWithNext { a, b -> assertTrue(abs(a - b) < 0.1f) }
            assertTrue(s.at(3f, still, 0f).those<Sprite.Piece>().count { it.bit == Bit.SPOT && it.color == 0xF2F7FF } > 30)
        }
        for (t in listOf(ClipTheme.ROOX, ClipTheme.DELICA)) assertEquals(1, (0..20).map { ClipScene(ClipLook.COVER, theme = t).at(it * 0.3f, still, 0f).part(CarPart.BODY).single().x }.toSet().size)
    }

    @Test fun `the snow on the roof grows without a jump and stays`() {
        for (s in scenes()) {
            assertTrue("none yet", s.at(-1f, still, 0f).part(CarPart.SNOW).isEmpty() && s.at(0f, still, 0f).part(CarPart.SNOW).isEmpty())
            /** how much of each step is seen */
            fun amount(t: Float) = s.at(t, still, 0f).part(CarPart.SNOW).let { all -> (1..ClipCar.STEPS).sumOf { i -> (all.find { it.step == i }?.shown ?: if (all.any { it.step > i && it.shown == 1f }) 1f else 0f).toDouble().let { v -> if (all.any { it.step == i + 1 }) 1.0 else v } } }
            (0..500).map { amount(it / 60f) }.zipWithNext { a, b -> assertTrue("$a then $b", b >= a - 0.001 && b - a < 0.05) }
            assertEquals(listOf(ClipCar.STEPS to 1f), s.at(100f, still, 0f).part(CarPart.SNOW).map { it.step to it.shown })
            assertEquals("seen whole in the window", listOf(ClipCar.STEPS), s.at(s.theme.sample, still, 0f).part(CarPart.SNOW).map { it.step })
        }
    }

    @Test fun `the player is always big enough for a finger`() {
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) for (t in ClipTheme.entries) for (screen in listOf(384f, 360f, 216f, 180f)) {
            val unit = screen / ClipScene.WIDTH
            val s = ClipScene(look, theme = t)
            val b = s.button(72 / unit)
            assertTrue("$t $look $screen", b.width * unit >= 71.9f && b.height * unit >= 71.9f)
            assertTrue("$t $look $screen: $b", b.left >= 0 && b.right <= 108 && b.top >= s.frame!!.bottom - 9 && b.bottom <= 192)
            assertTrue("the player is under it", s.boxX + 54 * s.boxScale in b.left..b.right && s.boxY + 60 * s.boxScale in b.top..b.bottom)
        }
        assertEquals("as it was", Area(26f, 135.5f, 82f, 191.5f), ClipScene(ClipLook.TALL).button(20f))
    }

    @Test fun `the cars come after the looks of the feast, and before them when it is over`() {
        val feast = listOf(ClipTheme.PIER, ClipTheme.DISCO, ClipTheme.SNOW); val days = listOf(ClipTheme.SUNSET, ClipTheme.NIGHT)
        for ((m, d) in listOf(12 to 1, 12 to 31, 1 to 15)) assertEquals(feast + cars + days + ClipTheme.OWN, ClipTheme.order(m, d))
        for ((m, d) in listOf(1 to 16, 7 to 1, 11 to 30)) assertEquals(days + cars + feast + ClipTheme.OWN, ClipTheme.order(m, d))
        for (t in ClipTheme.entries) assertEquals(t, ClipTheme.of(t.name))
    }
}
