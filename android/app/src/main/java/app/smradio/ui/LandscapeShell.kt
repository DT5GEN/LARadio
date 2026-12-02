package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Bg).displayCutoutPadding().navigationBarsPadding()) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(3f).fillMaxHeight()) { content() }
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // fixed slots: nothing jumps when "back" appears; playback sits at the bottom, under the thumb
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.alpha(if (canBack) 1f else 0f)) {
                        SideButton(T.BACK_CAPS, if (canBack) onBack else ({}))
                    }
                    SideButton(if (rec.recording) "■ ${clock(rec.seconds)}" else if (rec.armed) T.WAITING else if (rec.backgroundHere) T.STOP_BACKGROUND else T.REC, onRec, active = rec.recording || rec.armed || rec.backgroundHere, danger = true)
                    SideButton("EQ", onEq, active = eqOn)
                    SideButton(T.RECORDINGS, onRecs)
                    SideButton(T.CAR, onCar)
                    SideButton(T.SETTINGS, onSettings)
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton("⏮", onPrev)
                    PlayerButton(if (ui.isPlaying || ui.buffering || ui.reconnecting || ui.offline) "⏸" else "▶", onToggle, big = true, onLongClick = onGoLive)
                    PlayerButton("⏭", onNext)
                }
            }
        }
        if (ui.stationId != null) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 6.dp),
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
