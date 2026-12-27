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
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
 * like the signs. [look]: 0 with all of them, 1 the same but closer together, 2 without the percent, 3 without the
 * navigation too.
 */
@Composable
private fun RetroStatus(now: ClockAndBattery, look: Int, modifier: Modifier = Modifier) {
    val phone = now.phone
    val high = lineHigh()
    val style = LocalSegments.current
    val digits = if (style == SegmentStyle.OFF) Sand else Color(style.argb)
    val gap = with(LocalDensity.current) { (high * if (look < 1) SIGN_GAP else SIGN_GAP_LEAST).roundToInt().toDp() }
    Row(modifier.onTopLine(high), horizontalArrangement = Arrangement.spacedBy(gap)) {
        if (phone.gps && look < 3) Sign(Glyph.satellite(high), high, stringResource(R.string.board_gps_on))
        Sign(phone.net.glyph, high, stringResource(phone.net.label))
        Box(Modifier.testTag("clock-time").semantics { text = AnnotatedString(now.time) }) { LineDigits(now.time, high, digits, style) }
        phone.battery?.let { charge ->
            val name = stringResource(if (phone.charging) R.string.sign_battery_charging else R.string.sign_battery)
            DotsHigh({ Glyph.battery(now.cells()) }, high, now.batteryColor, Modifier.semantics { contentDescription = name }, tail = 1)
            if (look < 2) {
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
    // every digit by itself: then it is even on both sides
    if (style == SegmentStyle.OFF) return Row(horizontalArrangement = Arrangement.spacedBy(with(LocalDensity.current) { (high / 9f).roundToInt().toDp() })) {
        for (sign in DotDigits.signs(text)) DotsHigh({ sign }, high, color)
    }
    val size = with(LocalDensity.current) { high.toFloat().toSp() }
    Box(
        Modifier.clearAndSetSemantics {}.layout { measurable, _ ->
            val p = measurable.measure(Constraints())
            val side = (high * SEGMENT_SIDE).roundToInt()
            layout(p.width - 2 * side, high) { p.place(-side, (high - p.height) / 2) }
        },
    ) { Segments(text, size, color, SegmentStyle.light(false), under = SegmentStyle.UNDER_LINE) }
}

/** The height of the line in pixels; with big letters of the system up to 1.3 of the usual one. Its nine rows of dots need not be whole pixels ([DotGrid]). */
@Composable
private fun lineHigh(): Int = with(LocalDensity.current) { (LINE_HIGH.toPx() * fontScale.coerceIn(0.85f, 1.3f)).roundToInt().coerceAtLeast(9) }

/** Puts what is [high] pixels high on the first line of the screen, where the texts of the home screen stand too. */
private fun Modifier.onTopLine(high: Int): Modifier = layout { measurable, limits ->
    val p = measurable.measure(limits)
    val letters = LINE_TEXT.toPx()
    val base = (letters * LINE_BASE).roundToInt().coerceAtLeast(high)
    layout(p.width, (letters * LINE_BOX).roundToInt().coerceAtLeast(base), mapOf(FirstBaseline to base)) { p.place(0, base - high) }
}

/**
 * What stands at the left of the line of the clock: the name of the radio inside, the city on the home screen. Both have
 * the same letters: the biggest in which either of the two fits in the room there, but not higher than the digits. When
 * there is too little of it, [short]; when that does not fit either, nothing.
 */
@Composable
internal fun TopName(text: String, short: String, modifier: Modifier = Modifier) {
    val most = lineHigh() / CAPITAL
    val font = LocalTextStyle.current.merge(TextStyle(color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = NAME_AIR, platformStyle = PlatformTextStyle(includeFontPadding = false)))
    val measurer = rememberTextMeasurer()
    val lines = listOf(listOf(BRAND, T.TAGLINE), listOf(BRAND_SHORT, T.TAGLINE_SHORT))
    val density = LocalDensity.current
    val wide = remember(lines, font, density) {
        lines.map { pair -> pair.maxOf { measurer.measure(it, font.copy(fontSize = with(density) { 100f.toSp() }), maxLines = 1, softWrap = false, density = density).size.width } / 100f }
    }
    SubcomposeLayout { limits ->
        // the letters are laid out in whole pixels at the ends
        val fit = NameFit.of(limits.maxWidth - 2, wide[0], wide[1], NAME_LEAST.toPx(), most) ?: return@SubcomposeLayout layout(0, 0) {}
        val line = subcompose(fit) {
            Text(if (fit.short) short else text, modifier, style = font.copy(fontSize = with(LocalDensity.current) { fit.size.toSp() }), maxLines = 1, softWrap = false)
        }.first().measure(Constraints())
        layout(line.width, line.height, mapOf(FirstBaseline to line[FirstBaseline])) { line.place(0, 0) }
    }
}

/** The name alone, on a screen without the clock; [side]: how far from the edges of the screen the line stands already. */
@Composable
internal fun BrandLine(side: Dp) {
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    // the title is on every screen already: it is not read aloud
    Layout({ TopName(BRAND, BRAND_SHORT, Modifier.clearAndSetSemantics { testTag = "brand" }) }) { names, limits ->
        val room = NameRoom.of(CLOCK_SIDE.roundToPx(), CLOCK_GAP.roundToPx(), limits.maxWidth + (side * 2 - CLOCK_SIDE).roundToPx(), cuts, (CLOCK_TOP + LINE_HIGH * 2).roundToPx())
        val name = names.first().measure(Constraints(maxWidth = room.width))
        layout(limits.maxWidth, name.height) { name.place(room.left - side.roundToPx(), 0) }
    }
}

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

    /** the room for it; the first line of the home screen stands there too */
    var name by mutableStateOf<NameRoom?>(null)

    /** the clock stands in the top line of the screen itself ([HeaderClock]) */
    var inHeader by mutableStateOf(false)

    /** the press on the clock: opens the alarm, or the board of the phone's state ([StatusBoard]) when the hidden menu says so */
    var press: () -> Unit = {}

    /** what it does, for reading aloud */
    var presses by mutableIntStateOf(R.string.alarm_open)
}

internal val LocalClockPlace = staticCompositionLocalOf { ClockPlace() }

/** What stands around a screen. */
internal enum class Frame {
    /** the player: under the screen, or at its side with the clock */
    PANEL,
    /** the car screen has all of its own */
    CAR,
    /** nothing: the whole room is for the screen */
    BARE,
}

internal fun frameOf(nav: BackStack): Frame = when {
    nav.top == Destination.CarRecordings || nav.inCar && nav.top == Destination.Forecast -> Frame.BARE
    nav.inCar -> Frame.CAR
    nav.top == Destination.Globe || nav.top == Destination.Alarm -> Frame.BARE
    else -> Frame.PANEL
}

/** On its side a screen without the panel and its clock has the clock in its top line. */
internal fun headerClockShown(landscape: Boolean, nav: BackStack) = landscape && frameOf(nav) == Frame.BARE

/** The landscape has clocks of its own. */
internal fun clockShown(landscape: Boolean) = !landscape

/** The name of the radio stands left of the clock on the screens inside; the home screen has it big, the text page needs the line for itself. */
internal fun brandShown(landscape: Boolean, nav: BackStack) = !landscape && nav.canGoBack && (nav.inCar || nav.top != Destination.Lyrics && nav.top != Destination.LyricsReader)

/**
 * The line of the clock over the [content]: one for all the screens, so it neither moves nor blinks when they change. It
 * is measured first and says where it stands ([LocalClockPlace]); the top lines leave that place free. [brand]: the name
 * of the radio is at the left, the press on it is [onBrand]. Not [pressed] in the car. The press on the clock opens the
 * [alarm]; with [board] the board of the phone, where the alarm is a line. The sign of an update ([LocalUpdateSign]) stands
 * left of the clock, the bell of a set alarm ([LocalBellSign]) between them: the name gives them room, the clock does not.
 */
@Composable
internal fun WithClock(shown: Boolean, brand: Boolean = false, onBrand: () -> Unit = {}, pressed: Boolean = true, alarm: BoardAlarm? = null, board: Boolean = false, inHeader: Boolean = false, content: @Composable () -> Unit) {
    val place = remember { ClockPlace() }
    var open by rememberTurnSaved("board") { false }
    place.press = { if (board) { open = true; DebugLog.i("UI", "табло: открыто нажатием на часы") } else alarm?.onOpen() }
    place.presses = if (board) R.string.board_open else R.string.alarm_open
    place.brand = brand
    place.inHeader = inHeader
    if (board && open) StatusBoard(phoneState(), alarm?.let { a -> BoardAlarm(a.time) { open = false; a.onOpen() } }, onClose = { open = false })
    val cuts = cameraRects().map { HeaderFit.Cut(it.left, it.top, it.right, it.bottom) }
    val update = LocalUpdateSign.current
    val bell = LocalBellSign.current
    val slots = listOf(
        content, { if (shown) Clocks(place) }, { if (shown && pressed) ClockPress(stringResource(place.presses)) { place.press() } },
        { if (shown && brand) TopName(BRAND, BRAND_SHORT, Modifier.clearAndSetSemantics { testTag = "brand" }) },
        { if (shown && brand && pressed) Spacer(Modifier.clickable(interactionSource = null, indication = null, onClick = onBrand).clearAndSetSemantics { testTag = "brand-press" }) },
        { if (shown && update != null) { UpdateGlyph(lineHigh(), update.moves, Modifier.testTag("update-sign")); UpdatePress(update) } },
        { if (shown && bell != null) { BellGlyph(lineHigh(), Modifier.testTag("bell-sign")); BellPress(bell) } },
    )
    CompositionLocalProvider(LocalClockPlace provides place) {
        Layout(contents = slots) { measurables, limits ->
            val (screen, clocks, presses, names, namePress) = measurables
            val free = Constraints(maxWidth = limits.maxWidth)
            val looks = clocks.map { it.measure(free) }
            val margin = CLOCK_SIDE.roundToPx()
            val top = CLOCK_TOP.roundToPx()
            val gap = CLOCK_GAP.roundToPx()
            val spot = if (looks.isEmpty()) null else ClockSpot.place(limits.maxWidth, margin, gap, cuts, top + looks[0].height, looks.map { it.width })
            val clock = spot?.let { looks[it.look] }
            place.box = clock?.let { ClockBox(spot.left, limits.maxWidth - margin, top, top + it.height, it[FirstBaseline]) }
            if (spot != null) place.look = spot.look
            val updates = measurables[5]
            val disk = if (clock == null) null else updates.firstOrNull()?.measure(Constraints())
            val ringer = if (clock == null) null else measurables[6].firstOrNull()?.measure(Constraints())
            fun left(of: Int, wide: Int) = SignSpot.left(of, wide, margin, SIGN_ASIDE.roundToPx(), cuts, top + clock!!.height)
            // the bell is next to the clock, but gives way to the disk when there is room for one of them
            val bellLeft = ringer?.let { left(spot!!.left, it.width) }?.takeIf { disk == null || left(it, disk.width) != null }
            val diskLeft = disk?.let { left(bellLeft ?: spot!!.left, it.width) }
            val signs = diskLeft ?: bellLeft ?: spot?.left ?: 0
            val room = clock?.let { NameRoom.of(margin, gap, signs, cuts, top + it.height) }
            place.name = room
            val name = room?.let { r -> names.firstOrNull()?.measure(Constraints(maxWidth = r.width)) }?.takeIf { it.width > 0 }
            val under = screen.map { it.measure(limits) }
            layout(limits.maxWidth, limits.maxHeight) {
                under.forEach { it.place(0, 0) }
                clock?.place(spot.left, top)
                // the signs are small: the press is taken a little around them too
                val around = CLOCK_AROUND.roundToPx()
                if (clock != null) {
                    val left = spot.left - around
                    presses.forEach { it.measure(Constraints.fixed((limits.maxWidth - left).coerceAtLeast(0), top + clock.height + around)).place(left, 0) }
                }
                if (clock != null && name != null) {
                    name.place(room.left, top + clock[FirstBaseline] - name[FirstBaseline])
                    namePress.forEach { it.measure(Constraints.fixed(minOf(room.left + name.width + around, signs - around).coerceAtLeast(0), top + clock.height + around)).place(0, 0) }
                }
                if (clock != null && disk != null && diskLeft != null) {
                    disk.place(diskLeft, top + clock[FirstBaseline] - disk.height)
                    // as big as a finger, up to where the press on the clock begins
                    val next = bellLeft?.let { it - SIGN_ASIDE.roundToPx() / 2 } ?: (spot.left - around)
                    val right = maxOf(diskLeft + disk.width, minOf(diskLeft + disk.width + around, next))
                    val finger = SIGN_PRESS.roundToPx()
                    updates[1].measure(Constraints.fixed(finger, finger)).place((right - finger).coerceAtLeast(0), 0)
                }
                if (clock != null && ringer != null && bellLeft != null) {
                    ringer.place(bellLeft, top + clock[FirstBaseline] - ringer.height)
                    // up to the disk, else as big as a finger; the clock at the other side leads to the alarm too
                    val end = maxOf(bellLeft + ringer.width, spot.left - around)
                    val begin = if (disk != null && diskLeft != null) bellLeft - SIGN_ASIDE.roundToPx() / 2 else (end - SIGN_PRESS.roundToPx()).coerceAtLeast(0)
                    measurables[6][1].measure(Constraints.fixed(end - begin, SIGN_PRESS.roundToPx())).place(begin, 0)
                }
            }
        }
    }
}

/** The press on the clock; holding it does nothing. */
@Composable
private fun ClockPress(say: String, onPress: () -> Unit) {
    Spacer(Modifier.pressClock(onPress).clearAndSetSemantics { testTag = "clock-press"; contentDescription = say; role = Role.Button; onClick(say) { onPress(); true } })
}

internal fun Modifier.pressClock(onPress: () -> Unit): Modifier =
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
private const val LOOKS = 4
/** between the sign of an update and the clock */
private val SIGN_ASIDE = 6.dp
private val SIGN_PRESS = 48.dp

private const val BRAND = "SANTA MONICA RADIO"
private const val BRAND_SHORT = "SANTA MONICA"
private val NAME_LEAST = 9.sp
/** a little air between the letters */
private val NAME_AIR = 0.04.em

private val LINE_HIGH = 11.4.dp
/** the box of the line and its base in it are those of a usual text of this size: the home screen stands by them */
private val LINE_TEXT = 13.sp
private const val LINE_BOX = 1.85f
private const val LINE_BASE = 1.27f
/** in heights of the line: the gap between the signs, before the percent sign, and the empty side of a segment digit */
private const val SIGN_GAP = 0.6f
private const val SIGN_GAP_LEAST = 0.4f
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
