package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.rec.RecState

/** A key with its tap: sunk while it is on or under the finger. [name] and [state] are read aloud; [inset]: metal smaller than the place to press. */
@Composable
internal fun PressKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    paint: KeyPaint = KeyPaint.GREEN,
    name: String? = null,
    state: String? = null,
    enabled: Boolean = true,
    seed: Int = 1,
    shape: Shape = KEY_SHAPE,
    inset: Dp = 0.dp,
    content: @Composable BoxScope.(Color) -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    Box(
        modifier.semantics { if (name != null) contentDescription = name; if (state != null) stateDescription = state; selected = on }
            .clickable(touch, null, enabled, role = Role.Button, onClick = ticking(onClick)).padding(inset),
        propagateMinConstraints = true,
    ) { RetroKey(on, pressed, shape, paint = paint, seed = seed, content = content) }
}

internal val KEY_SHAPE = RoundedCornerShape(6.dp)

/** A word as big as [size], smaller where the key is too narrow for it. */
@Composable
internal fun KeyWord(text: String, color: Color, size: TextUnit, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.padding(horizontal = 3.dp), Alignment.Center) {
    if (constraints.maxWidth <= 0) return@BoxWithConstraints
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size))
    val wide = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width
    val fit = fitting(size, wide, constraints.maxWidth)
    Text(text, color = color, style = style.copy(fontSize = fit, lineHeight = fit * 1.15f), maxLines = 1, softWrap = false)
}

/** [size], or smaller when the word, [wide] in it, would touch the edges of its [room]. */
internal fun fitting(size: TextUnit, wide: Int, room: Int): TextUnit = if (wide > room * 0.94f && wide > 0) size * (room * 0.92f / wide) else size

/** "● REC" and "✕ RADIO" stand on a key as a drawn sign over the word. */
@Composable
internal fun SignedWord(label: String, color: Color, size: TextUnit) {
    val sign = label.first().takeIf { it in "●■◌✕" }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (sign != null) Spacer(Modifier.size(with(LocalDensity.current) { (size * 0.95f).toDp() }).drawBehind { sign(sign, color) })
        KeyWord(if (sign == null) label else label.drop(1).trim(), color, size)
    }
}

private fun DrawScope.sign(sign: Char, color: Color) {
    val w = size.width
    when (sign) {
        '●' -> drawCircle(color)
        '■' -> drawRect(color, Offset(w * 0.08f, w * 0.08f), Size(w * 0.84f, w * 0.84f))
        '◌' -> drawCircle(color, w * 0.42f, style = Stroke(w * 0.14f))
        else -> for (up in listOf(false, true)) drawLine(color, Offset(w * 0.15f, if (up) w * 0.85f else w * 0.15f), Offset(w * 0.85f, if (up) w * 0.15f else w * 0.85f), w * 0.15f)
    }
}

/** The recording: dark red, lit and sunk while it runs, or waits for its song. */
@Composable
internal fun RecKey(rec: RecState, onRec: () -> Unit, modifier: Modifier = Modifier, size: TextUnit = 11.sp, inset: Dp = 0.dp) {
    val on = rec.recording || rec.armed || rec.backgroundHere
    // while it runs the lit key and the time say so
    val label = if (rec.armed) T.NOW else if (rec.backgroundHere) T.STOP_BACKGROUND else T.REC
    val state = stringResource(if (rec.recording) R.string.say_rec_on else if (rec.armed) R.string.say_rec_waits else if (rec.backgroundHere) R.string.say_rec_background else R.string.say_rec_off)
    val flash by refusalFlash(rec.refusedAt)
    PressKey(onRec, modifier, on, KeyPaint.RED, stringResource(R.string.say_rec), state, seed = 31, inset = inset) { ink ->
        // its letters are red anyway: a flash is whiter, and dark between two
        SignedWord(label, when (flash) { true -> lerp(ink, Color.White, 0.55f); false -> ink.copy(alpha = 0.3f); null -> if (on || rec.canRecord) ink else ink.copy(alpha = 0.4f) }, size)
    }
}

/** The equalizer: its letters are bright while it changes the sound, the key is sunk while its page is open. */
@Composable
internal fun EqKey(works: Boolean, open: Boolean, onEq: () -> Unit, modifier: Modifier = Modifier, size: TextUnit = 11.sp, sign: Boolean = true, inset: Dp = 0.dp) {
    val state = stringResource(if (works) R.string.say_on else R.string.say_off) + if (open) ", " + stringResource(R.string.say_open) else ""
    PressKey(onEq, modifier, open, KeyPaint.GREEN, stringResource(R.string.say_eq), state, seed = 21, inset = inset) { ink ->
        val color = if (works || open) ink else ink.copy(alpha = 0.35f)
        Box(Modifier.fillMaxSize()) {
            @Composable fun Sign() = Spacer(Modifier.size(with(LocalDensity.current) { (size * 1.5f).toDp() }, with(LocalDensity.current) { (size * 1.05f).toDp() }).testTag("eq-sign").drawBehind { bars(color) })
            if (sign) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Sign(); KeyWord("EQ", color, size) }
            else Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Sign(); KeyWord("EQ", color, size) }
            // on its side there is no row of lights: a small one in the corner
            if (!sign) LedLamp(if (works) Lit else null, Modifier.align(Alignment.TopEnd).padding(5.dp), tag = "led-eq", small = true)
        }
    }
}

private fun DrawScope.bars(color: Color) {
    val step = size.width / 4
    for ((i, h) in listOf(0.4f, 1f, 0.6f, 0.85f).withIndex()) drawRect(color, Offset(i * step + step * 0.12f, size.height * (1 - h)), Size(step * 0.76f, size.height * h))
}

