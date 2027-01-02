package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.SmoothClock
import kotlinx.coroutines.delay

/** What the car screen needs to show the lyrics of what sounds now; the meaning is that of [LyricsScreen]. */
class CarLyrics(
    val state: LyricsState,
    val offsetMs: Long,
    val position: () -> Long?,
    val playing: () -> Boolean,
    val onShift: (Long) -> Unit,
    val onSetOffset: (Long) -> Unit,
    val onPlace: ((Long) -> Unit)? = null,
    val tap: LyricsTap = LyricsTap(),
) {
    /** is there a text, and does it go with the song */
    internal val text: SongText get() = SongText.of(ready, state.lyrics?.lines.orEmpty().isNotEmpty())
    /** a text to show */
    val ready: Boolean get() = state.lyrics?.let { !it.instrumental && (it.lines.isNotEmpty() || !it.plain.isNullOrBlank()) } == true
}

/**
 * The lyrics in the car: in big letters, as many lines as the height takes, no translation or notes (not while driving).
 * A tap on the line being sung, any one in sight, sets the timing; the timing buttons are big and hide [AutoHide.AFTER_MS] after the
 * last touch.
 */
@Composable
internal fun CarLyricsPage(lyrics: CarLyrics, modifier: Modifier = Modifier) {
    val state = lyrics.state
    val position by rememberUpdatedState(lyrics.position)
    val isPlaying by rememberUpdatedState(lyrics.playing)
    val clock = remember { SmoothClock() }
    var pos by remember { mutableStateOf(clock.update(lyrics.position(), System.currentTimeMillis(), lyrics.playing())) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // the place in the song is unknown: a tap on the sung line starts a clock from it
    val heardAt by rememberUpdatedState(lyrics.tap.heardAt)
    var heardNow by remember { mutableLongStateOf(lyrics.tap.heardAt()) }
    val autoHide = remember { AutoHide() }
    val frameClock = remember { longArrayOf(0L) }
    var controls by remember { mutableStateOf(LyricsControls.ALL) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) {
        while (true) {
            onScreen.awaitOnScreen()
            now = System.currentTimeMillis()
            pos = clock.update(position(), now, isPlaying())
            heardNow = heardAt()
            frameClock[0] = withFrameMillis { it }
            controls = autoHide.tick(frameClock[0], hold = false)
            delay(TICK_MS)
        }
    }
    fun touched() {
        autoHide.tapped(frameClock[0])
        controls = autoHide.level
    }

    val timed = state.lyrics?.lines.orEmpty()
    val lines = remember(state.lyrics) { timed.ifEmpty { state.lyrics?.plain?.lines()?.map { LrcLine(0, it.trim()) }.orEmpty() } }
    // kept while the buttons are hidden: the text does not move when they come back
    var buttonsH by remember { mutableIntStateOf(0) }
    Box(modifier.background(Color.Black)) {
        if (!lyrics.ready) {
            Text(
                stringResource(if (state.loading) R.string.lyrics_loading else R.string.car_no_lyrics), color = Muted, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
            return@Box
        }
        val heard = pos
        val mark = lyrics.tap.clock
        val shown = when {
            timed.isEmpty() -> null
            heard != null -> heard + lyrics.offsetMs
            else -> mark?.at(heardNow)
        }
        SyncedLines(
            lines, shown, now, Modifier.fillMaxSize().padding(horizontal = 14.dp), overrides = emptyMap(), busy = emptySet(), plain = timed.isEmpty(),
            // on pause too: the sung line is found at a glance
            follow = true, focus = FOCUS, timing = lyrics.offsetMs to mark, zoom = CAR_ZOOM,
            bottomPad = with(LocalDensity.current) { buttonsH.toDp() },
        ) { i ->
            if (timed.isEmpty()) return@SyncedLines
            touched()
            val at = timed[i].timeMs
            val place = lyrics.onPlace
            DebugLog.i("Lyrics", "машина: касание строки ${i + 1} из ${timed.size}")
            when {
                heard != null -> lyrics.onSetOffset(at - heard)
                place != null -> place(at)
                else -> lyrics.tap.onTap(i, at)
            }
        }
        if (timed.isNotEmpty() && controls != LyricsControls.NONE) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { buttonsH = it.height }.background(Color.Black.copy(alpha = 0.85f)).keepTaps().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for ((label, by) in STEPS) CarShiftButton(stringResource(label)) {
                    touched()
                    if (pos == null && mark != null) lyrics.tap.onShift(by) else lyrics.onShift(by)
                }
            }
        }
    }
}

@Composable
private fun CarShiftButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp, maxLines = 1,
        modifier = Modifier.clip(shape).border(BorderStroke(1.dp, Sand.copy(alpha = 0.5f)), shape).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    )
}

private val STEPS = listOf(
    R.string.lyrics_minus_big to -5_000L, R.string.lyrics_minus_small to -500L,
    R.string.lyrics_plus_small to 500L, R.string.lyrics_plus_big to 5_000L,
)
private const val TICK_MS = 200L

/** against the usual letters of the landscape lyrics page */
private const val CAR_ZOOM = 1.28f

/** of the height: the sung line stands here */
private const val FOCUS = 0.38f
