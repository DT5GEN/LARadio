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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecPress
import app.smradio.playback.rec.RecState
import app.smradio.text.asString
import kotlin.math.roundToInt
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
    val axes = remember { KeyAxes() }
    Column(
        Modifier.onPlaced { axes.panel = it }.fillMaxWidth().background(Panel).drawBehind { drawLine(edge, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.navigationBarsPadding().padding(start = PANEL_SIDE, end = PANEL_SIDE, top = 5.dp, bottom = 4.dp),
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
            else InfoLine(ui, axes, bufferedSec, sleepEnd, rec, onCancelArm, lines, onStopBackground, scheduled) { size, note, wide ->
                TextLamp(SongText.of(lyricsReady, lyricsSynced), lyricsOpen, ui.isPlaying, songOf(ui), size, onLyrics, Modifier.feeling(LINE_ABOVE, LINE_BELOW), LINE_ABOVE, LINE_BELOW, note, wide)
            }
        }
        if (ui.stationId == null) return@Column
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            val side = if (maxWidth < 330.dp) 48.dp else 54.dp
            val size = TransportSize.of(minOf(maxWidth - side * 2 - 12.dp, 240.dp), ROUND, KEY_HIGH, 20.sp)
            val lift = (ROUND - KEY_HIGH) / 2
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                UnderLed({ LedLamp(if (eqOn) Lit else null, tag = "led-eq") }, lift) { EqKey(eqOn, eqOpen, onEq, Modifier.size(side, KEY_HIGH + KEY_TRAVEL)) }
                UnderLed({ AirLamp(ui) }) { Transport(ui, size, onPrev, onNext, Modifier.onPlaced { axes.play = axes.middle(it) }) { PlayKey(ui, 24.sp, onToggle, onGoLive, onPowerOff, held, it) } }
                if (ownSong) UnderLed({ LedLamp(null, dark = LED_RED, tag = "led-rec") }, lift) {
                    PressKey(onRecStop, Modifier.size(side, KEY_HIGH + KEY_TRAVEL), paint = KeyPaint.AMBER, seed = 33) { SignedWord(T.BACK_TO_RADIO, it, 11.sp) }
                } else UnderLed({ RecLamp(rec) }, lift) { RecKey(rec, onRec, Modifier.onPlaced { axes.rec = axes.middle(it) }.size(side, KEY_HIGH + KEY_TRAVEL)) }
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
internal fun RecLamp(rec: RecState) {
    val flash by refusalFlash(rec.refusedAt)
    LedLamp(if (flash ?: (rec.recording || rec.backgroundHere)) LED_RED else null, dark = LED_RED, tag = "led-rec")
}

/** An answer to a press on REC is read aloud at once. */
internal fun Modifier.answers(rec: RecState): Modifier = if (rec.refusedAt == null) this else semantics { liveRegion = LiveRegionMode.Assertive }

/** The name, as wide as the display, and the line of the song under it. */
@Composable
internal fun StationAndSong(ui: PlayerUi, broken: Boolean, lines: MarqueeSequence, modifier: Modifier, name: TextUnit, song: TextUnit, said: String? = null) = Column(modifier) {
    MarqueeText(
        ui.stationName ?: "", color = if (ui.off) Muted else TextMain, fontWeight = FontWeight.Bold, fontSize = name,
        modifier = Modifier.fillMaxWidth().holdName(ui.heldId), sequence = lines, slot = 0,
    )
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

/** Where the middles of ▶ and REC are, from the keys themselves; the line over them is laid out by it. */
@Stable
internal class KeyAxes {
    var panel: LayoutCoordinates? = null
    var line by mutableFloatStateOf(Float.NaN)
    var play by mutableFloatStateOf(Float.NaN)
    var rec by mutableFloatStateOf(Float.NaN)

    fun left(of: LayoutCoordinates): Float = panel?.takeIf { it.isAttached }?.localPositionOf(of, Offset.Zero)?.x ?: Float.NaN
    fun middle(of: LayoutCoordinates): Float = left(of) + of.size.width / 2f
}

/** What stays for long takes turns with the places of the line: each is read, then they are seen again. [states]: what it is and how long its words are. */
@Composable
private fun lastingTurn(states: List<Pair<String, Int>>): String? {
    var turn by remember { mutableStateOf<String?>(null) }
    val onScreen = LocalOnScreen.current
    val ids = states.map { it.first }
    LaunchedEffect(ids) {
        if (ids.isEmpty()) { turn = null; return@LaunchedEffect }
        endlessly {
            for ((id, letters) in states) { onScreen.awaitOnScreen(); turn = id; delay(RecPress.saidMs(letters)) }
            turn = null
            delay(PLACES_MS)
        }
    }
    return turn?.takeIf { it in ids }
}

/** The small line of the display, each thing at its own place ([InfoPlaces]); what the recording or the timer says runs over the first three. */
@Composable
internal fun InfoLine(
    ui: PlayerUi,
    axes: KeyAxes,
    bufferedSec: StateFlow<Int>,
    sleepEnd: StateFlow<Long?>,
    rec: RecState,
    onCancelArm: () -> Unit = {},
    lines: MarqueeSequence? = null,
    onStopBackground: () -> Unit = {},
    scheduled: String? = null,
    word: @Composable (size: TextUnit, note: Boolean, wide: Dp) -> Unit,
) = BoxWithConstraints(Modifier.onPlaced { axes.line = axes.left(it) }.fillMaxWidth().height(maxOf(LINE_HIGH, with(LocalDensity.current) { (11.sp * 1.3f).toDp() })), Alignment.CenterStart) {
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
    val background = rec.background?.let { T.background(it) }
    val turn = lastingTurn(listOfNotNull(background?.let { BACKGROUND to it.length }, scheduled?.let { SCHEDULED to it.length }, sleep?.let { ASLEEP to 0 }))
    val said = when {
        rec.message != null -> rec.message.asString()
        rec.armed -> T.waitingSong(clock(rec.seconds)) + (rec.title?.let { T.nowPlaying(it) } ?: "")
        turn == BACKGROUND -> background
        turn == SCHEDULED -> scheduled
        turn == ASLEEP -> sleep
        else -> null
    }

    val live = liveSaid(ui)
    val onAir = live != null && live.second == Lit
    val tag = live?.takeIf { !onAir }
    val number = if (buffered > 0 && !ui.off) T.BUFFER + " " + T.bufferValue(buffered) else null
    val stream = ui.info.asString(); val rate = stream.substringBefore(" · ")

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val plain = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace))
    val longest = T.FROM_BUFFER + " −00:00"; val paused = T.PAUSED + " −00:00"; val net = stringResource(R.string.no_net_tag)
    // the room of the longest number: what is beside it does not move as the number grows
    val template = T.BUFFER + " " + if (buffered < 100) T.bufferValue(99) else "00:00"
    val air = T.ON_AIR; val noted = stringResource(R.string.lyrics_button); val bare = stringResource(R.string.lyrics_word)
    val wide = constraints.maxWidth.toFloat()
    val play = (axes.play - axes.line).takeIf { !it.isNaN() } ?: (wide / 2)
    val recAxis = (axes.rec - axes.line).takeIf { !it.isNaN() } ?: (wide - with(density) { 17.dp.toPx() })
    val edge = wide + with(density) { OVER_EDGE.toPx() }
    val at = remember(wide, play, recAxis, density, plain, longest, template, stream, onAir, tag != null) {
        with(density) {
            fun wide(t: String, size: TextUnit, bold: Boolean = true) = if (t.isEmpty()) 0f else measurer.measure(t, plain.copy(fontSize = size, fontWeight = if (bold) FontWeight.Bold else null), maxLines = 1, softWrap = false).size.width.toFloat()
            InfoPlaces.of(play, recAxis, edge, LINE_GAP.toPx()) { k ->
                val most = maxOf(wide(longest, TAG_SIZE * k), wide(paused, TAG_SIZE * k), wide(net, TAG_SIZE * k)) + TAG_SIDE.toPx() * 2
                InfoPlaces.Widths(
                    wide(stream, LINE_SIZE * k, false), wide(rate, LINE_SIZE * k, false), if (onAir) wide(air, TAG_SIZE * k) + TAG_SIDE.toPx() * 2 else 0f, if (tag != null) most else wide(template, LINE_SIZE * k, false), most,
                    wide(noted, LINE_SIZE * k) + WORD_SIDE.toPx() * 2, wide(bare, LINE_SIZE * k) + WORD_SIDE.toPx() * 2, wide("● 88:88", LINE_SIZE * k),
                )
            }
        }
    }
    val size = LINE_SIZE * at.scale

    if (said != null) Row(Modifier.width(with(density) { (at.word - LINE_GAP.toPx()).coerceAtLeast(0f).toDp() }), verticalAlignment = Alignment.CenterVertically) {
        MarqueeText(
            said, color = if (said == scheduled) LED_RED else if (said == background) Muted else Sand, fontFamily = FontFamily.Monospace, fontSize = LINE_SIZE,
            modifier = Modifier.weight(1f).answers(rec), sequence = lines, slot = 2, urgent = rec.message != null,
        )
        if (rec.armed) LineButton("✕", onCancelArm)
        else if (said == background && !rec.backgroundHere) LineButton("■", onStopBackground)
    } else {
        // nothing of these runs: the turn goes on to the lines above
        if (lines != null) LaunchedEffect(lines, lines.turn) { if (lines.turn == 2) { delay(MarqueeTiming.SKIP_MS); lines.done(2) } }
        if (at.stream != InfoPlaces.Stream.NONE) Text(if (at.stream == InfoPlaces.Stream.WHOLE) stream else rate, color = Muted, fontFamily = FontFamily.Monospace, fontSize = size, maxLines = 1, softWrap = false)
        at.air?.let { Box(Modifier.middleAt(it)) { Tag(air, Lit, size = TAG_SIZE * at.scale) } }
        if (tag != null) Box(Modifier.middleAt(play).testTag("line-buffer")) { Tag(tag.first, tag.second, size = TAG_SIZE * at.scale) }
        else if (number != null) Box(Modifier.middleAt(play).testTag("line-buffer")) { Text(number, color = Sand, fontFamily = FontFamily.Monospace, fontSize = size, maxLines = 1, softWrap = false) }
    }
    Box(Modifier.middleAt(at.word + at.wordWide / 2)) { word(size, at.note, with(density) { at.wordWide.toDp() }) }
    if (rec.recording) {
        // an hour and more: to the edge of the display, and smaller where the word is near
        val time = "● " + longClock(rec.seconds)
        val long = rec.seconds >= 3_600
        val room = if (long) edge - at.wordEnd - with(density) { LINE_GAP.toPx() } else (edge - recAxis) * 2
        val (letters, whole) = remember(time.length, size, plain, room, density) {
            fun wide(k: Float) = measurer.measure(time.replace(Regex("[0-9]"), "0"), plain.copy(fontSize = size * k, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false).size.width.toFloat()
            var k = 1f
            while (k > 0.5f && wide(k) > room) k -= 0.04f
            size * k to wide(k)
        }
        Box(Modifier.middleAt(if (long) edge - whole / 2 else recAxis).testTag("line-time")) {
            Text(time, color = LED_RED, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = letters, maxLines = 1, softWrap = false)
        }
    }
}

/** As wide as the line, with its content in the middle of [x]. */
private fun Modifier.middleAt(x: Float): Modifier = layout { measurable, room ->
    val placed = measurable.measure(Constraints(maxHeight = room.maxHeight))
    layout(room.maxWidth, placed.height) { placed.place((x - placed.width / 2f).roundToInt(), 0) }
}

@Composable
internal fun RecTime(rec: RecState, size: TextUnit, modifier: Modifier = Modifier) =
    Text("● ${longClock(rec.seconds)}", color = LED_RED, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false, modifier = modifier.padding(start = 8.dp).testTag("rec-time"))

private const val BACKGROUND = "background"
private const val SCHEDULED = "scheduled"
private const val ASLEEP = "sleep"
/** how long the stream and the buffer are seen between two of these */
private const val PLACES_MS = 15_000L
private val LINE_SIZE = 11.sp
private val TAG_SIZE = 10.sp
private val LINE_GAP = 3.dp
/** the time of the recording may go so far over the margin of the display */
private val OVER_EDGE = 8.dp

@Composable
private fun LineButton(sign: String, onClick: () -> Unit) = Box(
    Modifier.feeling(LINE_ABOVE, LINE_BELOW).clickable(onClick = onClick).widthIn(min = 48.dp).padding(top = LINE_ABOVE, bottom = LINE_BELOW).height(LINE_HIGH), Alignment.Center,
) { Text(sign, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp) }

internal val PANEL_SIDE = 8.dp
/** the round key and the ones around it */
private val ROUND = 64.dp
private val KEY_HIGH = 48.dp
private val LINE_HIGH = WORD_HIGH
/** the finger is felt so far over and under the small line */
private val LINE_ABOVE = 22.dp
private val LINE_BELOW = 9.dp
