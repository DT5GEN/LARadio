package app.smradio.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.smradio.R
import kotlin.math.PI
import kotlin.math.cos

/** Is there a text of the song, and does it go with it. */
internal enum class SongText {
    NONE, PLAIN, TIMED;

    /** the note is there only for a text that goes with the song: seen without the colour */
    val label: Int get() = if (this == TIMED) R.string.lyrics_button else R.string.lyrics_word

    companion object { fun of(ready: Boolean, synced: Boolean) = if (!ready) NONE else if (synced) TIMED else PLAIN }
}

/** One breath in, one out, in 3 s: 62 % → 100 % → 62 % of the brightness. */
internal object Breath {
    const val LEAST = 0.62f
    const val MS = 3_000L
    /** some eight times a second, always in a frame that the bars or the old screen draw anyway */
    const val STEP_MS = 6 * FrameGrid.MS
    /** in the car: for a new song, then steady */
    const val IN_CAR = 3

    fun at(ms: Long): Float = LEAST + (1 - LEAST) * (1 - cos(2 * PI * (ms % MS) / MS).toFloat()) / 2
}

/** The brightness of the word; [runs] false: steady. [times] null: as long as it runs; counted anew for each [song]. */
@Composable
internal fun breathing(runs: Boolean, song: Any?, times: Int? = null): State<Float> {
    val light = remember { mutableFloatStateOf(1f) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(runs, song, times) {
        light.floatValue = 1f
        if (!runs || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        // from the brightest
        var ms = Breath.MS / 2
        suspend fun step() {
            onScreen.awaitOnScreen()
            light.floatValue = Breath.at(ms)
            FrameGrid.rest(Breath.STEP_MS)
            ms += Breath.STEP_MS
        }
        if (times == null) endlessly(::step) else repeat((times * Breath.MS / Breath.STEP_MS).toInt()) { step() }
        light.floatValue = 1f
    }
    return light
}

/** The word with a lamp inside its letters. It always takes the room of "♪ TEXT" (without [note]: of "TEXT"): nothing jumps when a text is found. */
@Composable
internal fun LampWord(text: SongText, size: TextUnit, open: Boolean, light: State<Float>, modifier: Modifier = Modifier, /** on a key that is sunk the letters are dark */ ink: Color = Bg, dim: Color = Muted.copy(alpha = 0.45f), note: Boolean = true) = Box(modifier, Alignment.Center) {
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size)
    Text(stringResource(if (note) R.string.lyrics_button else R.string.lyrics_word), Modifier.alpha(0f), style = style, maxLines = 1, softWrap = false)
    val color = if (open) ink else when (text) { SongText.NONE -> dim; SongText.PLAIN -> Lit; SongText.TIMED -> Sand }
    val glow = if (open || text == SongText.NONE) null else Shadow(color.copy(alpha = 0.8f), Offset.Zero, 14f)
    Text(
        stringResource(if (note) text.label else R.string.lyrics_word), if (text == SongText.TIMED && !open) Modifier.graphicsLayer { alpha = light.value } else Modifier,
        color = color, style = style.copy(shadow = glow), maxLines = 1, softWrap = false,
    )
}

/** What the word is for TalkBack. */
@Composable
internal fun Modifier.songTextSays(text: SongText, open: Boolean, press: () -> Unit): Modifier {
    val name = stringResource(R.string.lyrics_say)
    val state = stringResource(if (open) R.string.say_open else when (text) { SongText.NONE -> R.string.lyrics_none; SongText.PLAIN -> R.string.lyrics_plain; SongText.TIMED -> R.string.lyrics_timed })
    val word = stringResource(text.label)
    return clearAndSetSemantics {
        contentDescription = name; stateDescription = state; selected = open; role = Role.Button; this.text = AnnotatedString(word)
        if (text == SongText.NONE && !open) disabled() else onClick { press(); true }
    }
}

/**
 * The word on a display looks like a button (D-284): a frame round it when there is a text, filled while its page is open, and pressed
 * again it closes it. No text: no frame, nothing to press. [above], [below]: how much further the finger is felt.
 */
@Composable
internal fun TextLamp(text: SongText, open: Boolean, playing: Boolean, song: Any?, size: TextUnit, onClick: () -> Unit, modifier: Modifier = Modifier, above: Dp = 0.dp, below: Dp = 0.dp, note: Boolean = true, wide: Dp = Dp.Unspecified) {
    val press = ticking(onClick)
    val light = breathing(text == SongText.TIMED && playing && !open, song)
    Box(modifier.songTextSays(text, open, press).then(if (text == SongText.NONE && !open) Modifier else Modifier.clickable(onClick = press)).widthIn(min = if (wide == Dp.Unspecified) 0.dp else 48.dp).padding(top = above, bottom = below), Alignment.Center) {
        val color = if (text == SongText.TIMED) Sand else Lit
        val frame = if (open) Modifier.background(color, WORD_SHAPE) else if (text == SongText.NONE) Modifier else Modifier.border(1.dp, color, WORD_SHAPE)
        // the frame breathes with the letters
        val breath = if (text == SongText.TIMED && !open) Modifier.graphicsLayer { alpha = light.value } else Modifier
        LampWord(text, size, open, STEADY, Modifier.testTag("word-frame").then(breath).then(frame).then(if (wide == Dp.Unspecified) Modifier else Modifier.width(wide)).heightIn(min = WORD_HIGH).padding(horizontal = WORD_SIDE), note = note)
    }
}

private val STEADY = mutableFloatStateOf(1f)
private val WORD_SHAPE = RoundedCornerShape(3.dp)
internal val WORD_HIGH = 18.dp
/** before the letters in the frame and after them */
internal val WORD_SIDE = 5.dp
