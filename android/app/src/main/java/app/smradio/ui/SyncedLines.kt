package app.smradio.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.lyrics.LineTracker
import app.smradio.lyrics.LrcLine

/**
 * The lines, the current one large and lit, its neighbours bright, the rest dim. [positionMs] null = no highlight.
 * A line keeps its height when it lights up (it grows without a new layout), and the text follows the song in one
 * movement of an exact length: otherwise it jerks down before it goes up.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SyncedLines(
    lines: List<LrcLine>,
    positionMs: Long?,
    now: Long,
    modifier: Modifier,
    /** translated text per line index, shown instead of the original */
    overrides: Map<Int, String>,
    /** lines whose paragraph is being translated */
    busy: Set<Int>,
    /** text without timing: blank lines are gaps, not "♪" */
    plain: Boolean,
    /** a long press on a line; null: none */
    onLineHold: ((Int) -> Unit)? = null,
    /** scroll to the current line (off on pause and while translating: the reader moves on his own) */
    follow: Boolean = true,
    /** room under the last line for the controls lying over the text */
    bottomPad: androidx.compose.ui.unit.Dp = 0.dp,
    /** where the current line is kept, a share of the height; null: under two lines of one row */
    focus: Float? = null,
    /** what the listener sets: the offset, the tapped line; a change of it may light an earlier line at once */
    timing: Any? = null,
    /** room on the left, a share of the width */
    indent: Float = 0f,
    /** bigger letters, the rows grow with them */
    zoom: Float = 1f,
    /**
     * how many lines before and after the current one are drawn; null: all. With no current line, and while the
     * reader moves on his own, all are.
     */
    around: Int? = null,
    onLineTap: (Int) -> Unit,
) {
    val lineSize = LINE_SIZE * zoom
    val lineHeight = LINE_HEIGHT * zoom
    val tracker = remember { LineTracker() }
    // the tracker keeps a memory: it moves only when the song, the position or the timing change,
    // not on every recomposition (a scroll, a touch, the clock)
    val current = remember(lines, positionMs, timing) { tracker.at(lines, positionMs, timing) }
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged) touchedAt = System.currentTimeMillis() }
    val following = follow && !dragged && now - touchedAt > PAUSE_AFTER_TOUCH_MS
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val startPad = maxWidth * indent
    // the lit line grows to the right: every line wraps where it would then, so that the rows stay the same
    val rowWidth = if (plain) maxWidth - startPad else (maxWidth - startPad) / LIT_SCALE
    val rowWidthPx = with(density) { rowWidth.roundToPx() }.coerceAtLeast(0)
    val focusPx = with(density) { (focus?.let { maxHeight * it } ?: (EDGE + (lineHeight.toDp() + LINE_GAP * 2) * 2)).roundToPx() }
    LaunchedEffect(current, following, focusPx) {
        if (!following || current < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == current }
        if (item != null) listState.animateScrollBy((item.offset - info.viewportStartOffset - focusPx).toFloat(), tween(FOLLOW_MS, easing = FastOutSlowInEasing))
        else listState.animateScrollToItem(current, with(density) { EDGE.roundToPx() } - focusPx)
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = startPad, top = EDGE, bottom = EDGE + bottomPad)) {
        itemsIndexed(lines) { i, line ->
            val near = current >= 0 && kotlin.math.abs(i - current) <= 2
            val translating = i in busy
            val translatedLine = overrides[i]
            // a translated paragraph spread over fewer lines leaves the rest empty
            if (translatedLine != null && translatedLine.isEmpty()) return@itemsIndexed
            Box(Modifier.fillMaxWidth()) {
            // a line being translated: a slow oscilloscope wave deep under it
            if (translating) TranslatingWave(Modifier.matchParentSize())
            val text = translatedLine ?: line.text.ifEmpty { if (plain) "" else "♪" }
            // bold letters are wider and may need one row more: its room is kept from the start
            val boldHeight = if (plain) 0.dp else remember(text, rowWidthPx, density, base, zoom) {
                val bold = base.merge(TextStyle(fontSize = lineSize, lineHeight = lineHeight, fontWeight = FontWeight.Bold))
                with(density) { measurer.measure(text, bold, constraints = Constraints(maxWidth = rowWidthPx)).size.height.toDp() }
            }
            // a line too far from the current one keeps its room, but is neither seen nor tapped
            val hidden = around != null && following && current >= 0 && kotlin.math.abs(i - current) > around
            val scale by animateFloatAsState(if (i == current) LIT_SCALE else 1f, tween(FOLLOW_MS), label = "lit-line")
            Text(
                text,
                color = when {
                    translatedLine != null -> if (i == current) Star else Sand
                    i == current -> Lit
                    near -> TextMain
                    current < 0 -> TextMain
                    else -> Muted
                },
                fontSize = lineSize,
                lineHeight = lineHeight,
                fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth()
                    .then(if (hidden) Modifier.alpha(0f).clearAndSetSemantics { } else Modifier.combinedClickable(onLongClick = onLineHold?.let { hold -> { hold(i) } }) { onLineTap(i) }).padding(vertical = if (plain && line.text.isEmpty()) 2.dp else LINE_GAP)
                    .wrapContentWidth(Alignment.Start).width(rowWidth).heightIn(min = boldHeight)
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0.5f) },
            )
            }
        }
    }
    }
}

/**
 * Three thin green sine waves, like a sound wave slowed down on an oscilloscope, drifting slowly under a line while
 * it is translated; soft (blurred where the system can) and faint, so the text stays readable on top.
 */
@Composable
private fun TranslatingWave(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "wave-phase")
    val breath by t.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "wave-breath")
    Canvas(modifier.blur(1.5.dp)) {
        val mid = size.height / 2
        val stroke = Stroke(width = 1.4.dp.toPx())
        val waves = listOf(Triple(0.22f, 1.0f, 0f), Triple(0.15f, 1.7f, 1.3f), Triple(0.10f, 2.6f, 2.4f))
        for ((k, w) in waves.withIndex()) {
            val (amp, cycles, shift) = w
            val path = Path()
            var x = 0f
            while (x <= size.width) {
                val a = (x / size.width) * cycles * 2 * Math.PI.toFloat() + phase * (1 + k * 0.35f) + shift
                val y = mid + kotlin.math.sin(a) * size.height * amp * breath
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 6f
            }
            drawPath(path, Lit.copy(alpha = 0.26f - k * 0.06f), style = stroke)
        }
    }
}

/** manual scrolling pauses following the song for this long */
private const val PAUSE_AFTER_TOUCH_MS = 5_000L

/** the way to the next line, shorter than most lines are sung */
private const val FOLLOW_MS = 350
private val LINE_SIZE = 17.sp
private val LINE_HEIGHT = 24.sp
private val LINE_GAP = 5.dp
private val EDGE = 8.dp

/** the lit line is as big as 21 sp */
private const val LIT_SCALE = 21f / 17f
