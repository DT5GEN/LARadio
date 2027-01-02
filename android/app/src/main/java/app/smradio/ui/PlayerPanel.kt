package app.smradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The black glass of a display: what is written on it is lit, the edge is sharp. */
internal fun Modifier.glass(): Modifier = background(Color.Black, GLASS).border(1.dp, lerp(Line, Muted, 0.3f), GLASS)
private val GLASS = RoundedCornerShape(8.dp)

/** On a display a line is as high as its letters: the theme gives every one 24 sp, as in a page to read. */
@Composable
internal fun TightLines(content: @Composable () -> Unit) = CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified), LocalEvenLines provides true, content = content)

/** Takes no more room than without [above] and [below], which only feel the finger. */
internal fun Modifier.feeling(above: Dp, below: Dp): Modifier = layout { measurable, limits ->
    val up = above.roundToPx()
    val placed = measurable.measure(limits.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placed.width, (placed.height - up - below.roundToPx()).coerceAtLeast(0)) { placed.place(0, -up) }
}

/** What the song is for the word that breathes: another one begins anew. */
internal fun songOf(ui: PlayerUi): Any? = ui.stationId to ui.track

/** The player at the bottom of an upright phone: a black display close above the keys of a cassette recorder (D-273). */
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
    lyricsReady: Boolean = false,
    lyricsSynced: Boolean = false,
    onLyrics: () -> Unit = {},
    /** the equalizer, the lyrics are on the screen now: their keys say so and close them */
    eqOpen: Boolean = false,
    lyricsOpen: Boolean = false,
    /** the top right corner of the display: the weather */
    corner: (@Composable () -> Unit)? = null,
    /** a scheduled recording runs now: "● ЗАПИСЬ ЭФИРА: POWER 106 до 02:10" (D-135) */
    scheduled: String? = null,
    /** the button of [PlayerUi.offer] */
    onOffer: () -> Unit = {},
) = TightLines {
    val ownSong = recPlay.id != null
    val lines = rememberMarqueeSequence(if (ownSong) 2 else 3)
    val held = rememberPlayHeld(ui)
    val edge = Line
    Column(
        Modifier.fillMaxWidth().background(Panel).drawBehind { drawLine(edge, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.navigationBarsPadding().padding(start = PANEL_SIDE, end = PANEL_SIDE, top = 5.dp, bottom = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth().testTag("display").glass().padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)) {
            if (ui.stationId == null) {
                Text(T.PICK_STATION, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp))
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StationAndSong(ui, recPlay.error != null, lines, Modifier.weight(1f).holdStation(ui.heldId, above = 9.dp, below = 9.dp), 16.sp, 12.sp)
                corner?.let { Box(Modifier.padding(start = 6.dp)) { it() } }
            }
            Box(Modifier.padding(top = 3.dp, bottom = 4.dp)) {
                if (debug) LogConsole(Modifier.fillMaxWidth().height(100.dp), onLog)
                else SegmentBars(active = ui.isPlaying, modifier = Modifier.fillMaxWidth().height(36.dp), segments = 8)
                // over the bars: the finger covers the key, and nothing moves for these words
                held.text()?.let {
                    Box(Modifier.matchParentSize().background(Color.Black), Alignment.Center) {
                        Text(it, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center)
                    }
                }
            }
            val word = @Composable {
                TextLamp(SongText.of(lyricsReady, lyricsSynced), lyricsOpen, ui.isPlaying, songOf(ui), 11.sp, onLyrics, Modifier.feeling(LINE_ABOVE, LINE_BELOW), LINE_ABOVE, LINE_BELOW)
            }
            if (ownSong) RecProgress(recPlay, onRecSeek, word)
            else InfoLine(ui.info.asString(), bufferedSec, sleepEnd, rec, onCancelArm, lines, onStopBackground, word, scheduled)
        }
        if (ui.stationId == null) return@Column
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            val side = if (maxWidth < 330.dp) 48.dp else 54.dp
            val size = TransportSize.of(minOf(maxWidth - side * 2 - 12.dp, 240.dp), ROUND, KEY_HIGH, 20.sp)
            val lift = (ROUND - KEY_HIGH) / 2
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                UnderLed({ LedLamp(if (eqOn) Lit else null, tag = "led-eq") }, lift) { EqKey(eqOn, eqOpen, onEq, Modifier.size(side, KEY_HIGH + KEY_TRAVEL)) }
                UnderLed({ AirLamp(ui) }) { Transport(ui, size, onPrev, onNext) { PlayKey(ui, 24.sp, onToggle, onGoLive, onPowerOff, held, it) } }
                if (ownSong) UnderLed({ LedLamp(null, dark = LED_RED, tag = "led-rec") }, lift) {
                    PressKey(onRecStop, Modifier.size(side, KEY_HIGH + KEY_TRAVEL), paint = KeyPaint.AMBER, seed = 33) { SignedWord(T.BACK_TO_RADIO, it, 11.sp) }
                } else UnderLed({ RecLamp(rec) }, lift) { RecKey(rec, onRec, Modifier.size(side, KEY_HIGH + KEY_TRAVEL)) }
            }
        }
        OfferLine(ui.offer, onOffer, Modifier.padding(top = 6.dp, bottom = 4.dp))
        if (ui.failed) {
            Text(T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onOfficial).padding(top = 6.dp, bottom = 4.dp))
        }
    }
}

