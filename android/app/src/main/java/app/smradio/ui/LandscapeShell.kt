package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import app.smradio.ui.nav.Destination
import kotlin.math.roundToInt

/** The list and the keys beside it, three to one, on the side the listener has chosen; the other side only moves over, nothing begins anew. */
@Composable
internal fun SideBySide(modifier: Modifier, part: Float, left: Boolean = ButtonSide.left, main: @Composable () -> Unit, side: @Composable () -> Unit) = Layout({ Box(propagateMinConstraints = true) { main() }; Box(propagateMinConstraints = true) { side() } }, modifier) { (a, b), room ->
    val first = (room.maxWidth * part).roundToInt()
    val list = a.measure(room.copy(minWidth = first, maxWidth = first))
    val keys = b.measure(room.copy(minWidth = room.maxWidth - first, maxWidth = room.maxWidth - first, minHeight = if (room.hasFixedHeight) room.minHeight else list.height))
    val high = maxOf(list.height, keys.height)
    layout(room.maxWidth, high) {
        list.place(if (left) room.maxWidth - first else 0, (high - list.height) / 2)
        keys.place(if (left) 0 else first, (high - keys.height) / 2)
    }
}

@Composable
internal fun LandscapeShell(
    ui: PlayerUi,
    eqOn: Boolean,
    rec: RecState,
    onRec: () -> Unit,
    canBack: Boolean,
    onBack: () -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    onPowerOff: (() -> Unit)? = null,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onEq: () -> Unit,
    onSettings: () -> Unit,
    onCar: () -> Unit,
    onRecs: () -> Unit,
    onOfficial: () -> Unit,
    onLyrics: () -> Unit = {},
    lyricsReady: Boolean = false,
    lyricsSynced: Boolean = false,
    /** which screens are open: their buttons say so and close them */
    isOpen: (Destination) -> Boolean = { false },
    /** the weather on the lower display, under REC */
    weather: (@Composable () -> Unit)? = null,
    /** the button of [PlayerUi.offer] */
    onOffer: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val held = rememberPlayHeld(ui)
    val left = ButtonSide.left
    Column(Modifier.fillMaxSize().background(Bg).displayCutoutPadding().navigationBarsPadding()) {
        SideBySide(Modifier.weight(1f).fillMaxWidth(), 0.75f, left, { Box(Modifier.fillMaxSize()) { content() } }) {
            SideKeys(ui, eqOn, rec, onRec, canBack, onBack, onToggle, onGoLive, onPowerOff, onPrev, onNext, onEq, onSettings, onCar, onRecs, isOpen, held, left)
        }
        OfferLine(ui.offer, onOffer, Modifier.background(Panel).padding(horizontal = 12.dp, vertical = 4.dp))
        if (ui.stationId != null) TightLines {
            SideBySide(Modifier.fillMaxWidth().holdStation(ui.heldId, below = roomBelow()).padding(start = 4.dp, end = 4.dp, top = 3.dp, bottom = 3.dp).testTag("lower-display").glass().heightIn(min = lowerHigh()), 0.75f, left, {
                Row(Modifier.padding(start = 12.dp, end = LIST_SIDE - 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(lampColor(ui)))
                    Spacer(Modifier.width(8.dp))
                    val lines = rememberMarqueeSequence(2)
                    NameAndSong(
                        Modifier.weight(1f),
                        name = { MarqueeText(ui.stationName ?: "", modifier = Modifier.holdName(ui.heldId), color = if (ui.off) Muted else TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, sequence = lines, slot = 0) },
                        tags = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LiveTag(ui)
                                TextLamp(
                                    SongText.of(lyricsReady, lyricsSynced), isOpen(Destination.Lyrics), ui.isPlaying, songOf(ui), 12.sp, onLyrics,
                                    Modifier.padding(start = 4.dp, end = 6.dp).feeling(WORD_ROOM, WORD_ROOM), WORD_ROOM, WORD_ROOM,
                                )
                            }
                        },
                    ) {
                        MarqueeText(
                            held.text() ?: rec.message?.asString() ?: if (rec.armed) T.waitingSong(clock(rec.seconds)) else rec.title?.takeIf { rec.recording } ?: statusText(ui),
                            color = if (held.step != PlayHeld.Step.NONE || rec.message != null || rec.armed) Sand else statusColor(ui), fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                            sequence = lines, slot = 1, urgent = rec.refusedAt != null, modifier = Modifier.answers(rec),
                        )
                    }
                    if (rec.recording) RecTime(rec, 13.sp)
                    // at the edge of the list, whatever the song is
                    if (ui.failed) Text(T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onOfficial).padding(start = 8.dp))
                }
            }) { BarsAndWeather(ui.isPlaying, left, weather) }
        }
    }
}

