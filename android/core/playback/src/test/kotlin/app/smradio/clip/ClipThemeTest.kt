package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The looks of the New Year (D-258). */
class ClipThemeTest {
    private val still = FloatArray(SoundMotion.BARS)
    private val full = FloatArray(SoundMotion.BARS) { 1f }
    private val feasts = ClipTheme.entries.filter { it.festive }
    private inline fun <reified T : Sprite> List<Sprite>.those() = filterIsInstance<T>()
    private fun scenes(themes: List<ClipTheme> = feasts) = themes.flatMap { t -> ClipLook.entries.flatMap { l -> listOf(false, true).map { ClipScene(l, words = it, theme = t) } } }
    /** what falls and flies */
    private val falling = setOf(Bit.DOT, Bit.FLAKE, Bit.PAPER)

    @Test fun `the same moment is the same picture`() {
        for (s in scenes()) for (t in listOf(-0.8f, 0f, 3.21f, 170f)) assertEquals("${s.theme} ${s.look}", s.at(t, full, 0.5f), ClipScene(s.look, words = s.words, theme = s.theme).at(t, full, 0.5f))
    }

    @Test fun `the speakers, the bars and the wheel are alive in every look`() {
        for (s in scenes(ClipTheme.entries)) {
            val rest = s.at(2f, still, 0f); val loud = s.at(2f, full, 1f)
            rest.those<Sprite.Cone>().zip(loud.those<Sprite.Cone>()).also { assertEquals(6, it.size) }.forEach { (a, b) -> assertTrue("${s.theme} ${s.look}", b.scale > a.scale) }
            // the arm of Santa is made of sticks too, but has a colour of its own
            val low = rest.those<Sprite.Stick>().filter { it.color == null }; val high = loud.those<Sprite.Stick>().filter { it.color == null }
            assertEquals(5, low.size)
            low.zip(high).forEach { (a, b) -> assertTrue(b.y2 < a.y2 - 2) }
            if (s.look == ClipLook.COVER) assertTrue(loud.those<Sprite.Lit>().size == SoundMotion.BARS && rest.those<Sprite.Lit>().isEmpty())
            assertEquals(ClipScene(s.look).wheel(10f), s.wheel(10f))
        }
    }

    @Test fun `what decorates the player lies over the speakers, and under the sand`() {
        for (s in scenes()) {
            val all = s.at(1f, full, 1f)
            val front = all.indexOf(Sprite.Still(Layer.FRONT))
            assertTrue(all.indexOfLast { it is Sprite.Cone } < front)
            assertEquals("the lines of the screen are over everything", Sprite.Still(Layer.LINES), all.last())
        }
        assertTrue("the old looks as they were", ClipScene(ClipLook.TALL).at(1f, full, 1f).none { it is Sprite.Piece || it == Sprite.Still(Layer.LINES) })
    }

    @Test fun `nothing flies over the words, the name and the video`() {
        for (s in scenes()) {
            val inside = s.frame ?: s.panel!!
            for (k in 0..240) for (p in s.at(k * 0.27f, full, 1f).dropWhile { it != Sprite.Still(Layer.FRONT) }.those<Sprite.Piece>()) {
                val at = "${s.theme} ${s.look} ${s.words} ${p.bit} at ${k * 0.27f}: ${p.x}, ${p.y}"
                if (p.bit in falling) assertTrue(at, p.shown == 0f || p.x !in inside.left..inside.right || p.y !in inside.top..inside.bottom)
                s.window?.let { w ->
                    val room = if (p.bit == Bit.GLOW) 0.8f * p.wide else 0f
                    assertTrue("$at over the video", p.x + room <= w.left || p.x - room >= w.right || p.y + room * 2.5f <= w.top || p.y - room >= w.bottom)
                }
            }
        }
    }

    @Test fun `there are no more pieces than in the drawing`() {
        val most = mapOf(ClipTheme.PIER to 45, ClipTheme.DISCO to 70, ClipTheme.SNOW to 130)
        for (s in scenes()) for (k in 0..40) assertTrue(s.at(k * 0.7f, full, 1f).those<Sprite.Piece>().count { it.bit in falling } <= most.getValue(s.theme))
    }

