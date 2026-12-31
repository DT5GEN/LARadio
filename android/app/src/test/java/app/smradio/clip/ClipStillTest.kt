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

    private fun frame(scene: ClipScene, palette: UiPalette = UiPalette.GREEN, night: Boolean = false, words: ClipWords = this.words, bass: Float = 0f, second: Float = 0f, bars: FloatArray = this.bars, own: Bitmap? = null): Bitmap {
        val art = ClipArt(app, ClipStyle(scene, night, palette), words)
        return ClipStill.draw(art, scene.at(second, bars, bass), 1080, own).also { art.release(); keep(it, "${scene.look}-${palette.name}-$night-${scene.song}-$bass-${words.title.take(6).trim()}") }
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
        assertNotEquals(green.at(5f, 100.5f), frame(ClipScene(ClipLook.COVER), night = true).at(5f, 100.5f))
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
}
