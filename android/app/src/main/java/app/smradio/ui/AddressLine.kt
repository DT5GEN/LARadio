package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.smradio.R
import app.smradio.data.Catalog
import app.smradio.data.Region
import app.smradio.debug.DebugLog

/** The way to the open screen: the radio (home), then [crumbs]. Every part is pressed and leads there. */
internal class ScreenPath(val onHome: () -> Unit, val crumbs: List<Crumb>, val choice: TitleChoice? = null)

/** The last part, the title, may be changed in place too: [menu] is the list under it. */
internal class TitleChoice(val open: Boolean, val onOpen: () -> Unit, val menu: @Composable () -> Unit)

/** null: the screen has no address (the lyrics, the screens over the car one), its top line has "back". */
internal val LocalScreenPath = compositionLocalOf<ScreenPath?> { null }

/** A part of the way. */
internal sealed interface Crumb {
    class Screen(val name: String, val onClick: () -> Unit) : Crumb

    /** The country of the stations; [menu] is the list of countries under it. */
    class Country(val region: Region, val name: String, val guest: Boolean, val open: Boolean, val onOpen: () -> Unit, val menu: @Composable () -> Unit) : Crumb
}

/** How the address line gives way on a narrow screen, in pixels. */
internal object PathFit {
    /** [short]: the country is only its flag; [size]: the index of the title size; [hidden]: how many crumbs from the beginning are left out. */
    data class Fit(val short: Boolean, val size: Int, val hidden: Int, val titleRoom: Int, val endBelow: Boolean = false)

    /**
     * [start]: the radio; [crumbs]: the widths of the parts with the marks before them; [short]: the width of the last
     * one as a flag, null: it cannot be shorter; [titles] from the biggest size to the smallest; [end]: what stands at the right;
     * [tail]: what of the title is never cut, the mark of its list.
     */
    fun fit(width: Int, start: Int, crumbs: List<Int>, short: Int?, titles: List<Int>, end: Int, tail: Int = 0): Fit {
        val small = titles.lastIndex
        fun parts(short: Int?, hidden: Int = 0) = (if (short == null) crumbs else crumbs.dropLast(1) + short).drop(hidden).sum()
        for (below in if (end > 0) listOf(false, true) else listOf(false)) {
            val room = width - start - if (below) 0 else end
            if (titles[0] <= room - parts(null)) return Fit(false, 0, 0, room - parts(null), below)
            val left = room - parts(short)
            val size = titles.indexOfFirst { it <= left }
            if (size >= 0) return Fit(short != null, size, 0, left, below)
        }
        val room = width - start
        for (hidden in 1 until crumbs.size + if (short == null) 1 else 0) {
            val left = room - parts(short, hidden)
            val size = titles.indexOfFirst { it <= left }
            if (size >= 0) return Fit(short != null, size, hidden, left, end > 0)
        }
        val most = if (short == null) crumbs.size else (crumbs.size - 1).coerceAtLeast(0)
        val hidden = if (room - parts(short, most) < tail) crumbs.size else most
        return Fit(short != null, small, hidden, (room - parts(short, hidden)).coerceAtLeast(0), end > 0)
    }

    /**
     * Where the line stands in portrait: under the clock, and its letters under the camera; the free edge of the line, [slack],
     * may be beside it. The same on every screen, so the line does not jump when they change.
     */
    fun top(statusBar: Int, clock: Int, camera: Int, slack: Int): Int = maxOf(statusBar, clock, camera - slack)
}

