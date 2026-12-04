package app.smradio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.COUNTRIES
import app.smradio.data.DEFAULT_GENRES
import app.smradio.data.flagOf
import app.smradio.text.UiText
import app.smradio.text.asString
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private data class Entry(val id: String, val flag: String, val name: String)

private val ENTRIES: List<Entry> =
    listOf(Entry("la", "🇺🇸", "Лос-Анджелес (подборка)")) +
        COUNTRIES.map { Entry(it.code.lowercase(), flagOf(it.code), it.nameRu) }

@Composable
private fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> stringResource(R.string.countries_ago_now)
        min < 60 -> stringResource(R.string.countries_ago_min, min)
        min < 48 * 60 -> stringResource(R.string.countries_ago_hours, min / 60)
        else -> stringResource(R.string.countries_ago_days, min / (24 * 60))
    }
}

/**
 * Pick up to 3 countries: they become the tabs of the main screen. Each country's stations come from the
 * Radio Browser database and are refreshed by hand here and automatically once a day.
 */
@Composable
fun CountriesScreen(
    selected: List<String>,
    info: Map<String, Pair<Long, Int>>,
    state: Map<String, CountrySyncState>,
    landscape: Boolean,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    onSync: (String) -> Unit,
    onSyncAll: () -> Unit,
    userMsg: Pair<UiText, Boolean>?,
    userBusy: Boolean,
    onAddStation: (code: String, name: String, url: String, genre: String, freq: String) -> Unit,
    onImport: (code: String, uri: android.net.Uri) -> Unit,
    onClearMsg: () -> Unit,
) {
    // a refused tap gets a short explanation above the row (testers did not understand the silent limit)
    var hint by remember { mutableStateOf<Pair<String, UiText>?>(null) } // row id, text
    LaunchedEffect(hint) { if (hint != null) { delay(3_500); hint = null } }
    val tap: (Entry) -> Unit = { e ->
        when (CountryTabs.toggle(selected, e.id)) {
            CountryTabs.Toggle.TooMany -> hint = e.id to CountryTabs.tooManyHint(e.name)
            CountryTabs.Toggle.LastOne -> hint = e.id to CountryTabs.LAST_ONE_HINT
            is CountryTabs.Toggle.Changed -> { hint = null; onToggle(e.id) }
        }
    }
    var showAdd by remember { mutableStateOf(false) }
    var pickForImport by remember { mutableStateOf(false) }
    var importCode by remember { mutableStateOf<String?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val code = importCode
        if (uri != null && code != null) onImport(code, uri)
        importCode = null
    }
    if (pickForImport) {
        CountryPickDialog(stringResource(R.string.countries_import_pick), selected, { pickForImport = false }) { code ->
            pickForImport = false
            importCode = code
            filePicker.launch(arrayOf("*/*"))
        }
    }
    if (showAdd) {
        AddStationDialog(selected, userBusy, onDismiss = { showAdd = false }) { code, name, url, genre, freq ->
            showAdd = false
            onAddStation(code, name, url, genre, freq)
        }
    }
    val chosen = selected.mapNotNull { id -> ENTRIES.find { it.id == id } }
    val others = ENTRIES.filter { it.id !in selected }
    // the list scrolls under a translucent header; once it moves, the long explanation folds away and the buttons
    // move up (scrolling back to the top unfolds it again)
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    var headerPx by remember { mutableIntStateOf(0) }
    val headerDp = with(LocalDensity.current) { headerPx.toDp() }
    // The hint bubble is drawn inside this screen's own area (not in a popup window), so in landscape it can
    // never reach the player panel on the right. Row positions are kept here to place it above the tapped row.
    val rowBounds = remember { mutableMapOf<String, Pair<Float, Int>>() } // row id -> top in root, height
    var screenTop by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) hint = null }
    Box(Modifier.fillMaxSize().background(Bg).onGloballyPositioned { screenTop = it.positionInRoot().y }) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = headerDp + 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { Text(stringResource(R.string.countries_chosen, chosen.size), color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            items(chosen, key = { "c-" + it.id }) { e ->
                val st = state[e.id]
                val i = info[e.id]
                val sub = when {
                    e.id == "la" -> stringResource(R.string.countries_la_sub)
                    st?.busy == true -> stringResource(R.string.countries_updating)
                    st?.error != null -> st.error.asString()
                    i != null -> stringResource(R.string.countries_info, i.second, ago(i.first))
                    else -> stringResource(R.string.countries_not_loaded)
                }
                Row(
                    Modifier.fillMaxWidth().onGloballyPositioned { rowBounds[e.id] = it.positionInRoot().y to it.size.height }.clip(RoundedCornerShape(12.dp)).background(Panel2).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).clickable { tap(e) }.padding(vertical = 10.dp)) {
                        Text("✓ ${e.flag} ${e.name}", color = Lit, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, color = if (st?.error != null) ErrorRed else Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.id != "la") {
                        FilterChip(if (st?.busy == true) "…" else stringResource(R.string.countries_update), false, Sand) { if (st?.busy != true) onSync(e.id) }
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(end = 8.dp))
                    }
                }
            }
            item { Text(stringResource(R.string.countries_all), color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)) }
            items(others, key = { "o-" + it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().onGloballyPositioned { rowBounds[e.id] = it.positionInRoot().y to it.size.height }.clip(RoundedCornerShape(12.dp)).background(Panel)
                        .clickable { tap(e) }.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${e.flag} ${e.name}", color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (selected.size >= 3) "" else "＋", color = Lit, fontSize = 18.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(HeaderGlass).onSizeChanged { headerPx = it.height }) {
            if (!landscape) {
                Text(
                    stringResource(R.string.back_caps), color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier
                        .topInset()
                        .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.countries_title), color = TextMain, fontSize = if (landscape) 22.sp else 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                FilterChip(stringResource(R.string.countries_update_all), false, Sand, onSyncAll)
            }
            Text(
                stringResource(R.string.countries_intro),
                color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
            AnimatedVisibility(visible = !scrolled) {
                Text(
                    stringResource(R.string.countries_intro_more),
                    color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(stringResource(R.string.countries_add_station), false, Lit) { if (!userBusy) { onClearMsg(); showAdd = true } }
                FilterChip(stringResource(R.string.countries_import_file), false, Sand) { if (!userBusy) { onClearMsg(); pickForImport = true } }
            }
            userMsg?.let { (text, isErr) ->
                Text(
                    text.asString(), color = if (isErr) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            // a dark gap under the buttons, so they do not end exactly at the edge of the header
            Spacer(Modifier.height(6.dp))
        }
        hint?.let { (id, text) ->
            rowBounds[id]?.let { (top, height) -> HintBubble(text.asString(), rowTop = top - screenTop, rowHeight = height) { hint = null } }
        }
    }
}

/** Header over the scrolling list: dark bottle glass, the rows below only show as shadows (0.7 mixed green text). */
private val HeaderGlass get() = Bg.copy(alpha = 0.92f)

/**
 * A short bubble just above the tapped row (below it when there is no room above), so the finger does not cover
 * it. It is as wide as the list at most and wraps to more lines; [rowTop] is relative to this screen.
 */
@Composable
private fun HintBubble(text: String, rowTop: Float, rowHeight: Int, onDismiss: () -> Unit) {
    val gap = with(LocalDensity.current) { 6.dp.toPx() }
    var bubbleHeight by remember { mutableIntStateOf(0) }
    val above = rowTop - bubbleHeight - gap
    val y = if (above >= 0f) above else rowTop + rowHeight + gap
    Box(
        Modifier.fillMaxWidth().offset { IntOffset(0, y.roundToInt()) }.padding(horizontal = 12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Text(
            text, color = Bg, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier
                .onSizeChanged { bubbleHeight = it.height }
                .clip(RoundedCornerShape(10.dp))
                .background(Sand)
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Country list in a dialog: the chosen countries first, then all. */
@Composable
private fun CountryPickDialog(title: String, selected: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val first = selected.mapNotNull { id -> ENTRIES.find { it.id == id } }
    val list = first + ENTRIES.filter { it.id !in selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(title, color = TextMain, fontSize = 16.sp) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list, key = { it.id }) { e ->
                    Text(
                        "${e.flag} ${e.name}", color = if (e.id in selected) Lit else TextMain, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(e.id) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDismiss).padding(12.dp)) },
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
    focusedBorderColor = Lit, unfocusedBorderColor = Line,
    focusedLabelColor = Lit, unfocusedLabelColor = Muted, cursorColor = Lit,
)

/** Manual form: country, name, stream address, genre, optional frequency; the address is checked before saving. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddStationDialog(
    selected: List<String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (code: String, name: String, url: String, genre: String, freq: String) -> Unit,
) {
    var code by remember { mutableStateOf(selected.firstOrNull { it != "la" } ?: "la") }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var freq by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("eclectic") }
    var pickCountry by remember { mutableStateOf(false) }
    if (pickCountry) CountryPickDialog(stringResource(R.string.station_country_pick), selected, { pickCountry = false }) { code = it; pickCountry = false }
    val ent = ENTRIES.find { it.id == code }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(stringResource(R.string.station_new_title), color = TextMain, fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.station_country, ent?.flag.orEmpty(), ent?.name ?: code), color = Lit, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel2).clickable { pickCountry = true }.padding(14.dp),
                )
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.station_name)) }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.station_url)) }, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(freq, { freq = it }, label = { Text(stringResource(R.string.station_freq)) }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.station_genre), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                val genres = DEFAULT_GENRES
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    genres.forEach { g -> FilterChip(g.nameRu, genre == g.id, Lit) { genre = g.id } }
                }
                Spacer(Modifier.height(2.dp))
                Text(stringResource(R.string.station_save_note), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        },
        confirmButton = {
            Text(
                if (busy) "…" else stringResource(R.string.save), color = Lit, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(enabled = !busy) { onSave(code, name, url, genre, freq) }.padding(12.dp),
            )
        },
        dismissButton = { Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDismiss).padding(12.dp)) },
    )
}
