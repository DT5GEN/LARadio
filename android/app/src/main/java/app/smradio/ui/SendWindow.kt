package app.smradio.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.clip.Area
import app.smradio.clip.ClipCost
import app.smradio.clip.ClipGallery
import app.smradio.clip.ClipGrip
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipSight
import app.smradio.clip.ClipSound
import app.smradio.clip.ClipTheme
import app.smradio.clip.FilmActivity
import app.smradio.clip.LineShow
import app.smradio.playback.rec.Recording
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Opens the window "send" for one recording; null: it goes whole at once. */
internal val LocalSendSong = staticCompositionLocalOf<((Recording) -> Unit)?> { null }

/** "Send": the whole song, a piece of it as a sound or as a video (D-242, D-243). */
@Composable
internal fun SendWindow(ui: SendUi, vm: SendViewModel, recording: Boolean) {
    // what has a picture or the track of the song needs all of a screen that lies on its side
    val side = isLandscape() && (ui.step == SendUi.Step.PIECE || ui.step == SendUi.Step.VIDEO || ui.video && (ui.step == SendUi.Step.WORK || ui.step == SendUi.Step.DONE))
    // all of the video first: that is what is chosen
    var close by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(side && close) { vm.fine(side && close) }
    if (side) SendSide(ui, vm, recording, close) { close = it } else SendDialog(ui, vm, recording)
}

@Composable
private fun SendDialog(ui: SendUi, vm: SendViewModel, recording: Boolean) = RetroDialog(
    onDismissRequest = vm::back,
    title = { SongName(ui) },
    text = {
        // an own car is seen while it is put right below; on a low screen the picture is scrolled away as usual
        val stays = ui.step == SendUi.Step.VIDEO && ui.mine != null && LocalConfiguration.current.screenHeightDp >= HIGH_DP
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (stays) Still(ui, vm)
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (ui.step) {
                SendUi.Step.CHOICE -> Choice(ui, vm)
                SendUi.Step.PIECE -> Piece(ui, vm, recording)
                SendUi.Step.VIDEO -> Video(ui, vm, recording, still = !stays)
                SendUi.Step.WORK -> Work(ui)
                SendUi.Step.DONE -> { DoneSaid(ui); DoneSend(ui, vm); Done(ui, vm) }
                // a page of its own ([SendPages])
                SendUi.Step.SYNC, SendUi.Step.FIND -> Unit
            }
            ui.problem?.let { Said(stringResource(wordsOf(it)), warn = true) }
        }
        // what the window is for is seen on a low screen and with big letters too
        if (ui.step == SendUi.Step.PIECE) PieceGo(ui, vm)
        }
    },
    confirmButton = {
        when (ui.step) {
            SendUi.Step.WORK -> WindowWord(stringResource(R.string.update_cancel), vm::cancel)
            else -> WindowWord(stringResource(R.string.close), vm::close)
        }
    },
    dismissButton = if (ui.step == SendUi.Step.PIECE || ui.step == SendUi.Step.VIDEO || ui.step == SendUi.Step.DONE) ({ WindowWord(stringResource(R.string.back_caps), vm::back) }) else null,
)

/**
 * On its side (D-270): the frame of the video or the track of the song, and beside it all that is pressed. What the step is
 * for stands at the bottom and is never scrolled away.
 */
@Composable
private fun SendSide(ui: SendUi, vm: SendViewModel, recording: Boolean, close: Boolean, onClose: (Boolean) -> Unit) {
    BackHandler(onBack = vm::back)
    val looks = if (ui.step == SendUi.Step.VIDEO) rememberLooks(ui, vm) else null
    BothSides(
        picture = {
            if (ui.step == SendUi.Step.PIECE) Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { SongName(ui); PieceTrack(ui, vm) }
            else SideStill(ui, vm, close)
        },
        modifier = Modifier.keepTaps(),
    ) {
        val top = @Composable { SideTop(close.takeIf { ui.step != SendUi.Step.PIECE }, onClose, vm::close) }
        val problem = @Composable { ui.problem?.let { Said(stringResource(wordsOf(it)), warn = true) } ?: Unit }
        when (ui.step) {
            SendUi.Step.VIDEO -> SideColumn(top, foot = { SideFoot(vm::back) { MakeVideo(vm, looks) } }) { problem(); VideoChoices(ui, vm, recording, looks!!); VideoOwn(ui, vm, recording, looks) }
            SendUi.Step.WORK -> SideColumn(top, foot = { WindowButton(stringResource(R.string.update_cancel), false, vm::cancel) }) { Work(ui) }
            SendUi.Step.DONE -> SideColumn(top, foot = { SideFoot(vm::back) { DoneSend(ui, vm) } }) { DoneSaid(ui); Done(ui, vm); problem() }
            else -> SideColumn(top, foot = { SideFoot(vm::back) { PieceGo(ui, vm) } }) { problem(); PieceChoices(ui, vm, recording) }
        }
    }
}

