package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * One drum: a list that snaps to rows; each row is drawn smaller, dimmer and tilted the further it is from the
 * window ([DrumMath.look]), so the values seem printed on a turning cylinder. The [state] is given by a screen that
 * turns the drum itself; [onRow]: a press on a row.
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
    /** the eye is this far: near, the rows at the edges lean to the middle of the drum */
    eye: Float = 6f,
    look: (distance: Float) -> DrumLook = { DrumMath.look(it) },
    label: @Composable (value: Int, chosen: Boolean) -> Unit,
) {
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx() }
    val density = LocalDensity.current.density
    val tell by rememberUpdatedState(onValue)
    LaunchedEffect(state, count, wraps) {
        snapshotFlow { DrumMath.centeredRow(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, rowPx) }
            .distinctUntilChanged()
            .collect { tell(DrumMath.valueOf(it, count, wraps)) }
    }
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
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

/** Rows between [row] and the middle of the window (negative above); far away when it is not on screen. */
private fun distanceOf(state: LazyListState, row: Int): Float {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == row } ?: return DrumMath.VISIBLE.toFloat()
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return (item.offset + item.size / 2f - center) / item.size
}
