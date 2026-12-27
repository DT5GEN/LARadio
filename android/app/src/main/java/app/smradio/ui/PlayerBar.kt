package app.smradio.ui

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.LiveDelay
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun MiniPlayer(
    ui: PlayerUi,
    recPlay: RecPlayState,
    onRecSeek: (Float) -> Unit,
    onRecStop: () -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    /** play held long: the radio is switched off (D-153) */
    onPowerOff: (() -> Unit)? = null,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOfficial: () -> Unit,
    eqOn: Boolean,
    onEq: () -> Unit,
    rec: RecState,
    onRec: () -> Unit,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    debug: Boolean,
    onLog: () -> Unit,
    onCancelArm: () -> Unit = {},
    onStopBackground: () -> Unit = {},
    /** the song has lyrics: a small "TXT" in the info row opens them */
    lyricsReady: Boolean = false,
    lyricsSynced: Boolean = false,
    onLyrics: () -> Unit = {},
    /** the equalizer, the lyrics are on the screen now: their button says so and closes them */
    eqOpen: Boolean = false,
    lyricsOpen: Boolean = false,
    /** the bottom right corner under "⏭": the weather */
    corner: (@Composable () -> Unit)? = null,
    /** a scheduled recording runs now: "● ЗАПИСЬ ЭФИРА: POWER 106 до 02:10" (D-135) */
    scheduled: String? = null,
    /** the button of [PlayerUi.offer] */
    onOffer: () -> Unit = {},
) {
    val txt: (@Composable () -> Unit)? = if (lyricsReady) ({ TxtTag(lyricsSynced, onLyrics, lyricsOpen) }) else null
    // station, track and the info line scroll one after another
    val lines = rememberMarqueeSequence(if (recPlay.id != null) 2 else 3)
    val held = rememberPlayHeld(ui)
    Box(Modifier.fillMaxWidth().background(Panel).border(BorderStroke(1.dp, Line)).navigationBarsPadding()) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = if (corner != null) 16.dp else 10.dp)
    ) {
        if (ui.stationId == null) {
            Text(T.PICK_STATION, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
            return@Column
        }
        if (recPlay.id != null) {
            RecProgress(recPlay, onRecSeek, onRecStop, txt)
        } else {
            InfoLine(ui.info.asString(), bufferedSec, sleepEnd, rec, onRec, eqOn, onEq, onCancelArm, lines, onStopBackground, txt, scheduled, eqOpen)
        }
        Box {
            if (debug) {
                LogConsole(Modifier.fillMaxWidth().height(100.dp).padding(bottom = 8.dp), onLog)
            } else SegmentBars(
                active = ui.isPlaying,
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 8.dp),
            )
            // over the bars: the finger covers the button, and nothing moves for these words
            held.text()?.let {
                Box(Modifier.matchParentSize().padding(bottom = 8.dp).background(Panel), contentAlignment = Alignment.Center) {
                    Text(it, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // not higher than ▶ beside it, so the row stays as it is
            Row(Modifier.weight(1f).heightIn(min = 48.dp).holdStation(ui.heldId), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(lampColor(ui)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MarqueeText(
                        ui.stationName ?: "", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        modifier = Modifier.weight(1f, fill = false).holdName(ui.heldId), sequence = lines, slot = 0,
                    )
                    LiveTag(ui)
                }
                val sub = when {
                    ui.failed -> T.UNAVAILABLE
                    ui.offline -> T.OFFLINE
                    ui.reconnecting -> T.RECONNECTING
                    ui.buffering -> T.CONNECTING
                    pausedBehind(ui) && LiveDelay.isMissing(ui.missedSec) -> T.missed(LiveDelay.missedMin(ui.missedSec))
                    pausedBehind(ui) -> T.HOLD_FOR_LIVE
                    ui.track != null -> ui.track
                    ui.isPlaying -> T.LIVE
                    else -> ""
                }
                MarqueeText(
                    sub,
                    color = if (ui.failed || recPlay.error != null) ErrorRed else Lit,
                    fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth(), sequence = lines, slot = 1,
                )
            }
            }
            PlayerButton(PlayerIcon.PREVIOUS, onPrev)
            PlayButton(ui, onToggle, onGoLive, onPowerOff, held)
            PlayerButton(PlayerIcon.NEXT, onNext)
        }
        OfferLine(ui.offer, onOffer, Modifier.padding(top = 8.dp, bottom = 4.dp))
        if (ui.failed) {
            Text(
                T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.clickable(onClick = onOfficial).padding(top = 6.dp, bottom = 4.dp),
            )
        }
    }
    // drawn last: on top of the free bottom padding under "⏭"
    corner?.let { Box(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 2.dp)) { it() } }
}
}

