package app.smradio.ui

import androidx.core.graphics.scale
import androidx.core.graphics.createBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The pictures of the glass: the matte ice and fog (coarse), the crystals (half the screen resolution), their glow. */
class GlassPicture(val haze: androidx.compose.ui.graphics.ImageBitmap, val lines: androidx.compose.ui.graphics.ImageBitmap, val glow: androidx.compose.ui.graphics.ImageBitmap)

/** the colour of the ice: white with a breath of the phosphor green */
internal const val ICE = 0xFFE1FFEB.toInt()

/**
 * Draws the glass once: a coarse grid of matte ice (thick at the edges, fading smoothly) and fog, then the crystals
 * of [app.smradio.weather.FrostCrystals] as thin anti-aliased lines, then a soft copy of them (scaled down and up
 * again — a cheap blur) for the green glow of the screen shining through the ice.
 * [scale]: pixels of the picture per dp (the frost is laid out in dp, so it looks the same on any screen).
 * [live]: running drops are drawn over the picture ([LiveGlass]), it has none of its own.
 */
fun renderGlass(w: Int, h: Int, frost: Float, fog: Float, style: app.smradio.weather.FrostStyle, scale: Float, live: Boolean = false): GlassPicture {
    val wDp = w / scale
    val hDp = h / scale
    val cell = 4
    val cols = w / cell + 1
    val rows = h / cell + 1
    val px = IntArray(cols * rows)
    val drops = if (fog > 0.01f) app.smradio.weather.FogDrops.layout(wDp, hDp, fog, seed = 7, still = !live) else null
    for (j in 0 until rows) for (i in 0 until cols) {
        val x = i * cell.toFloat()
        val y = j * cell.toFloat()
        val grain = ((i * 73856093) xor (j * 19349663)).let { ((it ushr 8) and 0xFFFF) / 65535f }
        val ice = app.smradio.weather.FrostCrystals.haze(x / scale, y / scale, wDp, hDp, frost, style, grain)
        // the trails of running drops are clear of the mist
        val mist = if (drops != null) app.smradio.weather.FrostPattern.alpha(x / 2f, y / 2f, w / 2f, h / 2f, 0f, fog) * (1 - drops.clearAt(x / scale, y / scale)) else 0f
        val a = (ice + mist * (1 - ice)).coerceIn(0f, app.smradio.weather.FrostPattern.MAX_ALPHA)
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
    if (drops != null) drawDrops(canvas, drops, scale, fog)
    val glow = lines.scale((w / 6).coerceAtLeast(1), (h / 6).coerceAtLeast(1))
    return GlassPicture(haze.asImageBitmap(), lines.asImageBitmap(), glow.asImageBitmap())
}

/**
 * Drops on a fogged glass: a tiny droplet is a dot; a bigger one is a little lens — faint body, brighter rim and a
 * highlight at the top left. The trails of running drops get a thin wet shine along both edges.
 */
private fun drawDrops(canvas: android.graphics.Canvas, layout: app.smradio.weather.FogDrops.Layout, scale: Float, fog: Float) {
    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ICE }
    val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = ICE
        style = android.graphics.Paint.Style.STROKE
    }
    val strength = (0.6f + 0.4f * fog).coerceAtMost(1f)
    for (t in layout.trickles) {
        rim.strokeWidth = (0.35f * scale).coerceAtLeast(0.5f)
        rim.alpha = (0.28f * strength * 255).toInt()
        for (side in intArrayOf(-1, 1)) {
            val path = android.graphics.Path()
            var y = t.y0
            path.moveTo((t.xAt(y) + side * t.halfWidth(y)) * scale, y * scale)
            while (y < t.y1) {
                y = minOf(t.y1, y + 3f)
                path.lineTo((t.xAt(y) + side * t.halfWidth(y)) * scale, y * scale)
            }
            canvas.drawPath(path, rim)
        }
    }
    for (d in layout.drops) {
        val cx = d.x * scale
        val cy = d.y * scale
        val r = d.r * scale
        if (d.r < 0.8f) {
            fill.alpha = (0.4f * strength * 255).toInt()
            canvas.drawCircle(cx, cy, r.coerceAtLeast(0.5f), fill)
            continue
        }
        fill.alpha = (0.14f * strength * 255).toInt()
        canvas.drawCircle(cx, cy, r, fill)
        rim.strokeWidth = (r * 0.18f).coerceAtLeast(0.5f)
        rim.alpha = (0.45f * strength * 255).toInt()
        canvas.drawCircle(cx, cy, r, rim)
        fill.alpha = (0.9f * strength * 255).toInt()
        canvas.drawCircle(cx - r * 0.38f, cy - r * 0.38f, r * 0.28f, fill)
    }
}
