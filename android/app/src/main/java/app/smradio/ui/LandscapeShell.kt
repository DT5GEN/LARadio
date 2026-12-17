package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.playback.rec.RecState
import app.smradio.text.asString

@Composable
internal fun LandscapeShell(
    ui: PlayerUi,
    eqOn: Boolean,
    rec: RecState,
    onRec: () -> Unit,
    canBack: Boolean,
    onBack: () -> Unit,
    onToggle: () -> Unit,
    onGoLive: (() -> Unit)?,
    onPowerOff: (() -> Unit)? = null,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onEq: () -> Unit,
    onSettings: () -> Unit,
    onCar: () -> Unit,
    onRecs: () -> Unit,
    onOfficial: () -> Unit,
    onLyrics: () -> Unit = {},
    lyricsReady: Boolean = false,
    lyricsSynced: Boolean = false,
    /** the weather at the end of the status line */
    weather: (@Composable () -> Unit)? = null,
    /** the weather beside the battery under the big clock */
    clockWeather: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Bg).displayCutoutPadding().navigationBarsPadding()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(3f).fillMaxHeight()) { content() }
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // the clock and "back" share the room the buttons leave: nothing jumps when one takes the place of the
                // other; playback sits at the bottom, under the thumb
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (canBack) SideButton(T.BACK_CAPS, onBack) else BigClock(clockWeather)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SideButton(if (rec.recording) "■ ${clock(rec.seconds)}" else if (rec.armed) T.WAITING else if (rec.backgroundHere) T.STOP_BACKGROUND else T.REC, onRec, active = rec.recording || rec.armed || rec.backgroundHere, danger = true)
                    SideButton("EQ", onEq, active = eqOn)
                    SideButton(T.RECORDINGS, onRecs)
                    SideButton(T.CAR, onCar)
                    SideButton(T.SETTINGS, onSettings)
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton("⏮", onPrev)
                    PlayButton(ui, onToggle, onGoLive, onPowerOff)
                    PlayerButton("⏭", onNext)
                }
            }
        }
        if (ui.stationId != null) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(lampColor(ui)))
                Spacer(Modifier.width(8.dp))
                val lines = rememberMarqueeSequence(2)
                MarqueeText(
                    ui.stationName ?: "", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.weight(1f, fill = false), sequence = lines, slot = 0,
                )
                LiveTag(ui)
                LyricsTag(lyricsReady, lyricsSynced, onLyrics)
                Spacer(Modifier.width(10.dp))
                MarqueeText(
                    if (rec.recording) T.recording(clock(rec.seconds)) + (rec.title?.let { "  $it" } ?: "") else rec.message?.asString() ?: statusText(ui),
                    color = if (ui.failed || rec.recording) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f),
                    sequence = lines, slot = 1,
                )
                if (ui.failed) {
                    Text(T.OFFICIAL, color = Sand, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onOfficial).padding(start = 8.dp))
                } else {
                    Text(ui.info.asString(), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
                }
                if (weather != null) {
                    Spacer(Modifier.width(8.dp))
                    weather()
                }
            }
        }
    }
}

/**
 * The time as high as the play button, the battery and the weather under it: in the car the phone covers the car's own
 * clock and thermometer, and is read from 80-90 cm. The digits shrink when the panel is narrow or low.
 */
@Composable
private fun BigClock(weather: (@Composable () -> Unit)?) {
    val now = clockAndBattery()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val high = minOf(CLOCK_HEIGHT, maxHeight - CLOCK_INFO_HEIGHT - 4.dp).coerceAtLeast(CLOCK_LEAST_HEIGHT)
        val segments = LocalSegments.current != SegmentStyle.OFF
        // "88:88" takes 3.5 em in the segment font, whose digits are 1 em high, and 3.05 em in the monospace one (0.73 em)
        val em = if (segments) minOf(high, maxWidth / 3.5f) else minOf(high / 0.73f, maxWidth / 3.05f)
        val size = with(LocalDensity.current) { em.toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(high).testTag("landscape-clock"), contentAlignment = Alignment.Center) {
                SegmentNumber(now.time, size) {
                    Text(
                        now.time, color = now.color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, maxLines = 1,
                        softWrap = false, modifier = Modifier.wrapContentHeight(unbounded = true),
                    )
                }
            }
            Row(Modifier.padding(top = 4.dp).height(CLOCK_INFO_HEIGHT), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                now.battery?.let {
                    Text("BAT $it%", color = now.color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
                }
                weather?.invoke()
            }
        }
    }
}

/** the play button */
private val CLOCK_HEIGHT = 52.dp
private val CLOCK_INFO_HEIGHT = 24.dp
private val CLOCK_LEAST_HEIGHT = 20.dp

@Composable
internal fun SideButton(label: String, onClick: () -> Unit, active: Boolean = false, danger: Boolean = false) {
    val shape = RoundedCornerShape(10.dp)
    val accent = if (danger) ErrorRed else Lit
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Panel2).border(BorderStroke(1.dp, if (active) accent.copy(alpha = 0.8f) else Line), shape)
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (active) accent else if (danger) ErrorRed.copy(alpha = 0.8f) else Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}