/** `[radio] › SETTINGS › Countries`: the address of the screen, [title] is its last part (empty: the country is the last one). */
@Composable
internal fun AddressLine(path: ScreenPath, title: String, color: Color, modifier: Modifier = Modifier, within: Crumb.Screen? = null, end: (@Composable () -> Unit)? = null) {
    val crumbs = path.crumbs + listOfNotNull(within)
    val choice = path.choice
    val measurer = rememberTextMeasurer()
    val font = LocalTextStyle.current
    val small = font.merge(CRUMB)
    val clock = LocalClockPlace.current
    val landscape = isLandscape()
    val d = LocalDensity.current
    val cameraBottom = maxOf(WindowInsets.displayCutout.getTop(d), cameraRects().maxOfOrNull { it.bottom } ?: 0)
    val statusBar = WindowInsets.statusBars.getTop(d)
    SubcomposeLayout(modifier.fillMaxWidth()) { limits ->
        val free = Constraints(maxWidth = limits.maxWidth)
        fun wide(text: String, style: TextStyle) = measurer.measure(text, style, maxLines = 1, softWrap = false, density = this).size.width
        val mark = wide(MARK, small) + 2 * MARK_PAD.roundToPx()
        fun country(c: Crumb.Country, short: Boolean) =
            mark + 2 * CRUMB_PAD.roundToPx() + (if (c.region.id == "la") LA_FLAG.roundToPx() else wide(c.region.flag, small)) + FLAG_GAP.roundToPx() + wide(countryName(c, short), small)
        val tail = wide("▾", small.merge(CHOICE)) + (CHOICE_GAP + CRUMB_PAD).roundToPx()
        val home = subcompose("home") { HomePart(path.onHome) }.map { it.measure(free) }
        val startW = SIDE.roundToPx() + home.maxOf { it.width }
        val right = if (end == null) emptyList() else {
            subcompose("end") { Box(Modifier.heightIn(min = LINE).padding(start = MARK_PAD, end = SIDE_END), contentAlignment = Alignment.Center) { end() } }.map { it.measure(free) }
        }
        val last = crumbs.lastOrNull()
        val fit = PathFit.fit(
            width = limits.maxWidth, start = startW,
            crumbs = crumbs.map { if (it is Crumb.Country) country(it, short = false) else mark + 2 * CRUMB_PAD.roundToPx() + wide((it as Crumb.Screen).name.uppercase(), small) },
            short = (last as? Crumb.Country)?.let { country(it, short = true) },
            titles = TITLES.map { if (title.isEmpty()) 0 else mark + CRUMB_PAD.roundToPx() + wide(title, font.title(it)) + if (choice == null) 0 else tail },
            end = right.maxOfOrNull { it.width } ?: 0, tail = if (choice == null || title.isEmpty()) 0 else mark + CRUMB_PAD.roundToPx() + tail,
        )
        val top = if (landscape) 0 else PathFit.top(statusBar, clock.box?.bottom ?: 0, cameraBottom, SLACK.roundToPx())
        var x = startW
        val parts = crumbs.drop(fit.hidden).mapIndexed { i, c ->
            val placed = subcompose("part $i") { CrumbPart(c, small, fit.short) }.map { it.measure(free) }
            (x to placed).also { x += placed.maxOf { p -> p.width } }
        }
        val name = if (title.isEmpty()) emptyList() else subcompose("title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(small)
                val name: @Composable (Modifier) -> Unit = { Text(title, color = color, style = font.title(TITLES[fit.size]), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = it) }
                if (choice == null) name(Modifier.padding(start = CRUMB_PAD)) else ChosenTitle(title, color, small, choice, name)
            }
        }.map { it.measure(Constraints(maxWidth = fit.titleRoom)) }
        val line = maxOf(LINE.roundToPx(), (home + parts.flatMap { it.second } + name + right).maxOf { it.height })
        val under = if (fit.endBelow) right.maxOf { it.height } else 0
        layout(limits.maxWidth, top + line + under) {
            fun y(h: Int) = top + (line - h) / 2
            home.forEach { it.placeRelative(SIDE.roundToPx(), y(it.height)) }
            for ((at, part) in parts) part.forEach { it.placeRelative(at, y(it.height)) }
            name.forEach { it.placeRelative(x, y(it.height)) }
            right.forEach { it.placeRelative(limits.maxWidth - it.width, if (fit.endBelow) top + line else y(it.height)) }
        }
    }
}

