package app.smradio.ui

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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Any country of the world: the drum turns the globe to the country at its arrow, the globe turned by a finger leads
 * the drum to the country in its middle, the search leaves in the drum what is found. [current]: the open country.
 */
@Composable
internal fun GlobeScreen(current: String, landscape: Boolean, onBack: () -> Unit, onPick: (String) -> Unit) {
    val typed = rememberTurnSavedObject("globe.search", TextFieldState.Saver) { TextFieldState() }
    var chosen by rememberTurnSaved("globe.country") { current.takeIf { it in COUNTRY_PLACES } ?: "la" }
    val query = typed.text.toString()
    val found = remember(query) { AllCountries.find(query, AllCountries.byName) }
    val at = found.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
    val drum = remember(found) { LazyListState(DrumMath.firstFor(at, found.size, wraps = false)) }
    val turn = remember { GlobeTurn(COUNTRY_PLACES.getValue(chosen)) }
    val scope = rememberCoroutineScope()
    val lead = remember(found) { GlobeLead(turn, drum, found.map { COUNTRY_PLACES.getValue(it.id) }, scope) { chosen = found[it].id } }
    val keyboard = LocalSoftwareKeyboardController.current
    val pick = { id: String -> keyboard?.hide(); DebugLog.i("UI", "глобус: выбрана страна $id"); onPick(id) }
    RoomForKeyboard()

    val globe: @Composable (Modifier) -> Unit = { m ->
        GlobeView(
            turn, lead.places, COUNTRY_PLACES[chosen].takeIf { found.isNotEmpty() }, lead::hold, lead::turned, lead::leave,
            // the drum is the list for reading aloud
            m.testTag("globe").clearAndSetSemantics {},
        )
    }
    val search: @Composable () -> Unit = { CountrySearch(typed) { keyboard?.hide() } }
    val list: @Composable (Modifier) -> Unit = { m -> CountryDrum(found, at, drum, lead, m) { pick(found[it].id) } }
    val buttons: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlobeButton(stringResource(R.string.back_caps), lit = false, enabled = true, Modifier, onBack)
            GlobeButton(stringResource(R.string.globe_choose), lit = true, enabled = found.isNotEmpty(), Modifier.weight(1f)) { pick(found[at].id) }
        }
    }
    val typing = keyboardOpen()
    val d = LocalDensity.current
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)
    val screen = Modifier.fillMaxSize().background(Bg)
    // on its side everything is a little smaller, as on the other screens
    CompositionLocalProvider(LocalDensity provides if (landscape) Density(d.density * 0.85f, d.fontScale) else d) {
        BoxWithConstraints(
            (if (landscape) screen.windowInsetsPadding(insets) else screen.topInsetUnderClock().windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            val fit = GlobeFit.of(maxHeight.value, typing, landscape)
            val rows = Modifier.heightIn(max = (GlobeFit.ROW * fit.rows).dp)
            val gap = Arrangement.spacedBy(10.dp)
            if (landscape) OnItsSide(fit, search, buttons, { list(rows) }, globe = { globe(Modifier.fillMaxSize()) })
            else Column(Modifier.fillMaxSize(), gap) {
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
        val wide = (limits.maxWidth - between) / 2
        val free = limits.copy(minWidth = wide, maxWidth = wide, minHeight = 0)
        val field = parts[0].measure(free)
        val keys = parts[1].measure(free)
        val rest = if (fit.beside) high else high - field.height - keys.height - 2 * gap
        val rows = parts[2].measure(free.copy(maxHeight = rest.coerceAtLeast(0)))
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

    /** The row at the arrow of the drum. True: it was brought there by the listener. */
    fun atArrow(n: Int): Boolean {
        if (leads) return false
        places.getOrNull(n)?.let { onChosen(n); turn.aim(it) }
        return drum.isScrollInProgress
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
private fun CountryDrum(found: List<AllCountries.Entry>, at: Int, drum: LazyListState, lead: GlobeLead, modifier: Modifier, onPick: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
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
            onValue = { if (lead.atArrow(it)) haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
            // with three rows its middle stays the middle
            modifier = Modifier.fillMaxWidth().requiredHeight(row * DrumMath.VISIBLE),
        ) { n, chosen ->
            val e = found[n]
            Row(
                Modifier.fillMaxSize().padding(start = 46.dp, end = 12.dp),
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
    }
}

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
