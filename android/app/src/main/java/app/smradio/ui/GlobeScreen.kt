package app.smradio.ui

import androidx.compose.ui.res.pluralStringResource
import app.smradio.text.countryName
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.data.Region
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import app.smradio.text.asString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Any country of the world: the drum turns the globe to the country at its arrow, the globe turned by a finger leads
 * the drum to the country in its middle, the search leaves in the drum what is found. [current]: the open country.
 * Above them stand the favourites, [mine]: a press leads to one. The star of the country at the arrow adds it to them
 * or takes it away ([onStar]: the country and whose place it takes); [work] is what is done with the stations.
 */
@Composable
internal fun GlobeScreen(
    current: String, landscape: Boolean, mine: List<Region>, work: CountryWork, onStar: (id: String, instead: String?) -> Unit, onBack: () -> Unit, onPick: (String) -> Unit,
) {
    val typed = rememberTurnSavedObject("globe.search", TextFieldState.Saver) { TextFieldState() }
    var chosen by rememberTurnSaved("globe.country") { current.takeIf { it in COUNTRY_PLACES } ?: "la" }
    val query = typed.text.toString()
    val all = rememberAllCountries()
    val found = remember(query, all) { all.find(query) }
    val at = found.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
    val drum = remember(found) { LazyListState(DrumMath.firstFor(at, found.size, wraps = false)) }
    val turn = remember { GlobeTurn(COUNTRY_PLACES.getValue(chosen)) }
    val scope = rememberCoroutineScope()
    val lead = remember(found) { GlobeLead(turn, drum, found.map { COUNTRY_PLACES.getValue(it.id) }, scope) { chosen = found[it].id } }
    val keyboard = LocalSoftwareKeyboardController.current
    // where a star was refused, why
    var refused by remember { mutableStateOf<UiText?>(null) }
    var replace by rememberTurnSaved("globe.replace") { false }
    var menu by rememberTurnSaved("globe.tools") { false }
    LaunchedEffect(chosen) { refused = null }
    val leave = { work.onClear(); keyboard?.hide(); Unit }
    val pick = { id: String -> leave(); DebugLog.i("UI", "глобус: выбрана страна $id"); onPick(id) }
    val ids = mine.map { it.id }
    val star = { id: String ->
        when {
            id in ids && ids.size == 1 -> refused = CountryTabs.LAST_ONE_HINT
            id !in ids && ids.size >= CountryTabs.MAX -> replace = true
            else -> onStar(id, null)
        }
    }
    val tools = rememberStationTools(ids, work.busy, work.onAdd, work.onImport, start = chosen)
    if (replace) ReplaceDialog(mine, all.name(chosen), onDismiss = { replace = false }) { replace = false; onStar(chosen, it) }
    if (menu) ToolsDialog(ids + (chosen.takeIf { it !in ids && found.isNotEmpty() }?.let(::listOf) ?: emptyList()), work, tools) { menu = false }
    RoomForKeyboard()

    val globe: @Composable (Modifier) -> Unit = { m ->
        GlobeView(
            turn, lead.places, COUNTRY_PLACES[chosen].takeIf { found.isNotEmpty() }, lead::hold, lead::turned, lead::leave,
            // the drum is the list for reading aloud
            m.testTag("globe").clearAndSetSemantics {},
        )
    }
    val favourites: @Composable () -> Unit = {
        RegionTabs(mine, chosen, { id ->
            DebugLog.i("UI", "глобус: к избранной $id")
            val n = found.indexOfFirst { it.id == id }
            // not among the found: the search has done its work
            if (n >= 0) lead.to(n) else { chosen = id; typed.clearText(); COUNTRY_PLACES[id]?.let(turn::aim) }
        }, Modifier.testTag("mine"))
    }
    val search: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Said(refused?.let { it to true } ?: work.said(chosen))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { CountrySearch(typed) { keyboard?.hide() } }
                ToolsButton { keyboard?.hide(); menu = true }
            }
        }
    }
    val list: @Composable (Modifier) -> Unit = { m -> CountryDrum(found, at, drum, lead, ids, m, star) { pick(found[it].id) } }
    val buttons: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlobeButton(stringResource(R.string.back_caps), lit = false, enabled = true, Modifier) { leave(); onBack() }
            GlobeButton(stringResource(R.string.globe_choose), lit = true, enabled = found.isNotEmpty(), Modifier.weight(1f)) { pick(found[at].id) }
        }
    }
    val typing = keyboardOpen()
    val d = LocalDensity.current
    val insets = WindowInsets.navigationBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)
    val screen = Modifier.fillMaxSize().background(Bg)
    // on its side everything is a little smaller, as on the other screens
    CompositionLocalProvider(LocalDensity provides if (landscape) Density(d.density * 0.85f, d.fontScale) else d) {
        BoxWithConstraints(
            (if (landscape) screen.windowInsetsPadding(insets) else screen.topInsetUnderClock().windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            // the favourites hide from the keyboard and on a very low screen
            val fav = !typing && maxHeight >= MINE_NEEDS
            // on its side there is no line of the clock over the screen: it stands over the favourites
            val clock = landscape && maxHeight >= CLOCK_NEEDS
            val fit = GlobeFit.of(maxHeight.value - (if (fav) MINE.value else 0f) - if (clock) CLOCK.value else 0f, typing, landscape)
            val rows = Modifier.heightIn(max = (GlobeFit.ROW * fit.rows).dp)
            val gap = Arrangement.spacedBy(10.dp)
            if (landscape) OnItsSide(fit, { Column(verticalArrangement = gap) { if (clock) HeaderClock(Modifier.align(Alignment.CenterHorizontally)); if (fav) favourites(); search() } }, buttons, { list(rows) }, globe = { globe(Modifier.fillMaxSize()) })
            else Column(Modifier.fillMaxSize(), gap) {
                if (fav) favourites()
                if (fit.globe) globe(Modifier.weight(1f).fillMaxWidth()) else Spacer(Modifier.weight(0.001f))
                search()
                list(if (fit.globe) rows else rows.weight(1f, fill = false))
                buttons()
            }
        }
    }
}

