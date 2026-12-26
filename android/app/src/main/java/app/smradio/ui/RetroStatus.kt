package app.smradio.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import kotlin.math.roundToInt

/**
 * The system status bar is hidden (its white icons do not fit the CRT look and cannot be recoloured),
 * so the content keeps the room of the status bar / camera cut-out at the top...
 */
@Composable
fun Modifier.topInset(): Modifier = this.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))

/**
 * ...and the app draws its own line, in amber: the navigation, the network, the time, the battery, the percent. All of
 * them are exactly as high ([lineHigh]) and stand on one line. The digits are segments when those are on, else dots
 * like the signs. [look]: 0 with all of them, 1 without the percent, 2 without the navigation too.
 */
@Composable
private fun RetroStatus(now: ClockAndBattery, look: Int, modifier: Modifier = Modifier) {
    val phone = now.phone
    val high = lineHigh()
    val style = LocalSegments.current
    val digits = if (style == SegmentStyle.OFF) Sand else Color(style.argb)
    val gap = with(LocalDensity.current) { (high * SIGN_GAP).roundToInt().toDp() }
    Row(modifier.onTopLine(high), horizontalArrangement = Arrangement.spacedBy(gap)) {
        if (phone.gps && look < 2) Sign(Glyph.SATELLITE, high, stringResource(R.string.board_gps_on))
        Sign(phone.net.glyph, high, stringResource(phone.net.label))
        Box(Modifier.testTag("clock-time").semantics { text = AnnotatedString(now.time) }) { LineDigits(now.time, high, digits, style) }
        phone.battery?.let { charge ->
            val name = stringResource(if (phone.charging) R.string.sign_battery_charging else R.string.sign_battery)
            DotsHigh({ Glyph.battery(now.cells()) }, high, now.batteryColor, Modifier.semantics { contentDescription = name })
            if (look < 1) {
                val color = if (now.low) ErrorRed else digits
                Row(Modifier.semantics { text = AnnotatedString("$charge%") }) {
                    if (style == SegmentStyle.OFF) LineDigits("$charge%", high, color, style)
                    else {
                        LineDigits("$charge", high, color, style)
                        DotsHigh({ DotDigits.PERCENT }, high, color, Modifier.padding(start = with(LocalDensity.current) { (high * PERCENT_GAP).roundToInt().toDp() }))
                    }
                }
            }
        }
    }
}

@Composable
private fun Sign(glyph: Glyph, high: Int, name: String) = DotsHigh({ glyph.rows }, high, Sand, Modifier.semantics { contentDescription = name })

/** [text] exactly [high] pixels high and without the empty margins of the font, so the gaps around it are the visible ones. */
@Composable
private fun LineDigits(text: String, high: Int, color: Color, style: SegmentStyle) {
    if (style == SegmentStyle.OFF) return DotsHigh({ DotDigits.rows(text) }, high, color)
    val size = with(LocalDensity.current) { high.toFloat().toSp() }
    Box(
        Modifier.clearAndSetSemantics {}.layout { measurable, _ ->
            val p = measurable.measure(Constraints())
            val side = (high * SEGMENT_SIDE).roundToInt()
            layout(p.width - 2 * side, high) { p.place(-side, (high - p.height) / 2) }
        },
    ) { Segments(text, size, color, SegmentStyle.light(false), under = SegmentStyle.UNDER_LINE) }
}

/** The height of the line in pixels: nine whole dots, about 11 dp; with big letters of the system up to 1.3 of that. */
@Composable
private fun lineHigh(): Int = with(LocalDensity.current) { (LINE_HIGH.toPx() * fontScale.coerceIn(0.85f, 1.3f) / 9).roundToInt().coerceAtLeast(1) * 9 }

/** Puts what is [high] pixels high on the first line of the screen, where the texts of the home screen stand too. */
private fun Modifier.onTopLine(high: Int): Modifier = layout { measurable, limits ->
    val p = measurable.measure(limits)
    val letters = LINE_TEXT.toPx()
    val base = (letters * LINE_BASE).roundToInt().coerceAtLeast(high)
    layout(p.width, (letters * LINE_BOX).roundToInt().coerceAtLeast(base), mapOf(FirstBaseline to base)) { p.place(0, base - high) }
}

