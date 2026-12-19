package app.smradio.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.LyricsSync

/** The lines, the current one large and lit, its neighbours bright, the rest dim. [positionMs] null = no highlight. */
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
    /** room over the first line for the controls lying over the text; the followed line does not count it */
    topPad: androidx.compose.ui.unit.Dp = 0.dp,
    /** room on the left, a share of the width */
    indent: Float = 0f,
    onLineTap: (Int) -> Unit,
) {
    val current = positionMs?.let { LyricsSync.indexAt(lines, it) } ?: -1
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged) touchedAt = System.currentTimeMillis() }
    val following = follow && !dragged && now - touchedAt > PAUSE_AFTER_TOUCH_MS
    val topPadPx = with(LocalDensity.current) { topPad.roundToPx() }
    LaunchedEffect(current, following) {
        // keep two lines of context above the current one
        if (following && current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0), topPadPx)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = maxWidth * indent, top = 8.dp + topPad, bottom = 8.dp + bottomPad)) {
        itemsIndexed(lines) { i, line ->
            val near = current >= 0 && kotlin.math.abs(i - current) <= 2
            val translating = i in busy
            val translatedLine = overrides[i]
            // a translated paragraph spread over fewer lines leaves the rest empty
            if (translatedLine != null && translatedLine.isEmpty()) return@itemsIndexed
            Box(Modifier.fillMaxWidth()) {
            // a line being translated: a slow oscilloscope wave deep under it
            if (translating) TranslatingWave(Modifier.matchParentSize())
            Text(
                translatedLine ?: line.text.ifEmpty { if (plain) "" else "♪" },
                color = when {
                    translatedLine != null -> if (i == current) Star else Sand
                    i == current -> Lit
                    near -> TextMain
                    current < 0 -> TextMain
                    else -> Muted
                },
                fontSize = if (i == current) 21.sp else 17.sp,
                lineHeight = if (i == current) 28.sp else 24.sp,
                fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.fillMaxWidth()
                    .combinedClickable(onLongClick = onLineHold?.let { hold -> { hold(i) } }) { onLineTap(i) }.padding(vertical = if (plain && line.text.isEmpty()) 2.dp else 5.dp),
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