/**
 * The globe at the left, the rest at the right; with [GlobeFit.beside] the drum at the right and no globe. One layout for
 * both: the search must stay the same field, or the keyboard that makes the screen low closes with it.
 */
@Composable
private fun OnItsSide(fit: GlobeFit, search: @Composable () -> Unit, buttons: @Composable () -> Unit, drum: @Composable () -> Unit, globe: @Composable () -> Unit) =
    Layout({ search(); buttons(); drum(); if (fit.globe) globe() }, Modifier.fillMaxSize()) { parts, limits ->
        val gap = 10.dp.roundToPx()
        val between = 14.dp.roundToPx()
        val high = limits.maxHeight
        // while the phone is turned the first frame may have no room at all
        val wide = ((limits.maxWidth - between) / 2).coerceAtLeast(0)
        val free = limits.copy(minWidth = wide, maxWidth = wide, minHeight = 0)
        val field = parts[0].measure(free)
        val keys = parts[1].measure(free)
        val rest = if (fit.beside) high else (high - field.height - keys.height - 2 * gap).coerceAtLeast(0)
        val rows = parts[2].measure(free.copy(maxHeight = rest))
        val ball = parts.getOrNull(3)?.measure(Constraints.fixed(wide, high))
        layout(limits.maxWidth, high) {
            val right = wide + between
            ball?.place(0, 0)
            val x = if (fit.beside) 0 else right
            var y = (high - field.height - keys.height - gap - if (fit.beside) 0 else rows.height + gap) / 2
            field.place(x, y)
            y += field.height + gap
            if (fit.beside) rows.place(right, (high - rows.height) / 2) else { rows.place(x, y); y += rows.height + gap }
            keys.place(x, y)
        }
    }

/** While a finger turns the globe it leads the drum; at other times the drum leads the globe. */
private class GlobeLead(
    private val turn: GlobeTurn, private val drum: LazyListState, val places: List<Place>, private val scope: CoroutineScope, private val onChosen: (Int) -> Unit,
) {
    private var held = false
    private var goal = -1
    private var way: Job? = null
    /** the drum goes where the globe leads it: the rows that pass by are not a choice */
    private val leads get() = held || way?.isActive == true

    fun hold() { held = true; goal = -1 }

    fun turned() {
        val n = GlobeMath.nearest(places, turn.lon, turn.lat)
        if (n < 0 || n == goal) return
        goal = n
        onChosen(n)
        go(n)
    }

    fun leave() {
        held = false
        places.getOrNull(goal)?.let(turn::aim)
    }

    /** The row at the arrow of the drum. */
    fun atArrow(n: Int) {
        if (leads) return
        places.getOrNull(n)?.let { onChosen(n); turn.aim(it) }
    }

    /** To a country from far away: the rows that pass by are not looked at. */
    fun to(n: Int) {
        held = false
        goal = n
        onChosen(n)
        turn.aim(places[n])
        go(n)
    }

    /** A press on a row beside brings it to the arrow; the globe follows the rows that pass. */
    fun bring(n: Int) { scope.launch { drum.animateScrollToItem(n) } }

    private fun go(n: Int) {
        val before = way
        way = scope.launch {
            before?.cancel()
            drum.animateScrollToItem(n)
        }.also { job ->
            // a finger on the drum stops it half way: the row it stopped at is the choice
            job.invokeOnCompletion { why -> if (why != null && way === job && !held) scope.launch { atArrow(drum.firstVisibleItemIndex) } }
        }
    }
}

