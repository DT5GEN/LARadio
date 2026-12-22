package app.smradio.ui

import androidx.core.graphics.scale
import androidx.core.graphics.createBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The pictures of the frost: the matte ice (coarse), the crystals (half the screen resolution), their glow. */
class GlassPicture(val haze: androidx.compose.ui.graphics.ImageBitmap, val lines: androidx.compose.ui.graphics.ImageBitmap, val glow: androidx.compose.ui.graphics.ImageBitmap)

/** the colour of the ice: white with a breath of the phosphor green */
internal const val ICE = 0xFFE1FFEB.toInt()

/**
 * Draws the frost once: a coarse grid of matte ice (thick at the edges, fading smoothly), then the crystals
 * of [app.smradio.weather.FrostCrystals] as thin anti-aliased lines, then a soft copy of them (scaled down and up
 * again — a cheap blur) for the green glow of the screen shining through the ice.
 * [scale]: pixels of the picture per dp (the frost is laid out in dp, so it looks the same on any screen).
 * The mist is not here: see [drawMist].
 */
fun renderGlass(w: Int, h: Int, frost: Float, style: app.smradio.weather.FrostStyle, scale: Float): GlassPicture {
    val wDp = w / scale
    val hDp = h / scale
    val cell = 4
    val cols = w / cell + 1
    val rows = h / cell + 1
    val px = IntArray(cols * rows)
    for (j in 0 until rows) for (i in 0 until cols) {
        val x = i * cell.toFloat()
        val y = j * cell.toFloat()
        val grain = ((i * 73856093) xor (j * 19349663)).let { ((it ushr 8) and 0xFFFF) / 65535f }
        val ice = app.smradio.weather.FrostCrystals.haze(x / scale, y / scale, wDp, hDp, frost, style, grain)
        val a = ice.coerceIn(0f, app.smradio.weather.FrostCrystals.MAX_ALPHA)
        px[j * cols + i] = ((a * 255).toInt() shl 24) or (ICE and 0xFFFFFF)
    }
    val haze = android.graphics.Bitmap.createBitmap(px, cols, rows, android.graphics.Bitmap.Config.ARGB_8888)
    val lines = createBitmap(w, h)
    val canvas = android.graphics.Canvas(lines)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = ICE
        // "this.": the function has a parameter called style too
        this.style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    app.smradio.weather.FrostCrystals.generate(wDp, hDp, frost, style, seed = 7) { x0, y0, x1, y1, a, kind ->
        paint.strokeWidth = (app.smradio.weather.FrostCrystals.width(kind) * scale).coerceAtLeast(0.5f)
        paint.alpha = (a * 0.95f * 255).toInt().coerceIn(0, 235)
        canvas.drawLine(x0 * scale, y0 * scale, x1 * scale, y1 * scale, paint)
    }
    val glow = lines.scale((w / 6).coerceAtLeast(1), (h / 6).coerceAtLeast(1))
    return GlassPicture(haze.asImageBitmap(), lines.asImageBitmap(), glow.asImageBitmap())
}
