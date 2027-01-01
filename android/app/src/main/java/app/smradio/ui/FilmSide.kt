package app.smradio.ui

import android.view.Surface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.smradio.R
import app.smradio.clip.Area
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipSight
import app.smradio.clip.FilmUi
import app.smradio.clip.FilmViewModel

/** What the screen of the filming needs of the phone around it. */
internal class FilmDoor(
    /** the place where the frame is drawn; null: it is going away */
    val onScreen: (Surface?, Int, Int, () -> Unit) -> Unit,
    /** what of the frame is seen there */
    val onPart: (Area) -> Unit,
    val onMic: () -> Unit, val onClose: () -> Unit,
    /** a finger on the line of the volume; null: it is lifted */
    val onPick: (Long?) -> Unit,
)

/**
 * The filming on a phone that lies on its side (D-270): the frame, close or all of the video, and beside it everything
 * that is pressed. The volume and the round button stand where they stand from the choices to the end of the filming.
 */
@Composable
internal fun FilmSide(ui: FilmUi, vm: FilmViewModel, noCamera: Boolean, slider: Boolean, close: Boolean, onSight: (Boolean) -> Unit, door: FilmDoor) = BothSides(
    picture = {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scene = ui.scene
            val part = ClipSight.of(scene, maxWidth.value, maxHeight.value, close)
            val unit = maxWidth / part.width
            SideEffect { door.onPart(part) }
            FilmPicture(door.onScreen)
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(unit * -part.left, unit * -part.top).size(unit * ClipScene.WIDTH, unit * ClipScene.HEIGHT).testTag(TAG_PICTURE)) {
                FilmOver(ui, vm, scene, unit, noCamera, side = true, press = !close, door.onMic)
            }
        }
    },
) {
    val filming = ui.step == FilmUi.Step.COUNT || ui.step == FilmUi.Step.FILM
    val left = ButtonSide.left
    // the column of the volume has its place for itself from the beginning on
    val beside = if (slider) Modifier.padding(start = if (left) FILM_COLUMN else 0.dp, end = if (left) 0.dp else FILM_COLUMN) else Modifier
    when {
        noCamera -> SideColumn({ SideTop(null, {}, door.onClose) }, foot = { WindowButton(stringResource(R.string.close), false, door.onClose) }) { Said(stringResource(R.string.film_no_camera), warn = true) }
        ui.drawing -> SideColumn({ SideTop(close, onSight, door.onClose) }, beside = beside, foot = { DrawingFoot(ui, vm) }) { DrawingLine(ui) }
        ui.step == FilmUi.Step.CLEAN || ui.step == FilmUi.Step.WORK -> SideColumn({ SideTop(close, onSight, door.onClose) }, Modifier.testTag(TAG_READY), foot = { WindowButton(stringResource(R.string.update_cancel), false, vm::cancel) }) {
            Said(stringResource(if (ui.step == FilmUi.Step.CLEAN) R.string.film_cleaning else R.string.clip_making, ui.percent))
            LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth(), color = Lit, trackColor = Panel2)
        }
        ui.step == FilmUi.Step.REVIEW -> SideColumn({ SideTop(close, onSight, door.onClose) }, Modifier.testTag(TAG_READY), foot = { ReadyAgain(ui, vm); ReadySend(vm) }) { ReadyMiddle(ui, vm, door.onPick); ReadySaid(ui) }
        else -> Before(ui, vm, filming, close, onSight, door, beside)
    }
    if (slider) FilmSlider(
        ui.level, vm::level,
        Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).padding(top = SIDE_TOP + 6.dp, bottom = 12.dp).width(FILM_COLUMN),
    )
}

/** Before the filming and while it goes: the choices make way for the time, the button stays under the thumb. */
@Composable
private fun BoxScope.Before(ui: FilmUi, vm: FilmViewModel, filming: Boolean, close: Boolean, onSight: (Boolean) -> Unit, door: FilmDoor, beside: Modifier) = Box(Modifier.fillMaxSize()) {
    if (filming) Column(beside.fillMaxSize().padding(bottom = SHUTTER + 26.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (ui.step == FilmUi.Step.FILM) {
            Text(time(ui.songMs), color = ErrorRed, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = fixed(44.dp), maxLines = 1, modifier = Modifier.testTag(TAG_TIME))
            Text(stringResource(R.string.film_of, time(ui.lengthMs)), color = Muted, fontSize = fixed(15.dp), maxLines = 1)
        }
    } else SideColumn(
        { SideTop(close, onSight, door.onClose) }, beside = beside, foot = { Box(Modifier.size(SHUTTER)) },
    ) {
        if (ui.step == FilmUi.Step.READY) FilmChoices(ui, vm, door.onMic, Modifier.fillMaxWidth())
        for (said in warnings(ui)) Said(said, warn = true)
        if (ui.problem != null) Said(stringResource(wordsOf(ui.problem)), warn = true)
    }
    if (!ui.given) Shutter(vm, filming, beside.align(Alignment.BottomCenter).padding(bottom = 10.dp))
}

/** The moment of the touch counts, as on the player in the frame. */
@Composable
private fun Shutter(vm: FilmViewModel, filming: Boolean, where: Modifier) {
    val label = stringResource(if (filming) R.string.film_stop else R.string.film_start)
    val ring = if (filming) ErrorRed else TextMain
    val red = ErrorRed
    Canvas(
        where.size(SHUTTER).testTag(TAG_SHUTTER)
            .semantics { contentDescription = label; role = Role.Button; onClick(label) { vm.press(); true } }
            .pointerInput(vm) { awaitEachGesture { awaitFirstDown().consume(); vm.press() } },
    ) {
        val line = 4.dp.toPx()
        drawCircle(ring, size.width / 2 - line / 2, style = Stroke(line))
        if (!filming) drawCircle(red, size.width * 0.38f)
        else { val s = size.width * 0.4f; drawRoundRect(red, Offset((size.width - s) / 2, (size.height - s) / 2), Size(s, s), CornerRadius(6.dp.toPx())) }
    }
}

@Composable
private fun DrawingLine(ui: FilmUi) {
    Text(stringResource(R.string.film_volume_song), color = TextMain, fontFamily = FontFamily.Monospace, fontSize = fixed(12.dp), maxLines = 1)
    FilmLine(ui)
    VolumeWords(ui, Modifier, small = true)
}

/** As high whatever is on it. */
@Composable
private fun DrawingFoot(ui: FilmUi, vm: FilmViewModel) {
    val waits = ui.draw == FilmUi.Draw.WAIT
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!waits) FilmChoice(stringResource(R.string.film_volume_anew), false, Modifier.weight(1f), vm::anew)
        FilmChoice(stringResource(R.string.film_cancel), false, Modifier.weight(1f), vm::undraw)
    }
    FilmChoice(stringResource(if (waits) R.string.film_volume_start else R.string.film_ready), true, Modifier.fillMaxWidth(), if (waits) vm::begin else vm::draw, high = 15.dp)
}

/** a finger finds it without looking */
private val SHUTTER = 92.dp
/** the slider in the middle of what answers to a finger: it does not stand so near to the edge that it would mean "back" */
private val FILM_COLUMN = 64.dp
internal const val TAG_SHUTTER = "film-shutter"
internal const val TAG_TIME = "film-time"
