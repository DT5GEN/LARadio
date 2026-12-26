package app.smradio.ui

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.BreathListener
import app.smradio.weather.Fall
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.GlassSession
import app.smradio.weather.GlassTurn
import app.smradio.weather.GlassWipe
import app.smradio.weather.Mist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The wiped places as a soft mask: one pixel per cell, scaled up smoothly. */
internal fun maskOf(w: GlassWipe): ImageBitmap {
    val px = IntArray(w.cols * w.rows) { ((w.clear[it] * 255).toInt().coerceIn(0, 255) shl 24) }
    return android.graphics.Bitmap.createBitmap(px, w.cols, w.rows, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** The glass the weather [w] asks for. Switched off, there is no glass at all: no frames, no pictures of the screen. */
@Composable
fun WeatherGlass(w: WeatherUi, onWipeDone: () -> Unit, breathListener: BreathListener?, behind: BehindGlass, keeper: GlassKeeper = remember { GlassKeeper() }) {
    if (w.glassShown && !w.glassFull) LightGlassOverlay(w.shownGlass, w.frostStyle)
    else if (w.glassShown) GlassOverlay(w.shownGlass, w.frostStyle, w.wiping, onWipeDone, breathListener, behind, keeper)
}

/**
 * The weather glass over the whole app: frost growing from the edges and mist. The pictures of the frost are worked
 * out once per change (not every frame: the equalizer under it moves all the time), at half the screen resolution and
 * scaled up smoothly; it grows and melts in 5 s, redrawn in 5 % steps. The mist ([Mist]) is a layer of light added to
 * the screen: it only gets more or less transparent, slowly. It is lit by what lies [behind] the glass. Over them live
 * the marks of the finger and the running drops ([LiveGlass]).
 *
 * [wiping] (a tap on the weather corner) opens the "glass" mode: touches go to the glass, "breathe" listens to
 * [breathListener] for a few seconds (asks for the microphone the first time). What happens is decided by
 * [GlassSession] (plain Kotlin, tested); this function only passes it touches, time and the microphone, and draws.
 * The mode ends with "done" or after [GlassSession.IDLE_MS] without a touch. Otherwise the glass only sees the
 * touches ([seesTouches]): they go to the app.
 */
@Composable
fun GlassOverlay(
    glass: Glass,
    style: FrostStyle,
    wiping: Boolean = false,
    onWipeDone: () -> Unit = {},
    breathListener: BreathListener? = null,
    behind: BehindGlass? = null,
    keeper: GlassKeeper = remember { GlassKeeper() },
) {
    val frost by animateFloatAsState(glass.frost, tween(5000), label = "frost")
    // read only where it is drawn: fifteen seconds of new values must not recompose the glass
    val fog = animateFloatAsState(glass.fog, tween(Mist.GROW_MS), label = "fog")
    val misty by remember { derivedStateOf { fog.value > 0.005f } }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val qFrost = (frost * 20).roundToInt() / 20f
    val density = LocalDensity.current.density
    var picture by remember { mutableStateOf<GlassPicture?>(null) }
    LaunchedEffect(size, qFrost, style, density) {
        if (size.width < 2 || size.height < 2) return@LaunchedEffect
        if (qFrost < 0.01f) { picture = null; return@LaunchedEffect }
        picture = withContext(Dispatchers.Default) {
            renderGlass(size.width / 2, size.height / 2, qFrost, style, density / 2)
        }
    }

    // the glass mode; kept while the glass stays the same size
    val rotation = displayRotation()
    val turn = remember(size, density, rotation) { if (size.width < 2) null else GlassTurn.of(rotation, size.width / density, size.height / density) }
    val session = remember(turn) { turn?.let { GlassSession(it.screenW, it.screenH, keeper.iceOf(it)) } }
    val live = remember(turn) { turn?.let(keeper::liveOf) }
    if (live != null) LiveGlassFrames(live, shown = picture != null || misty || live.wet || glass.fall != Fall.NONE, frost, fog, glass.fall)
    var breathing by remember(session) { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val wet = live?.wet == true
    // in steps: every new value makes the shader anew
    val haze by remember { derivedStateOf { (Mist.strength(fog.value) * 25).roundToInt() / 25f } }
    val lens = waterLayer(behind, live, wet, haze, size)
    val light = mistLight(behind, misty || listening || breathing, size)
    var wipeTick by remember { mutableIntStateOf(0) }
    var moveTick by remember { mutableIntStateOf(0) }
    val mask = remember(session, wipeTick) { session?.wipe?.takeIf { !it.isUntouched() }?.let(::maskOf) }
    val frostNow by rememberUpdatedState(frost)
    val done by rememberUpdatedState(onWipeDone)
    val context = LocalContext.current
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) listening = true }

    LaunchedEffect(listening, session) {
        val s = session ?: return@LaunchedEffect
        val ear = breathListener ?: run { listening = false; return@LaunchedEffect }
        if (!listening) return@LaunchedEffect
        s.touched(SystemClock.uptimeMillis())
        ear.listen(LISTEN_MS) { breathing -> s.heard(SystemClock.uptimeMillis(), breathing) }
        listening = false
        s.touched(SystemClock.uptimeMillis())
    }
    // the frame loop: while the mode is open, a breath is heard or drying, or crumbs are falling
    val busy = session != null && (wiping || listening || session.breath.visible || session.crumbs.isNotEmpty())
    LaunchedEffect(busy, wiping, session) {
        val s = session ?: return@LaunchedEffect
        if (!busy) return@LaunchedEffect
        if (wiping) s.touched(SystemClock.uptimeMillis()) else s.clearCrumbs()
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val step = s.frame(now - last, SystemClock.uptimeMillis(), frostNow, wiping)
            last = now
            if (step.wipe) wipeTick++
            if (step.crumbs || step.breath) moveTick++
            breathing = s.breath.visible
            if (wiping && s.idle(SystemClock.uptimeMillis())) { done(); break }
            if (!wiping && !listening && !s.breath.visible && s.crumbs.isEmpty()) break
        }
    }
    // the ice grows back (on screen only)
    val onScreen = LocalOnScreen.current
    LaunchedEffect(session) {
        val s = session ?: return@LaunchedEffect
        while (true) {
            onScreen.awaitOnScreen()
            delay(1000)
            if (s.regrow(1000)) wipeTick++
        }
    }
    // measured even while there is nothing to show: without a size there would never be a picture
    if (picture == null && !misty && !wet && !wiping && session?.breath?.visible != true) {
        Box(Modifier.fillMaxSize().onSizeChanged { size = it })
        return
    }

    val touch = if (wiping && session != null) Modifier.pointerInput(session, live) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            session.down(down.position.x / density, down.position.y / density, SystemClock.uptimeMillis())
            live?.wipeWater(down.position.x / density, down.position.y / density, down.position.x / density, down.position.y / density)
            while (true) {
                val ev = awaitPointerEvent()
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                c.consume()
                live?.wipeWater(c.previousPosition.x / density, c.previousPosition.y / density, c.position.x / density, c.position.y / density)
                if (session.move(c.position.x / density, c.position.y / density, SystemClock.uptimeMillis(), frostNow)) wipeTick++
            }
            session.up(SystemClock.uptimeMillis())
        }
    } else Modifier

    // on the outermost box: only there Compose asks whether the touches also go to what lies under the glass
    Box((if (!wiping && live != null) Modifier.seesTouches(live) else Modifier).fillMaxSize()) {
        if (light != null && misty) {
            // added to the screen: the droplets shine, they do not cover. What is wiped is cut out here too
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    blendMode = MistBlend
                    alpha = Mist.strength(fog.value)
                },
            ) {
                Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawMistLight(light) }
                Canvas(Modifier.fillMaxSize().multiplies()) {
                    drawWaterGrain()
                    if (live != null && live.stillTick >= 0) drawStillGlass(live, mistLook(lens != null))
                    if (mask != null && session != null) drawWiped(mask, session.wipe)
                }
                if (live != null) Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (live.runTick >= 0) drawRunningDrops(live, mistLook(lens != null)) }
            }
        }
        if (light != null && breathing && session != null) {
            // a breath is the same mist, only where it has reached
            Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; blendMode = MistBlend }) {
                Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawMistLight(light) }
                Canvas(Modifier.fillMaxSize().multiplies()) { drawWaterGrain() }
                Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; blendMode = BlendMode.DstIn }) {
                    if (moveTick >= 0) drawBreath(session.breath, Color.Black.copy(alpha = 0.6f))
                }
                if (mask != null) Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawWiped(mask, session.wipe) }
            }
        }
        // without ice and with a lens there is only the faint shade of the mist: not worth a layer of the size of the screen
        val carved = picture != null || lens == null || mask != null || wiping || breathing
        // over the light of the mist, under what is left of the ice on it
        if (lens != null && live != null) Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (live.stillTick + live.runTick >= 0) scale(lens.scale, Offset.Zero) { drawLayer(lens.layer) }
        }
        Box(
            Modifier.fillMaxSize()
                .onSizeChanged { size = it }
                // its own layer, so the wiped places can be cut out of the glass
                .graphicsLayer { compositingStrategy = if (carved) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
                .then(touch),
        ) {
        // a layer for each pace: what moves does not redraw what stands still
        val smooth = FilterQuality.Medium
        if (misty) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = Mist.strength(fog.value) }) { drawRect(Color.Black.copy(alpha = Mist.DIM)) }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val dst = IntSize(this.size.width.toInt(), this.size.height.toInt())
            picture?.let { p ->
                drawImage(p.haze, dstSize = dst, filterQuality = smooth)
                drawImage(p.glow, dstSize = dst, filterQuality = smooth, alpha = 0.55f, colorFilter = ColorFilter.tint(Lit, BlendMode.SrcIn))
                drawImage(p.lines, dstSize = dst, filterQuality = smooth)
            }
        }
        if (live != null && carved) {
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (live.stillTick >= 0) drawStillGlass(live, if (lens == null) DropLook.WATER else DropLook.THIN) }
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (live.runTick >= 0) drawRunningDrops(live, if (lens == null) DropLook.WATER else DropLook.THIN) }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (moveTick < 0) return@Canvas   // reads the tick: falling bits and the breath redraw this layer
            val s = session ?: return@Canvas
            if (s.breath.visible) drawBreath(s.breath, Color.Black.copy(alpha = Mist.DIM / 2))
            if (mask != null) drawWiped(mask, s.wipe)
            for (c in s.crumbs) {
                val px = c.size * density
                drawRect(Color(ICE).copy(alpha = (c.life * 0.9f).coerceIn(0f, 1f)), Offset(c.x * density, c.y * density), Size(px, px))
            }
        }
        }
        // the ice lies in its water, so over it
        if (live != null && wet) {
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (live.stillTick >= 0) drawFlakes(live, landed = true) }
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { if (live.runTick >= 0) drawFlakes(live, landed = false) }
        }
        if (wiping) {
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 44.dp, start = 16.dp, end = 16.dp).widthIn(max = 420.dp)
                    .background(Color(0xCC07120B), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val frosted = glass.frost > 0.02f || glass.fog > 0.02f
                Text(
                    stringResource(if (frosted) R.string.weather_wipe_hint else R.string.weather_breath_hint), color = TextMain, fontSize = 12.sp, lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (breathListener != null) {
                        FilterChip(stringResource(if (listening) R.string.weather_breath_listening else R.string.weather_breath), listening, Lit) {
                            if (listening) return@FilterChip
                            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (granted) listening = true else mic.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    FilterChip(stringResource(R.string.weather_wipe_done), true, Lit) { done() }
                }
            }
        }
    }
}

/** How the screen is turned on the phone, 0..3; a turn upside down changes nothing else in the window. */
@Composable
private fun displayRotation(): Int {
    val view = LocalView.current
    // a usual turn is seen here at once, before the display tells of it
    val turned = LocalConfiguration.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val manager = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) { tick++ }
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        manager.registerDisplayListener(listener, null)
        onDispose { manager.unregisterDisplayListener(listener) }
    }
    return remember(turned, tick, view) { view.display?.rotation ?: 0 }
}

/** Cuts the wiped places out of the layer. */
internal fun DrawScope.drawWiped(mask: ImageBitmap, w: GlassWipe) {
    val size = IntSize((w.cols * w.cell * density).toInt(), (w.rows * w.cell * density).toInt())
    drawImage(mask, dstSize = size, filterQuality = FilterQuality.Medium, blendMode = BlendMode.DstOut)
}

private const val LISTEN_MS = 6_000L
