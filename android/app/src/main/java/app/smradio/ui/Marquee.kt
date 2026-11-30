package app.smradio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * One line of text. If it fits it just stands; if it is longer than the space, it rests at the start, slides to the
 * end at a calm reading speed, glides back four times faster and repeats (timing in [MarqueeTiming]).
 */
@Composable
fun MarqueeText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    speedDpPerSec: Int = MarqueeTiming.SPEED_DP_PER_SEC,
) {
    val density = LocalDensity.current
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    val offset = remember { Animatable(0f) }
    LaunchedEffect(text, boxW, textW) {
        offset.snapTo(0f)
        val overflow = textW - boxW
        if (boxW == 0 || overflow <= 0) return@LaunchedEffect
        val pxPerSec = with(density) { speedDpPerSec.dp.toPx() }
        val forward = MarqueeTiming.forwardMs(overflow.toFloat(), pxPerSec)
        val back = MarqueeTiming.backMs(forward)
        while (true) {
            delay(MarqueeTiming.START_PAUSE_MS)
            offset.animateTo(-overflow.toFloat() - 4f, tween(forward.toInt(), easing = LinearEasing))
            delay(MarqueeTiming.END_PAUSE_MS)
            offset.animateTo(0f, tween(back.toInt(), easing = FastOutSlowInEasing))
        }
    }
    Box(modifier.clipToBounds().onSizeChanged { boxW = it.width }) {
        Text(
            text,
            color = color,
            fontSize = fontSize,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .onSizeChanged { textW = it.width }
                .offset { IntOffset(offset.value.roundToInt(), 0) },
        )
    }
}
