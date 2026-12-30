package app.smradio.ui

import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.clip.ClipGallery
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipSound
import app.smradio.clip.FilmActivity
import app.smradio.playback.rec.Recording
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Opens the window "send" for one recording; null: it goes whole at once. */
internal val LocalSendSong = staticCompositionLocalOf<((Recording) -> Unit)?> { null }

/** "Send": the whole song, a piece of it as a sound or as a video (D-242, D-243). */
@Composable
internal fun SendWindow(ui: SendUi, vm: SendViewModel, recording: Boolean) = RetroDialog(
    onDismissRequest = vm::back,
    title = { Text(listOf(ui.rec.artist, ui.rec.title).filterNot { it.isNullOrBlank() }.joinToString(" — "), color = TextMain, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (ui.step) {
                SendUi.Step.CHOICE -> Choice(ui, vm)
                SendUi.Step.PIECE -> Piece(ui, vm, recording)
                SendUi.Step.VIDEO -> Video(ui, vm, recording)
                SendUi.Step.WORK -> {
                    Said(if (ui.video) stringResource(R.string.clip_making, ui.percent) else stringResource(R.string.clip_sound_making))
                    if (ui.video) {
                        LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth(), color = Lit, trackColor = Panel2)
                        Said(stringResource(R.string.clip_leave))
                    }
                }
                SendUi.Step.DONE -> Done(ui, vm)
            }
            ui.problem?.let { Said(stringResource(wordsOf(it)), warn = true) }
        }
    },
    confirmButton = {
        when (ui.step) {
            SendUi.Step.WORK -> WindowWord(stringResource(R.string.update_cancel), vm::cancel)
            else -> WindowWord(stringResource(R.string.close), vm::close)
        }
    },
    dismissButton = if (ui.step == SendUi.Step.VIDEO || ui.step == SendUi.Step.DONE) ({ WindowWord(stringResource(R.string.back_caps), vm::back) }) else null,
)

@Composable
private fun Choice(ui: SendUi, vm: SendViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preparing = stringResource(R.string.share_preparing)
    WindowButton(stringResource(R.string.send_whole), true) {
        if (RecShare.needsRepack(listOf(ui.rec))) Toast.makeText(context, preparing, Toast.LENGTH_SHORT).show()
        scope.launch {
            RecShare.share(context, listOf(ui.rec))?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            vm.close()
        }
    }
    WindowButton(stringResource(R.string.send_piece), false, vm::piece)
    Said(stringResource(R.string.send_piece_hint))
}

