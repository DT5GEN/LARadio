package app.smradio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.smradio.R
import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmTime
import app.smradio.alarm.AlarmTrouble
import app.smradio.alarm.AlarmVolume
import app.smradio.data.Station
import app.smradio.schedule.PlanTime
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the alarm screen does; [stations]: the list to choose one from, inside the screen. */
internal class AlarmActions(
    val change: ((Alarm) -> Alarm) -> Unit,
    /** a drum passes this hour or minute; [settle]: the drums stand */
    val turn: (hour: Int, minute: Int) -> Unit,
    val settle: () -> Unit,
    val station: (Station) -> Unit,
    val enable: (Boolean) -> Unit,
    val test: () -> Unit,
    val cancelAgain: () -> Unit,
    val louder: () -> Unit,
    val back: () -> Unit,
)

private val DRUM_HIGH = 165.dp
private val DRUM_ROW = 49.dp

/** The alarm: its time on two drums, the days, what plays; everything is kept at once, and "on" sets it. */
@Composable
internal fun AlarmScreen(
    alarm: Alarm,
    again: Alarm?,
    does: AlarmActions,
    stations: @Composable ColumnScope.(search: TextFieldState, onPick: (Station) -> Unit) -> Unit,
    troubles: () -> List<AlarmTrouble> = { emptyList() },
    volume: () -> AlarmVolume? = { null },
) {
    val leave by rememberUpdatedState(does.settle)
    LifecycleStartEffect(Unit) { onStopOrDispose { leave() } }
    var picking by rememberTurnSaved("alarm.pick") { false }
    val typed = rememberTurnSavedObject("alarm.search", TextFieldState.Saver) { TextFieldState() }
    val title = stringResource(R.string.alarm_title)
    BackHandler(picking) { picking = false }
    val safe = WindowInsets.navigationBars.union(WindowInsets.displayCutout).union(WindowInsets.ime).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Column(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(safe)) {
        ScreenHeader(
            if (picking) stringResource(R.string.schedule_pick_title) else title, onBack = { if (picking) picking = false else does.back() },
            within = if (picking) Crumb.Screen(title) { picking = false } else null,
        )
        if (picking) { stations(typed) { does.station(it); picking = false }; return@Column }
        val drums: @Composable () -> Unit = { Drums(alarm, does) }
        val rest: @Composable () -> Unit = { Choices(alarm, again, does, troubles, volume, onStation = { picking = true }) }
        if (isLandscape()) Row(Modifier.weight(1f).padding(horizontal = 14.dp), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { drums() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { rest() }
        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)) {
            drums()
            Spacer(Modifier.height(12.dp))
            rest()
        }
    }
}

@Composable
private fun Drums(alarm: Alarm, does: AlarmActions) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    TimeDrum(24, alarm.hour, stringResource(R.string.alarm_hours), Modifier.weight(1f).testTag("alarm-hours"), does.settle) { does.turn(it, alarm.minute) }
    TimeDrum(60, alarm.minute, stringResource(R.string.alarm_minutes), Modifier.weight(1f).testTag("alarm-minutes"), does.settle) { does.turn(alarm.hour, it) }
}

@Composable
private fun TimeDrum(count: Int, value: Int, name: String, modifier: Modifier, onStop: () -> Unit, onValue: (Int) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    // the digits belong to the drum, not to the text: they keep their size
    val size = with(LocalDensity.current) { 38.dp.toSp() }
    Box(
        modifier.height(DRUM_HIGH).clip(shape).background(Brush.verticalGradient(0f to Bg, 0.5f to Lit.copy(alpha = 0.16f), 1f to Bg)).border(BorderStroke(1.dp, Line), shape)
            .semantics { contentDescription = name; stateDescription = "$value" },
        contentAlignment = Alignment.Center,
    ) {
        Drum(
            count, value, DRUM_ROW, wraps = true, onValue = { if (it != value) onValue(it) }, Modifier.fillMaxWidth().requiredHeight(DRUM_ROW * DrumMath.VISIBLE),
            onStop = onStop, eye = 40f, look = { DrumMath.look(it, fade = 0.68f, shrink = 0.45f).copy(rotationX = 0f) },
        ) { v, _ -> Segments("%02d".format(v), size, Sand, SegmentStyle.Light(ghost = 0.12f, glow = 0.45f), under = SegmentStyle.UNDER_BIG) }
    }
}

