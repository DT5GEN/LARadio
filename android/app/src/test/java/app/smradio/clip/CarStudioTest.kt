package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import app.smradio.ui.UiPalette
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** From a photo to a car that is kept (D-263). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class CarStudioTest {
    @get:Rule val folder = TemporaryFolder()
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val uri = Uri.parse("content://photo")
    private val dir by lazy { java.io.File(folder.root, "cars") }
    private val store by lazy { CarStore(dir) }

    /** a red car on the left and a blue one on the right, on two wheels each */
    private val photo = createBitmap(800, 400).apply {
        eraseColor(Color.GRAY)
        val c = Canvas(this)
        for ((x, color) in listOf(60f to Color.RED, 520f to Color.BLUE)) car(c, x, color)
    }
    private fun car(c: Canvas, x: Float, color: Int) {
        val p = Paint().apply { this.color = color }
        c.drawRect(x, 150f, x + 220, 250f, p)
        c.drawCircle(x + 50, 250f, 25f, p); c.drawCircle(x + 170, 250f, 25f, p)
    }
    private fun maskOf(b: Bitmap, color: Int) = CutMask(b.width, b.height).also { m -> for (y in 0 until b.height) for (x in 0 until b.width) if (b[x, y] == color) m[x, y] = 255 }

    private inner class Cutter(val colors: List<Int>, val there: Boolean = true) : CarCutter {
        val asked = ArrayList<Int>()
        override suspend fun ready(onPart: (Int) -> Unit): Boolean { onPart(50); return there }
        override suspend fun things(photo: Bitmap): List<CutMask> {
            asked += photo.width
            // in the whole photo only the usual ones are found, in a piece of it everything
            return (if (photo.width == 800) colors else listOf(Color.RED, Color.BLUE)).map { maskOf(photo, it) }.filter { it.box != null }
        }
    }
    private fun studio(cutter: CarCutter = Cutter(listOf(Color.RED)), shelf: CarShelf = store, read: Bitmap? = photo) =
        CarStudio(shelf, cutter, { read }, CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined, clock = { 7 })
    private val CarStudio.now get() = state.value!!

    @Test fun `one car is cut out, put right and kept, without the photo`() {
        val s = studio()
        s.open(ClipTheme.PIER)
        assertEquals(CarUi.Step.SOURCE, s.now.step)
        s.photo(uri)
        assertEquals(CarUi.Step.EDGE, s.now.step)
        s.begin(); s.stroke(60f, 160f, 60f, 240f, 10f, back = false); s.end()
        assertTrue(s.now.undoes)
        s.undo()
        assertFalse(s.now.undoes)
        s.cut()
        val car = s.now.car!!
        assertEquals(CarUi.Step.MARKS, s.now.step)
        assertEquals(ClipTheme.PIER, car.ground)
        assertTrue("${car.feet}", abs(car.feet[1].x - car.feet[0].x - 120) < 10)
        s.now.picture!!.let { p ->
            assertEquals("the middle is the car", Color.RED, p[p.width / 2, p.height / 2])
            assertEquals("around it is white", 0xFFFFFF, p[p.width / 2, 3] and 0xFFFFFF)
            assertEquals("the corner is empty", 0, Color.alpha(p[0, 0]))
        }
        s.plate(true)
        val plate = s.now.car!!.plate!!
        s.plate(null, 5f, 3f); s.plate(0, -2f, 0f); s.foot(0, 11f, 12f)
        assertEquals(plate[0].x + 3, s.now.car!!.plate!![0].x, 0.01f)
        assertEquals(plate[2].y + 3, s.now.car!!.plate!![2].y, 0.01f)
        assertEquals(Spot(11f, 12f), s.now.car!!.feet[0])
        s.plate(null, -9_000f, 0f)
        assertEquals("it stays in the picture", 0f, s.now.car!!.plate!!.minOf { it.x }, 0.01f)
        var done = 0
        s.done { done++ }
        assertEquals(1, done)
        assertNull(s.state.value)
        assertEquals(setOf("cars.json", "car-7.png"), dir.list()!!.toSet())
        assertEquals("read again after the app was closed", store.cars.value, CarStore(dir).cars.value)
        assertEquals("car-7", CarStore(dir).cars.value.now!!.id)
    }

    @Test fun `of two cars the one under the finger`() {
        val s = studio(Cutter(listOf(Color.RED, Color.BLUE)))
        s.open(ClipTheme.SUNSET); s.photo(uri)
        assertEquals(CarUi.Step.PICK, s.now.step)
        s.pick(600f, 200f)
        assertEquals(CarUi.Step.EDGE, s.now.step)
        assertTrue(s.now.mask!!.has(600, 200)); assertFalse(s.now.mask!!.has(100, 200))
    }

    @Test fun `a car that was not found is looked for around the finger`() {
        val cutter = Cutter(listOf(Color.RED))
        val s = studio(cutter)
        s.open(ClipTheme.SUNSET); s.photo(uri)
        assertTrue(s.now.another)
        s.another()
        s.pick(620f, 200f)
        assertEquals(CarUi.Step.EDGE, s.now.step)
        assertEquals("the whole of it, though it went beyond the first look", CutMask.Box(520, 150, 740, 276), s.now.mask!!.box!!.let { it.copy(bottom = 276).also { b -> assertTrue(abs(it.bottom - b.bottom) < 3) } })
        assertTrue(cutter.asked.size > 1)
        s.another(); s.pick(400f, 20f)
        assertEquals(CarUi.Step.PICK, s.now.step)
        assertEquals(CarProblem.NOTHING, s.now.problem)
        s.pick(100f, 200f)
        assertTrue(s.now.mask!!.has(100, 200))
    }

    @Test fun `without the services of Google a picture without a background is taken`() {
        val none = Cutter(emptyList(), there = false)
        studio(none).let { s -> s.open(ClipTheme.SUNSET); s.photo(uri); assertEquals(CarProblem.MODEL, s.now.problem); assertEquals(CarUi.Step.SOURCE, s.now.step) }
        val clear = createBitmap(800, 400).apply { car(Canvas(this), 60f, Color.RED) }
        studio(none, read = clear).let { s ->
            s.open(ClipTheme.SUNSET); s.photo(uri)
            assertEquals(CarUi.Step.EDGE, s.now.step)
            assertFalse("there is no other one to cut out", s.now.another)
            assertTrue(none.asked.isEmpty())
        }
    }

    @Test fun `what cannot be used is said`() {
        studio(read = null).let { s -> s.open(ClipTheme.SUNSET); s.photo(uri); assertEquals(CarProblem.PHOTO, s.now.problem) }
        studio(Cutter(emptyList())).let { s -> s.open(ClipTheme.SUNSET); s.photo(uri); assertEquals(CarProblem.NOTHING, s.now.problem) }
        val bad = object : CarCutter { override suspend fun ready(onPart: (Int) -> Unit) = true; override suspend fun things(photo: Bitmap): List<CutMask> = throw java.io.IOException("no") }
        studio(bad).let { s -> s.open(ClipTheme.SUNSET); s.photo(uri); assertEquals(CarProblem.MODEL, s.now.problem) }
        // nothing is left of it
        studio().let { s -> s.open(ClipTheme.SUNSET); s.photo(uri); s.begin(); s.stroke(0f, 200f, 800f, 200f, 300f, back = false); s.end(); s.cut(); assertEquals(CarProblem.NOTHING, s.now.problem) }
    }

    @Test fun `back is one step, from the first one the page closes`() {
        val s = studio()
        s.open(ClipTheme.SUNSET); s.photo(uri); s.cut()
        assertTrue(s.back()); assertEquals(CarUi.Step.EDGE, s.now.step)
        assertTrue(s.back()); assertEquals(CarUi.Step.SOURCE, s.now.step)
        assertFalse(s.back())
        assertFalse(s.back())
    }

    @Test fun `six are kept, the seventh is not made, one that is deleted leaves nothing`() {
        val b = createBitmap(40, 30)
        fun car(n: Int) = MyCar("c$n", 40, 30, listOf(Spot(5f, 30f), Spot(35f, 30f)))
        repeat(6) { assertTrue(store.add(car(it), b)) }
        assertFalse(store.add(car(6), b))
        studio().let { it.open(ClipTheme.SUNSET); assertEquals(CarProblem.FULL, it.now.problem); it.photo(uri); assertEquals(CarUi.Step.SOURCE, it.now.step) }
        store.delete("c2")
        assertFalse(java.io.File(dir, "c2.png").exists())
        assertNull(store.picture("c2")); assertNotNull(store.picture("c3"))
        assertEquals(5, CarStore(dir).cars.value.cars.size)
        // its picture is gone, or the list is spoilt: no car, and no fall
        java.io.File(dir, "c3.png").delete()
        assertEquals(4, CarStore(dir).cars.value.cars.size)
        java.io.File(dir, "cars.json").writeText("{ not a list")
        assertEquals(0, CarStore(dir).cars.value.cars.size)
    }

    @Test fun `the wheels of a kept car are put right without its photo`() {
        store.add(MyCar("c", 40, 30, listOf(Spot(5f, 30f), Spot(35f, 30f))), createBitmap(40, 30))
        val s = studio()
        s.marks(store.cars.value.now!!)
        s.foot(1, 30f, 25f)
        s.third(); assertEquals(3, s.now.car!!.feet.size)
        s.third(); assertEquals(2, s.now.car!!.feet.size)
        s.third()
        s.done {}
        assertEquals(3, CarStore(dir).cars.value.now!!.feet.size)
        assertEquals(Spot(30f, 25f), CarStore(dir).cars.value.now!!.feet[1])
        s.marks(store.cars.value.now!!)
        assertFalse(s.back())
    }

    @Test fun `the cars are in no backup`() {
        for (name in listOf("backup_rules", "data_extraction_rules")) {
            val text = java.io.File("src/main/res/xml/$name.xml").readText()
            assertEquals(Regex("path=\"ai.json\"").findAll(text).count(), Regex("path=\"cars\"").findAll(text).count())
        }
        assertEquals("cars", CarStore.dir(app).name)
    }

    @Test fun `the number is covered on the small picture too`() {
        val picture = createBitmap(600, 260).apply { eraseColor(Color.RED) }
        val car = MyCar("a", 600, 260, listOf(Spot(110f, 255f), Spot(480f, 255f)))
        val at = MyCar.plate(600, 260)
        fun seen(c: MyCar) = CarArt.small(picture, c, 300).let { b -> assertEquals(300 to 130, b.width to b.height); b[(at[0].x / 2 + 3).toInt(), ((at[0].y + at[3].y) / 4).toInt()] }
        assertEquals(Color.RED, seen(car))
        assertTrue(Color.green(seen(car.copy(plate = at))) > 100)
    }

    @Test fun `the own car in every frame and look, the plate on it, what is around it as without it`() {
        val picture = createBitmap(600, 260).apply { val p = Paint().apply { color = Color.MAGENTA }; Canvas(this).run { drawRect(10f, 10f, 590f, 210f, p); drawCircle(110f, 210f, 45f, p); drawCircle(480f, 210f, 45f, p) } }
        val car = MyCar("still", 600, 260, listOf(Spot(110f, 255f), Spot(480f, 255f)))
        CarStore(CarStore.dir(app)).add(car, picture)
        val words = ClipWords("Song", "Somebody", "102.3", "KJLH", "AIR")
        fun draw(c: MyCar, look: ClipLook): Pair<ClipScene, Bitmap> {
            val s = ClipScene(look, theme = c.ground, mine = c)
            val art = ClipArt(app, ClipStyle(s, UiPalette.GREEN), words)
            return s to ClipStill.draw(art, s.at(1f, FloatArray(SoundMotion.BARS), 0f), 1080, createBitmap(9, 16)).also { b -> art.release(); System.getenv("CLIP_PICTURES")?.let { d -> java.io.File(d, "own-${c.ground}-$look-${c.tilt}-${c.mirrored}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        }
        for (g in MyCar.GROUNDS) for (look in ClipLook.entries) {
            val (s, b) = draw(car.copy(ground = g, plate = MyCar.plate(600, 260)), look)
            val p = s.place!!
            fun at(x: Float, y: Float) = b[(p.x(x) * 10).toInt().coerceIn(0, 1079), (p.y(y) * 10).toInt()]
            // a line of the screen may lie on it
            assertTrue("$g $look the car", at(560f, 60f).let { Color.red(it) > 190 && Color.blue(it) > 190 && Color.green(it) < 40 })
            assertTrue("$g $look the plate", Color.green(at(300f - 50, 187f - 9)) > 200)
            assertTrue("$g $look it is free above", b[540, ((s.above - 0.8f) * 10).toInt()] != Color.MAGENTA)
        }
        val turned = draw(car.copy(tilt = 5f, mirrored = true, plate = MyCar.plate(600, 260)), ClipLook.COVER)
        assertNotNull(turned)
    }
}
