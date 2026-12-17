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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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

/** ...and the time and battery level are drawn by the app itself, in amber. */
@Composable
fun RetroStatus(modifier: Modifier = Modifier) {
    val now = clockAndBattery()
    val color = now.color
    val bat = now.battery?.let { "   BAT $it%" }.orEmpty()
    Row(modifier) {
        SegmentNumber(now.time, 12.sp, Modifier.alignByBaseline()) {
            Text(now.time, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.alignByBaseline())
        }
        Text(bat, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.alignByBaseline())
    }
}

/** Height of the band at the very top that the camera cut-out (or the status bar) takes. */
@Composable
fun topBandHeight(): Dp {
    val d = LocalDensity.current
    return with(d) { maxOf(WindowInsets.statusBars.getTop(d), WindowInsets.displayCutout.getTop(d)).toDp() }
}
