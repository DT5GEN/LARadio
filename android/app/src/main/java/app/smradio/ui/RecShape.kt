package app.smradio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CornerRounding
import androidx.compose.foundation.shape.MorphPolygonShape
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** The shape of the REC button: like its neighbours at rest, turning into a stop sign while it records. */
@Composable
internal fun rememberRecShape(recording: Boolean): Shape {
    val on = animateFloatAsState(if (recording) 1f else 0f, tween(MORPH_MS), label = "rec")
    return remember { recShape { on.value } }
}

/**
 * [progress] 0: round corners, 1: cut ones. Both are octagons, so each corner turns into its own and the button keeps
 * its balance on the way: a corner cut by R(2 - √2) and rounded by R is exactly the round corner of radius R.
 */
internal fun recShape(progress: () -> Float): Shape = MorphPolygonShape(
    PolygonShape { polygon(octagon(size, ROUND.toPx() * (2f - sqrt(2f))), rounding = CornerRounding.dp(ROUND)) },
    PolygonShape { polygon(octagon(size, size.height * 0.3f), rounding = CornerRounding.dp(1.dp)) },
    progress,
)

private fun octagon(size: Size, cut: Float): List<Offset> {
    val w = size.width
    val h = size.height
    return listOf(
        Offset(cut, 0f), Offset(w - cut, 0f), Offset(w, cut), Offset(w, h - cut),
        Offset(w - cut, h), Offset(cut, h), Offset(0f, h - cut), Offset(0f, cut),
    )
}

/** the corners of the other buttons */
private val ROUND = 8.dp
private const val MORPH_MS = 350
