package app.smradio.clip

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation

/** The lines of a song with letters that are read on a phone (D-257): the sung one big, of the colour of sand, the next ones dim. */
internal object SungText {
    /** units: 44 points of a video 1080 wide */
    const val LEAST = 4.4f
    private const val MOST = 5.6f
    private const val NEXT = 3.8f
    private const val GAP = 0.7f
    private const val STEP = 0.2f
    private val narrow = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    /** Into [area], from its top. */
    fun draw(c: Canvas, card: SungLines.Card, area: Area, face: Typeface, sung: Int, next: Int) {
        // while the voice is silent the next line stands where it will be when it is second
        var y = area.top
        val now = card.sung
        if (now != null) y += put(c, sungOf(now, area, face, sung), area, y) + GAP
        else y += MOST * 1.2f + GAP
        for ((i, text) in card.next.withIndex()) {
            val l = laid(text, face, NEXT, area.width, next, alpha = if (i == 0) 0xB0 else 0x70).let { if (it.lineCount == 1) it else laid(text, narrow, NEXT, area.width, next, alpha = if (i == 0) 0xB0 else 0x70, most = 2) }
            // half a line is worse than none
            if (y + l.height / ClipArt.SCALE > area.bottom) break
            y += put(c, l, area, y) + GAP
        }
    }

    /** All of it, whatever its length: on two lines, smaller, with narrow letters, on three, and only then smaller than is well read. */
    internal fun sungOf(text: String, area: Area, face: Typeface, color: Int): StaticLayout {
        fun StaticLayout.fits(lines: Int) = lineCount <= lines && height / ClipArt.SCALE <= area.height
        for ((f, lines) in listOf(face to 1, face to 2, narrow to 2, narrow to 3)) {
            var size = MOST
            while (size >= LEAST - 0.01f) {
                val l = laid(text, f, size, area.width, color)
                if (l.fits(lines)) return l
                size -= STEP
            }
        }
        var size = LEAST
        while (true) {
            val l = laid(text, narrow, size, area.width, color)
            if (l.fits(Int.MAX_VALUE) || size < 1f) return l
            size -= STEP
        }
    }

    private fun laid(text: String, face: Typeface, size: Float, width: Float, color: Int, alpha: Int = 0xFF, most: Int = Int.MAX_VALUE): StaticLayout {
        // letters are laid out in points: tiny sizes are rounded by the system
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size * ClipArt.SCALE; this.color = color; this.alpha = alpha }
        return StaticLayout.Builder.obtain(text, 0, text.length, p, (width * ClipArt.SCALE).toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED).setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).build()
    }

    /** Returns how high it is. */
    private fun put(c: Canvas, l: StaticLayout, area: Area, y: Float): Float {
        c.withTranslation(area.left, y) { withSave { scale(1 / ClipArt.SCALE, 1 / ClipArt.SCALE); l.draw(this) } }
        return l.height / ClipArt.SCALE
    }
}
