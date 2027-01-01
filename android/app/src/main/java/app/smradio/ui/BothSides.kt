package app.smradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R

/** On which side of a phone lying on its side the buttons are: one choice for everything that has two sides (D-270). */
object ButtonSide {
    var left by mutableStateOf(false)
    /** writes it down */
    var keep: (Boolean) -> Unit = {}
    fun put(onLeft: Boolean) { if (left != onLeft) { left = onLeft; keep(onLeft) } }
}

/** How wide the controls beside the picture are, in dp. */
internal fun controlsWide(wide: Float): Float = (wide * 0.355f).coerceIn(280f, 340f)

/**
 * A screen on its side: the picture, and all that is pressed beside it, on the side the listener has chosen. Neither goes
 * under the camera or the bar of the system; the other side only moves over, nothing in it begins anew.
 */
@Composable
internal fun BothSides(picture: @Composable BoxScope.() -> Unit, modifier: Modifier = Modifier, controls: @Composable BoxScope.() -> Unit) {
    val safe = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))) {
        val wide = controlsWide(maxWidth.value).dp
        val left = ButtonSide.left
        Box(Modifier.offset(x = if (left) wide else 0.dp).width(maxWidth - wide).fillMaxHeight().clipToBounds().testTag(SIDE_PICTURE), content = picture)
        Box(Modifier.offset(x = if (left) 0.dp else maxWidth - wide).width(wide).fillMaxHeight().background(Bg).windowInsetsPadding(safe.only(WindowInsetsSides.Bottom)).testTag(SIDE_CONTROLS), content = controls)
    }
}

/** The controls one under another: what is above and below always stands, only the middle is scrolled. */
@Composable
internal fun SideColumn(top: @Composable () -> Unit, modifier: Modifier = Modifier, /** keeps what is under the top aside of something else */ beside: Modifier = Modifier, foot: @Composable ColumnScope.() -> Unit, middle: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        top()
        Column(Modifier.weight(1f).then(beside).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp).testTag(SIDE_MIDDLE), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), content = middle)
        Column(beside.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp).testTag(SIDE_FOOT), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), content = foot)
    }

/** The other side, the frame close or the whole video, and the cross. [close] null: there is nothing to look at closer. */
@Composable
internal fun SideTop(close: Boolean?, onClose: (Boolean) -> Unit, onShut: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = SIDE_TOP), verticalAlignment = Alignment.CenterVertically) {
    val swap = stringResource(R.string.side_swap)
    val now = stringResource(if (ButtonSide.left) R.string.side_left else R.string.side_right)
    Box(Modifier.size(48.dp).semantics { contentDescription = swap; stateDescription = now }.clickable(role = Role.Button) { ButtonSide.put(!ButtonSide.left) }, contentAlignment = Alignment.Center) {
        val color = Sand
        Canvas(Modifier.size(20.dp, 16.dp)) { arrow(color, 0f, size.width, size.height * 0.25f); arrow(color, size.width, 0f, size.height * 0.75f) }
    }
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        if (close != null) Row(Modifier.clickable(role = Role.Button) { onClose(!close) }.heightIn(min = 48.dp).padding(horizontal = 8.dp).testTag(SIDE_CLOSE), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val color = Lit
            Canvas(Modifier.size(13.dp)) { corners(color) }
            Text(stringResource(if (close) R.string.view_whole else R.string.view_close), color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val name = stringResource(R.string.close)
    Box(Modifier.size(48.dp).semantics { contentDescription = name }.clickable(role = Role.Button, onClick = onShut), contentAlignment = Alignment.Center) { Text("✕", color = Sand, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}

private fun DrawScope.arrow(color: Color, from: Float, to: Float, y: Float) {
    val line = 2.dp.toPx()
    val back = if (to > from) -4.dp.toPx() else 4.dp.toPx()
    drawLine(color, Offset(from, y), Offset(to, y), line)
    for (side in listOf(-1, 1)) drawLine(color, Offset(to, y), Offset(to + back, y + side * 4.dp.toPx()), line)
}

/** From corner to corner with two arrows: bigger and back. */
private fun DrawScope.corners(color: Color) {
    val line = 2.dp.toPx()
    val w = size.width
    val a = w * 0.42f
    drawLine(color, Offset(0f, w), Offset(w, 0f), line)
    drawLine(color, Offset(w, 0f), Offset(w - a, 0f), line); drawLine(color, Offset(w, 0f), Offset(w, a), line)
    drawLine(color, Offset(0f, w), Offset(a, w), line); drawLine(color, Offset(0f, w), Offset(0f, w - a), line)
}

internal val SIDE_TOP: Dp = 48.dp
internal const val SIDE_PICTURE = "side-picture"
internal const val SIDE_CONTROLS = "side-controls"
internal const val SIDE_MIDDLE = "side-middle"
internal const val SIDE_FOOT = "side-foot"
internal const val SIDE_CLOSE = "side-close"
