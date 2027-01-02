package app.smradio.ui

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.LiveDelay

internal fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

/** of a recording: the air may run for hours */
internal fun longClock(sec: Int) = if (sec < 3_600) clock(sec) else "%d:%02d:%02d".format(sec / 3_600, sec / 60 % 60, sec % 60)

@Composable
internal fun PlayerButton(icon: PlayerIcon, onClick: () -> Unit, big: Boolean = false, onLongClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(if (big) 52.dp else 44.dp)
            .clip(CircleShape)
            .background(if (big) Lit else Color.Transparent)
            .then(if (onLongClick != null) Modifier.tapOrHold(onLongClick, onTap = onClick) else Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        PlayerSign(icon, if (big) Bg else TextMain, if (big) 22.sp else 20.sp)
    }
}

/**
 * What the player says while ▶ is held and right after (D-198): "live, hold on to switch off", then "switched off"
 * until the radio is on again. A radio put back after a restart is off too, but nobody has just held it: no words.
 */
internal class PlayHeld {
    enum class Step { NONE, LIVE, OFF }

    var step by mutableStateOf(Step.NONE)

    @Composable fun text(): String? = when (step) {
        Step.NONE -> null
        Step.LIVE -> stringResource(R.string.hold_live_step)
        Step.OFF -> stringResource(R.string.hold_off_step)
    }
}

@Composable
internal fun rememberPlayHeld(ui: PlayerUi): PlayHeld {
    val held = remember { PlayHeld() }
    LaunchedEffect(ui.off, ui.stationId) { if (!ui.off && held.step == PlayHeld.Step.OFF) held.step = PlayHeld.Step.NONE }
    return held
}

/** True while the stream is paused (or plays from the buffer) well behind the live broadcast. */
internal fun behind(ui: PlayerUi) = !ui.fromRecording && LiveDelay.isBehind(ui.behindSec)

internal fun pausedBehind(ui: PlayerUi) = behind(ui) && !ui.isPlaying

/** Green lamp = live, amber = the sound comes from the buffer or there is none; red is the recording's alone. */
internal fun lampColor(ui: PlayerUi): Color = when {
    ui.off -> Dim
    ui.failed || ui.offline || behind(ui) -> Sand
    ui.isPlaying -> Lit
    else -> Dim
}

/** Live, or how far behind it is, or why there is no sound: what [LiveTag] says; null: nothing. */
@Composable
internal fun liveSaid(ui: PlayerUi): Pair<String, Color>? {
    if (ui.stationId == null || ui.fromRecording || ui.failed || ui.off) return null
    return when {
        ui.offline -> stringResource(R.string.no_net_tag) to Sand
        ui.reconnecting || ui.buffering -> "…" to Sand
        behind(ui) -> (if (ui.isPlaying) T.FROM_BUFFER else T.PAUSED) + " " + LiveDelay.label(ui.behindSec) to Sand
        ui.isPlaying -> T.ON_AIR to Lit
        else -> null
    }
}

/** Small tag next to the station name, on its side: ON AIR (live) or the delay while listening to the buffer. Upright it stands in the small line. */
@Composable
internal fun LiveTag(ui: PlayerUi) { liveSaid(ui)?.let { (text, color) -> Tag(text, color, Modifier.padding(start = 8.dp)) } }

@Composable
internal fun Tag(text: String, color: Color, modifier: Modifier = Modifier, size: TextUnit = 10.sp) = Text(
    text, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false,
    modifier = modifier
        .border(BorderStroke(1.dp, color.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
        .padding(horizontal = TAG_SIDE, vertical = 1.dp),
)

internal val TAG_SIDE = 6.dp

/**
 * Portrait: a tab that slides up over the bottom of the screen once the lyrics of the song are found. Dim when the
 * text has no timing; that there is one is said by the word on the display. Tap or swipe up opens the lyrics.
 */
@Composable
internal fun LyricsTeaser(
    visible: Boolean,
    synced: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CapturedAnimatedVisibility(
        visible = visible, modifier = modifier,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
    ) {
        val color = if (synced) Sand else Muted
        val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
        var dragged by remember { mutableFloatStateOf(0f) }
        Text(
            T.LYRICS_TAB, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier
                .padding(start = 16.dp)
                .clip(shape)
                .background(Panel2)
                .border(BorderStroke(1.dp, color.copy(alpha = 0.6f)), shape)
                .clickable(onClick = onOpen)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragged = 0f },
                        onVerticalDrag = { _, dy -> dragged += dy; if (dragged < -24.dp.toPx()) { dragged = 0f; onOpen() } },
                    )
                }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
internal fun statusText(ui: PlayerUi): String = when {
    ui.off -> stringResource(R.string.radio_off)
    ui.failed -> T.UNAVAILABLE
    ui.offline -> T.OFFLINE
    ui.reconnecting -> T.RECONNECTING
    ui.buffering -> T.CONNECTING
    // the buffer filled up during a long pause: part of the broadcast is gone, not just "from the buffer"
    pausedBehind(ui) && LiveDelay.isMissing(ui.missedSec) -> T.missed(LiveDelay.missedMin(ui.missedSec))
    pausedBehind(ui) -> T.HOLD_FOR_LIVE
    ui.track != null -> ui.track
    ui.isPlaying -> T.LIVE
    else -> ""
}

/**
 * Landscape layout: list on the left (3/4), controls on the right (1/4, under the right thumb),
 * one thin "now playing" line at the very bottom. No visualizer, status bar hidden by RadioActivity.
 */