/** Under the keys: the bars begin where ⏮ does and go as far as the weather, which stands under REC. */
@Composable
private fun BarsAndWeather(playing: Boolean, left: Boolean, weather: (@Composable () -> Unit)?) = Row(Modifier.padding(horizontal = SIDE_PAD + 2.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    @Composable fun Bars() = SegmentBars(playing, Modifier.weight(1f).widthIn(max = 150.dp).height(28.dp).testTag("side-bars"), bars = 8, segments = 6, restMs = SIDE_BARS_REST_MS)
    if (!left) Bars()
    weather?.let { Box(Modifier.testTag("side-weather")) { it() } }
    if (left) Bars()
}

/**
 * The keys beside the list: the clock behind its glass, "back" under it, the sections in pairs, playback at the bottom under
 * the thumb. The clock takes the room the keys leave. Every key is at least 48 dp; where the four of playback do not stand in
 * one row, REC goes up to the sections.
 */
@Composable
private fun SideKeys(
    ui: PlayerUi, eqOn: Boolean, rec: RecState, onRec: () -> Unit, canBack: Boolean, onBack: () -> Unit, onToggle: () -> Unit, onGoLive: (() -> Unit)?, onPowerOff: (() -> Unit)?,
    onPrev: () -> Unit, onNext: () -> Unit, onEq: () -> Unit, onSettings: () -> Unit, onCar: () -> Unit, onRecs: () -> Unit, isOpen: (Destination) -> Boolean, held: PlayHeld, left: Boolean,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Panel).testTag("side-keys").padding(horizontal = SIDE_PAD, vertical = 4.dp)) {
    val wide = maxWidth
    val recBelow = wide >= LEAST_KEY * 3 + SIDE_ROUND - 16.dp + 2.dp
    val rows = if (recBelow) 2 else 3
    val playHigh = LED_HIGH + LED_GAP + SIDE_ROUND + KEY_TRAVEL
    val key = minOf(LEAST_KEY, (maxHeight - playHigh - 30.dp) / rows).coerceAtLeast(20.dp)
    val top = minOf(maxHeight - playHigh - key * rows - 4.dp, TOP_HIGH).coerceAtLeast(0.dp)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(top)) { if (canBack) ClockWithBack(onBack, left) else Box(Modifier.fillMaxSize().testTag("upper-display").glass().padding(top = 5.dp, bottom = 3.dp, start = 4.dp, end = 4.dp)) { BigClock(onPress = LocalClockPlace.current.press) } }
        Column(Modifier.padding(top = 2.dp)) {
            @Composable fun Pair(a: @Composable RowScope.(Modifier) -> Unit, b: (@Composable RowScope.(Modifier) -> Unit)? = null) = Row(Modifier.fillMaxWidth().height(key)) { a(Modifier.weight(1f).fillMaxHeight()); b?.invoke(this, Modifier.weight(1f).fillMaxHeight()) }
            val letters = evenLetters(listOf(T.RECORDINGS, T.CAR, T.SETTINGS), 13.sp, wide / 2)
            @Composable fun Word(label: String, seed: Int, onClick: () -> Unit, open: Boolean, place: Modifier) = PressKey(onClick, place, open, state = stringResource(R.string.say_open).takeIf { open }, seed = seed, inset = INSET) { KeyWord(label, it, letters) }
            val eq: @Composable RowScope.(Modifier) -> Unit = { EqKey(eqOn, isOpen(Destination.Eq), onEq, it, letters, sign = false, inset = INSET) }
            val recs: @Composable RowScope.(Modifier) -> Unit = { Word(T.RECORDINGS, 61, onRecs, isOpen(Destination.Recordings), it) }
            val car: @Composable RowScope.(Modifier) -> Unit = { Word(T.CAR, 62, onCar, false, it) }
            val settings: @Composable RowScope.(Modifier) -> Unit = { Word(T.SETTINGS, 63, onSettings, isOpen(Destination.Settings), it) }
            if (recBelow) { Pair(eq, recs); Pair(car, settings) }
            else {
                val record: @Composable RowScope.(Modifier) -> Unit = { RecKey(rec, onRec, it, 11.sp, INSET) }
                if (left) Pair(record, eq) else Pair(eq, record)
                Pair(recs, car); Pair(settings)
            }
        }
        Spacer(Modifier.weight(1f))
        val lift = (SIDE_ROUND - SIDE_ARROW) / 2
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val record = @Composable { UnderLed({ RecLamp(rec) }, lift) { RecKey(rec, onRec, Modifier.size(LEAST_KEY, SIDE_ARROW + KEY_TRAVEL)) } }
            if (recBelow && left) record()
            val size = TransportSize.of(if (recBelow) wide - LEAST_KEY - 2.dp else wide, SIDE_ROUND, SIDE_ARROW, 18.sp, LEAST_KEY)
            UnderLed({ AirLamp(ui) }) { Transport(ui, size, onPrev, onNext) { PlayKey(ui, 22.sp, onToggle, onGoLive, onPowerOff, held, it) } }
            if (recBelow && !left) record()
        }
    }
}

