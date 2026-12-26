package app.smradio.ui

import android.os.Build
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.alarm.AlarmFlow
import app.smradio.alarm.AlarmRing
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RING_SIDE = 14.dp

/** The ring: the time, what plays, and three buttons, the one that switches it off the biggest. */
@Composable
internal fun AlarmRingScreen(ring: AlarmRing, onSnooze: () -> Unit, onListen: () -> Unit, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(now))
    val buttons: @Composable () -> Unit = {
        AlarmButton(stringResource(R.string.alarm_snooze), Sand, high = 50.dp, onClick = onSnooze)
        AlarmButton(stringResource(R.string.alarm_listen), Lit, high = 50.dp, onClick = onListen)
        AlarmButton(stringResource(R.string.alarm_off), Lit, high = 68.dp, lit = true, big = true, onClick = onStop)
    }
    val safe = WindowInsets.displayCutout.union(WindowInsets.navigationBars)
    if (isLandscape()) Row(
        Modifier.fillMaxSize().background(Bg).windowInsetsPadding(safe).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Sounds(ring, time, Modifier.weight(1f).verticalScroll(rememberScrollState()))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { buttons() }
    } else Column(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(start = RING_SIDE, end = RING_SIDE, bottom = 24.dp)) {
        Brand()
        // big letters on a small screen: the upper part scrolls, the buttons stay
        Box(Modifier.weight(1f).fillMaxWidth()) { Sounds(ring, time, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 72.dp)) }
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { buttons() }
    }
}

@Composable
private fun Sounds(ring: AlarmRing, time: String, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        // 0.83 of the size for a digit and 0.2 for the colon; big letters of the system do not make the clock bigger
        val size = with(LocalDensity.current) { (maxWidth * 0.81f / 3.5f).toSp() }
        Segments(time, size, Sand, SegmentStyle.Light(ghost = 0.12f, glow = 0.45f), Modifier.testTag("alarm-clock"), under = SegmentStyle.UNDER_BIG)
    }
    val radio = ring.phase == AlarmFlow.Phase.WAITING || ring.phase == AlarmFlow.Phase.RADIO
    val name = if (radio && ring.alarm.stationName.isNotEmpty()) ring.alarm.stationName
    else stringResource(if (ring.phase == AlarmFlow.Phase.RECORDINGS) R.string.alarm_from_recordings else R.string.alarm_title)
    Text(name, color = Lit, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(6.dp))
    val under = if (ring.phase == AlarmFlow.Phase.WAITING) stringResource(R.string.alarm_connecting) else ring.track.orEmpty()
    Text(under, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** In the line of the camera, as on the other screens; under it only when the camera is on the side of the name. */
@Composable
private fun Brand() {
    val view = LocalView.current
    val free = Build.VERSION.SDK_INT >= 29 && view.rootWindowInsets?.displayCutout?.boundingRectTop.let { it == null || it.isEmpty || it.left > view.width * 0.4f }
    Box(if (free) Modifier else Modifier.topInset()) { Box(Modifier.padding(top = CLOCK_TOP)) { BrandLine(RING_SIDE) } }
}

@Composable
internal fun AlarmButton(text: String, color: Color, modifier: Modifier = Modifier, high: Dp = 48.dp, lit: Boolean = false, big: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.fillMaxWidth().heightIn(min = high).clip(shape).background(if (lit) color else Color.Transparent).border(BorderStroke(1.dp, color), shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (lit) Bg else color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = if (big) 18.sp else 14.sp, textAlign = TextAlign.Center)
    }
}