/** The name of the radio at the left of the line: its capitals are as high as the digits and stand on the same line. */
@Composable
private fun Brand(look: Int, shown: Boolean) {
    val high = lineHigh()
    val size = with(LocalDensity.current) { (high / CAPITAL).toSp() }
    val glow = if (CrtFx.level >= 1) Shadow(Sand.copy(alpha = 0.45f), Offset.Zero, 9f) else null
    Text(
        BRANDS[look], maxLines = 1, softWrap = false,
        style = TextStyle(
            color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, letterSpacing = 0.sp, shadow = glow,
            // a little narrower than usual: all of it stands between the edge and the camera
            textGeometricTransform = TextGeometricTransform(scaleX = BRAND_NARROW),
        ),
        // the title is on every screen already and the radio in the address leads home: it is not read aloud
        modifier = Modifier.clearAndSetSemantics { if (shown) testTag = "brand" },
    )
}

/** The name alone, on a screen without the clock. */
@Composable
internal fun BrandLine() = Brand(0, true)

/** How high a capital letter of the monospace font is, in its size. */
private val CAPITAL: Float by lazy {
    val box = Rect()
    Paint().apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textSize = 1000f }.getTextBounds("H", 0, 1, box)
    box.height() / 1000f
}

/** The place the clock takes in the right corner, in pixels; [right]: where the texts of the line may end. */
internal data class ClockBox(val left: Int, val right: Int, val top: Int, val bottom: Int, val baseline: Int)

/** Where the one clock of [WithClock] stands; read by the top lines while they are laid out. */
internal class ClockPlace {
    var box by mutableStateOf<ClockBox?>(null)
    var look by mutableIntStateOf(0)

    /** the name of the radio is at the left: every screen begins under the line */
    var brand by mutableStateOf(false)
    var brandLook by mutableIntStateOf(0)

    /** opens the board of the phone's state ([StatusBoard]) */
    var openBoard: () -> Unit = {}
}

internal val LocalClockPlace = staticCompositionLocalOf { ClockPlace() }

/** The landscape has clocks of its own. */
internal fun clockShown(landscape: Boolean) = !landscape

/** The name of the radio stands left of the clock on the screens inside; the home screen has it big, the text page needs the line for itself. */
internal fun brandShown(landscape: Boolean, nav: BackStack) = !landscape && nav.canGoBack && (nav.inCar || nav.top != Destination.Lyrics && nav.top != Destination.LyricsReader)

/**
 * The line of the clock over the [content]: one for all the screens, so it neither moves nor blinks when they change. It
 * is measured first and says where it stands ([LocalClockPlace]); the top lines leave that place free. [brand]: the name
 * of the radio is at the left, the press on it is [onBrand]. Not [pressed] in the car.
 */
@Composable
internal fun WithClock(shown: Boolean, brand: Boolean = false, onBrand: () -> Unit = {}, pressed: Boolean = true, alarm: BoardAlarm? = null, content: @Composable () -> Unit) {
    val place = remember { ClockPlace() }
    var board by rememberTurnSaved("board") { false }
    place.openBoard = { board = true; DebugLog.i("UI", "табло: открыто нажатием на часы") }
    place.brand = brand
    if (board) StatusBoard(phoneState(), alarm?.let { a -> BoardAlarm(a.time) { board = false; a.onOpen() } }, onClose = { board = false })
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    val slots = listOf(
        content, { if (shown) Clocks(place) }, { if (shown && pressed) ClockPress { place.openBoard() } },
        { if (shown && brand) for (look in BRANDS.indices) Brand(look, look == place.brandLook) },
        { if (shown && brand && pressed) Spacer(Modifier.clickable(interactionSource = null, indication = null, onClick = onBrand).clearAndSetSemantics { testTag = "brand-press" }) },
    )
    CompositionLocalProvider(LocalClockPlace provides place) {
        Layout(contents = slots) { (screen, clocks, presses, names, namePress), limits ->
            val free = Constraints(maxWidth = limits.maxWidth)
            val looks = clocks.map { it.measure(free) }
            val margin = CLOCK_SIDE.roundToPx()
            val top = CLOCK_TOP.roundToPx()
            val gap = CLOCK_GAP.roundToPx()
            val spot = if (looks.isEmpty()) null else ClockSpot.place(limits.maxWidth, margin, gap, cuts, top + looks[0].height, looks.map { it.width })
            val clock = spot?.let { looks[it.look] }
            place.box = clock?.let { ClockBox(spot.left, limits.maxWidth - margin, top, top + it.height, it[FirstBaseline]) }
            if (spot != null) place.look = spot.look
            val brands = names.map { it.measure(Constraints()) }
            val at = if (clock == null || brands.isEmpty()) null else BrandSpot.place(margin, gap, spot.left, cuts, top + clock.height, brands.map { it.width })
            place.brandLook = at?.look ?: -1
            val under = screen.map { it.measure(limits) }
            layout(limits.maxWidth, limits.maxHeight) {
                under.forEach { it.place(0, 0) }
                clock?.place(spot.left, top)
                // the signs are small: the press is taken a little around them too
                val around = CLOCK_AROUND.roundToPx()
                if (clock != null) {
                    val left = spot.left - around
                    presses.forEach { it.measure(Constraints.fixed(limits.maxWidth - left, top + clock.height + around)).place(left, 0) }
                }
                if (clock != null && at != null) {
                    val name = brands[at.look]
                    name.place(at.left, top + clock[FirstBaseline] - name[FirstBaseline])
                    namePress.forEach { it.measure(Constraints.fixed(minOf(at.left + name.width + around, spot.left - around), top + clock.height + around)).place(0, 0) }
                }
            }
        }
    }
}

