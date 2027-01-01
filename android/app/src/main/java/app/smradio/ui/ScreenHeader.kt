package app.smradio.ui

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import app.smradio.R

/** The holes of the camera in the window; null: asked from the window itself. */
internal val LocalCameraRects = compositionLocalOf<List<IntRect>?> { null }

@Composable
internal fun cameraRects(): List<IntRect> {
    val above = LocalBarAbove.current
    LocalCameraRects.current?.let { return it.under(above) }
    val view = LocalView.current
    // the inset is a state: the holes are read again when the window gets its insets or is turned
    val inset = WindowInsets.displayCutout.getTop(LocalDensity.current)
    val turned = LocalConfiguration.current
    return remember(view, inset, turned) {
        ViewCompat.getRootWindowInsets(view)?.displayCutout?.boundingRects.orEmpty().map { IntRect(it.left, it.top, it.right, it.bottom) }
    }.under(above)
}

/** As the content sees them that begins [above] pixels lower. */
private fun List<IntRect>.under(above: Int) = if (above == 0) this else mapNotNull { r -> r.translate(0, -above).takeIf { it.bottom > 0 }?.let { it.copy(top = it.top.coerceAtLeast(0)) } }

@Composable
internal fun isLandscape(): Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/**
 * The top line of a portrait screen: "back", the title right after it and [end] at the right edge, all level with the
 * camera; when the title or [end] does not fit beside the camera, the line stands below it. The clock in the right
 * corner ([WithClock]) stays free: [end] stands under it. [start] replaces "back". A screen with an address
 * ([LocalScreenPath]) has it instead ([AddressLine]), also in landscape.
 */
@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = TextMain,
    back: String = stringResource(R.string.back_caps),
    start: (@Composable () -> Unit)? = null,
    /** in the address: a page inside the screen has the screen itself before it */
    within: Crumb.Screen? = null,
    end: (@Composable () -> Unit)? = null,
) {
    val path = LocalScreenPath.current
    if (path != null && start == null) return AddressLine(path, title, color, modifier, within, end)
    val atEnd = endWithClock(end)
    // choosing takes the line of the address, at the same height; so does every line under the name of the radio
    val addressed = path != null || LocalClockPlace.current.brand
    val begin: @Composable () -> Unit = start ?: { BackLabel(back, onBack) }
    val measurer = rememberTextMeasurer()
    // the font of the theme, the same one the title is measured with
    val font = LocalTextStyle.current
    val rects = cameraRects()
    val clock = LocalClockPlace.current
    // the bar of the system is either gone or above all of this ([UnderSystemBar])
    val statusBar = 0
    val inset = maxOf(cameraTop(), rects.maxOfOrNull { it.bottom } ?: 0)
    SubcomposeLayout(modifier.fillMaxWidth()) { limits ->
        val free = Constraints(maxWidth = limits.maxWidth)
        val left = subcompose("start") { Box(Modifier.heightIn(min = LINE).padding(start = SIDE_START), contentAlignment = Alignment.Center) { begin() } }.map { it.measure(free) }
        val startW = (left.maxOfOrNull { it.width } ?: 0) + TITLE_GAP.roundToPx()
        val right = if (atEnd == null) emptyList() else {
            subcompose("end") { Box(Modifier.heightIn(min = LINE).padding(end = SIDE_END), contentAlignment = Alignment.Center) { atEnd() } }
                .map { it.measure(free) }
        }
        val endW = right.maxOfOrNull { it.width } ?: 0
        val top = if (addressed) PathFit.top(statusBar, clock.box?.bottom ?: 0, inset, SLACK.roundToPx()) else statusBar
        val place = HeaderFit.place(
            width = limits.maxWidth, statusBar = top, inset = if (addressed) top else inset,
            cuts = if (addressed) emptyList() else rects.map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) },
            gap = CAMERA_GAP.roundToPx(), start = startW,
            titles = SIZES.map { measurer.measure(title, font.sized(it), maxLines = 1, softWrap = false, density = this).size.width },
            end = endW, clock = clock.box?.takeIf { !addressed }?.let { HeaderFit.Cut(it.left, 0, limits.maxWidth, it.bottom) },
        )
        val name = subcompose("title") {
            Text(title, color = color, style = font.sized(SIZES[place.size]), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }.map { it.measure(Constraints(maxWidth = place.titleRoom)) }
        val line = maxOf(LINE.roundToPx(), (left + name + right).maxOfOrNull { it.height } ?: 0)
        val under = if (place.endBelow) right.maxOf { it.height } else 0
        layout(limits.maxWidth, place.top + line + under) {
            left.forEach { it.placeRelative(0, place.top + (line - it.height) / 2) }
            name.forEach { it.placeRelative(startW, place.top + (line - it.height) / 2) }
            right.forEach { it.placeRelative(limits.maxWidth - it.width, place.top + if (place.endBelow) line else (line - it.height) / 2) }
        }
    }
}

@Composable
private fun BackLabel(text: String, onBack: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onBack).heightIn(min = LINE).padding(horizontal = BACK_PAD),
    contentAlignment = Alignment.Center,
) {
    Text(text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
}

/**
 * A whole screen under the top line. Landscape without an address keeps its own look: the small "back" here and the big
 * title, which scrolls with the rest ([ScrolledTitle]).
 */
@Composable
internal fun HeadedScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    end: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        if (isLandscape() && LocalScreenPath.current == null) {
            Row(Modifier.fillMaxWidth().topInset().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.back), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).clickable(onClick = onBack).padding(vertical = 12.dp, horizontal = 4.dp),
                )
                endWithClock(end)?.invoke()
            }
        } else ScreenHeader(title, onBack, end = end)
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), content = content)
    }
}

/** The title inside the content: only in landscape without an address, otherwise it stands in the top line. */
@Composable
internal fun ScrolledTitle(text: String) {
    if (isLandscape() && LocalScreenPath.current == null) Text(text, color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
}

/** Lets the top line reach the edges of the screen from inside a column with [side] margins. */
internal fun Modifier.overMargins(side: Dp): Modifier = layout { measurable, limits ->
    val px = side.roundToPx()
    val wide = measurable.measure(limits.copy(minWidth = 0, maxWidth = limits.maxWidth + 2 * px))
    layout(limits.maxWidth, wide.height) { wide.placeRelative(-px, 0) }
}

private fun TextStyle.sized(size: Int) = copy(fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp)

/** the sizes of the title in sp, from the biggest; beside the camera the first one is not used */
private val SIZES = listOf(24, 20, 18, 16)
private val LINE = 48.dp
private val SIDE_START = 8.dp
private val SIDE_END = 12.dp
private val BACK_PAD = 4.dp
private val TITLE_GAP = 4.dp
/** the room around the camera and before the right part */
private val CAMERA_GAP = 4.dp
