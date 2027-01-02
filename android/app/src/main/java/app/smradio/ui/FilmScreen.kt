package app.smradio.ui

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.smradio.R
import app.smradio.clip.Area
import app.smradio.clip.ClipGallery
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipSight
import app.smradio.clip.Dirty
import app.smradio.clip.FilmUi
import app.smradio.clip.FilmViewModel
import app.smradio.clip.Hears
import app.smradio.clip.LineShow
import app.smradio.clip.Quieter
import app.smradio.clip.VoiceLost
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The frame over the whole screen: filming, and what came of it (D-244, D-245). [onScreen]: the place where the frame is drawn; null: it is going away. */
@Composable
internal fun FilmScreen(ui: FilmUi, vm: FilmViewModel, noCamera: Boolean, onScreen: (Surface?, Int, Int, () -> Unit) -> Unit, onMic: () -> Unit, onClose: () -> Unit, /** a finger on the line of the volume; null: it is lifted */ onPick: (Long?) -> Unit = { if (it == null) vm.picked() else vm.pick(it) }, /** what of the frame is seen */ onPart: (Area) -> Unit = {}) {
    BackHandler { if (ui.step == FilmUi.Step.COUNT || ui.step == FilmUi.Step.FILM) vm.press() else if (ui.drawing) vm.undraw() else onClose() }
    val scene = ui.scene
    val haptic = rememberFeltHaptics()
    val scope = rememberCoroutineScope()
    DisposableEffect(vm, haptic) {
        vm.onFeel = { times -> scope.launch { repeat(times) { haptic.performHapticFeedback(CHOICE_TICK); delay(TWICE_MS) } } }
        onDispose { vm.onFeel = {} }
    }
    // on its side: the lit frame as big as it gets, or all of the video
    var close by rememberSaveable { mutableStateOf(true) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).testTag(TAG_ROOT)) {
        val slider = ui.step <= FilmUi.Step.FILM && ui.step != FilmUi.Step.WAIT && !noCamera && !ui.given || ui.drawing
        if (maxWidth > maxHeight) return@BoxWithConstraints FilmSide(ui, vm, noCamera, slider, close, { close = it }, FilmDoor(onScreen, onPart, onMic, onClose, onPick))
        SideEffect { onPart(ClipSight.WHOLE) }
        val density = LocalDensity.current
        // how high is what lies at the bottom; while it is filmed there is nothing, but the slider must not move under the finger
        var below by remember { mutableStateOf(0.dp) }
        var ready by remember { mutableStateOf(0.dp) }
        val measured = Modifier.onSizeChanged { below = with(density) { it.height.toDp() } }
        val places = FilmPlaces.of(maxWidth.value, maxHeight.value, scene, if (ui.drawing || ui.look == ClipLook.TALL) below.value else 0f, density.fontScale, slider, if (ui.step >= FilmUi.Step.REVIEW && ui.step != FilmUi.Step.CLEAN && !ui.drawing && !noCamera) ready.value else 0f)
        val wide = places.wide.dp
        val unit = places.unit.dp
        val left = places.left.dp
        val top by animateDpAsState(places.top.dp, label = "picture")
        Box(Modifier.align(Alignment.TopStart).offset(left, top).size(wide, unit * ClipScene.HEIGHT).testTag(TAG_PICTURE)) {
            FilmPicture(onScreen)
            FilmOver(ui, vm, scene, unit, noCamera, side = false, press = true, onMic)
        }
        val words = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        when {
            noCamera -> Panel(words) { Said(stringResource(R.string.film_no_camera), warn = true); WindowButton(stringResource(R.string.close), false, onClose) }
            ui.drawing -> Panel(words.then(measured).testTag(TAG_BELOW), if (places.tight) PaddingValues(12.dp, 4.dp, 12.dp, 16.dp) else PaddingValues(12.dp, 8.dp, 12.dp, 24.dp)) { Drawing(ui, vm, places.tight) }
            ui.step == FilmUi.Step.CLEAN || ui.step == FilmUi.Step.REVIEW || ui.step == FilmUi.Step.WORK -> Panel(words.onSizeChanged { ready = with(density) { it.height.toDp() } }.testTag(TAG_READY), scrolls = true) { Ready(ui, vm, onPick) }
            ui.step == FilmUi.Step.READY -> Column(
                // under the wide frame the slider has the right side for itself down to the bottom
                (if (ui.look == ClipLook.TALL) words.then(measured) else words.padding(end = maxWidth - places.sliderLeft.dp)).padding(8.dp).testTag(TAG_BELOW), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (said in warnings(ui)) Box(Modifier.background(Bg.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) { Said(said, warn = true) }
                if (ui.problem != null) Said(stringResource(wordsOf(ui.problem)), warn = true)
            }
        }
        // above everything else
        if (slider) FilmSlider(ui.level, vm::level, Modifier.align(Alignment.TopStart).offset(places.sliderLeft.dp, places.sliderTop.dp).size(places.sliderWidth.dp, places.sliderHeight.dp))
        if (ui.step != FilmUi.Step.COUNT && ui.step != FilmUi.Step.FILM) {
            val name = stringResource(R.string.close)
            Text("✕", color = Sand, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd).semantics { contentDescription = name }.clickable(onClick = onClose).padding(18.dp))
        }
    }
}

