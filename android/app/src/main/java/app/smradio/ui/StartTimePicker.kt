package app.smradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val ROW = 48.dp
/** the hours and minutes drums: wide enough for two big DSEG7 digits, close to each other (user 06.12) */
private val DIGITS_DRUM = 76.dp
private val DIGITS_SIZE = 33.sp
private const val DAYS_AHEAD = 60

/**
 * The start of a scheduled recording on three counter drums — day, hours, minutes (D-152, instead of the system
 * clock dial that did not match the app): turn a drum with a finger, it snaps to a row; the middle row is the choice.
 * Drawn inside the screen, not in a dialog window, so the CRT effect lies over it like over everything else (D-153);
 * put it last in a Box that fills the screen.
 */
@Composable
internal fun StartTimeOverlay(startMs: Long, onDone: (Long) -> Unit, onDismiss: () -> Unit) {
    val days = remember { StartTime.days(System.currentTimeMillis(), DAYS_AHEAD) }
    val dayLabel = remember { SimpleDateFormat("EEE d MMM", Locale("ru")) }
    val start = remember(startMs) { Calendar.getInstance().apply { timeInMillis = startMs } }
    var day by remember { mutableIntStateOf(days.indexOf(StartTime.dayOf(startMs)).coerceAtLeast(0)) }
    var hour by remember { mutableIntStateOf(start.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(start.get(Calendar.MINUTE)) }
    val shape = RoundedCornerShape(16.dp)
    BackHandler(onBack = onDismiss)
    // the dimmed screen behind the card: a tap there closes the picker, nothing under it reacts
    Box(
        Modifier.fillMaxSize().background(Bg.copy(alpha = 0.8f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp).fillMaxWidth().clip(shape).background(Bg).border(BorderStroke(1.dp, Line), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(16.dp),
        ) {
            Text(stringResource(R.string.schedule_label_start), color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(ROW * DrumMath.VISIBLE).clip(RoundedCornerShape(10.dp)).background(Panel2)) {
                // the counter window: two thin lines frame the chosen row
                Box(
                    Modifier.align(Alignment.Center).fillMaxWidth().height(ROW)
                        .border(BorderStroke(1.dp, Lit.copy(alpha = 0.45f)), RoundedCornerShape(6.dp)),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Drum(days.size, day, wraps = false, onValue = { day = it }, modifier = Modifier.weight(1f)) { value, chosen ->
                        Text(
                            dayLabel.format(Date(days[value])), color = if (chosen) Sand else TextMain,
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
                        )
                    }
                    Drum(24, hour, wraps = true, onValue = { hour = it }, modifier = Modifier.width(DIGITS_DRUM)) { value, chosen -> DrumDigits(value, chosen) }
                    Text(":", color = Sand, fontFamily = Dseg7, fontSize = DIGITS_SIZE, modifier = Modifier.width(14.dp))
                    Drum(60, minute, wraps = true, onValue = { minute = it }, modifier = Modifier.width(DIGITS_DRUM)) { value, chosen -> DrumDigits(value, chosen) }
                    Spacer(Modifier.width(8.dp))
                }
                // the drum turns away into the dark at the top and the bottom
                Box(Modifier.fillMaxWidth().height(ROW * DrumMath.PADS).background(Brush.verticalGradient(listOf(Panel2, Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(ROW * DrumMath.PADS).background(Brush.verticalGradient(listOf(Color.Transparent, Panel2))))
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(stringResource(R.string.cancel), lit = false, modifier = Modifier.weight(1f), onClick = onDismiss)
                DialogButton(stringResource(R.string.done), lit = true, modifier = Modifier.weight(1f)) {
                    onDone(StartTime.combine(days[day], hour, minute))
                }
            }
        }
    }
}

/** Two digits as on the frequency display: DSEG7 with the unlit "88" faintly behind. */
@Composable
private fun DrumDigits(value: Int, chosen: Boolean) {
    val color = if (chosen) Sand else TextMain
    Box {
        Text("88", color = color.copy(alpha = 0.08f), fontFamily = Dseg7, fontSize = DIGITS_SIZE, maxLines = 1)
        Text("%02d".format(value), color = color, fontFamily = Dseg7, fontSize = DIGITS_SIZE, maxLines = 1)
    }
}

/**
 * One drum: a list that snaps to rows; each row is drawn smaller, dimmer and tilted the further it is from the
 * window ([DrumMath.look]), so the numbers seem printed on a turning cylinder.
 */
@Composable
private fun Drum(
    count: Int,
    value: Int,
    wraps: Boolean,
    onValue: (Int) -> Unit,
    modifier: Modifier,
    label: @Composable (value: Int, chosen: Boolean) -> Unit,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = DrumMath.firstFor(value, count, wraps))
    val rowPx = with(LocalDensity.current) { ROW.roundToPx() }
    val density = LocalDensity.current.density
    LaunchedEffect(state, count, wraps) {
        snapshotFlow { DrumMath.centeredRow(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, rowPx) }
            .distinctUntilChanged()
            .collect { onValue(DrumMath.valueOf(it, count, wraps)) }
    }
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
        modifier = modifier.height(ROW * DrumMath.VISIBLE),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(DrumMath.rows(count, wraps)) { row ->
            val inRange = wraps || row - DrumMath.PADS in 0 until count
            Box(
                Modifier.height(ROW).fillMaxWidth().graphicsLayer {
                    // read while drawing, not while composing: turning the drum does not recompose the rows
                    val look = DrumMath.look(distanceOf(state, row))
                    scaleX = look.scale
                    scaleY = look.scale
                    alpha = look.alpha
                    rotationX = look.rotationX
                    cameraDistance = 6f * density
                },
                contentAlignment = Alignment.Center,
            ) {
                if (inRange) label(DrumMath.valueOf(row, count, wraps), DrumMath.valueOf(row, count, wraps) == value)
            }
        }
    }
}

/** Rows between [row] and the middle of the window (negative above); far away when it is not on screen. */
private fun distanceOf(state: LazyListState, row: Int): Float {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == row } ?: return DrumMath.VISIBLE.toFloat()
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return (item.offset + item.size / 2f - center) / item.size
}

@Composable
private fun DialogButton(text: String, lit: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.clip(shape).background(if (lit) Lit else Panel2).border(BorderStroke(1.dp, if (lit) Lit else Line), shape)
            .clickable(onClick = onClick).padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (lit) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}
