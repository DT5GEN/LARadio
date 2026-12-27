package app.smradio.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.smradio.R
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import app.smradio.update.SignMoves
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** A newer version is out: the floppy disk at the clock. [moves]: not after "later" and not where the phone has no animations. */
internal class UpdateSign(val moves: Boolean, val onPress: () -> Unit)

/** Null: there is none, or this screen does not show it. */
internal val LocalUpdateSign = staticCompositionLocalOf<UpdateSign?> { null }

/** Not in the car, not over the alarm, not beside the words of a song. */
internal fun updateSignShown(nav: BackStack) = !nav.inCar && frameOf(nav) != Frame.CAR && nav.top != Destination.Alarm && nav.top != Destination.Lyrics && nav.top != Destination.LyricsReader

internal val UPDATE_DISK = listOf(
    "#############.", "#..#######..##", "#..####..#..##", "#..####..#..##", "#..#######..##", "#............#",
    "#..########..#", "#..#......#..#", "#..#.####.#..#", "#..#......#..#", "#..#.####.#..#", "##############",
)
private val ARROW = listOf("..##..", "..##..", "######", ".####.", "..##..")

/** the disk sways by so many dots to each side */
private const val SWAY = 2
private val PRESS = 48.dp

/** A dot of the disk when it is about [high] pixels high: whole pixels, for it moves by dots. */
private fun dot(high: Int) = (high / UPDATE_DISK.size.toFloat()).roundToInt().coerceAtLeast(1)

/** How wide the sign is in a line [high] pixels high. */
internal fun updateSignWide(high: Int): Int = dot(high) * (UPDATE_DISK[0].length + 2 * SWAY)

/** The disk stands on the line; the arrow is over it, out of the box. Drawn only when a step begins ([SignMoves]): at rest nothing is. */
@Composable
internal fun UpdateGlyph(high: Int, moves: Boolean, modifier: Modifier = Modifier, onDraw: () -> Unit = {}) {
    val step = remember { mutableIntStateOf(0) }
    val runs = moves && remember { ValueAnimator.areAnimatorsEnabled() }
    val onScreen = LocalOnScreen.current
    if (runs) LaunchedEffect(Unit) {
        while (true) {
            for ((i, s) in SignMoves.cycle.withIndex()) {
                onScreen.awaitOnScreen()
                step.intValue = i
                delay((SignMoves.cycle.getOrNull(i + 1)?.at ?: SignMoves.CYCLE_MS) - s.at.toLong())
            }
        }
    }
    val dot = dot(high)
    val disk = Sand
    val arrow = Lit
    val size = with(LocalDensity.current) { Modifier.size(updateSignWide(high).toDp(), (dot * UPDATE_DISK.size).toDp()) }
    Spacer(
        modifier.then(size).drawBehind {
            onDraw()
            val now = if (runs) SignMoves.cycle[step.intValue] else SignMoves.still
            dots(UPDATE_DISK, SWAY + now.sway, 0, dot, disk)
            now.arrow?.let { dots(ARROW, SWAY + (UPDATE_DISK[0].length - ARROW[0].length) / 2, it, dot, arrow) }
        },
    )
}

private fun DrawScope.dots(rows: List<String>, left: Int, top: Int, dot: Int, color: Color) {
    for ((y, row) in rows.withIndex()) {
        var x = 0
        while (x < row.length) {
            var end = x + 1
            while (end < row.length && row[end] == row[x]) end++
            if (row[x] == '#') drawRect(color, Offset(((left + x) * dot).toFloat(), ((top + y) * dot).toFloat()), Size(((end - x) * dot).toFloat(), dot.toFloat()))
            x = end
        }
    }
}

/** The press of the sign, as big as it is laid out. */
@Composable
internal fun UpdatePress(sign: UpdateSign, modifier: Modifier = Modifier) {
    val say = stringResource(R.string.update_say)
    Spacer(modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = sign.onPress).semantics { contentDescription = say }.testTag("update-press"))
}

/** The sign in a row beside the clocks of the landscape: it takes the room of the drawing, the press on it 48 dp around. */
@Composable
internal fun UpdateInRow(high: Dp, modifier: Modifier = Modifier) {
    val sign = LocalUpdateSign.current ?: return
    Box(modifier) {
        UpdateGlyph(with(LocalDensity.current) { high.roundToPx() }, sign.moves, Modifier.testTag("update-sign"))
        Box(
            Modifier.matchParentSize().layout { measurable, room ->
                val wide = maxOf(PRESS.roundToPx(), room.maxWidth)
                val tall = maxOf(PRESS.roundToPx(), room.maxHeight)
                val p = measurable.measure(Constraints.fixed(wide, tall))
                layout(room.maxWidth, room.maxHeight) { p.place((room.maxWidth - wide) / 2, (room.maxHeight - tall) / 2) }
            },
        ) { UpdatePress(sign, Modifier.fillMaxSize()) }
    }
}
