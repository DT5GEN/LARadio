package app.smradio.clip

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import app.smradio.ui.UiPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32
import kotlin.math.abs

/**
 * The five looks that were there before the cars stay as they were (D-259). What is kept of a frame is the middle colour
 * of its pieces, four units each: another system draws letters a little differently. With CLIP_BEFORE set to a folder
 * the frames are written there with their exact sums, to compare two versions on one computer point by point.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ClipBeforeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val bars = FloatArray(SoundMotion.BARS) { ((it * 7) % 10) / 9f }

    private fun pieces(b: Bitmap): List<Int> {
        val all = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return (0 until b.height / PIECE).flatMap { row ->
            (0 until b.width / PIECE).map { column ->
                var red = 0; var green = 0; var blue = 0
                for (y in 0 until PIECE) for (x in 0 until PIECE) all[(row * PIECE + y) * b.width + column * PIECE + x].let { red += Color.red(it); green += Color.green(it); blue += Color.blue(it) }
                val n = PIECE * PIECE
                (red / n shl 16) or (green / n shl 8) or blue / n
            }
        }
    }

    @Test fun `the five looks of before are the same in all three frames`() {
        val folder = System.getenv("CLIP_BEFORE")?.let(::File)
        val kept = javaClass.getResource("/clip/before.txt")?.readText()?.lines()?.filter { it.isNotBlank() }?.associate { it.substringBefore(' ') to it.substringAfter(' ').chunked(6).map { c -> c.toInt(16) } }.orEmpty()
        val own = createBitmap(90, 160).apply { eraseColor(Color.GRAY) }
        val now = StringBuilder(); val sums = StringBuilder()
        for (theme in listOf(ClipTheme.SUNSET, ClipTheme.NIGHT, ClipTheme.PIER, ClipTheme.DISCO, ClipTheme.SNOW)) for (look in ClipLook.entries) {
            val scene = ClipScene(look, theme = theme)
            val art = ClipArt(app, ClipStyle(scene, UiPalette.GREEN), ClipWords("Song", "Somebody", "102.3 FM", "KJLH", "AIR"))
            val b = ClipStill.draw(art, scene.at(1.9f, bars, 0.6f), 1080, own)
            art.release()
            val name = "$theme-$look"
            val seen = pieces(b)
            now.append(name).append(' ').append(seen.joinToString("") { "%06x".format(it) }).append('\n')
            if (folder != null) sums.append(name).append(' ').append(CRC32().apply { val room = ByteBuffer.allocate(b.byteCount); b.copyPixelsToBuffer(room); update(room.array()) }.value).append('\n')
            if (folder == null) {
                val before = kept.getValue(name)
                assertEquals(before.size, seen.size)
                for ((i, was) in before.withIndex()) for (shift in listOf(16, 8, 0)) assertTrue("$name, piece $i: ${"%06x".format(was)} became ${"%06x".format(seen[i])}", abs((was shr shift and 0xFF) - (seen[i] shr shift and 0xFF)) <= NEAR)
            }
        }
        if (folder != null) { File(folder, "before.txt").writeText(now.toString()); File(folder, "sums.txt").writeText(sums.toString()) }
    }

    private companion object {
        const val PIECE = 40
        const val NEAR = 6
    }
}