/** Replaces the radio info line while a saved song plays: position, seek bar, and a way back to the radio. */
@Composable
internal fun RecProgress(play: RecPlayState, onSeek: (Float) -> Unit, onStop: () -> Unit, txt: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).height(CHIP_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        Text(clock(play.posMs / 1000), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        ProgressBar(
            if (play.durMs > 0) play.posMs.toFloat() / play.durMs else 0f, onSeek,
            Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text(clock(play.durMs / 1000), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        txt?.invoke()
        InfoChip(T.BACK_TO_RADIO, false, Muted, onStop)
    }
}

/** Small LED-style line above the bars: stream info on the left, buffer / sleep timer on the right. */
@Composable
internal fun InfoLine(
    info: String,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    rec: RecState,
    onRec: () -> Unit,
    eqOn: Boolean,
    onEq: () -> Unit,
    onCancelArm: () -> Unit = {},
    lines: MarqueeSequence? = null,
    onStopBackground: () -> Unit = {},
    txt: (@Composable () -> Unit)? = null,
    scheduled: String? = null,
    eqOpen: Boolean = false,
) {
    val buffered by bufferedSec.collectAsState()
    val end by sleepEnd.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(end) {
        if (end == null) return@LaunchedEffect
        while (true) {
            onScreen.awaitOnScreen()
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val sleepLeft = end?.let { ((it - now) / 1000).coerceAtLeast(0) }
    val left = when {
        rec.recording -> T.recording(clock(rec.seconds)) + (rec.title?.let { "  $it" } ?: "")
        rec.armed -> T.waitingSong(clock(rec.seconds)) + (rec.title?.let { T.nowPlaying(it) } ?: "")
        rec.message != null -> rec.message.asString()
        rec.background != null -> T.background(rec.background)
        scheduled != null -> scheduled
        else -> info
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).height(CHIP_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        MarqueeText(
            left, color = if (rec.recording || (scheduled != null && left == scheduled)) ErrorRed else if (rec.armed || rec.message != null) Sand else Muted,
            fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            modifier = Modifier.weight(1f).padding(end = 2.dp), sequence = lines, slot = 2,
        )
        txt?.invoke()
        if (buffered > 0) StatChip(T.BUFFER, T.bufferValue(buffered), number = "$buffered")
        if (sleepLeft != null) StatChip(T.SLEEP, T.sleepValue((sleepLeft / 60).toInt(), (sleepLeft % 60).toInt()), number = clock(sleepLeft.toInt()))
        if (rec.armed) InfoChip("✕", false, Muted, onCancelArm)
        else if (rec.background != null && !rec.backgroundHere) InfoChip("■", false, Muted, onStopBackground)
        val recBusy = rec.recording || rec.armed || rec.backgroundHere
        InfoChip(
            if (rec.recording) T.STOP else if (rec.armed) T.NOW else if (rec.backgroundHere) T.STOP_BACKGROUND else T.REC,
            recBusy, if (recBusy || rec.canRecord) ErrorRed else Dim, onRec, rememberRecShape(recBusy),
        )
        InfoChip("EQ", eqOn, if (eqOn) Lit else Muted, onEq, open = eqOpen)
    }
}

@Composable
internal fun InfoChip(text: String, filled: Boolean, color: Color, onClick: () -> Unit, shape: Shape = RoundedCornerShape(8.dp), open: Boolean = false) {
    Box(
        Modifier
            .padding(start = 6.dp)
            .height(CHIP_HEIGHT)
            .clip(shape)
            .border(if (open) OPEN_BORDER else BorderStroke(1.dp, color.copy(alpha = if (filled) 0.9f else 0.4f)), shape)
            .semantics { selected = open }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

/** Around the button of the screen that is open; the colour of the letters goes on saying what it said. */
internal val OPEN_BORDER: BorderStroke get() = BorderStroke(2.dp, TextMain)

/** All chips of the info line share one height, so their borders line up; the line itself is exactly this high. */
internal val CHIP_HEIGHT = 32.dp

/** A read-only value in a chip of the same height as the buttons: a small label over the value ("БУФЕР" / "20с"). */
@Composable
private fun StatChip(label: String, value: String, number: String? = null) {
    Column(
        Modifier
            .padding(start = 6.dp)
            .height(CHIP_HEIGHT)
            .border(BorderStroke(1.dp, Muted.copy(alpha = 0.4f)), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1)
        val plain: @Composable () -> Unit = {
            Text(value, color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
        }
        if (number != null) SegmentNumber(number, 11.sp, fallback = plain) else plain()
    }
}

internal fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

@Composable
internal fun PlayerButton(icon: PlayerIcon, onClick: () -> Unit, big: Boolean = false, onLongClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(if (big) 52.dp else 44.dp)
            .clip(CircleShape)
            .background(if (big) Lit else Color.Transparent)
            .then(if (onLongClick != null) Modifier.tapOrHold(onLongClick, onTap = onClick) else Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        PlayerSign(icon, if (big) Bg else TextMain, if (big) 22.sp else 20.sp)
    }
}

/**
 * What the player says while ▶ is held and right after (D-198): "live, hold on to switch off", then "switched off"
 * until the radio is on again. A radio put back after a restart is off too, but nobody has just held it: no words.
 */
internal class PlayHeld {
    enum class Step { NONE, LIVE, OFF }

    var step by mutableStateOf(Step.NONE)

    @Composable fun text(): String? = when (step) {
        Step.NONE -> null
        Step.LIVE -> stringResource(R.string.hold_live_step)
        Step.OFF -> stringResource(R.string.hold_off_step)
    }
}

@Composable
internal fun rememberPlayHeld(ui: PlayerUi): PlayHeld {
    val held = remember { PlayHeld() }
    LaunchedEffect(ui.off, ui.stationId) { if (!ui.off && held.step == PlayHeld.Step.OFF) held.step = PlayHeld.Step.NONE }
    return held
}

/**
 * ▶/⏸ of the radio. Hold 1 s: back to the live broadcast, if the sound is behind it; hold on for 3 s more (2.5 s in
 * all on the air): switch the radio off (D-153, D-198) — the button goes dark with OFF on it, a tap switches the
 * radio on again.
 */
@Composable
internal fun PlayButton(ui: PlayerUi, onToggle: () -> Unit, onGoLive: (() -> Unit)?, onPowerOff: (() -> Unit)?, held: PlayHeld = PlayHeld()) {
    if (!ui.off) {
        val off = onPowerOff?.let { switchOff -> { switchOff(); held.step = PlayHeld.Step.OFF } }
        val isBehind by rememberUpdatedState(behind(ui))
        val icon = if (ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline) PlayerIcon.PAUSE else PlayerIcon.PLAY
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Lit)
                .then(if (onGoLive != null) Modifier.tapOrHold(
                    onGoLive, onLongHold = off, canHold = { isBehind },
                    onHolding = { on -> if (on) held.step = PlayHeld.Step.LIVE else if (held.step == PlayHeld.Step.LIVE) held.step = PlayHeld.Step.NONE },
                    onTap = onToggle,
                ) else Modifier.clickable(onClick = onToggle)),
            contentAlignment = Alignment.Center,
        ) {
            PlayerSign(icon, Bg, 22.sp)
        }
        return
    }
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(Panel2).border(BorderStroke(1.dp, Line), CircleShape).clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Text("OFF", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}


/** True while the stream is paused (or plays from the buffer) well behind the live broadcast. */
internal fun behind(ui: PlayerUi) = !ui.fromRecording && LiveDelay.isBehind(ui.behindSec)

internal fun pausedBehind(ui: PlayerUi) = behind(ui) && !ui.isPlaying

/** Green lamp = live, amber = the sound comes from the buffer, red = station failed. */
internal fun lampColor(ui: PlayerUi): Color = when {
    ui.failed -> ErrorRed
    behind(ui) -> Sand
    ui.isPlaying -> Lit
    else -> Dim
}

/** Small tag next to the station name: ON AIR (live) or the delay while listening to the buffer. */
@Composable
internal fun LiveTag(ui: PlayerUi) {
    if (ui.stationId == null || ui.fromRecording || ui.failed || ui.offline || ui.reconnecting || ui.buffering) return
    val (text, color) = when {
        behind(ui) -> (if (ui.isPlaying) T.FROM_BUFFER else T.PAUSED) + " " + LiveDelay.label(ui.behindSec) to Sand
        ui.isPlaying -> T.ON_AIR to Lit
        else -> return
    }
    Text(
        text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1,
        modifier = Modifier
            .padding(start = 8.dp)
            .border(BorderStroke(1.dp, color.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Landscape: "♪ ТЕКСТ" in the status row once the lyrics of the song are found (dim: text without timing). */
@Composable
internal fun TxtTag(synced: Boolean, onClick: () -> Unit, open: Boolean = false) {
    // the size and font of the song time; amber when the lines will be lit, dim for a text without timing
    // exactly the chips' height: the info line must not grow when "TXT" appears (D-125)
    Box(
        Modifier.height(CHIP_HEIGHT).clip(RoundedCornerShape(6.dp))
            .then(if (open) Modifier.border(OPEN_BORDER, RoundedCornerShape(6.dp)) else Modifier)
            .semantics { selected = open }.clickable(onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("TXT", color = if (synced) Sand else Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
internal fun LyricsTag(available: Boolean, synced: Boolean, onClick: () -> Unit, open: Boolean = false) {
    if (!available) return
    val color = if (synced) Sand else Muted
    Text(
        T.LYRICS, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(if (open) OPEN_BORDER else BorderStroke(1.dp, color.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
            .semantics { selected = open }
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/**
 * Portrait: a tab that slides up over the bottom of the screen once the lyrics of the song are found. It blinks
 * three times for a new song whose lines will be lit, then stays steady (constant blinking tires and redraws the
 * CRT effect); dim when the text has no timing. Tap or swipe up opens the lyrics.
 */
@Composable
internal fun LyricsTeaser(
    visible: Boolean,
    synced: Boolean,
    songKey: Any?,
    pulse: () -> Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CapturedAnimatedVisibility(
        visible = visible, modifier = modifier,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
    ) {
        val glow = remember { Animatable(1f) }
        LaunchedEffect(songKey, synced) {
            glow.snapTo(1f)
            if (synced && pulse()) repeat(3) {
                glow.animateTo(0.35f, tween(450))
                glow.animateTo(1f, tween(450))
            }
        }
        val color = if (synced) Sand else Muted
        val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
        var dragged by remember { mutableFloatStateOf(0f) }
        Text(
            T.LYRICS_TAB, color = color.copy(alpha = glow.value), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier
                .padding(start = 16.dp)
                .clip(shape)
                .background(Panel2)
                .border(BorderStroke(1.dp, color.copy(alpha = 0.6f * glow.value)), shape)
                .clickable(onClick = onOpen)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f },
                        onVerticalDrag = { _, dy -> dragged += dy; if (dragged < -24.dp.toPx()) { dragged = 0f; onOpen() } },
                    )
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
internal fun statusText(ui: PlayerUi): String = when {
    ui.failed -> T.UNAVAILABLE
    ui.offline -> T.OFFLINE
    ui.reconnecting -> T.RECONNECTING
    ui.buffering -> T.CONNECTING
    // the buffer filled up during a long pause: part of the broadcast is gone, not just "from the buffer"
    pausedBehind(ui) && LiveDelay.isMissing(ui.missedSec) -> T.missed(LiveDelay.missedMin(ui.missedSec))
    pausedBehind(ui) -> T.HOLD_FOR_LIVE
    ui.track != null -> ui.track
    ui.isPlaying -> T.LIVE
    else -> ""
}

/**
 * Landscape layout: list on the left (3/4), controls on the right (1/4, under the right thumb),
 * one thin "now playing" line at the very bottom. No visualizer, status bar hidden by RadioActivity.
 */
