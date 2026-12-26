package app.smradio.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/** A row of a drum has passed. */
internal val DRUM_TICK = HapticFeedbackType.SegmentFrequentTick

/** Something is chosen or pressed. Both are the feedback of the system: the phone's own switch rules them. */
internal val CHOICE_TICK = HapticFeedbackType.SegmentTick

/** The dial of the genres stands: a little stronger than the clicks on the way. */
internal val STOP_TICK = HapticFeedbackType.VirtualKey

/**
 * The ticks of Android 14 ([DRUM_TICK], [CHOICE_TICK]) are taken by a Samsung and not felt: its service of vibration
 * plays nothing for them. The older ones of the same strength are felt on every phone.
 */
private class FeltHaptics(private val view: View, private val rest: HapticFeedback) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        when (hapticFeedbackType) {
            DRUM_TICK -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            CHOICE_TICK -> view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            else -> rest.performHapticFeedback(hapticFeedbackType)
        }
    }
}

@Composable
internal fun rememberFeltHaptics(): HapticFeedback {
    val view = LocalView.current
    val rest = LocalHapticFeedback.current
    return remember(view, rest) { FeltHaptics(view, rest) }
}

/** One light click under the finger that has chosen. */
@Composable
internal fun rememberChoiceTick(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { { haptic.performHapticFeedback(CHOICE_TICK) } }
}

/** [press] with a light click. */
@Composable
internal fun ticking(press: () -> Unit): () -> Unit {
    val tick = rememberChoiceTick()
    return { tick(); press() }
}
