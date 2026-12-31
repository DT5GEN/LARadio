package app.smradio.clip

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import app.smradio.ui.UiPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The picture of the video itself; with CLIP_PICTURES set the frames are kept there to be looked at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ClipStillTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val words = ClipWords("Название песни", "Исполнитель", "102.3 FM", "KJLH", "ИЗ ЭФИРА")
    private val bars = FloatArray(SoundMotion.BARS) { ((it * 7) % 10) / 9f }

    private fun frame(scene: ClipScene, palette: UiPalette = UiPalette.GREEN, words: ClipWords = this.words, bass: Float = 0f, second: Float = 0f, bars: FloatArray = this.bars, own: Bitmap? = null, card: SungLines.Card? = null, shown: Float = 1f): Bitmap {
        val art = ClipArt(app, ClipStyle(scene, palette), words)
        return ClipStill.draw(art, scene.at(second, bars, bass, listOfNotNull(card?.let { SungLines.Seen(it, shown) })), 1080, own).also { art.release(); keep(it, "${scene.look}-${palette.name}-${scene.theme == ClipTheme.NIGHT}-${scene.song}-$bass-${words.title.take(6).trim()}${card?.let { "-" + (it.sung ?: "next").take(7).trim() + shown }.orEmpty()}") }
    }

    private fun keep(b: Bitmap, name: String) {
        val dir = System.getenv("CLIP_PICTURES") ?: return
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun Bitmap.at(x: Float, y: Float) = this[(x * 10).toInt(), (y * 10).toInt()]
    /** how many points differ between two frames, in an area in units */
    private fun differ(a: Bitmap, b: Bitmap, area: Area): Int {
        var n = 0
        for (y in (area.top * 10).toInt() until (area.bottom * 10).toInt() step 3) for (x in (area.left * 10).toInt() until (area.right * 10).toInt() step 3) if (a[x, y] != b[x, y]) n++
        return n
    }

    @Test fun `only the wheel, the speakers and the bars move`() {
        val scene = ClipScene(ClipLook.COVER)
        val a = frame(scene, bass = 0f, second = 0f, bars = FloatArray(SoundMotion.BARS))
        val b = frame(scene, bass = 1f, second = 2f)
        assertTrue("wheel", differ(a, b, Area(28f, 88f, 60f, 108f)) > 100)
        assertTrue("left speaker", differ(a, b, Area(36f, 129f, 49f, 138f)) > 100)
        assertTrue("right speaker", differ(a, b, Area(64f, 127f, 74f, 138f)) > 100)
        assertTrue("bars", differ(a, b, ClipScene.PANEL_BARS) > 100)
        assertEquals("the sky and the words stand", 0, differ(a, b, Area(0f, 0f, 108f, 53f)))
        assertEquals("the sand stands", 0, differ(a, b, Area(0f, 150f, 108f, 192f)))
    }

    @Test fun `the video is seen through the hole of the frame and nowhere else`() {
        val blue = createBitmap(90, 160).apply { eraseColor(Color.BLUE) }
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) {
            val scene = ClipScene(look)
            val b = frame(scene, own = blue)
            val w = scene.window!!
            assertTrue("$look", Color.blue(b.at(54f, (w.top + w.bottom) / 2)) > 200)
            assertTrue("$look below the window", Color.blue(b.at(54f, w.bottom + 1.5f)) < 60)
            assertTrue("$look its corner is round", Color.blue(b.at(w.left + 0.1f, w.top + 0.1f)) < 120)
        }
    }

    @Test fun `the words go away with the song`() {
        val own = createBitmap(90, 160)
        val with = frame(ClipScene(ClipLook.TALL), own = own)
        val without = frame(ClipScene(ClipLook.TALL, song = false), own = own)
        assertTrue(differ(with, without, Area(23f, 134f, 86f, 142f)) > 300)
        assertTrue("the rest is the same", differ(with, without, Area(0f, 0f, 108f, 129f)) < 10)
    }

    @Test fun `the frame has the colour of the app, the night its own sky`() {
        val green = frame(ClipScene(ClipLook.COVER)); val red = frame(ClipScene(ClipLook.COVER), UiPalette.RED)
        assertTrue(Color.green(green.at(54f, 31.05f)) > Color.red(green.at(54f, 31.05f)))
        assertTrue(Color.red(red.at(54f, 31.05f)) > Color.green(red.at(54f, 31.05f)))
        assertNotEquals(green.at(5f, 100.5f), frame(ClipScene(ClipLook.COVER, theme = ClipTheme.NIGHT)).at(5f, 100.5f))
    }

    @Test fun `long names stay inside`() {
        val long = ClipWords("A very long name of a song that never comes to its end (extended version)", "Somebody and somebody else and the big orchestra of the city", null, "A station with a long name", "FROM THE AIR")
        val short = ClipWords("a", null, null, "b", "c")
        for (look in ClipLook.entries) {
            val scene = ClipScene(look)
            val own = createBitmap(9, 16)
            val a = frame(scene, words = long, own = own); val b = frame(scene, UiPalette.GREEN, words = short, own = own)
            val inside = scene.frame ?: Area(9f, 31f, 99f, 78f)
            assertEquals("$look left", 0, differ(a, b, Area(0f, inside.top, inside.left + 2, inside.bottom)))
            assertEquals("$look right", 0, differ(a, b, Area(inside.right - 2, inside.top, 108f, inside.bottom)))
        }
    }

    private val songs = listOf(
        "Я искал тебя годами долгими" to listOf("Искал тебя дворами тёмными", "В журналах, в кино, среди друзей"),
        "And I would never ask you" to listOf("I just kept it to myself", "I don't wanna know"),
        "Қарағым-ай, сағындым ғой, өзіңді" to listOf("Әнімді тыңдашы, қалқам", "Үміт үзбе"),
        "上を向いて歩こう 涙がこぼれないように" to listOf("思い出す春の日", "一人ぼっちの夜"),
        "I don't wanna know, know, know, know who's taking you home, home, home, home and loving you so, so, so, so" to listOf("The way I used to love you, oh, the way that I used to love you", "Oh"),
        "Supercalifragilisticexpialidocious-and-longer-still" to listOf("b", "c"),
    )

    @Test fun `the words are in their place and nothing else changes`() {
        val own = createBitmap(90, 160).apply { eraseColor(Color.WHITE) }
        for (look in ClipLook.entries) {
            val scene = ClipScene(look, words = true)
            val none = frame(scene, own = own)
            for ((sung, next) in songs) {
                val b = frame(scene, own = own, card = SungLines.Card(sung, next))
                val a = scene.lines!!
                assertTrue("$look $sung", differ(none, b, a) > 200)
                val top = if (look == ClipLook.TALL) 98f else a.top
                val bottom = if (look == ClipLook.TALL) scene.window!!.bottom else a.bottom
                assertEquals("$look above $sung", 0, differ(none, b, Area(0f, 0f, 108f, top)))
                assertEquals("$look below $sung", 0, differ(none, b, Area(0f, bottom, 108f, 192f)))
            }
            frame(scene, own = own, card = SungLines.Card(null, songs[0].second), shown = 0.5f)
        }
    }

    @Test fun `every word of the sung line is there and is read on a phone`() {
        for (look in ClipLook.entries) for ((sung, _) in songs) {
            val area = ClipScene(look, words = true).lines!!
            val l = SungText.sungOf(sung, area, android.graphics.Typeface.MONOSPACE, Color.WHITE)
            val at = "$look $sung"
            assertTrue("$at: ${l.paint.textSize}", l.paint.textSize >= 43.9f)
            assertEquals(at, sung.length, l.getLineEnd(l.lineCount - 1))
            assertTrue(at, (0 until l.lineCount).all { l.getLineMax(it) <= area.width * 10 + 1 && l.getEllipsisCount(it) == 0 })
            assertTrue(at, l.height <= area.height * 10)
            if (sung.length < 40) assertTrue(at, l.lineCount <= 2)
        }
        val endless = SungText.sungOf("la la la ".repeat(40), ClipScene(ClipLook.TALL, words = true).lines!!, android.graphics.Typeface.MONOSPACE, Color.WHITE)
        assertTrue("smaller, but whole", endless.height <= 210 && endless.getLineEnd(endless.lineCount - 1) == 360)
    }

    @Test fun `the looks of the New Year in every frame, alive and with the words free`() {
        val own = createBitmap(90, 160).apply { eraseColor(Color.GRAY) }
        val card = SungLines.Card(songs[0].first, songs[0].second)
        for (theme in ClipTheme.entries.filter { it.festive }) for (look in ClipLook.entries) for (sung in listOf(false, true)) {
            val scene = ClipScene(look, words = sung, theme = theme)
            val art = ClipArt(app, ClipStyle(scene, UiPalette.GREEN), words)
            fun at(second: Float, bass: Float) = ClipStill.draw(art, scene.at(second, bars, bass, listOfNotNull(card.takeIf { sung }?.let { SungLines.Seen(it, 1f) })), 1080, own)
            val a = at(theme.sample, 1f); keep(a, "${if (theme.car == null) 72 else 73}-${theme.name}-${look.name}-$sung")
            val b = at(theme.sample, 1f); val later = at(theme.sample + 0.4f, 0f)
            val name = "$theme $look $sung"
            assertEquals("$name: one moment, one picture", 0, differ(a, b, Area(0f, 0f, 108f, 192f)))
            assertTrue("$name moves", differ(a, later, Area(0f, 0f, 108f, 192f)) > 500)
            scene.window?.let { w -> assertEquals("$name: the video is free", 0, differ(a, later, Area(w.left + 0.5f, w.top + 0.5f, w.right - 0.5f, w.bottom - 0.5f))) }
            scene.lines?.let { assertEquals("$name: the words are free", 0, differ(a, later, it)) }
            scene.panel?.let { p -> assertEquals("$name: the name of the song is free", 0, differ(a, later, Area(p.left + 1, p.top + 6, p.right - 1, p.bottom - 1))) }
            assertEquals("$name: one sheet for all", true, art.bits.sheet().let { it.bitmap.height <= 1024 && it.places.values.all { (_, at) -> at.right <= 1f && at.bottom <= 1f } })
            art.release()
        }
    }

    @Test fun `the car is behind the player, on the sand, and leaves the frame free`() {
        val own = createBitmap(90, 160).apply { eraseColor(Color.GRAY) }
        for (theme in ClipTheme.entries.filter { it.car != null }) for (look in ClipLook.entries) {
            val scene = ClipScene(look, theme = theme); val plain = ClipScene(look, theme = theme.ground)
            val p = scene.place!!
            val with = ClipArt(app, ClipStyle(scene, UiPalette.GREEN), words)
            fun at(nod: Float) = ClipStill.draw(with, scene.at(theme.sample, bars, 0f, nod = nod), 1080, own)
            val a = at(0f); val b = at(1f)
            val art = ClipArt(app, ClipStyle(plain, UiPalette.GREEN), words)
            val before = ClipStill.draw(art, plain.at(theme.sample, bars, 0f), 1080, own)
            val name = "$theme $look"
            assertTrue("$name: the car is there", differ(a, before, Area(p.left + 5, p.top + 8, p.left + p.width - 5, p.ground - 6)) > 1500)
            val inside = scene.frame ?: scene.panel!!
            assertEquals("$name: the frame, the name and the video are as without it", 0, differ(a, before, Area(inside.left + 1, inside.top + 6, inside.right - if (theme == ClipTheme.DELICA && look == ClipLook.WIDE) TREE else 1f, inside.bottom - 1)))
            if (theme != ClipTheme.DRIFT) {
                val front = p.car.stands.maxBy { it.y }
                assertEquals("$name: the wheel stays on the bass", 0, differ(a, b, Area(p.x(front.x) - 1.5f, p.y(front.y) - 5f, p.x(front.x) + 1.5f, p.y(front.y) + 0.5f)))
                assertTrue("$name: the roof goes down", differ(a, b, Area(p.left + p.width * 0.3f, p.top, p.left + p.width * 0.7f, p.top + 8)) > 50)
            }
            with.release(); art.release()
        }
    }

    @Test fun `every part of every car can be read`() {
        for (car in ClipCar.entries) {
            val parts = CarArt.of(app, CarPlace.of(car, ClipLook.COVER))
            assertEquals(1 + ClipCar.STEPS + if (car.tyres.isEmpty()) 0 else 1, parts.size)
            fun white(step: Int) = parts.getValue(CarPart.SNOW to step).bitmap.let { b -> (0 until b.width step 3).sumOf { x -> (0 until b.height step 3).count { y -> Color.alpha(b[x, y]) > 128 } } }
            (1..ClipCar.STEPS).map(::white).zipWithNext { a, b -> assertTrue("$car: $a then $b", b > a && a > 0) }
        }
    }

    private companion object {
        /** the tree of the snow reaches over the corner of the wide frame; where the car stands there is no tree */
        const val TREE = 18f
    }
}
