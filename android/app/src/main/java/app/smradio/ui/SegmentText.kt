package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.smradio.R
import kotlin.math.roundToInt

/** The segment display style chosen in the settings ([SegmentStyle]); provided by RadioActivity. */
val LocalSegments = compositionLocalOf { SegmentStyle.OFF }

/** DSEG7 Classic Bold by keshikan (SIL Open Font License 1.1, assets/licenses/DSEG-LICENSE.txt) */
internal val Dseg7 = FontFamily(Font(R.font.dseg7_classic_bold))

/** The green light under the digits: a part of the digits, the same whatever the effect of the screen is. */
private fun lightUnder() = phosphor()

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
        // Meant so, not to be "put right": the unlit text has the line height of the theme and the green light, the lit one
        // has not. That is why it stands lower, and the digits look lit from below in green.
        Text(SegmentStyle.ghost(text), color = color.copy(alpha = light.ghost), fontFamily = Dseg7, fontSize = size, maxLines = 1, style = LocalTextStyle.current.copy(shadow = lightUnder()))
        Text(
            SegmentStyle.digits(text), color = color, fontFamily = Dseg7, fontSize = size, maxLines = 1,
            style = TextStyle(shadow = Shadow(color.copy(alpha = light.glow), Offset.Zero, 10f)),
        )
    }
}

/**
 * The look of [SegmentNumber] where the place of the digits is exact: the top line, the drums, the alarm. The lit digits
 * (one em high) fill the box from top to bottom; the unlit ones, with the green light, hang under them by
 * [under] of their height, out of the box.
 */
@Composable
internal fun Segments(text: String, size: TextUnit, color: Color, light: SegmentStyle.Light, modifier: Modifier = Modifier, under: Float = SegmentStyle.UNDER) = Box(modifier) {
    val exact = TextStyle(
        fontFamily = Dseg7, fontSize = size, lineHeight = size, platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    if (light.ghost > 0) Text(
        SegmentStyle.ghost(text), style = LocalTextStyle.current.merge(exact).copy(color = color.copy(alpha = light.ghost), shadow = lightUnder()), maxLines = 1, softWrap = false,
        modifier = Modifier.matchParentSize().wrapContentSize(Alignment.TopStart, unbounded = true).offset { IntOffset(0, (size.toPx() * under).roundToInt()) }.clearAndSetSemantics {},
    )
    val glow = if (light.glow > 0) Shadow(color.copy(alpha = light.glow), Offset.Zero, 10f) else null
    Text(SegmentStyle.digits(text), style = exact.copy(color = color, shadow = glow, letterSpacing = 0.sp), maxLines = 1, softWrap = false)
}
