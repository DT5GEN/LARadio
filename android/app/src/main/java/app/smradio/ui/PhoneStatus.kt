package app.smradio.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import app.smradio.R
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import java.text.SimpleDateFormat
import java.util.Date

/** What the phone is connected with. */
internal enum class Net(val glyph: Glyph, val label: Int) {
    WIFI(Glyph.WIFI, R.string.sign_wifi),
    MOBILE(Glyph.MOBILE, R.string.sign_mobile),
    NONE(Glyph.NO_NET, R.string.board_no_net),
    ;

    companion object {
        /** [unmeteredKind]: Wi-Fi or a cable; a VPN has the kinds of all the networks under it. */
        fun of(internet: Boolean, cellular: Boolean, unmeteredKind: Boolean): Net = if (!internet) NONE else if (cellular && !unmeteredKind) MOBILE else WIFI
    }
}

/** What the signs beside the clock say. [battery] in percent, null: unknown; [gps]: the navigation is on. */
internal data class PhoneState(
    val battery: Int? = null,
    val charging: Boolean = false,
    val net: Net = Net.NONE,
    val wifiOn: Boolean = false,
    val gps: Boolean = false,
)

/** null: asked from the phone. */
internal val LocalPhoneState = compositionLocalOf<PhoneState?> { null }

/** What time the clock shows, in ms: a picture of it differs from minute to minute, so a test chooses its own. */
internal val LocalNow = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** The cells of the battery sign. */
internal object BatteryCells {
    const val STEP_MS = 600L

    /** [step]: of the movement on the charger, null when nothing moves. */
    fun shown(percent: Int, charging: Boolean, step: Int?): Int =
        if (charging && step != null && percent < 100) step % 3 + 1 else if (percent <= 45) 1 else if (percent <= 75) 2 else 3

    fun moves(p: PhoneState, animations: Boolean): Boolean = animations && p.charging && p.battery != null && p.battery < 100
}

/** The time as HH:mm and the state of the phone. */
internal class ClockAndBattery(val time: String, val phone: PhoneState, private val step: () -> Int? = { null }) {
    val battery: Int? get() = phone.battery
    val low: Boolean get() = battery.let { it != null && it < 15 }

    /** of the battery sign and its percent only: the others have nothing to do with the charge */
    val batteryColor get() = if (low) ErrorRed else Sand

    /** read while drawing: on the charger only the sign is drawn again */
    fun cells(): Int = BatteryCells.shown(battery ?: 0, phone.charging, step())
}

/** The time is read every 15 s while the app is on screen, the rest comes from the phone when it changes. */
@Composable
internal fun clockAndBattery(): ClockAndBattery {
    val phone = phoneState()
    val time = LocalNow.current
    var now by remember { mutableLongStateOf(time()) }
    val step = remember { mutableIntStateOf(0) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) {
        while (true) {
            onScreen.awaitOnScreen()
            now = time()
            delay(15_000)
        }
    }
    val moves = BatteryCells.moves(phone, remember(phone.charging) { ValueAnimator.areAnimatorsEnabled() })
    if (moves) LaunchedEffect(Unit) {
        step.intValue = 0
        while (true) {
            onScreen.awaitOnScreen()
            delay(BatteryCells.STEP_MS)
            step.intValue++
        }
    }
    val shown = SimpleDateFormat("HH:mm", LocalLocale.current.platformLocale).format(Date(now))
    return ClockAndBattery(shown, phone) { if (moves) step.intValue else null }
}

/** Kept up to date by the events of the phone while the app is on screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun phoneState(): PhoneState {
    LocalPhoneState.current?.let { return it }
    val context = LocalContext.current.applicationContext
    val onScreen = LocalOnScreen.current
    var state by remember { mutableStateOf(PhoneState()) }
    LaunchedEffect(context) {
        onScreen.flatMapLatest { if (it) phoneChanges(context) else emptyFlow() }.collect { state = it }
    }
    return state
}

private fun phoneChanges(context: Context): Flow<PhoneState> = callbackFlow {
    val main = Handler(Looper.getMainLooper())
    val cm = context.getSystemService(ConnectivityManager::class.java)
    fun wifiOn() = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.WIFI_ON, 0) in 1..2 }.getOrDefault(false)
    fun gps() = runCatching { LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) }.getOrDefault(false)
    var state = PhoneState(
        battery = runCatching { context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()?.takeIf { it in 0..100 },
        net = runCatching { netOf(cm.getNetworkCapabilities(cm.activeNetwork)) }.getOrDefault(Net.NONE), wifiOn = wifiOn(), gps = gps(),
    )
    fun put(next: PhoneState) { state = next; trySend(next) }
    val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = put(if (i.action == Intent.ACTION_BATTERY_CHANGED) state.charged(i) else state.copy(gps = gps()))
    }
    val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) = put(state.copy(net = netOf(caps), wifiOn = wifiOn()))
        override fun onLost(n: Network) = put(state.copy(net = Net.NONE, wifiOn = wifiOn()))
    }
    val wifi = object : ContentObserver(main) {
        override fun onChange(self: Boolean) = put(state.copy(wifiOn = wifiOn()))
    }
    // the battery is told at once, the last known state
    ContextCompat.registerReceiver(context, events, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)?.let { state = state.charged(it) }
    ContextCompat.registerReceiver(context, events, IntentFilter(LocationManager.MODE_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    val listening = runCatching { cm.registerDefaultNetworkCallback(network, main) }.isSuccess
    runCatching { context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.WIFI_ON), false, wifi) }
    put(state)
    awaitClose {
        context.unregisterReceiver(events)
        if (listening) runCatching { cm.unregisterNetworkCallback(network) }
        context.contentResolver.unregisterContentObserver(wifi)
    }
}.conflate()

private fun PhoneState.charged(i: Intent): PhoneState {
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    return copy(
        battery = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else battery,
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
    )
}

private fun netOf(c: NetworkCapabilities?): Net = Net.of(
    internet = c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
    cellular = c?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
    unmeteredKind = c != null && (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)),
)

/** The battery sign and the percent after it; nothing while the charge is unknown. */
@Composable
internal fun BatterySign(now: ClockAndBattery, height: Dp, gap: Dp, percent: TextUnit?, modifier: Modifier = Modifier) {
    val charge = now.battery ?: return
    val name = stringResource(if (now.phone.charging) R.string.sign_battery_charging else R.string.sign_battery)
    Row(modifier.testTag("battery"), verticalAlignment = Alignment.CenterVertically) {
        Dots({ Glyph.battery(now.cells()) }, height, now.batteryColor, Modifier.semantics { contentDescription = name })
        if (percent != null) Percent(charge, now, percent, Modifier.padding(start = gap))
    }
}

@Composable
internal fun Percent(charge: Int, now: ClockAndBattery, size: TextUnit, modifier: Modifier = Modifier) =
    Text("$charge%", color = now.batteryColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false, modifier = modifier)
