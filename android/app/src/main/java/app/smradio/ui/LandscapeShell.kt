package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import app.smradio.ui.nav.Destination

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
    /** the weather in the status line, under ▶ */
    weather: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val held = rememberPlayHeld(ui)
    Column(Modifier.fillMaxSize().background(Bg).displayCutoutPadding().navigationBarsPadding()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(3f).fillMaxHeight()) { content() }
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // the clock, with or without "back", takes the room the buttons leave: nothing jumps when "back" comes;
                // playback sits at the bottom, under the thumb
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (canBack) ClockWithBack(onBack) else BigClock(onPress = LocalClockPlace.current.press)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SideButton(if (rec.recording) "■ ${clock(rec.seconds)}" else if (rec.armed) T.WAITING else if (rec.backgroundHere) T.STOP_BACKGROUND else T.REC, onRec, active = rec.recording || rec.armed || rec.backgroundHere, danger = true)
                    SideButton("EQ", onEq, active = eqOn, open = isOpen(Destination.Eq))
                    SideButton(T.RECORDINGS, onRecs, open = isOpen(Destination.Recordings))
                    SideButton(T.CAR, onCar)
                    SideButton(T.SETTINGS, onSettings, open = isOpen(Destination.Settings))
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton(PlayerIcon.PREVIOUS, onPrev)
                    PlayButton(ui, onToggle, onGoLive, onPowerOff, held)
                    PlayerButton(PlayerIcon.NEXT, onNext)
                }
            }
        }
        if (ui.stationId != null) {
            Row(Modifier.fillMaxWidth().background(Panel).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                // the same 3 : 1 as above, so the weather stands right under ▶
                Row(Modifier.weight(3f).padding(start = 12.dp, end = LIST_SIDE), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(lampColor(ui)))
                    Spacer(Modifier.width(8.dp))
                    val lines = rememberMarqueeSequence(2)
                    NameAndSong(
                        Modifier.weight(1f),
                        name = { MarqueeText(ui.stationName ?: "", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, sequence = lines, slot = 0) },
                        tags = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LiveTag(ui)
                                LyricsTag(lyricsReady, lyricsSynced, onLyrics, open = isOpen(Destination.Lyrics))
                                Spacer(Modifier.width(10.dp))
                            }
                        },
                    ) {
                        MarqueeText(
                            held.text() ?: if (rec.recording) T.recording(clock(rec.seconds)) + (rec.title?.let { "  $it" } ?: "") else rec.message?.asString() ?: statusText(ui),
                            color = if (held.step != PlayHeld.Step.NONE) Sand else if (ui.failed || rec.recording) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                            sequence = lines, slot = 1,
                        )
                    }
                    // at the right edge, under the globe of "choose countries": it stays there whatever the song is
                    if (ui.failed) {
                        Text(T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onOfficial).padding(start = 8.dp))
                    } else {
                        Text(ui.info.asString(), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { weather?.invoke() }
            }
        }
    }
}

/**
 * The time as high as the play button and the battery under it: in the car the phone covers the car's own clock and
 * is read from 80-90 cm (the weather is in the status line). The digits shrink when the panel is narrow or low.
 * The car screen in landscape has it at the top of its right column.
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
        val high = minOf(most, maxHeight - CLOCK_INFO_HEIGHT - 4.dp).coerceAtLeast(CLOCK_LEAST_HEIGHT)
        Column(if (onPress == null) Modifier else Modifier.pressClock(onPress), horizontalAlignment = Alignment.CenterHorizontally) {
            ClockDigits(now, high, wide)
            Box(Modifier.padding(top = 4.dp).height(CLOCK_INFO_HEIGHT), contentAlignment = Alignment.Center) {
                BatterySign(now, 16.dp, 8.dp, 17.sp)
            }
        }
    }
}

/**
 * On every page with "back" the time stays in sight: over the button, in what room is left there; on a low screen,
 * where that is too little to read, beside it. The buttons below never shrink for it.
 */
@Composable
private fun ClockWithBack(onBack: () -> Unit) {
    val now = clockAndBattery()
    val press = LocalClockPlace.current.press
    SubcomposeLayout(Modifier.fillMaxSize()) { room ->
        // the first frame after the phone is turned may come with no room at all
        if (!room.hasBoundedWidth || !room.hasBoundedHeight || room.maxWidth == 0 || room.maxHeight == 0) return@SubcomposeLayout layout(room.minWidth, room.minHeight) {}
        val loose = room.copy(minWidth = 0, minHeight = 0)
        val gap = 4.dp.roundToPx()
        val half = ((room.maxWidth - gap) / 2).coerceAtLeast(0)
        val button = subcompose("back") { SideButton(T.BACK_CAPS, onBack) }.first()
        val over = (room.maxHeight - button.maxIntrinsicHeight(room.maxWidth) - gap).coerceAtLeast(0)
        val isOver = over >= CLOCK_OVER_BACK_LEAST.roundToPx()
        val back = button.measure(if (isOver) loose else loose.copy(maxWidth = half))
        val high = minOf(back.height, if (isOver) over else room.maxHeight).toDp()
        val digits = subcompose("clock") { Box(Modifier.pressClock(press)) { ClockDigits(now, high, (if (isOver) room.maxWidth else half).toDp()) } }.first().measure(loose)
        layout(room.maxWidth, room.maxHeight) {
            back.place(0, room.maxHeight - back.height)
            if (isOver) digits.place((room.maxWidth - digits.width) / 2, (over - digits.height) / 2)
            else digits.place(half + gap + (half - digits.width) / 2, room.maxHeight - (back.height + digits.height) / 2)
        }
    }
}

/** The time, [high] or lower when [wide] is too little for it. */
@Composable
private fun ClockDigits(now: ClockAndBattery, high: Dp, wide: Dp) {
    val segments = LocalSegments.current != SegmentStyle.OFF
    // "88:88" takes 3.5 em in the segment font, whose digits are 1 em high, and 3.05 em in the monospace one (0.73 em)
    val em = if (segments) minOf(high, wide / 3.5f) else minOf(high / 0.73f, wide / 3.05f)
    val size = with(LocalDensity.current) { em.toSp() }
    Box(Modifier.height(high).testTag("landscape-clock"), contentAlignment = Alignment.Center) {
        SegmentNumber(now.time, size, big = true) {
            Text(
                now.time, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, maxLines = 1,
                softWrap = false, modifier = Modifier.wrapContentHeight(unbounded = true),
            )
        }
    }
}

/** the margin of the lists */
private val LIST_SIDE = 16.dp
/** the play button */
private val CLOCK_HEIGHT = 52.dp
private val CLOCK_INFO_HEIGHT = 24.dp
private val CLOCK_LEAST_HEIGHT = 20.dp
private val CLOCK_OVER_BACK_LEAST = 20.dp

@Composable
internal fun SideButton(label: String, onClick: () -> Unit, active: Boolean = false, danger: Boolean = false, open: Boolean = false) {
    val shape = RoundedCornerShape(10.dp)
    val accent = if (danger) ErrorRed else Lit
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Panel2).border(if (open) OPEN_BORDER else BorderStroke(1.dp, if (active) accent.copy(alpha = 0.8f) else Line), shape)
            .semantics { selected = open }.clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (active) accent else if (danger) ErrorRed.copy(alpha = 0.8f) else Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}