/** [most], or smaller when the longest of [words] does not fit on a key [wide]: words side by side have letters of one size. */
@Composable
private fun evenLetters(words: List<String>, most: TextUnit, wide: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = most))
    val longest = words.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }
    val room = with(LocalDensity.current) { (wide - INSET * 2 - 6.dp).roundToPx() }
    // while the phone turns there may be no room at all
    return if (room <= 0) most else fitting(most, longest, room)
}

/**
 * On every page with "back" the time and the battery stay in sight: over the key, on a display that is lower; on a low
 * screen, where that is too little to read, beside it. The keys below never move for them.
 */
@Composable
private fun ClockWithBack(onBack: () -> Unit, left: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val now = clockAndBattery()
    val press = LocalClockPlace.current.press
    val wide = maxWidth
    val over = maxHeight - LEAST_KEY - 2.dp
    @Composable fun Display(high: Dp, room: Dp, place: Modifier) = Box(place.size(room, high).testTag("upper-display").glass().padding(top = 2.dp), Alignment.Center) {
        ClockRow(now, (high - 12.dp).coerceIn(CLOCK_ALONE_LEAST, CLOCK_ROW_HEIGHT), (room - 12.dp).coerceAtLeast(0.dp), Modifier.pressClock(press), alone = high < CLOCK_LEAST_HEIGHT + 12.dp)
    }
    @Composable fun Back(place: Modifier) = PressKey(onBack, place, paint = KeyPaint.AMBER, seed = 71, inset = INSET) { KeyWord(T.BACK_CAPS, it, 14.sp) }
    if (over >= CLOCK_OVER_BACK_LEAST + 12.dp) {
        Display(over.coerceAtLeast(0.dp), wide, Modifier.align(Alignment.TopCenter))
        Back(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(LEAST_KEY))
    } else {
        val high = minOf(maxHeight, LEAST_KEY)
        Display(high, (wide / 2 - 2.dp).coerceAtLeast(0.dp), Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd))
        Back(Modifier.align(if (left) Alignment.BottomEnd else Alignment.BottomStart).size(wide / 2, high))
    }
}