@Composable
internal fun AirLamp(ui: PlayerUi) { val led = AirLed.of(ui); LedLamp(led.color, blinks = led.blinks, tag = "led-air") }

@Composable
internal fun RecLamp(rec: RecState) = LedLamp(if (rec.recording || rec.backgroundHere) LED_RED else null, dark = LED_RED, tag = "led-rec")

/** The name with its mark and the line of the song under it, on the display. */
@Composable
internal fun StationAndSong(ui: PlayerUi, broken: Boolean, lines: MarqueeSequence, modifier: Modifier, name: TextUnit, song: TextUnit, said: String? = null) = Column(modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        MarqueeText(
            ui.stationName ?: "", color = if (ui.off) Muted else TextMain, fontWeight = FontWeight.Bold, fontSize = name,
            modifier = Modifier.weight(1f, fill = false).holdName(ui.heldId), sequence = lines, slot = 0,
        )
        LiveTag(ui)
    }
    MarqueeText(said ?: statusText(ui), color = statusColor(ui, broken), fontSize = song, fontFamily = FontFamily.Monospace, modifier = Modifier.fillMaxWidth(), sequence = lines, slot = 1)
}

/** Green while all is well, amber when it waits for something or does not work: red is the recording's. */
internal fun statusColor(ui: PlayerUi, broken: Boolean = false): Color = when {
    ui.off -> Muted
    broken || ui.failed || ui.offline || ui.reconnecting || ui.buffering || pausedBehind(ui) -> Sand
    else -> Lit
}

/** Instead of the line of the stream while a song of the listener's own plays: where it is, to be moved by a finger. */
@Composable
internal fun RecProgress(play: RecPlayState, onSeek: (Float) -> Unit, word: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = LINE_HIGH), verticalAlignment = Alignment.CenterVertically) {
    Text(clock(play.posMs / 1000), color = Lit, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    SongTrack(if (play.durMs > 0) play.posMs.toFloat() / play.durMs else 0f, onSeek, Modifier.weight(1f).padding(horizontal = 10.dp))
    Text(clock(play.durMs / 1000), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(end = 4.dp))
    word()
}

@Composable
private fun SongTrack(part: Float, onSeek: (Float) -> Unit, modifier: Modifier) {
    val seek by rememberUpdatedState(onSeek)
    val lit = Lit; val rest = Line; val knob = TextMain
    Box(
        modifier.feeling(LINE_ABOVE, LINE_BELOW).testTag("song-track")
            .pointerInput(Unit) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> seek((change.position.x / size.width).coerceIn(0f, 1f)) } }
            .padding(top = LINE_ABOVE, bottom = LINE_BELOW).fillMaxWidth().height(LINE_HIGH)
            .drawBehind {
                val high = 5.dp.toPx(); val top = (size.height - high) / 2; val x = size.width * part.coerceIn(0f, 1f); val wide = 7.dp.toPx()
                drawRoundRect(rest, Offset(0f, top), Size(size.width, high), CornerRadius(high / 2))
                drawRoundRect(lit, Offset(0f, top), Size(x, high), CornerRadius(high / 2))
                drawRoundRect(knob, Offset((x - wide / 2).coerceIn(0f, size.width - wide), size.height / 2 - 6.dp.toPx()), Size(wide, 12.dp.toPx()), CornerRadius(1.5.dp.toPx()))
            },
    )
}