@Composable
internal fun warnings(ui: FilmUi): List<String> = buildList {
    if (ui.mayBeAloud) add(stringResource(if (ui.aloud) R.string.film_aloud else R.string.film_silent))
    if (ui.hears == Hears.BLUETOOTH) add(stringResource(R.string.film_bluetooth))
    if (ui.recording) add(stringResource(R.string.send_rec_goes))
}

@Composable
internal fun FilmPicture(onScreen: (Surface?, Int, Int, () -> Unit) -> Unit) = if (LocalInspectionMode.current) Unit else AndroidView(
    { context ->
        TextureView(context).apply {
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var surface: Surface? = null
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { surface = Surface(t).also { onScreen(it, w, h) {} } }
                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = onScreen(surface, w, h) {}
                override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
                    // it is let go only when nothing is drawn into it any more
                    val old = surface
                    surface = null
                    onScreen(null, 0, 0) { old?.release(); t.release() }
                    return false
                }
            }
        }
    },
    Modifier.fillMaxSize(),
)

/** What lies over the frame: none of it is in the video. */
@Composable
internal fun FilmOver(ui: FilmUi, vm: FilmViewModel, scene: ClipScene, unit: Dp, noCamera: Boolean, /** the choices, the time and the words are beside it */ side: Boolean, /** the player that is pressed is seen whole */ press: Boolean, onMic: () -> Unit) {
    val window = scene.window ?: return
    val filming = ui.step == FilmUi.Step.FILM
    val label = stringResource(if (filming) R.string.film_stop else R.string.film_start)
    val player = scene.button(PRESSED / unit)
    if (ui.step <= FilmUi.Step.FILM && !noCamera && !ui.given) Box(
        Modifier.offset(unit * player.left, unit * player.top).size(unit * player.width, unit * player.height).testTag(TAG_PLAYER)
            // the moment of the touch counts, not when the finger is lifted
            .semantics { contentDescription = label; role = Role.Button; onClick(label) { vm.press(); true } }
            .pointerInput(vm) { awaitEachGesture { awaitFirstDown().consume(); vm.press() } },
    )
    Box(Modifier.offset(unit * window.left, unit * window.top).size(unit * window.width, unit * window.height)) {
        when (ui.step) {
            FilmUi.Step.READY -> {
                if (!side) FilmChoices(ui, vm, onMic, Modifier.fillMaxWidth().padding(6.dp))
                if (press && !noCamera && ui.problem == null) Text(stringResource(R.string.film_press), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).background(Bg.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            FilmUi.Step.COUNT -> if (ui.count == 0) Soon(R.string.film_begins, Modifier.align(Alignment.Center)) else Text("${ui.count}", color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 96.sp, modifier = Modifier.align(Alignment.Center))
            FilmUi.Step.FILM -> {
                Box(Modifier.fillMaxSize().border(3.dp, ErrorRed, RoundedCornerShape(unit * 2.4f)))
                if (!side) Mark("● " + time(ui.songMs))
            }
            FilmUi.Step.REVIEW -> Mark(if (ui.drawing || ui.pickMs != null) time(ui.songMs) else stringResource(R.string.film_ready))
            else -> Unit
        }
        if (!side) VolumeWords(ui, Modifier.align(Alignment.Center))
        if (filming || ui.step == FilmUi.Step.REVIEW) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Bg)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((ui.songMs.toFloat() / ui.lengthMs.coerceAtLeast(1)).coerceIn(0f, 1f)).background(ErrorRed))
        }
    }
}

