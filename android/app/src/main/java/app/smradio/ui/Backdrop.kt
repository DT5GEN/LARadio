package app.smradio.ui

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** The screen behind the windows: it goes out of focus while one is open. */
class Backdrop {
    private var windows by mutableIntStateOf(0)
    val covered: Boolean get() = windows > 0
    internal fun opened() { windows++ }
    internal fun closed() { windows-- }
}

val LocalBackdrop = staticCompositionLocalOf { Backdrop() }

/** Android before 12 cannot blur: there what lies behind is only darker. */
internal val CAN_BLUR = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Out of focus while [on]; the sharpness goes and comes in [FOCUS_MS]. Costs nothing while the screen is sharp. */
internal fun Modifier.outOfFocus(on: Boolean): Modifier = if (!CAN_BLUR) this else composed {
    val far = animateFloatAsState(if (on) 1f else 0f, tween(FOCUS_MS), label = "focus")
    // a sharp screen has no layer of its own: scrolling must not pay for it
    val soft by remember { derivedStateOf { far.value > 0f } }
    // the radius is read in the layer: the screen is not composed again on the way
    if (!soft) Modifier else Modifier.graphicsLayer {
        val r = far.value * FAR.toPx()
        renderEffect = if (r < 0.5f) null else BlurEffect(r, r, TileMode.Clamp)
    }
}

/** Called from a window: the screen behind it is out of focus while the window is there. */
@Composable
internal fun CoversScreen() {
    val behind = LocalBackdrop.current
    DisposableEffect(behind) {
        behind.opened()
        onDispose { behind.closed() }
    }
}

/** A window of the app: the screen behind it is out of focus. */
@Composable
internal fun RetroDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
) {
    CoversScreen()
    AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text, containerColor = Panel)
}

private const val FOCUS_MS = 220
private val FAR = 10.dp
