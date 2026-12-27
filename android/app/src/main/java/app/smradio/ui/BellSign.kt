package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.smradio.R

/** An alarm is set, for [time]: a bell at the clock, which leads to it. */
internal class BellSign(val time: String, val onPress: () -> Unit)

/** Null: no alarm, or this screen does not show it. */
internal val LocalBellSign = staticCompositionLocalOf<BellSign?> { null }

private val ROWS = listOf("....#....", "...###...", "..#####..", "..#####..", "..#####..", ".#######.", "#########", ".........", "...###...")

/** How wide the bell is in a line [high] pixels high. */
internal fun bellWide(high: Int): Int = DotGrid.edges(ROWS[0].length, ROWS.size, high).last()

@Composable
internal fun BellGlyph(high: Int, modifier: Modifier = Modifier) = DotsHigh({ ROWS }, high, Sand, modifier)

@Composable
internal fun BellPress(bell: BellSign, modifier: Modifier = Modifier) {
    val say = stringResource(R.string.alarm_open) + ", " + bell.time
    Spacer(modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = bell.onPress).semantics { contentDescription = say }.testTag("bell-press"))
}

/** The bell beside the clocks of the landscape, like [UpdateInRow]. */
@Composable
internal fun BellInRow(high: Dp, modifier: Modifier = Modifier) {
    val bell = LocalBellSign.current ?: return
    Box(modifier) {
        BellGlyph(with(LocalDensity.current) { high.roundToPx() }, Modifier.testTag("bell-sign"))
        // the clock beside it, which leads to the alarm too, is as big as a finger
        Box(Modifier.matchParentSize()) { BellPress(bell, Modifier.fillMaxSize()) }
    }
}