/** What is to be done before the volume is led, and that it begins. */
@Composable
internal fun VolumeWords(ui: FilmUi, where: Modifier, /** in the narrow panel */ small: Boolean = false) {
    val most = fixed(14.dp)
    if (ui.draw == FilmUi.Draw.LEAD) Soon(R.string.film_volume_soon, where.testTag(TAG_WORDS), if (small) 16.dp else 26.dp)
    if (ui.draw == FilmUi.Draw.WAIT) Text(
        stringResource(if ((ui.pickMs ?: 0) == 0L) R.string.film_volume_wait else R.string.film_volume_wait_at), color = TextMain, fontSize = if (small && most.value < 13f) most else 13.sp, lineHeight = if (small) fixed(18.dp) else TextUnit.Unspecified, textAlign = TextAlign.Center,
        modifier = where.padding(horizontal = if (small) 0.dp else 12.dp).background(Bg.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = if (small) 2.dp else 10.dp, vertical = 6.dp).testTag(TAG_WORDS),
    )
}

/** In a moment it goes. */
@Composable
private fun Soon(words: Int, where: Modifier, high: Dp = 26.dp) = Text(
    stringResource(words), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = fixed(high), lineHeight = fixed(high + 8.dp), textAlign = TextAlign.Center,
    modifier = where.background(Bg.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
)

@Composable
private fun Mark(text: String) = Text(
    text, color = ErrorRed, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
    modifier = Modifier.padding(6.dp).background(Bg.copy(alpha = 0.85f), RoundedCornerShape(12.dp)).border(BorderStroke(1.dp, ErrorRed), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
)

@Composable
internal fun FilmChoices(ui: FilmUi, vm: FilmViewModel, onMic: () -> Unit, where: Modifier) = FlowRow(where, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Chip(stringResource(R.string.film_camera), false, vm::turnCamera)
    Chip(if (ui.timer == 0) stringResource(R.string.film_timer) else stringResource(R.string.film_timer_on, ui.timer), ui.timer > 0, vm::timer)
    Chip(stringResource(if (ui.mic) R.string.film_mic_on else R.string.film_mic_off), ui.mic, onMic) { MicSign(ui.mic) }
    if (ui.mayBeAloud) Chip(stringResource(if (ui.aloud) R.string.film_aloud_yes else R.string.film_aloud_no), ui.aloud, { vm.aloud(!ui.aloud) })
    WordsChip(ui, vm)
}

/** The lines of the song: in the video, for the singer only, nowhere; without them the way to get them. */
@Composable
private fun WordsChip(ui: FilmUi, vm: FilmViewModel) {
    if (!ui.sings && (ui.hasLines || ui.text?.song == null)) return
    val me = ui.show == LineShow.ME && ui.step == FilmUi.Step.READY
    Chip(stringResource(when { ui.sings && me -> R.string.film_words_me; ui.sings && ui.show == LineShow.IN -> R.string.clip_words_in; else -> R.string.clip_words_out }), ui.sings && (me || ui.show == LineShow.IN), vm::words)
}

/** Over a picture of any brightness it has a ground of its own. */
@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit, sign: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.clip(shape).background(if (on) Lit else Bg.copy(alpha = 0.85f)).border(BorderStroke(1.dp, Lit), shape).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        sign()
        Text(text, color = if (on) Bg else Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}

/** A microphone, crossed out while it is off. */
@Composable
private fun MicSign(on: Boolean) = Canvas(Modifier.size(12.dp, 18.dp)) {
    val color = if (on) Bg else ErrorRed
    val w = size.width
    val h = size.height
    val line = Stroke(1.6.dp.toPx())
    drawRoundRect(color, Offset(w * 0.3f, 0f), Size(w * 0.4f, h * 0.58f), CornerRadius(w * 0.2f))
    drawArc(color, 0f, 180f, false, Offset(w * 0.08f, h * 0.2f), Size(w * 0.84f, h * 0.56f), style = line)
    drawLine(color, Offset(w / 2, h * 0.76f), Offset(w / 2, h * 0.96f), line.width)
    drawLine(color, Offset(w * 0.22f, h * 0.96f), Offset(w * 0.78f, h * 0.96f), line.width)
    if (!on) drawLine(TextMain, Offset(0f, h * 0.06f), Offset(w, h * 0.9f), line.width)
}

@Composable
private fun Panel(where: Modifier, inside: PaddingValues = PaddingValues(12.dp), scrolls: Boolean = false, content: @Composable () -> Unit) =
    Column(where.background(Bg.copy(alpha = 0.92f)).then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(inside), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** The volume is led anew: low, all the room is the slider's. As high whatever is on it, or the slider would move under the finger. */
@Composable
private fun Drawing(ui: FilmUi, vm: FilmViewModel, tight: Boolean) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 6.dp)) {
    if (!tight) Text(stringResource(R.string.film_volume_song), color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    FilmLine(ui, high = if (tight) 28.dp else 44.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val each = Modifier.weight(1f)
        if (ui.draw == FilmUi.Draw.WAIT) FilmChoice(stringResource(R.string.film_volume_start), true, each, vm::begin)
        else {
            FilmChoice(stringResource(R.string.film_volume_anew), false, each, vm::anew)
            FilmChoice(stringResource(R.string.film_ready), true, each, vm::draw)
        }
        FilmChoice(stringResource(R.string.film_cancel), false, each, vm::undraw)
    }
}

/** One of a few beside each other: they share the width, their letters grow only as far as they fit. */
@Composable
internal fun FilmChoice(text: String, on: Boolean, where: Modifier, onClick: () -> Unit, /** above and below the word */ high: Dp = 9.dp) {
    val shape = RoundedCornerShape(14.dp)
    val most = fixed(14.dp)
    Text(
        text, color = if (on) Bg else Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = if (most.value < 12f) most else 12.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
        modifier = where.clip(shape).background(if (on) Lit else Bg.copy(alpha = 0.85f)).border(BorderStroke(1.dp, Lit), shape).clickable(role = Role.Button, onClick = onClick).testTag(TAG_CHOICE).padding(horizontal = 2.dp, vertical = high),
    )
}

@Composable
private fun Ready(ui: FilmUi, vm: FilmViewModel, onPick: (Long?) -> Unit) {
    if (ui.step == FilmUi.Step.WORK || ui.step == FilmUi.Step.CLEAN) {
        Said(stringResource(if (ui.step == FilmUi.Step.CLEAN) R.string.film_cleaning else R.string.clip_making, ui.percent))
        LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth(), color = Lit, trackColor = Panel2)
        return WindowWord(stringResource(R.string.update_cancel), vm::cancel)
    }
    ReadyMiddle(ui, vm, onPick)
    ReadySend(vm)
    ReadyAgain(ui, vm)
    ReadySaid(ui)
}

@Composable
internal fun ReadyMiddle(ui: FilmUi, vm: FilmViewModel, onPick: (Long?) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.film_volume_song), color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (ui.canReturn) WindowWord(stringResource(R.string.film_volume_back), vm::giveBack)
    }
    Led(ui, onPick)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(stringResource(R.string.film_from_start), false, vm::fromStart)
        Chip(stringResource(R.string.film_volume), false, vm::draw)
    }
    ui.voice?.let { Voice(it, vm::voice) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WordsChip(ui, vm)
        if (ui.scene.words) Chip(stringResource(R.string.send_sync), false, vm::sync)
    }
    ui.dirty?.let {
        Said(stringResource(R.string.film_dirty), warn = true)
        if (it == Dirty.GIVEN_UP) Chip(stringResource(R.string.film_clean), false, vm::cleanAgain)
    }
    if (ui.quieter != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip((if (ui.quieter) "✓ " else "") + stringResource(R.string.film_quieter), ui.quieter, { vm.quieter(!ui.quieter) })
        if (ui.quieter == true) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((force, name) in FORCES) Chip(stringResource(name), ui.force == force, { vm.force(force) })
        }
    }
    ui.voiceLost?.let { Said(stringResource(if (it == VoiceLost.SHUT) R.string.film_voice_shut else R.string.film_voice_lost), warn = true) }
}