@Composable
private fun Piece(ui: SendUi, vm: SendViewModel, recording: Boolean) {
    Chips { for (sec in ClipRange.LENGTHS) FilterChip(stringResource(R.string.send_seconds, sec), ui.lengthSec == sec, Lit) { vm.length(sec) } }
    LoudBar(ui, vm::start)
    Sides(stringResource(R.string.send_second_back), stringResource(R.string.send_second_on), { vm.nudge(-1_000) }, { vm.nudge(1_000) }) {
        Text("${timeOf(ui.range.startMs)} – ${timeOf(ui.range.endMs)}", color = Lit, fontFamily = FontFamily.Monospace, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
    if (ui.lines.isNotEmpty()) Sides(stringResource(R.string.send_line_back), stringResource(R.string.send_line_on), { vm.toLine(false) }, { vm.toLine(true) }) {
        Said(ui.line?.let { stringResource(R.string.send_begins, it) } ?: "…")
    }
    if (recording) Said(stringResource(R.string.send_rec_goes), warn = true)
    WindowButton(stringResource(if (ui.playing) R.string.send_stop else R.string.send_listen), false, vm::listen)
    WindowButton(stringResource(R.string.send_sound), true) { vm.make(video = false) }
    WindowButton(stringResource(R.string.send_video), true, vm::video)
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

/** How loud the song is along its length; the piece is lit, a finger moves its beginning. */
@Composable
private fun LoudBar(ui: SendUi, onStart: (Long) -> Unit) {
    val now by rememberUpdatedState(ui)
    val name = stringResource(R.string.send_start)
    val far = (ui.songMs - ui.range.lengthMs).coerceAtLeast(0).toFloat()
    Canvas(
        Modifier.fillMaxWidth().height(72.dp)
            .semantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(ui.range.startMs.toFloat(), 0f..far)
                setProgress { onStart(it.toLong()); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val msAPoint = now.songMs.toFloat() / size.width
                    val at = down.position.x * msAPoint
                    val piece = now.range
                    // taken by the piece it goes along from where it was, elsewhere it jumps under the finger
                    val hold = if (at >= piece.startMs && at <= piece.endMs) at - piece.startMs else piece.lengthMs / 2f
                    down.consume()
                    if (at < piece.startMs || at > piece.endMs) onStart((at - hold).toLong())
                    horizontalDrag(down.id) {
                        it.consume()
                        val to = (it.position.x * msAPoint - hold).toLong()
                        // a finger that rests trembles a little
                        if (abs(to - now.range.startMs) > msAPoint) onStart(to)
                    }
                }
            },
    ) {
        val song = ui.songMs.coerceAtLeast(1).toFloat()
        val from = ui.range.startMs / song * size.width
        val to = ui.range.endMs / song * size.width
        drawRect(Panel2, Offset(from, 0f), Size(to - from, size.height))
        val step = size.width / ui.loud.size
        for ((i, level) in ui.loud.withIndex()) {
            val x = i * step
            val high = (size.height * 0.86f * level).coerceAtLeast(2.dp.toPx())
            val inside = x + step / 2 in from..to
            drawRect(if (inside) Lit else Dim, Offset(x + step * 0.15f, (size.height - high) / 2), Size(step * 0.7f, high))
        }
        for (x in listOf(from, to)) drawRect(Lit, Offset((x - 1.dp.toPx()).coerceIn(0f, size.width - 2.dp.toPx()), 0f), Size(2.dp.toPx(), size.height))
        if (ui.playing) drawRect(Sand, Offset(from + (to - from) * (ui.heardMs.toFloat() / ui.range.lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f), 0f), Size(2.dp.toPx(), size.height))
    }
}

@Composable
private fun Video(ui: SendUi, vm: SendViewModel, recording: Boolean) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(vm::own) }
    Still(ui, vm)
    if (ui.own != null) Said(stringResource(R.string.clip_move))
    Chips {
        FilterChip(stringResource(R.string.clip_sunset), !ui.night, Sand) { vm.night(false) }
        FilterChip(stringResource(R.string.clip_night), ui.night, Sand) { vm.night(true) }
    }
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
        if (ui.sound == ClipSound.BOTH) WindowButton(stringResource(R.string.film_volume_song), false) { vm.film(recording)?.let { FilmActivity.open(context, it) } }
        if (ui.sound == ClipSound.NO_SONG) {
            Said(stringResource(R.string.clip_no_song_hint))
            if (ui.own.sound) FilterChip((if (ui.ownSound) "✓ " else "✕ ") + stringResource(R.string.clip_own_sound), ui.ownSound, Lit) { vm.ownSound(!ui.ownSound) }
        }
    }
    WindowButton(stringResource(R.string.clip_make), true) { vm.make(video = true) }
    if (ui.own == null) {
        WindowButton(stringResource(R.string.clip_add), false) { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo)) }
        if (remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }) WindowButton(stringResource(R.string.film_now), false) { vm.film(recording)?.let { FilmActivity.open(context, it) } }
    }
    else WindowButton(stringResource(R.string.clip_remove), false, vm::withoutOwn)
}

/** One frame of what will be; a finger moves the listener's video in it. */
@Composable
private fun Still(ui: SendUi, vm: SendViewModel) {
    val now by rememberUpdatedState(ui)
    val shape = RoundedCornerShape(8.dp)
    val place = Modifier.heightIn(max = 340.dp).aspectRatio(9f / 16).clip(shape)
    val still = ui.still ?: return Canvas(place) { drawRect(Panel2) }
    Image(
        still.asImageBitmap(), null,
        place.pointerInput(Unit) {
            detectDragGestures { change, by ->
                val hole = now.scene.window ?: return@detectDragGestures
                change.consume()
                vm.drag(by.x / size.width * ClipScene.WIDTH / hole.width, by.y / size.height * ClipScene.HEIGHT / hole.height)
            }
        },
    )
}

@Composable
private fun Done(ui: SendUi, vm: SendViewModel) {
    val context = LocalContext.current
    val file = ui.file ?: return
    Said(stringResource(R.string.clip_ready, String.format(Locale.getDefault(), "%.1f", file.length() / 1_000_000f)))
    WindowButton(stringResource(R.string.recs_share), true) {
        val error = SendViewModel.send(context, file)
        if (error == null) vm.handedOver() else Toast.makeText(context, error, Toast.LENGTH_LONG).show()
    }
    if (ui.video && ClipGallery.possible) {
        if (ui.saved != true) WindowButton(stringResource(R.string.clip_gallery), false, vm::toGallery)
        ui.saved?.let { Said(stringResource(if (it) R.string.clip_saved else R.string.clip_not_saved), warn = !it) }
    }
    if (!ui.video || ui.sound != ClipSound.NO_SONG) Said(stringResource(R.string.clip_note))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

private fun timeOf(ms: Long) = "%d:%02d".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60)

internal fun wordsOf(p: ClipProblem) = when (p) {
    ClipProblem.SPACE -> R.string.clip_no_space
    ClipProblem.CODEC -> R.string.clip_no_codec
    ClipProblem.SONG -> R.string.clip_no_sound
    ClipProblem.VIDEO -> R.string.clip_no_video
    ClipProblem.OTHER -> R.string.clip_failed
}