@Composable
private fun HomePart(onHome: () -> Unit) {
    val say = stringResource(R.string.path_home)
    Box(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = say, onClick = onHome).size(48.dp)
            .clearAndSetSemantics { contentDescription = say; role = Role.Button; onClick(say) { onHome(); true } },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(Glyph.RADIO, 24.dp, Sand, name = null) }
}

@Composable
private fun Mark(style: TextStyle) = Text(MARK, color = Muted, style = style, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = MARK_PAD).clearAndSetSemantics {})

@Composable
private fun CrumbPart(crumb: Crumb, style: TextStyle, short: Boolean) = Row(verticalAlignment = Alignment.CenterVertically) {
    Mark(style)
    when (crumb) {
        is Crumb.Screen -> Box(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = crumb.onClick).heightIn(min = LINE).padding(horizontal = CRUMB_PAD), contentAlignment = Alignment.Center,
        ) { Text(crumb.name.uppercase(), color = Sand, style = style, maxLines = 1, softWrap = false) }
        is Crumb.Country -> {
            val say = stringResource(if (crumb.guest) R.string.path_country_guest_say else R.string.path_country_say, crumb.name)
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).tapOrHold(onHold = crumb.onOpen, holdLabel = R.string.path_list, onTap = crumb.onOpen).heightIn(min = LINE)
                        .clearAndSetSemantics { contentDescription = say; role = Role.Button; onClick(say) { crumb.onOpen(); true } }
                        .padding(horizontal = CRUMB_PAD),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Flag(crumb.region, style)
                    Text(countryName(crumb, short), color = if (crumb.open) Lit else Sand, style = style, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = FLAG_GAP))
                }
                crumb.menu()
            }
        }
    }
}

private fun countryName(c: Crumb.Country, short: Boolean): String = (if (short) "" else c.name + " ") + mark(c.open)

/** of a part with a list under it */
private fun mark(open: Boolean) = if (open) "▴" else "▾"

/** The title with the list under it: pressed and held as the country; its [name] is cut on a narrow screen, the mark never. */
@Composable
private fun ChosenTitle(title: String, color: Color, style: TextStyle, choice: TitleChoice, name: @Composable (Modifier) -> Unit) = Box {
    val say = stringResource(R.string.path_genre_say, title)
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).tapOrHold(onHold = choice.onOpen, holdLabel = R.string.path_genres, onTap = choice.onOpen).heightIn(min = LINE)
            .semantics { contentDescription = say; role = Role.Button }.padding(horizontal = CRUMB_PAD),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        name(Modifier.weight(1f, fill = false).clearAndSetSemantics { text = AnnotatedString(title) })
        Text(mark(choice.open), color = color, style = style.merge(CHOICE), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = CHOICE_GAP))
    }
    choice.menu()
}

/** as on the tabs of the home screen */
@Composable
private fun nameOf(r: Region): String = if (r.id == "la") T.LOS_ANGELES else r.nameRu.ifEmpty { r.name }

@Composable
private fun Flag(region: Region, style: TextStyle) {
    if (region.id == "la") CaliforniaFlag() else Text(region.flag, style = style, maxLines = 1, softWrap = false)
}

/** A line of the list of countries. */
internal data class CountryRow(val region: Region, val hasGenre: Boolean, val chosen: Boolean, val guest: Boolean) {
    companion object {
        /** The countries of the listener in their order, then the guest. */
        fun of(catalog: Catalog, view: RegionView, genre: String?): List<CountryRow> = (view.tabs + listOfNotNull(view.guest)).map { r ->
            CountryRow(r, hasGenre = genre != null && catalog.hasGenre(r.id, genre), chosen = r.id == view.regionId, guest = r == view.guest)
        }
    }
}

