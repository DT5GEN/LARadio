package app.smradio.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import app.smradio.debug.DebugLog

/** While this is on the screen the phone held aside does not turn it over; afterwards it turns as before (D-260). */
@SuppressLint("SourceLockedOrientationActivity")   // only for as long as one window is open
@Composable
internal fun Upright() {
    val activity: Activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        if (activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
            DebugLog.i("UI", "экран держится вертикально, пока открыто окно отправки")
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose {
            // the activity made anew after the turn asks for the same; to give it back meanwhile would turn it to and fro
            if (!activity.isChangingConfigurations) {
                DebugLog.i("UI", "экран снова поворачивается")
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}