/** "Back" and what the step is for. */
@Composable
private fun SideFoot(back: () -> Unit, main: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { WindowWord(stringResource(R.string.back_caps), back); Box(Modifier.weight(1f)) { main() } }

@Composable
private fun SongName(ui: SendUi) = Text(listOf(ui.rec.artist, ui.rec.title).filterNot { it.isNullOrBlank() }.joinToString(" — "), color = TextMain, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Work(ui: SendUi) {
    Said(if (ui.video) stringResource(R.string.clip_making, ui.percent) else stringResource(R.string.clip_sound_making))
    if (ui.video) {
        LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth(), color = Lit, trackColor = Panel2)
        Said(stringResource(R.string.clip_leave))
    }
}

/** The piece goes as a sound, or back to the video it was chosen for. */
@Composable
private fun PieceGo(ui: SendUi, vm: SendViewModel) =
    if (ui.forVideo) WindowButton(stringResource(R.string.film_ready), true, vm::video) else WindowButton(stringResource(R.string.send_sound), true) { vm.make(video = false) }

@Composable
private fun Choice(ui: SendUi, vm: SendViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preparing = stringResource(R.string.share_preparing)
    val format = RecShare.formatOf(ui.rec)
    val size = ui.rec.sizeBytes.takeIf { it >= 50_000 }?.let { stringResource(R.string.send_mb, megabytes(it)) }
    SendKind(stringResource(R.string.send_whole), listOfNotNull(stringResource(R.string.send_whole_is), format, size), true, { whole(it) }) {
        if (RecShare.needsRepack(listOf(ui.rec))) Toast.makeText(context, preparing, Toast.LENGTH_SHORT).show()
        scope.launch {
            RecShare.share(context, listOf(ui.rec))?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            vm.close()
        }
    }
    SendKind(stringResource(R.string.send_piece), listOf(stringResource(R.string.send_piece_is), "M4A"), false, { cut(it) }, vm::piece)
    SendKind(stringResource(R.string.send_video), listOf(stringResource(R.string.send_video_is), "MP4"), false, { film(it) }, vm::video)
}

/** What can be sent, and what the other app gets: read out together. */
@Composable
private fun SendKind(name: String, what: List<String>, main: Boolean, sign: DrawScope.(Color) -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (main) Lit else Panel2).border(BorderStroke(1.dp, if (main) Lit else Line), shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (main) Bg else Sand
        Canvas(Modifier.size(24.dp)) { sign(color) }
        Column(Modifier.weight(1f)) {
            Text(name, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(what.joinToString(" · "), color = if (main) Bg else Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** How loud it is, as on a tape. */
private fun DrawScope.whole(color: Color) = bars(color, listOf(0.25f, 0.55f, 1f, 0.45f, 0.75f, 0.3f), 0f, 1f)

private fun DrawScope.bars(color: Color, high: List<Float>, from: Float, to: Float) {
    val step = size.width * (to - from) / high.size
    for ((i, h) in high.withIndex()) drawRect(color, Offset(size.width * from + i * step + step * 0.2f, size.height * (1 - h * 0.9f) / 2), Size(step * 0.6f, size.height * h * 0.9f))
}

/** The same between two edges, and a little of what is left out. */
private fun DrawScope.cut(color: Color) {
    val w = size.width
    bars(color, listOf(0.6f, 0.9f, 0.5f), 0.3f, 0.7f)
    for (x in listOf(0.22f, 0.78f)) drawRect(color, Offset(w * x - 1.dp.toPx(), size.height * 0.08f), Size(2.dp.toPx(), size.height * 0.84f))
    for (x in listOf(0f, 0.86f)) drawRect(color, Offset(w * x, size.height / 2 - 1.dp.toPx()), Size(w * 0.14f, 2.dp.toPx()))
}

/** A screen with the sign of playing. */
private fun DrawScope.film(color: Color) {
    val line = 2.dp.toPx()
    val w = size.width
    val h = size.height
    drawRoundRect(color, Offset(line / 2, h * 0.12f), Size(w - line, h * 0.76f), CornerRadius(3.dp.toPx()), style = Stroke(line))
    drawPath(Path().apply { moveTo(w * 0.4f, h * 0.32f); lineTo(w * 0.7f, h * 0.5f); lineTo(w * 0.4f, h * 0.68f); close() }, color)
}

/** "8,5" in the letters of the language. */
@Composable
private fun megabytes(bytes: Long): String = "%.1f".format(LocalConfiguration.current.locales[0], bytes / 1_000_000f)

@Composable
private fun Piece(ui: SendUi, vm: SendViewModel, recording: Boolean) {
    PieceLengths(ui, vm)
    PieceTrack(ui, vm)
    PieceWords(ui, vm, recording)
}

@Composable
private fun PieceChoices(ui: SendUi, vm: SendViewModel, recording: Boolean) { PieceLengths(ui, vm); PieceWords(ui, vm, recording) }

@Composable
private fun PieceLengths(ui: SendUi, vm: SendViewModel) =
    Chips {
        for (sec in ClipRange.LENGTHS) FilterChip(stringResource(R.string.send_seconds, sec), !ui.free && ui.range.lengthMs == sec * 1000L, Lit, { vm.length(sec * 1000L) }, tooLong(ui, sec * 1000L))
        FilterChip(stringResource(R.string.send_all), !ui.free && ui.whole, Lit, vm::whole, tooLong(ui, ui.songMs))
        ByVideo(ui, vm)
    }

/** The place of the piece in the song, and its words. */
@Composable
private fun PieceTrack(ui: SendUi, vm: SendViewModel) {
    LoudBar(ui, vm::start, vm::edge)
    Sides(stringResource(R.string.send_second_back), stringResource(R.string.send_second_on), { vm.nudge(-1_000) }, { vm.nudge(1_000) }) {
        Text("${timeOf(ui.range.startMs)} – ${timeOf(ui.range.endMs)} · ${spanOf(ui.range.lengthMs)}", color = Lit, fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
    Limits(ui)
    if (ui.lines.isNotEmpty()) Sides(stringResource(R.string.send_line_back), stringResource(R.string.send_line_on), { vm.toLine(false) }, { vm.toLine(true) }) {
        Said(ui.line?.let { stringResource(R.string.send_begins, it) } ?: "…")
    }
}

@Composable
private fun PieceWords(ui: SendUi, vm: SendViewModel, recording: Boolean) {
    Words(ui.words, vm)
    if (recording) Said(stringResource(R.string.send_rec_goes), warn = true)
    WindowButton(stringResource(if (ui.playing) R.string.send_stop else R.string.send_listen), false, vm::listen)
}

/** The way to put the text right along this recording, or to find one. */
@Composable
private fun Words(words: RecText?, vm: SendViewModel) = when {
    words == null -> Unit
    words.timed -> {
        if (words.offsetMs == null) Text(stringResource(R.string.send_words_off), color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        FilterChip(stringResource(R.string.send_sync), false, Sand, vm::sync)
    }
    words.lyrics != null -> Said(stringResource(R.string.send_no_times))
    words.song != null -> FilterChip(stringResource(R.string.send_find_text), false, Sand, vm::findText)
    else -> Unit
}

/** Longer than the video: pressed it is as long as that; null: it may be so long. */
@Composable
private fun tooLong(ui: SendUi, ms: Long): String? = if (ui.short && ms > ui.mostMs) fits(ui) else null

@Composable
private fun fits(ui: SendUi) = stringResource(R.string.clip_song_fits, spanOf(ui.mostMs))

/** As long as the listener's own video. */
@Composable
private fun ByVideo(ui: SendUi, vm: SendViewModel) { ui.byVideo?.let { FilterChip(stringResource(R.string.clip_by_video), !ui.free && ui.range == it, Lit, vm::byVideo) } }

/** Why it is not longer. */
@Composable
private fun Limits(ui: SendUi) {
    if (ui.short && ui.sound != ClipSound.NO_SONG) Said(fits(ui))
    if (ui.most) Said(stringResource(R.string.send_most))
    if (ui.cut) Said(stringResource(R.string.clip_cut))
}

/** What is between two buttons that move it back and on; held down they go on by themselves, faster and faster. */
@Composable
private fun Sides(backName: String, onName: String, back: () -> Unit, on: () -> Unit, what: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Side("‹", backName, back)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { what() }
        Side("›", onName, on)
    }

@Composable
private fun Side(sign: String, name: String, onStep: () -> Unit) {
    val step by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    Box(
        Modifier.size(48.dp)
            .semantics { contentDescription = name; role = Role.Button; onClick { step(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    step()
                    val held = scope.launch { delay(HELD_MS); var pause = 160L; while (true) { step(); delay(pause); pause = (pause * 9 / 10).coerceAtLeast(40) } }
                    try { waitForUpOrCancellation() } finally { held.cancel() }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics {}) }
}
private const val HELD_MS = 450L

/** The song and the piece of it: how high the finger comes down decides what moves, an edge on the track or the whole piece on the line under it. */
@Composable
private fun LoudBar(ui: SendUi, onStart: (Long) -> Unit, onEdge: (first: Boolean, ms: Long) -> Unit) = Column(Modifier.fillMaxWidth()) {
    var held by remember { mutableStateOf<ClipGrip?>(null) }
    // nowhere to go: the piece is the whole song
    val moves = ui.range.lengthMs < ui.songMs
    fun move(grip: ClipGrip, to: ClipRange) = when (grip) { ClipGrip.START -> onEdge(true, to.startMs); ClipGrip.END -> onEdge(false, to.endMs); ClipGrip.ALL -> onStart(to.startMs) }
    Box(Modifier.fillMaxWidth().height(72.dp)) {
        Track(ui, held, Modifier.matchParentSize().testTag(SEND_TRACK).takes(ui, true, { held = it }, ::move) { x, from, to -> ClipGrip.of(x, from, to) })
        // for the one who does not see the bar: each edge is a thing of its own
        val middle = ((ui.range.startMs + ui.range.endMs) / 2f / ui.songMs.coerceAtLeast(1)).coerceIn(0.1f, 0.9f)
        Row(Modifier.matchParentSize()) {
            val r = ui.range
            Box(Modifier.weight(middle).fillMaxHeight().slides(stringResource(R.string.send_start), r.startMs, (r.endMs - ui.mostMs).coerceAtLeast(0), r.endMs - ClipRange.least(ui.mostMs)) { onEdge(true, it) })
            Box(Modifier.weight(1 - middle).fillMaxHeight().slides(stringResource(R.string.send_end), r.endMs, r.startMs + ClipRange.least(ui.mostMs), (r.startMs + ui.mostMs).coerceAtMost(ui.songMs)) { onEdge(false, it) })
        }
    }
    WholeLine(
        ui, held == ClipGrip.ALL, moves,
        Modifier.fillMaxWidth().height(48.dp).testTag(SEND_LINE)
            .slides(stringResource(R.string.send_frame), ui.range.startMs, 0, ui.songMs - ui.range.lengthMs, onStart)
            .takes(ui, moves, { held = it }, ::move) { _, _, _ -> ClipGrip.ALL },
    )
}

internal const val SEND_TRACK = "send-track"
internal const val SEND_LINE = "send-line"
internal const val SEND_LOOKS = "send-looks"
internal const val SEND_STILL = "send-still"

/** For TalkBack: a slider that says the time it stands at. */
private fun Modifier.slides(name: String, ms: Long, from: Long, to: Long, onMove: (Long) -> Unit) = semantics {
    contentDescription = name
    stateDescription = timeOf(ms)
    progressBarRangeInfo = ProgressBarRangeInfo(ms.toFloat(), from.toFloat()..to.coerceAtLeast(from).toFloat())
    setProgress { onMove(it.toLong()); true }
}

/**
 * What the finger took at its first touch goes with it until it is lifted, wherever it goes. A touch that does not move
 * changes nothing; a short shake says that something is taken, and that it can go no further.
 */
@Composable
private fun Modifier.takes(ui: SendUi, on: Boolean, onHeld: (ClipGrip?) -> Unit, move: (ClipGrip, ClipRange) -> Unit, what: (x: Float, from: Float, to: Float) -> ClipGrip): Modifier {
    val now by rememberUpdatedState(ui)
    val go by rememberUpdatedState(move)
    val haptic = LocalHapticFeedback.current
    if (!on) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val around = ClipGrip.AROUND.dp.toPx()
            val song = now.songMs
            val msAPoint = song / (size.width - around * 2)
            val piece = now.range
            val most = now.mostMs
            fun dp(ms: Long) = ms / msAPoint / density
            val grip = what((down.position.x - around) / density, dp(piece.startMs), dp(piece.endMs))
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onHeld(grip)
            try {
                var moved = false
                var last = piece
                var stuck = false
                horizontalDrag(down.id) {
                    it.consume()
                    val x = it.position.x - down.position.x
                    // a finger that rests trembles a little
                    if (!moved && abs(x) < STILL_DP.dp.toPx()) return@horizontalDrag
                    moved = true
                    val by = (x * msAPoint).toLong()
                    val to = grip.moved(piece, song, by, most)
                    if (to != last) go(grip, to)
                    last = to
                    val end = grip.stuck(piece, song, by, most)
                    if (end && !stuck) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    stuck = end
                }
            } finally { onHeld(null) }
        }
    }
}
private const val STILL_DP = 3f

/** How loud the song is along its length; the piece is lit, what is held is yellow. */
@Composable
private fun Track(ui: SendUi, held: ClipGrip?, modifier: Modifier) = Canvas(modifier) {
    val song = ui.songMs.coerceAtLeast(1).toFloat()
    val around = ClipGrip.AROUND.dp.toPx()
    val wide = size.width - around * 2
    val from = around + ui.range.startMs / song * wide
    val to = around + ui.range.endMs / song * wide
    drawRect(Panel2, Offset(from, 0f), Size(to - from, size.height))
    val step = wide / ui.loud.size
    for ((i, level) in ui.loud.withIndex()) {
        val x = around + i * step
        val high = (size.height * 0.86f * level).coerceAtLeast(2.dp.toPx())
        val inside = x + step / 2 in from..to
        drawRect(if (inside) Lit else Dim, Offset(x + step * 0.15f, (size.height - high) / 2), Size(step * 0.7f, high))
    }
    for ((x, edge) in listOf(from to ClipGrip.START, to to ClipGrip.END)) {
        val color = if (held == edge || held == ClipGrip.ALL) Sand else Lit
        drawRect(color, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        // something to take hold of, outside the piece
        val knob = Size(9.dp.toPx(), 26.dp.toPx())
        drawRoundRect(color, Offset(if (edge == ClipGrip.START) x - knob.width else x, (size.height - knob.height) / 2), knob, CornerRadius(4.dp.toPx()))
    }
    if (ui.playing) drawRect(Sand, Offset(from + (to - from) * (ui.heardMs.toFloat() / ui.range.lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f), 0f), Size(2.dp.toPx(), size.height))
}

/** The arrow under the piece, from its beginning to its end, with a handle in the middle; a short piece has the handle only. */
@Composable
private fun WholeLine(ui: SendUi, held: Boolean, moves: Boolean, modifier: Modifier) = Canvas(modifier) {
    val color = if (!moves) Dim else if (held) Sand else Lit
    val around = ClipGrip.AROUND.dp.toPx()
    val wide = size.width - around * 2
    val song = ui.songMs.coerceAtLeast(1).toFloat()
    val from = ui.range.startMs / song * wide
    val to = ui.range.endMs / song * wide
    val y = size.height / 2
    // where it can go
    val rail = 3.dp.toPx()
    drawRoundRect(Dim, Offset(around, y - rail / 2), Size(wide, rail), CornerRadius(rail / 2))
    if (ClipGrip.arrows(from / density, to / density)) {
        drawRect(color, Offset(around + from, y - 1.dp.toPx()), Size(to - from, 2.dp.toPx()))
        for ((x, side) in listOf(around + from to 1, around + to to -1)) drawPath(
            Path().apply { moveTo(x, y); lineTo(x + side * 8.dp.toPx(), y - 6.dp.toPx()); lineTo(x + side * 8.dp.toPx(), y + 6.dp.toPx()); close() }, color,
        )
    }
    val middle = around + ClipGrip.handle(from / density, to / density, wide / density) * density
    val handle = Size(ClipGrip.HANDLE.dp.toPx(), 22.dp.toPx())
    drawRoundRect(color, Offset(middle - handle.width / 2, y - handle.height / 2), handle, CornerRadius(6.dp.toPx()))
    for (i in -1..1) drawRect(Bg, Offset(middle + (i * 7 - 1).dp.toPx(), y - 5.dp.toPx()), Size(2.dp.toPx(), 10.dp.toPx()))
}

@Composable
private fun Video(ui: SendUi, vm: SendViewModel, recording: Boolean, still: Boolean) {
    val looks = rememberLooks(ui, vm)
    if (still) Still(ui, vm)
    VideoChoices(ui, vm, recording, looks)
    MakeVideo(vm, looks)
    VideoOwn(ui, vm, recording, looks)
}

/** The dial of the looks. */
private class Looks(val themes: List<ClipTheme>, val dial: Dial, private val vm: SendViewModel) {
    /** pressed while the dial still runs: what is under the needle counts */
    fun settled() { if (dial.turn.turning) { dial.turn.put(dial.turn.index); vm.theme(themes[dial.turn.index]) } }
}

@Composable
private fun rememberLooks(ui: SendUi, vm: SendViewModel): Looks {
    val now = LocalNow.current
    val themes = remember { Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault()).let { ClipTheme.order(it.monthValue, it.dayOfMonth) } }
    val at = themes.indexOf(ui.theme)
    val dial = rememberDial(themes.map { stringResource(THEMES.getValue(it)) }, at, DIAL_SCALE)
    LaunchedEffect(ui.theme, dial) { if (!dial.turn.turning && dial.turn.index != at) dial.turn.put(at) }
    return Looks(themes, dial, vm)
}

@Composable
private fun MakeVideo(vm: SendViewModel, looks: Looks?) = WindowButton(stringResource(R.string.clip_make), true) { looks?.settled(); vm.make(video = true) }

@Composable
private fun VideoChoices(ui: SendUi, vm: SendViewModel, recording: Boolean, looks: Looks) {
    val context = LocalContext.current
    if (ui.own != null) Said(stringResource(R.string.clip_move))
    if (ui.mine != null) Said(stringResource(R.string.car_move))
    GenreDial(looks.dial, Modifier.testTag(SEND_LOOKS), say = R.string.clip_look_say, looks = true, voice = rememberDialSound()) { vm.theme(looks.themes[it]) }
    if (ui.theme.car != null) WindowButton(stringResource(R.string.car_put), false) { looks.settled(); vm.ownCar() }
    if (ui.theme == ClipTheme.OWN) OwnCar(ui, vm)
    if (ui.own != null) {
        Chips {
            FilterChip(stringResource(R.string.clip_tall), ui.scene.look == ClipLook.TALL, Lit) { vm.look(ClipLook.TALL) }
            FilterChip(stringResource(R.string.clip_wide), ui.scene.look == ClipLook.WIDE, Lit) { vm.look(ClipLook.WIDE) }
        }
        Chips {
            FilterChip(stringResource(R.string.clip_song), ui.sound == ClipSound.SONG, Lit) { vm.sound(ClipSound.SONG) }
            if (ui.own.sound) FilterChip(stringResource(R.string.clip_both), ui.sound == ClipSound.BOTH, Lit) { vm.sound(ClipSound.BOTH) }
            FilterChip(stringResource(R.string.clip_no_song), ui.sound == ClipSound.NO_SONG, Lit) { vm.sound(ClipSound.NO_SONG) }
        }
        if (ui.sound == ClipSound.BOTH) WindowButton(stringResource(R.string.film_volume_song), false) { looks.settled(); vm.film(recording)?.let { FilmActivity.open(context, it) } }
        if (ui.sound == ClipSound.NO_SONG) {
            Said(stringResource(R.string.clip_no_song_hint))
            if (ui.own.sound) FilterChip((if (ui.ownSound) "✓ " else "✕ ") + stringResource(R.string.clip_own_sound), ui.ownSound, Lit) { vm.ownSound(!ui.ownSound) }
        }
    }
    if (ui.sound != ClipSound.NO_SONG) Chips {
        if (ui.lines.isNotEmpty() || ui.words?.song != null) FilterChip(stringResource(if (ui.lines.isNotEmpty() && ui.show == LineShow.IN) R.string.clip_words_in else R.string.clip_words_out), ui.lines.isNotEmpty() && ui.show == LineShow.IN, Lit, vm::show)
        if (ui.lines.isNotEmpty() && ui.show == LineShow.IN) FilterChip(stringResource(R.string.send_sync), false, Sand, vm::sync)
        ByVideo(ui, vm)
    }
    // without the song only the video says how long it is
    if (ui.sound == ClipSound.NO_SONG) Said(spanOf(ui.made.lengthMs))
    else FilterChip(stringResource(R.string.clip_piece, spanOf(ui.made.lengthMs), "${timeOf(ui.made.startMs)} – ${timeOf(ui.made.endMs)}"), false, Sand) { looks.settled(); vm.pieceOfVideo() }
    Limits(ui)
    if (ui.made.lengthMs > LONG_MS) Said(stringResource(R.string.clip_long))
    Said(stringResource(R.string.clip_cost, (ClipCost.bytes(ui.made.lengthMs, ui.own != null, ui.scene.theme.festive) / 1_000_000).toInt().coerceAtLeast(1), spanOf(aboutSec(vm.workSec(ui)) * 1000L)))
}

/** The listener's own video, or the way to it. */
@Composable
private fun VideoOwn(ui: SendUi, vm: SendViewModel, recording: Boolean, looks: Looks) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(vm::own) }
    if (ui.own == null) {
        WindowButton(stringResource(R.string.clip_add), false) { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo)) }
        if (remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }) WindowButton(stringResource(R.string.film_now), false) { looks.settled(); vm.film(recording)?.let { FilmActivity.open(context, it) } }
    }
    else WindowButton(stringResource(R.string.clip_remove), false, vm::withoutOwn)
}

/** One frame of what will be. */
@Composable
private fun Still(ui: SendUi, vm: SendViewModel) {
    val shape = RoundedCornerShape(8.dp)
    val place = Modifier.heightIn(max = 340.dp).aspectRatio(9f / 16).clip(shape)
    val still = ui.still ?: return Canvas(place) { drawRect(Panel2) }
    Image(still.asImageBitmap(), null, place.testTag(SEND_STILL).moves(ui, vm, ClipSight.WHOLE))
}

/** The same frame on a screen on its side, all of it or what is in the light of the frame. */
@Composable
private fun SideStill(ui: SendUi, vm: SendViewModel, close: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val part = ClipSight.of(ui.scene, maxWidth.value, maxHeight.value, close)
    val still = ui.still?.let { remember(it) { it.asImageBitmap() } }
    val nothing = Panel2
    Canvas(Modifier.fillMaxSize().testTag(SEND_STILL).moves(ui, vm, part)) {
        val unit = size.width / part.width
        val at = Offset(-part.left * unit, -part.top * unit)
        val all = Size(ClipScene.WIDTH * unit, ClipScene.HEIGHT * unit)
        if (still == null) drawRect(nothing, at, all)
        else drawImage(still, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = IntSize(all.width.roundToInt(), all.height.roundToInt()), filterQuality = FilterQuality.Medium)
    }
}

/** A finger moves the listener's video in the frame, and under the video the listener's car; two make the car bigger. [part]: what of the frame is seen. */
@Composable
private fun Modifier.moves(ui: SendUi, vm: SendViewModel, part: Area): Modifier {
    val now by rememberUpdatedState(ui)
    val seen by rememberUpdatedState(part)
    return pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val hole = now.scene.window
                val car = now.mine != null && (hole == null || seen.top + down.position.y / size.height * seen.height > now.scene.above)
                if (!car && hole == null) return@awaitEachGesture
                var moved = false
                var gone = Offset.Zero
                do {
                    val e = awaitPointerEvent()
                    val two = e.changes.count { it.pressed } > 1
                    val by = e.calculatePan()
                    gone += by
                    if (car) {
                        // up and down the window is scrolled: the car does not go there
                        if (!moved && !two && abs(gone.y) > viewConfiguration.touchSlop && abs(gone.y) > abs(gone.x)) break
                        if (!moved && !two && abs(gone.x) < viewConfiguration.touchSlop) continue
                        moved = true
                        if (two) now.mine?.let { vm.sizeCar(it.size * e.calculateZoom()) }
                        if (by.x != 0f) vm.moveCar(by.x / size.width * seen.width)
                    } else if (hole != null) {
                        if (!moved && gone.getDistance() < viewConfiguration.touchSlop) continue
                        moved = true
                        vm.drag(by.x / size.width * seen.width / hole.width, by.y / size.height * seen.height / hole.height)
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            }
        }
}

@Composable
private fun DoneSaid(ui: SendUi) { ui.file?.let { Said(stringResource(R.string.clip_ready, megabytes(it.length()))) } }

@Composable
private fun DoneSend(ui: SendUi, vm: SendViewModel) {
    val context = LocalContext.current
    if (ui.file == null) return
    fun hand() { vm.hand(context)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    // "send the audio" was pressed already
    LaunchedEffect(ui.file) { if (vm.offers) hand() }
    WindowButton(stringResource(R.string.recs_share), true, ::hand)
}

@Composable
private fun Done(ui: SendUi, vm: SendViewModel) {
    // the words are not where they are sung: put right, and made anew
    if (ui.video && ui.scene.words) FilterChip(stringResource(R.string.send_sync), false, Sand, vm::sync)
    if (ui.video && ClipGallery.possible) {
        if (ui.saved != true) WindowButton(stringResource(R.string.clip_gallery), false, vm::toGallery)
        ui.saved?.let { Said(stringResource(if (it) R.string.clip_saved else R.string.clip_not_saved), warn = !it) }
    }
    if (!ui.video || ui.sound != ClipSound.NO_SONG) Said(stringResource(R.string.clip_note))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Chips(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

internal val THEMES = mapOf(ClipTheme.SUNSET to R.string.clip_sunset, ClipTheme.NIGHT to R.string.clip_night, ClipTheme.PIER to R.string.clip_pier, ClipTheme.DISCO to R.string.clip_disco, ClipTheme.SNOW to R.string.clip_snow,
    ClipTheme.DRIFT to R.string.clip_drift, ClipTheme.ROOX to R.string.clip_roox, ClipTheme.DELICA to R.string.clip_delica, ClipTheme.OWN to R.string.clip_own_car)

/** the window is narrower than the screen: the names beside the needle are seen too */
private const val DIAL_SCALE = 0.8f

/** from so high a screen on the picture and what is below it are seen together */
private const val HIGH_DP = 700

/** Instagram shows longer ones mostly to those who follow already. */
private const val LONG_MS = 180_000L

/** Nobody needs to know it to the second. */
internal fun aboutSec(sec: Int): Int = if (sec < 10) sec else (sec + 9) / 10 * 10

/** "46 s", "3 min", "1 min 46 s". */
@Composable
private fun spanOf(ms: Long): String {
    val sec = ((ms + 500) / 1000).toInt()
    return when {
        sec < 60 -> stringResource(R.string.span_sec, sec)
        sec % 60 == 0 -> stringResource(R.string.span_min, sec / 60)
        else -> stringResource(R.string.span_min_sec, sec / 60, sec % 60)
    }
}

internal fun timeOf(ms: Long) = "%d:%02d".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60)

internal fun wordsOf(p: ClipProblem) = when (p) {
    ClipProblem.SPACE -> R.string.clip_no_space
    ClipProblem.CODEC -> R.string.clip_no_codec
    ClipProblem.SONG -> R.string.clip_no_sound
    ClipProblem.VIDEO -> R.string.clip_no_video
    ClipProblem.OTHER -> R.string.clip_failed
}
