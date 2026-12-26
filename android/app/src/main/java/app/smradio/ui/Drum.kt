package app.smradio.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile

/**
 * One drum: a list that snaps to rows; each row is drawn smaller, dimmer and tilted the further it is from the
 * window ([DrumMath.look]), so the values seem printed on a turning cylinder. The [state] is given by a screen that
 * turns the drum itself; [onRow]: a press on a row; [onStop]: the drum stands after a turn. It clicks at every row that
 * passes under a finger or its fling, and is silent when the app turns it.
 */
@Composable
internal fun Drum(
    count: Int,
    value: Int,
    rowHeight: Dp,
    wraps: Boolean,
    onValue: (Int) -> Unit,
    modifier: Modifier,
    state: LazyListState = rememberLazyListState(initialFirstVisibleItemIndex = DrumMath.firstFor(value, count, wraps)),
    onRow: ((Int) -> Unit)? = null,
    onStop: () -> Unit = {},
    /** the eye is this far: near, the rows at the edges lean to the middle of the drum */
    eye: Float = 6f,
    look: (distance: Float) -> DrumLook = { DrumMath.look(it) },
    now: () -> Long = SystemClock::uptimeMillis,
    label: @Composable (value: Int, chosen: Boolean) -> Unit,
) {
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx() }
    val density = LocalDensity.current.density
    val tell by rememberUpdatedState(onValue)
    val stopped by rememberUpdatedState(onStop)
    val haptic = LocalHapticFeedback.current
    val dragged by state.interactionSource.collectIsDraggedAsState()
    val snap = rememberSnapFlingBehavior(lazyListState = state)
    val fling = remember(snap) { FingerFling(snap) }
    LaunchedEffect(state, count, wraps) {
        val ticks = DrumTicks()
        snapshotFlow { DrumMath.centeredRow(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, rowPx) }
            .distinctUntilChanged()
            .collect {
                if (ticks.pass(it, dragged || fling.runs, now())) haptic.performHapticFeedback(DRUM_TICK)
                tell(DrumMath.valueOf(it, count, wraps))
            }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress || dragged || fling.runs }.dropWhile { !it }.collectLatest { turns ->
            // between the finger and its fling the drum stands for a moment
            if (!turns) { delay(STANDS_MS); stopped() }
        }
    }
    LazyColumn(
        state = state,
        flingBehavior = fling,
        modifier = modifier.height(rowHeight * DrumMath.VISIBLE),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(DrumMath.rows(count, wraps)) { row ->
            val inRange = wraps || row - DrumMath.PADS in 0 until count
            val here = DrumMath.valueOf(row, count, wraps)
            // the press lies outside the tilt: Compose looks for the finger on a tilted row in the wrong place
            val press = if (onRow == null || !inRange) Modifier
            else Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onRow(here) }.semantics { selected = here == value }
            Box(
                Modifier.height(rowHeight).fillMaxWidth().then(press).graphicsLayer {
                    // read while drawing, not while composing: turning the drum does not recompose the rows
                    val seen = look(distanceOf(state, row))
                    scaleX = seen.scale
                    scaleY = seen.scale
                    alpha = seen.alpha
                    rotationX = seen.rotationX
                    cameraDistance = eye * density
                },
                contentAlignment = Alignment.Center,
            ) {
                if (inRange) label(here, here == value)
            }
        }
    }
}

private const val STANDS_MS = 100L

/** [fling], and whether it runs: only a finger starts it. */
private class FingerFling(private val fling: FlingBehavior) : FlingBehavior {
    var runs by mutableStateOf(false)
        private set

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        runs = true
        try { return with(fling) { performFling(initialVelocity) } } finally { runs = false }
    }
}

/** Rows between [row] and the middle of the window (negative above); far away when it is not on screen. */
private fun distanceOf(state: LazyListState, row: Int): Float {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == row } ?: return DrumMath.VISIBLE.toFloat()
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return (item.offset + item.size / 2f - center) / item.size
}
