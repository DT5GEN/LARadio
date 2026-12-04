package app.smradio.display

import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.smradio.debug.DebugLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Applies [ScreenPolicy] to the activity's window while it is on screen (D-125): checks every [CHECK_MS],
 * keeps the screen on and sets the brightness. Stops with the activity (repeatOnLifecycle), so nothing runs in
 * the background; the window flags go away with the window.
 */
class ScreenKeeper(
    private val activity: ComponentActivity,
    private val playing: () -> Boolean,
    private val boost: () -> Boolean,
) {
    private val policy = ScreenPolicy()
    private var lastTouch = SystemClock.elapsedRealtime()

    /** called from the activity's dispatchTouchEvent */
    fun touched() {
        lastTouch = SystemClock.elapsedRealtime()
    }

    fun start() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    check()
                    delay(CHECK_MS)
                }
            }
        }
    }

    /** check now (a setting changed in the hidden menu) */
    fun check() {
        val d = policy.decide(
            ScreenPolicy.State(
                playing = playing(),
                charging = onCharger(),
                landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
                idleMs = SystemClock.elapsedRealtime() - lastTouch,
                hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                boost = boost(),
            )
        )
        val window = activity.window
        if (d.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val brightness = d.brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (window.attributes.screenBrightness != brightness) {
            window.attributes = window.attributes.apply { screenBrightness = brightness }
        }
        if (policy.changed(d)) {
            DebugLog.i("Screen", if (d.keepOn) "экран не гаснет (${d.reason})" + (d.brightness?.let { ", яркость ${(it * 100).toInt()} %" } ?: "") else "экран гаснет как обычно")
        }
    }

    /** plugged into anything (a charger, USB, wireless, the car), from the sticky battery broadcast */
    private fun onCharger(): Boolean = try {
        val battery = ContextCompat.registerReceiver(
            activity, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    } catch (_: Throwable) { false }

    companion object {
        const val CHECK_MS = 10_000L
        const val PREFS = "display"
        const val BOOST_KEY = "boost_on_charge"
    }
}
