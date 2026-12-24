package app.smradio.weather

/**
 * The water lies on the glass of the phone, and the screen turns over it. Places on the glass are in dp from the upper
 * left corner of the phone held in its natural way ([w]×[h]); [rotation] is how the screen is turned then (0..3, as
 * `Display.getRotation` says). The axes of the sensors are those of the glass too ([Tilt]).
 */
class GlassTurn(val rotation: Int, val w: Float, val h: Float) {
    private val side = rotation % 2 != 0
    val screenW = if (side) h else w
    val screenH = if (side) w else h

    fun screenX(x: Float, y: Float) = when (rotation) { 1 -> y; 2 -> w - x; 3 -> h - y; else -> x }
    fun screenY(x: Float, y: Float) = when (rotation) { 1 -> w - x; 2 -> h - y; 3 -> x; else -> y }
    fun glassX(sx: Float, sy: Float) = when (rotation) { 1 -> w - sy; 2 -> w - sx; 3 -> sy; else -> sx }
    fun glassY(sx: Float, sy: Float) = when (rotation) { 1 -> sx; 2 -> h - sy; 3 -> h - sx; else -> sy }

    /** a direction on the glass as it is seen on the screen */
    fun screenDx(dx: Float, dy: Float) = when (rotation) { 1 -> dy; 2 -> -dx; 3 -> -dy; else -> dx }
    fun screenDy(dx: Float, dy: Float) = when (rotation) { 1 -> -dx; 2 -> -dy; 3 -> dx; else -> dy }

    /** by how much what lies on the glass is turned on the screen, clockwise */
    val degrees = -90f * rotation

    /** down the screen, on the glass: for a phone without a sensor */
    val downX = when (rotation) { 1 -> -1f; 3 -> 1f; else -> 0f }
    val downY = when (rotation) { 0 -> 1f; 2 -> -1f; else -> 0f }

    companion object {
        fun of(rotation: Int, screenW: Float, screenH: Float) =
            if (rotation % 2 != 0) GlassTurn(rotation, screenH, screenW) else GlassTurn(rotation, screenW, screenH)
    }
}

/** The part of gravity along the glass, 1 when the phone stands upright, from what the sensor says (m/s², it points up). */
object Tilt {
    private const val G = 9.81f
    fun x(ax: Float) = -ax / G
    fun y(ay: Float) = ay / G
}
