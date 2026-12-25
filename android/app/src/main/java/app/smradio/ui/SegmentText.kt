package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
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
    Segments(text, size, Color(style.argb), SegmentStyle.light(big), modifier)
}

/**
 * The lit segments over the unlit ones. Both have the same style but for the colour and the glow, and nothing of it is
 * taken from the theme: with its line height only one of the two would move, with its glow the unlit ones would shine
 * green. The digits of the font are one em high and stand on its baseline, so they fill the box from top to bottom.
 */
@Composable
internal fun Segments(text: String, size: TextUnit, color: Color, light: SegmentStyle.Light, modifier: Modifier = Modifier) = Box(modifier) {
    val style = TextStyle(
        fontFamily = Dseg7, fontSize = size, lineHeight = size, letterSpacing = 0.sp, platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    Text(SegmentStyle.ghost(text), style = style.copy(color = color.copy(alpha = light.ghost)), maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {})
    val glow = if (light.glow > 0) Shadow(color.copy(alpha = light.glow), Offset.Zero, 10f) else null
    Text(SegmentStyle.digits(text), style = style.copy(color = color, shadow = glow), maxLines = 1, softWrap = false)
}
