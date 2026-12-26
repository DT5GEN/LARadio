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
 * lock-screen player from it. The layout follows the Samsung player (see [render]): a wide card crops the square to
 * its middle band and lays the title and the buttons over it. A still picture: the system does not let a cover change many times a second.
 */
object RetroArtwork {
    const val SCHEME = "smradio-art"
    private const val SIZE = 512

    /** The cover address of a station; the palette is part of it, so a new colour draws a new cover. */
    fun uriOf(stationId: String, palette: UiPalette): Uri = "$SCHEME://station/${Uri.encode(stationId)}?p=${palette.name}".toUri()

    /** ...and of a saved recording: the station it was recorded from gives its frequency, when it is known. */
    fun uriOfRecording(stationId: String?, palette: UiPalette): Uri = "$SCHEME://$RECORDING/${Uri.encode(stationId.orEmpty())}?p=${palette.name}".toUri()

    private const val RECORDING = "recording"

    fun isRecording(uri: Uri): Boolean = uri.host == RECORDING

    /** When the cover cannot be drawn: a plain plate in the colours of the interface, so the system does not paint its own. */
    fun plain(palette: UiPalette): Bitmap = createBitmap(SIZE, SIZE).apply {
        eraseColor(palette.bg.toInt())
        val p = Paint().apply { color = palette.dim.toInt() }
        for (y in 0 until SIZE step 4) Canvas(this).drawRect(0f, y.toFloat(), SIZE.toFloat(), y + 1f, p)
    }

    /** 75 % of a colour: the bars lie under the system's white title */
    private fun dimmed(color: Int): Int {
        val r = (color shr 16 and 0xFF) * 3 / 4; val g = (color shr 8 and 0xFF) * 3 / 4; val b = (color and 0xFF) * 3 / 4
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun render(context: Context, station: Station?, palette: UiPalette, layout: ArtworkLayout = ArtworkLayout.of(android.os.Build.MANUFACTURER), recorded: Boolean = false): Bitmap {
        val bmp = createBitmap(SIZE, SIZE)
        val c = Canvas(bmp)
        val bg = palette.bg.toInt(); val lit = palette.lit.toInt(); val dim = palette.dim.toInt()
        val sand = palette.sand.toInt(); val hot = palette.hot.toInt(); val line = palette.line.toInt()
        c.drawColor(bg)
        val text = if (recorded) ArtworkText.ofRecording(station?.frequency, context.getString(R.string.cover_recording)) else ArtworkText.of(station?.frequency)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Where things sit depends on the phone maker's player ([ArtworkLayout]): on Samsung the bars lie behind
        // the title (a little dimmer, the white text stays readable) and the bottom is left to the buttons; on stock
        // Android everything goes to the top band, clear of the big play button.
        val count = 12; val segs = 8
        val bx0 = layout.barsLeft; val bx1 = layout.barsRight; val by0 = layout.barsTop; val by1 = layout.barsBottom
        val bw = (bx1 - bx0) / count; val sh = (by1 - by0) / segs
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
                p.color = if (on) dimmed(color) else dim
                if (on) p.setShadowLayer(6f, 0f, 0f, color) else p.clearShadowLayer()
                val x = bx0 + i * bw + 1.5f; val y = by1 - (s + 1) * sh + 1.5f
                c.drawRect(RectF(x, y, x + bw - 3, y + sh - 3), p)
            }
        }
        p.clearShadowLayer()
        // the frequency in segment digits, unlit "8"s behind, the band small beside it; a word for an internet station and for a recording
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val right = layout.digitsRight; val left = layout.digitsLeft; val base = layout.digitsBase
        p.textAlign = Paint.Align.RIGHT
        val digits = text.digits
        val shownWidth: Float
        if (digits != null) {
            p.typeface = try { ResourcesCompat.getFont(context, R.font.dseg7_classic_bold) } catch (_: Exception) { null } ?: mono
            p.textSize = layout.digitsMaxSize
            while (p.textSize > 24f && p.measureText(digits) > right - left - 30) p.textSize -= 2f
            shownWidth = p.measureText(digits)
            val ghost = digits.map { if (it == '.') '.' else '8' }.joinToString("")
            p.color = dim
            c.drawText(ghost, right, base, p)
            p.color = lit; p.setShadowLayer(12f, 0f, 0f, lit)
            c.drawText(digits, right, base, p)
        } else {
            p.typeface = mono; p.textSize = layout.digitsMaxSize * 0.85f; p.color = lit; p.setShadowLayer(12f, 0f, 0f, lit)
            while (p.textSize > 24f && p.measureText(text.word) > right - left - 30) p.textSize -= 2f
            c.drawText(text.word, right, base, p)
            shownWidth = p.measureText(text.word)
        }
        p.typeface = mono; p.textSize = 17f; p.color = sand; p.setShadowLayer(6f, 0f, 0f, sand)
        c.drawText(text.band, right - shownWidth - 8, base, p)
        p.clearShadowLayer()
        // a dotted pixel frame around the button row (Samsung: the row is at the bottom, its place is known)
        if (layout.buttonFrame) {
            p.color = line
            var x = 48f
            while (x <= 462f) { c.drawRect(x, 298f, x + 3, 301f, p); c.drawRect(x, 354f, x + 3, 357f, p); x += 8f }
            var yy = 298f
            while (yy <= 354f) { c.drawRect(48f, yy, 51f, yy + 3, p); c.drawRect(462f, yy, 465f, yy + 3, p); yy += 8f }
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
 * goes to the standard loader.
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
                RetroArtwork.render(context, station(id), palette, recorded = RetroArtwork.isRecording(uri))
            } catch (e: Throwable) {
                DebugLog.w("Service", "обложка не нарисовалась, простая плашка: $id · ${e.message}")
                RetroArtwork.plain(palette)
            }
        }
    }
}