/** The press on the clock opens the board; holding it does nothing. */
@Composable
private fun ClockPress(onPress: () -> Unit) {
    val say = stringResource(R.string.board_open)
    Spacer(Modifier.pressBoard(onPress).clearAndSetSemantics { testTag = "clock-press"; contentDescription = say; role = Role.Button; onClick(say) { onPress(); true } })
}

internal fun Modifier.pressBoard(onPress: () -> Unit): Modifier =
    combinedClickable(interactionSource = null, indication = null, hapticFeedbackEnabled = false, onLongClick = {}, onClick = onPress)

/** The looks of the clock, of which one is placed; the others must not be read aloud either. */
@Composable
private fun Clocks(place: ClockPlace) {
    val now = clockAndBattery()
    for (look in 0 until LOOKS) RetroStatus(now, look, if (look == place.look) Modifier.testTag("clock") else Modifier.clearAndSetSemantics {})
}

/** Keeps the place of the clock in the first line of the home screen, on the same baseline. */
@Composable
internal fun ClockRoom(modifier: Modifier = Modifier) {
    val place = LocalClockPlace.current
    Layout(modifier) { _, _ ->
        val b = place.box
        if (b == null) layout(0, 0) {} else layout(b.right - b.left, b.bottom - b.top, mapOf(FirstBaseline to b.baseline)) {}
    }
}

internal val CLOCK_SIDE = 16.dp
internal val CLOCK_TOP = 4.dp
private val CLOCK_GAP = 4.dp
private val CLOCK_AROUND = 8.dp
private const val LOOKS = 3

private val BRANDS = listOf("SANTA MONICA RADIO", "SANTA MONICA")
private const val BRAND_NARROW = 0.78f

private val LINE_HIGH = 11.dp
/** the box of the line and its base in it are those of a usual text of this size: the home screen stands by them */
private val LINE_TEXT = 13.sp
private const val LINE_BOX = 1.85f
private const val LINE_BASE = 1.27f
/** in heights of the line: the gap between the signs, before the percent sign, and the empty side of a segment digit */
private const val SIGN_GAP = 0.6f
private const val PERCENT_GAP = 0.18f
private const val SEGMENT_SIDE = 0.099f

/** [topInset] of a screen without a top line of its own (the car): not higher than the letters of the clock end. */
@Composable
internal fun Modifier.topInsetUnderClock(): Modifier {
    val place = LocalClockPlace.current
    val insets = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    return topInset().layout { measurable, limits ->
        val more = place.box?.let { it.top + it.baseline + 2.dp.roundToPx() - insets.getTop(this) }?.coerceAtLeast(0) ?: 0
        val p = measurable.measure(limits.offset(vertical = -more))
        layout(p.width, p.height + more) { p.place(0, more) }
    }
}

/** Height of the band at the very top that the camera cut-out (or the status bar) takes. */
@Composable
fun topBandHeight(): Dp {
    val d = LocalDensity.current
    return with(d) { maxOf(WindowInsets.statusBars.getTop(d), WindowInsets.displayCutout.getTop(d)).toDp() }
}