/** The small line of the display: the stream or what the recording says, the buffer, the word of the lyrics, the time of the recording over its key. */
@Composable
internal fun InfoLine(
    info: String,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    rec: RecState,
    onCancelArm: () -> Unit = {},
    lines: MarqueeSequence? = null,
    onStopBackground: () -> Unit = {},
    word: (@Composable () -> Unit)? = null,
    scheduled: String? = null,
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
    val sleep = end?.let { T.SLEEP + " " + clock(((it - now) / 1000).coerceAtLeast(0).toInt()) }
    val said = when {
        rec.armed -> T.waitingSong(clock(rec.seconds)) + (rec.title?.let { T.nowPlaying(it) } ?: "")
        rec.message != null -> rec.message.asString()
        rec.background != null -> T.background(rec.background)
        scheduled != null -> scheduled
        else -> null
    }
    Row(Modifier.fillMaxWidth().heightIn(min = LINE_HIGH), verticalAlignment = Alignment.CenterVertically) {
        MarqueeText(
            said ?: sleep ?: info, color = if (said != null && said == scheduled) LED_RED else if (rec.armed || rec.message != null || said == null && sleep != null) Sand else Muted,
            fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.weight(1f).padding(end = 4.dp), sequence = lines, slot = 2,
        )
        // what the recording says takes the place of the timer: it goes where the buffer was
        val middle = if (said != null && sleep != null) sleep else if (buffered > 0) T.BUFFER + " " + T.bufferValue(buffered) else null
        if (middle != null) Box(Modifier.padding(start = 4.dp, end = 8.dp), Alignment.CenterEnd) {
            @Composable fun Said(text: String, modifier: Modifier = Modifier) = Text(text, color = Sand, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, softWrap = false, modifier = modifier)
            // the room of the longest number: what is beside it does not move as the number grows
            if (middle !== sleep) Said(T.BUFFER + " 00:00", Modifier.alpha(0f).clearAndSetSemantics { })
            Said(middle)
        }
        word?.invoke()
        if (rec.armed) LineButton("✕", onCancelArm)
        else if (rec.background != null && !rec.backgroundHere) LineButton("■", onStopBackground)
        // its place is kept: the word beside it stays where it was
        if (said == null) Box(contentAlignment = Alignment.CenterEnd) {
            RecTime(rec, 12.sp, Modifier.alpha(0f).clearAndSetSemantics {}, "88:88")
            if (rec.recording) RecTime(rec, 12.sp)
        } else if (rec.recording) RecTime(rec, 12.sp)
    }
}

@Composable
internal fun RecTime(rec: RecState, size: TextUnit, modifier: Modifier = Modifier, time: String = clock(rec.seconds)) =
    Text("● $time", color = LED_RED, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false, modifier = modifier.padding(start = 4.dp))

@Composable
private fun LineButton(sign: String, onClick: () -> Unit) = Box(
    Modifier.feeling(LINE_ABOVE, LINE_BELOW).clickable(onClick = onClick).widthIn(min = 48.dp).padding(top = LINE_ABOVE, bottom = LINE_BELOW).height(LINE_HIGH), Alignment.Center,
) { Text(sign, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp) }

internal val PANEL_SIDE = 8.dp
/** the round key and the ones around it */
private val ROUND = 64.dp
private val KEY_HIGH = 48.dp
private val LINE_HIGH = 16.dp
/** the finger is felt so far over and under the small line */
private val LINE_ABOVE = 22.dp
private val LINE_BELOW = 10.dp
