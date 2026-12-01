package app.smradio.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import app.smradio.R

/** How long a button has to be held for [tapOrHold] to treat the press as a hold. */
const val HOLD_MS = 1_000L

/**
 * A tap runs [onTap]; holding for [holdMs] without lifting the finger runs [onHold] once (with a haptic tick) and the
 * release afterwards does nothing. [onHold] = null makes the button a plain tap target.
 */
fun Modifier.tapOrHold(onHold: (() -> Unit)?, holdMs: Long = HOLD_MS, onTap: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    var pressed by remember { mutableStateOf(false) }
    val goLiveLabel = stringResource(R.string.hold_go_live)
    this
        .alpha(if (pressed) 0.6f else 1f)
        .semantics {
            onClick { tap(); true }
            hold?.let { h -> onLongClick(label = goLiveLabel) { h(); true } }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                pressed = true
                try {
                    var timedOut = true
                    val up = withTimeoutOrNull(holdMs) { waitForUpOrCancellation().also { timedOut = false } }
                    when {
                        up != null -> { up.consume(); tap() }
                        !timedOut -> Unit // the gesture was cancelled
                        hold != null -> {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            hold?.invoke()
                            waitForUpOrCancellation()?.consume()
                        }
                        else -> waitForUpOrCancellation()?.let { it.consume(); tap() }
                    }
                } finally {
                    pressed = false
                }
            }
        }
}
