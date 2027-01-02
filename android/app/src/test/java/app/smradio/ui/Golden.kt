package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.File
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max

/**
 * Pictures of the screens as they were: what is not meant to change does not change by a point. A picture that is not kept
 * yet is written into src/test/snapshots, and the test fails once; the other one of a difference goes to build/snapshots.
 */
internal object Golden {
    private val kept = File("src/test/snapshots")
    private val seen = File("build/snapshots")

    /** Null: the same as it was. [skip]: what is meant to be another one, left, top, right, bottom. */
    fun differs(name: String, image: ImageBitmap, skip: List<IntArray> = emptyList()): String? {
        check(TimeZone.getDefault().id == SameZone.ID) { "the kept pictures have the time of ${SameZone.ID}: the test needs the rule SameZone" }
        val now = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val file = File(kept, "$name.png")
        if (!file.exists()) { write(file, now); return "$name: kept for the first time, run it again" }
        val was = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPremultiplied = true })
        if (was.width != now.width || was.height != now.height) { write(File(seen, "$name.png"), now); return "$name: ${was.width} x ${was.height} became ${now.width} x ${now.height}" }
        val w = was.width
        val a = IntArray(w * was.height).also { was.getPixels(it, 0, w, 0, 0, w, was.height) }
        val b = IntArray(w * was.height).also { now.getPixels(it, 0, w, 0, 0, w, was.height) }
        var count = 0; var left = w; var top = was.height; var right = 0; var bottom = 0
        for (i in a.indices) if (a[i] != b[i] && apart(a[i], b[i]) > NEAR) {
            val x = i % w; val y = i / w
            if (skip.any { x >= it[0] && y >= it[1] && x < it[2] && y < it[3] }) continue
            count++; left = minOf(left, x); top = minOf(top, y); right = max(right, x); bottom = max(bottom, y)
        }
        if (count == 0) return null
        write(File(seen, "$name.png"), now)
        return "$name: $count points are others, from $left, $top to $right, $bottom"
    }

    private fun apart(a: Int, b: Int) = (0..3).maxOf { abs((a ushr it * 8 and 0xFF) - (b ushr it * 8 and 0xFF)) }
    private fun write(to: File, what: Bitmap) { to.parentFile!!.mkdirs(); to.outputStream().use { what.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** the edges of letters are rounded a little differently by the processors */
    private const val NEAR = 6
}