    @Test fun `no lamp and no firework blinks fast`() {
        for (s in scenes()) {
            // one sixtieth of a second later nothing is much brighter or darker
            for (k in 0..600) {
                val a = s.at(k / 60f, still, 0f).those<Sprite.Piece>().filter { it.bit == Bit.BULB }
                val b = s.at((k + 1) / 60f, still, 0f).those<Sprite.Piece>().filter { it.bit == Bit.BULB }
                a.zip(b).forEach { (x, y) -> assertTrue("${abs(x.shown - y.shown)}", abs(x.shown - y.shown) < 0.03f) }
            }
        }
        val s = ClipScene(ClipLook.COVER, theme = ClipTheme.DISCO)
        val begun = (1..600).sumOf { k -> val a = s.at((k - 1) / 60f, still, 0f).those<Sprite.Piece>().filter { it.bit == Bit.BURST }; s.at(k / 60f, still, 0f).those<Sprite.Piece>().filter { it.bit == Bit.BURST }.count { b -> a.none { it.kind == b.kind && it.wide <= b.wide } } }
        assertTrue("in ten seconds $begun", begun in 10..20)
    }

    @Test fun `Santa does not come apart`() {
        for (k in 0 until 600) {
            val s = Santa.at(k / 100f, nod = (k % 50) / 50f, late = 0.3f) ?: continue
            assertEquals(10.5f, hypot(s.elbowX - s.shoulderX, s.elbowY - s.shoulderY), 0.01f)
            assertEquals(10f, hypot(s.wristX - s.elbowX, s.wristY - s.elbowY), 0.01f)
            assertEquals("the shoulder stays on the body", hypot(9f, 24f), hypot(s.shoulderX - s.x, s.shoulderY - s.y), 0.01f)
        }
    }

    @Test fun `Santa comes for four seconds of six, hides whole and leaves the button and the video alone`() {
        for (s in scenes(listOf(ClipTheme.PIER))) {
            fun parts(t: Float) = s.at(t, full, 0.5f).let { all -> all.those<Sprite.Piece>().filter { it.bit in setOf(Bit.MITT, Bit.HEAD, Bit.WINK, Bit.HAT, Bit.BODY) } to all.those<Sprite.Stick>().filter { it.color != null } }
            for (c in 0..2) for (p in listOf(4.95f, 5.5f, 5.99f)) assertTrue(parts(c * 6 + p).let { it.first.isEmpty() && it.second.isEmpty() })
            for (p in listOf(0f, 4.89f)) { val (a, b) = parts(p); assertTrue(b.all { minOf(it.x1, it.x2) - it.width / 2 > 108 } && a.filter { it.bit == Bit.MITT }.all { it.x > 109 }) }
            assertEquals("there in the picture of the window", 1, parts(s.theme.sample).first.count { it.bit == Bit.HEAD })
            if (s.look != ClipLook.COVER) for (k in 0..120) for (m in parts(k * 0.05f).first.filter { it.bit == Bit.MITT }) assertTrue("${s.look} ${m.x} ${m.y}", !s.onPlayer(m.x - 1, m.y))
            assertEquals("he winks", 1, parts(3.1f).first.count { it.bit == Bit.WINK })
        }
        assertEquals("a slow nod in the silence", true, Santa.at(1f, 0f, 0f)!!.nod != Santa.at(1.7f, 0f, 0f)!!.nod)
    }

    @Test fun `the sleigh flies by once in twenty seconds`() {
        val s = ClipScene(ClipLook.COVER, theme = ClipTheme.SNOW)
        fun x(t: Float) = s.at(t, still, 0f).those<Sprite.Piece>().single { it.bit == Bit.SLEIGH }.x
        assertEquals(x(3f), x(23f), 0.01f)
        assertTrue(x(4f) < x(3f))
        assertTrue("over the moon in the picture of the window", x(s.theme.sample) in 65f..90f)
    }

    @Test fun `the looks of the feast are first around the New Year`() {
        assertEquals(feasts + listOf(ClipTheme.SUNSET, ClipTheme.NIGHT), ClipTheme.order(12, 1))
        assertEquals(feasts, ClipTheme.order(1, 15).take(3))
        assertEquals(ClipTheme.SUNSET, ClipTheme.order(1, 16).first())
        assertEquals(ClipTheme.entries.toList(), ClipTheme.order(11, 30))
        assertEquals("what was kept before the looks", ClipTheme.NIGHT, ClipTheme.of(null, night = true))
        assertEquals(ClipTheme.SUNSET, ClipTheme.of("of another version", night = false))
        assertEquals(ClipTheme.DISCO, ClipTheme.of("DISCO"))
    }

    @Test fun `the head nods along with the bass, softly`() {
        val bass = FloatArray(60) { if (it in 30..31) 1f else 0f }
        val m = SoundMotion(30, Array(60) { still }, bass)
        assertTrue(m.nod(31) > 0.2f)
        assertEquals(0f, m.nod(10))
        for (f in 1 until 60) assertTrue(abs(m.nod(f) - m.nod(f - 1)) < 0.25f)
    }
}
