package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** A row of a drum has passed. */
internal val DRUM_TICK = HapticFeedbackType.SegmentFrequentTick

/** Something is chosen or pressed. Both are the feedback of the system: the phone's own switch rules them. */
internal val CHOICE_TICK = HapticFeedbackType.SegmentTick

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
