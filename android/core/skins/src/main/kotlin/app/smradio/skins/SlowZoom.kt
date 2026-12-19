package app.smradio.skins

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos

/** Where the camera is over a photo: enlarged by [scale], moved by [dx], [dy] in fractions of the frame. */
data class Zoom(val scale: Float, val dx: Float, val dy: Float)

/** A slow move into an open photo and back (the Ken Burns effect), towards a corner that depends on the photo. */
object SlowZoom {
    const val MAX_SCALE = 1.2f
    /** there and back; one way is 12 seconds */
    const val LOOP_MS = 24_000

    /** [phase] 0..1 of the loop; the photo always covers its frame. */
    fun at(phase: Float, seed: Long): Zoom {
        val way = ((1 - cos(2 * PI * phase)) / 2).toFloat()
        val scale = 1f + (MAX_SCALE - 1f) * way
        val r = Random(seed)
        val margin = (scale - 1f) / 2
        return Zoom(scale, margin * (r.nextFloat() * 2 - 1), margin * (r.nextFloat() * 2 - 1))
    }
}
