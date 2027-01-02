package app.smradio.ui

import android.os.Build
import androidx.annotation.StringRes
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

/** Holding on past this runs the second action of [tapOrHold] (the play button: switch the radio off, D-153). */
const val LONG_HOLD_MS = 2_500L

/** The second action comes no sooner than this after the first one was seen: the listener must have time to let go (D-198). */
const val AFTER_HOLD_MS = 3_000L

/**
 * A tap runs [onTap]; holding for [holdMs] without lifting the finger runs [onHold] once (with a haptic tick) and the
 * release afterwards does nothing. Holding on for [AFTER_HOLD_MS] more runs [onLongHold] as well, with another
 * vibration; [onHolding] tells when the finger is between the two. When [canHold] says there is nothing for the first
 * action to do, it is left out: the second comes at [longHoldMs], and a release before that is a tap.
 * [onHold] = null makes the button a plain tap target.
 */
fun Modifier.tapOrHold(
    onHold: (() -> Unit)?,
    holdMs: Long = HOLD_MS,
    onLongHold: (() -> Unit)? = null,
    longHoldMs: Long = LONG_HOLD_MS,
    canHold: () -> Boolean = { true },
    onHolding: (Boolean) -> Unit = {},
    /** the finger is on it */
    onPressed: (Boolean) -> Unit = {},
    /** what the hold does, for reading aloud */
    @StringRes holdLabel: Int = R.string.hold_go_live,
    onTap: () -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val longHold by rememberUpdatedState(onLongHold)
    val can by rememberUpdatedState(canHold)
    val holding by rememberUpdatedState(onHolding)
    val touched by rememberUpdatedState(onPressed)
    var pressed by remember { mutableStateOf(false) }
    val goLiveLabel = stringResource(holdLabel)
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
                touched(true)
                try {
                    var timedOut = true
                    val up = withTimeoutOrNull(holdMs) { waitForUpOrCancellation().also { timedOut = false } }
                    when {
                        up != null -> { up.consume(); tap() }
                        !timedOut -> Unit // the gesture was cancelled
                        hold != null -> {
                            val first = can()
                            if (first) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                hold?.invoke()
                                if (longHold != null) holding(true)
                            }
                            var released = longHold == null
                            if (!released) {
                                withTimeoutOrNull(if (first) AFTER_HOLD_MS else longHoldMs - holdMs) {
                                    val late = waitForUpOrCancellation()
                                    released = true
                                    late?.consume()
                                    if (late != null && !first) tap()
                                }
                            }
                            if (!released) {
                                holding(false)
                                haptic.performHapticFeedback(SWITCHED_OFF)
                                longHold?.invoke()
                                waitForUpOrCancellation()?.consume()
                            }
                        }
                        else -> waitForUpOrCancellation()?.let { it.consume(); tap() }
                    }
                } finally {
                    pressed = false
                    touched(false)
                    holding(false)
                }
            }
        }
}

/** felt differently from the first tick; phones before Android 11 have only that one */
private val SWITCHED_OFF = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackType.Reject else HapticFeedbackType.LongPress