/**
 * The address of the stations: the country with its list. [onCountry]: a country is chosen, one of the listener's or a
 * guest; [onAdd]: the guest joins the three in the place of the second one (null: there is room); [onGenre]: another genre
 * of the same country takes the place of the open one.
 */
@Composable
internal fun rememberCountryPath(catalog: Catalog, view: RegionView, genre: String?, onHome: () -> Unit, onCountry: (String) -> Unit, onAdd: (String, String?) -> Unit, onGenre: (String) -> Unit = {}): ScreenPath {
    var list by rememberTurnSaved("path.list") { false }
    var genres by rememberTurnSaved("path.genres") { false }
    var all by rememberTurnSaved("path.all") { false }
    var replace by rememberTurnSaved("path.replace") { false }
    val current = view.current ?: return ScreenPath(onHome, emptyList())
    if (all) AllCountriesDialog(view.tabs.map { it.id }, onDismiss = { all = false }) { all = false; onCountry(it) }
    val guest = view.guest
    if (replace && guest != null) ReplaceDialog(view.tabs, nameOf(guest), onDismiss = { replace = false }) { replace = false; onAdd(guest.id, it) }
    val genreName = catalog.genres.find { it.id == genre }?.nameRu?.lowercase()
    val open = { list = true; DebugLog.i("UI", "адрес: список стран") }
    return ScreenPath(
        onHome,
        listOf(
            Crumb.Country(current, nameOf(current), guest != null, list, open) {
                if (list) CountryMenu(
                    CountryRow.of(catalog, view, genre), genreName, onDismiss = { list = false },
                    onPick = { list = false; if (it != view.regionId) onCountry(it) },
                    onAdd = { list = false; if (view.tabs.size < CountryTabs.MAX) onAdd(guest!!.id, null) else replace = true },
                    onOther = { list = false; all = true },
                )
            },
        ),
        choice = if (genre == null) null else TitleChoice(genres, { genres = true; DebugLog.i("UI", "адрес: список жанров") }) {
            if (genres) GenreMenu(view.catalog, genre, onDismiss = { genres = false }) { genres = false; if (it != genre) onGenre(it) }
        },
    )
}

/** The genres of the country as on the home screen, and how many stations each has. */
@Composable
private fun GenreMenu(catalog: Catalog, chosen: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val rows = catalog.genres.sortedBy { it.order }
    val at = with(LocalDensity.current) { (MENU_ROW * (rows.indexOfFirst { it.id == chosen } - 2)).roundToPx().coerceAtLeast(0) }
    MenuWindow(onDismiss, rememberScrollState(at)) { style ->
        for (g in rows) {
            val on = g.id == chosen
            MenuRow(on, { onPick(g.id) }) {
                Text(g.nameRu, color = if (on) Bg else TextMain, style = style, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text("${catalog.stations.count { g.id in it.genres }}", color = if (on) Bg else Muted, style = style, maxLines = 1, modifier = Modifier.padding(start = 20.dp))
            }
        }
    }
}

/** The list under a part of the line; longer than the screen it scrolls. */
@Composable
private fun MenuWindow(onDismiss: () -> Unit, scroll: ScrollState = rememberScrollState(), rows: @Composable (TextStyle) -> Unit) {
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    Popup(popupPositionProvider = Under(gap), onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(14.dp)
        val style = LocalTextStyle.current.merge(TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp))
        Column(Modifier.width(IntrinsicSize.Max).clip(shape).background(Panel).border(BorderStroke(1.dp, Lit), shape).verticalScroll(scroll).padding(8.dp)) { rows(style) }
    }
}

