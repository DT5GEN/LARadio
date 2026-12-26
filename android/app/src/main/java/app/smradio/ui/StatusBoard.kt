package app.smradio.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.smradio.R
import app.smradio.debug.DebugLog

/** What the board under the clock says and where its buttons lead: Android lets no app switch these things itself. */
internal object Board {
    @StringRes fun net(p: PhoneState): Int = when (p.net) {
        Net.WIFI -> R.string.board_wifi_on
        // Wi-Fi may be on and only have no network here: it is not said to be off then
        Net.MOBILE -> if (p.wifiOn) R.string.board_wifi_idle_mobile else R.string.board_wifi_off_mobile
        Net.NONE -> R.string.board_no_net
    }

    @StringRes fun gps(p: PhoneState): Int = if (p.gps) R.string.board_gps_on else R.string.board_gps_off

    /** Before Android 10 there is no window over the app: the page of the settings opens. */
    @StringRes fun wifiButton(sdk: Int): Int = if (sdk >= Build.VERSION_CODES.Q) R.string.board_wifi_window else R.string.board_settings

    /** The pages to try, the best one first. */
    fun wifiPages(sdk: Int): List<String> =
        if (sdk >= Build.VERSION_CODES.Q) listOf(Settings.Panel.ACTION_WIFI, Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIFI_SETTINGS)
        else listOf(Settings.ACTION_WIFI_SETTINGS)

    val gpsPages = listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
}

/** Opens the first of the [pages] this phone has; without any the app just stays. */
private fun Context.openPage(pages: List<String>) {
    val opened = pages.firstOrNull { page ->
        runCatching { startActivity(Intent(page)) }.onFailure { DebugLog.w("UI", "табло: нет страницы $page (${it.javaClass.simpleName})") }.isSuccess
    }
    if (opened != null) DebugLog.i("UI", "табло: открыта страница $opened")
}

/** The line of the alarm on the board; [time]: null when it is off. */
internal class BoardAlarm(val time: String?, val onOpen: () -> Unit)

/** The window the press on the clock opens. Each line: what is on now, and a button named by the place it leads to. */
@Composable
internal fun StatusBoard(phone: PhoneState, alarm: BoardAlarm? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    CoversScreen()
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        HideStatusBar()
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onClose() } }.padding(horizontal = 16.dp, vertical = 40.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(shape).background(Panel).border(BorderStroke(1.dp, Lit), shape)
                    // a press between the lines is not a press beside the window
                    .pointerInput(Unit) { detectTapGestures {} }
                    .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                BoardLine(phone.net.glyph, stringResource(Board.net(phone)), stringResource(Board.wifiButton(Build.VERSION.SDK_INT))) { context.openPage(Board.wifiPages(Build.VERSION.SDK_INT)) }
                BoardLine(Glyph.SATELLITE, stringResource(Board.gps(phone)), stringResource(R.string.board_settings), off = !phone.gps) { context.openPage(Board.gpsPages) }
                phone.battery?.let { charge ->
                    BoardLine(null, stringResource(if (phone.charging) R.string.board_battery_charging else R.string.board_battery, charge), null, battery = ClockAndBattery("", phone)) {}
                }
                Text(stringResource(R.string.board_note), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                if (alarm != null) {
                    Spacer(Modifier.padding(top = 12.dp, bottom = 4.dp).fillMaxWidth().height(1.dp).background(Line))
                    AlarmLine(alarm)
                }
            }
        }
    }
}

@Composable
private fun AlarmLine(alarm: BoardAlarm) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = alarm.onOpen).testTag("board-alarm"),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
) {
    Text(stringResource(R.string.alarm_caps), color = TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    if (alarm.time != null) Segments(alarm.time, 17.sp, Sand, SegmentStyle.light(big = false))
    else Text(stringResource(R.string.alarm_is_off), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    Text("›", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.clearAndSetSemantics {})
}

/** A window of its own shows the bar of the system again on old phones, right over the clock. */
@Composable
private fun HideStatusBar() {
    val view = LocalView.current
    LaunchedEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        WindowInsetsControllerCompat(window, view).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
    }
}

/** With big letters on a narrow screen the button goes under the words instead of breaking them. */
@Composable
private fun BoardLine(glyph: Glyph?, text: String, button: String?, off: Boolean = false, battery: ClockAndBattery? = null, onPress: () -> Unit) = FlowRow(
    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically,
) {
    Row(Modifier.heightIn(min = 52.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
            if (glyph != null) GlyphIcon(glyph, 18.dp, if (off) Muted else Sand, name = null)
            if (battery != null) Dots({ Glyph.battery(battery.cells()) }, 15.dp, battery.batteryColor)
        }
        Text(text, color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 17.sp)
    }
    if (button != null) {
        val shape = RoundedCornerShape(10.dp)
        Box(Modifier.heightIn(min = 48.dp).clip(shape).clickable(onClick = onPress), contentAlignment = Alignment.Center) {
            Text(
                button, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, softWrap = false,
                modifier = Modifier.border(BorderStroke(1.dp, Sand), shape).padding(horizontal = 10.dp, vertical = 11.dp),
            )
        }
    }
}