/**
 * The time as high as the play button and the battery under it: in the car the phone covers the car's own clock and
 * is read from 80-90 cm (the weather is in the status line). The digits shrink when the panel is narrow or low.
 * The car screen in landscape has it at the top of its right column. Too low for the two, they stand in one line as beside
 * "back"; lower still, there is only the time (D-269).
 */
@Composable
internal fun BigClock(
    /** the highest the digits may be (the width may make them lower) */
    most: Dp = CLOCK_HEIGHT,
    /** opens the alarm; none in the car */
    onPress: (() -> Unit)? = null,
) {
    val now = clockAndBattery()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val wide = maxWidth
        val high = minOf(most, maxHeight - CLOCK_INFO_HEIGHT - 4.dp)
        if (high < CLOCK_LEAST_HEIGHT) {
            if (maxHeight >= CLOCK_ALONE_LEAST) ClockRow(now, minOf(maxHeight, CLOCK_ROW_HEIGHT), wide, if (onPress == null) Modifier else Modifier.pressClock(onPress), alone = maxHeight < CLOCK_LEAST_HEIGHT)
            return@BoxWithConstraints
        }
        Column(if (onPress == null) Modifier else Modifier.pressClock(onPress), horizontalAlignment = Alignment.CenterHorizontally) {
            ClockDigits(now, high, wide)
            Box(Modifier.padding(top = 4.dp).height(CLOCK_INFO_HEIGHT), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UpdateInRow(BATTERY_HIGH, Modifier.padding(end = 10.dp))
                    BellInRow(BATTERY_HIGH, Modifier.padding(end = 10.dp))
                    BatterySign(now, BATTERY_HIGH, 8.dp, 17.sp)
                }
            }
        }
    }
}

/** What stands in one line with the time: the percent gives way first, then the battery. */
internal enum class ClockRowFit {
    TIME, BATTERY, PERCENT;

    companion object {
        /** [gap]: before the battery, [near]: before the percent */
        fun of(wide: Dp, time: Dp, battery: Dp, percent: Dp, gap: Dp, near: Dp): ClockRowFit =
            if (time + gap + battery + near + percent <= wide) PERCENT else if (time + gap + battery <= wide) BATTERY else TIME
    }
}

/** The sign of an update, the time, the battery and the percent in one line, no wider than [wide]; the battery is lower than the digits, as under [BigClock]. */
@Composable
internal fun ClockRow(now: ClockAndBattery, high: Dp, wide: Dp, modifier: Modifier = Modifier, /** nothing but the time */ alone: Boolean = false) {
    val d = LocalDensity.current
    val sign = minOf(BATTERY_HIGH, high * 0.55f)
    val gap = high * 0.5f
    val near = sign * 0.4f
    // it goes with the digits, which do not grow with the letters of the system
    val percent = with(d) { (sign * PERCENT_TO_SIGN).toSp() }
    val measurer = rememberTextMeasurer()
    val font = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = percent))
    var used = timeWide(high, wide)
    val fit = now.battery?.takeIf { !alone }?.let { charge ->
        val glyph = Glyph.battery(3)
        // whole pixels for each dot, as in [Dots]
        val battery = with(d) { ((sign.toPx() / glyph.size).roundToInt().coerceAtLeast(1) * glyph[0].length).toDp() }
        val letters = with(d) { measurer.measure("$charge%", font, maxLines = 1, softWrap = false).size.width.toDp() }
        ClockRowFit.of(wide, used, battery, letters, gap, near).also { used += if (it == ClockRowFit.PERCENT) gap + battery + near + letters else if (it == ClockRowFit.BATTERY) gap + battery else 0.dp }
    } ?: ClockRowFit.TIME
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // the clock and the battery are more important
        val update = with(d) { updateSignWide(sign.roundToPx()).toDp() } + gap
        if (!alone && used + update <= wide) {
            UpdateInRow(sign, Modifier.padding(end = gap))
            if (LocalUpdateSign.current != null) used += update
        }
        if (!alone && used + gap + with(d) { bellWide(sign.roundToPx()).toDp() } <= wide) BellInRow(sign, Modifier.padding(end = gap))
        ClockDigits(now, high, wide)
        if (fit != ClockRowFit.TIME) BatterySign(now, sign, near, percent.takeIf { fit == ClockRowFit.PERCENT }, Modifier.padding(start = gap))
    }
}