/** The countries on the drum of the schedule, the chosen one at the arrow. */
@Composable
private fun CountryDrum(found: List<AllCountries.Entry>, at: Int, drum: LazyListState, lead: GlobeLead, mine: List<String>, modifier: Modifier, onStar: (String) -> Unit, onPick: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val row = GlobeFit.ROW.dp
    val round = Brush.verticalGradient(0f to Color.Black, 0.3f to lerp(Bg, Lit, 0.07f), 0.5f to lerp(Bg, Lit, 0.16f), 0.7f to lerp(Bg, Lit, 0.07f), 1f to Color.Black)
    Box(modifier.fillMaxWidth().height(row * DrumMath.VISIBLE).clip(shape).background(round).border(BorderStroke(1.dp, Line), shape), contentAlignment = Alignment.Center) {
        if (found.isEmpty()) {
            Text(stringResource(R.string.path_not_found), color = Muted, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
            return@Box
        }
        Spacer(Modifier.fillMaxWidth().height(row).drawBehind { arrow() })
        Drum(
            found.size, at, row, wraps = false, state = drum, onRow = { if (it == at) onPick(it) else lead.bring(it) }, eye = 40f, look = { DrumMath.look(it, fade = 0.34f, shrink = 0f) },
            onValue = lead::atArrow,
            // with three rows its middle stays the middle
            modifier = Modifier.fillMaxWidth().requiredHeight(row * DrumMath.VISIBLE),
        ) { n, chosen ->
            val e = found[n]
            Row(
                Modifier.fillMaxSize().padding(start = 46.dp, end = STAR),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val size = LocalTextStyle.current.copy(fontSize = 19.sp)
                Box(Modifier.width(36.dp).clearAndSetSemantics {}) {
                    if (e.id == "la") CaliforniaFlag() else Text(e.flag, style = size, maxLines = 1, softWrap = false)
                }
                Text(
                    e.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (chosen) Lit else lerp(Muted, TextMain, 0.5f),
                    style = if (chosen) size.copy(fontWeight = FontWeight.Bold, shadow = Shadow(Lit.copy(alpha = 0.55f), Offset.Zero, 18f)) else size,
                )
            }
        }
        CountryStar(found[at].id in mine, Modifier.align(Alignment.CenterEnd).size(STAR, row)) { onStar(found[at].id) }
    }
}

/** The star of the country at the arrow. */
@Composable
private fun CountryStar(on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val say = stringResource(if (on) R.string.countries_star_remove else R.string.countries_star_add)
    Box(modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = say }, contentAlignment = Alignment.Center) {
        Text(if (on) "★" else "☆", color = Sand, fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics {})
    }
}

/** What is known of the stations of the countries and what can be done with them. */
internal class CountryWork(
    /** when the stations of a country came and how many */
    val info: Map<String, Pair<Long, Int>>,
    val state: Map<String, CountrySyncState>,
    /** how the work asked for goes or what came of it; true: an error */
    val msg: Pair<UiText, Boolean>?,
    val busy: Boolean,
    val onUpdate: (List<String>) -> Unit,
    val onAdd: (code: String, name: String, url: String, genre: String, freq: String) -> Unit,
    val onImport: (code: String, uri: Uri) -> Unit,
    val onClear: () -> Unit,
) {
    /** what the screen says now that [chosen] is at the arrow */
    fun said(chosen: String): Pair<UiText, Boolean>? = msg ?: state[chosen]?.let { s ->
        if (s.busy) UiText.res(R.string.countries_updating) to false else s.error?.let { it to true }
    }
}