@Composable
private fun Choices(alarm: Alarm, again: Alarm?, does: AlarmActions, troubles: () -> List<AlarmTrouble>, volume: () -> AlarmVolume?, onStation: () -> Unit) {
    val tick = rememberChoiceTick()
    val switch = { f: (Alarm) -> Alarm -> tick(); does.change(f) }
    Days(alarm.days) { d -> switch { it.copy(days = if (d in it.days) it.days - d else it.days + d) } }
    Spacer(Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Choice(stringResource(R.string.alarm_station), alarm.stationName.ifEmpty { stringResource(R.string.schedule_pick) }, onStation)
        Choice(stringResource(R.string.alarm_first), stringResource(if (alarm.tune == Alarm.Tune.OWN) R.string.alarm_tune_own else R.string.alarm_tune_phone)) {
            switch { it.copy(tune = if (it.tune == Alarm.Tune.OWN) Alarm.Tune.PHONE else Alarm.Tune.OWN) }
        }
        Choice(stringResource(R.string.alarm_instead), stringResource(if (alarm.instead == Alarm.Instead.RECORDINGS) R.string.alarm_instead_recordings else R.string.alarm_instead_tune)) {
            switch { it.copy(instead = if (it.instead == Alarm.Instead.RECORDINGS) Alarm.Instead.TUNE else Alarm.Instead.RECORDINGS) }
        }
        Choice(stringResource(R.string.alarm_volume), stringResource(if (alarm.gently) R.string.alarm_volume_gently else R.string.alarm_volume_at_once)) { switch { it.copy(gently = !it.gently) } }
    }
    Spacer(Modifier.height(16.dp))
    AlarmButton(stringResource(if (alarm.enabled) R.string.alarm_off else R.string.alarm_on), Lit, high = 48.dp, lit = !alarm.enabled) { tick(); does.enable(!alarm.enabled) }
    Text(
        rings(alarm), color = if (alarm.enabled) Lit else Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("alarm-in"),
    )
    TooQuiet(volume, does.louder)
    if (again?.due != null) Choice(stringResource(R.string.alarm_again, SimpleDateFormat("HH:mm", Locale.US).format(Date(again.due!!))), stringResource(R.string.alarm_again_cancel), does.cancelAgain)
    if (alarm.enabled) Troubles(troubles)
    Spacer(Modifier.height(10.dp))
    AlarmButton(stringResource(R.string.alarm_test), Sand, onClick = does.test)
    Spacer(Modifier.height(8.dp))
}

/** "rings in 8 h 40 min"; of one that is off only what would be. */
@Composable
private fun rings(alarm: Alarm): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) { while (true) { onScreen.awaitOnScreen(); now = System.currentTimeMillis(); delay(1_000) } }
    val left = PlanTime.until(now, AlarmTime.next(alarm, now)) ?: PlanTime.Until(0, 1)
    val days = (left.hours / 24).toInt()
    val hours = (left.hours % 24).toInt()
    val time = when {
        days > 0 -> stringResource(R.string.alarm_in_dh, days, hours)
        hours > 0 -> stringResource(R.string.alarm_in_hm, hours, left.minutes.toInt())
        else -> stringResource(R.string.alarm_in_m, left.minutes.toInt())
    }
    return stringResource(if (alarm.enabled) R.string.alarm_rings else R.string.alarm_would_ring, time)
}

/** The alarms of the phone are turned down: said, and made louder only by a press. */
@Composable
private fun TooQuiet(read: () -> AlarmVolume?, louder: () -> Unit) {
    var volume by remember { mutableStateOf(read()) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) { while (true) { onScreen.awaitOnScreen(); volume = read(); delay(1_000) } }
    val v = volume?.takeIf { it.low } ?: return
    Warning(stringResource(R.string.alarm_quiet, v.now, v.max), stringResource(R.string.alarm_louder)) { louder(); volume = read() }
}

@Composable
private fun Warning(text: String, button: String, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
    Text(text, color = ErrorRed, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(bottom = 8.dp))
    AlarmButton(button, Sand, onClick = onClick)
}

/** Asked again whenever the listener comes back from the settings of the phone. */
@Composable
private fun Troubles(find: () -> List<AlarmTrouble>) {
    val seen by LocalOnScreen.current.collectAsState()
    val context = LocalContext.current
    for (t in remember(seen) { find() }) Warning(stringResource(t.text), stringResource(R.string.alarm_allow)) { t.open(context) }
}

@Composable
private fun Days(chosen: Set<Int>, onDay: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
    val shape = RoundedCornerShape(10.dp)
    for ((i, name) in stringArrayResource(R.array.alarm_days).withIndex()) {
        val on = i + 1 in chosen
        Box(
            Modifier.weight(1f).heightIn(min = 44.dp).clip(shape).background(if (on) Lit else Bg).border(BorderStroke(1.dp, if (on) Lit else Line), shape)
                .clickable(role = Role.Checkbox) { onDay(i + 1) }.semantics { stateDescription = if (on) "✓" else "" },
            contentAlignment = Alignment.Center,
        ) { Text(name, color = if (on) Bg else TextMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun Choice(name: String, value: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(Panel).border(BorderStroke(1.dp, Line), shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        Text(
            "$value ›", color = Sand, fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
    }
}
