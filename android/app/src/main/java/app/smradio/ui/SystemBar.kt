package app.smradio.ui

import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import app.smradio.debug.DebugLog
import kotlinx.coroutines.delay

/** The bar of the system, which is told to go and on some phones stays (D-268). */
internal object SystemBar {
    /** a swipe shows it for less */
    const val STAYS_MS = 4_000L
    /** on a phone where it has stayed already; while a screen comes it may be seen for a moment */
    const val AGAIN_MS = 300L

    /** it has stayed since the app was started */
    var stays = false

    /**
     * [bar] and [camera]: what the phone says they take at the top. Since Android 11 it says by itself whether the bar is
     * there ([says]); before, the room of the camera may be told as that of the bar, and what the phone has [told] of the
     * bar counts.
     */
    fun seen(bar: Int, camera: Int, says: Boolean, told: Boolean): Boolean = bar > 0 && (says || told || bar > camera)
}

/** How much of the top of the window the bar takes, in pixels; the content stands under it already. */
internal val LocalBarAbove = compositionLocalOf { 0 }

/** Everything of ours stands under the bar of the system where that stays in sight. Otherwise this changes nothing. */
@Composable
internal fun UnderSystemBar(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val bar = WindowInsets.statusBars.getTop(d)
    val seen = SystemBar.seen(bar, WindowInsets.displayCutout.getTop(d), says = Build.VERSION.SDK_INT >= 30, told = toldBar())
    var stands by remember { mutableStateOf(false) }
    LaunchedEffect(seen) {
        if (!seen) { stands = false; return@LaunchedEffect }
        delay(if (SystemBar.stays) SystemBar.AGAIN_MS else SystemBar.STAYS_MS)
        if (!SystemBar.stays) DebugLog.w("UI", "системная строка не уходит ($bar точек): наша строка встаёт под ней")
        SystemBar.stays = true
        stands = true
    }
    val above = if (seen && stands) bar else 0
    CompositionLocalProvider(LocalBarAbove provides above) {
        Box(Modifier.fillMaxSize().drawBehind { if (above > 0) drawRect(Bg, size = Size(size.width, above.toFloat())) }.padding(top = with(d) { above.toDp() }).consumeWindowInsets(WindowInsets(top = above))) { content() }
    }
}

/** Before Android 11: the phone has said that the bar is there. */
@Suppress("DEPRECATION")
@Composable
private fun toldBar(): Boolean {
    if (Build.VERSION.SDK_INT >= 30) return false
    val view = LocalView.current
    var told by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        view.setOnSystemUiVisibilityChangeListener { told = it and View.SYSTEM_UI_FLAG_FULLSCREEN == 0 }
        onDispose { view.setOnSystemUiVisibilityChangeListener(null) }
    }
    return told
}

/** What is left of the room of the camera under the bar, in pixels. The bar itself is not reckoned with anywhere else. */
@Composable
internal fun cameraTop(): Int = (WindowInsets.displayCutout.getTop(LocalDensity.current) - LocalBarAbove.current).coerceAtLeast(0)