@Composable
internal fun ReadySend(vm: FilmViewModel) = WindowButton(stringResource(R.string.film_send), true, vm::send)

@Composable
internal fun ReadyAgain(ui: FilmUi, vm: FilmViewModel) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (!ui.given) Box(Modifier.weight(1f)) { WindowButton(stringResource(R.string.film_again), false, vm::again) }
    if (ClipGallery.possible) Box(Modifier.weight(1f)) { WindowButton(stringResource(R.string.film_gallery), false, vm::toGallery) }
}

@Composable
internal fun ReadySaid(ui: FilmUi) {
    ui.saved?.let { Said(stringResource(if (it) R.string.clip_saved else R.string.clip_not_saved), warn = !it) }
    ui.problem?.let { Said(stringResource(wordsOf(it)), warn = true) }
}

/** How loud the voice is: at nothing only the song is left, and nothing has to be filmed again. */
@Composable
private fun Voice(level: Float, onLevel: (Float) -> Unit) {
    val told by rememberUpdatedState(onLevel)
    val name = stringResource(R.string.film_voice)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(name, color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1)
        Canvas(
            Modifier.weight(1f).height(40.dp).systemGestureExclusion().testTag(TAG_VOICE)
                .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f); setProgress { onLevel(it); true } }
                .pointerInput(Unit) {
                    val edge = 9.dp.toPx()
                    fun at(x: Float) = ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        told(at(down.position.x))
                        horizontalDrag(down.id) { it.consume(); told(at(it.position.x)) }
                    }
                },
        ) {
            val edge = 9.dp.toPx()
            val step = (size.width - 2 * edge) / PIECES
            for (i in 0 until PIECES) drawRect(if ((i + 0.5f) / PIECES <= level) Lit else Dim.copy(alpha = 0.5f), Offset(edge + i * step + step * 0.2f, size.height * 0.3f), Size(step * 0.6f, size.height * 0.4f))
            drawRoundRect(TextMain, Offset(level * (size.width - 2 * edge), size.height * 0.15f), Size(2 * edge, size.height * 0.7f), CornerRadius(5.dp.toPx()))
        }
        Text("${(level * 100).roundToInt()}%", color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(44.dp))
    }
}

