package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import app.smradio.R

/** The segment display style chosen in the hidden menu ([SegmentStyle]); provided by RadioActivity. */
val LocalSegments = compositionLocalOf { SegmentStyle.OFF }

/** DSEG7 Classic Bold by keshikan (SIL Open Font License 1.1, assets/licenses/DSEG-LICENSE.txt) */
internal val Dseg7 = FontFamily(Font(R.font.dseg7_classic_bold))

/**
 * [text] on the segment display — the unlit "8"s faintly behind, the lit segments glowing — when the style is on
 * and the text is a number; otherwise [fallback] (the usual text).
 */
@Composable
fun SegmentNumber(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    /** a big display: dimmer unlit segments and glow */
    big: Boolean = false,
    fallback: @Composable () -> Unit,
) {
    val style = LocalSegments.current
    if (style == SegmentStyle.OFF || !SegmentStyle.fits(text)) {
        fallback()
        return
    }
    val color = Color(style.argb)
    val light = SegmentStyle.light(big)
    Box(modifier) {
        Text(SegmentStyle.ghost(text), color = color.copy(alpha = light.ghost), fontFamily = Dseg7, fontSize = size, maxLines = 1)
        Text(
            SegmentStyle.digits(text), color = color, fontFamily = Dseg7, fontSize = size, maxLines = 1,
            style = TextStyle(shadow = Shadow(color.copy(alpha = light.glow), Offset.Zero, 10f)),
        )
    }
}