/** The same line at the right of the top line of a screen on its side that has no panel with a clock ([ClockPlace.inHeader]). */
@Composable
internal fun HeaderClock(modifier: Modifier = Modifier) =
    ClockRow(clockAndBattery(), HEADER_CLOCK_HEIGHT, HEADER_CLOCK_WIDTH, modifier.pressClock(LocalClockPlace.current.press))

/** [end] of a top line with [HeaderClock] after it, where the screen needs it. */
@Composable
internal fun endWithClock(end: (@Composable () -> Unit)?): (@Composable () -> Unit)? {
    if (!LocalClockPlace.current.inHeader) return end
    return {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            end?.invoke()
            HeaderClock()
        }
    }
}

/** The height of "88:88" in the font of the digits: 1 em in the segment one, 0.73 em in the monospace one; and its width. */
private const val SEGMENTS_WIDE = 3.5f
private const val MONO_WIDE = 3.05f
private const val MONO_HIGH = 0.73f

private fun timeEm(high: Dp, wide: Dp, segments: Boolean): Dp =
    if (segments) minOf(high, wide / SEGMENTS_WIDE) else minOf(high / MONO_HIGH, wide / MONO_WIDE)

@Composable
private fun timeWide(high: Dp, wide: Dp): Dp {
    val segments = LocalSegments.current != SegmentStyle.OFF
    return timeEm(high, wide, segments) * if (segments) SEGMENTS_WIDE else MONO_WIDE
}

/** The time, [high] or lower when [wide] is too little for it. */
@Composable
private fun ClockDigits(now: ClockAndBattery, high: Dp, wide: Dp) {
    val segments = LocalSegments.current != SegmentStyle.OFF
    val size = with(LocalDensity.current) { timeEm(high, wide, segments).toSp() }
    Box(Modifier.height(high).testTag("landscape-clock"), contentAlignment = Alignment.Center) {
        SegmentNumber(now.time, size, big = true) {
            Text(
                now.time, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, maxLines = 1,
                softWrap = false, modifier = Modifier.wrapContentHeight(unbounded = true),
            )
        }
    }
}

/** the shell on its side is drawn a little smaller than the rest: so much is 48 dp of the phone in it */
internal const val SIDE_SCALE = 0.85f
private val LEAST_KEY = 48.dp / SIDE_SCALE
private val SIDE_ROUND = 66.dp
private val SIDE_ARROW = 57.dp
private val SIDE_PAD = 3.5.dp
private val INSET = 2.dp
/** the display of the clock, or a lower one and "back" */
private val TOP_HIGH = 104.dp
private val WORD_ROOM = 20.dp

/** The lower display is as high as the weather was in this line: the list above it stays as long as it was. */
@Composable
internal fun lowerHigh(): Dp {
    val style = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontSize = 27.sp, lineHeight = 31.05.sp))
    val line = rememberTextMeasurer().measure(" −12°", style, maxLines = 1).size.height
    return with(LocalDensity.current) { (line + 2 * 2.dp.roundToPx()).toDp() }
}

/** the margin of the lists */
private val LIST_SIDE = 16.dp
/** the play button */
private val CLOCK_HEIGHT = 52.dp
private val CLOCK_INFO_HEIGHT = 24.dp
private val CLOCK_LEAST_HEIGHT = 20.dp
private val CLOCK_ALONE_LEAST = 10.dp
private val CLOCK_OVER_BACK_LEAST = 20.dp
/** in one line: so high that the battery and the percent fit beside the time */
private val CLOCK_ROW_HEIGHT = 28.dp
/** the battery beside or under the time and its percent */
private val BATTERY_HIGH = 16.dp
private const val PERCENT_TO_SIGN = 17f / 16
internal val HEADER_CLOCK_HEIGHT = 24.dp
private val HEADER_CLOCK_WIDTH = 220.dp