/** The volume of the song along the video; led by a finger the video goes there. */
@Composable
private fun Led(ui: FilmUi, onPick: (Long?) -> Unit) {
    val told by rememberUpdatedState(onPick)
    val length by rememberUpdatedState(ui.lengthMs)
    val name = stringResource(R.string.film_place)
    FilmLine(
        ui,
        Modifier.systemGestureExclusion().testTag(TAG_LINE)
            .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(ui.songMs.toFloat(), 0f..ui.lengthMs.coerceAtLeast(1).toFloat()); setProgress { onPick(it.toLong()); onPick(null); true } }
            .pointerInput(Unit) {
                fun at(x: Float) = (x.coerceIn(0f, size.width.toFloat()) / size.width * length).toLong()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // up or down the panel is scrolled, that is not meant for the line
                    val led = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (led == null) { if (currentEvent.changes.all { it.changedToUp() }) { told(at(down.position.x)); told(null) }; return@awaitEachGesture }
                    told(at(down.position.x))
                    told(at(led.position.x))
                    horizontalDrag(led.id) { it.consume(); told(at(it.position.x)) }
                    told(null)
                }
            },
    )
}

@Composable
internal fun FilmLine(ui: FilmUi, how: Modifier = Modifier, high: Dp = 44.dp) = Canvas(Modifier.fillMaxWidth().height(high).then(how)) {
    val length = ui.lengthMs.coerceAtLeast(1)
    // under the words it is lower than it was drawn
    val shown = ui.under?.takeIf { !ui.drawing } ?: ui.line
    fun y(level: Float) = size.height - 2.dp.toPx() - level * (size.height - 4.dp.toPx())
    val path = Path()
    val steps = 160
    for (i in 0..steps) {
        val x = size.width * i / steps
        val level = shown.at(length * i / steps)
        if (i == 0) path.moveTo(x, y(level)) else path.lineTo(x, y(level))
    }
    val under = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
    drawPath(under, Lit.copy(alpha = if (ui.drawing) 0.1f else 0.25f))
    drawPath(path, Lit.copy(alpha = if (ui.drawing) 0.4f else 1f), style = Stroke(2.dp.toPx()))
    val x = size.width * (ui.songMs.toFloat() / length).coerceIn(0f, 1f)
    drawRect(Sand, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
    // the chosen place
    ui.pickMs?.let { p ->
        val at = size.width * (p.toFloat() / length).coerceIn(0f, 1f)
        val w = 5.dp.toPx()
        drawPath(Path().apply { moveTo(at - w, 0f); lineTo(at + w, 0f); lineTo(at, w * 1.6f); close() }, ErrorRed)
        drawLine(ErrorRed, Offset(at, 0f), Offset(at, size.height), 1.dp.toPx())
    }
    if (ui.drawing) drawCircle(Lit, 5.dp.toPx(), Offset(x, y(ui.level)))
}

/** The volume of the song as a column that is led by a finger without looking: everything around it answers too. */
@Composable
internal fun FilmSlider(level: Float, onLevel: (Float) -> Unit, where: Modifier) {
    val now by rememberUpdatedState(level)
    val told by rememberUpdatedState(onLevel)
    val haptic = rememberFeltHaptics()
    val name = stringResource(R.string.film_volume_song)
    Box(
        // led along the edge it is not the "back" of the system
        where.systemGestureExclusion()
            .semantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(level, 0f..1f)
                setProgress { onLevel(it); true }
            }
            .pointerInput(Unit) {
                val edge = EDGE.toPx()
                fun at(y: Float) = (1 - (y - edge) / (size.height - 2 * edge)).coerceIn(0f, 1f)
                fun move(to: Float) {
                    val from = now
                    if (NOTCHES.any { n -> from != to && n in minOf(from, to)..maxOf(from, to) && from != n }) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    told(to)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    move(at(down.position.y))
                    verticalDrag(down.id) { it.consume(); move(at(it.position.y)) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxHeight().width(FilmPlaces.COLUMN.dp).testTag(TAG_SLIDER)) {
            val round = CornerRadius(12.dp.toPx())
            drawRoundRect(Bg.copy(alpha = 0.9f), cornerRadius = round)
            drawRoundRect(Line, cornerRadius = round, style = Stroke(1.dp.toPx()))
            val edge = EDGE.toPx()
            val room = size.height - 2 * edge
            val step = room / PIECES
            for (i in 0 until PIECES) {
                val lit = (i + 0.5f) / PIECES <= level
                drawRect(if (lit) Lit else Dim.copy(alpha = 0.5f), Offset(size.width * 0.28f, size.height - edge - (i + 1) * step + step * 0.2f), Size(size.width * 0.44f, step * 0.6f))
            }
            val y = size.height - edge - level * room
            drawRoundRect(TextMain, Offset(0f, y - 9.dp.toPx()), Size(size.width, 18.dp.toPx()), CornerRadius(5.dp.toPx()))
            drawRect(Bg, Offset(size.width * 0.15f, y - 1.dp.toPx()), Size(size.width * 0.7f, 2.dp.toPx()))
        }
        Text("♪", color = Sand, fontSize = fixed(15.dp), modifier = Modifier.align(Alignment.TopCenter).padding(top = 2.dp))
        Text("${(level * 100).roundToInt()}%", color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = fixed(11.dp), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp))
    }
}

internal fun time(ms: Long) = "%d:%02d".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60)

private val FORCES = listOf(Quieter.Force.WEAK to R.string.film_quieter_weak, Quieter.Force.USUAL to R.string.film_quieter_usual, Quieter.Force.STRONG to R.string.film_quieter_strong)
private const val PIECES = 22
private val EDGE = FilmPlaces.EDGE.dp
/** between the two of the end */
private const val TWICE_MS = 130L
/** the player before a car is small, the finger is not */
private val PRESSED = 72.dp
internal const val TAG_PLAYER = "film-player"
internal const val TAG_ROOT = "film"
internal const val TAG_PICTURE = "film-picture"
internal const val TAG_BELOW = "film-below"
internal const val TAG_SLIDER = "film-slider"
internal const val TAG_VOICE = "film-voice"
internal const val TAG_READY = "film-done"
internal const val TAG_LINE = "film-line"
internal const val TAG_WORDS = "film-words"
internal const val TAG_CHOICE = "film-choice"

/** letters that have a place of a fixed size do not grow with the others */
@Composable
internal fun fixed(size: Dp) = with(LocalDensity.current) { size.toSp() }
private val NOTCHES = listOf(0f, FilmViewModel.WITH_VOICE, 1f)