/** The measures of ⏮ ▶ ⏭: how big the round one is, how high the arrows, how wide each with the part that is under the round one. */
internal data class TransportSize(val round: Dp, val high: Dp, val arrow: Dp, val sign: TextUnit, val wide: Dp) {
    /** how far an arrow goes under the round key */
    val under: Dp get() = (arrow * 2 + round - wide) / 2

    companion object {
        /** In [wide]: the arrows take what the round key leaves, but are never narrower than [least]; what is missing goes under the round one. */
        fun of(wide: Dp, round: Dp, high: Dp, sign: TextUnit, least: Dp = 48.dp, bite: Dp = 8.dp): TransportSize =
            TransportSize(round, high, maxOf(least, (wide - round) / 2 + bite), sign, wide)
    }
}

/** An arrow key: its inner end goes round the round key. */
internal data class ArrowShape(val round: Dp, val under: Dp, val toRight: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val corner = CornerRadius(6.dp.toPx())
        val r = round.toPx() / 2
        val plate = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), corner)) }
        val x = if (toRight) under.toPx() - r else size.width - under.toPx() + r
        val hole = Path().apply { addOval(Rect(Offset(x, size.height / 2), r + ROUND_GAP.toPx())) }
        Outline.Generic(Path().apply { op(plate, hole, PathOperation.Difference) })
    }
}

/** ⏮ ▶ ⏭. On the border of two the round one wins. */
@Composable
internal fun Transport(
    ui: PlayerUi, size: TransportSize, onPrev: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier,
    play: @Composable (Modifier) -> Unit,
) = Box(modifier.size(size.wide, size.round + KEY_TRAVEL)) {
    @Composable fun Arrow(icon: PlayerIcon, right: Boolean, onClick: () -> Unit, place: Modifier) =
        PressKey(onClick, place.size(size.arrow, size.high + KEY_TRAVEL), seed = if (right) 43 else 41, shape = ArrowShape(size.round, size.under, right)) { ink ->
            // in the middle of what is seen of the key
            Box(Modifier.fillMaxSize().padding(start = if (right) size.under.coerceAtLeast(0.dp) else 0.dp, end = if (right) 0.dp else size.under.coerceAtLeast(0.dp)), Alignment.Center) {
                PlayerSign(icon, if (ui.off) ink.copy(alpha = 0.6f) else ink, size.sign)
            }
        }
    Arrow(PlayerIcon.PREVIOUS, false, onPrev, Modifier.align(Alignment.CenterStart))
    Arrow(PlayerIcon.NEXT, true, onNext, Modifier.align(Alignment.CenterEnd))
    play(Modifier.align(Alignment.Center).size(size.round, size.round + KEY_TRAVEL))
}

/**
 * ▶/⏸: sunk and lit while it plays. Hold 1 s: back to the live broadcast, if the sound is behind it; hold on for 3 s
 * more: switch the radio off (D-153, D-198) — the key is dark with OFF on it, a tap switches the radio on again.
 */
@Composable
internal fun PlayKey(ui: PlayerUi, sign: TextUnit, onToggle: () -> Unit, onGoLive: (() -> Unit)?, onPowerOff: (() -> Unit)?, held: PlayHeld, modifier: Modifier = Modifier) {
    val off = onPowerOff?.let { switchOff -> { switchOff(); held.step = PlayHeld.Step.OFF } }
    val isBehind by rememberUpdatedState(behind(ui))
    val icon = if (ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline) PlayerIcon.PAUSE else PlayerIcon.PLAY
    val says = stringResource(
        when {
            ui.off -> R.string.say_off_air
            ui.failed -> R.string.unavailable
            ui.offline -> R.string.say_no_net
            ui.buffering || ui.reconnecting -> R.string.say_connects
            ui.isPlaying -> R.string.say_plays
            else -> R.string.say_paused
        },
    )
    val name = stringResource(if (ui.off) PlayerIcon.PLAY.label else icon.label)
    val touch = remember { MutableInteractionSource() }
    val tapped by touch.collectIsPressedAsState()
    var holding by remember { mutableStateOf(false) }
    val press = ticking(onToggle)
    Box(modifier, propagateMinConstraints = true) {
        RetroKey(ui.isPlaying && !ui.off, tapped || holding, CircleShape, seed = 51) { ink ->
            // its name is that of the place to press
            if (ui.off) KeyWord("OFF", ink.copy(alpha = 0.5f), sign * 0.6f) else PlayerSign(icon, ink, sign, named = false)
        }
        // the finger is felt in the circle alone; the metal around it stays whole
        Box(
            Modifier.clip(CircleShape).semantics { contentDescription = name; stateDescription = says }.then(
                if (!ui.off && onGoLive != null) Modifier.tapOrHold(
                    onGoLive, onLongHold = off, canHold = { isBehind },
                    onHolding = { on -> if (on) held.step = PlayHeld.Step.LIVE else if (held.step == PlayHeld.Step.LIVE) held.step = PlayHeld.Step.NONE },
                    onPressed = { holding = it }, onTap = press,
                ) else Modifier.clickable(touch, null, role = Role.Button, onClick = press),
            ),
        )
    }
}

/** A key with its light above it; all stand on one line, the smaller ones in the middle of the round one. */
@Composable
internal fun RowScope.UnderLed(led: @Composable () -> Unit, lift: Dp = 0.dp, key: @Composable () -> Unit) = Column(Modifier.align(Alignment.Bottom).padding(bottom = lift), horizontalAlignment = Alignment.CenterHorizontally) {
    led()
    Spacer(Modifier.height(LED_GAP))
    key()
}

internal val LED_GAP = 3.dp
internal val ROUND_GAP = 3.dp
