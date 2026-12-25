package app.smradio.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.ui.nav.BackStack

/**
 * The system status bar is hidden (its white icons do not fit the CRT look and cannot be recoloured),
 * so the content keeps the room of the status bar / camera cut-out at the top...
 */
@Composable
fun Modifier.topInset(): Modifier = this.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))

/**
 * ...and the app draws its own line, in amber: the navigation, the network, the time, the battery, the percent.
 * [look]: 0 with all of them, 1 without the percent, 2 without the navigation too.
 */
@Composable
private fun RetroStatus(now: ClockAndBattery, look: Int, modifier: Modifier = Modifier) {
    val color = now.color
    val phone = now.phone
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(SIGN_GAP)) {
        val middle = Modifier.align(Alignment.CenterVertically)
        if (phone.gps && look < 2) GlyphIcon(Glyph.SATELLITE, 14.dp, color, stringResource(R.string.board_gps_on), middle)
        GlyphIcon(phone.net.glyph, 13.dp, color, stringResource(phone.net.label), middle)
        Box(Modifier.alignByBaseline().testTag("clock-time")) {
            SegmentNumber(now.time, 12.sp) {
                Text(now.time, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
        }
        BatterySign(now, 12.dp, 0.dp, percent = null, middle)
        if (look < 1) phone.battery?.let { Percent(it, now, 12.sp, Modifier.alignByBaseline()) }
    }
}

/** The place the clock takes in the right corner, in pixels; [right]: where the texts of the line may end. */
internal data class ClockBox(val left: Int, val right: Int, val top: Int, val bottom: Int, val baseline: Int)

/** Where the one clock of [WithClock] stands; read by the top lines while they are laid out. */
internal class ClockPlace {
    var box by mutableStateOf<ClockBox?>(null)
    var look by mutableIntStateOf(0)

    /** opens the board of the phone's state ([StatusBoard]) */
    var openBoard: () -> Unit = {}
}

internal val LocalClockPlace = staticCompositionLocalOf { ClockPlace() }

/** The car screen and the landscape have clocks of their own. */
internal fun clockShown(landscape: Boolean, nav: BackStack) = !landscape && !nav.carScreen

/**
 * The clock over the [content]: one for all the screens, so it neither moves nor blinks when they change. It is
 * measured first and says where it stands ([LocalClockPlace]); the top lines leave that place free.
 */
@Composable
internal fun WithClock(shown: Boolean, content: @Composable () -> Unit) {
    val place = remember { ClockPlace() }
    var board by rememberTurnSaved("board") { false }
    place.openBoard = { board = true; DebugLog.i("UI", "табло: открыто нажатием на часы") }
    if (board) StatusBoard(phoneState(), onClose = { board = false })
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    CompositionLocalProvider(LocalClockPlace provides place) {
        Layout(contents = listOf(content, { if (shown) Clocks(place) }, { if (shown) ClockPress { place.openBoard() } })) { (screen, clocks, presses), limits ->
            val free = Constraints(maxWidth = limits.maxWidth)
            val looks = clocks.map { it.measure(free) }
            val margin = CLOCK_SIDE.roundToPx()
            val top = CLOCK_TOP.roundToPx()
            val spot = if (looks.isEmpty()) null else ClockSpot.place(limits.maxWidth, margin, CLOCK_GAP.roundToPx(), cuts, top + looks[0].height, looks.map { it.width })
            val clock = spot?.let { looks[it.look] }
            place.box = clock?.let { ClockBox(spot.left, limits.maxWidth - margin, top, top + it.height, it[FirstBaseline]) }
            if (spot != null) place.look = spot.look
            val under = screen.map { it.measure(limits) }
            layout(limits.maxWidth, limits.maxHeight) {
                under.forEach { it.place(0, 0) }
                clock?.place(spot.left, top)
                if (clock != null) {
                    // the signs are small: the press is taken a little around them too
                    val around = CLOCK_AROUND.roundToPx()
                    val left = spot.left - around
                    presses.forEach { it.measure(Constraints.fixed(limits.maxWidth - left, top + clock.height + around)).place(left, 0) }
                }
            }
        }
    }
}

/** The press on the clock opens the board; holding it does nothing. */
@Composable
private fun ClockPress(onPress: () -> Unit) {
    val say = stringResource(R.string.board_open)
    Spacer(Modifier.pressBoard(onPress).clearAndSetSemantics { testTag = "clock-press"; contentDescription = say; role = Role.Button; onClick(say) { onPress(); true } })
}

internal fun Modifier.pressBoard(onPress: () -> Unit): Modifier =
    combinedClickable(interactionSource = null, indication = null, hapticFeedbackEnabled = false, onLongClick = {}, onClick = onPress)

/** The looks of the clock, of which one is placed; the others must not be read aloud either. */
@Composable
private fun Clocks(place: ClockPlace) {
    val now = clockAndBattery()
    for (look in 0 until LOOKS) RetroStatus(now, look, if (look == place.look) Modifier.testTag("clock") else Modifier.clearAndSetSemantics {})
}

/** Keeps the place of the clock in the first line of the home screen, on the same baseline. */
@Composable
internal fun ClockRoom(modifier: Modifier = Modifier) {
    val place = LocalClockPlace.current
    Layout(modifier) { _, _ ->
        val b = place.box
        if (b == null) layout(0, 0) {} else layout(b.right - b.left, b.bottom - b.top, mapOf(FirstBaseline to b.baseline)) {}
    }
}

internal val CLOCK_SIDE = 16.dp
internal val CLOCK_TOP = 4.dp
private val CLOCK_GAP = 4.dp
private val CLOCK_AROUND = 8.dp
private val SIGN_GAP = 6.dp
private const val LOOKS = 3

/** Height of the band at the very top that the camera cut-out (or the status bar) takes. */
@Composable
fun topBandHeight(): Dp {
    val d = LocalDensity.current
    return with(d) { maxOf(WindowInsets.statusBars.getTop(d), WindowInsets.displayCutout.getTop(d)).toDp() }
}
