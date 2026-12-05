package app.smradio.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.media3.common.util.BitmapLoader
import app.smradio.R
import app.smradio.data.Station
import app.smradio.debug.DebugLog
import app.smradio.ui.UiPalette
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

/**
 * The player's cover in the style of the app (D-143): the equaliser bars, the frequency in segment digits with
 * unlit "8"s behind, "ON AIR", scan lines, in the colours of the interface. The system paints the notification and
 * lock-screen player from it. Everything that matters sits in the middle band, because a wide player crops the top
 * and bottom of a square cover. A still picture: the system does not let a cover change many times a second.
 */
object RetroArtwork {
    const val SCHEME = "smradio-art"
    private const val SIZE = 512

    /** The cover address of a station; the palette is part of it, so a new colour draws a new cover. */
    fun uriOf(stationId: String, palette: UiPalette): Uri = "$SCHEME://station/${Uri.encode(stationId)}?p=${palette.name}".toUri()

    fun render(context: Context, station: Station?, palette: UiPalette): Bitmap {
        val bmp = createBitmap(SIZE, SIZE)
        val c = Canvas(bmp)
        val bg = palette.bg.toInt(); val lit = palette.lit.toInt(); val dim = palette.dim.toInt()
        val sand = palette.sand.toInt(); val hot = palette.hot.toInt(); val line = palette.line.toInt()
        c.drawColor(bg)
        val text = ArtworkText.of(station?.frequency)
        val y0 = 168f; val y1 = 344f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // two rules framing the band
        p.color = line; p.strokeWidth = 2f
        c.drawLine(24f, y0 - 14, SIZE - 24f, y0 - 14, p)
        c.drawLine(24f, y1 + 14, SIZE - 24f, y1 + 14, p)
        // the bars, left: lit up to the level, the peak one segment above, the top segments amber and yellow
        val count = 12; val segs = 9; val bx0 = 32f; val bx1 = 232f
        val bw = (bx1 - bx0) / count; val sh = (y1 - y0) / segs
        val levels = ArtworkText.bars(station?.id ?: "", count, segs)
        for (i in 0 until count) {
            val level = levels[i]
            for (s in 0 until segs) {
                val color = when {
                    s >= segs - 1 -> hot
                    s >= segs - 3 -> sand
                    else -> lit
                }
                val on = s < level || s == (level + 1).coerceAtMost(segs - 1)
                p.color = if (on) color else dim
                if (on) p.setShadowLayer(8f, 0f, 0f, color) else p.clearShadowLayer()
                val x = bx0 + i * bw + 2; val y = y1 - (s + 1) * sh + 2
                c.drawRect(RectF(x, y, x + bw - 4, y + sh - 4), p)
            }
        }
        p.clearShadowLayer()
        // ON AIR lamp and the band, right
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        p.typeface = mono; p.textSize = 26f; p.textAlign = Paint.Align.LEFT
        p.color = lit; p.setShadowLayer(10f, 0f, 0f, lit)
        c.drawCircle(271f, y0 + 13, 9f, p)
        c.drawText("ON AIR", 290f, y0 + 22, p)
        p.color = sand; p.setShadowLayer(8f, 0f, 0f, sand); p.textAlign = Paint.Align.RIGHT
        c.drawText(text.band, SIZE - 30f, y0 + 22, p)
        // the frequency in segment digits, unlit "8"s behind; "LIVE" for an internet station
        val right = SIZE - 30f; val left = 250f
        val digits = text.digits
        if (digits != null) {
            p.typeface = try { ResourcesCompat.getFont(context, R.font.dseg7_classic_bold) } catch (_: Exception) { null } ?: mono
            p.textSize = 96f
            while (p.textSize > 40f && p.measureText(digits) > right - left) p.textSize -= 4f
            val ghost = digits.map { if (it == '.') '.' else '8' }.joinToString("")
            p.clearShadowLayer(); p.color = dim
            c.drawText(ghost, right, y1, p)
            p.color = lit; p.setShadowLayer(14f, 0f, 0f, lit)
            c.drawText(digits, right, y1, p)
        } else {
            p.typeface = mono; p.textSize = 76f; p.color = lit; p.setShadowLayer(14f, 0f, 0f, lit)
            c.drawText("LIVE", right, y1 - 6, p)
        }
        // scan lines over everything
        val scan = Paint().apply { color = 0x46000000 }
        var y = 0f
        while (y < SIZE) { c.drawRect(0f, y, SIZE.toFloat(), y + 1, scan); y += 4f }
        return bmp
    }
}

/**
 * The session's bitmap loader: our covers ([RetroArtwork.SCHEME]) are drawn on a background thread, anything else
 * (a recording's art, if it ever has one) goes to the standard loader.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RetroArtworkLoader(
    private val context: Context,
    private val base: BitmapLoader,
    private val station: (String) -> Station?,
) : BitmapLoader {
    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String): Boolean = base.supportsMimeType(mimeType)
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = base.decodeBitmap(data)
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (uri.scheme != RetroArtwork.SCHEME) return base.loadBitmap(uri)
        return executor.submit<Bitmap> {
            val id = uri.lastPathSegment.orEmpty()
            val palette = UiPalette.of(uri.getQueryParameter("p"))
            try {
                RetroArtwork.render(context, station(id), palette)
            } catch (e: Exception) {
                DebugLog.w("Service", "обложка не нарисовалась: $id · ${e.message}")
                throw e
            }
        }
    }
}
