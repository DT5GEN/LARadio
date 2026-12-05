package app.smradio.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.schedule.RecPlan
import app.smradio.schedule.Repeat
import app.smradio.schedule.nextStart
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DURATIONS = listOf(30, 60, 90, 120, 180, 240)
private val REPEATS = listOf(
    R.string.schedule_repeat_once to Repeat.NONE,
    R.string.schedule_repeat_daily to Repeat.DAILY,
    R.string.schedule_repeat_weekdays to Repeat.WEEKDAYS,
    R.string.schedule_repeat_weekly to Repeat.WEEKLY,
)

@Composable
private fun repeatName(r: String): String = REPEATS.firstOrNull { it.second == r }?.first?.let { stringResource(it) } ?: ""

private fun defaultStart(): Long = Calendar.getInstance().apply {
    add(Calendar.HOUR_OF_DAY, 1)
    set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun fmt(ms: Long) = SimpleDateFormat("EEE d MMM, HH:mm", Locale("ru")).format(Date(ms))

/**
 * "Record the broadcast at a given time": pick a station, a start time, a length and (optionally) a repeat.
 * The phone records it by itself, even with the screen off (docs/CONCEPT.md 5.9b).
 */
@Composable
fun ScheduleScreen(
    plans: List<RecPlan>,
    catalog: Catalog,
    tabs: List<Region>,
    playingRegion: String?,
    favorites: Set<String>,
    landscape: Boolean,
    onBack: () -> Unit,
    onAdd: (RecPlan) -> Unit,
    onDelete: (RecPlan) -> Unit,
    onToggle: (RecPlan) -> Unit,
    /** save changes to an existing plan (D-135) */
    onUpdate: (RecPlan) -> Unit = onAdd,
    /** scheduled recordings running now and the stop button (D-135) */
    running: List<app.smradio.schedule.RunningShow> = emptyList(),
    onStopRunning: () -> Unit = {},
) {
    var mode by rememberSaveable { mutableStateOf("list") } // list | form | pick
    /** the plan being edited; null = a new one */
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var station by remember { mutableStateOf<Station?>(null) }
    var startMs by remember { mutableLongStateOf(defaultStart()) }
    var duration by rememberSaveable { mutableIntStateOf(60) }
    var repeat by rememberSaveable { mutableStateOf(Repeat.NONE) }
    var pickRegion by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(Bg)) {
        if (!landscape) {
            Text(
                if (mode == "list") stringResource(R.string.back_caps) else stringResource(R.string.cancel_back), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier
                    .topInset()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { if (mode == "list") onBack() else mode = "list" }
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            )
        }
        Text(
            when (mode) {
                "pick" -> stringResource(R.string.schedule_pick_title)
                "form" -> stringResource(if (editingId != null) R.string.schedule_edit_title else R.string.schedule_form_title)
                else -> stringResource(R.string.schedule_title)
            },
            color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        when (mode) {
            "pick" -> {
                val region = pickRegion ?: StationPicker.startRegion(tabs.map { it.id }, playingRegion)
                val sections = remember(catalog, region, query, favorites) {
                    StationPicker.sections(catalog.stations, catalog.genres, region, query, favorites)
                }
                val genreName = remember(catalog) { catalog.genres.associate { it.id to it.nameRu } }
                val flagOf = remember(catalog, tabs) { (catalog.regions + tabs).associate { it.id to it.flag } }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (t in tabs) FilterChip("${t.flag} ${t.nameRu.ifEmpty { t.name }}".trim(), region == t.id, Lit) { pickRegion = t.id }
                    FilterChip(stringResource(R.string.schedule_all_countries), region == StationPicker.ALL, Sand) { pickRegion = StationPicker.ALL }
                }
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    label = { Text(stringResource(R.string.schedule_search)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                        focusedBorderColor = Lit, unfocusedBorderColor = Line,
                        focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                )
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (sections.isEmpty()) {
                        item { Text(stringResource(R.string.schedule_nothing_found), color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp)) }
                    }
                    for (sec in sections) {
                        val key = "${sec.kind}-${sec.genreId}"
                        item(key = "h-$key") {
                            val title = when (sec.kind) {
                                StationPicker.Kind.FAVORITES -> stringResource(R.string.schedule_favorites)
                                StationPicker.Kind.GENRE -> genreName[sec.genreId].orEmpty().uppercase()
                                StationPicker.Kind.OTHER -> stringResource(R.string.schedule_other)
                                StationPicker.Kind.RESULTS -> stringResource(R.string.schedule_found, sec.stations.size)
                            }
                            Text(title, color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                        items(sec.stations, key = { "$key-${it.id}" }) { st ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2)
                                    .clickable { station = st; mode = "form" }.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val flag = if (region == StationPicker.ALL) flagOf[st.region].orEmpty() else ""
                                Text("$flag ${st.name}".trim(), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(st.frequency, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            "form" -> {
                val ctx = LocalContext.current
                val st = station
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Label(stringResource(R.string.schedule_label_station))
                    Field(st?.name ?: stringResource(R.string.schedule_pick)) { mode = "pick" }
                    Spacer(Modifier.height(16.dp))

                    Label(stringResource(R.string.schedule_label_start))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            Field(SimpleDateFormat("EEE d MMM", Locale("ru")).format(Date(startMs))) {
                                val c = Calendar.getInstance().apply { timeInMillis = startMs }
                                DatePickerDialog(ctx, { _, y, m, d ->
                                    startMs = Calendar.getInstance().apply { timeInMillis = startMs; set(y, m, d) }.timeInMillis
                                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            Field(SimpleDateFormat("HH:mm", Locale.US).format(Date(startMs))) {
                                val c = Calendar.getInstance().apply { timeInMillis = startMs }
                                TimePickerDialog(ctx, { _, h, mi ->
                                    startMs = Calendar.getInstance().apply {
                                        timeInMillis = startMs; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi)
                                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                                    }.timeInMillis
                                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    Label(stringResource(R.string.schedule_label_duration))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (d in DURATIONS) FilterChip("$d", duration == d, Lit) { duration = d }
                    }
                    Spacer(Modifier.height(16.dp))

                    Label(stringResource(R.string.schedule_label_repeat))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((name, v) in REPEATS.take(2)) FilterChip(stringResource(name), repeat == v, Sand) { repeat = v }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((name, v) in REPEATS.drop(2)) FilterChip(stringResource(name), repeat == v, Sand) { repeat = v }
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    val kbps = st?.streams?.maxOfOrNull { it.bitrate ?: 0 }?.takeIf { it > 0 } ?: 128
                    val mb = kbps * 60L * duration / 8 / 1000
                    val past = repeat == Repeat.NONE && startMs + duration * 60_000L < System.currentTimeMillis()
                    Text(
                        stringResource(R.string.schedule_size_note, mb),
                        color = Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                    )
                    if (past) Text(stringResource(R.string.schedule_past), color = ErrorRed, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(16.dp))
                    val ok = st != null && !past
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ok) Lit else Dim)
                            .clickable(enabled = ok) {
                                val chosen = st ?: return@clickable
                                val plan = RecPlan(
                                    id = editingId ?: ("p" + System.currentTimeMillis()),
                                    stationId = chosen.id, stationName = chosen.name, genres = chosen.genres,
                                    startMs = startMs, durationMin = duration, repeat = repeat,
                                )
                                if (editingId != null) onUpdate(plan) else onAdd(plan)
                                editingId = null
                                mode = "list"
                            }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.save), color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }
            }
            else -> {
                Box(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp).clip(RoundedCornerShape(12.dp)).background(Lit)
                        .clickable { editingId = null; startMs = defaultStart(); mode = if (station == null) "pick" else "form" }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(R.string.schedule_new), color = Bg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                for (show in running) RunningRow(show, onStopRunning)
                if (plans.isEmpty() && running.isEmpty()) {
                    Text(
                        stringResource(R.string.schedule_empty),
                        color = Muted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(plans, key = { it.id }) { p ->
                            PlanRow(p, onToggle = { onToggle(p) }, onDelete = { onDelete(p) }, onEdit = {
                                // open the form with this plan's values (D-135)
                                editingId = p.id
                                station = catalog.stations.find { it.id == p.stationId } ?: Station(p.stationId, p.stationName, genres = p.genres)
                                startMs = p.nextStart(System.currentTimeMillis()) ?: p.startMs
                                duration = p.durationMin
                                repeat = p.repeat
                                mode = "form"
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanRow(p: RecPlan, onToggle: () -> Unit, onDelete: () -> Unit, onEdit: () -> Unit) {
    val now = System.currentTimeMillis()
    val next = remember(p) { p.nextStart(now) }
    // "через 1 ч 20 мин": a 01:40 start is not mistaken for 13:40 (D-135)
    val until = next?.let { app.smradio.schedule.PlanTime.until(now, it) }?.let { u ->
        if (u.hours > 0) stringResource(R.string.schedule_in_hm, u.hours.toInt(), u.minutes.toInt())
        else stringResource(R.string.schedule_in_m, u.minutes.toInt())
    }
    val sub = listOfNotNull(
        next?.let { fmt(it) },
        until.takeIf { p.enabled },
        stringResource(R.string.minutes, p.durationMin),
        repeatName(p.repeat).takeIf { p.repeat != Repeat.NONE },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clickable(onClick = onEdit).padding(vertical = 10.dp)) {
            Text(p.stationName, color = if (p.enabled) TextMain else Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilterChip(if (p.enabled) stringResource(R.string.on_caps) else stringResource(R.string.off_caps), p.enabled, Lit, onToggle)
        Text("✕", color = Muted, fontSize = 18.sp, modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 16.dp, vertical = 18.dp))
    }
}

/** A scheduled recording that runs now: station, until when, how much so far, and a stop button (D-135). */
@Composable
private fun RunningRow(show: app.smradio.schedule.RunningShow, onStop: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(12.dp))
            .background(Panel2).border(BorderStroke(1.dp, ErrorRed.copy(alpha = 0.6f)), RoundedCornerShape(12.dp)).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(stringResource(R.string.schedule_running) + " · " + show.stationName, color = ErrorRed, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.schedule_running_sub, SimpleDateFormat("HH:mm", Locale.US).format(Date(show.endMs)), (show.bytes / 1_000_000).toInt()),
                color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1,
            )
        }
        FilterChip(stringResource(R.string.schedule_stop), false, ErrorRed, onStop)
        Spacer(Modifier.width(12.dp))
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Field(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel2).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Text(text, color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