@Composable
private fun Said(what: Pair<UiText, Boolean>?) {
    val (text, error) = what ?: return
    Text(
        text.asString(), color = if (error) ErrorRed else Lit, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Three dots beside the search. */
@Composable
private fun ToolsButton(onClick: () -> Unit) {
    val say = stringResource(R.string.countries_tools)
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.size(50.dp).clip(shape).border(BorderStroke(1.dp, Line), shape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = say }.drawBehind {
            val dot = 4.dp.toPx()
            for (i in -1..1) drawRect(Sand, Offset(center.x - dot / 2 + i * dot * 1.75f, center.y - dot / 2), Size(dot, dot))
        },
    )
}

/** What is done with the stations; under "update" how many [ids] have and since when. */
@Composable
private fun ToolsDialog(ids: List<String>, work: CountryWork, tools: StationTools, onClose: () -> Unit) {
    val style = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    fun act(what: () -> Unit) { onClose(); if (!work.busy) { work.onClear(); what() } }
    RetroDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.countries_tools_title), color = TextMain, fontSize = 18.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val color = if (work.busy) Muted else Sand
                MenuAction(stringResource(R.string.countries_tools_update), color, style) { act { work.onUpdate(ids) } }
                for (id in ids) {
                    val i = work.info[id]
                    val s = work.state[id]
                    val known = when {
                        id == "la" -> stringResource(R.string.countries_la_sub)
                        s?.busy == true -> stringResource(R.string.countries_updating)
                        s?.error != null -> s.error.asString()
                        i != null -> pluralStringResource(R.plurals.stations_count, i.second, i.second) + " · " + ago(i.first)
                        else -> stringResource(R.string.countries_not_loaded)
                    }
                    Text(
                        stringResource(R.string.countries_said, countryName(id), known), color = if (s?.error != null) ErrorRed else Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                MenuAction(stringResource(R.string.countries_tools_add), color, style) { act(tools.add) }
                MenuAction(stringResource(R.string.countries_tools_import), color, style) { act(tools.import) }
            }
        },
        confirmButton = {},
        dismissButton = { DialogCancel(onClose) },
    )
}

/** room at the right end of a row for the star */
private val STAR = 56.dp
/** the row of the favourites with the gap under it */
private val MINE = 54.dp
/** the clock with the gap under it, and the least height with room for it, the search and the buttons */
private val CLOCK = HEADER_CLOCK_HEIGHT + 10.dp
private val CLOCK_NEEDS = 150.dp
/** a lower screen shows them no more: the globe, the drum and the buttons need it */
private val MINE_NEEDS = 300.dp

/** The two lines of the window of the drum and the arrow at its left. */
private fun DrawScope.arrow() {
    for (y in listOf(0f, size.height)) drawLine(Lit.copy(alpha = 0.33f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    val h = 12.dp.toPx()
    val w = 19.dp.toPx()
    val c = size.height / 2
    drawCircle(Brush.radialGradient(listOf(Sand.copy(alpha = 0.4f), Color.Transparent), Offset(w / 3, c), 22.dp.toPx()), 22.dp.toPx(), Offset(w / 3, c))
    drawPath(Path().apply { moveTo(0f, c - h); lineTo(w, c); lineTo(0f, c + h); close() }, Sand)
}

@Composable
private fun CountrySearch(typed: TextFieldState, onDone: () -> Unit) {
    val hint = stringResource(R.string.path_search)
    val shape = RoundedCornerShape(12.dp)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        typed, Modifier.fillMaxWidth().semantics { contentDescription = hint },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = LocalTextStyle.current.copy(color = TextMain, fontSize = 16.sp),
        cursorBrush = SolidColor(Lit),
        interactionSource = source,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        onKeyboardAction = { onDone() },
        decorator = { field ->
            Row(
                Modifier.fillMaxWidth().clip(shape).background(Panel2).border(BorderStroke(1.dp, if (focused) Lit else Line), shape).heightIn(min = 50.dp).padding(start = 16.dp, end = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (typed.text.isEmpty()) Text(hint, color = Muted, fontSize = 16.sp, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
                    field()
                }
                GlyphIcon(Glyph.LENS, 24.dp, Lit, name = null)
            }
        },
    )
}

@Composable
private fun GlobeButton(text: String, lit: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val edge = when { !enabled -> Line; lit -> Lit; else -> Sand }
    Box(
        modifier.clip(shape).background(if (lit && enabled) Lit else Color.Transparent).border(BorderStroke(1.dp, edge), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = when { !enabled -> Muted; lit -> Bg; else -> Sand }, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
    }
}