@Composable
private fun MenuRow(chosen: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (chosen) Lit else Panel).clickable(onClick = onClick).heightIn(min = MENU_ROW).padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
private fun CountryMenu(rows: List<CountryRow>, genre: String?, onDismiss: () -> Unit, onPick: (String) -> Unit, onAdd: () -> Unit, onOther: () -> Unit) {
    MenuWindow(onDismiss) { style ->
        for (r in rows) {
            MenuRow(r.chosen, { onPick(r.region.id) }) {
                Flag(r.region, style)
                Text(
                    nameOf(r.region) + if (r.hasGenre && genre != null) " · $genre" else "", color = if (r.chosen) Bg else TextMain, style = style,
                    fontWeight = if (r.chosen) FontWeight.Bold else FontWeight.Normal, maxLines = 1, modifier = Modifier.padding(start = 8.dp),
                )
                if (r.guest) {
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.path_guest), color = if (r.chosen) Bg else Muted, style = style, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
                }
            }
            if (r.guest) MenuAction(stringResource(R.string.path_add), Lit, style, onAdd)
        }
        MenuAction(stringResource(R.string.path_other), Sand, style, onOther)
    }
}

@Composable
private fun MenuAction(text: String, color: Color, style: TextStyle, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart,
) { Text(text, color = color, style = style, maxLines = 1) }

/** Right under the country, moved left when it would leave the window. */
private class Under(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        anchorBounds.left.coerceAtMost(windowSize.width - popupContentSize.width - gap).coerceAtLeast(0),
        (anchorBounds.bottom - gap).coerceAtMost(windowSize.height - popupContentSize.height).coerceAtLeast(0),
    )
}

/** All the countries with a search: the one pressed opens as a guest, nothing is ticked. */
@Composable
private fun AllCountriesDialog(mine: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val typed = rememberTurnSavedObject("path.search", TextFieldState.Saver) { TextFieldState() }
    val found = AllCountries.find(typed.text.toString())
    RetroDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.path_all_title), color = TextMain, fontSize = 16.sp) },
        text = {
            Column {
                RetroField(typed, stringResource(R.string.path_search), Modifier.fillMaxWidth())
                if (found.isEmpty()) Text(stringResource(R.string.path_not_found), color = Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 6.dp)) {
                    items(found, key = { it.id }) { e ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(e.id) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.flag} ${e.name}", color = if (e.id in mine) Lit else TextMain, fontSize = 15.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { DialogCancel(onDismiss) },
    )
}

/** The three are full: which of them gives its place is said by the listener, never by the app. */
@Composable
private fun ReplaceDialog(tabs: List<Region>, guest: String, onDismiss: () -> Unit, onPick: (String) -> Unit) = RetroDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.path_replace_title), color = TextMain, fontSize = 16.sp) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.path_replace_text, guest), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            for (r in tabs) Row(Modifier.fillMaxWidth().clickable { onPick(r.id) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Flag(r, LocalTextStyle.current.copy(fontSize = 15.sp))
                Text(nameOf(r), color = Lit, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp))
            }
        }
    },
    confirmButton = {},
    dismissButton = { DialogCancel(onDismiss) },
)

@Composable
private fun DialogCancel(onClick: () -> Unit) =
    Text(stringResource(R.string.cancel), color = Sand, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onClick).padding(12.dp))

private fun TextStyle.title(size: Int) = copy(fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.sp)

private val CRUMB = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
private const val MARK = "›"
private val TITLES = listOf(22, 20, 18, 16)
private val LINE = 48.dp
/** the radio is 31 dp wide in its 48: it begins where the lists begin */
private val SIDE = 7.dp
private val SIDE_END = 12.dp
private val MARK_PAD = 2.dp
private val CRUMB_PAD = 4.dp
private val FLAG_GAP = 5.dp
private val CHOICE_GAP = 8.dp
/** the mark of the list under the title: bigger than that of the country, as the title is */
private val CHOICE = TextStyle(fontSize = 17.sp)
private val MENU_ROW = 48.dp
private val LA_FLAG = 24.dp
/** the letters of the line are not higher than 28 dp of its 48 */
internal val SLACK = 8.dp
