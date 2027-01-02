package app.smradio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/** On the displays of the player: a line with signs of another font is no higher than one without, so that nothing jumps with the song. */
internal val LocalEvenLines = staticCompositionLocalOf { false }

/** Takes the height of plain letters of this [style]; what is higher stands in the middle of it. */
@Composable
private fun Modifier.asHighAsLetters(style: TextStyle): Modifier {
    val measurer = rememberTextMeasurer()
    val letters = LocalTextStyle.current.merge(style)
    val plain = remember(measurer, letters, LocalDensity.current) { measurer.measure("Ag", letters, maxLines = 1).size.height }
    return layout { line, room ->
        val placed = line.measure(room.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val high = room.constrainHeight(plain)
        layout(placed.width, high) { placed.placeRelative(0, (high - placed.height) / 2) }
    }
}

/** Lets several [MarqueeText]s of one panel take turns: only the line whose [turn] it is moves. */
@Stable
class MarqueeSequence(private val size: Int) {
    var turn by mutableIntStateOf(0)
        private set

    /** The line has something to say at once. */
    fun take(slot: Int) { turn = slot }

    fun done(slot: Int) {
        if (turn == slot) turn = MarqueeTiming.nextTurn(slot, size)
    }
}

@Composable
fun rememberMarqueeSequence(size: Int): MarqueeSequence = remember(size) { MarqueeSequence(size) }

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
    /** lines sharing a sequence scroll one after another; [slot] is this line's place in it */
    sequence: MarqueeSequence? = null,
    slot: Int = 0,
    /** it does not wait for its turn the first time: an answer to a press */
    urgent: Boolean = false,
) {
    val density = LocalDensity.current
    var boxW by remember { mutableIntStateOf(0) }
    var textW by remember { mutableIntStateOf(0) }
    val offset = remember { Animatable(0f) }
    // a line that leaves the screen must not keep the turn, or the other lines would wait forever
    if (sequence != null) DisposableEffect(sequence, slot) { onDispose { sequence.done(slot) } }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(text, boxW, textW, sequence) {
        offset.snapTo(0f)
        if (urgent) sequence?.take(slot)
        val overflow = textW - boxW
        val fits = boxW == 0 || overflow <= 0
        if (fits && sequence == null) return@LaunchedEffect
        val pxPerSec = with(density) { speedDpPerSec.dp.toPx() }
        val forward = MarqueeTiming.forwardMs(overflow.toFloat(), pxPerSec)
        val back = MarqueeTiming.backMs(forward)
        while (true) {
            onScreen.awaitOnScreen()
            if (sequence != null) snapshotFlow { sequence.turn }.first { it == slot }
            if (fits) {
                delay(MarqueeTiming.SKIP_MS)
            } else {
                delay(MarqueeTiming.START_PAUSE_MS)
                offset.animateTo(-overflow.toFloat() - 4f, tween(forward.toInt(), easing = LinearEasing))
                delay(MarqueeTiming.END_PAUSE_MS)
                offset.animateTo(0f, tween(back.toInt(), easing = FastOutSlowInEasing))
            }
            sequence?.done(slot)
        }
    }
    val style = TextStyle(fontSize = fontSize, fontFamily = fontFamily, fontWeight = fontWeight)
    Box(modifier.then(if (LocalEvenLines.current) Modifier.asHighAsLetters(style) else Modifier).clipToBounds().onSizeChanged { boxW = it.width }) {
        SignText(
            text,
            color = color,
            style = style,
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
