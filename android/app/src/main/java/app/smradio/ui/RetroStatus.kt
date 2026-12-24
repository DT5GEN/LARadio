package app.smradio.ui

import android.os.BatteryManager
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.ui.nav.Destination
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date

/**
 * The system status bar is hidden (its white icons do not fit the CRT look and cannot be recoloured),
 * so the content keeps the room of the status bar / camera cut-out at the top...
 */
@Composable
fun Modifier.topInset(): Modifier = this.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))

/** The time as HH:mm and the battery in percent (null: unknown), read again every 15 s while the app is on screen. */
internal class ClockAndBattery(val time: String, val battery: Int?) {
    val color get() = if (battery != null && battery < 15) ErrorRed else Sand
}

@Composable
internal fun clockAndBattery(): ClockAndBattery {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember { mutableIntStateOf(-1) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) {
        while (true) {
            onScreen.awaitOnScreen()
            now = System.currentTimeMillis()
            battery = try {
                context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            } catch (_: Throwable) { -1 }
            delay(15_000)
        }
    }
    val time = SimpleDateFormat("HH:mm", LocalLocale.current.platformLocale).format(Date(now))
    return ClockAndBattery(time, battery.takeIf { it in 0..100 })
}

/** ...and the time and battery level are drawn by the app itself, in amber. [short]: without "BAT". */
@Composable
private fun RetroStatus(now: ClockAndBattery, short: Boolean, modifier: Modifier = Modifier) {
    val color = now.color
    val bat = now.battery?.let { if (short) "  $it%" else "   BAT $it%" }.orEmpty()
    Row(modifier) {
        SegmentNumber(now.time, 12.sp, Modifier.alignByBaseline()) {
            Text(now.time, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.alignByBaseline())
        }
        Text(bat, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.alignByBaseline())
    }
}

/** The place the clock takes in the right corner, in pixels; [right]: where the texts of the line may end. */
internal data class ClockBox(val left: Int, val right: Int, val top: Int, val bottom: Int, val baseline: Int)

/** Where the one clock of [WithClock] stands; read by the top lines while they are laid out. */
internal class ClockPlace {
    var box by mutableStateOf<ClockBox?>(null)
    var full by mutableStateOf(true)
}

internal val LocalClockPlace = staticCompositionLocalOf { ClockPlace() }

/** The car screen and the landscape have clocks of their own. */
internal fun clockShown(landscape: Boolean, top: Destination?) = !landscape && top != Destination.Car

/**
 * The clock over the [content]: one for all the screens, so it neither moves nor blinks when they change. It is
 * measured first and says where it stands ([LocalClockPlace]); the top lines leave that place free.
 */
@Composable
internal fun WithClock(shown: Boolean, content: @Composable () -> Unit) {
    val place = remember { ClockPlace() }
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    CompositionLocalProvider(LocalClockPlace provides place) {
        Layout(contents = listOf(content, { if (shown) Clocks(place) })) { (screen, clocks), limits ->
            val free = Constraints(maxWidth = limits.maxWidth)
            val both = clocks.map { it.measure(free) }
            val margin = CLOCK_SIDE.roundToPx()
            val top = CLOCK_TOP.roundToPx()
            val spot = if (both.isEmpty()) null else ClockSpot.place(limits.maxWidth, margin, CLOCK_GAP.roundToPx(), cuts, top + both[0].height, both[0].width, both[1].width)
            val clock = spot?.let { both[if (it.full) 0 else 1] }
            place.box = clock?.let { ClockBox(spot.left, limits.maxWidth - margin, top, top + it.height, it[FirstBaseline]) }
            if (spot != null) place.full = spot.full
            val under = screen.map { it.measure(limits) }
            layout(limits.maxWidth, limits.maxHeight) {
                under.forEach { it.place(0, 0) }
                clock?.place(spot.left, top)
            }
        }
    }
}

/** The two looks of the clock, of which one is placed; the other one must not be read aloud either. */
@Composable
private fun Clocks(place: ClockPlace) {
    val now = clockAndBattery()
    for (full in listOf(true, false)) RetroStatus(now, short = !full, if (full == place.full) Modifier.testTag("clock") else Modifier.clearAndSetSemantics {})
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

/** Height of the band at the very top that the camera cut-out (or the status bar) takes. */
@Composable
fun topBandHeight(): Dp {
    val d = LocalDensity.current
    return with(d) { maxOf(WindowInsets.statusBars.getTop(d), WindowInsets.displayCutout.getTop(d)).toDp() }
}
